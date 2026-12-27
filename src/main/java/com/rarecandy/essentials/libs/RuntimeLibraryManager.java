package com.rarecandy.essentials.libs;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.TomlConfigLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

public final class RuntimeLibraryManager {

    public static final String LIBRARIES_DIR_NAME = "libraries";
    public static final String MANIFEST_FILE_NAME = "libraries.toml";
    public static final String DEFAULT_MAVEN_REPO = "https://repo1.maven.org/maven2";
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final List<LibraryArtifact> DEFAULT_LIBRARIES = List.of(
            new LibraryArtifact(
                    "net.kyori",
                    "examination-api",
                    "1.3.0",
                    "c9237ffecb05428f6eff86216246ac70ce0b47b04c08ea7ca35020fde57f8492",
                    23446L
            ),
            new LibraryArtifact(
                    "net.kyori",
                    "examination-string",
                    "1.3.0",
                    "7d01fc25a4bb3af0e1662685455f4541fbf4626216ea5846e455c1491e156b8c",
                    13135L
            ),
            new LibraryArtifact(
                    "net.kyori",
                    "option",
                    "1.0.0",
                    "2bde5a7a2d73fa1166a0f1663a22c3af7d2768ffc4fea331774c3c0f62225d11",
                    13483L
            ),
            new LibraryArtifact(
                    "net.kyori",
                    "adventure-key",
                    "4.17.0",
                    "8e5cf570612d6ccedf943ac1716a449de2dd5a90207b7de6f73c0236935b766e",
                    11158L
            ),
            new LibraryArtifact(
                    "net.kyori",
                    "adventure-api",
                    "4.17.0",
                    "15c8c2eb1a69d8b1bc914f554353da8ee7cf074c05c8074da9898aee5c70d0d8",
                    396512L
            ),
            new LibraryArtifact(
                    "net.kyori",
                    "adventure-text-minimessage",
                    "4.17.0",
                    "8372a9e9bc0c0ae21d60e6ce6e284a81c6c96d1ec398f808825015c6f60252f5",
                    160889L
            ),
            new LibraryArtifact(
                    "net.kyori",
                    "adventure-text-serializer-legacy",
                    "4.17.0",
                    "9d4955542e40eb5b41dbed172b2826acf1cbe3405e002f3360eb2ea578d536ba",
                    29403L
            )
    );

    private static final Set<String> FORBIDDEN_TOKENS = Set.of(
            "hikaricp",
            "sqlite-jdbc",
            "mysql-connector-j",
            "mysql-connector-java",
            "slf4j",
            "gson",
            "guava",
            "night-config",
            "nightconfig",
            "kotlin-stdlib"
    );

    public enum LoadState {
        CACHED,
        DOWNLOADED,
        REJECTED_TAMPERED,
        MISSING_OFFLINE,
        FAILED,
        FORBIDDEN
    }

    public record LibraryStatus(
            String coordinate,
            String fileName,
            LoadState state,
            long sizeBytes,
            String sha256,
            String detail
    ) {
        public boolean loaded() {
            return state == LoadState.CACHED || state == LoadState.DOWNLOADED;
        }
    }

    private static final AtomicReference<URLClassLoader> ACTIVE_LOADER = new AtomicReference<>(null);
    private static volatile List<LibraryStatus> LAST_STATUS = List.of();
    private static volatile boolean LAST_READY = false;

    private RuntimeLibraryManager() {
    }

    public static Path resolveLibrariesDir(Path configRootDir) {
        return EssentialsConfig.resolveModDir(configRootDir).resolve(LIBRARIES_DIR_NAME);
    }

    public static boolean isForbiddenArtifact(LibraryArtifact artifact) {
        if (artifact == null) {
            return true;
        }
        String combined = (artifact.group() + ":" + artifact.artifact()).toLowerCase(Locale.ROOT);
        for (String token : FORBIDDEN_TOKENS) {
            if (combined.contains(token)) {
                return true;
            }
        }
        return false;
    }

