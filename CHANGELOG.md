# Changelog

All notable changes to `RareCandyEssentials` are documented here.

## 1.2.0-rc.7 - Full SuperVanish Stealth Pack, LiteBans Extras & EssentialsX Utilities

- SuperVanish (`VanishConfig`, `VanishService`, `VanishCommands`, `ModerationListener`): fixed async relog visibility race via synchronous `reloadFromDatabase()` preload (preserving `VANISHED` across logout when `vanish_persist_across_relog = true`), added opt-in `rarecandyessentials.vanish.join`, layered `rarecandyessentials.vanish.level.<1..100>`, `/vanish list` (`/vlist`), `/vanish interact` (`/vi`), fake quit/join toggles, 2s action-bar indicator, staff notify broadcasts, auto-fly and particle-free Night Vision with state restore, `VanillaGameEvent`/XP/farmland-trample/projectile stealth cancellation, silent sleep skipping, and expanded read-only silent container peeking (chest, ender chest, barrel, shulker, furnace, hopper, dispenser, dropper, brewing stand).
- LiteBans extras (`LiteBansExtraConfig`, `StaffNotesAndExtrasService`, `ChatFilterService`, `ModerationExtraCommands`, additive migrations `v38-v40`): added `rce_player_notes` (`/note`), `rce_punishment_evidence` (`/proof`), `rce_shadow_mutes` (`/shadowmute`, `/unshadowmute`), `/editpunishment <id> <reason|duration|proof>`, `/historyfilter`, `/geoip` (disabled by default, configurable HTTP endpoint), `/importpunishments <vanilla|csv>`, alt-on-join alerts, `max_accounts_per_ip`, optional MySQL cross-server polling sync, and optional `[chat_filter]` (disabled by default for FlectonePulse compatibility).
- EssentialsX utilities (`EssentialsExtraConfig`, `FreezeService`, `EssentialsExtraCommands`, `EssentialsExtraListener`): added `/freeze` & `/unfreeze`, `/potion`, `/customtext` (reusing `TextFileStore`), `/backup`, `/userdata purge <player> --confirm` (preserves punishments and IP history), and optional `[antibuild]` rules in `config/gameplay.toml`.
- Added `ParityEnhancementsTest` and extended `VanishAndJailPolicyTest`.

## 1.2.0-rc.7 - Mutelist, Warnlist, Own-Unmute & Per-Mode Gamemode Permissions

- Added `/mutelist [page]` (`rarecandyessentials.command.mutelist`) and `/warnlist [page]` (`rarecandyessentials.command.warnlist`) in `ModerationInvestigationCommands`, backed by `EssentialsDatabase.loadActiveMutesSync` and `loadAllActiveWarningsSync`.
- Added `rarecandyessentials.unmute.own` allowing staff to run `/unmute` only on active mutes they issued themselves (checked by actor UUID with legacy actor name fallback).
- Split gamemode permissions per mode (`rarecandyessentials.gamemode.survival`, `.creative`, `.adventure`, `.spectator`) wired to both `/egamemode` (`/gamemode`) and `/gms`, `/gmc`, `/gma`, `/gmsp`.
- Documented `rarecandyessentials.nick.hex` in `docs/permissions.md` and `PERMISSIONS.md`.

## 1.2.0-rc.7 - Fix Reward Leaderboard SQL Query

- Fixed `EssentialsDatabase.loadRewardTopSync` missing `cycle_playtime_ms, cycle_day_key` in its `SELECT` list, which caused `no such column: 'cycle_playtime_ms'` errors when opening `/daily top` or the Streak Leaderboard.
- Added regression assertion in `RewardsSystemTest`.

## 1.2.0-rc.7 - SuperVanish F5 Transparency, Tracking Hide Guard & Read-Only Protections

- Added transient packet-only `rce_vanish` `PlayerTeam` (`setSeeFriendlyInvisibles(true)`, `CollisionRule.NEVER`, never saved to `scoreboard.dat`) in `VanishService` sent to vanished players and authorized `rarecandyessentials.vanish.see` seers so vanished staff render semi-transparent in F5 instead of disappearing completely.
- Added `PlayerEvent.StartTracking` guard (immediate + next-tick `hideFromViewer`) in `ModerationListener` so non-seers entering chunk range never see a vanished player's body, armor, or held items.
- Added read-only Spectator-like protections while vanished (cancels block break, block place, `AttackEntityEvent`, `LivingIncomingDamageEvent`, off-hand block clicks, and non-container right-clicks while preserving silent read-only chest/barrel/shulker peeking).
- Extended `VanishAndJailPolicyTest`.

## 1.2.0-rc.7 - Seamless GUI Transitions (Zero Cursor Reset) & In-Place Updates

