# Configuration Reference

All configuration lives inside `config/rarecandyessentials/`:

- `connections.toml` (isolated secrets: Discord bot token, webhook URLs, optional remote DB credentials; never share publicly).
- `config/` (10 self-documenting TOML files safe to share: `core.toml`, `gameplay.toml`, `social.toml`, `economy.toml`, `moderation.toml`, `rewards.toml`, `crates.toml`, `discord.toml`, `kits.toml`, `custom_commands.toml`).
- `crates/` (`vote.toml`, `rare.toml`, `legendary.toml` crate definitions).
- `rewards/` (`daily.toml`, `weekly.toml`, `monthly.toml` reward track definitions).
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
- `[modules]`: Master switches (`enable_essentials_core`, `enable_moderation`, `enable_kits`, `enable_rewards`, `enable_crates`, `enable_discord`; disabling registers zero commands, listeners, or ticks; inspect via `/ess modules`) plus all 18 granular sub-module toggles. Restart required after toggling.
- `[permissions]`: `strict_luckperms_mode = true`, `strict_luckperms_op_bypass = true`.
- `[coexistence]`: `respect_ecobridge = true`, `enable_root_eco_commands = false`, and `override_vanilla_*` flags (all default `false`). Set `override_vanilla_moderation = true` if you want `/ban`, `/ban-ip`, `/pardon`, `/pardon-ip`, and `/kick` to route directly to the LiteBans moderation suite.
- `[gui]`: `homes_gui_default`, `warps_gui_default`, `staff_gui_enabled`.

## `config/gameplay.toml` (`config_version = 1`)

- `[teleport]`: Warmups (including `spawn_warmup_seconds = 0`), cooldowns, move-cancel distance, safe landing, Pixelmon battle guard, TPA expiry, `/jump` and `/thru` limits.
- `[homes_and_warps]`: `default_max_homes`, `block_unsafe_sethome`, `block_unsafe_home_teleport`, `per_warp_permission`, spawn flags.
- `[back]`: `save_on_teleport`, `save_on_death`, `split_back_permissions`.
- `[rtp]` and `[rtp.centers]`: Random teleport settings and per-world centers written by `/settpr`.
- `[utility]`, `[entity_safety]`, `[world_tools]`, and `[death_and_respawn]`.

## `config/social.toml` (`config_version = 1`)

- `[chat_formatting]`, `[join_and_quit]`, `[staff_chat]`, `[tablist]`, `[auto_broadcast]`, `[social_and_afk]`, legacy `[moderation]` (jail, vanish, standalone webhook settings), and `[command_cooldowns]`.

## `config/moderation.toml` (`config_version = 1`)

Controls the LiteBans-style punishment suite. Includes `[general]` (silent default, reason requirement, IP history logging, warning expiry), `[vanilla_sync]`, `[exempt_and_limits]` (LuckPerms weight hierarchy and per-group max duration caps), `[mute_settings]` (blocked command list and IP-mute alt enforcement), `[warnings_and_actions]` (automatic threshold escalations), `[templates]` (`@hacking`, `@toxicity`, `@spam`, `@griefing` ladders), `[lockdown]`, `[screens]`, and `[broadcasts]` (with hover tooltip format). See [Moderation Suite Guide](moderation.md).

## `config/economy.toml` (`config_version = 1`)

- `[economy]`, `[command_costs]`, `[signs]`, `[worth_and_sell]`, and `[worth_prices]`. See [Signs and Economy](signs-and-economy.md).

## `config/discord.toml` (`config_version = 3`)

Free of secrets (stored in `connections.toml`). Includes `[avatar_provider]`, `[chat_and_commands]`, `[events]`, `[console_relay]`, `[console_commands]`, `[presence_and_topic]`, `[channel_updater]`, `[linking_and_rewards]`, `[linking_pestering]`, `[punishment_sync.mute_sync]`, `[punishment_sync.ban_sync]`, and `[advanced]`. See [Discord Setup](discord-setup.md).

## `config/crates.toml` and `crates/*.toml`

Server-side crates configuration (7 animation modes, holograms, bulk open, anti-dupe key tag, optional Discord rare-win channel ID, and per-crate reward definitions supporting `RareCandyAPI 1.1.0` `ItemCodecHelper` shorthand, `@item:<id>`, SNBT, components, and `[[rewards.item_specs]]`). See [Crates Guide](crates.md).

## `config/rewards.toml` and `rewards/*.toml`

Daily, weekly, and monthly reward tracks (`cooldown` vs `calendar` resets, timezone, playtime gate, join reminders, holograms, sounds/particles, and `RareCandyAPI 1.1.0` `ItemCodecHelper` item formats). See [Rewards Guide](rewards.md).

## `config/kits.toml` and `kits/<id>.toml`

Categorized kit configuration supporting `RareCandyAPI 1.1.0` `ItemCodecHelper` shorthand, `@item:<id>`, inline bracket components, lossless 1.21.1 SNBT, optional icon metadata fields, and `[[item_specs]]`. See [Categorized Kits](kits.md).

## `config/custom_commands.toml`

Wraps Pixelmon or third-party commands behind LuckPerms nodes, cooldowns, battle guards, and economy costs. See [Custom Commands](custom-commands.md).

## `lang/messages.toml`

Localized player messages supporting `&0`-`&f`, formatting codes, `&#RRGGBB` / `<#RRGGBB>` hex colors, and `{placeholders}`.

## Infinite / Unlimited `-1` Standard

Across RareCandyEssentials configuration files, `-1` represents infinite or unlimited (and is never rejected or clamped up to `1`):

- `gameplay.toml`: `default_max_homes = -1`, `max_killall_radius = -1`, `max_spawn_mob_count = -1`.
- `social.toml`: `mail_max_inbox_per_player = -1` (or `0`).
- `economy.toml`: `max_pay = "-1"`.
- `moderation.toml`: `warn_expiry_days = -1` (or `0`), duration limits `"-1"` / `"perm"` / `"infinite"`.
- `kits.toml` / `kits/*.toml`: `*_slot = -1` hides GUI buttons; `cooldown_seconds = -1` (or `0`) disables cooldown.
- `rewards.toml`: `max_claims_per_ip = -1` (or `0`).
- `crates.toml` / `crates/*.toml`: `max_bulk_open = -1`, `pity_threshold = -1` (or `0`), `max_wins_per_player = -1` (or `0`), `global_max_wins = -1` (or `0`).
