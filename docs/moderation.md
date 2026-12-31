# Moderation Suite Guide (LiteBans Parity)

`RareCandyEssentials` includes a full database-backed, cache-accelerated moderation and punishment suite stored in `rce_punishments` and `rce_ip_history` via `RareCandyAPI` (SQLite or MySQL). Login checks, chat mutes, IP bans, and lockdown checks run against thread-safe in-memory caches with zero blocking SQL queries on the main thread.

## Configuration

All moderation settings live in `config/rarecandyessentials/config/moderation.toml` (auto-merged and documented inline with `#` blocks). Run `/ess reload` after editing.

Legacy tables (`rce_bans`, `rce_mutes`, `rce_warnings`) are migrated idempotently into `rce_punishments` on startup when detected; legacy tables are never dropped.

## Flags (Accepted Before or After Duration and Reason)

| Flag | Effect | Permission |
| --- | --- | --- |
| `-s` | Silent: broadcasts only to console and staff holding `rarecandyessentials.mod.notify.silent`. | Any moderation command |
| `-S` | Extra silent: console and database only; suppresses all in-game broadcasts and webhooks. | Any moderation command |
| `-p` | Force public: overrides `silent_by_default = true`. | Any moderation command |
| `--override` | Replaces an existing active ban or mute on the target. | `rarecandyessentials.mod.override` |
| `@<template>` | Applies an escalation ladder defined under `[templates]` in `config/moderation.toml`. | Matching base command |

Examples:

```text
/ban -s Griefer @hacking
/ban Griefer -S 7d Evading prior ban
/tempban --override -p Ash 1d12h30m Updated duration
/ipban 192.168.1.* Alt network
/mute Ash 2h @toxicity
/warn Ash Spamming chat
/unwarn Ash last -s
```

## Duration Syntax

Supported units: `s` (seconds), `m` (minutes), `h` (hours), `d` (days), `w` (weeks), `mo` (30 days), `y` / `yr` / `yrs` (365 days), and `perm` / `permanent` / `forever`. Compound strings such as `1d12h30m` and `1y2mo` are supported.

## Vanilla Command Coexistence

- When `override_vanilla_moderation = false` in `config/core.toml`, vanilla `/ban`, `/ban-ip`, `/pardon`, `/pardon-ip`, and `/kick` stay untouched; use `/eban`, `/ipban`, `/unban`, `/unbanip`, and `/ekick`.
- When `override_vanilla_moderation = true`, `RareCandyEssentials` overrides those root vanilla literals directly while mirroring bans and exact IP bans into `banned-players.json` and `banned-ips.json` (controlled under `[vanilla_sync]`).
- Wildcard IPv4 patterns (for example `192.168.1.*`) are enforced by the in-memory cache and never written to vanilla `banned-ips.json`.

## Hierarchy, Exempt Nodes, and Duration Limits

1. Console bypasses exempt, LuckPerms weight, `--override`, and group duration limits.
2. Players holding `rarecandyessentials.mod.exempt` or action-specific nodes (`.exempt.ban`, `.exempt.mute`, `.exempt.warn`, `.exempt.kick`, plus legacy `ban.exempt`, `mute.exempt`, `kick.exempt`) cannot be punished unless `allow_exempt_bypass = true` and the actor holds `rarecandyessentials.mod.exempt.bypass`.
3. When `enforce_luckperms_weight = true`, staff cannot punish players whose LuckPerms primary group weight is equal to or higher than their own.
4. Per-group max durations under `[exempt_and_limits]` (`max_ban_duration_by_group`, `max_mute_duration_by_group`, `max_warn_duration_by_group`) cap ban, mute, and warning lengths unless the actor holds `rarecandyessentials.mod.unlimited`.

## Command Reference

### Bans and Unbans

