package com.rarecandy.essentials.storage;

import com.mojang.logging.LogUtils;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

public final class EssentialsDatabase {

    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String MOD_ID = "rarecandyessentials";
    public static final String USERS_TABLE = "rce_users";
    public static final String SPAWNS_TABLE = "rce_spawns";
    public static final String HOMES_TABLE = "rce_homes";
    public static final String WARPS_TABLE = "rce_warps";
    public static final String USER_SOCIAL_TABLE = "rce_user_social";
    public static final String IGNORES_TABLE = "rce_ignores";
    public static final String MAIL_TABLE = "rce_mail";
    public static final String PUNISHMENTS_TABLE = "rce_punishments";
    public static final String IP_HISTORY_TABLE = "rce_ip_history";
    public static final String JAILS_TABLE = "rce_jails";
    public static final String VANISH_TABLE = "rce_vanish_state";
    public static final String KITS_TABLE = "rce_kits";
    public static final String KIT_CLAIMS_TABLE = "rce_kit_claims";
    public static final String USER_UTILITY_TABLE = "rce_user_utility";
    public static final String USER_ECONOMY_TABLE = "rce_user_economy";
    public static final String SIGNS_TABLE = "rce_signs";
    public static final String DISCORD_LINKS_TABLE = "rce_discord_links";
    public static final String DISCORD_LINK_REWARDS_TABLE = "rce_discord_link_rewards";
    public static final String DISCORD_PENDING_REWARDS_TABLE = "rce_discord_pending_rewards";
    public static final String USER_CI_CONFIRM_TABLE = "rce_user_ci_confirm";
    public static final String REWARD_PROGRESS_TABLE = "rce_reward_progress";
    public static final String REWARD_CHESTS_TABLE = "rce_reward_chests";
    public static final String REWARD_STATS_TABLE = "rce_reward_stats";
    public static final String CRATE_KEYS_TABLE = "rce_crate_keys";
    public static final String CRATE_LOCATIONS_TABLE = "rce_crate_locations";
    public static final String CRATE_HISTORY_TABLE = "rce_crate_history";
    public static final String CRATE_PENDING_TABLE = "rce_crate_pending_claims";
    public static final String CRATE_WIN_COUNTS_TABLE = "rce_crate_win_counts";
    public static final String IP_ALLOWLIST_TABLE = "rce_ip_allowlist";
    public static final String KIT_UNLOCKS_TABLE = "rce_kit_unlocks";
    public static final String REWARD_IP_CLAIMS_TABLE = "rce_reward_ip_claims";
    public static final String CRATE_MILESTONES_TABLE = "rce_crate_milestones_claimed";
    public static final String CRATE_GLOBAL_LIMITS_TABLE = "rce_crate_global_limits";
    public static final String CRATE_SPENT_SERIALS_TABLE = "rce_crate_spent_serials";

    public record SqlitePragmaSnapshot(String journalMode, int synchronous, int busyTimeoutMs, int maxPoolSize) {
    }

    public record AllowlistRow(UUID uuid, String username, String addedBy, long createdAtMs) {
    }

    public record NameHistoryEntry(UUID uuid, String username, long firstSeenMs, long lastSeenMs) {
    }

    public record GlobalLimitRow(String crateId, String rewardId, int winCount, long resetAtMs) {
    }

    private static final String DDL_IP_ALLOWLIST = "CREATE TABLE IF NOT EXISTS " + IP_ALLOWLIST_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "username VARCHAR(32) NOT NULL, "
            + "added_by VARCHAR(64) NOT NULL, "
            + "created_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_KIT_UNLOCKS = "CREATE TABLE IF NOT EXISTS " + KIT_UNLOCKS_TABLE + " ("
            + "uuid VARCHAR(36) NOT NULL, "
            + "kit_id VARCHAR(48) NOT NULL, "
            + "unlocked_at_ms BIGINT NOT NULL, "
            + "PRIMARY KEY (uuid, kit_id)"
            + ");";

    private static final String DDL_REWARD_IP_CLAIMS = "CREATE TABLE IF NOT EXISTS " + REWARD_IP_CLAIMS_TABLE + " ("
            + "ip_address VARCHAR(64) NOT NULL, "
            + "track VARCHAR(16) NOT NULL, "
            + "uuid VARCHAR(36) NOT NULL, "
            + "window_key VARCHAR(32) NOT NULL, "
            + "claimed_at_ms BIGINT NOT NULL, "
            + "PRIMARY KEY (ip_address, track, uuid, window_key)"
            + ");";

    private static final String DDL_CRATE_MILESTONES = "CREATE TABLE IF NOT EXISTS " + CRATE_MILESTONES_TABLE + " ("
            + "uuid VARCHAR(36) NOT NULL, "
            + "crate_id VARCHAR(48) NOT NULL, "
            + "threshold INT NOT NULL, "
            + "claimed_at_ms BIGINT NOT NULL, "
            + "PRIMARY KEY (uuid, crate_id, threshold)"
            + ");";

    private static final String DDL_CRATE_GLOBAL_LIMITS = "CREATE TABLE IF NOT EXISTS " + CRATE_GLOBAL_LIMITS_TABLE + " ("
            + "crate_id VARCHAR(48) NOT NULL, "
            + "reward_id VARCHAR(64) NOT NULL, "
            + "win_count INT NOT NULL, "
            + "reset_at_ms BIGINT NOT NULL, "
            + "PRIMARY KEY (crate_id, reward_id)"
            + ");";

    private static final String DDL_CRATE_SPENT_SERIALS = "CREATE TABLE IF NOT EXISTS " + CRATE_SPENT_SERIALS_TABLE + " ("
            + "serial_id VARCHAR(64) PRIMARY KEY, "
            + "crate_id VARCHAR(48) NOT NULL, "
            + "used_by_uuid VARCHAR(36) NOT NULL, "
            + "used_by_name VARCHAR(32) NOT NULL, "
            + "used_at_ms BIGINT NOT NULL"
            + ");";

    private static final AtomicBoolean MIGRATIONS_REGISTERED = new AtomicBoolean(false);
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);

    private static final String DDL_USERS = "CREATE TABLE IF NOT EXISTS " + USERS_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "username VARCHAR(32) NOT NULL, "
            + "first_join_ms BIGINT NOT NULL, "
            + "last_join_ms BIGINT NOT NULL, "
            + "last_quit_ms BIGINT NOT NULL, "
            + "playtime_ms BIGINT NOT NULL, "
            + "last_world VARCHAR(128), "
            + "last_x DOUBLE NOT NULL DEFAULT 0, "
            + "last_y DOUBLE NOT NULL DEFAULT 0, "
            + "last_z DOUBLE NOT NULL DEFAULT 0, "
            + "last_yaw FLOAT NOT NULL DEFAULT 0, "
            + "last_pitch FLOAT NOT NULL DEFAULT 0, "
            + "logout_world VARCHAR(128), "
            + "logout_x DOUBLE NOT NULL DEFAULT 0, "
            + "logout_y DOUBLE NOT NULL DEFAULT 0, "
            + "logout_z DOUBLE NOT NULL DEFAULT 0, "
            + "logout_yaw FLOAT NOT NULL DEFAULT 0, "
            + "logout_pitch FLOAT NOT NULL DEFAULT 0, "
            + "nickname VARCHAR(128), "
            + "afk_flag INT NOT NULL DEFAULT 0, "
            + "vanished_flag INT NOT NULL DEFAULT 0, "
            + "muted_until_ms BIGINT NOT NULL DEFAULT 0, "
            + "metadata_json TEXT"
            + ");";