- Added `SeamlessMenuNavigator` (`MenuProvider.shouldTriggerClientSideContainerClosingOnOpen() == false` verified via `javap` against NeoForge `21.1.248` `ServerPlayer.openMenu`), `SeamlessConfirmGui`, and in-place `LockedChestMenu.openOrRefreshReadOnly` / `replaceTopContents` with `100ms` per-player debounce and `expectedSourceMenu` double-click race protection.
- Migrated all Rewards (`RewardsHubGui`, `DailyCalendarGui`, `TrackRewardGui`, `RewardEditorGui`, `RewardLeaderboardGui`, `RewardStatsGui`), Home (`HomeBrowserGui`), Warp (`WarpBrowserGui`), and Staff (`StaffPlayerBrowserGui`) GUIs off `RareCandyAPI` `RareCandyGui`/`PageableGui`/`ConfirmGui` onto `LockedChestMenu` + `SeamlessMenuNavigator` (extending 5-layer `rce_gui_locked` anti-dupe coverage across all read-only menus while keeping Creative post-close sweeps active on final ESC/Close).
- Converted all claims (including `KitPreviewGui` and `DailyCalendarGui`, preserving current page!), `KitEditorGui` toggles/adjustments, and `RewardEditorGui` actions to zero-reopen in-place updates; routed `InspectionEditMenu.open` and all Kit/Reward/Home/Warp/Staff transitions through `SeamlessMenuNavigator` with safe carried-item handling (`RETURN_NON_LOCKED` on writable non-snapshot menus, `WIPE_ALL` on read-only and snapshot-restoring `KitEditorGui.openContentsEditor`); added `super.removed(viewer)` in `SellChestGui` so held cursor items are never lost on close.
- Preserved shift-click whois in `StaffPlayerBrowserGui` and added `SeamlessMenuNavigatorTest`.

## 1.2.0-rc.7 - Live & Offline /invsee and /endersee Inspection Upgrade

- Upgraded `/invsee <player>` (alias `/inv`), `/endersee <player>` (aliases `/ecsee`), and `/enderchest [player]` (`/ec`) inside `essentials_core` with strict two-tier View-Only vs View+Edit permission separation (`rarecandyessentials.invsee`, `.invsee.modify`, `.invsee.offline`, `.invsee.exempt`, `.invsee.exempt.bypass`, `.endersee`, `.endersee.modify`, `.endersee.offline`, `.endersee.exempt`, `.endersee.exempt.bypass`, `.enderchest`).
- Added `[inspection]` section to `config/gameplay.toml` (`enable_invsee`, `enable_endersee`, `enable_offline_inspection`, `live_refresh_ticks = 5`, `log_inventory_edits = true`).
- Implemented 6-row (54-slot) `/invsee` layout (`0..26` main, `27..35` hotbar, `36..44` locked divider, `45..48` helmet/chest/legs/boots, `50` offhand, `49/51/52` spacers, `53` status indicator) and 3-row (27-slot) `/endersee` layout.
- Separated View-Only (`LockedChestMenu` with detached `rce_gui_locked = 1b` snapshots auto-refreshed on `ServerTickEvent.Post`) from Edit Mode (`InspectionEditMenu` preserving non-locked cursor items on close, locking divider/spacer slots, calling `broadcastChanges()`, enforcing concurrent offline-editor locking, logout close guards, login abort guards preventing `.dat` overwrites, atomic temp-file `.dat` writes, and INFO audit logging).
- Added `InspectionLayout`, `OfflinePlayerDataStorage`, `InspectionEditMenu`, and `InventoryInspectionTest`.

## 1.2.0-rc.7 - Module Streamlining, Home Bed Guard, Pixelmon 9.4.4 Compat & RTP Chunk Fix

- Permanently removed the built-in Crates module, Discord bridge module, isolated runtime library loader (`RuntimeLibraryManager` / `MiniMessageRuntimeAdapter`), and `connections.toml` (`ConnectionsConfig`) since the server uses external StellarCrates and FlectonePulse; extracted `CapturingCommandSource` to `com.rarecandy.essentials.util` and inlined `stripMinecraftFormatting` in `RankPlaceholderResolver`.
- Removed `rce_crate_*` and `rce_discord_*` table creation on fresh databases by converting migrations `16`, `17`, `20`, `26-30`, and `34-36` to harmless `SELECT 1;` no-ops (zero `DROP TABLE` statements on existing databases).
- Fixed `/home bed` permission leak across `/home` tab-completion, `/homes`, `HomeBrowserGui`, and `/home bed` execution (`HomeService.isBedHomeName`, `canAccessHomeName`, `filterVisibleHomes`).
- Added bytecode-verified `PixelmonPermissionCompat` (`core.toml` `[permissions].fix_pixelmon_missing_permission_nodes = true`) registering the 4 missing Pixelmon 9.4.4 `.other` nodes (`pixelmon.command.givemoney.other`, `lightdrain.other`, `pokerestart.other`, `teraorb.other`) into `PlayerHelper.PERMISSION_NODES` and `PermissionGatherEvent.Nodes` at `EventPriority.LOW` without overwriting existing entries.
- Fixed `/rtp` and `/tpr` chunk-loading root cause on NeoForge 1.21.1 (`level.getChunk(..., ChunkStatus.FULL, true)` + `chunk.getHeight(...)` instead of reading unloaded chunks at `minBuildHeight = -64`), added dimension ID normalization (`overworld` <-> `minecraft:overworld`), `avoid_ocean_biomes = true`, sturdy/collision/hazard checks, per-player in-flight lock, and structured rejection counter `WARN` logs.
- Added `HomeBedPermissionTest`, `PixelmonPermissionCompatTest`, and `RtpSafetyAndNormalizationTest`.

