# Configuration Reference

All configuration lives inside `config/rarecandyessentials/`:

- `connections.toml` (isolated secrets: Discord bot token, webhook URLs, optional remote DB credentials; NEVER share publicly).
- `config/` (7 self-documenting TOML files safe to share: `core.toml`, `gameplay.toml`, `social.toml`, `economy.toml`, `discord.toml`, `kits.toml`, `custom_commands.toml`).
- `kits/` (individual kit TOML files).
- `lang/messages.toml` (localized player messages).
- `libraries/` (SHA-256-verified optional runtime JARs and `libraries.toml` manifest).
- `data/`, `dumps/`, and `backups/` (local SQLite DB, redacted `/ess dump` files, and timestamped pre-migration/corrupt backups).

## `connections.toml`

- `[discord]`: `bot_token`, `chat_webhook_url`, `staff_webhook_url`, `moderation_webhook_url`.
- `[database]`: optional remote override fields (`host`, `port`, `database`, `username`, `password`, `jdbc_params`); leave blank to inherit `RareCandyAPI`'s shared HikariCP pool.
- Upgrading from older `config/discord.toml` files that stored secrets inline automatically creates a backup in `backups/`, migrates secrets into `connections.toml`, and removes them from `config/discord.toml`.

## `config/core.toml` (`config_version = 2`)

- `debug`: Enables verbose troubleshooting logs in `logs/latest.log`.
- `automatic_configuration_upgrade = true`: Backs up modified TOML files to `backups/`, merges missing keys with their `#` comments, and prunes explicitly deprecated keys.
- `[libraries]`: `auto_download_libraries`, `maven_repository`, `download_timeout_seconds`. See [Runtime Libraries](libraries.md).
- `[database]`: Backend hint (`SQLITE` or `MYSQL`) and `sqlite_file` path relative to `config/rarecandyessentials/`.
- `[modules]`: All 16 module toggles (`core` locked `true`, `discord` default `false`, rest `true`). Restart required after toggling.
- `[permissions]`: `strict_luckperms_mode = true`, `strict_luckperms_op_bypass = true`.
- `[coexistence]`: `respect_ecobridge = true`, `enable_root_eco_commands = false`, and `override_vanilla_*` flags (all default `false`).
- `[gui]`: `homes_gui_default`, `warps_gui_default`, `staff_gui_enabled`.

## `config/gameplay.toml` (`config_version = 1`)

- `[teleport]`: Warmups (including `spawn_warmup_seconds = 0`), cooldowns, move-cancel distance, safe landing, Pixelmon battle guard, TPA expiry, `/jump` and `/thru` limits.
- `[homes_and_warps]`: `default_max_homes`, `block_unsafe_sethome`, `block_unsafe_home_teleport`, `per_warp_permission`, spawn flags.
- `[back]`: `save_on_teleport`, `save_on_death`, `split_back_permissions`.
- `[rtp]` and `[rtp.centers]`: Random teleport settings and per-world centers written by `/settpr`.
- `[utility]`, `[entity_safety]`, `[world_tools]`, and `[death_and_respawn]`.

## `config/social.toml` (`config_version = 1`)

- `[chat_formatting]`, `[join_and_quit]`, `[staff_chat]`, `[tablist]`, `[auto_broadcast]`, `[social_and_afk]`, `[moderation]`, and `[command_cooldowns]`.

## `config/economy.toml` (`config_version = 1`)

- `[economy]`, `[command_costs]`, `[signs]`, `[worth_and_sell]`, and `[worth_prices]`. See [Signs and Economy](signs-and-economy.md).

## `config/discord.toml` (`config_version = 3`)

Free of secrets (stored in `connections.toml`). Includes `[avatar_provider]`, `[chat_and_commands]` (replies, clickable attachments, `delay_millis`, regex `content_filters`, LuckPerms formats), `[events]` (distinct first-join/join/leave embed colors, `ignore_if_left_within_ms`, vanish fake join/leave), `[console_relay]` (duplicate exception suppression, message edit batching), `[console_commands]` (per-role RBAC), `[presence_and_topic]`, `[channel_updater]` (multi-channel text topics and voice names, `>= 600s`), `[linking_and_rewards]` (`once_per_both`, `needs_online`, `online_role_id`), `[linking_pestering]`, `[punishment_sync.mute_sync]`, `[punishment_sync.ban_sync]`, and `[advanced]`. See [Discord Setup](discord-setup.md).

## `config/kits.toml` and `kits/<id>.toml`

Categorized kit configuration and lossless 1.21.1 SNBT items. See [Categorized Kits](kits.md).

## `config/custom_commands.toml`

Wraps Pixelmon or third-party commands behind LuckPerms nodes, cooldowns, battle guards, and economy costs. See [Custom Commands](custom-commands.md).

## `lang/messages.toml`

Localized player messages supporting `&0`-`&f`, formatting codes, `&#RRGGBB` / `<#RRGGBB>` hex colors, and `{placeholders}`.
