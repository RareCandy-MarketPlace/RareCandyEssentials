package com.rarecandy.essentials;

import com.rarecandy.essentials.libs.LibraryArtifact;
import com.rarecandy.essentials.libs.RuntimeLibraryManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeLibraryManagerTest {

    @Test
    void verifiesCachedJarReusesOfflineAndLoadsInIsolatedClassLoader(@TempDir Path tempDir) throws Exception {
        Path jarFile = tempDir.resolve("sample-lib-1.0.0.jar");
        buildTinyJar(jarFile, "com.rarecandy.testlib.Hello", "public static String greet() { return \"ok\"; }");
        String sha = RuntimeLibraryManager.computeSha256(jarFile);
        long size = Files.size(jarFile);

        LibraryArtifact artifact = new LibraryArtifact("com.rarecandy.testlib", "sample-lib", "1.0.0", sha, size);
        List<URL> urls = new ArrayList<>();
        List<RuntimeLibraryManager.LibraryStatus> statuses = new ArrayList<>();

        boolean ok = RuntimeLibraryManager.resolveAndVerify(
                tempDir, List.of(artifact), false, RuntimeLibraryManager.DEFAULT_MAVEN_REPO, 10, urls, statuses);
        assertTrue(ok);
        assertEquals(1, urls.size());
        assertEquals(RuntimeLibraryManager.LoadState.CACHED, statuses.get(0).state());

        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), getClass().getClassLoader())) {
            Class<?> cls = Class.forName("com.rarecandy.testlib.Hello", true, loader);
            assertEquals("ok", cls.getMethod("greet").invoke(null));
        }
    }

    @Test
    void deletesTamperedCachedJarAndRefusesToLoadInOfflineMode(@TempDir Path tempDir) throws Exception {
        Path jarFile = tempDir.resolve("tampered-lib-1.0.0.jar");
        Files.writeString(jarFile, "tampered-content", StandardCharsets.UTF_8);

        LibraryArtifact artifact = new LibraryArtifact(
                "com.rarecandy.testlib",
                "tampered-lib",
                "1.0.0",
                "0000000000000000000000000000000000000000000000000000000000000000",
                16L
        );
        List<URL> urls = new ArrayList<>();
        List<RuntimeLibraryManager.LibraryStatus> statuses = new ArrayList<>();

        boolean ok = RuntimeLibraryManager.resolveAndVerify(
                tempDir, List.of(artifact), false, RuntimeLibraryManager.DEFAULT_MAVEN_REPO, 10, urls, statuses);
        assertFalse(ok);
        assertTrue(urls.isEmpty());
        assertFalse(Files.exists(jarFile));
        assertEquals(RuntimeLibraryManager.LoadState.REJECTED_TAMPERED, statuses.get(0).state());
    }

    @Test
    void refusesForbiddenDuplicatePlatformLibraries(@TempDir Path tempDir) {
        List<String> forbidden = List.of(
                "com.zaxxer:HikariCP",
                "org.xerial:sqlite-jdbc",
                "com.mysql:mysql-connector-j",
                "org.slf4j:slf4j-api",
                "com.google.code.gson:gson",
                "com.google.guava:guava",
                "com.electronwill.night-config:toml",
                "org.jetbrains.kotlin:kotlin-stdlib"
        );
        for (String coord : forbidden) {
            String[] parts = coord.split(":");
            LibraryArtifact art = new LibraryArtifact(parts[0], parts[1], "1.0.0", "abcd", 1L);
            assertTrue(RuntimeLibraryManager.isForbiddenArtifact(art), "Expected forbidden: " + coord);
        }
        for (LibraryArtifact real : RuntimeLibraryManager.DEFAULT_LIBRARIES) {
            assertFalse(RuntimeLibraryManager.isForbiddenArtifact(real), "Default must be allowed: " + real.coordinate());
            assertEquals(64, real.sha256().length());
            assertTrue(real.expectedSizeBytes() > 0L);
        }
    }

    @Test
    void shutdownClosesActiveLoaderCleanly() {
        RuntimeLibraryManager.shutdown();
        assertFalse(RuntimeLibraryManager.isReady());
    }

    private static void buildTinyJar(Path targetJar, String fqcn, String body) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Path work = Files.createTempDirectory("rce-tiny-jar-");
        try {
            int lastDot = fqcn.lastIndexOf('.');
            String pkg = fqcn.substring(0, lastDot);
            String cls = fqcn.substring(lastDot + 1);
            Path srcDir = work.resolve(pkg.replace('.', '/'));
            Files.createDirectories(srcDir);
            Path src = srcDir.resolve(cls + ".java");
            Files.writeString(src, "package " + pkg + "; public class " + cls + " { " + body + " }", StandardCharsets.UTF_8);
            int code = compiler.run(null, null, new ByteArrayOutputStream(), "-d", work.toString(), src.toString());
            assertEquals(0, code);
            Path clsFile = srcDir.resolve(cls + ".class");
            try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(targetJar))) {
                jos.putNextEntry(new JarEntry(pkg.replace('.', '/') + "/" + cls + ".class"));
                jos.write(Files.readAllBytes(clsFile));
                jos.closeEntry();
            }
        } finally {
            try (var walk = Files.walk(work)) {
                walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (Exception ignored) {
                        throw new RuntimeException(ignored);
                    }
                });
            }
        }
    }
}