## 1.2.0-rc.7 - Per-Track Cycle Playtime Gates & Spaced Rewards GUIs

- Added per-track `min_playtime_minutes` and `playtime_mode` (`DAY_AFTER_RESET`, `SINCE_RESET_CAPPED`, `LIFETIME`) in `config/rewards.toml` (`daily = 10m DAY_AFTER_RESET`, `weekly = 30m SINCE_RESET_CAPPED`, `monthly = 60m SINCE_RESET_CAPPED`), backed by migration `v37` (`rce_reward_progress.cycle_playtime_ms` and `cycle_day_key`, zeroed atomically on claim).
- Updated `DailyCalendarGui` and `TrackRewardGui` to render 1-slot-spaced layouts (`[10, 12, 14, 16, 28, 30, 32, 34]` on 6-row calendars, `[10, 12, 14, 16]` for 4 weekly tiers, `[11, 13, 15]` for 3 monthly tiers), hidden-tooltip black/gray framing, cycle playtime clocks, and themed `tier.icon()` icons (including Master Ball icons on locked milestones).
- Added unit and SQLite regression coverage in `RewardsSystemTest`.

## 1.2.0-rc.6 - Self-Documenting TOMLs, Kits GUI Customization, Creative Ghost Defense & Live QA Fixes

- Upgraded all 22 bundled `.toml` templates and programmatic TOML writers (`KitConfigStore.saveKit`, `RewardConfigStore.saveTrackTiers`, `CrateConfigStore.saveCrate`) to the ASCII `#` self-documenting configuration standard; added `TomlTemplateDocumentationTest`.
- Added config-driven 6-row (`54`-slot) ChestMenu defaults (`tinted_glass` outer frame, `black_stained_glass_pane` fill, `hide_tooltip = true`, 1-slot spacing, `minecraft:oak_door` Back) across `[gui.hub]`, `[gui.category_default]`, `[gui.preview]`, `CratesHubGui`, and bundled `crates/*.toml` (`preview_rows = 6`), plus per-kit `preview_rows` / `[[preview_decorations]]`, configurable `*_material` button keys, strict 4-step render ordering (`filler` -> `decorations` -> `content` -> `buttons`), deferred `server.execute(...)` menu transitions across Kits/Rewards/Crates GUIs, bottom-row auto-anchoring on smaller `preview_rows`, and direct `[display_icons]` SNBT parsing.
- Added 5-layer Creative-safe anti-dupe protection (`LockedChestMenu`, `GuiSecurityUtil`, always-registered `GuiSecurityListener` at `EventPriority.HIGHEST` on interactions/use/toss/close/login/tick with 10-tick post-close watch on ticks `1, 3, 5, 10`, `"rce_gui_locked"` sentinel skipping in capture/import/save/addhand).
- Added full 41-slot kit capture commands (`/kit create <id> [--empty] [category]`, `/kit setitems`, `/kit addhand`, `/kit seticon <id> [state]`), `/kit edit` manager GUI (`[+ Create New Kit]` chat prompt), and `/kit edit <id>` settings + 54-slot contents editor grid (exact admin inventory snapshot restore on close).
- Fixed `/spawnmob` exact spawn counting (`tryAddFreshEntityWithPassengers`, `wasEntityAdded`, explicit error when `0` spawn), upgraded `/give`/`/egive` (and `/item`/`/i`) to `EntityArgument.players()` + `ItemCodecHelper.parseString` (plus selector upgrades on `/heal`, `/feed`, `/fly`, `/god`, `/clearinventory`/`/ci`/`/clear`, `/etp`/`/tp`/`/tpo`, `/tphere`/`/tpohere`), and standardized `-1` as infinite/unlimited across configs and duration parsing.
- Added `KitGuiAndSecurityTest` and `LiveQaBugfixRegressionTest` (`222/222` JUnit 5 tests passing; `:jarJar NO-SOURCE`).

## 1.2.0-rc.5 - Moderation Suite, Rewards, Crates, Hardening & RareCandyAPI 1.1.0 Item Codec