    public static synchronized boolean initialize(
            Path configRootDir,
            boolean autoDownload,
            String mavenRepository,
            int timeoutSeconds
    ) {
        shutdown();
        Path libsDir = resolveLibrariesDir(configRootDir);
        ensureManifest(libsDir);
        List<LibraryStatus> statuses = new ArrayList<>();
        List<URL> verifiedUrls = new ArrayList<>();
        boolean allLoaded = resolveAndVerify(
                libsDir,
                DEFAULT_LIBRARIES,
                autoDownload,
                mavenRepository,
                timeoutSeconds,
                verifiedUrls,
                statuses
        );
        LAST_STATUS = Collections.unmodifiableList(statuses);
        if (!verifiedUrls.isEmpty() && allLoaded) {
            URLClassLoader loader = new URLClassLoader(
                    verifiedUrls.toArray(URL[]::new),
                    RuntimeLibraryManager.class.getClassLoader()
            );
            ACTIVE_LOADER.set(loader);
            LAST_READY = true;
            LOGGER.info("[RareCandyEssentials] Loaded {} verified runtime library JAR(s) from '{}'.",
                    verifiedUrls.size(), libsDir);
            return true;
        }
        LAST_READY = false;
        LOGGER.warn("[RareCandyEssentials] Runtime libraries not active ({}/{} ready); continuing with built-in fallback formatters.",
                verifiedUrls.size(), DEFAULT_LIBRARIES.size());
        return false;
    }