    private static final String DDL_SPAWNS = "CREATE TABLE IF NOT EXISTS " + SPAWNS_TABLE + " ("
            + "spawn_group VARCHAR(64) PRIMARY KEY, "
            + "world_id VARCHAR(128) NOT NULL, "
            + "x DOUBLE NOT NULL, "
            + "y DOUBLE NOT NULL, "
            + "z DOUBLE NOT NULL, "
            + "yaw FLOAT NOT NULL, "
            + "pitch FLOAT NOT NULL, "
            + "updated_by VARCHAR(64) NOT NULL, "
            + "updated_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_HOMES = "CREATE TABLE IF NOT EXISTS " + HOMES_TABLE + " ("
            + "uuid VARCHAR(36) NOT NULL, "
            + "home_name VARCHAR(32) NOT NULL, "
            + "world_id VARCHAR(128) NOT NULL, "
            + "x DOUBLE NOT NULL, "
            + "y DOUBLE NOT NULL, "
            + "z DOUBLE NOT NULL, "
            + "yaw FLOAT NOT NULL, "
            + "pitch FLOAT NOT NULL, "
            + "created_at_ms BIGINT NOT NULL, "
            + "updated_at_ms BIGINT NOT NULL, "
            + "PRIMARY KEY (uuid, home_name)"
            + ");";

    private static final String DDL_WARPS = "CREATE TABLE IF NOT EXISTS " + WARPS_TABLE + " ("
            + "warp_name VARCHAR(32) PRIMARY KEY, "
            + "world_id VARCHAR(128) NOT NULL, "
            + "x DOUBLE NOT NULL, "
            + "y DOUBLE NOT NULL, "
            + "z DOUBLE NOT NULL, "
            + "yaw FLOAT NOT NULL, "
            + "pitch FLOAT NOT NULL, "
            + "created_by VARCHAR(64) NOT NULL, "
            + "updated_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_USER_SOCIAL = "CREATE TABLE IF NOT EXISTS " + USER_SOCIAL_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "nickname VARCHAR(128), "
            + "msg_toggle INT NOT NULL DEFAULT 0, "
            + "social_spy INT NOT NULL DEFAULT 0, "
            + "updated_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_IGNORES = "CREATE TABLE IF NOT EXISTS " + IGNORES_TABLE + " ("
            + "uuid VARCHAR(36) NOT NULL, "
            + "ignored_uuid VARCHAR(36) NOT NULL, "
            + "created_at_ms BIGINT NOT NULL, "
            + "PRIMARY KEY (uuid, ignored_uuid)"
            + ");";

    public record SocialProfile(UUID uuid, String nickname, boolean msgToggle, boolean socialSpy, long updatedAtMs) {
    }

    public record MailRecord(
            long id,
            UUID recipientUuid,
            UUID senderUuid,
            String senderName,
            String message,
            long createdAtMs,
            long readAtMs
    ) {
    }

    public record PunishmentRecord(
            long id,
            String punishmentType,
            UUID targetUuid,
            String targetName,
            String targetIp,
            UUID actorUuid,
            String actorName,
            String reason,
            long createdAtMs,
            long expiresAtMs,
            boolean active,
            String revokedBy,
            long revokedAtMs,
            String extraData,
            String templateId,
            boolean silent,
            boolean ipScope,
            String removedReason
    ) {
        public PunishmentRecord(
                long id,
                String punishmentType,
                UUID targetUuid,
                String targetName,
                String targetIp,
                UUID actorUuid,
                String actorName,
                String reason,
                long createdAtMs,
                long expiresAtMs,
                boolean active,
                String revokedBy,
                long revokedAtMs,
                String extraData
        ) {
            this(
                    id, punishmentType, targetUuid, targetName, targetIp, actorUuid, actorName,
                    reason, createdAtMs, expiresAtMs, active, revokedBy, revokedAtMs, extraData,
                    null, false, false, null
            );
        }
    }

    public record IpHistoryRow(
            UUID uuid,
            String username,
            String ipAddress,
            long firstSeenMs,
            long lastSeenMs
    ) {
    }

    public record RewardProgressRow(
            UUID uuid,
            String track,
            int currentDay,
            int currentStreak,
            int bestStreak,
            int totalClaims,
            long lastClaimAt,
            long nextClaimAt
    ) {
    }

    public record RewardChestRow(
            String world,
            int x,
            int y,
            int z,
            String trackOrHub
    ) {
    }

    public record RewardStatsSummary(
            long claimsToday,
            long claimsWeek,
            long claimsAllTime,
            int activeStreaks,
            double averageStreak,
            String topTrack
    ) {
    }

    public record CrateKeyRow(UUID uuid, String crateId, int amount, int totalOpened, int pityCounter) {
    }

    public record CrateLocationRow(String world, int x, int y, int z, String crateId) {
    }

    public record CrateHistoryRow(long id, UUID uuid, String playerName, String crateId, String rewardId, String rarity, long createdAtMs) {
    }

    public record CratePendingRow(long id, UUID uuid, String crateId, String rewardId, boolean usedFallback, long createdAtMs) {
    }

    private static final String DDL_JAILS = "CREATE TABLE IF NOT EXISTS " + JAILS_TABLE + " ("
            + "jail_name VARCHAR(32) PRIMARY KEY, "
            + "world_id VARCHAR(128) NOT NULL, "
            + "x DOUBLE NOT NULL, "
            + "y DOUBLE NOT NULL, "
            + "z DOUBLE NOT NULL, "
            + "yaw FLOAT NOT NULL, "
            + "pitch FLOAT NOT NULL, "
            + "created_by VARCHAR(64) NOT NULL, "
            + "updated_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_VANISH = "CREATE TABLE IF NOT EXISTS " + VANISH_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "vanished INT NOT NULL DEFAULT 0, "
            + "updated_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_KITS = "CREATE TABLE IF NOT EXISTS " + KITS_TABLE + " ("
            + "kit_name VARCHAR(64) PRIMARY KEY, "
            + "cooldown_seconds BIGINT NOT NULL DEFAULT 0, "
            + "one_time INT NOT NULL DEFAULT 0, "
            + "first_join INT NOT NULL DEFAULT 0, "
            + "items_snbt TEXT NOT NULL, "
            + "created_by VARCHAR(64) NOT NULL, "
            + "updated_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_KIT_CLAIMS = "CREATE TABLE IF NOT EXISTS " + KIT_CLAIMS_TABLE + " ("
            + "uuid VARCHAR(36) NOT NULL, "
            + "kit_name VARCHAR(64) NOT NULL, "
            + "last_claim_ms BIGINT NOT NULL, "
            + "claim_count INT NOT NULL DEFAULT 1, "
            + "PRIMARY KEY (uuid, kit_name)"
            + ");";

    private static final String DDL_USER_UTILITY = "CREATE TABLE IF NOT EXISTS " + USER_UTILITY_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "god_mode INT NOT NULL DEFAULT 0, "
            + "fly_enabled INT NOT NULL DEFAULT 0, "
            + "walk_speed DOUBLE NOT NULL DEFAULT 0.1, "
            + "fly_speed DOUBLE NOT NULL DEFAULT 0.05, "
            + "powertools_json TEXT, "
            + "powertool_enabled INT NOT NULL DEFAULT 1, "
            + "updated_at_ms BIGINT NOT NULL"
            + ");";

    public record KitRow(
            String name,
            long cooldownSeconds,
            boolean oneTime,
            boolean firstJoin,
            String itemsSnbt,
            String createdBy,
            long updatedAtMs
    ) {
    }

    public record KitClaimRow(UUID uuid, String kitName, long lastClaimMs, int claimCount) {
    }

    private static final String DDL_USER_ECONOMY = "CREATE TABLE IF NOT EXISTS " + USER_ECONOMY_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "pay_toggle INT NOT NULL DEFAULT 1, "
            + "pay_confirm INT NOT NULL DEFAULT 0, "
            + "updated_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_SIGNS = "CREATE TABLE IF NOT EXISTS " + SIGNS_TABLE + " ("
            + "world_id VARCHAR(128) NOT NULL, "
            + "x INT NOT NULL, "
            + "y INT NOT NULL, "
            + "z INT NOT NULL, "
            + "sign_type VARCHAR(32) NOT NULL, "
            + "creator_uuid VARCHAR(36) NOT NULL, "
            + "creator_name VARCHAR(64) NOT NULL, "
            + "line1 VARCHAR(128) NOT NULL, "
            + "line2 VARCHAR(128) NOT NULL, "
            + "line3 VARCHAR(128) NOT NULL, "
            + "line4 VARCHAR(128) NOT NULL, "
            + "created_at_ms BIGINT NOT NULL, "
            + "PRIMARY KEY (world_id, x, y, z)"
            + ");";

    private static final String DDL_DISCORD_LINKS = "CREATE TABLE IF NOT EXISTS " + DISCORD_LINKS_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "discord_id VARCHAR(32) NOT NULL UNIQUE, "
            + "discord_tag VARCHAR(64), "
            + "linked_at_ms BIGINT NOT NULL"
            + ");";

    public record DiscordLinkRow(UUID uuid, String discordId, String discordTag, long linkedAtMs) {
    }

    private static final String DDL_DISCORD_LINK_REWARDS = "CREATE TABLE IF NOT EXISTS " + DISCORD_LINK_REWARDS_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "discord_id VARCHAR(32) NOT NULL UNIQUE, "
            + "claimed_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_DISCORD_PENDING_REWARDS = "CREATE TABLE IF NOT EXISTS " + DISCORD_PENDING_REWARDS_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "discord_id VARCHAR(32) NOT NULL, "
            + "currency VARCHAR(64), "
            + "amount VARCHAR(64), "
            + "kit_name VARCHAR(64), "
            + "queued_at_ms BIGINT NOT NULL"
            + ");";

    public record DiscordPendingRewardRow(
            UUID uuid,
            String discordId,
            String currency,
            String amount,
            String kitName,
            long queuedAtMs
    ) {
    }

    private static final String DDL_USER_CI_CONFIRM = "CREATE TABLE IF NOT EXISTS " + USER_CI_CONFIRM_TABLE + " ("
            + "uuid VARCHAR(36) PRIMARY KEY, "
            + "ci_confirm INT NOT NULL DEFAULT 0, "
            + "updated_at_ms BIGINT NOT NULL"
            + ");";

    private static final String DDL_REWARD_CHESTS = "CREATE TABLE IF NOT EXISTS " + REWARD_CHESTS_TABLE + " ("
            + "world VARCHAR(128) NOT NULL, "
            + "x INT NOT NULL, "
            + "y INT NOT NULL, "
            + "z INT NOT NULL, "
            + "track_or_hub VARCHAR(16) NOT NULL, "
            + "PRIMARY KEY (world, x, y, z)"
            + ");";

    private static final String DDL_REWARD_STATS = "CREATE TABLE IF NOT EXISTS " + REWARD_STATS_TABLE + " ("
            + "stat_date VARCHAR(16) NOT NULL, "
            + "track VARCHAR(16) NOT NULL, "
            + "claim_count INT NOT NULL DEFAULT 0, "
            + "PRIMARY KEY (stat_date, track)"
            + ");";

    private static final String DDL_CRATE_KEYS = "CREATE TABLE IF NOT EXISTS " + CRATE_KEYS_TABLE + " ("
            + "uuid VARCHAR(36) NOT NULL, "
            + "crate_id VARCHAR(48) NOT NULL, "
            + "amount INT NOT NULL DEFAULT 0, "
            + "total_opened INT NOT NULL DEFAULT 0, "
            + "pity_counter INT NOT NULL DEFAULT 0, "
            + "PRIMARY KEY (uuid, crate_id)"
            + ");";

    private static final String DDL_CRATE_LOCATIONS = "CREATE TABLE IF NOT EXISTS " + CRATE_LOCATIONS_TABLE + " ("
            + "world VARCHAR(128) NOT NULL, "
            + "x INT NOT NULL, "
            + "y INT NOT NULL, "
            + "z INT NOT NULL, "
            + "crate_id VARCHAR(48) NOT NULL, "
            + "PRIMARY KEY (world, x, y, z)"
            + ");";

    private static final String DDL_CRATE_WIN_COUNTS = "CREATE TABLE IF NOT EXISTS " + CRATE_WIN_COUNTS_TABLE + " ("
            + "uuid VARCHAR(36) NOT NULL, "
            + "crate_id VARCHAR(48) NOT NULL, "
            + "reward_id VARCHAR(64) NOT NULL, "
            + "win_count INT NOT NULL DEFAULT 0, "
            + "PRIMARY KEY (uuid, crate_id, reward_id)"
            + ");";

    public record UserEconomyRow(UUID uuid, boolean payToggle, boolean payConfirm, long updatedAtMs) {
    }

    public record KnownUserEntry(UUID uuid, String username) {
    }

    public record SignRow(
            String worldId,
            int x,
            int y,
            int z,
            String signType,
            UUID creatorUuid,
            String creatorName,
            String line1,
            String line2,
            String line3,
            String line4,
            long createdAtMs
    ) {
    }

    public record UserUtilityRow(
            UUID uuid,
            boolean godMode,
            boolean flyEnabled,
            double walkSpeed,
            double flySpeed,
            String powerToolsJson,
            boolean powerToolEnabled,
            long updatedAtMs
    ) {
    }

    private EssentialsDatabase() {
    }

    public enum LoadStatus {
        FOUND,
        NOT_FOUND,
        DB_ERROR
    }

    public record UserLoadResult(LoadStatus status, UserData userData) {
    }

    public static boolean init() {
        if (!DatabaseManager.isAvailable()) {
            LOGGER.warn("[RareCandyEssentials] RareCandyAPI DatabaseManager unavailable; running without persistent DB.");
            return false;
        }
        if (MIGRATIONS_REGISTERED.compareAndSet(false, true)) {
            DatabaseManager.registerMigration(MOD_ID, 1, "create_rce_users", DDL_USERS);
            DatabaseManager.registerMigration(MOD_ID, 2, "create_rce_spawns", DDL_SPAWNS);
            DatabaseManager.registerMigration(MOD_ID, 3, "create_rce_homes", DDL_HOMES);
            DatabaseManager.registerMigration(MOD_ID, 4, "create_rce_warps", DDL_WARPS);
            DatabaseManager.registerMigration(MOD_ID, 5, "create_rce_user_social", DDL_USER_SOCIAL);
            DatabaseManager.registerMigration(MOD_ID, 6, "create_rce_ignores", DDL_IGNORES);
            DatabaseManager.registerMigration(MOD_ID, 7, "create_rce_mail", buildMailDdl());
            DatabaseManager.registerMigration(MOD_ID, 8, "create_rce_punishments", buildPunishmentsDdl());
            DatabaseManager.registerMigration(MOD_ID, 9, "create_rce_jails", DDL_JAILS);
            DatabaseManager.registerMigration(MOD_ID, 10, "create_rce_vanish_state", DDL_VANISH);
            DatabaseManager.registerMigration(MOD_ID, 11, "create_rce_kits", DDL_KITS);
            DatabaseManager.registerMigration(MOD_ID, 12, "create_rce_kit_claims", DDL_KIT_CLAIMS);
            DatabaseManager.registerMigration(MOD_ID, 13, "create_rce_user_utility", DDL_USER_UTILITY);
            DatabaseManager.registerMigration(MOD_ID, 14, "create_rce_user_economy", DDL_USER_ECONOMY);
            DatabaseManager.registerMigration(MOD_ID, 15, "create_rce_signs", DDL_SIGNS);
            DatabaseManager.registerMigration(MOD_ID, 16, "create_rce_discord_links", DDL_DISCORD_LINKS);
            DatabaseManager.registerMigration(MOD_ID, 17, "create_rce_discord_link_rewards", DDL_DISCORD_LINK_REWARDS);
            DatabaseManager.registerMigration(MOD_ID, 18, "create_rce_user_ci_confirm", DDL_USER_CI_CONFIRM);
            DatabaseManager.registerMigration(MOD_ID, 19, "ensure_rce_users_last_location", "SELECT 1;");
            DatabaseManager.registerMigration(MOD_ID, 20, "create_rce_discord_pending_rewards", DDL_DISCORD_PENDING_REWARDS);
            DatabaseManager.registerMigration(MOD_ID, 21, "ensure_rce_punishments_litebans_columns", "SELECT 1;");
            DatabaseManager.registerMigration(MOD_ID, 22, "create_rce_ip_history", buildIpHistoryDdl());
            DatabaseManager.registerMigration(MOD_ID, 23, "create_rce_reward_progress", buildRewardProgressDdl());
            DatabaseManager.registerMigration(MOD_ID, 24, "create_rce_reward_chests", DDL_REWARD_CHESTS);
            DatabaseManager.registerMigration(MOD_ID, 25, "create_rce_reward_stats", DDL_REWARD_STATS);
            DatabaseManager.registerMigration(MOD_ID, 26, "create_rce_crate_keys", DDL_CRATE_KEYS);
            DatabaseManager.registerMigration(MOD_ID, 27, "create_rce_crate_locations", DDL_CRATE_LOCATIONS);
            DatabaseManager.registerMigration(MOD_ID, 28, "create_rce_crate_history", buildCrateHistoryDdl());
            DatabaseManager.registerMigration(MOD_ID, 29, "create_rce_crate_pending_claims", buildCratePendingDdl());
            DatabaseManager.registerMigration(MOD_ID, 30, "create_rce_crate_win_counts", DDL_CRATE_WIN_COUNTS);
            DatabaseManager.registerMigration(MOD_ID, 31, "create_rce_ip_allowlist", DDL_IP_ALLOWLIST);
            DatabaseManager.registerMigration(MOD_ID, 32, "create_rce_kit_unlocks", DDL_KIT_UNLOCKS);
            DatabaseManager.registerMigration(MOD_ID, 33, "create_rce_reward_ip_claims", DDL_REWARD_IP_CLAIMS);
            DatabaseManager.registerMigration(MOD_ID, 34, "create_rce_crate_milestones_claimed", DDL_CRATE_MILESTONES);
            DatabaseManager.registerMigration(MOD_ID, 35, "create_rce_crate_global_limits", DDL_CRATE_GLOBAL_LIMITS);
            DatabaseManager.registerMigration(MOD_ID, 36, "create_rce_crate_spent_serials", DDL_CRATE_SPENT_SERIALS);
        }
        try {
            if (DatabaseManager.isSQLite()) {
                applySqlitePragmas();
            }
            boolean applied = DatabaseManager.applyMigrations(MOD_ID);
            if (applied) {
                ensureUsersLastLocationColumns();
                ensurePunishmentColumnsAndIndexes();
                migrateLegacyPunishmentTablesIfPresent();
            }
            INITIALIZED.set(applied);
            if (!applied) {
                LOGGER.error("[RareCandyEssentials] Failed to apply database migrations.");
            }
            return applied;
        } catch (Exception ex) {
            INITIALIZED.set(false);
            LOGGER.error("[RareCandyEssentials] Error during database initialization: {}", ex.getMessage(), ex);
            return false;
        }
    }

    public static void resetState() {
        INITIALIZED.set(false);
    }

    private static void ensureUsersLastLocationColumns() {
        if (!DatabaseManager.isAvailable()) {
            return;
        }
        String[][] columns = {
                {"last_world", "VARCHAR(128)"},
                {"last_x", "DOUBLE NOT NULL DEFAULT 0"},
                {"last_y", "DOUBLE NOT NULL DEFAULT 0"},
                {"last_z", "DOUBLE NOT NULL DEFAULT 0"},
                {"last_yaw", "REAL NOT NULL DEFAULT 0"},
                {"last_pitch", "REAL NOT NULL DEFAULT 0"}
        };
        try (Connection conn = DatabaseManager.getConnection()) {
            for (String[] col : columns) {
                String colName = col[0];
                String colDef = col[1];
                if (columnExists(conn, USERS_TABLE, colName)) {
                    continue;
                }
                String alterSql = "ALTER TABLE " + USERS_TABLE + " ADD COLUMN " + colName + " " + colDef;
                try (PreparedStatement stmt = conn.prepareStatement(alterSql)) {
                    stmt.executeUpdate();
                    LOGGER.info("[RareCandyEssentials] Added missing column {}.{} (migration v19).", USERS_TABLE, colName);
                }
            }
        } catch (SQLException ex) {
            LOGGER.warn("[RareCandyEssentials] Could not verify {} last_location columns: {}", USERS_TABLE, ex.getMessage());
        }
    }

    private static boolean columnExists(Connection conn, String tableName, String columnName) {
        try {
            if (DatabaseManager.isSQLite()) {
                try (PreparedStatement stmt = conn.prepareStatement("PRAGMA table_info(" + tableName + ")");
                     ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        if (columnName.equalsIgnoreCase(rs.getString("name"))) {
                            return true;
                        }
                    }
                }
                return false;
            }
            try (ResultSet rs = conn.getMetaData().getColumns(conn.getCatalog(), null, tableName, columnName)) {
                return rs.next();
            }
        } catch (SQLException ex) {
            LOGGER.warn("[RareCandyEssentials] Column existence check failed for {}.{}: {}", tableName, columnName, ex.getMessage());
            return true;
        }
    }

    public static boolean updateLastLocation(UUID uuid, String worldId, double x, double y, double z, float yaw, float pitch) {
        if (uuid == null || worldId == null || worldId.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "UPDATE " + USERS_TABLE + " SET last_world = ?, last_x = ?, last_y = ?, last_z = ?, last_yaw = ?, last_pitch = ?, "
                + "logout_world = ?, logout_x = ?, logout_y = ?, logout_z = ?, logout_yaw = ?, logout_pitch = ? WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(worldId, 128));
            stmt.setDouble(2, x);
            stmt.setDouble(3, y);
            stmt.setDouble(4, z);
            stmt.setFloat(5, yaw);
            stmt.setFloat(6, pitch);
            stmt.setString(7, truncate(worldId, 128));
            stmt.setDouble(8, x);
            stmt.setDouble(9, y);
            stmt.setDouble(10, z);
            stmt.setFloat(11, yaw);
            stmt.setFloat(12, pitch);
            stmt.setString(13, uuid.toString());
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to update last location for {}: {}", uuid, ex.getMessage());
            return false;
        }
    }

    public static Optional<StoredLocation> findLastLocation(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT last_world, last_x, last_y, last_z, last_yaw, last_pitch, "
                + "logout_world, logout_x, logout_y, logout_z, logout_yaw, logout_pitch "
                + "FROM " + USERS_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                String logoutWorld = rs.getString("logout_world");
                if (logoutWorld != null && !logoutWorld.isBlank()) {
                    StoredLocation loc = new StoredLocation(
                            logoutWorld,
                            rs.getDouble("logout_x"),
                            rs.getDouble("logout_y"),
                            rs.getDouble("logout_z"),
                            rs.getFloat("logout_yaw"),
                            rs.getFloat("logout_pitch")
                    );
                    if (loc.isValid()) {
                        return Optional.of(loc);
                    }
                }
                String lastWorld = rs.getString("last_world");
                if (lastWorld != null && !lastWorld.isBlank()) {
                    StoredLocation loc = new StoredLocation(
                            lastWorld,
                            rs.getDouble("last_x"),
                            rs.getDouble("last_y"),
                            rs.getDouble("last_z"),
                            rs.getFloat("last_yaw"),
                            rs.getFloat("last_pitch")
                    );
                    if (loc.isValid()) {
                        return Optional.of(loc);
                    }
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to read last location for {}: {}", uuid, ex.getMessage());
        }
        return Optional.empty();
    }

    public static List<KnownUserEntry> findUsersByPrefix(String prefix, int limit) {
        List<KnownUserEntry> list = new ArrayList<>();
        if (prefix == null || prefix.isBlank() || limit <= 0 || !DatabaseManager.isAvailable()) {
            return list;
        }
        String sql = "SELECT uuid, username FROM " + USERS_TABLE
                + " WHERE LOWER(username) LIKE ? ORDER BY last_join_ms DESC LIMIT ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, prefix.trim().toLowerCase(Locale.ROOT) + "%");
            stmt.setInt(2, Math.max(1, Math.min(50, limit)));
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    try {
                        list.add(new KnownUserEntry(UUID.fromString(rs.getString("uuid")), rs.getString("username")));
                    } catch (IllegalArgumentException ex) {
                        LOGGER.warn("[RareCandyEssentials] Skipping malformed UUID in rce_users: {}", rs.getString("uuid"));
                    }
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed prefix lookup for '{}': {}", prefix, ex.getMessage());
        }
        return list;
    }

    public static int countUniqueUsers() {
        if (!DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = "SELECT COUNT(*) FROM " + USERS_TABLE;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to count unique users in {}: {}", USERS_TABLE, ex.getMessage());
            return 0;
        }
    }

    public static List<KnownUserEntry> findAllKnownUsers() {
        return loadAllKnownUsersSync();
    }

    public static boolean isInitialized() {
        return INITIALIZED.get() && DatabaseManager.isAvailable();
    }

    public static String getBackendName() {
        if (!DatabaseManager.isAvailable()) {
            return "Offline";
        }
        return DatabaseManager.isSQLite() ? "SQLite" : "MySQL";
    }

    public static CompletableFuture<UserLoadResult> loadUserAsync(UUID uuid) {
        return DatabaseManager.supplyAsyncDbTask(
                () -> loadUserSync(uuid),
                new UserLoadResult(LoadStatus.DB_ERROR, null)
        );
    }

    public static UserLoadResult loadUserSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return new UserLoadResult(LoadStatus.DB_ERROR, null);
        }
        String sql = "SELECT username, first_join_ms, last_join_ms, last_quit_ms, playtime_ms, "
                + "last_world, last_x, last_y, last_z, last_yaw, last_pitch, "
                + "logout_world, logout_x, logout_y, logout_z, logout_yaw, logout_pitch, "
                + "nickname, afk_flag, vanished_flag, muted_until_ms, metadata_json "
                + "FROM " + USERS_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return new UserLoadResult(LoadStatus.NOT_FOUND, null);
                }
                long firstJoin = rs.getLong("first_join_ms");
                String username = rs.getString("username");
                UserData data = new UserData(uuid, username, firstJoin);
                data.setLastJoinMs(rs.getLong("last_join_ms"));
                data.setLastQuitMs(rs.getLong("last_quit_ms"));
                data.setPlaytimeMs(rs.getLong("playtime_ms"));

                String lastWorld = rs.getString("last_world");
                if (lastWorld != null && !lastWorld.isBlank()) {
                    data.setLastLocation(new StoredLocation(
                            lastWorld,
                            rs.getDouble("last_x"),
                            rs.getDouble("last_y"),
                            rs.getDouble("last_z"),
                            rs.getFloat("last_yaw"),
                            rs.getFloat("last_pitch")
                    ));
                }

                String logoutWorld = rs.getString("logout_world");
                if (logoutWorld != null && !logoutWorld.isBlank()) {
                    data.setLogoutLocation(new StoredLocation(
                            logoutWorld,
                            rs.getDouble("logout_x"),
                            rs.getDouble("logout_y"),
                            rs.getDouble("logout_z"),
                            rs.getFloat("logout_yaw"),
                            rs.getFloat("logout_pitch")
                    ));
                }

                data.setNickname(rs.getString("nickname"));
                data.setAfk(rs.getInt("afk_flag") != 0);
                data.setVanished(rs.getInt("vanished_flag") != 0);
                data.setMutedUntilMs(rs.getLong("muted_until_ms"));
                data.setMetadataJson(rs.getString("metadata_json"));
                data.clearDirty();
                return new UserLoadResult(LoadStatus.FOUND, data);
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load user {}: {}", uuid, ex.getMessage());
            return new UserLoadResult(LoadStatus.DB_ERROR, null);
        }
    }

    public static Optional<UUID> findUserUuidByNameSync(String username) {
        if (username == null || username.isBlank() || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT uuid FROM " + USERS_TABLE + " WHERE LOWER(username) = ? ORDER BY last_join_ms DESC LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, username.trim().toLowerCase(Locale.ROOT));
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(UUID.fromString(rs.getString("uuid")));
                }
            }
        } catch (SQLException | IllegalArgumentException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to resolve UUID for username '{}': {}", username, ex.getMessage());
        }
        return Optional.empty();
    }

    public static CompletableFuture<Void> saveUserAsync(UserData data) {
        if (data == null) {
            return CompletableFuture.completedFuture(null);
        }
        UserData snapshot = data.copySnapshot();
        return DatabaseManager.runAsyncDbTask(() -> saveUserSync(snapshot));
    }

    public static boolean saveUserSync(UserData data) {
        if (data == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite() ? buildSqliteUserUpsert() : buildMysqlUserUpsert();
        StoredLocation last = data.getLastLocation();
        StoredLocation logout = data.getLogoutLocation();

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, data.getUuid().toString());
            stmt.setString(2, truncate(data.getUsername(), 32));
            stmt.setLong(3, data.getFirstJoinMs());
            stmt.setLong(4, data.getLastJoinMs());
            stmt.setLong(5, data.getLastQuitMs());
            stmt.setLong(6, data.getPlaytimeMs());
            bindLocation(stmt, 7, last);
            bindLocation(stmt, 13, logout);
            stmt.setString(19, truncateNullable(data.getNickname(), 128));
            stmt.setInt(20, data.isAfk() ? 1 : 0);
            stmt.setInt(21, data.isVanished() ? 1 : 0);
            stmt.setLong(22, data.getMutedUntilMs());
            stmt.setString(23, data.getMetadataJson());
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save user {}: {}", data.getUuid(), ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> saveSpawnAsync(String group, StoredLocation location, String updatedBy, long updatedAtMs) {
        return DatabaseManager.runAsyncDbTask(() -> saveSpawnSync(group, location, updatedBy, updatedAtMs));
    }

    public static boolean saveSpawnSync(String group, StoredLocation location, String updatedBy, long updatedAtMs) {
        if (group == null || group.isBlank() || location == null || !location.isValid() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalizedGroup = group.trim().toLowerCase(Locale.ROOT);
        String sql = DatabaseManager.isSQLite() ? buildSqliteSpawnUpsert() : buildMysqlSpawnUpsert();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(normalizedGroup, 64));
            stmt.setString(2, truncate(location.worldId(), 128));
            stmt.setDouble(3, location.x());
            stmt.setDouble(4, location.y());
            stmt.setDouble(5, location.z());
            stmt.setFloat(6, location.yaw());
            stmt.setFloat(7, location.pitch());
            stmt.setString(8, truncate(updatedBy != null ? updatedBy : "Console", 64));
            stmt.setLong(9, updatedAtMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save spawn '{}': {}", normalizedGroup, ex.getMessage());
            return false;
        }
    }

    public static Map<String, StoredLocation> loadAllSpawnsSync() {
        Map<String, StoredLocation> result = new LinkedHashMap<>();
        if (!DatabaseManager.isAvailable()) {
            return result;
        }
        String sql = "SELECT spawn_group, world_id, x, y, z, yaw, pitch FROM " + SPAWNS_TABLE;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                String group = rs.getString("spawn_group");
                StoredLocation location = readLocation(rs);
                if (group != null && !group.isBlank() && location.isValid()) {
                    result.put(group.trim().toLowerCase(Locale.ROOT), location);
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load spawns from database: {}", ex.getMessage());
        }
        return result;
    }

    public static CompletableFuture<Map<String, StoredLocation>> loadHomesForUserAsync(UUID uuid) {
        return DatabaseManager.supplyAsyncDbTask(() -> loadHomesForUserSync(uuid), new LinkedHashMap<>());
    }

    public static Map<String, StoredLocation> loadHomesForUserSync(UUID uuid) {
        Map<String, StoredLocation> homes = new LinkedHashMap<>();
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return homes;
        }
        String sql = "SELECT home_name, world_id, x, y, z, yaw, pitch FROM " + HOMES_TABLE
                + " WHERE uuid = ? ORDER BY home_name ASC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String name = rs.getString("home_name");
                    StoredLocation location = readLocation(rs);
                    if (name != null && !name.isBlank() && location.isValid()) {
                        homes.put(name.trim().toLowerCase(Locale.ROOT), location);
                    }
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load homes for {}: {}", uuid, ex.getMessage());
        }
        return homes;
    }

    public static CompletableFuture<Void> saveHomeAsync(UUID uuid, String homeName, StoredLocation location, long nowMs) {
        return DatabaseManager.runAsyncDbTask(() -> saveHomeSync(uuid, homeName, location, nowMs));
    }

    public static boolean saveHomeSync(UUID uuid, String homeName, StoredLocation location, long nowMs) {
        if (uuid == null || homeName == null || homeName.isBlank()
                || location == null || !location.isValid() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalized = homeName.trim().toLowerCase(Locale.ROOT);
        String sql = DatabaseManager.isSQLite() ? buildSqliteHomeUpsert() : buildMysqlHomeUpsert();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(normalized, 32));
            stmt.setString(3, truncate(location.worldId(), 128));
            stmt.setDouble(4, location.x());
            stmt.setDouble(5, location.y());
            stmt.setDouble(6, location.z());
            stmt.setFloat(7, location.yaw());
            stmt.setFloat(8, location.pitch());
            stmt.setLong(9, nowMs);
            stmt.setLong(10, nowMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save home '{}' for {}: {}", normalized, uuid, ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> deleteHomeAsync(UUID uuid, String homeName) {
        return DatabaseManager.runAsyncDbTask(() -> deleteHomeSync(uuid, homeName));
    }

    public static boolean deleteHomeSync(UUID uuid, String homeName) {
        if (uuid == null || homeName == null || homeName.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalized = homeName.trim().toLowerCase(Locale.ROOT);
        String sql = "DELETE FROM " + HOMES_TABLE + " WHERE uuid = ? AND home_name = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, normalized);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to delete home '{}' for {}: {}", normalized, uuid, ex.getMessage());
            return false;
        }
    }

    public static Map<String, StoredLocation> loadAllWarpsSync() {
        Map<String, StoredLocation> warps = new LinkedHashMap<>();
        if (!DatabaseManager.isAvailable()) {
            return warps;
        }
        String sql = "SELECT warp_name, world_id, x, y, z, yaw, pitch FROM " + WARPS_TABLE + " ORDER BY warp_name ASC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("warp_name");
                StoredLocation location = readLocation(rs);
                if (name != null && !name.isBlank() && location.isValid()) {
                    warps.put(name.trim().toLowerCase(Locale.ROOT), location);
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load warps from database: {}", ex.getMessage());
        }
        return warps;
    }

    public static CompletableFuture<Void> saveWarpAsync(String warpName, StoredLocation location, String createdBy, long updatedAtMs) {
        return DatabaseManager.runAsyncDbTask(() -> saveWarpSync(warpName, location, createdBy, updatedAtMs));
    }

    public static boolean saveWarpSync(String warpName, StoredLocation location, String createdBy, long updatedAtMs) {
        if (warpName == null || warpName.isBlank() || location == null || !location.isValid() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalized = warpName.trim().toLowerCase(Locale.ROOT);
        String sql = DatabaseManager.isSQLite() ? buildSqliteWarpUpsert() : buildMysqlWarpUpsert();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(normalized, 32));
            stmt.setString(2, truncate(location.worldId(), 128));
            stmt.setDouble(3, location.x());
            stmt.setDouble(4, location.y());
            stmt.setDouble(5, location.z());
            stmt.setFloat(6, location.yaw());
            stmt.setFloat(7, location.pitch());
            stmt.setString(8, truncate(createdBy != null ? createdBy : "Console", 64));
            stmt.setLong(9, updatedAtMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save warp '{}': {}", normalized, ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> deleteWarpAsync(String warpName) {
        return DatabaseManager.runAsyncDbTask(() -> deleteWarpSync(warpName));
    }

    public static boolean deleteWarpSync(String warpName) {
        if (warpName == null || warpName.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalized = warpName.trim().toLowerCase(Locale.ROOT);
        String sql = "DELETE FROM " + WARPS_TABLE + " WHERE warp_name = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, normalized);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to delete warp '{}': {}", normalized, ex.getMessage());
            return false;
        }
    }

    private static StoredLocation readLocation(ResultSet rs) throws SQLException {
        return new StoredLocation(
                rs.getString("world_id"),
                rs.getDouble("x"),
                rs.getDouble("y"),
                rs.getDouble("z"),
                rs.getFloat("yaw"),
                rs.getFloat("pitch")
        );
    }

    private static String buildSqliteUserUpsert() {
        return "INSERT INTO " + USERS_TABLE + " ("
                + "uuid, username, first_join_ms, last_join_ms, last_quit_ms, playtime_ms, "
                + "last_world, last_x, last_y, last_z, last_yaw, last_pitch, "
                + "logout_world, logout_x, logout_y, logout_z, logout_yaw, logout_pitch, "
                + "nickname, afk_flag, vanished_flag, muted_until_ms, metadata_json"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "ON CONFLICT(uuid) DO UPDATE SET "
                + "username=excluded.username, first_join_ms=excluded.first_join_ms, "
                + "last_join_ms=excluded.last_join_ms, last_quit_ms=excluded.last_quit_ms, "
                + "playtime_ms=excluded.playtime_ms, "
                + "last_world=excluded.last_world, last_x=excluded.last_x, last_y=excluded.last_y, "
                + "last_z=excluded.last_z, last_yaw=excluded.last_yaw, last_pitch=excluded.last_pitch, "
                + "logout_world=excluded.logout_world, logout_x=excluded.logout_x, logout_y=excluded.logout_y, "
                + "logout_z=excluded.logout_z, logout_yaw=excluded.logout_yaw, logout_pitch=excluded.logout_pitch, "
                + "nickname=excluded.nickname, afk_flag=excluded.afk_flag, "
                + "vanished_flag=excluded.vanished_flag, muted_until_ms=excluded.muted_until_ms, "
                + "metadata_json=excluded.metadata_json";
    }

    private static String buildMysqlUserUpsert() {
        return "INSERT INTO " + USERS_TABLE + " ("
                + "uuid, username, first_join_ms, last_join_ms, last_quit_ms, playtime_ms, "
                + "last_world, last_x, last_y, last_z, last_yaw, last_pitch, "
                + "logout_world, logout_x, logout_y, logout_z, logout_yaw, logout_pitch, "
                + "nickname, afk_flag, vanished_flag, muted_until_ms, metadata_json"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE "
                + "username=VALUES(username), first_join_ms=VALUES(first_join_ms), "
                + "last_join_ms=VALUES(last_join_ms), last_quit_ms=VALUES(last_quit_ms), "
                + "playtime_ms=VALUES(playtime_ms), "
                + "last_world=VALUES(last_world), last_x=VALUES(last_x), last_y=VALUES(last_y), "
                + "last_z=VALUES(last_z), last_yaw=VALUES(last_yaw), last_pitch=VALUES(last_pitch), "
                + "logout_world=VALUES(logout_world), logout_x=VALUES(logout_x), logout_y=VALUES(logout_y), "
                + "logout_z=VALUES(logout_z), logout_yaw=VALUES(logout_yaw), logout_pitch=VALUES(logout_pitch), "
                + "nickname=VALUES(nickname), afk_flag=VALUES(afk_flag), "
                + "vanished_flag=VALUES(vanished_flag), muted_until_ms=VALUES(muted_until_ms), "
                + "metadata_json=VALUES(metadata_json)";
    }

    private static String buildSqliteSpawnUpsert() {
        return "INSERT INTO " + SPAWNS_TABLE + " ("
                + "spawn_group, world_id, x, y, z, yaw, pitch, updated_by, updated_at_ms"
                + ") VALUES (?,?,?,?,?,?,?,?,?) "
                + "ON CONFLICT(spawn_group) DO UPDATE SET "
                + "world_id=excluded.world_id, x=excluded.x, y=excluded.y, z=excluded.z, "
                + "yaw=excluded.yaw, pitch=excluded.pitch, updated_by=excluded.updated_by, "
                + "updated_at_ms=excluded.updated_at_ms";
    }

    private static String buildMysqlSpawnUpsert() {
        return "INSERT INTO " + SPAWNS_TABLE + " ("
                + "spawn_group, world_id, x, y, z, yaw, pitch, updated_by, updated_at_ms"
                + ") VALUES (?,?,?,?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE "
                + "world_id=VALUES(world_id), x=VALUES(x), y=VALUES(y), z=VALUES(z), "
                + "yaw=VALUES(yaw), pitch=VALUES(pitch), updated_by=VALUES(updated_by), "
                + "updated_at_ms=VALUES(updated_at_ms)";
    }

    private static String buildSqliteHomeUpsert() {
        return "INSERT INTO " + HOMES_TABLE + " ("
                + "uuid, home_name, world_id, x, y, z, yaw, pitch, created_at_ms, updated_at_ms"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?) "
                + "ON CONFLICT(uuid, home_name) DO UPDATE SET "
                + "world_id=excluded.world_id, x=excluded.x, y=excluded.y, z=excluded.z, "
                + "yaw=excluded.yaw, pitch=excluded.pitch, updated_at_ms=excluded.updated_at_ms";
    }

    private static String buildMysqlHomeUpsert() {
        return "INSERT INTO " + HOMES_TABLE + " ("
                + "uuid, home_name, world_id, x, y, z, yaw, pitch, created_at_ms, updated_at_ms"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE "
                + "world_id=VALUES(world_id), x=VALUES(x), y=VALUES(y), z=VALUES(z), "
                + "yaw=VALUES(yaw), pitch=VALUES(pitch), updated_at_ms=VALUES(updated_at_ms)";
    }

    private static String buildSqliteWarpUpsert() {
        return "INSERT INTO " + WARPS_TABLE + " ("
                + "warp_name, world_id, x, y, z, yaw, pitch, created_by, updated_at_ms"
                + ") VALUES (?,?,?,?,?,?,?,?,?) "
                + "ON CONFLICT(warp_name) DO UPDATE SET "
                + "world_id=excluded.world_id, x=excluded.x, y=excluded.y, z=excluded.z, "
                + "yaw=excluded.yaw, pitch=excluded.pitch, created_by=excluded.created_by, "
                + "updated_at_ms=excluded.updated_at_ms";
    }

    private static String buildMysqlWarpUpsert() {
        return "INSERT INTO " + WARPS_TABLE + " ("
                + "warp_name, world_id, x, y, z, yaw, pitch, created_by, updated_at_ms"
                + ") VALUES (?,?,?,?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE "
                + "world_id=VALUES(world_id), x=VALUES(x), y=VALUES(y), z=VALUES(z), "
                + "yaw=VALUES(yaw), pitch=VALUES(pitch), created_by=VALUES(created_by), "
                + "updated_at_ms=VALUES(updated_at_ms)";
    }

    private static void bindLocation(PreparedStatement stmt, int startIndex, StoredLocation loc) throws SQLException {
        if (loc == null || !loc.isValid()) {
            stmt.setString(startIndex, null);
            stmt.setDouble(startIndex + 1, 0.0);
            stmt.setDouble(startIndex + 2, 0.0);
            stmt.setDouble(startIndex + 3, 0.0);
            stmt.setFloat(startIndex + 4, 0.0f);
            stmt.setFloat(startIndex + 5, 0.0f);
            return;
        }
        stmt.setString(startIndex, truncate(loc.worldId(), 128));
        stmt.setDouble(startIndex + 1, loc.x());
        stmt.setDouble(startIndex + 2, loc.y());
        stmt.setDouble(startIndex + 3, loc.z());
        stmt.setFloat(startIndex + 4, loc.yaw());
        stmt.setFloat(startIndex + 5, loc.pitch());
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static String truncateNullable(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static String buildMailDdl() {
        if (DatabaseManager.isSQLite()) {
            return "CREATE TABLE IF NOT EXISTS " + MAIL_TABLE + " ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "recipient_uuid VARCHAR(36) NOT NULL, "
                    + "sender_uuid VARCHAR(36), "
                    + "sender_name VARCHAR(32) NOT NULL, "
                    + "message TEXT NOT NULL, "
                    + "created_at_ms BIGINT NOT NULL, "
                    + "read_at_ms BIGINT NOT NULL DEFAULT 0"
                    + "); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_mail_recipient ON " + MAIL_TABLE + " (recipient_uuid);";
        }
        return "CREATE TABLE IF NOT EXISTS " + MAIL_TABLE + " ("
                + "id BIGINT PRIMARY KEY AUTO_INCREMENT, "
                + "recipient_uuid VARCHAR(36) NOT NULL, "
                + "sender_uuid VARCHAR(36), "
                + "sender_name VARCHAR(32) NOT NULL, "
                + "message TEXT NOT NULL, "
                + "created_at_ms BIGINT NOT NULL, "
                + "read_at_ms BIGINT NOT NULL DEFAULT 0, "
                + "INDEX idx_rce_mail_recipient (recipient_uuid)"
                + ");";
    }

    public static List<UUID> loadAllUserUuidsSync() {
        List<UUID> uuids = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return uuids;
        }
        String sql = "SELECT uuid FROM " + USERS_TABLE;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                try {
                    uuids.add(UUID.fromString(rs.getString("uuid")));
                } catch (IllegalArgumentException ex) {
                    LOGGER.warn("[RareCandyEssentials] Skipping malformed UUID in {}: {}", USERS_TABLE, ex.getMessage());
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load all user UUIDs: {}", ex.getMessage());
        }
        return uuids;
    }

    public static CompletableFuture<Optional<SocialProfile>> loadSocialProfileAsync(UUID uuid) {
        return DatabaseManager.supplyAsyncDbTask(() -> loadSocialProfileSync(uuid), Optional.empty());
    }

    public static Optional<SocialProfile> loadSocialProfileSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT nickname, msg_toggle, social_spy, updated_at_ms FROM " + USER_SOCIAL_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new SocialProfile(
                        uuid,
                        rs.getString("nickname"),
                        rs.getInt("msg_toggle") != 0,
                        rs.getInt("social_spy") != 0,
                        rs.getLong("updated_at_ms")
                ));
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load social profile for {}: {}", uuid, ex.getMessage());
            return Optional.empty();
        }
    }

    public static CompletableFuture<Void> saveSocialProfileAsync(SocialProfile profile) {
        return DatabaseManager.runAsyncDbTask(() -> saveSocialProfileSync(profile));
    }

    public static boolean saveSocialProfileSync(SocialProfile profile) {
        if (profile == null || profile.uuid() == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + USER_SOCIAL_TABLE + " (uuid, nickname, msg_toggle, social_spy, updated_at_ms) "
                + "VALUES (?,?,?,?,?) ON CONFLICT(uuid) DO UPDATE SET "
                + "nickname=excluded.nickname, msg_toggle=excluded.msg_toggle, "
                + "social_spy=excluded.social_spy, updated_at_ms=excluded.updated_at_ms"
                : "INSERT INTO " + USER_SOCIAL_TABLE + " (uuid, nickname, msg_toggle, social_spy, updated_at_ms) "
                + "VALUES (?,?,?,?,?) ON DUPLICATE KEY UPDATE "
                + "nickname=VALUES(nickname), msg_toggle=VALUES(msg_toggle), "
                + "social_spy=VALUES(social_spy), updated_at_ms=VALUES(updated_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, profile.uuid().toString());
            stmt.setString(2, truncateNullable(profile.nickname(), 128));
            stmt.setInt(3, profile.msgToggle() ? 1 : 0);
            stmt.setInt(4, profile.socialSpy() ? 1 : 0);
            stmt.setLong(5, profile.updatedAtMs());
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save social profile for {}: {}", profile.uuid(), ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Set<UUID>> loadIgnoresAsync(UUID uuid) {
        return DatabaseManager.supplyAsyncDbTask(() -> loadIgnoresSync(uuid), new LinkedHashSet<>());
    }

    public static Set<UUID> loadIgnoresSync(UUID uuid) {
        Set<UUID> result = new LinkedHashSet<>();
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return result;
        }
        String sql = "SELECT ignored_uuid FROM " + IGNORES_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    try {
                        result.add(UUID.fromString(rs.getString("ignored_uuid")));
                    } catch (IllegalArgumentException ex) {
                        LOGGER.warn("[RareCandyEssentials] Skipping malformed ignored UUID for {}: {}", uuid, ex.getMessage());
                    }
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load ignores for {}: {}", uuid, ex.getMessage());
        }
        return result;
    }

    public static CompletableFuture<Void> addIgnoreAsync(UUID uuid, UUID ignoredUuid, long createdAtMs) {
        return DatabaseManager.runAsyncDbTask(() -> addIgnoreSync(uuid, ignoredUuid, createdAtMs));
    }

    public static boolean addIgnoreSync(UUID uuid, UUID ignoredUuid, long createdAtMs) {
        if (uuid == null || ignoredUuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT OR IGNORE INTO " + IGNORES_TABLE + " (uuid, ignored_uuid, created_at_ms) VALUES (?,?,?)"
                : "INSERT IGNORE INTO " + IGNORES_TABLE + " (uuid, ignored_uuid, created_at_ms) VALUES (?,?,?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, ignoredUuid.toString());
            stmt.setLong(3, createdAtMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to add ignore ({} -> {}): {}", uuid, ignoredUuid, ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> removeIgnoreAsync(UUID uuid, UUID ignoredUuid) {
        return DatabaseManager.runAsyncDbTask(() -> removeIgnoreSync(uuid, ignoredUuid));
    }

    public static boolean removeIgnoreSync(UUID uuid, UUID ignoredUuid) {
        if (uuid == null || ignoredUuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "DELETE FROM " + IGNORES_TABLE + " WHERE uuid = ? AND ignored_uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, ignoredUuid.toString());
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to remove ignore ({} -> {}): {}", uuid, ignoredUuid, ex.getMessage());
            return false;
        }
    }

    public static int countMailSync(UUID recipientUuid) {
        if (recipientUuid == null || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = "SELECT COUNT(*) FROM " + MAIL_TABLE + " WHERE recipient_uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, recipientUuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to count mail for {}: {}", recipientUuid, ex.getMessage());
            return 0;
        }
    }

    public static CompletableFuture<Integer> countUnreadMailAsync(UUID recipientUuid) {
        return DatabaseManager.supplyAsyncDbTask(() -> countUnreadMailSync(recipientUuid), 0);
    }

    public static int countUnreadMailSync(UUID recipientUuid) {
        if (recipientUuid == null || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = "SELECT COUNT(*) FROM " + MAIL_TABLE + " WHERE recipient_uuid = ? AND read_at_ms = 0";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, recipientUuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to count unread mail for {}: {}", recipientUuid, ex.getMessage());
            return 0;
        }
    }

    public static boolean insertMailSync(UUID recipientUuid, UUID senderUuid, String senderName, String message, long createdAtMs) {
        if (recipientUuid == null || message == null || message.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "INSERT INTO " + MAIL_TABLE
                + " (recipient_uuid, sender_uuid, sender_name, message, created_at_ms, read_at_ms) VALUES (?,?,?,?,?,0)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, recipientUuid.toString());
            stmt.setString(2, senderUuid != null ? senderUuid.toString() : null);
            stmt.setString(3, truncate(senderName != null ? senderName : "Console", 32));
            stmt.setString(4, message);
            stmt.setLong(5, createdAtMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to insert mail for {}: {}", recipientUuid, ex.getMessage());
            return false;
        }
    }

    public static List<MailRecord> loadMailSync(UUID recipientUuid) {
        List<MailRecord> list = new ArrayList<>();
        if (recipientUuid == null || !DatabaseManager.isAvailable()) {
            return list;
        }
        String sql = "SELECT id, recipient_uuid, sender_uuid, sender_name, message, created_at_ms, read_at_ms FROM "
                + MAIL_TABLE + " WHERE recipient_uuid = ? ORDER BY created_at_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, recipientUuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String sUuid = rs.getString("sender_uuid");
                    UUID parsedSender = null;
                    if (sUuid != null && !sUuid.isBlank()) {
                        try {
                            parsedSender = UUID.fromString(sUuid);
                        } catch (IllegalArgumentException ex) {
                            LOGGER.warn("[RareCandyEssentials] Malformed sender_uuid in mail row {}: {}", rs.getLong("id"), ex.getMessage());
                        }
                    }
                    list.add(new MailRecord(
                            rs.getLong("id"),
                            recipientUuid,
                            parsedSender,
                            rs.getString("sender_name"),
                            rs.getString("message"),
                            rs.getLong("created_at_ms"),
                            rs.getLong("read_at_ms")
                    ));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load mail for {}: {}", recipientUuid, ex.getMessage());
        }
        return list;
    }

    public static void markMailReadSync(UUID recipientUuid, long readAtMs) {
        if (recipientUuid == null || !DatabaseManager.isAvailable()) {
            return;
        }
        String sql = "UPDATE " + MAIL_TABLE + " SET read_at_ms = ? WHERE recipient_uuid = ? AND read_at_ms = 0";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setLong(1, readAtMs);
            stmt.setString(2, recipientUuid.toString());
            stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to mark mail read for {}: {}", recipientUuid, ex.getMessage());
        }
    }

    public static int clearMailSync(UUID recipientUuid) {
        if (recipientUuid == null || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = "DELETE FROM " + MAIL_TABLE + " WHERE recipient_uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, recipientUuid.toString());
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to clear mail for {}: {}", recipientUuid, ex.getMessage());
            return 0;
        }
    }

    private static String buildPunishmentsDdl() {
        if (DatabaseManager.isSQLite()) {
            return "CREATE TABLE IF NOT EXISTS " + PUNISHMENTS_TABLE + " ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "punishment_type VARCHAR(16) NOT NULL, "
                    + "target_uuid VARCHAR(36), "
                    + "target_name VARCHAR(32) NOT NULL, "
                    + "target_ip VARCHAR(64), "
                    + "actor_uuid VARCHAR(36), "
                    + "actor_name VARCHAR(64) NOT NULL, "
                    + "reason TEXT NOT NULL, "
                    + "created_at_ms BIGINT NOT NULL, "
                    + "expires_at_ms BIGINT NOT NULL DEFAULT 0, "
                    + "active INT NOT NULL DEFAULT 1, "
                    + "revoked_by VARCHAR(64), "
                    + "revoked_at_ms BIGINT NOT NULL DEFAULT 0, "
                    + "extra_data TEXT"
                    + "); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_pun_target ON " + PUNISHMENTS_TABLE + " (target_uuid); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_pun_ip ON " + PUNISHMENTS_TABLE + " (target_ip); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_pun_active ON " + PUNISHMENTS_TABLE + " (active);";
        }
        return "CREATE TABLE IF NOT EXISTS " + PUNISHMENTS_TABLE + " ("
                + "id BIGINT PRIMARY KEY AUTO_INCREMENT, "
                + "punishment_type VARCHAR(16) NOT NULL, "
                + "target_uuid VARCHAR(36), "
                + "target_name VARCHAR(32) NOT NULL, "
                + "target_ip VARCHAR(64), "
                + "actor_uuid VARCHAR(36), "
                + "actor_name VARCHAR(64) NOT NULL, "
                + "reason TEXT NOT NULL, "
                + "created_at_ms BIGINT NOT NULL, "
                + "expires_at_ms BIGINT NOT NULL DEFAULT 0, "
                + "active INT NOT NULL DEFAULT 1, "
                + "revoked_by VARCHAR(64), "
                + "revoked_at_ms BIGINT NOT NULL DEFAULT 0, "
                + "extra_data TEXT, "
                + "INDEX idx_rce_pun_target (target_uuid), "
                + "INDEX idx_rce_pun_ip (target_ip), "
                + "INDEX idx_rce_pun_active (active)"
                + ");";
    }

    public static long insertPunishmentSync(
            String type,
            UUID targetUuid,
            String targetName,
            String targetIp,
            UUID actorUuid,
            String actorName,
            String reason,
            long createdAtMs,
            long expiresAtMs,
            boolean active,
            String extraData
    ) {
        return insertPunishmentSync(
                type, targetUuid, targetName, targetIp, actorUuid, actorName,
                reason, createdAtMs, expiresAtMs, active, extraData, null, false, false
        );
    }

    public static long insertPunishmentSync(
            String type,
            UUID targetUuid,
            String targetName,
            String targetIp,
            UUID actorUuid,
            String actorName,
            String reason,
            long createdAtMs,
            long expiresAtMs,
            boolean active,
            String extraData,
            String templateId,
            boolean silent,
            boolean ipScope
    ) {
        if (!DatabaseManager.isAvailable() || type == null || targetName == null) {
            return -1L;
        }
        String sql = "INSERT INTO " + PUNISHMENTS_TABLE + " ("
                + "punishment_type, target_uuid, target_name, target_ip, actor_uuid, actor_name, "
                + "reason, created_at_ms, expires_at_ms, active, revoked_by, revoked_at_ms, extra_data, "
                + "template_id, silent, ip_scope, removed_reason"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,NULL,0,?,?,?,?,NULL)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            stmt.setString(1, truncate(type.toUpperCase(Locale.ROOT), 16));
            stmt.setString(2, targetUuid != null ? targetUuid.toString() : null);
            stmt.setString(3, truncate(targetName, 32));
            stmt.setString(4, truncateNullable(targetIp, 64));
            stmt.setString(5, actorUuid != null ? actorUuid.toString() : null);
            stmt.setString(6, truncate(actorName != null ? actorName : "Console", 64));
            stmt.setString(7, reason != null ? reason : "");
            stmt.setLong(8, createdAtMs);
            stmt.setLong(9, Math.max(0L, expiresAtMs));
            stmt.setInt(10, active ? 1 : 0);
            stmt.setString(11, extraData);
            stmt.setString(12, truncateNullable(templateId, 64));
            stmt.setInt(13, silent ? 1 : 0);
            stmt.setInt(14, ipScope ? 1 : 0);
            stmt.executeUpdate();
            try (ResultSet keys = stmt.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 1L;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to insert punishment {} for {}: {}", type, targetName, ex.getMessage());
            return -1L;
        }
    }

    private static String buildIpHistoryDdl() {
        if (DatabaseManager.isSQLite()) {
            return "CREATE TABLE IF NOT EXISTS " + IP_HISTORY_TABLE + " ("
                    + "uuid VARCHAR(36) NOT NULL, "
                    + "username VARCHAR(32) NOT NULL, "
                    + "ip_address VARCHAR(64) NOT NULL, "
                    + "first_seen_ms BIGINT NOT NULL, "
                    + "last_seen_ms BIGINT NOT NULL, "
                    + "PRIMARY KEY (uuid, ip_address)"
                    + "); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_ip_hist_ip ON " + IP_HISTORY_TABLE + " (ip_address);";
        }
        return "CREATE TABLE IF NOT EXISTS " + IP_HISTORY_TABLE + " ("
                + "uuid VARCHAR(36) NOT NULL, "
                + "username VARCHAR(32) NOT NULL, "
                + "ip_address VARCHAR(64) NOT NULL, "
                + "first_seen_ms BIGINT NOT NULL, "
                + "last_seen_ms BIGINT NOT NULL, "
                + "PRIMARY KEY (uuid, ip_address), "
                + "INDEX idx_rce_ip_hist_ip (ip_address)"
                + ");";
    }

    private static void ensurePunishmentColumnsAndIndexes() {
        if (!DatabaseManager.isAvailable()) {
            return;
        }
        String[][] columns = {
                {"template_id", "VARCHAR(64)"},
                {"silent", "INT NOT NULL DEFAULT 0"},
                {"ip_scope", "INT NOT NULL DEFAULT 0"},
                {"removed_reason", "TEXT"}
        };
        try (Connection conn = DatabaseManager.getConnection()) {
            for (String[] col : columns) {
                if (columnExists(conn, PUNISHMENTS_TABLE, col[0])) {
                    continue;
                }
                String alterSql = "ALTER TABLE " + PUNISHMENTS_TABLE + " ADD COLUMN " + col[0] + " " + col[1];
                try (PreparedStatement stmt = conn.prepareStatement(alterSql)) {
                    stmt.executeUpdate();
                    LOGGER.info("[RareCandyEssentials] Added column {}.{} (migration v21).", PUNISHMENTS_TABLE, col[0]);
                }
            }
            if (DatabaseManager.isSQLite()) {
                try (PreparedStatement s1 = conn.prepareStatement(
                        "CREATE INDEX IF NOT EXISTS idx_rce_pun_actor ON " + PUNISHMENTS_TABLE + " (actor_uuid)");
                     PreparedStatement s2 = conn.prepareStatement(
                             "CREATE INDEX IF NOT EXISTS idx_rce_pun_template ON " + PUNISHMENTS_TABLE + " (template_id)")) {
                    s1.executeUpdate();
                    s2.executeUpdate();
                }
            } else {
                ensureMysqlIndex(conn, PUNISHMENTS_TABLE, "idx_rce_pun_actor", "actor_uuid");
                ensureMysqlIndex(conn, PUNISHMENTS_TABLE, "idx_rce_pun_template", "template_id");
            }
        } catch (SQLException ex) {
            LOGGER.warn("[RareCandyEssentials] Could not verify {} LiteBans columns: {}", PUNISHMENTS_TABLE, ex.getMessage());
        }
    }

    private static void ensureMysqlIndex(Connection conn, String tableName, String indexName, String columnName) {
        try (ResultSet rs = conn.getMetaData().getIndexInfo(conn.getCatalog(), null, tableName, false, false)) {
            while (rs.next()) {
                if (indexName.equalsIgnoreCase(rs.getString("INDEX_NAME"))) {
                    return;
                }
            }
        } catch (SQLException ex) {
            LOGGER.debug("[RareCandyEssentials] Index lookup failed for {}.{}: {}", tableName, indexName, ex.getMessage());
            return;
        }
        try (PreparedStatement stmt = conn.prepareStatement(
                "CREATE INDEX " + indexName + " ON " + tableName + " (" + columnName + ")")) {
            stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.debug("[RareCandyEssentials] Skipping MySQL index creation {}.{}: {}", tableName, indexName, ex.getMessage());
        }
    }

    private static boolean tableExists(Connection conn, String tableName) {
        try {
            if (DatabaseManager.isSQLite()) {
                try (PreparedStatement stmt = conn.prepareStatement(
                        "SELECT name FROM sqlite_master WHERE type='table' AND LOWER(name)=LOWER(?)")) {
                    stmt.setString(1, tableName);
                    try (ResultSet rs = stmt.executeQuery()) {
                        return rs.next();
                    }
                }
            }
            try (ResultSet rs = conn.getMetaData().getTables(conn.getCatalog(), null, tableName, new String[]{"TABLE"})) {
                return rs.next();
            }
        } catch (SQLException ex) {
            LOGGER.debug("[RareCandyEssentials] Table existence check failed for '{}': {}", tableName, ex.getMessage());
            return false;
        }
    }

    private static void migrateLegacyPunishmentTablesIfPresent() {
        if (!DatabaseManager.isAvailable()) {
            return;
        }
        String[][] legacyTables = {
                {"rce_bans", "BAN"},
                {"rce_mutes", "MUTE"},
                {"rce_warnings", "WARN"}
        };
        try (Connection conn = DatabaseManager.getConnection()) {
            for (String[] entry : legacyTables) {
                String legacyTable = entry[0];
                String defaultType = entry[1];
                if (!tableExists(conn, legacyTable)) {
                    continue;
                }
                int migrated = copyLegacyTableRows(conn, legacyTable, defaultType);
                if (migrated > 0) {
                    LOGGER.info("[RareCandyEssentials] Migrated {} legacy row(s) from {} into {}.",
                            migrated, legacyTable, PUNISHMENTS_TABLE);
                }
            }
        } catch (SQLException ex) {
            LOGGER.warn("[RareCandyEssentials] Legacy punishment migration check failed: {}", ex.getMessage());
        }
    }

    private static int copyLegacyTableRows(Connection conn, String legacyTable, String defaultType) throws SQLException {
        int copied = 0;
        String selectSql = "SELECT * FROM " + legacyTable;
        try (PreparedStatement stmt = conn.prepareStatement(selectSql);
             ResultSet rs = stmt.executeQuery()) {
            java.sql.ResultSetMetaData meta = rs.getMetaData();
            Set<String> cols = new LinkedHashSet<>();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                cols.add(meta.getColumnName(i).toLowerCase(Locale.ROOT));
            }
            int rowIdx = 0;
            while (rs.next()) {
                rowIdx++;
                String legacyId = readFirstString(rs, cols, "id");
                String marker = "legacy_src=" + legacyTable + ":" + (legacyId != null ? legacyId : rowIdx);
                if (legacyMarkerExists(conn, marker)) {
                    continue;
                }
                String targetUuidStr = readFirstString(rs, cols, "target_uuid", "uuid");
                String targetName = readFirstString(rs, cols, "target_name", "username", "player_name");
                if (targetName == null || targetName.isBlank()) {
                    targetName = targetUuidStr != null ? truncate(targetUuidStr, 32) : "unknown";
                }
                String targetIp = readFirstString(rs, cols, "target_ip", "ip", "ip_address");
                String actorUuidStr = readFirstString(rs, cols, "actor_uuid");
                String actorName = readFirstString(rs, cols, "actor_name", "banned_by", "muted_by", "warned_by", "staff");
                if (actorName == null || actorName.isBlank()) {
                    actorName = "Console";
                }
                String reason = readFirstString(rs, cols, "reason");
                if (reason == null) {
                    reason = "Migrated from " + legacyTable;
                }
                long createdAt = readFirstLong(rs, cols, System.currentTimeMillis(), "created_at_ms", "created_at", "timestamp");
                long expiresAt = readFirstLong(rs, cols, 0L, "expires_at_ms", "expires_at", "until_ms");
                boolean active = readFirstBool(rs, cols, true, "active");
                String rawType = defaultType;
                if (expiresAt > 0L) {
                    if ("BAN".equals(defaultType)) {
                        rawType = "TEMPBAN";
                    } else if ("MUTE".equals(defaultType)) {
                        rawType = "TEMPMUTE";
                    } else if ("WARN".equals(defaultType)) {
                        rawType = "TEMPWARN";
                    }
                }
                String insertSql = "INSERT INTO " + PUNISHMENTS_TABLE + " ("
                        + "punishment_type, target_uuid, target_name, target_ip, actor_uuid, actor_name, "
                        + "reason, created_at_ms, expires_at_ms, active, revoked_by, revoked_at_ms, extra_data, "
                        + "template_id, silent, ip_scope, removed_reason"
                        + ") VALUES (?,?,?,?,?,?,?,?,?,?,NULL,0,?,NULL,0,0,NULL)";
                try (PreparedStatement ins = conn.prepareStatement(insertSql)) {
                    ins.setString(1, rawType);
                    ins.setString(2, targetUuidStr);
                    ins.setString(3, truncate(targetName, 32));
                    ins.setString(4, truncateNullable(targetIp, 64));
                    ins.setString(5, actorUuidStr);
                    ins.setString(6, truncate(actorName, 64));
                    ins.setString(7, reason);
                    ins.setLong(8, createdAt);
                    ins.setLong(9, Math.max(0L, expiresAt));
                    ins.setInt(10, active ? 1 : 0);
                    ins.setString(11, marker);
                    ins.executeUpdate();
                    copied++;
                }
            }
        }
        return copied;
    }

    private static boolean legacyMarkerExists(Connection conn, String marker) throws SQLException {
        String sql = "SELECT 1 FROM " + PUNISHMENTS_TABLE + " WHERE extra_data = ? LIMIT 1";
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, marker);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static String readFirstString(ResultSet rs, Set<String> cols, String... names) throws SQLException {
        for (String name : names) {
            if (cols.contains(name)) {
                String value = rs.getString(name);
                if (value != null) {
                    return value;
                }
            }
        }
        return null;
    }

    private static long readFirstLong(ResultSet rs, Set<String> cols, long fallback, String... names) throws SQLException {
        for (String name : names) {
            if (cols.contains(name)) {
                long value = rs.getLong(name);
                if (!rs.wasNull()) {
                    return value;
                }
            }
        }
        return fallback;
    }

    private static boolean readFirstBool(ResultSet rs, Set<String> cols, boolean fallback, String... names) throws SQLException {
        for (String name : names) {
            if (cols.contains(name)) {
                int value = rs.getInt(name);
                if (!rs.wasNull()) {
                    return value != 0;
                }
            }
        }
        return fallback;
    }

    public static Optional<PunishmentRecord> findActiveBanForUuidSync(UUID targetUuid) {
        if (targetUuid == null || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT * FROM " + PUNISHMENTS_TABLE
                + " WHERE target_uuid = ? AND active = 1 AND (punishment_type = 'BAN' OR punishment_type = 'TEMPBAN')"
                + " ORDER BY created_at_ms DESC LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, targetUuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? Optional.of(readPunishment(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to query active ban for {}: {}", targetUuid, ex.getMessage());
            return Optional.empty();
        }
    }

    public static Optional<PunishmentRecord> findActiveIpBanSync(String ip) {
        if (ip == null || ip.isBlank() || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT * FROM " + PUNISHMENTS_TABLE
                + " WHERE target_ip = ? AND active = 1 AND punishment_type IN ('BANIP', 'TEMPBANIP')"
                + " ORDER BY created_at_ms DESC LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, ip.trim());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? Optional.of(readPunishment(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to query active IP ban for {}: {}", ip, ex.getMessage());
            return Optional.empty();
        }
    }

    public static List<PunishmentRecord> loadAllActivePunishmentsSync() {
        List<PunishmentRecord> out = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT * FROM " + PUNISHMENTS_TABLE + " WHERE active = 1 ORDER BY created_at_ms ASC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                out.add(readPunishment(rs));
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load active punishments: {}", ex.getMessage());
        }
        return out;
    }

    public static List<PunishmentRecord> loadActiveBansSync(long nowMs) {
        List<PunishmentRecord> out = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT * FROM " + PUNISHMENTS_TABLE
                + " WHERE active = 1 AND punishment_type IN ('BAN', 'TEMPBAN', 'BANIP', 'TEMPBANIP')"
                + " AND (expires_at_ms = 0 OR expires_at_ms > ?)"
                + " ORDER BY created_at_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setLong(1, nowMs);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.add(readPunishment(rs));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load active bans: {}", ex.getMessage());
        }
        return out;
    }

    public static int countOffensesByTemplateSync(UUID targetUuid, String targetIp, String templateId) {
        if (templateId == null || templateId.isBlank() || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String normTemplate = templateId.trim().toLowerCase(Locale.ROOT);
        String sql;
        boolean hasUuid = targetUuid != null;
        boolean hasIp = targetIp != null && !targetIp.isBlank();
        if (hasUuid && hasIp) {
            sql = "SELECT COUNT(*) FROM " + PUNISHMENTS_TABLE + " WHERE LOWER(template_id) = ? AND (target_uuid = ? OR target_ip = ?)";
        } else if (hasUuid) {
            sql = "SELECT COUNT(*) FROM " + PUNISHMENTS_TABLE + " WHERE LOWER(template_id) = ? AND target_uuid = ?";
        } else if (hasIp) {
            sql = "SELECT COUNT(*) FROM " + PUNISHMENTS_TABLE + " WHERE LOWER(template_id) = ? AND target_ip = ?";
        } else {
            return 0;
        }
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, normTemplate);
            if (hasUuid && hasIp) {
                stmt.setString(2, targetUuid.toString());
                stmt.setString(3, targetIp.trim());
            } else if (hasUuid) {
                stmt.setString(2, targetUuid.toString());
            } else {
                stmt.setString(2, targetIp.trim());
            }
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to count offenses for template '{}': {}", normTemplate, ex.getMessage());
            return 0;
        }
    }

    public static List<PunishmentRecord> loadActiveWarningsSync(UUID targetUuid, long nowMs) {
        List<PunishmentRecord> out = new ArrayList<>();
        if (targetUuid == null || !DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT * FROM " + PUNISHMENTS_TABLE
                + " WHERE target_uuid = ? AND active = 1 AND punishment_type IN ('WARN', 'TEMPWARN')"
                + " AND (expires_at_ms = 0 OR expires_at_ms > ?)"
                + " ORDER BY created_at_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, targetUuid.toString());
            stmt.setLong(2, nowMs);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.add(readPunishment(rs));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load active warnings for {}: {}", targetUuid, ex.getMessage());
        }
        return out;
    }

    public static int revokeWarningByIdSync(long id, UUID expectedTarget, String actor, String reason, long nowMs) {
        if (id <= 0L || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = expectedTarget != null
                ? "UPDATE " + PUNISHMENTS_TABLE + " SET active = 0, revoked_by = ?, revoked_at_ms = ?, removed_reason = ?"
                + " WHERE id = ? AND target_uuid = ? AND active = 1 AND punishment_type IN ('WARN', 'TEMPWARN')"
                : "UPDATE " + PUNISHMENTS_TABLE + " SET active = 0, revoked_by = ?, revoked_at_ms = ?, removed_reason = ?"
                + " WHERE id = ? AND active = 1 AND punishment_type IN ('WARN', 'TEMPWARN')";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(actor != null ? actor : "Console", 64));
            stmt.setLong(2, nowMs);
            stmt.setString(3, reason);
            stmt.setLong(4, id);
            if (expectedTarget != null) {
                stmt.setString(5, expectedTarget.toString());
            }
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to revoke warning #{}: {}", id, ex.getMessage());
            return 0;
        }
    }

    public static int revokeLastWarningSync(UUID targetUuid, String actor, String reason, long nowMs) {
        if (targetUuid == null || !DatabaseManager.isAvailable()) {
            return 0;
        }
        List<PunishmentRecord> active = loadActiveWarningsSync(targetUuid, nowMs);
        if (active.isEmpty()) {
            return 0;
        }
        return revokeWarningByIdSync(active.get(0).id(), targetUuid, actor, reason, nowMs);
    }

    public static int revokeAllWarningsSync(UUID targetUuid, String actor, String reason, long nowMs) {
        return revokeActivePunishmentsByUuidWithReasonSync(targetUuid, actor, reason, nowMs, "WARN", "TEMPWARN");
    }

    public static int revokeActivePunishmentsByUuidWithReasonSync(
            UUID targetUuid,
            String revokedBy,
            String removedReason,
            long revokedAtMs,
            String... types
    ) {
        if (targetUuid == null || types == null || types.length == 0 || !DatabaseManager.isAvailable()) {
            return 0;
        }
        StringBuilder placeholders = new StringBuilder();
        for (int i = 0; i < types.length; i++) {
            if (i > 0) {
                placeholders.append(',');
            }
            placeholders.append('?');
        }
        String sql = "UPDATE " + PUNISHMENTS_TABLE
                + " SET active = 0, revoked_by = ?, revoked_at_ms = ?, removed_reason = ?"
                + " WHERE target_uuid = ? AND active = 1 AND punishment_type IN (" + placeholders + ")";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(revokedBy != null ? revokedBy : "Console", 64));
            stmt.setLong(2, revokedAtMs);
            stmt.setString(3, removedReason);
            stmt.setString(4, targetUuid.toString());
            for (int i = 0; i < types.length; i++) {
                stmt.setString(5 + i, types[i].toUpperCase(Locale.ROOT));
            }
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to revoke punishments for {}: {}", targetUuid, ex.getMessage());
            return 0;
        }
    }

    public static int revokeActiveIpMuteSync(String ip, String revokedBy, String removedReason, long revokedAtMs) {
        if (ip == null || ip.isBlank() || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = "UPDATE " + PUNISHMENTS_TABLE
                + " SET active = 0, revoked_by = ?, revoked_at_ms = ?, removed_reason = ?"
                + " WHERE target_ip = ? AND active = 1 AND punishment_type IN ('MUTEIP', 'TEMPMUTEIP')";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(revokedBy != null ? revokedBy : "Console", 64));
            stmt.setLong(2, revokedAtMs);
            stmt.setString(3, removedReason);
            stmt.setString(4, ip.trim());
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to revoke IP mute for {}: {}", ip, ex.getMessage());
            return 0;
        }
    }

    public static List<PunishmentRecord> loadStaffHistorySync(UUID actorUuid, String actorName) {
        List<PunishmentRecord> list = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return list;
        }
        String sql = actorUuid != null
                ? "SELECT * FROM " + PUNISHMENTS_TABLE + " WHERE actor_uuid = ? OR LOWER(actor_name) = ? ORDER BY created_at_ms DESC"
                : "SELECT * FROM " + PUNISHMENTS_TABLE + " WHERE LOWER(actor_name) = ? ORDER BY created_at_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            if (actorUuid != null) {
                stmt.setString(1, actorUuid.toString());
                stmt.setString(2, actorName != null ? actorName.trim().toLowerCase(Locale.ROOT) : "");
            } else {
                stmt.setString(1, actorName != null ? actorName.trim().toLowerCase(Locale.ROOT) : "");
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    list.add(readPunishment(rs));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load staff history for {}: {}", actorName, ex.getMessage());
        }
        return list;
    }

    public static int pruneHistorySync(UUID targetUuid, String targetName, long cutoffMs) {
        if (!DatabaseManager.isAvailable()) {
            return 0;
        }
        String whereTarget = targetUuid != null ? "target_uuid = ?" : "LOWER(target_name) = ?";
        String sql = cutoffMs > 0L
                ? "DELETE FROM " + PUNISHMENTS_TABLE + " WHERE " + whereTarget + " AND created_at_ms <= ?"
                : "DELETE FROM " + PUNISHMENTS_TABLE + " WHERE " + whereTarget;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, targetUuid != null ? targetUuid.toString() : targetName.trim().toLowerCase(Locale.ROOT));
            if (cutoffMs > 0L) {
                stmt.setLong(2, cutoffMs);
            }
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to prune history for {}: {}", targetName, ex.getMessage());
            return 0;
        }
    }

    public static List<PunishmentRecord> staffRollbackSync(UUID actorUuid, String actorName, long sinceMs, long nowMs) {
        List<PunishmentRecord> affected = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return affected;
        }
        String selectSql = actorUuid != null
                ? "SELECT * FROM " + PUNISHMENTS_TABLE + " WHERE (actor_uuid = ? OR LOWER(actor_name) = ?) AND active = 1 AND created_at_ms >= ?"
                : "SELECT * FROM " + PUNISHMENTS_TABLE + " WHERE LOWER(actor_name) = ? AND active = 1 AND created_at_ms >= ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(selectSql)) {
            if (actorUuid != null) {
                stmt.setString(1, actorUuid.toString());
                stmt.setString(2, actorName != null ? actorName.trim().toLowerCase(Locale.ROOT) : "");
                stmt.setLong(3, sinceMs);
            } else {
                stmt.setString(1, actorName != null ? actorName.trim().toLowerCase(Locale.ROOT) : "");
                stmt.setLong(2, sinceMs);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    affected.add(readPunishment(rs));
                }
            }
            String updateSql = actorUuid != null
                    ? "UPDATE " + PUNISHMENTS_TABLE + " SET active = 0, revoked_by = 'rollback', revoked_at_ms = ?, removed_reason = 'Staff rollback'"
                    + " WHERE (actor_uuid = ? OR LOWER(actor_name) = ?) AND active = 1 AND created_at_ms >= ?"
                    : "UPDATE " + PUNISHMENTS_TABLE + " SET active = 0, revoked_by = 'rollback', revoked_at_ms = ?, removed_reason = 'Staff rollback'"
                    + " WHERE LOWER(actor_name) = ? AND active = 1 AND created_at_ms >= ?";
            try (PreparedStatement upd = conn.prepareStatement(updateSql)) {
                upd.setLong(1, nowMs);
                if (actorUuid != null) {
                    upd.setString(2, actorUuid.toString());
                    upd.setString(3, actorName != null ? actorName.trim().toLowerCase(Locale.ROOT) : "");
                    upd.setLong(4, sinceMs);
                } else {
                    upd.setString(2, actorName != null ? actorName.trim().toLowerCase(Locale.ROOT) : "");
                    upd.setLong(3, sinceMs);
                }
                upd.executeUpdate();
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Staff rollback failed for {}: {}", actorName, ex.getMessage());
        }
        return affected;
    }

    public static CompletableFuture<Void> recordIpHistoryAsync(UUID uuid, String username, String ip, long nowMs) {
        return DatabaseManager.runAsyncDbTask(() -> recordIpHistorySync(uuid, username, ip, nowMs));
    }

    public static boolean recordIpHistorySync(UUID uuid, String username, String ip, long nowMs) {
        if (uuid == null || ip == null || ip.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + IP_HISTORY_TABLE + " (uuid, username, ip_address, first_seen_ms, last_seen_ms) "
                + "VALUES (?,?,?,?,?) ON CONFLICT(uuid, ip_address) DO UPDATE SET "
                + "username=excluded.username, last_seen_ms=excluded.last_seen_ms"
                : "INSERT INTO " + IP_HISTORY_TABLE + " (uuid, username, ip_address, first_seen_ms, last_seen_ms) "
                + "VALUES (?,?,?,?,?) ON DUPLICATE KEY UPDATE "
                + "username=VALUES(username), last_seen_ms=VALUES(last_seen_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(username != null ? username : "unknown", 32));
            stmt.setString(3, truncate(ip.trim(), 64));
            stmt.setLong(4, nowMs);
            stmt.setLong(5, nowMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to record IP history for {}: {}", uuid, ex.getMessage());
            return false;
        }
    }

    public static List<IpHistoryRow> loadIpHistorySync(UUID uuid, String targetName) {
        List<IpHistoryRow> out = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = uuid != null
                ? "SELECT uuid, username, ip_address, first_seen_ms, last_seen_ms FROM " + IP_HISTORY_TABLE
                + " WHERE uuid = ? ORDER BY last_seen_ms DESC"
                : "SELECT uuid, username, ip_address, first_seen_ms, last_seen_ms FROM " + IP_HISTORY_TABLE
                + " WHERE LOWER(username) = ? ORDER BY last_seen_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid != null ? uuid.toString() : targetName.trim().toLowerCase(Locale.ROOT));
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.add(readIpHistory(rs));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load IP history for {}: {}", targetName, ex.getMessage());
        }
        return out;
    }

    public static Optional<String> findLastKnownIpSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT ip_address FROM " + IP_HISTORY_TABLE + " WHERE uuid = ? ORDER BY last_seen_ms DESC LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    String ip = rs.getString("ip_address");
                    return (ip != null && !ip.isBlank()) ? Optional.of(ip) : Optional.empty();
                }
            }
        } catch (SQLException ex) {
            LOGGER.debug("[RareCandyEssentials] Failed looking up last known IP for {}: {}", uuid, ex.getMessage());
        }
        return Optional.empty();
    }

    public static List<String> findIpsForUuidSync(UUID uuid) {
        List<String> out = new ArrayList<>();
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT DISTINCT ip_address FROM " + IP_HISTORY_TABLE + " WHERE uuid = ? ORDER BY last_seen_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String ip = rs.getString("ip_address");
                    if (ip != null && !ip.isBlank()) {
                        out.add(ip);
                    }
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to list IPs for {}: {}", uuid, ex.getMessage());
        }
        return out;
    }

    public static List<IpHistoryRow> findAccountsByIpSync(String ipOrPattern) {
        List<IpHistoryRow> out = new ArrayList<>();
        if (ipOrPattern == null || ipOrPattern.isBlank() || !DatabaseManager.isAvailable()) {
            return out;
        }
        String normalized = ipOrPattern.trim();
        boolean wildcard = com.rarecandy.essentials.moderation.IpMatcher.isWildcard(normalized);
        String sql = wildcard
                ? "SELECT uuid, username, ip_address, first_seen_ms, last_seen_ms FROM " + IP_HISTORY_TABLE + " ORDER BY last_seen_ms DESC"
                : "SELECT uuid, username, ip_address, first_seen_ms, last_seen_ms FROM " + IP_HISTORY_TABLE
                + " WHERE ip_address = ? ORDER BY last_seen_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            if (!wildcard) {
                stmt.setString(1, normalized);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    IpHistoryRow row = readIpHistory(rs);
                    if (!wildcard || com.rarecandy.essentials.moderation.IpMatcher.matches(normalized, row.ipAddress())) {
                        out.add(row);
                    }
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to query accounts for IP '{}': {}", normalized, ex.getMessage());
        }
        return out;
    }

    private static IpHistoryRow readIpHistory(ResultSet rs) throws SQLException {
        UUID uuid = UUID.fromString(rs.getString("uuid"));
        return new IpHistoryRow(
                uuid,
                rs.getString("username"),
                rs.getString("ip_address"),
                rs.getLong("first_seen_ms"),
                rs.getLong("last_seen_ms")
        );
    }

    public static Optional<PunishmentRecord> findActiveByTypeForUuidSync(UUID targetUuid, String type) {
        if (targetUuid == null || type == null || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT * FROM " + PUNISHMENTS_TABLE
                + " WHERE target_uuid = ? AND active = 1 AND punishment_type = ?"
                + " ORDER BY created_at_ms DESC LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, targetUuid.toString());
            stmt.setString(2, type.toUpperCase(Locale.ROOT));
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? Optional.of(readPunishment(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to query active {} for {}: {}", type, targetUuid, ex.getMessage());
            return Optional.empty();
        }
    }

    public static int revokeActivePunishmentsByUuidSync(UUID targetUuid, String revokedBy, long revokedAtMs, String... types) {
        if (targetUuid == null || types == null || types.length == 0 || !DatabaseManager.isAvailable()) {
            return 0;
        }
        StringBuilder placeholders = new StringBuilder();
        for (int i = 0; i < types.length; i++) {
            if (i > 0) {
                placeholders.append(',');
            }
            placeholders.append('?');
        }
        String sql = "UPDATE " + PUNISHMENTS_TABLE
                + " SET active = 0, revoked_by = ?, revoked_at_ms = ?"
                + " WHERE target_uuid = ? AND active = 1 AND punishment_type IN (" + placeholders + ")";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(revokedBy != null ? revokedBy : "Console", 64));
            stmt.setLong(2, revokedAtMs);
            stmt.setString(3, targetUuid.toString());
            for (int i = 0; i < types.length; i++) {
                stmt.setString(4 + i, types[i].toUpperCase(Locale.ROOT));
            }
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to revoke punishments for {}: {}", targetUuid, ex.getMessage());
            return 0;
        }
    }

    public static List<PunishmentRecord> findActiveBansByNameSync(String targetName) {
        List<PunishmentRecord> out = new ArrayList<>();
        if (targetName == null || targetName.isBlank() || !DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT * FROM " + PUNISHMENTS_TABLE
                + " WHERE LOWER(target_name) = ? AND active = 1 AND punishment_type IN ('BAN', 'TEMPBAN')"
                + " ORDER BY created_at_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, targetName.trim().toLowerCase(Locale.ROOT));
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.add(readPunishment(rs));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to query active bans by name for {}: {}", targetName, ex.getMessage());
        }
        return out;
    }

    public static int revokeActiveBansByNameSync(String targetName, String revokedBy, long revokedAtMs) {
        if (targetName == null || targetName.isBlank() || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = "UPDATE " + PUNISHMENTS_TABLE
                + " SET active = 0, revoked_by = ?, revoked_at_ms = ?"
                + " WHERE LOWER(target_name) = ? AND active = 1 AND punishment_type IN ('BAN', 'TEMPBAN')";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(revokedBy != null ? revokedBy : "Console", 64));
            stmt.setLong(2, revokedAtMs);
            stmt.setString(3, targetName.trim().toLowerCase(Locale.ROOT));
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to revoke bans by name for {}: {}", targetName, ex.getMessage());
            return 0;
        }
    }

    public static int revokeActiveIpBanSync(String ip, String revokedBy, long revokedAtMs) {
        return revokeActiveIpBanSync(ip, revokedBy, null, revokedAtMs);
    }

    public static int revokeActiveIpBanSync(String ip, String revokedBy, String removedReason, long revokedAtMs) {
        if (ip == null || ip.isBlank() || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = "UPDATE " + PUNISHMENTS_TABLE
                + " SET active = 0, revoked_by = ?, revoked_at_ms = ?, removed_reason = ?"
                + " WHERE target_ip = ? AND active = 1 AND punishment_type IN ('BANIP', 'TEMPBANIP')";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(revokedBy != null ? revokedBy : "Console", 64));
            stmt.setLong(2, revokedAtMs);
            stmt.setString(3, removedReason);
            stmt.setString(4, ip.trim());
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to revoke IP ban for {}: {}", ip, ex.getMessage());
            return 0;
        }
    }

    public static boolean deactivatePunishmentByIdSync(long id, String revokedBy, long revokedAtMs) {
        if (!DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "UPDATE " + PUNISHMENTS_TABLE + " SET active = 0, revoked_by = ?, revoked_at_ms = ? WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(revokedBy != null ? revokedBy : "system", 64));
            stmt.setLong(2, revokedAtMs);
            stmt.setLong(3, id);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to deactivate punishment #{}: {}", id, ex.getMessage());
            return false;
        }
    }

    public static List<PunishmentRecord> loadPunishmentHistorySync(UUID targetUuid, String targetName) {
        List<PunishmentRecord> list = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return list;
        }
        String sql = targetUuid != null
                ? "SELECT * FROM " + PUNISHMENTS_TABLE + " WHERE target_uuid = ? ORDER BY created_at_ms DESC"
                : "SELECT * FROM " + PUNISHMENTS_TABLE + " WHERE LOWER(target_name) = ? ORDER BY created_at_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, targetUuid != null ? targetUuid.toString() : targetName.trim().toLowerCase(Locale.ROOT));
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    list.add(readPunishment(rs));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load punishment history for {}: {}", targetName, ex.getMessage());
        }
        return list;
    }

    private static PunishmentRecord readPunishment(ResultSet rs) throws SQLException {
        String tUuid = rs.getString("target_uuid");
        String aUuid = rs.getString("actor_uuid");
        UUID parsedTarget = null;
        UUID parsedActor = null;
        if (tUuid != null && !tUuid.isBlank()) {
            try {
                parsedTarget = UUID.fromString(tUuid);
            } catch (IllegalArgumentException ex) {
                LOGGER.warn("[RareCandyEssentials] Malformed target_uuid in punishment row {}: {}", rs.getLong("id"), ex.getMessage());
            }
        }
        if (aUuid != null && !aUuid.isBlank()) {
            try {
                parsedActor = UUID.fromString(aUuid);
            } catch (IllegalArgumentException ex) {
                LOGGER.warn("[RareCandyEssentials] Malformed actor_uuid in punishment row {}: {}", rs.getLong("id"), ex.getMessage());
            }
        }
        return new PunishmentRecord(
                rs.getLong("id"),
                rs.getString("punishment_type"),
                parsedTarget,
                rs.getString("target_name"),
                rs.getString("target_ip"),
                parsedActor,
                rs.getString("actor_name"),
                rs.getString("reason"),
                rs.getLong("created_at_ms"),
                rs.getLong("expires_at_ms"),
                rs.getInt("active") != 0,
                rs.getString("revoked_by"),
                rs.getLong("revoked_at_ms"),
                rs.getString("extra_data"),
                readOptionalString(rs, "template_id"),
                readOptionalInt(rs, "silent") != 0,
                readOptionalInt(rs, "ip_scope") != 0,
                readOptionalString(rs, "removed_reason")
        );
    }

    private static String readOptionalString(ResultSet rs, String col) {
        try {
            return rs.getString(col);
        } catch (SQLException ex) {
            LOGGER.debug("[RareCandyEssentials] Optional column '{}' absent in result set: {}", col, ex.getMessage());
            return null;
        }
    }

    private static int readOptionalInt(ResultSet rs, String col) {
        try {
            return rs.getInt(col);
        } catch (SQLException ex) {
            LOGGER.debug("[RareCandyEssentials] Optional column '{}' absent in result set: {}", col, ex.getMessage());
            return 0;
        }
    }

    public static Map<String, StoredLocation> loadAllJailsSync() {
        Map<String, StoredLocation> jails = new LinkedHashMap<>();
        if (!DatabaseManager.isAvailable()) {
            return jails;
        }
        String sql = "SELECT jail_name, world_id, x, y, z, yaw, pitch FROM " + JAILS_TABLE + " ORDER BY jail_name ASC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("jail_name");
                StoredLocation loc = readLocation(rs);
                if (name != null && !name.isBlank() && loc.isValid()) {
                    jails.put(name.trim().toLowerCase(Locale.ROOT), loc);
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load jails: {}", ex.getMessage());
        }
        return jails;
    }

    public static CompletableFuture<Void> saveJailAsync(String name, StoredLocation loc, String createdBy, long updatedAtMs) {
        return DatabaseManager.runAsyncDbTask(() -> saveJailSync(name, loc, createdBy, updatedAtMs));
    }

    public static boolean saveJailSync(String name, StoredLocation loc, String createdBy, long updatedAtMs) {
        if (name == null || name.isBlank() || loc == null || !loc.isValid() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + JAILS_TABLE + " (jail_name, world_id, x, y, z, yaw, pitch, created_by, updated_at_ms) "
                + "VALUES (?,?,?,?,?,?,?,?,?) ON CONFLICT(jail_name) DO UPDATE SET "
                + "world_id=excluded.world_id, x=excluded.x, y=excluded.y, z=excluded.z, "
                + "yaw=excluded.yaw, pitch=excluded.pitch, created_by=excluded.created_by, updated_at_ms=excluded.updated_at_ms"
                : "INSERT INTO " + JAILS_TABLE + " (jail_name, world_id, x, y, z, yaw, pitch, created_by, updated_at_ms) "
                + "VALUES (?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE "
                + "world_id=VALUES(world_id), x=VALUES(x), y=VALUES(y), z=VALUES(z), "
                + "yaw=VALUES(yaw), pitch=VALUES(pitch), created_by=VALUES(created_by), updated_at_ms=VALUES(updated_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(normalized, 32));
            stmt.setString(2, truncate(loc.worldId(), 128));
            stmt.setDouble(3, loc.x());
            stmt.setDouble(4, loc.y());
            stmt.setDouble(5, loc.z());
            stmt.setFloat(6, loc.yaw());
            stmt.setFloat(7, loc.pitch());
            stmt.setString(8, truncate(createdBy != null ? createdBy : "Console", 64));
            stmt.setLong(9, updatedAtMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save jail '{}': {}", normalized, ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> deleteJailAsync(String name) {
        return DatabaseManager.runAsyncDbTask(() -> deleteJailSync(name));
    }

    public static boolean deleteJailSync(String name) {
        if (name == null || name.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "DELETE FROM " + JAILS_TABLE + " WHERE jail_name = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, name.trim().toLowerCase(Locale.ROOT));
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to delete jail '{}': {}", name, ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Boolean> loadVanishStateAsync(UUID uuid) {
        return DatabaseManager.supplyAsyncDbTask(() -> loadVanishStateSync(uuid), false);
    }

    public static boolean loadVanishStateSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "SELECT vanished FROM " + VANISH_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() && rs.getInt("vanished") != 0;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load vanish state for {}: {}", uuid, ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> saveVanishStateAsync(UUID uuid, boolean vanished, long updatedAtMs) {
        return DatabaseManager.runAsyncDbTask(() -> saveVanishStateSync(uuid, vanished, updatedAtMs));
    }

    public static boolean saveVanishStateSync(UUID uuid, boolean vanished, long updatedAtMs) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + VANISH_TABLE + " (uuid, vanished, updated_at_ms) VALUES (?,?,?) "
                + "ON CONFLICT(uuid) DO UPDATE SET vanished=excluded.vanished, updated_at_ms=excluded.updated_at_ms"
                : "INSERT INTO " + VANISH_TABLE + " (uuid, vanished, updated_at_ms) VALUES (?,?,?) "
                + "ON DUPLICATE KEY UPDATE vanished=VALUES(vanished), updated_at_ms=VALUES(updated_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setInt(2, vanished ? 1 : 0);
            stmt.setLong(3, updatedAtMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save vanish state for {}: {}", uuid, ex.getMessage());
            return false;
        }
    }

    public static Map<String, KitRow> loadAllKitsSync() {
        Map<String, KitRow> kits = new LinkedHashMap<>();
        if (!DatabaseManager.isAvailable()) {
            return kits;
        }
        String sql = "SELECT kit_name, cooldown_seconds, one_time, first_join, items_snbt, created_by, updated_at_ms FROM "
                + KITS_TABLE + " ORDER BY kit_name ASC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("kit_name");
                if (name != null && !name.isBlank()) {
                    kits.put(name.trim().toLowerCase(Locale.ROOT), new KitRow(
                            name.trim().toLowerCase(Locale.ROOT),
                            rs.getLong("cooldown_seconds"),
                            rs.getInt("one_time") != 0,
                            rs.getInt("first_join") != 0,
                            rs.getString("items_snbt"),
                            rs.getString("created_by"),
                            rs.getLong("updated_at_ms")
                    ));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load kits: {}", ex.getMessage());
        }
        return kits;
    }

    public static CompletableFuture<Void> saveKitAsync(KitRow kit) {
        return DatabaseManager.runAsyncDbTask(() -> saveKitSync(kit));
    }

    public static boolean saveKitSync(KitRow kit) {
        if (kit == null || kit.name() == null || kit.name().isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalized = kit.name().trim().toLowerCase(Locale.ROOT);
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + KITS_TABLE + " (kit_name, cooldown_seconds, one_time, first_join, items_snbt, created_by, updated_at_ms) "
                + "VALUES (?,?,?,?,?,?,?) ON CONFLICT(kit_name) DO UPDATE SET "
                + "cooldown_seconds=excluded.cooldown_seconds, one_time=excluded.one_time, first_join=excluded.first_join, "
                + "items_snbt=excluded.items_snbt, created_by=excluded.created_by, updated_at_ms=excluded.updated_at_ms"
                : "INSERT INTO " + KITS_TABLE + " (kit_name, cooldown_seconds, one_time, first_join, items_snbt, created_by, updated_at_ms) "
                + "VALUES (?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE "
                + "cooldown_seconds=VALUES(cooldown_seconds), one_time=VALUES(one_time), first_join=VALUES(first_join), "
                + "items_snbt=VALUES(items_snbt), created_by=VALUES(created_by), updated_at_ms=VALUES(updated_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(normalized, 64));
            stmt.setLong(2, Math.max(0L, kit.cooldownSeconds()));
            stmt.setInt(3, kit.oneTime() ? 1 : 0);
            stmt.setInt(4, kit.firstJoin() ? 1 : 0);
            stmt.setString(5, kit.itemsSnbt() != null ? kit.itemsSnbt() : "[]");
            stmt.setString(6, truncate(kit.createdBy() != null ? kit.createdBy() : "Console", 64));
            stmt.setLong(7, kit.updatedAtMs());
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save kit '{}': {}", normalized, ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> deleteKitAsync(String kitName) {
        return DatabaseManager.runAsyncDbTask(() -> deleteKitSync(kitName));
    }

    public static boolean deleteKitSync(String kitName) {
        if (kitName == null || kitName.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalized = kitName.trim().toLowerCase(Locale.ROOT);
        String sql = "DELETE FROM " + KITS_TABLE + " WHERE kit_name = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, normalized);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to delete kit '{}': {}", normalized, ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Map<String, KitClaimRow>> loadKitClaimsAsync(UUID uuid) {
        return DatabaseManager.supplyAsyncDbTask(() -> loadKitClaimsSync(uuid), new LinkedHashMap<>());
    }

    public static Map<String, KitClaimRow> loadKitClaimsSync(UUID uuid) {
        Map<String, KitClaimRow> claims = new LinkedHashMap<>();
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return claims;
        }
        String sql = "SELECT kit_name, last_claim_ms, claim_count FROM " + KIT_CLAIMS_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String name = rs.getString("kit_name").trim().toLowerCase(Locale.ROOT);
                    claims.put(name, new KitClaimRow(uuid, name, rs.getLong("last_claim_ms"), rs.getInt("claim_count")));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load kit claims for {}: {}", uuid, ex.getMessage());
        }
        return claims;
    }

    public static CompletableFuture<Void> saveKitClaimAsync(KitClaimRow claim) {
        return DatabaseManager.runAsyncDbTask(() -> saveKitClaimSync(claim));
    }

    public static boolean saveKitClaimSync(KitClaimRow claim) {
        if (claim == null || claim.uuid() == null || claim.kitName() == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalized = claim.kitName().trim().toLowerCase(Locale.ROOT);
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + KIT_CLAIMS_TABLE + " (uuid, kit_name, last_claim_ms, claim_count) VALUES (?,?,?,?) "
                + "ON CONFLICT(uuid, kit_name) DO UPDATE SET last_claim_ms=excluded.last_claim_ms, claim_count=excluded.claim_count"
                : "INSERT INTO " + KIT_CLAIMS_TABLE + " (uuid, kit_name, last_claim_ms, claim_count) VALUES (?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE last_claim_ms=VALUES(last_claim_ms), claim_count=VALUES(claim_count)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, claim.uuid().toString());
            stmt.setString(2, truncate(normalized, 64));
            stmt.setLong(3, claim.lastClaimMs());
            stmt.setInt(4, Math.max(1, claim.claimCount()));
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save kit claim '{}' for {}: {}", normalized, claim.uuid(), ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> deleteKitClaimAsync(UUID uuid, String kitName) {
        return DatabaseManager.runAsyncDbTask(() -> deleteKitClaimSync(uuid, kitName));
    }

    public static boolean deleteKitClaimSync(UUID uuid, String kitName) {
        if (uuid == null || kitName == null || kitName.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normalized = kitName.trim().toLowerCase(Locale.ROOT);
        String sql = "DELETE FROM " + KIT_CLAIMS_TABLE + " WHERE uuid = ? AND kit_name = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, normalized);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to delete kit claim '{}' for {}: {}", normalized, uuid, ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> deleteAllKitClaimsForPlayerAsync(UUID uuid) {
        return DatabaseManager.runAsyncDbTask(() -> deleteAllKitClaimsForPlayerSync(uuid));
    }

    public static int deleteAllKitClaimsForPlayerSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = "DELETE FROM " + KIT_CLAIMS_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to delete all kit claims for {}: {}", uuid, ex.getMessage());
            return 0;
        }
    }

    public static CompletableFuture<Optional<UserUtilityRow>> loadUserUtilityAsync(UUID uuid) {
        return DatabaseManager.supplyAsyncDbTask(() -> loadUserUtilitySync(uuid), Optional.empty());
    }

    public static Optional<UserUtilityRow> loadUserUtilitySync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT god_mode, fly_enabled, walk_speed, fly_speed, powertools_json, powertool_enabled, updated_at_ms FROM "
                + USER_UTILITY_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new UserUtilityRow(
                        uuid,
                        rs.getInt("god_mode") != 0,
                        rs.getInt("fly_enabled") != 0,
                        rs.getDouble("walk_speed"),
                        rs.getDouble("fly_speed"),
                        rs.getString("powertools_json"),
                        rs.getInt("powertool_enabled") != 0,
                        rs.getLong("updated_at_ms")
                ));
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load utility state for {}: {}", uuid, ex.getMessage());
            return Optional.empty();
        }
    }

    public static CompletableFuture<Void> saveUserUtilityAsync(UserUtilityRow row) {
        return DatabaseManager.runAsyncDbTask(() -> saveUserUtilitySync(row));
    }

    public static boolean saveUserUtilitySync(UserUtilityRow row) {
        if (row == null || row.uuid() == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + USER_UTILITY_TABLE
                + " (uuid, god_mode, fly_enabled, walk_speed, fly_speed, powertools_json, powertool_enabled, updated_at_ms) "
                + "VALUES (?,?,?,?,?,?,?,?) ON CONFLICT(uuid) DO UPDATE SET "
                + "god_mode=excluded.god_mode, fly_enabled=excluded.fly_enabled, walk_speed=excluded.walk_speed, "
                + "fly_speed=excluded.fly_speed, powertools_json=excluded.powertools_json, "
                + "powertool_enabled=excluded.powertool_enabled, updated_at_ms=excluded.updated_at_ms"
                : "INSERT INTO " + USER_UTILITY_TABLE
                + " (uuid, god_mode, fly_enabled, walk_speed, fly_speed, powertools_json, powertool_enabled, updated_at_ms) "
                + "VALUES (?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE "
                + "god_mode=VALUES(god_mode), fly_enabled=VALUES(fly_enabled), walk_speed=VALUES(walk_speed), "
                + "fly_speed=VALUES(fly_speed), powertools_json=VALUES(powertools_json), "
                + "powertool_enabled=VALUES(powertool_enabled), updated_at_ms=VALUES(updated_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, row.uuid().toString());
            stmt.setInt(2, row.godMode() ? 1 : 0);
            stmt.setInt(3, row.flyEnabled() ? 1 : 0);
            stmt.setDouble(4, row.walkSpeed());
            stmt.setDouble(5, row.flySpeed());
            stmt.setString(6, row.powerToolsJson());
            stmt.setInt(7, row.powerToolEnabled() ? 1 : 0);
            stmt.setLong(8, row.updatedAtMs());
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save utility state for {}: {}", row.uuid(), ex.getMessage());
            return false;
        }
    }

    public static List<KnownUserEntry> loadAllKnownUsersSync() {
        List<KnownUserEntry> list = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return list;
        }
        String sql = "SELECT uuid, username FROM " + USERS_TABLE;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                try {
                    UUID uuid = UUID.fromString(rs.getString("uuid"));
                    list.add(new KnownUserEntry(uuid, rs.getString("username")));
                } catch (IllegalArgumentException ex) {
                    LOGGER.warn("[RareCandyEssentials] Skipping malformed UUID in rce_users: {}", rs.getString("uuid"));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load known users: {}", ex.getMessage());
        }
        return list;
    }

    public static CompletableFuture<Optional<UserEconomyRow>> loadUserEconomyAsync(UUID uuid) {
        return DatabaseManager.supplyAsyncDbTask(() -> loadUserEconomySync(uuid), Optional.empty());
    }

    public static Optional<UserEconomyRow> loadUserEconomySync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT pay_toggle, pay_confirm, updated_at_ms FROM " + USER_ECONOMY_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new UserEconomyRow(
                        uuid,
                        rs.getInt("pay_toggle") != 0,
                        rs.getInt("pay_confirm") != 0,
                        rs.getLong("updated_at_ms")
                ));
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load economy prefs for {}: {}", uuid, ex.getMessage());
            return Optional.empty();
        }
    }

    public static CompletableFuture<Void> saveUserEconomyAsync(UserEconomyRow row) {
        return DatabaseManager.runAsyncDbTask(() -> saveUserEconomySync(row));
    }

    public static boolean saveUserEconomySync(UserEconomyRow row) {
        if (row == null || row.uuid() == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + USER_ECONOMY_TABLE + " (uuid, pay_toggle, pay_confirm, updated_at_ms) VALUES (?,?,?,?) "
                + "ON CONFLICT(uuid) DO UPDATE SET pay_toggle=excluded.pay_toggle, pay_confirm=excluded.pay_confirm, updated_at_ms=excluded.updated_at_ms"
                : "INSERT INTO " + USER_ECONOMY_TABLE + " (uuid, pay_toggle, pay_confirm, updated_at_ms) VALUES (?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE pay_toggle=VALUES(pay_toggle), pay_confirm=VALUES(pay_confirm), updated_at_ms=VALUES(updated_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, row.uuid().toString());
            stmt.setInt(2, row.payToggle() ? 1 : 0);
            stmt.setInt(3, row.payConfirm() ? 1 : 0);
            stmt.setLong(4, row.updatedAtMs());
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save economy prefs for {}: {}", row.uuid(), ex.getMessage());
            return false;
        }
    }

    public static List<SignRow> loadAllSignsSync() {
        List<SignRow> rows = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return rows;
        }
        String sql = "SELECT world_id, x, y, z, sign_type, creator_uuid, creator_name, line1, line2, line3, line4, created_at_ms FROM " + SIGNS_TABLE;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                try {
                    UUID creator = UUID.fromString(rs.getString("creator_uuid"));
                    rows.add(new SignRow(
                            rs.getString("world_id"),
                            rs.getInt("x"),
                            rs.getInt("y"),
                            rs.getInt("z"),
                            rs.getString("sign_type"),
                            creator,
                            rs.getString("creator_name"),
                            rs.getString("line1"),
                            rs.getString("line2"),
                            rs.getString("line3"),
                            rs.getString("line4"),
                            rs.getLong("created_at_ms")
                    ));
                } catch (IllegalArgumentException ex) {
                    LOGGER.warn("[RareCandyEssentials] Skipping malformed sign creator UUID: {}", rs.getString("creator_uuid"));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load signs: {}", ex.getMessage());
        }
        return rows;
    }

    public static CompletableFuture<Void> saveSignAsync(SignRow row) {
        return DatabaseManager.runAsyncDbTask(() -> saveSignSync(row));
    }

    public static boolean saveSignSync(SignRow row) {
        if (row == null || row.worldId() == null || row.creatorUuid() == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + SIGNS_TABLE
                + " (world_id, x, y, z, sign_type, creator_uuid, creator_name, line1, line2, line3, line4, created_at_ms) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(world_id, x, y, z) DO UPDATE SET "
                + "sign_type=excluded.sign_type, creator_uuid=excluded.creator_uuid, creator_name=excluded.creator_name, "
                + "line1=excluded.line1, line2=excluded.line2, line3=excluded.line3, line4=excluded.line4, created_at_ms=excluded.created_at_ms"
                : "INSERT INTO " + SIGNS_TABLE
                + " (world_id, x, y, z, sign_type, creator_uuid, creator_name, line1, line2, line3, line4, created_at_ms) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE "
                + "sign_type=VALUES(sign_type), creator_uuid=VALUES(creator_uuid), creator_name=VALUES(creator_name), "
                + "line1=VALUES(line1), line2=VALUES(line2), line3=VALUES(line3), line4=VALUES(line4), created_at_ms=VALUES(created_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(row.worldId(), 128));
            stmt.setInt(2, row.x());
            stmt.setInt(3, row.y());
            stmt.setInt(4, row.z());
            stmt.setString(5, truncate(row.signType(), 32));
            stmt.setString(6, row.creatorUuid().toString());
            stmt.setString(7, truncate(row.creatorName(), 64));
            stmt.setString(8, truncate(row.line1(), 128));
            stmt.setString(9, truncate(row.line2(), 128));
            stmt.setString(10, truncate(row.line3(), 128));
            stmt.setString(11, truncate(row.line4(), 128));
            stmt.setLong(12, row.createdAtMs());
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save sign at {} ({},{},{}): {}",
                    row.worldId(), row.x(), row.y(), row.z(), ex.getMessage());
            return false;
        }
    }

    public static CompletableFuture<Void> deleteSignAsync(String worldId, int x, int y, int z) {
        return DatabaseManager.runAsyncDbTask(() -> deleteSignSync(worldId, x, y, z));
    }

    public static boolean deleteSignSync(String worldId, int x, int y, int z) {
        if (worldId == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "DELETE FROM " + SIGNS_TABLE + " WHERE world_id = ? AND x = ? AND y = ? AND z = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, worldId);
            stmt.setInt(2, x);
            stmt.setInt(3, y);
            stmt.setInt(4, z);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to delete sign at {} ({},{},{}): {}",
                    worldId, x, y, z, ex.getMessage());
            return false;
        }
    }

    public static List<DiscordLinkRow> loadAllDiscordLinksSync() {
        List<DiscordLinkRow> rows = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return rows;
        }
        String sql = "SELECT uuid, discord_id, discord_tag, linked_at_ms FROM " + DISCORD_LINKS_TABLE;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                rows.add(new DiscordLinkRow(
                        UUID.fromString(rs.getString("uuid")),
                        rs.getString("discord_id"),
                        rs.getString("discord_tag"),
                        rs.getLong("linked_at_ms")
                ));
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load discord links: {}", ex.getMessage());
        }
        return rows;
    }

    public static Optional<DiscordLinkRow> loadDiscordLinkByUuidSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT uuid, discord_id, discord_tag, linked_at_ms FROM " + DISCORD_LINKS_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new DiscordLinkRow(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("discord_id"),
                            rs.getString("discord_tag"),
                            rs.getLong("linked_at_ms")
                    ));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load discord link for {}: {}", uuid, ex.getMessage());
        }
        return Optional.empty();
    }

    public static Optional<DiscordLinkRow> loadDiscordLinkByDiscordIdSync(String discordId) {
        if (discordId == null || discordId.isBlank() || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT uuid, discord_id, discord_tag, linked_at_ms FROM " + DISCORD_LINKS_TABLE + " WHERE discord_id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, discordId.trim());
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new DiscordLinkRow(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("discord_id"),
                            rs.getString("discord_tag"),
                            rs.getLong("linked_at_ms")
                    ));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load discord link for id {}: {}", discordId, ex.getMessage());
        }
        return Optional.empty();
    }

    public static boolean upsertDiscordLinkSync(DiscordLinkRow row) {
        if (row == null || row.uuid() == null || row.discordId() == null || row.discordId().isBlank()
                || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + DISCORD_LINKS_TABLE
                + " (uuid, discord_id, discord_tag, linked_at_ms) VALUES (?,?,?,?) "
                + "ON CONFLICT(uuid) DO UPDATE SET discord_id=excluded.discord_id, "
                + "discord_tag=excluded.discord_tag, linked_at_ms=excluded.linked_at_ms"
                : "INSERT INTO " + DISCORD_LINKS_TABLE
                + " (uuid, discord_id, discord_tag, linked_at_ms) VALUES (?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE discord_id=VALUES(discord_id), "
                + "discord_tag=VALUES(discord_tag), linked_at_ms=VALUES(linked_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, row.uuid().toString());
            stmt.setString(2, truncate(row.discordId().trim(), 32));
            stmt.setString(3, truncate(row.discordTag() != null ? row.discordTag() : "", 64));
            stmt.setLong(4, row.linkedAtMs());
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.warn("[RareCandyEssentials] Failed to save discord link for {} ({}): {}",
                    row.uuid(), row.discordId(), ex.getMessage());
            return false;
        }
    }

    public static boolean deleteDiscordLinkSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "DELETE FROM " + DISCORD_LINKS_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to delete discord link for {}: {}", uuid, ex.getMessage());
            return false;
        }
    }

    public static boolean hasClaimedDiscordLinkRewardSync(UUID uuid, String discordId) {
        if (!DatabaseManager.isAvailable() || (uuid == null && (discordId == null || discordId.isBlank()))) {
            return false;
        }
        String sql = "SELECT 1 FROM " + DISCORD_LINK_REWARDS_TABLE + " WHERE uuid = ? OR discord_id = ? LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid != null ? uuid.toString() : "");
            stmt.setString(2, discordId != null ? discordId.trim() : "");
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to check discord link reward for {}: {}", uuid, ex.getMessage());
            return true;
        }
    }

    public static boolean tryClaimDiscordLinkRewardSync(UUID uuid, String discordId, long claimedAtMs) {
        if (uuid == null || discordId == null || discordId.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        if (hasClaimedDiscordLinkRewardSync(uuid, discordId)) {
            return false;
        }
        String sql = "INSERT INTO " + DISCORD_LINK_REWARDS_TABLE + " (uuid, discord_id, claimed_at_ms) VALUES (?,?,?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(discordId.trim(), 32));
            stmt.setLong(3, claimedAtMs);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.debug("[RareCandyEssentials] Discord link reward claim rejected for {} ({}): {}",
                    uuid, discordId, ex.getMessage());
            return false;
        }
    }

    public static boolean hasClaimedDiscordRewardByUuidSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "SELECT 1 FROM " + DISCORD_LINK_REWARDS_TABLE + " WHERE uuid = ? LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to check discord reward claim by uuid {}: {}", uuid, ex.getMessage());
            return true;
        }
    }

    public static boolean hasClaimedDiscordRewardByDiscordIdSync(String discordId) {
        if (discordId == null || discordId.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "SELECT 1 FROM " + DISCORD_LINK_REWARDS_TABLE + " WHERE discord_id = ? LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, discordId.trim());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to check discord reward claim by discordId {}: {}", discordId, ex.getMessage());
            return true;
        }
    }

    public static boolean recordDiscordLinkRewardSync(UUID uuid, String discordId, long claimedAtMs) {
        if (uuid == null || discordId == null || discordId.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT OR IGNORE INTO " + DISCORD_LINK_REWARDS_TABLE + " (uuid, discord_id, claimed_at_ms) VALUES (?,?,?)"
                : "INSERT IGNORE INTO " + DISCORD_LINK_REWARDS_TABLE + " (uuid, discord_id, claimed_at_ms) VALUES (?,?,?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(discordId.trim(), 32));
            stmt.setLong(3, claimedAtMs);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.debug("[RareCandyEssentials] Discord link reward record skipped for {} ({}): {}",
                    uuid, discordId, ex.getMessage());
            return false;
        }
    }

    public static boolean enqueueDiscordPendingRewardSync(DiscordPendingRewardRow row) {
        if (row == null || row.uuid() == null || row.discordId() == null || row.discordId().isBlank()
                || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + DISCORD_PENDING_REWARDS_TABLE
                + " (uuid, discord_id, currency, amount, kit_name, queued_at_ms) VALUES (?,?,?,?,?,?) "
                + "ON CONFLICT(uuid) DO UPDATE SET discord_id=excluded.discord_id, currency=excluded.currency, "
                + "amount=excluded.amount, kit_name=excluded.kit_name, queued_at_ms=excluded.queued_at_ms"
                : "INSERT INTO " + DISCORD_PENDING_REWARDS_TABLE
                + " (uuid, discord_id, currency, amount, kit_name, queued_at_ms) VALUES (?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE discord_id=VALUES(discord_id), currency=VALUES(currency), "
                + "amount=VALUES(amount), kit_name=VALUES(kit_name), queued_at_ms=VALUES(queued_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, row.uuid().toString());
            stmt.setString(2, truncate(row.discordId().trim(), 32));
            stmt.setString(3, truncate(row.currency() != null ? row.currency() : "", 64));
            stmt.setString(4, truncate(row.amount() != null ? row.amount() : "0", 64));
            stmt.setString(5, truncate(row.kitName() != null ? row.kitName() : "", 64));
            stmt.setLong(6, row.queuedAtMs());
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed queuing pending discord reward for {}: {}", row.uuid(), ex.getMessage());
            return false;
        }
    }

    public static Optional<DiscordPendingRewardRow> popDiscordPendingRewardSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String selectSql = "SELECT uuid, discord_id, currency, amount, kit_name, queued_at_ms FROM "
                + DISCORD_PENDING_REWARDS_TABLE + " WHERE uuid = ?";
        String deleteSql = "DELETE FROM " + DISCORD_PENDING_REWARDS_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement select = conn.prepareStatement(selectSql)) {
            select.setString(1, uuid.toString());
            DiscordPendingRewardRow found = null;
            try (ResultSet rs = select.executeQuery()) {
                if (rs.next()) {
                    found = new DiscordPendingRewardRow(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("discord_id"),
                            rs.getString("currency"),
                            rs.getString("amount"),
                            rs.getString("kit_name"),
                            rs.getLong("queued_at_ms")
                    );
                }
            }
            if (found != null) {
                try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                    del.setString(1, uuid.toString());
                    del.executeUpdate();
                }
                return Optional.of(found);
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed popping pending discord reward for {}: {}", uuid, ex.getMessage());
        }
        return Optional.empty();
    }

    public static boolean loadCiConfirmSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "SELECT ci_confirm FROM " + USER_CI_CONFIRM_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() && rs.getInt("ci_confirm") != 0;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load ci_confirm for {}: {}", uuid, ex.getMessage());
            return false;
        }
    }

    public static boolean saveCiConfirmSync(UUID uuid, boolean enabled, long updatedAtMs) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + USER_CI_CONFIRM_TABLE + " (uuid, ci_confirm, updated_at_ms) VALUES (?,?,?) "
                + "ON CONFLICT(uuid) DO UPDATE SET ci_confirm=excluded.ci_confirm, updated_at_ms=excluded.updated_at_ms"
                : "INSERT INTO " + USER_CI_CONFIRM_TABLE + " (uuid, ci_confirm, updated_at_ms) VALUES (?,?,?) "
                + "ON DUPLICATE KEY UPDATE ci_confirm=VALUES(ci_confirm), updated_at_ms=VALUES(updated_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setInt(2, enabled ? 1 : 0);
            stmt.setLong(3, updatedAtMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save ci_confirm for {}: {}", uuid, ex.getMessage());
            return false;
        }
    }

    public static boolean renameHomeSync(UUID uuid, String oldName, String newName, long updatedAtMs) {
        if (uuid == null || oldName == null || newName == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "UPDATE " + HOMES_TABLE + " SET home_name = ?, updated_at_ms = ? WHERE uuid = ? AND home_name = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, newName);
            stmt.setLong(2, updatedAtMs);
            stmt.setString(3, uuid.toString());
            stmt.setString(4, oldName);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to rename home '{}' -> '{}' for {}: {}", oldName, newName, uuid, ex.getMessage());
            return false;
        }
    }

    private static String buildRewardProgressDdl() {
        if (DatabaseManager.isSQLite()) {
            return "CREATE TABLE IF NOT EXISTS " + REWARD_PROGRESS_TABLE + " ("
                    + "uuid VARCHAR(36) NOT NULL, "
                    + "track VARCHAR(16) NOT NULL, "
                    + "current_day INT NOT NULL DEFAULT 0, "
                    + "current_streak INT NOT NULL DEFAULT 0, "
                    + "best_streak INT NOT NULL DEFAULT 0, "
                    + "total_claims INT NOT NULL DEFAULT 0, "
                    + "last_claim_at BIGINT NOT NULL DEFAULT 0, "
                    + "next_claim_at BIGINT NOT NULL DEFAULT 0, "
                    + "PRIMARY KEY (uuid, track)"
                    + "); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_rew_streak ON " + REWARD_PROGRESS_TABLE + " (track, current_streak); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_rew_best ON " + REWARD_PROGRESS_TABLE + " (track, best_streak);";
        }
        return "CREATE TABLE IF NOT EXISTS " + REWARD_PROGRESS_TABLE + " ("
                + "uuid VARCHAR(36) NOT NULL, "
                + "track VARCHAR(16) NOT NULL, "
                + "current_day INT NOT NULL DEFAULT 0, "
                + "current_streak INT NOT NULL DEFAULT 0, "
                + "best_streak INT NOT NULL DEFAULT 0, "
                + "total_claims INT NOT NULL DEFAULT 0, "
                + "last_claim_at BIGINT NOT NULL DEFAULT 0, "
                + "next_claim_at BIGINT NOT NULL DEFAULT 0, "
                + "PRIMARY KEY (uuid, track), "
                + "INDEX idx_rce_rew_streak (track, current_streak), "
                + "INDEX idx_rce_rew_best (track, best_streak)"
                + ");";
    }

    public static Map<String, RewardProgressRow> loadRewardProgressForUuidSync(UUID uuid) {
        Map<String, RewardProgressRow> out = new LinkedHashMap<>();
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT uuid, track, current_day, current_streak, best_streak, total_claims, last_claim_at, next_claim_at FROM "
                + REWARD_PROGRESS_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    RewardProgressRow row = readRewardProgress(rs);
                    out.put(row.track().toLowerCase(Locale.ROOT), row);
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading reward progress for {}: {}", uuid, ex.getMessage());
        }
        return out;
    }

    public static boolean saveRewardProgressSync(RewardProgressRow row) {
        if (row == null || row.uuid() == null || row.track() == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + REWARD_PROGRESS_TABLE
                + " (uuid, track, current_day, current_streak, best_streak, total_claims, last_claim_at, next_claim_at)"
                + " VALUES (?,?,?,?,?,?,?,?) ON CONFLICT(uuid, track) DO UPDATE SET"
                + " current_day=excluded.current_day, current_streak=excluded.current_streak,"
                + " best_streak=excluded.best_streak, total_claims=excluded.total_claims,"
                + " last_claim_at=excluded.last_claim_at, next_claim_at=excluded.next_claim_at"
                : "INSERT INTO " + REWARD_PROGRESS_TABLE
                + " (uuid, track, current_day, current_streak, best_streak, total_claims, last_claim_at, next_claim_at)"
                + " VALUES (?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE"
                + " current_day=VALUES(current_day), current_streak=VALUES(current_streak),"
                + " best_streak=VALUES(best_streak), total_claims=VALUES(total_claims),"
                + " last_claim_at=VALUES(last_claim_at), next_claim_at=VALUES(next_claim_at)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, row.uuid().toString());
            stmt.setString(2, truncate(row.track().toLowerCase(Locale.ROOT), 16));
            stmt.setInt(3, Math.max(0, row.currentDay()));
            stmt.setInt(4, Math.max(0, row.currentStreak()));
            stmt.setInt(5, Math.max(0, row.bestStreak()));
            stmt.setInt(6, Math.max(0, row.totalClaims()));
            stmt.setLong(7, Math.max(0L, row.lastClaimAt()));
            stmt.setLong(8, Math.max(0L, row.nextClaimAt()));
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed saving reward progress ({} / {}): {}",
                    row.uuid(), row.track(), ex.getMessage());
            return false;
        }
    }

    public static boolean claimRewardAtomicSync(
            UUID uuid,
            String track,
            int nextDay,
            int nextStreak,
            int nextBestStreak,
            int nextTotalClaims,
            long nowMs,
            long nextClaimAt,
            String statDate
    ) {
        if (uuid == null || track == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String normTrack = truncate(track.toLowerCase(Locale.ROOT), 16);
        try (Connection conn = DatabaseManager.getConnection()) {
            boolean previousAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                boolean updated = false;
                String updateSql = "UPDATE " + REWARD_PROGRESS_TABLE
                        + " SET current_day = ?, current_streak = ?, best_streak = ?, total_claims = ?,"
                        + " last_claim_at = ?, next_claim_at = ?"
                        + " WHERE uuid = ? AND track = ? AND next_claim_at <= ?";
                try (PreparedStatement upd = conn.prepareStatement(updateSql)) {
                    upd.setInt(1, Math.max(1, nextDay));
                    upd.setInt(2, Math.max(1, nextStreak));
                    upd.setInt(3, Math.max(nextStreak, nextBestStreak));
                    upd.setInt(4, Math.max(1, nextTotalClaims));
                    upd.setLong(5, nowMs);
                    upd.setLong(6, nextClaimAt);
                    upd.setString(7, uuid.toString());
                    upd.setString(8, normTrack);
                    upd.setLong(9, nowMs);
                    updated = upd.executeUpdate() > 0;
                }
                if (!updated) {
                    String existsSql = "SELECT next_claim_at FROM " + REWARD_PROGRESS_TABLE
                            + " WHERE uuid = ? AND track = ?";
                    boolean exists = false;
                    try (PreparedStatement chk = conn.prepareStatement(existsSql)) {
                        chk.setString(1, uuid.toString());
                        chk.setString(2, normTrack);
                        try (ResultSet rs = chk.executeQuery()) {
                            exists = rs.next();
                        }
                    }
                    if (exists) {
                        conn.rollback();
                        return false;
                    }
                    String insertSql = "INSERT INTO " + REWARD_PROGRESS_TABLE
                            + " (uuid, track, current_day, current_streak, best_streak, total_claims, last_claim_at, next_claim_at)"
                            + " VALUES (?,?,?,?,?,?,?,?)";
                    try (PreparedStatement ins = conn.prepareStatement(insertSql)) {
                        ins.setString(1, uuid.toString());
                        ins.setString(2, normTrack);
                        ins.setInt(3, Math.max(1, nextDay));
                        ins.setInt(4, Math.max(1, nextStreak));
                        ins.setInt(5, Math.max(nextStreak, nextBestStreak));
                        ins.setInt(6, Math.max(1, nextTotalClaims));
                        ins.setLong(7, nowMs);
                        ins.setLong(8, nextClaimAt);
                        ins.executeUpdate();
                    }
                }
                if (statDate != null && !statDate.isBlank()) {
                    String statsSql = DatabaseManager.isSQLite()
                            ? "INSERT INTO " + REWARD_STATS_TABLE + " (stat_date, track, claim_count) VALUES (?,?,1)"
                            + " ON CONFLICT(stat_date, track) DO UPDATE SET claim_count = claim_count + 1"
                            : "INSERT INTO " + REWARD_STATS_TABLE + " (stat_date, track, claim_count) VALUES (?,?,1)"
                            + " ON DUPLICATE KEY UPDATE claim_count = claim_count + 1";
                    try (PreparedStatement st = conn.prepareStatement(statsSql)) {
                        st.setString(1, truncate(statDate, 16));
                        st.setString(2, normTrack);
                        st.executeUpdate();
                    }
                }
                conn.commit();
                return true;
            } catch (SQLException ex) {
                try {
                    conn.rollback();
                } catch (SQLException rbEx) {
                    LOGGER.error("[RareCandyEssentials] Rollback failed on atomic reward claim: {}", rbEx.getMessage());
                }
                LOGGER.warn("[RareCandyEssentials] Atomic reward claim denied/failed ({} / {}): {}",
                        uuid, normTrack, ex.getMessage());
                return false;
            } finally {
                conn.setAutoCommit(previousAutoCommit);
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] DB error during atomic reward claim ({} / {}): {}",
                    uuid, normTrack, ex.getMessage());
            return false;
        }
    }

    public static List<RewardProgressRow> loadRewardTopSync(String track, int limit) {
        List<RewardProgressRow> out = new ArrayList<>();
        if (track == null || !DatabaseManager.isAvailable()) {
            return out;
        }
        int safeLimit = Math.max(1, Math.min(50, limit));
        String sql = "SELECT uuid, track, current_day, current_streak, best_streak, total_claims, last_claim_at, next_claim_at FROM "
                + REWARD_PROGRESS_TABLE + " WHERE track = ? ORDER BY current_streak DESC, best_streak DESC, total_claims DESC LIMIT ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, track.toLowerCase(Locale.ROOT));
            stmt.setInt(2, safeLimit);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.add(readRewardProgress(rs));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading reward leaderboard for {}: {}", track, ex.getMessage());
        }
        return out;
    }

    public static RewardStatsSummary loadRewardStatsSummarySync(String todayDate, String weekStartDate) {
        if (!DatabaseManager.isAvailable()) {
            return new RewardStatsSummary(0L, 0L, 0L, 0, 0.0, "none");
        }
        long today = 0L;
        long week = 0L;
        long allTime = 0L;
        String topTrack = "none";
        try (Connection conn = DatabaseManager.getConnection()) {
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT COALESCE(SUM(claim_count), 0) FROM " + REWARD_STATS_TABLE + " WHERE stat_date = ?")) {
                stmt.setString(1, todayDate);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        today = rs.getLong(1);
                    }
                }
            }
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT COALESCE(SUM(claim_count), 0) FROM " + REWARD_STATS_TABLE + " WHERE stat_date >= ?")) {
                stmt.setString(1, weekStartDate);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        week = rs.getLong(1);
                    }
                }
            }
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT track, SUM(claim_count) AS total FROM " + REWARD_STATS_TABLE + " GROUP BY track ORDER BY total DESC")) {
                try (ResultSet rs = stmt.executeQuery()) {
                    boolean first = true;
                    while (rs.next()) {
                        long tTotal = rs.getLong("total");
                        allTime += tTotal;
                        if (first) {
                            topTrack = rs.getString("track");
                            first = false;
                        }
                    }
                }
            }
            int activeStreaks = 0;
            double avgStreak = 0.0;
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT COUNT(*), COALESCE(AVG(current_streak), 0) FROM " + REWARD_PROGRESS_TABLE
                            + " WHERE track = 'daily' AND current_streak > 0");
                 ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    activeStreaks = rs.getInt(1);
                    avgStreak = rs.getDouble(2);
                }
            }
            return new RewardStatsSummary(today, week, allTime, activeStreaks, avgStreak, topTrack);
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading reward stats summary: {}", ex.getMessage());
            return new RewardStatsSummary(today, week, allTime, 0, 0.0, topTrack);
        }
    }

    public static List<RewardChestRow> loadAllRewardChestsSync() {
        List<RewardChestRow> out = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT world, x, y, z, track_or_hub FROM " + REWARD_CHESTS_TABLE;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                out.add(new RewardChestRow(
                        rs.getString("world"),
                        rs.getInt("x"),
                        rs.getInt("y"),
                        rs.getInt("z"),
                        rs.getString("track_or_hub")
                ));
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading reward chests: {}", ex.getMessage());
        }
        return out;
    }

    public static boolean saveRewardChestSync(RewardChestRow row) {
        if (row == null || row.world() == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + REWARD_CHESTS_TABLE + " (world, x, y, z, track_or_hub) VALUES (?,?,?,?,?)"
                + " ON CONFLICT(world, x, y, z) DO UPDATE SET track_or_hub=excluded.track_or_hub"
                : "INSERT INTO " + REWARD_CHESTS_TABLE + " (world, x, y, z, track_or_hub) VALUES (?,?,?,?,?)"
                + " ON DUPLICATE KEY UPDATE track_or_hub=VALUES(track_or_hub)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(row.world(), 128));
            stmt.setInt(2, row.x());
            stmt.setInt(3, row.y());
            stmt.setInt(4, row.z());
            stmt.setString(5, truncate(row.trackOrHub().toLowerCase(Locale.ROOT), 16));
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed saving reward chest at {} ({},{},{}): {}",
                    row.world(), row.x(), row.y(), row.z(), ex.getMessage());
            return false;
        }
    }

    public static boolean deleteRewardChestSync(String world, int x, int y, int z) {
        if (world == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = "DELETE FROM " + REWARD_CHESTS_TABLE + " WHERE world = ? AND x = ? AND y = ? AND z = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(world, 128));
            stmt.setInt(2, x);
            stmt.setInt(3, y);
            stmt.setInt(4, z);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed deleting reward chest at {} ({},{},{}): {}",
                    world, x, y, z, ex.getMessage());
            return false;
        }
    }

    public static int eraseRewardDataSync(UUID uuidOrNull) {
        if (!DatabaseManager.isAvailable()) {
            return 0;
        }
        try (Connection conn = DatabaseManager.getConnection()) {
            if (uuidOrNull == null) {
                int count;
                try (PreparedStatement s1 = conn.prepareStatement("DELETE FROM " + REWARD_PROGRESS_TABLE)) {
                    count = s1.executeUpdate();
                }
                try (PreparedStatement s2 = conn.prepareStatement("DELETE FROM " + REWARD_STATS_TABLE)) {
                    s2.executeUpdate();
                }
                return count;
            }
            try (PreparedStatement stmt = conn.prepareStatement("DELETE FROM " + REWARD_PROGRESS_TABLE + " WHERE uuid = ?")) {
                stmt.setString(1, uuidOrNull.toString());
                return stmt.executeUpdate();
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed erasing reward data: {}", ex.getMessage());
            return 0;
        }
    }

    private static RewardProgressRow readRewardProgress(ResultSet rs) throws SQLException {
        return new RewardProgressRow(
                UUID.fromString(rs.getString("uuid")),
                rs.getString("track"),
                rs.getInt("current_day"),
                rs.getInt("current_streak"),
                rs.getInt("best_streak"),
                rs.getInt("total_claims"),
                rs.getLong("last_claim_at"),
                rs.getLong("next_claim_at")
        );
    }

    private static String buildCrateHistoryDdl() {
        if (DatabaseManager.isSQLite()) {
            return "CREATE TABLE IF NOT EXISTS " + CRATE_HISTORY_TABLE + " ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "uuid VARCHAR(36) NOT NULL, "
                    + "player_name VARCHAR(32) NOT NULL, "
                    + "crate_id VARCHAR(48) NOT NULL, "
                    + "reward_id VARCHAR(64) NOT NULL, "
                    + "rarity VARCHAR(16) NOT NULL, "
                    + "created_at_ms BIGINT NOT NULL"
                    + "); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_crate_hist_uuid ON " + CRATE_HISTORY_TABLE + " (uuid); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_crate_hist_crate ON " + CRATE_HISTORY_TABLE + " (crate_id);";
        }
        return "CREATE TABLE IF NOT EXISTS " + CRATE_HISTORY_TABLE + " ("
                + "id BIGINT PRIMARY KEY AUTO_INCREMENT, "
                + "uuid VARCHAR(36) NOT NULL, "
                + "player_name VARCHAR(32) NOT NULL, "
                + "crate_id VARCHAR(48) NOT NULL, "
                + "reward_id VARCHAR(64) NOT NULL, "
                + "rarity VARCHAR(16) NOT NULL, "
                + "created_at_ms BIGINT NOT NULL, "
                + "INDEX idx_rce_crate_hist_uuid (uuid), "
                + "INDEX idx_rce_crate_hist_crate (crate_id)"
                + ");";
    }

    private static String buildCratePendingDdl() {
        if (DatabaseManager.isSQLite()) {
            return "CREATE TABLE IF NOT EXISTS " + CRATE_PENDING_TABLE + " ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "uuid VARCHAR(36) NOT NULL, "
                    + "crate_id VARCHAR(48) NOT NULL, "
                    + "reward_id VARCHAR(64) NOT NULL, "
                    + "reward_json TEXT, "
                    + "created_at_ms BIGINT NOT NULL"
                    + "); "
                    + "CREATE INDEX IF NOT EXISTS idx_rce_crate_pend_uuid ON " + CRATE_PENDING_TABLE + " (uuid);";
        }
        return "CREATE TABLE IF NOT EXISTS " + CRATE_PENDING_TABLE + " ("
                + "id BIGINT PRIMARY KEY AUTO_INCREMENT, "
                + "uuid VARCHAR(36) NOT NULL, "
                + "crate_id VARCHAR(48) NOT NULL, "
                + "reward_id VARCHAR(64) NOT NULL, "
                + "reward_json TEXT, "
                + "created_at_ms BIGINT NOT NULL, "
                + "INDEX idx_rce_crate_pend_uuid (uuid)"
                + ");";
    }

    public static Map<String, CrateKeyRow> loadCrateKeysForUuidSync(UUID uuid) {
        Map<String, CrateKeyRow> out = new LinkedHashMap<>();
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT uuid, crate_id, amount, total_opened, pity_counter FROM " + CRATE_KEYS_TABLE + " WHERE uuid = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    CrateKeyRow row = new CrateKeyRow(
                            uuid, rs.getString("crate_id"), rs.getInt("amount"),
                            rs.getInt("total_opened"), rs.getInt("pity_counter")
                    );
                    out.put(row.crateId().toLowerCase(Locale.ROOT), row);
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading crate keys for {}: {}", uuid, ex.getMessage());
        }
        return out;
    }

    public static boolean modifyVirtualKeysSync(UUID uuid, String crateId, int delta, boolean setExact) {
        if (uuid == null || crateId == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String norm = truncate(crateId.toLowerCase(Locale.ROOT), 48);
        try (Connection conn = DatabaseManager.getConnection()) {
            boolean exists;
            int current = 0;
            try (PreparedStatement sel = conn.prepareStatement(
                    "SELECT amount FROM " + CRATE_KEYS_TABLE + " WHERE uuid = ? AND crate_id = ?")) {
                sel.setString(1, uuid.toString());
                sel.setString(2, norm);
                try (ResultSet rs = sel.executeQuery()) {
                    exists = rs.next();
                    if (exists) {
                        current = rs.getInt(1);
                    }
                }
            }
            int next = Math.max(0, setExact ? delta : current + delta);
            if (!exists) {
                try (PreparedStatement ins = conn.prepareStatement(
                        "INSERT INTO " + CRATE_KEYS_TABLE + " (uuid, crate_id, amount, total_opened, pity_counter) VALUES (?,?,?,0,0)")) {
                    ins.setString(1, uuid.toString());
                    ins.setString(2, norm);
                    ins.setInt(3, next);
                    ins.executeUpdate();
                    return true;
                }
            }
            try (PreparedStatement upd = conn.prepareStatement(
                    "UPDATE " + CRATE_KEYS_TABLE + " SET amount = ? WHERE uuid = ? AND crate_id = ?")) {
                upd.setInt(1, next);
                upd.setString(2, uuid.toString());
                upd.setString(3, norm);
                upd.executeUpdate();
                return true;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed modifying virtual keys ({} / {}): {}", uuid, norm, ex.getMessage());
            return false;
        }
    }

    public static boolean consumeVirtualKeyAtomicSync(UUID uuid, String crateId, int count) {
        if (uuid == null || crateId == null || count <= 0 || !DatabaseManager.isAvailable()) {
            return false;
        }
        String norm = truncate(crateId.toLowerCase(Locale.ROOT), 48);
        String sql = "UPDATE " + CRATE_KEYS_TABLE
                + " SET amount = amount - ? WHERE uuid = ? AND crate_id = ? AND amount >= ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, count);
            stmt.setString(2, uuid.toString());
            stmt.setString(3, norm);
            stmt.setInt(4, count);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Atomic virtual key deduction failed ({} / {}): {}", uuid, norm, ex.getMessage());
            return false;
        }
    }

    public static boolean recordCrateOpenStatsSync(UUID uuid, String crateId, boolean resetPity, int opensAdded) {
        if (uuid == null || crateId == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String norm = truncate(crateId.toLowerCase(Locale.ROOT), 48);
        try (Connection conn = DatabaseManager.getConnection()) {
            boolean exists;
            int opened = 0;
            int pity = 0;
            try (PreparedStatement sel = conn.prepareStatement(
                    "SELECT total_opened, pity_counter FROM " + CRATE_KEYS_TABLE + " WHERE uuid = ? AND crate_id = ?")) {
                sel.setString(1, uuid.toString());
                sel.setString(2, norm);
                try (ResultSet rs = sel.executeQuery()) {
                    exists = rs.next();
                    if (exists) {
                        opened = rs.getInt(1);
                        pity = rs.getInt(2);
                    }
                }
            }
            int nextOpened = opened + Math.max(1, opensAdded);
            int nextPity = resetPity ? 0 : pity + Math.max(1, opensAdded);
            if (!exists) {
                try (PreparedStatement ins = conn.prepareStatement(
                        "INSERT INTO " + CRATE_KEYS_TABLE + " (uuid, crate_id, amount, total_opened, pity_counter) VALUES (?,?,0,?,?)")) {
                    ins.setString(1, uuid.toString());
                    ins.setString(2, norm);
                    ins.setInt(3, nextOpened);
                    ins.setInt(4, nextPity);
                    ins.executeUpdate();
                    return true;
                }
            }
            try (PreparedStatement upd = conn.prepareStatement(
                    "UPDATE " + CRATE_KEYS_TABLE + " SET total_opened = ?, pity_counter = ? WHERE uuid = ? AND crate_id = ?")) {
                upd.setInt(1, nextOpened);
                upd.setInt(2, nextPity);
                upd.setString(3, uuid.toString());
                upd.setString(4, norm);
                upd.executeUpdate();
                return true;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed updating crate open stats ({} / {}): {}", uuid, norm, ex.getMessage());
            return false;
        }
    }

    public static Map<String, Integer> loadCrateWinCountsSync(UUID uuid, String crateId) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (uuid == null || crateId == null || !DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT reward_id, win_count FROM " + CRATE_WIN_COUNTS_TABLE + " WHERE uuid = ? AND crate_id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(crateId.toLowerCase(Locale.ROOT), 48));
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.put(rs.getString("reward_id"), rs.getInt("win_count"));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading crate win counts ({} / {}): {}", uuid, crateId, ex.getMessage());
        }
        return out;
    }

    public static void incrementCrateWinCountSync(UUID uuid, String crateId, String rewardId) {
        if (uuid == null || crateId == null || rewardId == null || !DatabaseManager.isAvailable()) {
            return;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + CRATE_WIN_COUNTS_TABLE + " (uuid, crate_id, reward_id, win_count) VALUES (?,?,?,1)"
                + " ON CONFLICT(uuid, crate_id, reward_id) DO UPDATE SET win_count = win_count + 1"
                : "INSERT INTO " + CRATE_WIN_COUNTS_TABLE + " (uuid, crate_id, reward_id, win_count) VALUES (?,?,?,1)"
                + " ON DUPLICATE KEY UPDATE win_count = win_count + 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(crateId.toLowerCase(Locale.ROOT), 48));
            stmt.setString(3, truncate(rewardId.toLowerCase(Locale.ROOT), 64));
            stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed incrementing crate win count: {}", ex.getMessage());
        }
    }

    public static List<CrateLocationRow> loadAllCrateLocationsSync() {
        List<CrateLocationRow> out = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT world, x, y, z, crate_id FROM " + CRATE_LOCATIONS_TABLE;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                out.add(new CrateLocationRow(
                        rs.getString("world"), rs.getInt("x"), rs.getInt("y"), rs.getInt("z"), rs.getString("crate_id")
                ));
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading crate locations: {}", ex.getMessage());
        }
        return out;
    }

    public static boolean saveCrateLocationSync(CrateLocationRow row) {
        if (row == null || row.world() == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + CRATE_LOCATIONS_TABLE + " (world, x, y, z, crate_id) VALUES (?,?,?,?,?)"
                + " ON CONFLICT(world, x, y, z) DO UPDATE SET crate_id=excluded.crate_id"
                : "INSERT INTO " + CRATE_LOCATIONS_TABLE + " (world, x, y, z, crate_id) VALUES (?,?,?,?,?)"
                + " ON DUPLICATE KEY UPDATE crate_id=VALUES(crate_id)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(row.world(), 128));
            stmt.setInt(2, row.x());
            stmt.setInt(3, row.y());
            stmt.setInt(4, row.z());
            stmt.setString(5, truncate(row.crateId().toLowerCase(Locale.ROOT), 48));
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed saving crate location: {}", ex.getMessage());
            return false;
        }
    }

    public static boolean deleteCrateLocationSync(String world, int x, int y, int z) {
        if (world == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "DELETE FROM " + CRATE_LOCATIONS_TABLE + " WHERE world = ? AND x = ? AND y = ? AND z = ?")) {
            stmt.setString(1, truncate(world, 128));
            stmt.setInt(2, x);
            stmt.setInt(3, y);
            stmt.setInt(4, z);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed deleting crate location: {}", ex.getMessage());
            return false;
        }
    }

    public static void insertCrateHistorySync(UUID uuid, String playerName, String crateId, String rewardId, String rarity, long nowMs) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return;
        }
        String sql = "INSERT INTO " + CRATE_HISTORY_TABLE + " (uuid, player_name, crate_id, reward_id, rarity, created_at_ms) VALUES (?,?,?,?,?,?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(playerName != null ? playerName : "unknown", 32));
            stmt.setString(3, truncate(crateId != null ? crateId : "", 48));
            stmt.setString(4, truncate(rewardId != null ? rewardId : "", 64));
            stmt.setString(5, truncate(rarity != null ? rarity : "COMMON", 16));
            stmt.setLong(6, nowMs);
            stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed inserting crate history: {}", ex.getMessage());
        }
    }

    public static List<CrateHistoryRow> loadCrateHistorySync(UUID uuidOrNull, int limit) {
        List<CrateHistoryRow> out = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return out;
        }
        int safeLimit = Math.max(1, Math.min(200, limit));
        String sql = uuidOrNull != null
                ? "SELECT id, uuid, player_name, crate_id, reward_id, rarity, created_at_ms FROM " + CRATE_HISTORY_TABLE
                + " WHERE uuid = ? ORDER BY created_at_ms DESC LIMIT ?"
                : "SELECT id, uuid, player_name, crate_id, reward_id, rarity, created_at_ms FROM " + CRATE_HISTORY_TABLE
                + " ORDER BY created_at_ms DESC LIMIT ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            if (uuidOrNull != null) {
                stmt.setString(1, uuidOrNull.toString());
                stmt.setInt(2, safeLimit);
            } else {
                stmt.setInt(1, safeLimit);
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.add(new CrateHistoryRow(
                            rs.getLong("id"), UUID.fromString(rs.getString("uuid")), rs.getString("player_name"),
                            rs.getString("crate_id"), rs.getString("reward_id"), rs.getString("rarity"),
                            rs.getLong("created_at_ms")
                    ));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading crate history: {}", ex.getMessage());
        }
        return out;
    }

    public static long insertCratePendingClaimSync(UUID uuid, String crateId, String rewardId, boolean usedFallback, long nowMs) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return -1L;
        }
        String sql = "INSERT INTO " + CRATE_PENDING_TABLE + " (uuid, crate_id, reward_id, reward_json, created_at_ms) VALUES (?,?,?,?,?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(crateId, 48));
            stmt.setString(3, truncate(rewardId, 64));
            stmt.setString(4, usedFallback ? "fallback=true" : "fallback=false");
            stmt.setLong(5, nowMs);
            stmt.executeUpdate();
            try (ResultSet keys = stmt.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 1L;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed inserting pending crate claim: {}", ex.getMessage());
            return -1L;
        }
    }

    public static List<CratePendingRow> popAllCratePendingClaimsSync(UUID uuid) {
        List<CratePendingRow> out = new ArrayList<>();
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return out;
        }
        String sel = "SELECT id, uuid, crate_id, reward_id, reward_json, created_at_ms FROM "
                + CRATE_PENDING_TABLE + " WHERE uuid = ? ORDER BY created_at_ms ASC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sel)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String meta = rs.getString("reward_json");
                    out.add(new CratePendingRow(
                            rs.getLong("id"), uuid, rs.getString("crate_id"), rs.getString("reward_id"),
                            "fallback=true".equals(meta), rs.getLong("created_at_ms")
                    ));
                }
            }
            if (!out.isEmpty()) {
                try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + CRATE_PENDING_TABLE + " WHERE uuid = ?")) {
                    del.setString(1, uuid.toString());
                    del.executeUpdate();
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed popping pending crate claims for {}: {}", uuid, ex.getMessage());
        }
        return out;
    }

    public static void applySqlitePragmas() {
        if (!DatabaseManager.isAvailable() || !DatabaseManager.isSQLite()) {
            return;
        }
        try (Connection conn = DatabaseManager.getConnection();
             java.sql.Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA journal_mode=WAL;");
            stmt.execute("PRAGMA synchronous=NORMAL;");
            stmt.execute("PRAGMA busy_timeout=5000;");
            SqlitePragmaSnapshot snap = readSqlitePragmaSnapshot(conn);
            LOGGER.info("[RareCandyEssentials] SQLite hardened (journal_mode={}, synchronous={}, busy_timeout={}ms, maxPoolSize={}).",
                    snap.journalMode(), snap.synchronous(), snap.busyTimeoutMs(), snap.maxPoolSize());
        } catch (SQLException ex) {
            LOGGER.warn("[RareCandyEssentials] Failed applying SQLite WAL pragmas: {}", ex.getMessage());
        }
    }

    public static SqlitePragmaSnapshot getSqlitePragmaSnapshot() {
        if (!DatabaseManager.isAvailable() || !DatabaseManager.isSQLite()) {
            return new SqlitePragmaSnapshot("none", -1, -1, 0);
        }
        try (Connection conn = DatabaseManager.getConnection()) {
            return readSqlitePragmaSnapshot(conn);
        } catch (SQLException ex) {
            LOGGER.warn("[RareCandyEssentials] Failed reading SQLite pragma snapshot: {}", ex.getMessage());
            return new SqlitePragmaSnapshot("error", -1, -1, 0);
        }
    }

    private static SqlitePragmaSnapshot readSqlitePragmaSnapshot(Connection conn) throws SQLException {
        String mode = "unknown";
        int sync = -1;
        int timeout = -1;
        try (java.sql.Statement s = conn.createStatement()) {
            try (ResultSet rs = s.executeQuery("PRAGMA journal_mode;")) {
                if (rs.next()) {
                    mode = String.valueOf(rs.getString(1));
                }
            }
            try (ResultSet rs = s.executeQuery("PRAGMA synchronous;")) {
                if (rs.next()) {
                    sync = rs.getInt(1);
                }
            }
            try (ResultSet rs = s.executeQuery("PRAGMA busy_timeout;")) {
                if (rs.next()) {
                    timeout = rs.getInt(1);
                }
            }
        }
        int poolMax = resolvePoolMaxSizeViaReflection();
        return new SqlitePragmaSnapshot(mode, sync, timeout, poolMax);
    }

    private static int resolvePoolMaxSizeViaReflection() {
        try {
            java.lang.reflect.Field field = DatabaseManager.class.getDeclaredField("dataSource");
            field.setAccessible(true);
            Object ds = field.get(null);
            if (ds == null) {
                return 0;
            }
            Object val = ds.getClass().getMethod("getMaximumPoolSize").invoke(ds);
            return val instanceof Number n ? n.intValue() : 0;
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] Could not inspect pool maximumPoolSize: {}", ex.getMessage());
            return 0;
        }
    }

    public static boolean upsertIpAllowlistSync(AllowlistRow row) {
        if (row == null || row.uuid() == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT INTO " + IP_ALLOWLIST_TABLE + " (uuid, username, added_by, created_at_ms) VALUES (?,?,?,?)"
                + " ON CONFLICT(uuid) DO UPDATE SET username=excluded.username, added_by=excluded.added_by, created_at_ms=excluded.created_at_ms"
                : "INSERT INTO " + IP_ALLOWLIST_TABLE + " (uuid, username, added_by, created_at_ms) VALUES (?,?,?,?)"
                + " ON DUPLICATE KEY UPDATE username=VALUES(username), added_by=VALUES(added_by), created_at_ms=VALUES(created_at_ms)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, row.uuid().toString());
            stmt.setString(2, truncate(row.username(), 32));
            stmt.setString(3, truncate(row.addedBy(), 64));
            stmt.setLong(4, row.createdAtMs());
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed saving IP allowlist entry: {}", ex.getMessage());
            return false;
        }
    }

    public static boolean deleteIpAllowlistSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement("DELETE FROM " + IP_ALLOWLIST_TABLE + " WHERE uuid = ?")) {
            stmt.setString(1, uuid.toString());
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed deleting IP allowlist entry: {}", ex.getMessage());
            return false;
        }
    }

    public static List<AllowlistRow> loadAllIpAllowlistSync() {
        List<AllowlistRow> out = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = "SELECT uuid, username, added_by, created_at_ms FROM " + IP_ALLOWLIST_TABLE + " ORDER BY username ASC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                out.add(new AllowlistRow(
                        UUID.fromString(rs.getString("uuid")),
                        rs.getString("username"),
                        rs.getString("added_by"),
                        rs.getLong("created_at_ms")
                ));
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading IP allowlist: {}", ex.getMessage());
        }
        return out;
    }

    public static int deleteIpHistoryByUuidSync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return 0;
        }
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement("DELETE FROM " + IP_HISTORY_TABLE + " WHERE uuid = ?")) {
            stmt.setString(1, uuid.toString());
            return stmt.executeUpdate();
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed clearing IP history for {}: {}", uuid, ex.getMessage());
            return 0;
        }
    }

    public static List<NameHistoryEntry> findNameHistorySync(UUID uuidOrNull, String usernameOrNull) {
        List<NameHistoryEntry> out = new ArrayList<>();
        if (!DatabaseManager.isAvailable()) {
            return out;
        }
        String sql = uuidOrNull != null
                ? "SELECT uuid, username, MIN(first_seen_ms) AS first_ms, MAX(last_seen_ms) AS last_ms FROM "
                + IP_HISTORY_TABLE + " WHERE uuid = ? GROUP BY uuid, username ORDER BY last_ms DESC"
                : "SELECT uuid, username, MIN(first_seen_ms) AS first_ms, MAX(last_seen_ms) AS last_ms FROM "
                + IP_HISTORY_TABLE + " WHERE LOWER(username) = LOWER(?) GROUP BY uuid, username ORDER BY last_ms DESC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            if (uuidOrNull != null) {
                stmt.setString(1, uuidOrNull.toString());
            } else {
                stmt.setString(1, usernameOrNull != null ? usernameOrNull.trim() : "");
            }
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.add(new NameHistoryEntry(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("username"),
                            rs.getLong("first_ms"),
                            rs.getLong("last_ms")
                    ));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading name history: {}", ex.getMessage());
        }
        return out;
    }

    public static Optional<AllowlistRow> findLatestUuidByNameSync(String username) {
        if (username == null || username.isBlank() || !DatabaseManager.isAvailable()) {
            return Optional.empty();
        }
        String sql = "SELECT uuid, username, last_join_ms FROM " + USERS_TABLE
                + " WHERE LOWER(username) = LOWER(?) ORDER BY last_join_ms DESC LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, username.trim());
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new AllowlistRow(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("username"),
                            "users",
                            rs.getLong("last_join_ms")
                    ));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed looking up latest UUID for {}: {}", username, ex.getMessage());
        }
        return Optional.empty();
    }

    public static Set<String> loadKitUnlocksForUuidSync(UUID uuid) {
        Set<String> out = new LinkedHashSet<>();
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return out;
        }
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "SELECT kit_id FROM " + KIT_UNLOCKS_TABLE + " WHERE uuid = ?")) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getString("kit_id").toLowerCase(Locale.ROOT));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading kit unlocks for {}: {}", uuid, ex.getMessage());
        }
        return out;
    }

    public static boolean recordKitUnlockSync(UUID uuid, String kitId, long nowMs) {
        if (uuid == null || kitId == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT OR IGNORE INTO " + KIT_UNLOCKS_TABLE + " (uuid, kit_id, unlocked_at_ms) VALUES (?,?,?)"
                : "INSERT IGNORE INTO " + KIT_UNLOCKS_TABLE + " (uuid, kit_id, unlocked_at_ms) VALUES (?,?,?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(kitId.toLowerCase(Locale.ROOT), 48));
            stmt.setLong(3, nowMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed recording kit unlock: {}", ex.getMessage());
            return false;
        }
    }

    public static int countRewardIpClaimsInWindowSync(String ip, String track, String windowKey, UUID excludeUuid) {
        if (ip == null || ip.isBlank() || !DatabaseManager.isAvailable()) {
            return 0;
        }
        String sql = "SELECT COUNT(DISTINCT uuid) FROM " + REWARD_IP_CLAIMS_TABLE
                + " WHERE ip_address = ? AND track = ? AND window_key = ? AND uuid <> ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(ip.trim(), 64));
            stmt.setString(2, truncate(track.toLowerCase(Locale.ROOT), 16));
            stmt.setString(3, truncate(windowKey, 32));
            stmt.setString(4, excludeUuid != null ? excludeUuid.toString() : "");
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed counting reward IP claims: {}", ex.getMessage());
            return 0;
        }
    }

    public static boolean recordRewardIpClaimSync(String ip, String track, UUID uuid, String windowKey, long nowMs) {
        if (ip == null || ip.isBlank() || uuid == null || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT OR IGNORE INTO " + REWARD_IP_CLAIMS_TABLE
                + " (ip_address, track, uuid, window_key, claimed_at_ms) VALUES (?,?,?,?,?)"
                : "INSERT IGNORE INTO " + REWARD_IP_CLAIMS_TABLE
                + " (ip_address, track, uuid, window_key, claimed_at_ms) VALUES (?,?,?,?,?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(ip.trim(), 64));
            stmt.setString(2, truncate(track.toLowerCase(Locale.ROOT), 16));
            stmt.setString(3, uuid.toString());
            stmt.setString(4, truncate(windowKey, 32));
            stmt.setLong(5, nowMs);
            stmt.executeUpdate();
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed recording reward IP claim: {}", ex.getMessage());
            return false;
        }
    }

    public static boolean tryClaimCrateMilestoneSync(UUID uuid, String crateId, int threshold, long nowMs) {
        if (uuid == null || crateId == null || threshold <= 0 || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT OR IGNORE INTO " + CRATE_MILESTONES_TABLE + " (uuid, crate_id, threshold, claimed_at_ms) VALUES (?,?,?,?)"
                : "INSERT IGNORE INTO " + CRATE_MILESTONES_TABLE + " (uuid, crate_id, threshold, claimed_at_ms) VALUES (?,?,?,?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(crateId.toLowerCase(Locale.ROOT), 48));
            stmt.setInt(3, threshold);
            stmt.setLong(4, nowMs);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed claiming crate milestone: {}", ex.getMessage());
            return false;
        }
    }

    public static Set<Integer> loadClaimedCrateMilestonesSync(UUID uuid, String crateId) {
        Set<Integer> out = new LinkedHashSet<>();
        if (uuid == null || crateId == null || !DatabaseManager.isAvailable()) {
            return out;
        }
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                     "SELECT threshold FROM " + CRATE_MILESTONES_TABLE + " WHERE uuid = ? AND crate_id = ?")) {
            stmt.setString(1, uuid.toString());
            stmt.setString(2, truncate(crateId.toLowerCase(Locale.ROOT), 48));
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getInt("threshold"));
                }
            }
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed loading crate milestones: {}", ex.getMessage());
        }
        return out;
    }

    public static boolean tryConsumeCrateGlobalLimitSync(String crateId, String rewardId, int maxWins, int resetHours, long nowMs) {
        if (crateId == null || rewardId == null || maxWins <= 0 || !DatabaseManager.isAvailable()) {
            return true;
        }
        String normCrate = truncate(crateId.toLowerCase(Locale.ROOT), 48);
        String normReward = truncate(rewardId.toLowerCase(Locale.ROOT), 64);
        long nextReset = resetHours > 0 ? nowMs + (resetHours * 3_600_000L) : 0L;
        try (Connection conn = DatabaseManager.getConnection()) {
            int count = 0;
            long resetAt = 0L;
            boolean exists;
            try (PreparedStatement sel = conn.prepareStatement(
                    "SELECT win_count, reset_at_ms FROM " + CRATE_GLOBAL_LIMITS_TABLE + " WHERE crate_id = ? AND reward_id = ?")) {
                sel.setString(1, normCrate);
                sel.setString(2, normReward);
                try (ResultSet rs = sel.executeQuery()) {
                    exists = rs.next();
                    if (exists) {
                        count = rs.getInt(1);
                        resetAt = rs.getLong(2);
                    }
                }
            }
            if (exists && resetAt > 0L && nowMs >= resetAt) {
                count = 0;
                resetAt = nextReset;
            }
            if (count >= maxWins) {
                return false;
            }
            int updatedCount = count + 1;
            long updatedReset = (resetAt > 0L) ? resetAt : nextReset;
            if (!exists) {
                try (PreparedStatement ins = conn.prepareStatement(
                        "INSERT INTO " + CRATE_GLOBAL_LIMITS_TABLE + " (crate_id, reward_id, win_count, reset_at_ms) VALUES (?,?,?,?)")) {
                    ins.setString(1, normCrate);
                    ins.setString(2, normReward);
                    ins.setInt(3, updatedCount);
                    ins.setLong(4, updatedReset);
                    ins.executeUpdate();
                }
            } else {
                try (PreparedStatement upd = conn.prepareStatement(
                        "UPDATE " + CRATE_GLOBAL_LIMITS_TABLE + " SET win_count = ?, reset_at_ms = ? WHERE crate_id = ? AND reward_id = ?")) {
                    upd.setInt(1, updatedCount);
                    upd.setLong(2, updatedReset);
                    upd.setString(3, normCrate);
                    upd.setString(4, normReward);
                    upd.executeUpdate();
                }
            }
            return true;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed updating crate global win limit: {}", ex.getMessage());
            return false;
        }
    }

    public static boolean trySpendKeySerialSync(String serialId, String crateId, UUID uuid, String playerName, long nowMs) {
        if (serialId == null || serialId.isBlank() || !DatabaseManager.isAvailable()) {
            return false;
        }
        String sql = DatabaseManager.isSQLite()
                ? "INSERT OR IGNORE INTO " + CRATE_SPENT_SERIALS_TABLE
                + " (serial_id, crate_id, used_by_uuid, used_by_name, used_at_ms) VALUES (?,?,?,?,?)"
                : "INSERT IGNORE INTO " + CRATE_SPENT_SERIALS_TABLE
                + " (serial_id, crate_id, used_by_uuid, used_by_name, used_at_ms) VALUES (?,?,?,?,?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, truncate(serialId.trim(), 64));
            stmt.setString(2, truncate(crateId != null ? crateId.toLowerCase(Locale.ROOT) : "", 48));
            stmt.setString(3, uuid != null ? uuid.toString() : "");
            stmt.setString(4, truncate(playerName != null ? playerName : "unknown", 32));
            stmt.setLong(5, nowMs);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed recording spent crate key serial: {}", ex.getMessage());
            return false;
        }
    }

    public static boolean deleteCratePendingClaimByIdSync(long id) {
        if (id <= 0L || !DatabaseManager.isAvailable()) {
            return false;
        }
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement del = conn.prepareStatement("DELETE FROM " + CRATE_PENDING_TABLE + " WHERE id = ?")) {
            del.setLong(1, id);
            return del.executeUpdate() > 0;
        } catch (SQLException ex) {
            LOGGER.error("[RareCandyEssentials] Failed deleting pending crate claim #{}: {}", id, ex.getMessage());
            return false;
        }
    }
}