- Upgraded dependency to `RareCandyAPI` `1.1.0` (`[1.1.0,2.0.0)`) and wired `KitItemSerializer`, Kits, Rewards, Crates, crate keys, and all 9 related GUIs to `ItemCodecHelper`, `ItemSpec`, and `CustomItemRegistry` (`@item:<id> x<count>`, inline bracket components, lossless 1.21.1 SNBT, optional `icon_snbt`/`icon_components`/`icon_custom_model_data`/`icon_glint`, crate `[key].snbt`/`[key].components`, and `[[item_specs]]`).
- Added full LiteBans-style Moderation Suite (`config/moderation.toml`, duration/flag/template/IP policy engine, `/allow`, `/unlink`, `/ipreport`, `/namehistory`, `/lastuuid`, offline case-insensitive ban checks, loopback IP-ban guard, and `override_vanilla_moderation` toggle).
- Added Daily, Weekly, and Monthly Rewards system (`config/rewards.toml`, `rewards/*.toml`, `cooldown`/`calendar` resets, streaks, playtime gating, `max_claims_per_ip`, `auto_claim_on_join`, physical reward chests with `TextDisplay` holograms, multi-page GUIs, and in-game editor).
- Added full Server-Side Crates system (`config/crates.toml`, `crates/*.toml`, 7 vanilla-compatible animation modes `CSGO`/`ROULETTE`/`WHEEL`/`COSMIC`/`WONDER`/`QUICK`/`INSTANT`, bulk open, atomic key deduction, crash-safe `rce_crate_pending_claims`, `serial_keys` dupe detection, milestones, global caps, `grant_keys` crate-ception, portable crate items, radius-bounded particles/holograms, concurrent world animation cap, and in-game editor).
- Added master `[modules]` gates (`enable_essentials_core`, `enable_moderation`, `enable_kits`, `enable_rewards`, `enable_crates`, `enable_discord`, `/ess modules`), SQLite WAL pragmas (`journal_mode=WAL`, `synchronous=NORMAL`, `busy_timeout=5000ms`), migrations `v23`-`v36`, PlayerKits 2 hardening (atomic pre-claim lock, smart `auto_armor`/`auto_offhand`, placeholder conditions, `rce_kit_unlocks`), Discord scoped `debug_categories`, and `MiniMessageRuntimeAdapter` public `LegacyComponentSerializer$Builder` fix.
- Updated documentation (`docs/moderation.md`, `docs/rewards.md`, `docs/crates.md`, `docs/commands.md`, `docs/kits.md`, `docs/configuration.md`, `docs/permissions.md`, `docs/discord-setup.md`, `docs/getting-started.md`, `README.md`) and automated verification harness (`scripts/verify-preupload.ps1`, `RealServerCommandAndDefaultsTest`, `ItemCodecIntegrationTest`; `210/210` JUnit 5 tests passing).

## 1.2.0-rc.4 - Ascension-Grade Configs, Isolated Runtime Libraries & Discord Bridge Polish

- Added `com.rarecandy.essentials.libs.RuntimeLibraryManager`, `LibraryArtifact`, and `MiniMessageRuntimeAdapter` managing 7 pinned, SHA-256-verified pure-Java Kyori Adventure `4.17.0` JARs (`648,026` bytes total) under `config/rarecandyessentials/libraries/` with a `libraries.toml` manifest, offline cache reuse, tamper deletion/rejection, forbidden-artifact guard (blocking HikariCP, sqlite-jdbc, mysql-connector-j, SLF4J, Gson, Guava, NightConfig, and kotlin-stdlib), and clean `URLClassLoader.close()` on shutdown.
- Isolated secrets into `config/rarecandyessentials/connections.toml` (`bot_token`, `chat_webhook_url`, `staff_webhook_url`, `moderation_webhook_url`, optional remote DB credentials) with automatic backup-first migration from legacy `config/discord.toml` (`config_version = 3`).
- Upgraded all 7 bundled TOML templates under `config/` (`core.toml` `config_version = 2`, `discord.toml` `config_version = 3`, plus `connections.toml` and `libraries/libraries.toml`) with DiscordSRV Ascension-grade ASCII `#` documentation blocks covering exact Discord bot permissions, Privileged Intents, placeholders, and reload behavior.
- Added `automatic_configuration_upgrade = true` and `[libraries]` (`auto_download_libraries`, `maven_repository`, `download_timeout_seconds`) in `core.toml` with backup-first upgrades in `TomlConfigLoader`.
- Added DiscordSRV Ascension features: multi-fallback `[avatar_provider]` (online UUID v4 -> offline username -> default URL), distinct gold first-join / green join / red leave embeds, `ignore_if_left_within_ms = 250` cancellation window, `send_fake_join_leave_on_vanish = true`, `send_for_vanished_players = false`, reply tags, clickable HTTPS attachment badges, `delay_millis` delete-cancellation window, regex `content_filters`, `grant_type = "once_per_both"` + `needs_online` reward queue (`rce_discord_pending_rewards` migration `v20`), `online_role_id` with vanish guard, `[linking_pestering]`, `[punishment_sync.mute_sync]` (28-day Discord Timeout vs `muted_role_id` fallback), `[punishment_sync.ban_sync]` (`mc_to_discord` / `discord_to_mc` / `bidirectional`), `[channel_updater]` multi-channel text topics & voice names (`>= 600`s with HTTP 429 backoff), and console duplicate-exception suppression (`filter_duplicate_exceptions_minutes = 5`) plus message edit batching.
- Added `docs/libraries.md`, updated `docs/configuration.md` and `docs/discord-setup.md`, and added `RuntimeLibraryManagerTest` and `DiscordAscensionFeaturesTest`.

