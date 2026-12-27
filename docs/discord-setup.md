# Discord Bridge Setup Guide

`RareCandyEssentials` includes a zero-dependency pure JDK 21 Discord Gateway v10 + REST v10 + Webhook + Log4j2 console bridge with DiscordSRV Ascension-grade configuration ergonomics.

## Step 1: Put Secrets in `connections.toml`

1. Open `https://discord.com/developers/applications`, create an application, and copy your Bot Token.
2. Paste `bot_token` into `config/rarecandyessentials/connections.toml` under `[discord]` (plus optional `chat_webhook_url`, `staff_webhook_url`, and `moderation_webhook_url`).
3. Never share `connections.toml` publicly. Older `config/discord.toml` files containing secrets are automatically backed up to `backups/` and migrated into `connections.toml`.

## Step 2: Enable Privileged Gateway Intents

On the **Bot** tab, enable:

1. **Message Content Intent** (required; else Discord closes with `4014`).
2. **Server Members Intent** (required for role sync, nickname sync, online role, mute sync, and required-role join checks).

## Step 3: Invite the Bot with Required Permissions

Under **OAuth2 -> URL Generator** (`bot` scope), grant only the permissions for features you enable:

- Required basics: **View Channels**, **Send Messages**, **Embed Links**, **Read Message History**.
- Webhooks: **Manage Webhooks**.
- Role sync, Online role, or >28-day mute fallback role: **Manage Roles** (drag bot role above target roles).
- Nickname sync: **Manage Nicknames**.
- Mute sync (<= 28 days): **Moderate Members** (Timeout Members).
- Ban sync: **Ban Members**.
- Channel topic / voice name updaters: **Manage Channels**.
- Console command deletion: **Manage Messages**.

## Step 4: Configure Channels and Enable

1. Copy your Server ID and channel IDs (Developer Mode ON) into `config/rarecandyessentials/config/discord.toml`.
2. Set `discord = true` under `[modules]` in `config/rarecandyessentials/config/core.toml` (restart required once).
3. Set `enabled = true` under `[connection]` in `config/rarecandyessentials/config/discord.toml`.
4. Run `/ess discord test` and `/ess discord status` to verify `READY`.

## Ascension Features Overview

- **Multi-fallback Avatar Provider (`[avatar_provider]`)**: Online-mode UUID v4 players use `online_uuid_template`; offline-mode / TLauncher UUID v3 players fall back to `offline_name_template`, then `default_url`.
- **Smart Join / First-Join / Leave & Vanish (`[events]`)**: Distinct gold `#ffaa00` first-join, green `#55ff55` join, and red `#ff5555` leave embeds. `ignore_if_left_within_ms = 250` cancels join embeds if a player disconnects, is kicked, or vanishes immediately. `send_fake_join_leave_on_vanish = true` emits fake leave/join embeds on live `/vanish` toggles.
- **Rich Discord-to-MC Chat (`[chat_and_commands]`)**: Reply tags (`(replying to @User)`), clickable HTTPS `[filename.ext]` attachment badges with hover size details, optional `delay_millis` filter window (skips messages deleted before the delay expires), and regex `content_filters`.
- **Anti-Exploit Linking, Pestering & Online Role (`[linking_and_rewards]`, `[linking_pestering]`)**: Supports `grant_type = "once_per_both"` (blocks alt MC and alt Discord farming), `needs_online = true` (queues offline link rewards in `rce_discord_pending_rewards` until login), gentle unlinked reminders (`join` / `timer` / `both`), and delayed `online_role_id` grants while online (respecting vanish).
- **Punishment Sync (`[punishment_sync]`)**: Opt-in `mute_sync` applies Discord Timeouts for mutes `<= 28` days and falls back to `muted_role_id` for longer/permanent mutes. Opt-in `ban_sync` supports `mc_to_discord`, `discord_to_mc`, and `bidirectional`. Moderation embeds sent to `moderation_channel_id` (or `moderation_webhook_url` in `connections.toml`) respect the `-S` extra-silent flag and are suppressed completely when `-S` is passed.
- **Multi-Channel Text & Voice Updaters (`[channel_updater]`)**: Updates both text channel topics and voice channel names on intervals strictly clamped `>= 600` seconds, with 15s post-`READY` debounce, bounded 3s shutdown formats, and full HTTP `429` `Retry-After` backoff.
- **Console Relay Hardening (`[console_relay]`)**: Suppresses repeated identical `WARN`/`ERROR`/`Exception` lines inside `filter_duplicate_exceptions_minutes` (default `5`), emits duplicate-suppression counts after the window expires, and edits recent console messages in place when `edit_last_console_message = true`.
- **Prefixed Console Commands (`[console_commands]`)**: Fail-closed per-role RBAC with captured output replies and `global_blocked_commands`.

## Troubleshooting

| Close Code / Issue | Cause & Fix |
| --- | --- |
| Close code `4004` | Invalid `bot_token` in `connections.toml`. Reset and update it. |
| Close code `4014` | Enable **Message Content Intent** in Discord Developer Portal. |
| REST `50001` (Missing Access) | Bot is not in that server or `channel_id` is incorrect. |
| REST `50013` (Missing Permissions) | Grant the required permission listed in Step 3 above and raise bot role hierarchy. |
| REST `429` (Rate Limited) | Handled automatically via per-route/global `Retry-After` backoff; keep channel updater intervals `>= 600`s. |

## Scoped Debug Categories

Enable targeted troubleshooting without noisy global spam under `[debug]` in `config/discord.toml`:

```toml
[debug]
categories = ["MINECRAFT_TO_DISCORD", "DISCORD_TO_MINECRAFT", "GROUP_SYNC", "ACCOUNT_LINKING", "BAN_SYNC", "MUTE_SYNC", "RATE_LIMITS"]
```

Leave `categories = []` in production.