    public static boolean resolveAndVerify(
            Path libsDir,
            List<LibraryArtifact> artifacts,
            boolean autoDownload,
            String mavenRepository,
            int timeoutSeconds,
            List<URL> urlsOut,
            List<LibraryStatus> statusesOut
    ) {
        try {
            Files.createDirectories(libsDir);
        } catch (IOException ex) {
            LOGGER.error("[RareCandyEssentials] Could not create libraries directory '{}': {}", libsDir, ex.getMessage());
            return false;
        }
        String repoBase = normalizeRepoBase(mavenRepository);
        int boundedTimeout = Math.max(5, Math.min(120, timeoutSeconds));
        HttpClient client = autoDownload
                ? HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(boundedTimeout)).followRedirects(HttpClient.Redirect.NORMAL).build()
                : null;
        boolean allOk = true;
        for (LibraryArtifact artifact : artifacts) {
            if (isForbiddenArtifact(artifact)) {
                statusesOut.add(new LibraryStatus(artifact.coordinate(), artifact.fileName(),
                        LoadState.FORBIDDEN, 0L, "", "Duplicate driver or platform library refused"));
                LOGGER.error("[RareCandyEssentials] Refusing forbidden runtime library coordinate '{}'.", artifact.coordinate());
                allOk = false;
                continue;
            }
            Path jarPath = libsDir.resolve(artifact.fileName());
            if (Files.isRegularFile(jarPath)) {
                try {
                    String actualHash = computeSha256(jarPath);
                    long size = Files.size(jarPath);
                    if (actualHash.equalsIgnoreCase(artifact.sha256())) {
                        urlsOut.add(jarPath.toUri().toURL());
                        statusesOut.add(new LibraryStatus(artifact.coordinate(), artifact.fileName(),
                                LoadState.CACHED, size, actualHash, "Verified local cache"));
                        continue;
                    }
                    LOGGER.warn("[RareCandyEssentials] SHA-256 mismatch for cached '{}' (expected {}, got {}); deleting corrupt JAR.",
                            artifact.fileName(), artifact.sha256(), actualHash);
                    Files.deleteIfExists(jarPath);
                    if (!autoDownload) {
                        statusesOut.add(new LibraryStatus(artifact.coordinate(), artifact.fileName(),
                                LoadState.REJECTED_TAMPERED, size, actualHash, "Tampered cached JAR deleted"));
                        allOk = false;
                        continue;
                    }
                } catch (IOException ex) {
                    LOGGER.warn("[RareCandyEssentials] Failed validating cached '{}': {}", artifact.fileName(), ex.getMessage());
                    statusesOut.add(new LibraryStatus(artifact.coordinate(), artifact.fileName(),
                            LoadState.FAILED, 0L, "", ex.getMessage()));
                    allOk = false;
                    continue;
                }
            }
            if (!autoDownload || client == null) {
                statusesOut.add(new LibraryStatus(artifact.coordinate(), artifact.fileName(),
                        LoadState.MISSING_OFFLINE, 0L, "", "Missing in offline mode"));
                allOk = false;
                continue;
            }
            LibraryStatus dlStatus = downloadAndVerify(client, repoBase, artifact, jarPath, boundedTimeout);
            statusesOut.add(dlStatus);
            if (dlStatus.loaded()) {
                try {
                    urlsOut.add(jarPath.toUri().toURL());
                } catch (Exception ex) {
                    LOGGER.warn("[RareCandyEssentials] Failed converting JAR path '{}' to URL: {}", jarPath, ex.getMessage());
                    allOk = false;
                }
            } else {
                allOk = false;
            }
        }
        return allOk;
    }

    private static LibraryStatus downloadAndVerify(
            HttpClient client,
            String repoBase,
            LibraryArtifact artifact,
            Path targetPath,
            int timeoutSeconds
    ) {
        String url = repoBase + "/" + artifact.mavenPath();
        Path tempPath = targetPath.resolveSibling(artifact.fileName() + ".part");
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("User-Agent", "RareCandyEssentials/RuntimeLibraryManager")
                    .GET()
                    .build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                deleteQuietly(tempPath);
                LOGGER.warn("[RareCandyEssentials] Failed downloading '{}' (HTTP {}).", artifact.coordinate(), response.statusCode());
                return new LibraryStatus(artifact.coordinate(), artifact.fileName(),
                        LoadState.FAILED, 0L, "", "HTTP " + response.statusCode());
            }
            try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(tempPath)) {
                in.transferTo(out);
            }
            String actualHash = computeSha256(tempPath);
            long size = Files.size(tempPath);
            if (!actualHash.equalsIgnoreCase(artifact.sha256())) {
                deleteQuietly(tempPath);
                LOGGER.error("[RareCandyEssentials] Rejected downloaded '{}' due to SHA-256 mismatch (expected {}, got {}).",
                        artifact.coordinate(), artifact.sha256(), actualHash);
                return new LibraryStatus(artifact.coordinate(), artifact.fileName(),
                        LoadState.REJECTED_TAMPERED, size, actualHash, "Downloaded checksum mismatch");
            }
            moveAtomically(tempPath, targetPath);
            LOGGER.info("[RareCandyEssentials] Downloaded and verified '{}' ({} bytes).", artifact.coordinate(), size);
            return new LibraryStatus(artifact.coordinate(), artifact.fileName(),
                    LoadState.DOWNLOADED, size, actualHash, "Downloaded and verified");
        } catch (Exception ex) {
            deleteQuietly(tempPath);
            LOGGER.warn("[RareCandyEssentials] Error downloading '{}': {}", artifact.coordinate(), ex.getMessage());
            return new LibraryStatus(artifact.coordinate(), artifact.fileName(),
                    LoadState.FAILED, 0L, "", ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
        }
    }

    public static String computeSha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            byte[] hash = digest.digest();
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable in JVM", ex);
        }
    }

    public static URLClassLoader getClassLoader() {
        return ACTIVE_LOADER.get();
    }

    public static boolean isReady() {
        return LAST_READY && ACTIVE_LOADER.get() != null;
    }

    public static List<LibraryStatus> getLastStatuses() {
        return LAST_STATUS;
    }

    public static String getSummary() {
        if (LAST_STATUS.isEmpty()) {
            return "not-initialized";
        }
        long loaded = LAST_STATUS.stream().filter(LibraryStatus::loaded).count();
        return loaded + "/" + LAST_STATUS.size() + " loaded" + (isReady() ? " (isolated)" : " (fallback)");
    }

    public static synchronized void shutdown() {
        LAST_READY = false;
        URLClassLoader existing = ACTIVE_LOADER.getAndSet(null);
        if (existing != null) {
            try {
                existing.close();
                LOGGER.debug("[RareCandyEssentials] Closed isolated runtime library ClassLoader.");
            } catch (IOException ex) {
                LOGGER.warn("[RareCandyEssentials] Error closing runtime library ClassLoader: {}", ex.getMessage());
            }
        }
    }

    private static void ensureManifest(Path libsDir) {
        try {
            Files.createDirectories(libsDir);
            Path manifest = libsDir.resolve(MANIFEST_FILE_NAME);
            if (!Files.exists(manifest)) {
                String template = TomlConfigLoader.readDefaultResource("libraries/" + MANIFEST_FILE_NAME);
                if (!template.isEmpty()) {
                    TomlConfigLoader.writeStringAtomically(manifest, template);
                }
            }
        } catch (IOException ex) {
            LOGGER.warn("[RareCandyEssentials] Failed ensuring libraries manifest in '{}': {}", libsDir, ex.getMessage());
        }
    }

    private static String normalizeRepoBase(String repo) {
        String base = (repo == null || repo.isBlank()) ? DEFAULT_MAVEN_REPO : repo.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            LOGGER.debug("[RareCandyEssentials] Could not delete temp library file '{}': {}", path, ex.getMessage());
        }
    }
}