## 1.2.0-rc.4 - Batch 2 Categorized Kits & Custom Commands Pixelmon Bridge

- Added PlayerKits 2-style categorized kit system (`config/kits.toml` + `kits/<id>.toml`) with 4 default categories (`starter`, `rank`, `gym`, `event`) and 3 starter example kits (`starter.toml`, `rank_vip.toml`, `gym_badge_1.toml`) seeded only when `kits/` is empty and no legacy database kits exist.
- Added automatic legacy `rce_kits` export migration to `kits/<id>.toml` (category `starter`) while preserving `rce_kit_claims` as persistent claim/cooldown storage plus `deleteKitClaim*` and `deleteAllKitClaimsForPlayer*` for `/kit reset`.
- Added `KitItemSerializer` supporting both hand-editable shorthand strings (`"pixelmon:ultra_ball x10"`) and lossless 1.21.1 SNBT entries (`ItemStack.CODEC` + `NbtOps`), gracefully skipping uninstalled mod items.
- Added `KitCategoryGui`, upgraded `KitListGui` (status badges, cost `ConfirmGui`, back button), upgraded `KitPreviewGui` (non-takeable items, Command Rewards info slot, Claim & Back buttons), and `KitEditorGui` (`/kit edit <id>`).
- Expanded `/kit` admin suite (`create`, `setitems`, `setcategory`, `setcooldown`, `setcost`, `setonetime`, `setfirstjoin`, `seticon`, `addcmd`, `clearcmds`, `edit`, `delete`, `give`, `reset`, `category create|delete`) and `/kits <category>` with `PlayerLookupService` fuzzy lookup.
- Added `custom_commands.toml` Pixelmon and third-party command bridge (`CustomCommandConfig`, `CustomCommandValidator`, `CustomCommandService`) with 4 disabled starter examples (`endbattle`, `pokehealme`, `openpc`, `checkslot`), typed Brigadier args (`player`, `int(min..max)`, `word`, `greedy`), strict selector/control-char sanitization, LuckPerms `strict_luckperms_mode` gating, battle guards, cooldowns, refundable economy costs, recursion depth guard, console audit logging, and `/ess customcommands` (`/ess cc`).
- Registered static `PermissionNode<Boolean>` entries (`kit.admin`, `kit.cooldown.bypass`, `kit.cost.bypass`, `custom.cooldown.bypass`, `custom.cost.bypass`), added `docs/kits.md`, `docs/custom-commands.md`, `CategorizedKitsTest`, `CustomCommandBridgeTest`, and updated `docs/getting-started.md`, `docs/configuration.md`, `docs/permissions.md`, `README.md`, and `Testing.md` (`B2-01`..`B2-06`).

## 1.2.0-rc.3 - Batch 1 Live QA Fixes, Strict LuckPerms Mode, Admin QoL & Staff Chat