| Command | Aliases | Description |
| --- | --- | --- |
| `/eban <args>` | `/ban` (if overridden) | Permanently ban a player (accepts flags or `@template`). |
| `/tempban <args>` | `/etempban` | Temporarily ban a player. |
| `/ipban <args>` | `/eipban`, `/ebanip`, `/ban-ip` (if overridden) | IP-ban a player (last known IP), exact IP, or IPv4 wildcard. |
| `/tempipban <args>` | `/etempipban` | Temporarily IP-ban a target. |
| `/unban <args>` | `/eunban`, `/pardon` (if overridden) | Unban a player from DB, cache, and vanilla JSON. |
| `/unbanip <args>` | `/eunbanip`, `/pardon-ip` (if overridden) | Remove an exact or wildcard IP ban. |

### Mutes and Unmutes

| Command | Aliases | Description |
| --- | --- | --- |
| `/mute <args>` | `/emute` | Mute a player permanently or with an inline duration. |
| `/tempmute <args>` | `/etempmute` | Temporarily mute a player. |
| `/ipmute <args>` | `/eipmute` | Mute an IP or wildcard (enforced on alts when `mute_blocks_ip_alts = true`). |
| `/tempipmute <args>` | `/etempipmute` | Temporarily mute an IP or wildcard. |
| `/unmute <args>` | `/eunmute` | Unmute a player. |
| `/unmuteip <args>` | `/eunmuteip` | Remove an IP mute. |

Muted players are blocked from public chat and every command listed under `[mute_settings] blocked_commands` (including namespaced invocations such as `/minecraft:msg`).

### Warnings and Kicks

| Command | Aliases | Description |
| --- | --- | --- |
| `/warn <args>` | `/ewarn` | Issue a warning using `default_warn_duration` and trigger auto-escalation thresholds. |
| `/tempwarn <args>` | `/etempwarn` | Issue a warning with an explicit expiry duration. |
| `/unwarn <target> [id\|last\|all] [flags]` | `/eunwarn` | Revoke one warning by ID, the latest warning, or all active warnings. |
| `/warnings <target> [page]` | `/ewarnings` | View active warnings with hover metadata. |
| `/ekick <args>` | `/kick` (if overridden) | Kick an online player and record the event in history. |
| `/kickall [reason] [flags]` | `/ekickall` | Kick all non-exempt online players. |

### Investigation, History, and Rollback

| Command | Aliases | Description |
| --- | --- | --- |
| `/history <target> [page]` | none | Player punishment history with hover tooltip details (`mod.hover_text`). |
| `/staffhistory <staff> [page]` | none | Punishments issued by a staff member. |
| `/checkban <target\|uuid\|ip>` | none | Inspect active UUID or IP ban details. |
| `/checkmute <target\|uuid\|ip>` | none | Inspect active UUID or IP mute details. |
| `/banlist [page]` | none | Paginated list of active bans and IP bans. |
| `/mutelist [page]` | none | Paginated list of active mutes and IP mutes. |
| `/warnlist [page]` | none | Paginated list of active warnings. |
| `/dupeip <target\|ip>` | `/alts` | Color-coded alt scanner (`&a` online, `&7` offline, `&e` muted, `&c` banned). |
| `/iphistory <target> [page]` | none | Recorded login IP history for a player. |
| `/prunehistory <target> [duration]` | none | Delete all or older-than-duration history rows for a target. |
| `/staffrollback <staff> <duration>` | none | Deactivate active punishments issued by staff within the window and clear caches/vanilla state. |
| `/allow <player>` | `/allow remove <player>`, `/allow list` | Allowlist players to bypass IP bans on shared Wi-Fi (`rce_ip_allowlist`). |
| `/unlink <player>` | none | Clear recorded IP associations for `/dupeip` until next join from that IP. |
| `/ipreport` | none | Scan online players and display shared-IP groups. |
| `/namehistory <target>` | none | Show recorded usernames associated with a UUID or name. |
| `/lastuuid <target>` | none | Show the latest recorded UUID for a username. |

## Offline-Mode & Proxy Safety

- Login ban checks normalize usernames case-insensitively so casing variants cannot bypass offline-mode bans.
- Loopback IP bans (`127.0.0.1`, `::1`, `127.*`) are rejected unless `allow_loopback_ipban = true` is explicitly set in `config/moderation.toml`.

### Lockdown and Chat Controls

