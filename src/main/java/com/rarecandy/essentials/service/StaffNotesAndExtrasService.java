package com.rarecandy.essentials.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.LiteBansExtraConfig;
import com.rarecandy.essentials.moderation.PunishmentDurationParser;
import com.rarecandy.essentials.moderation.PunishmentType;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class StaffNotesAndExtrasService {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, ShadowMuteEntry> SHADOW_MUTES = new ConcurrentHashMap<>();
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    public record ShadowMuteEntry(UUID uuid, String reason, long expiresAtMs, String actorName) {
        public boolean isExpired(long nowMs) {
            return expiresAtMs > 0L && nowMs >= expiresAtMs;
        }
    }

    public record PunishmentImportReport(int scanned, int imported, int skipped, int failed) {
    }

    private StaffNotesAndExtrasService() {
    }

    public static void warmShadowMutes() {
        SHADOW_MUTES.clear();
        SHADOW_MUTES.putAll(EssentialsDatabase.loadAllShadowMutesSync(System.currentTimeMillis()));
    }

    public static Optional<ShadowMuteEntry> getActiveShadowMute(UUID uuid, long nowMs) {
        if (uuid == null) {
            return Optional.empty();
        }
        ShadowMuteEntry entry = SHADOW_MUTES.get(uuid);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.isExpired(nowMs)) {
            SHADOW_MUTES.remove(uuid);
            return Optional.empty();
        }
        return Optional.of(entry);
    }

    public static void setShadowMute(UUID uuid, String actorName, String reason, long expiresAtMs, long nowMs) {
        if (uuid == null) {
            return;
        }
        String safeActor = actorName == null || actorName.isBlank() ? "Console" : actorName;
        String safeReason = reason == null || reason.isBlank() ? "Shadow muted by staff." : reason;
        ShadowMuteEntry entry = new ShadowMuteEntry(uuid, safeReason, expiresAtMs, safeActor);
        SHADOW_MUTES.put(uuid, entry);
        EssentialsDatabase.saveShadowMuteAsync(uuid, safeReason, expiresAtMs, safeActor, nowMs);
    }

    public static boolean clearShadowMute(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        boolean removed = SHADOW_MUTES.remove(uuid) != null;
        EssentialsDatabase.deleteShadowMuteAsync(uuid);
        return removed;
    }

    public static boolean matchesHistoryFilter(PunishmentType type, boolean active, long expiresAtMs, long nowMs, String rawFilter) {
        if (rawFilter == null || rawFilter.isBlank() || "all".equalsIgnoreCase(rawFilter)) {
            return true;
        }
        String filter = rawFilter.trim().toLowerCase(Locale.ROOT);
        boolean currentlyActive = active && (expiresAtMs <= 0L || nowMs < expiresAtMs);
        if ("active".equals(filter)) {
            return currentlyActive;
        }
        if (type == null) {
            return false;
        }
        return switch (filter) {
            case "ban", "bans" -> type == PunishmentType.BAN || type == PunishmentType.TEMPBAN
                    || type == PunishmentType.BANIP || type == PunishmentType.TEMPBANIP;
            case "mute", "mutes" -> type == PunishmentType.MUTE || type == PunishmentType.TEMPMUTE
                    || type == PunishmentType.MUTEIP || type == PunishmentType.TEMPMUTEIP;
            case "warn", "warns" -> type == PunishmentType.WARN || type == PunishmentType.TEMPWARN;
            case "kick", "kicks" -> type == PunishmentType.KICK;
            default -> true;
        };
    }

    public static boolean isValidEvidenceUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        String trimmed = url.trim().toLowerCase(Locale.ROOT);
        return trimmed.startsWith("https://") || trimmed.startsWith("http://");
    }

    public static boolean checkMaxAccountsPerIp(ServerPlayer joining, String ip, long nowMs) {
        LiteBansExtraConfig.Snapshot cfg = LiteBansExtraConfig.get();
        if (joining == null || ip == null || ip.isBlank() || cfg.maxAccountsPerIp() <= 0) {
            return true;
        }
        MinecraftServer server = joining.getServer();
        if (server == null || EssentialsPermissions.hasBypass(joining, EssentialsPermissions.MOD_EXEMPT)) {
            return true;
        }
        if (EssentialsDatabase.isIpAllowlistedSync(joining.getUUID())) {
            return true;
        }
        int onlineSameIp = 0;
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (ip.equals(online.getIpAddress()) && !online.getUUID().equals(joining.getUUID())) {
                onlineSameIp++;
            }
        }
        return onlineSameIp + 1 <= cfg.maxAccountsPerIp();
    }

    public static void checkAltJoinAlertsAsync(ServerPlayer joining, String ip, long nowMs) {
        LiteBansExtraConfig.Snapshot cfg = LiteBansExtraConfig.get();
        if (joining == null || ip == null || ip.isBlank() || !DatabaseManager.isAvailable()) {
            return;
        }
        if (!cfg.alertOnBannedAltJoin() && !cfg.alertOnMutedAltJoin()) {
            return;
        }
        UUID joinUuid = joining.getUUID();
        String joinName = joining.getGameProfile().getName();
        MinecraftServer server = joining.getServer();
        if (server == null) {
            return;
        }
        DatabaseManager.runAsyncDbTask(() -> {
            if (EssentialsDatabase.isIpAllowlistedSync(joinUuid)) {
                return;
            }
            List<EssentialsDatabase.IpHistoryRow> matches = EssentialsDatabase.findAccountsByIpSync(ip);
            List<String> flagged = new ArrayList<>();
            for (EssentialsDatabase.IpHistoryRow row : matches) {
                if (row.uuid().equals(joinUuid)) {
                    continue;
                }
                Optional<EssentialsDatabase.PunishmentRecord> banOpt = EssentialsDatabase.findActiveBanForUuidSync(row.uuid());
                boolean banned = banOpt.isPresent() && (banOpt.get().expiresAtMs() <= 0L || banOpt.get().expiresAtMs() > nowMs);
                if (cfg.alertOnBannedAltJoin() && banned) {
                    String tag = "&c" + row.username() + " (banned)";
                    if (!flagged.contains(tag)) {
                        flagged.add(tag);
                    }
                } else if (cfg.alertOnMutedAltJoin()
                        && !EssentialsDatabase.loadActiveMutesForTargetSync(row.uuid(), nowMs).isEmpty()) {
                    String tag = "&e" + row.username() + " (muted)";
                    if (!flagged.contains(tag)) {
                        flagged.add(tag);
                    }
                }
            }
            if (flagged.isEmpty()) {
                return;
            }
            String alert = "&8[AltAlert] &f" + joinName + " &7shares IP with: " + String.join("&7, ", flagged);
            Scheduler.sync(() -> {
                for (ServerPlayer staff : server.getPlayerList().getPlayers()) {
                    if (EssentialsPermissions.hasBypass(staff, EssentialsPermissions.MOD_NOTIFY_SILENT)) {
                        MessageUtil.send(staff, alert);
                    }
                }
            });
        });
    }

    public static PunishmentImportReport importVanillaBans(MinecraftServer server, boolean apply, long nowMs) {
        if (server == null) {
            return new PunishmentImportReport(0, 0, 0, 0);
        }
        int scanned = 0;
        int imported = 0;
        int skipped = 0;
        int failed = 0;
        Path root = server.getWorldPath(LevelResource.ROOT);
        Path playersFile = root.getParent() != null ? root.getParent().resolve("banned-players.json") : root.resolve("banned-players.json");
        if (!Files.exists(playersFile)) {
            playersFile = Path.of("banned-players.json");
        }
        if (Files.exists(playersFile)) {
            try {
                JsonArray arr = JsonParser.parseString(Files.readString(playersFile, StandardCharsets.UTF_8)).getAsJsonArray();
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) {
                        continue;
                    }
                    scanned++;
                    JsonObject obj = el.getAsJsonObject();
                    try {
                        UUID uuid = UUID.fromString(obj.get("uuid").getAsString());
                        String name = obj.has("name") ? obj.get("name").getAsString() : uuid.toString();
                        String reason = obj.has("reason") ? obj.get("reason").getAsString() : "Imported vanilla ban";
                        String source = obj.has("source") ? obj.get("source").getAsString() : "VanillaImport";
                        long expiresAt = parseVanillaExpires(obj.has("expires") ? obj.get("expires").getAsString() : "forever");
                        if (expiresAt > 0L && expiresAt <= nowMs) {
                            skipped++;
                            continue;
                        }
                        Optional<EssentialsDatabase.PunishmentRecord> existingBan = EssentialsDatabase.findActiveBanForUuidSync(uuid);
                        if (existingBan.isPresent() && (existingBan.get().expiresAtMs() <= 0L || existingBan.get().expiresAtMs() > nowMs)) {
                            skipped++;
                            continue;
                        }
                        if (apply) {
                            PunishmentType type = expiresAt > 0L ? PunishmentType.TEMPBAN : PunishmentType.BAN;
                            long id = EssentialsDatabase.insertPunishmentSync(
                                    type.name(), uuid, name, null, null, source, reason, nowMs, expiresAt, true, null, null, false, false
                            );
                            if (id > 0L) {
                                imported++;
                            } else {
                                failed++;
                            }
                        } else {
                            imported++;
                        }
                    } catch (Exception ex) {
                        failed++;
                        LOGGER.warn("[RareCandyEssentials] Skipping malformed vanilla ban entry: {}", ex.getMessage());
                    }
                }
            } catch (IOException | RuntimeException ex) {
                failed++;
                LOGGER.error("[RareCandyEssentials] Failed reading banned-players.json: {}", ex.getMessage());
            }
        }
        return new PunishmentImportReport(scanned, imported, skipped, failed);
    }

    public static PunishmentImportReport importPunishmentsCsv(Path csvPath, boolean apply, long nowMs) {
        if (csvPath == null || !Files.exists(csvPath)) {
            return new PunishmentImportReport(0, 0, 0, 1);
        }
        int scanned = 0;
        int imported = 0;
        int skipped = 0;
        int failed = 0;
        try {
            List<String> lines = Files.readAllLines(csvPath, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.isEmpty() || (i == 0 && line.toLowerCase(Locale.ROOT).startsWith("type,"))) {
                    continue;
                }
                scanned++;
                String[] parts = line.split(",", 8);
                if (parts.length < 6) {
                    failed++;
                    continue;
                }
                try {
                    PunishmentType type = PunishmentType.valueOf(parts[0].trim().toUpperCase(Locale.ROOT));
                    UUID uuid = parts[1].trim().isEmpty() ? null : UUID.fromString(parts[1].trim());
                    String name = parts[2].trim();
                    String ip = parts[3].trim().isEmpty() ? null : parts[3].trim();
                    String actor = parts[4].trim().isEmpty() ? "CsvImport" : parts[4].trim();
                    String reason = parts[5].trim();
                    long created = parts.length >= 7 && !parts[6].trim().isEmpty() ? Long.parseLong(parts[6].trim()) : nowMs;
                    long expires = parts.length >= 8 && !parts[7].trim().isEmpty() ? Long.parseLong(parts[7].trim()) : 0L;
                    if (expires > 0L && expires <= nowMs) {
                        skipped++;
                        continue;
                    }
                    if (apply) {
                        long id = EssentialsDatabase.insertPunishmentSync(
                                type.name(), uuid, name, ip, null, actor, reason, created, expires, true, null, null, false, false
                        );
                        if (id > 0L) {
                            imported++;
                        } else {
                            failed++;
                        }
                    } else {
                        imported++;
                    }
                } catch (Exception ex) {
                    failed++;
                    LOGGER.warn("[RareCandyEssentials] Skipping malformed CSV punishment row {}: {}", i + 1, ex.getMessage());
                }
            }
        } catch (IOException ex) {
            LOGGER.error("[RareCandyEssentials] Failed reading punishment CSV '{}': {}", csvPath, ex.getMessage());
            return new PunishmentImportReport(scanned, imported, skipped, failed + 1);
        }
        return new PunishmentImportReport(scanned, imported, skipped, failed);
    }

    private static long parseVanillaExpires(String raw) {
        if (raw == null || raw.isBlank() || "forever".equalsIgnoreCase(raw.trim())) {
            return 0L;
        }
        try {
            return Instant.parse(raw.trim()).toEpochMilli();
        } catch (Exception ex) {
            return PunishmentDurationParser.parse(raw.trim())
                    .map(parsed -> parsed.toExpiresAtMs(System.currentTimeMillis()))
                    .orElse(0L);
        }
    }

    public static CompletableFuture<String> fetchGeoIpSummaryAsync(String ip) {
        LiteBansExtraConfig.Snapshot cfg = LiteBansExtraConfig.get();
        if (!cfg.geoipEnabled() || cfg.geoipApiUrlTemplate() == null || cfg.geoipApiUrlTemplate().isBlank()) {
            return CompletableFuture.completedFuture("GeoIP is disabled. Configure [geoip] in config/moderation.toml.");
        }
        if (ip == null || ip.isBlank()) {
            return CompletableFuture.completedFuture("No IP address recorded for target.");
        }
        String url = cfg.geoipApiUrlTemplate().replace("{ip}", URLEncoder.encode(ip.trim(), StandardCharsets.UTF_8));
        if (!isValidEvidenceUrl(url)) {
            return CompletableFuture.completedFuture("Invalid [geoip].api_url_template (must start with http:// or https://).");
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(cfg.geoipTimeoutMs()))
                .GET()
                .build();
        return HTTP_CLIENT.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(res -> {
                    if (res.statusCode() < 200 || res.statusCode() >= 300) {
                        return "GeoIP lookup failed (HTTP " + res.statusCode() + ").";
                    }
                    try {
                        JsonObject obj = JsonParser.parseString(res.body()).getAsJsonObject();
                        String country = readJsonStr(obj, "country", "country_name", "countryCode");
                        String city = readJsonStr(obj, "city", "regionName", "region");
                        String isp = readJsonStr(obj, "isp", "org", "as");
                        return "IP: " + ip + " | Location: " + (city.isEmpty() ? "" : city + ", ")
                                + (country.isEmpty() ? "unknown" : country)
                                + (isp.isEmpty() ? "" : " | ISP: " + isp);
                    } catch (RuntimeException ex) {
                        return "GeoIP response could not be parsed as JSON.";
                    }
                })
                .exceptionally(ex -> "GeoIP request failed: " + ex.getMessage());
    }

    private static String readJsonStr(JsonObject obj, String... keys) {
        for (String key : keys) {
            if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
                String value = obj.get(key).getAsString();
                if (!value.isBlank()) {
                    return value.trim();
                }
            }
        }
        return "";
    }

    public static void clearAll() {
        SHADOW_MUTES.clear();
    }
}