- Added `HomeSafetyValidator` blocking lava, fire, soul fire, magma, powder snow, cactus, wither rose, sweet berry bush, campfires, suffocating head blocks, open void, and >3-block mid-air gaps on `/sethome` (`block_unsafe_sethome`, bypass `rarecandyessentials.sethome.unsafe`) and blocking unsafe saved destinations on `/home` teleport (`block_unsafe_home_teleport`, bypass `rarecandyessentials.home.unsafe`).
- Fixed `/baltop` root causes: normalized short vs namespaced currency keys (`dollars` <-> `impactor:dollars`), shared in-flight refresh futures, merged online + `rce_users` + Impactor bulk account UUIDs with offline profile/DB name resolution, added `/baltop refresh` (OP 2), and logged async errors instead of dropping replies silently.
- Added shared fuzzy `PlayerLookupService` (`EXACT_ONLINE`, `FUZZY_ONLINE`, `EXACT_OFFLINE`, `FUZZY_OFFLINE`, `AMBIGUOUS`, `NEVER_JOINED`) wired across `/playtime`, `/seen`, `/whois`, `/bal`, `/pay`, `/tpoff`, `/tpoffline`, `/msg`, `/tell`, `/tpa`, `/tpahere`, `/etp`, `/heal`, and `/feed`, preventing phantom accounts and distinguishing never-joined vs offline players.
- Added `core.toml` `[permissions]` with `strict_luckperms_mode = true` and `strict_luckperms_op_bypass = true` so `UNDEFINED` LuckPerms nodes deny non-OP players by default when LuckPerms is installed.
- Added `gameplay.toml` `[teleport].spawn_warmup_seconds = 0` for instant `/spawn` independent of general `warmup_seconds`, and cleaned default spawn messages so `(default)` is never printed.
- Added `DiscordRestClient.parseDiscordError(httpStatus, body)` with actionable hints for `50001`, `50013`, `10003`, `10011`, webhook path redaction, and upgraded `/ess discord test` diagnostics.
- Added ANSI SQLite + MySQL migration `v19` ensuring `rce_users` `last_world`/`last_x`/`last_y`/`last_z`/`last_yaw`/`last_pitch` columns exist, persisted logout coordinates on disconnect and server shutdown, and upgraded `/tpoff` + `/tpoffline` with `playerdata/<uuid>.dat` NBT fallback.
- Added `/tell` (`override_vanilla_tell`), `/esay`, and `/say` (`override_vanilla_say`, `say_format`, `relay_say_to_discord`), plus `/sc` toggle mode and `social.toml` `[staff_chat].chat_trigger_prefix = "#"` at `EventPriority.HIGH` (canceling public chat and auto-clearing toggles if permission is lost).
- Registered 5 new static `PermissionNode<Boolean>` entries (`sethome.unsafe`, `home.unsafe`, `tpoff`, `tell`, `say`) and added `HomeSafetyValidatorTest`, `PlayerLookupServiceTest`, `BaltopServiceTest`, and `Batch1FeaturesTest`.
- Added `DiscordTextFormatter` with LuckPerms `{prefix}`, `{suffix}`, and `{group}` resolution and strict MC color/hex stripping (preserving `[Owner]`/`[VIP]` brackets, webhook `discord`/`clyde` sanitization and 80-char clamp, guild nickname 32-char clamp) wired into bot chat, webhook usernames, staff chat relay, and nickname sync (`mc_to_discord_bot_format`, `mc_to_discord_webhook_name_format`, `mc_to_discord_staff_format`).
- Added optional auto-disabling server-side `[tablist]` formatter (`TablistService`, `TablistListener`, `LuckPermsTablistBridge`) with `enable_tablist_formatting = false`, `auto_disable_mod_ids = ["tab"]`, live refresh on AFK/nick/reload/LuckPerms `UserDataRecalculateEvent`, and status reporting in `/ess info` and `/ess dump`. Added `DiscordTextFormatterTest` and `TablistPolicyTest`.

## 1.2.0-rc.2 - Folder-Separated Clubbed NightConfig TOML Config & Website Docs

- Refactored configuration to 5 clubbed TOML files under `config/rarecandyessentials/config/` (`core.toml`, `gameplay.toml`, `social.toml`, `economy.toml` with `[worth_prices]`, and isolated `discord.toml`) plus `lang/messages.toml` (all 316 message keys across 12 tables), backed by NeoForge `21.1.248` built-in NightConfig (`3.8.3`) with zero extra dependencies and zero `jarJar` entries.
- Separated runtime directories cleanly under `config/rarecandyessentials/`: `config/`, `lang/`, `data/`, `dumps/`, and on-demand `backups/` (for `<file>.toml.corrupt-<timestamp>.bak` recovery so `config/` and `lang/` never get cluttered).
- Added `config_version = 1` and concise 1-2 line `#` comments across all 6 bundled templates under `src/main/resources/defaults/rarecandyessentials/`, automatic missing-key merge on upgrade, and comment-preserving saves on `/settpr` (`config/gameplay.toml`), `/setworth` (`config/economy.toml` `[worth_prices]` sorted), `/ess module`, and `/ess debug` (`config/core.toml`).
- Removed `00_START_HERE_GUIDE.txt` and JSON `_guide` hacks; added 6 website-ready guides under `docs/`: `getting-started.md`, `configuration.md`, `discord-setup.md`, `signs-and-economy.md`, `permissions.md`, and `migration.md`.
- Kept 100% of runtime settings, snapshot getters, `/ess reload` per-file status, and `/ess dump` secret redaction (`bot_token`, webhooks, DB passwords) intact.
- Added `TomlConfigSystemTest` verifying exact folder layout (zero loose root files), NightConfig parsing, comment preservation across `/settpr`/`/setworth`, missing-key auto-merge, isolated `backups/` recovery, and dump redaction.

## 1.2.0-rc.1 - Phase 10 (RTP, Final Core Parity, Visual GUIs, and DiscordSRV Power-User Pack)