| Command | Description |
| --- | --- |
| `/lockdown [reason]` | Enable server lockdown (persisted to `config/moderation.toml`); bypass via `rarecandyessentials.mod.lockdown.bypass`. |
| `/lockdown end` | Disable server lockdown. |
| `/clearchat [-s]` | Send 100 blank lines to players lacking `rarecandyessentials.mod.clearchat.bypass`. |
| `/mutechat [reason]` | Toggle global chat mute; bypass via `rarecandyessentials.mod.mutechat.bypass`. |
| `/togglechat` | Per-player toggle hiding public player chat while keeping staff and system messages visible. |

## Escalation Templates and Warning Auto-Actions

Default templates in `config/moderation.toml` under `[templates]`:

- `@hacking`: `TEMPBAN 7d` -> `TEMPBAN 30d` -> `BAN perm`
- `@toxicity`: `TEMPMUTE 30m` -> `TEMPMUTE 6h` -> `TEMPMUTE 3d` -> `TEMPBAN 7d`
- `@spam`: `WARN 7d` -> `TEMPMUTE 15m` -> `TEMPMUTE 2h` -> `TEMPMUTE 1d`
- `@griefing`: `TEMPBAN 3d` -> `TEMPBAN 14d` -> `BAN perm`

Default warning auto-actions under `[[warnings_and_actions.actions]]`:

- `3` active warnings -> `TEMPMUTE 1h`
- `5` active warnings -> `TEMPBAN 1d`
- `7` active warnings -> `TEMPBAN 7d`

## Webhook Audit

- Non-`-S` punishments emit clean audit embeds when `moderation_webhook_enabled = true` and `moderation_webhook_url` is configured in `config/social.toml`.
- `-S` extra-silent actions are suppressed from webhooks as well as in-game chat.

## Extended Staff Tools & Optional Modules

| Command | Permission | Description |
| --- | --- | --- |
| `/editpunishment <id> <reason\|duration\|proof> <value>` | `rarecandyessentials.command.editpunishment` | Update reason, expiry, or evidence URL on an existing punishment. |
| `/proof <id> [url]` | `rarecandyessentials.command.proof` | View or attach an `http://` or `https://` evidence URL (`rce_punishment_evidence`). |
| `/shadowmute <player> [duration] [reason]` | `rarecandyessentials.command.shadowmute` | Soft-mute a player so they see their own chat while only staff with `mod.notify.silent` receive it (`rce_shadow_mutes`). |
| `/unshadowmute <player>` | `rarecandyessentials.command.shadowmute` | Remove an active shadow-mute. |
| `/note <player> <add\|list\|remove\|clear>` | `rarecandyessentials.command.note` | Manage persistent staff notes (`rce_player_notes`). |
| `/historyfilter <target> <all\|active\|bans\|mutes\|warns\|kicks> [page]` | `rarecandyessentials.command.history` | Filter a player's punishment history by type or active status. |
| `/geoip <player>` | `rarecandyessentials.command.geoip` | Query optional `[geoip]` JSON HTTP endpoint (disabled by default, no API key bundled). |
| `/importpunishments vanilla <dryrun\|apply>` | `rarecandyessentials.admin` | Import active bans from `banned-players.json`. |
| `/importpunishments csv <path> <dryrun\|apply>` | `rarecandyessentials.admin` | Import LiteBans-style CSV rows (`type,uuid,name,ip,actor,reason,created_ms,expires_ms`). |

Optional sections in `config/moderation.toml`:
- `[alt_detection]`: banned/muted alt-join alerts to `mod.notify.silent` staff and optional `max_accounts_per_ip` cap (respects `/allow`).
- `[cross_server_sync]`: optional periodic MySQL cache polling (`enabled = false`, `interval_seconds = 5`).
- `[chat_filter]`: optional spam repeat, IP, link, caps, and blocked-word filter (`enabled = false` by default for FlectonePulse compatibility; bypass `rarecandyessentials.mod.chatfilter.bypass`).
- `[geoip]`: disabled by default; configure your own JSON endpoint containing `{ip}`.