- Added native random teleport (`RtpService`, `RtpCommands`): `/rtp [world]`, `/tpr [world]`, `/settpr <minRadius> <maxRadius>` with world allowlist, biome denylist, world border clamping, Nether ceiling guard, battle guard, warmup/cooldown, and optional economy charge with refund on failure or cancel.
- Added final EssentialsX core parity: `/renamehome <old> <new>`, `/home bed`, split `/back` permissions (`splitBackPermissions`, `back.onteleport` OP 0 / `back.ondeath` OP 2), `/clearinventoryconfirmtoggle` (`/ciconfirmtoggle`, migration `v18` `rce_user_ci_confirm`), and `/ess dump` (`DiagnosticsDumpService` with secret redaction).
- Added visual `RareCandyGui` browsers: `HomeBrowserGui` (`/homes gui`), `WarpBrowserGui` (`/warps gui`), and `StaffPlayerBrowserGui` (`/staffgui`), with configurable `homesGuiDefault`, `warpsGuiDefault`, and `staffGuiEnabled`.
- Added pure JDK 21 DiscordSRV Power-User Pack: migration `v17` (`rce_discord_link_rewards`, permanent anti-farming table keyed by UUID + unique Discord ID), one-time link rewards (currency + optional kit), offline link-code redemption, Discord chat commands (`!list`/`!online`, `!tps`/`!status`, `!whois`), `/discord broadcast <chat|staff|channelId> <message>`, `/discord resync [player]`, rate-limited channel topic updater (clamped `>=600s`, skips unchanged text), opt-in Discord nickname sync, opt-in MC <-> Discord ban sync, and opt-in link-to-join gate with async role check.
- Registered all 13 new static `PermissionNode<Boolean>` entries via `EssentialsPermissionNodes` and updated `PERMISSIONS.md`, `MIGRATION.md` (BetterRTP cutover), `README.md`, `ROADMAP.md`, and `Testing.md` (`P10-01`..`P10-08`).

## 1.1.0-rc.1 - Phase 9 (Pure JDK 21 Discord Bridge & PermissionNode Registration)

- Registered all static `rarecandyessentials.*` permission nodes via NeoForge `PermissionGatherEvent.Nodes` (`EssentialsPermissionNodes`) for LuckPerms `/lp editor` auto-discovery.
- Removed `ADMIN`/wildcard pre-check fallbacks in `EssentialsPermissions` so explicit LuckPerms negations are always respected even on OP 2 accounts.
- Added pure JDK 21 DiscordSRV-style bridge (`com.rarecandy.essentials.discord.*`) behind `modules.discord` (default `false`) and `config/rarecandyessentials/discord.json` with zero external libraries and zero `jarJar` entries.
- Added ANSI SQLite + MySQL migration `v16` (`rce_discord_links`), `DiscordRestClient` (REST v10 + webhooks + HTTP 429 retry + diagnostics), `DiscordGatewayClient` (WebSocket v10 + heartbeat + resume + exponential backoff + fatal close code guard `4004`/`4010`/`4013`/`4014`), `DiscordConsoleAppender` (Log4j2 bounded batcher with ANSI strip & secret redaction), `DiscordBridgeService` (2-way chat, staff chat, HelpOp, vanish-aware join/quit/death/advancement embeds, moderation embeds, 60s presence, account linking, optional LuckPerms role sync, remote console role gating), `DiscordCommands` (`/discord [status|link|unlink]`), `/ess discord <status|test|reload>`, and `%ess_discord_linked%`.
- Updated `PERMISSIONS.md`, `MIGRATION.md` (SDLink / FlectonePulse Discord cutover), `README.md`, `ROADMAP.md`, and `Testing.md` (`P9-01`..`P9-06`).

## 1.0.0-rc.2 - Parity Closure & FlectonePulse Cutover

- Added `CommandCooldownService` (generic per-command cooldowns with namespace stripping and `commandcooldown.bypass[.<label>]`).
- Added `StaffChatAndBroadcastService` (`/staffchat` `/sc` toggle & send, sequential/random scheduled auto-broadcasts).
- Added group-specific chat formats (`groupChatFormats`), local chat radius (`chatRadius`) with `!` global shout prefix, and customizable vanish-aware join/quit/first-join messages (`enableCustomJoinQuitMessages`).
- Added `/playtime [player]`, `/tpoffline <player>`, `/tpaall`, `/editsign <1-4> <text>` (protecting registered Essentials signs), `/nv` (`/nightvision`), and classic aliases `/showkit`, `/togglejail`, `/head`, `/flyspeed`, `/walkspeed`, `/tpacancel`.
- Added 16th EssentialsX sign type `[Trade]` (player-to-player shop with stock tracking and atomic rollback).
- Added `MIGRATION.md` covering FTB Essentials migration and FlectonePulse coexistence vs full cutover.

## 1.0.0-rc.1 - Phase 8 (Full EssentialsX Parity Release Candidate)

- Added `EssentialsPlaceholders` registering 20 non-blocking `ess` placeholders with `RareCandyAPI` `PlaceholderRegistry` (including O(1) cached `%ess_mail_unread%`).
- Added `FtbEssentialsImporter` and `/ess import ftb dryrun|apply [overwrite] [path]` using Minecraft's built-in `TagParser` SNBT parser for zero-dependency migration of warps, homes, and nicknames.
- Added silent read-only container peek (`ChestBlock.getContainer`, Barrel, Shulker Box) while vanished.
- Added supporting-block break protection for standing, wall, and ceiling-hanging registered Essentials signs.
- Added Pixelmon 9.4.4 battle-safe termination (`BattleRegistry.getBattle(Entity)` -> `endBattleWithoutXP()`) before jailing players.
- Audited `VanishService` per-viewer visibility and documented pure-server-side behavior transparently.
- Added `README.md`, `CHANGELOG.md`, updated `ROADMAP.md` (Phases 0-8 complete), and finalized `Testing.md` with `P8-01`..`P8-06` and Go/No-Go Scorecard.

## 0.7.0-alpha.1 - Phase 7 (Economy, Worth/Sell, Command Costs, 15-Type Signs)

- Added ANSI SQLite + MySQL migrations v14 (`rce_user_economy`) and v15 (`rce_signs`).
- Added `WorthConfig` (`worth.json`), `EconomyService` (delegating to `RareCandyAPI` `EconomyHelper`, async cached `/baltop`, transactional `/pay` with refund and two-step confirm, command costs), `WorthAndSellService`, `SellChestGui`, `SignLineParser`, and `EssentialsSignService` (all 15 EssentialsX sign types with waxing, anti-forgery, break/explosion protection).
- Refactored `LocaleConfig.LocaleSnapshot` from a `record` to an immutable `final class` (`276` fields preserved verbatim).

## 0.6.0-alpha.1 - Phase 6 (World, Entities, Diagnostics, Death Permissions)

- Upgraded `/fly` to NeoForge `NeoForgeMod.CREATIVE_FLIGHT` transient `AttributeModifier`, removing deprecated `mayfly` usage.
- Added `WorldTimeWeatherService` (world time/weather + personal `/ptime` & `/pweather` packets), `EntityControlService` (Pixelmon/named/tamed/display/raid-tag safe filtering, spawners, trees, ice/snow, zero-grief fun commands), `DiagnosticsAndWorldService` (`/gc`, `/itemdb`, `/worlds`, `/world`), and `DeathAndRespawnService` (`keepinv`/`keepxp`, `respawnPriority`).

## 0.5.0-alpha.1 - Phase 5 (Kits, Player Utility, Items, Portable Workstations)

- Upgraded to `RareCandyAPI 2.2.6` for 1.21.1 SNBT `ItemStack` serialization.
- Added migrations v11 (`rce_kits`), v12 (`rce_kit_claims`), and v13 (`rce_user_utility`).
- Added `KitService`, `KitListGui`, `KitPreviewGui`, `PlayerUtilityService`, `ItemUtilityService`, and `WorkstationAndMiscService` (7 portable workstations + 4-row disposal).

## 0.4.0-alpha.1 - Phase 4 (Moderation, Jails, Vanish, Staff Utilities)

- Upgraded to `RareCandyAPI 2.2.5` for `DiscordWebhookHelper`.
- Added migrations v8 (`rce_punishments`), v9 (`rce_jails`), and v10 (`rce_vanish_state`).
- Added `PunishmentService`, `JailService`, `VanishService`, and `InventoryInspectionService`.

## 0.3.0-alpha.1 - Phase 3 (Chat, Messaging, Ignore, Nicknames, AFK, Mail)

- Added migrations v5 (`rce_user_social`), v6 (`rce_ignores`), and v7 (`rce_mail`).
- Added `MessagingService`, `IgnoreService`, `NicknameService`, `AfkService`, `MailService`, and `SocialUtilityService`.

## 0.2.0-alpha.1 - Phase 2 (Teleportation, Homes, Warps, TPA, Navigation)

- Upgraded to `RareCandyAPI 2.2.4` (`TimeUtil`, `WarmupManager`, `WorldUtil.teleportSafe`).
- Added migrations v3 (`rce_homes`) and v4 (`rce_warps`).
- Added `TeleportService`, `HomeService`, `WarpService`, `TpaService`, and `NavigationService`.

## 0.1.0-alpha.1 - Phase 0 & Phase 1 (Scaffold, Core, Spawn, Info)

- Initialized standalone repository, Gradle 8.9 wrapper, ModDevGradle `2.0.78`, JUnit 5, `ROADMAP.md`, and `Testing.md`.
- Implemented `EssentialsConfig`, `LocaleConfig`, `TextFileStore`, migrations v1 (`rce_users`) and v2 (`rce_spawns`), `UserRepository`, `SpawnService`, `EssentialsPermissions`, `/ess`, `/spawn`, `/setspawn`, and info commands.
