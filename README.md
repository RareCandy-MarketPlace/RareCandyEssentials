# RareCandyEssentials

Server-side EssentialsX-parity core utility mod for the RareCandy Mod Suite.

## Stack Requirements

- Minecraft: `1.21.1`
- NeoForge: `21.1.248`
- Java: `21`
- RareCandyAPI: `>= 1.1.0` (required)
- Pixelmon: `9.4.4` (optional for `RareCandyAPI` runtime classpath)

## Installation & Zero-JarJar Architecture

1. Install `RareCandy API-Neoforge-1.21.1-1.1.0.jar` (owns shared `HikariCP`, `sqlite-jdbc`, and `mysql-connector-j`; zero `org.slf4j` embeds).
2. Drop `RareCandyEssentials-NeoForge-1.21.1-1.2.0-rc.5.jar` into `mods/`.
3. `RareCandyEssentials` contains zero embedded `META-INF/jarjar/` dependencies and uses NeoForge's built-in NightConfig TOML parser.
4. Configure database backend (SQLite default or MySQL) via `RareCandyAPI`.
5. All mod configs generate cleanly inside `config/rarecandyessentials/`:
   - `config/`: `core.toml`, `gameplay.toml`, `social.toml`, `economy.toml` (includes `[worth_prices]`), `moderation.toml` (LiteBans-style punishment suite), `rewards.toml` (Daily/Weekly/Monthly rewards), `crates.toml` (server-side crates), `discord.toml` (isolated for secret safety), `kits.toml`, and `custom_commands.toml`.
   - `crates/`: per-crate TOML definitions (`vote.toml`, `rare.toml`, `legendary.toml` seeded when empty).
   - `rewards/`: `daily.toml` (30-day calendar), `weekly.toml`, and `monthly.toml`.
   - `kits/`: per-kit TOML definitions (`starter.toml`, `rank_vip.toml`, `gym_badge_1.toml` seeded when empty).
   - `lang/`: `messages.toml`.
   - `data/`, `dumps/`, and `backups/` (created on demand for corrupt `.toml` backups).

## Documentation

- [Getting Started](docs/getting-started.md)
- [Command Reference](docs/commands.md)
- [Moderation Suite (LiteBans Parity)](docs/moderation.md)
- [Daily, Weekly & Monthly Rewards](docs/rewards.md)
- [Server-Side Crates](docs/crates.md)
- [Configuration Reference](docs/configuration.md)
- [Discord Bridge Setup](docs/discord-setup.md)
- [Categorized Kits](docs/kits.md)
- [Custom Commands Bridge](docs/custom-commands.md)
- [Signs and Economy](docs/signs-and-economy.md)
- [Permissions Reference](docs/permissions.md)
- [Runtime Libraries](docs/libraries.md)
- [Migration and Coexistence](docs/migration.md)

## Coexistence & Migration

| Mod | Overlap | Strategy |
| --- | --- | --- |
| `RareCandyEcoBridge` (`1.2.0`) | `/eco`, `/ecobridge` | `respectEcoBridge: true`, `enableRootEcoCommands: false` keep `/eco` owned by `RareCandyEcoBridge`. All economy commands delegate to `RareCandyAPI` `EconomyHelper`. |
| `FlectonePulse` | Chat formatting, AFK | `enableChatFormatting: false` by default; `overrideVanillaMessaging: false`, `overrideVanillaMe: false`. |
| `FTB Essentials` | Homes, warps, nicknames | Run `/ess import ftb dryrun [path]` to preview, then `/ess import ftb apply [overwrite] [path]` to import SNBT data safely. |
| Vanilla commands | `/tp`, `/msg`, `/ban`, `/give`, `/time`, `/weather`, `/kill` | All `overrideVanilla*` toggles default to `false` so command blocks and selectors remain safe. |

## Toggleable Modules (`config/core.toml`)

| Module | Default | Highlights |
| --- | --- | --- |
| `core` | `true` (locked) | `/ess info`, `/ess reload`, `/ess module`, `/ess debug`, `/ess dump`, `/ess import ftb` |
| `spawn` | `true` | `/setspawn [group]`, `/spawn [player] [group]`, first-join spawn, `respawnPriority` |
| `info` | `true` | `/motd`, `/rules`, `/info [page]`, `/ehelp [page]` |
| `teleport` | `true` | Warmups, cooldowns, battle guard, `/back` (optional split perm), `/rtp`/`/tpr`/`/settpr`, TPA suite, admin TP, `/top`, `/jump`, `/thru`, `/ascend`, `/descend` |
| `homes` | `true` | `/sethome`, `/home [name|bed]`, `/renamehome`, `/delhome`, `/homes [gui|list|player]`, permission-scaled limits, `player:home` |
| `warps` | `true` | `/setwarp`, `/warp`, `/delwarp`, `/warps [gui|list]`, optional per-warp permissions |
| `chat` | `true` | `/emsg`, `/r`, `/msgtoggle`, `/ignore`, `/socialspy`, `/nick`, `/realname`, `/broadcast`, `/helpop`, `/seen`, `/list`, `/whois`, `/ping`, `/near`, `/suicide` |
| `mail` | `true` | `/mail send|read|clear|sendall`, offline delivery, clickable join notice, O(1) unread cache |
| `afk` | `true` | `/afk [reason]`, 20-tick sweep, head-turn tolerance, optional auto-kick, vanish-aware broadcasts |
| `moderation` | `true` | Full LiteBans-style suite (`-s`/`-S`/`-p`/`--override`, `@templates`, `/eban`, `/tempban`, `/ipban`, `/tempipban`, `/unban`, `/unbanip`, `/mute`, `/tempmute`, `/ipmute`, `/tempipmute`, `/unmute`, `/unmuteip`, `/warn`, `/tempwarn`, `/unwarn`, `/warnings`, `/ekick`, `/kickall`, `/history`, `/staffhistory`, `/checkban`, `/checkmute`, `/banlist`, `/dupeip`/`/alts`, `/iphistory`, `/prunehistory`, `/staffrollback`, `/lockdown`, `/clearchat`, `/mutechat`, `/togglechat`), jails, vanish, `/invsee`, `/ec`, `/ci`, `/sudo`, Discord audit |
| `kits` | `true` | `/kit [name|preview <name>]`, `/kits`, `/createkit`, `/delkit`, SNBT DataComponent preservation, first-join kit |
| `utility` | `true` | `/heal`, `/feed`, `/fly` (`CREATIVE_FLIGHT`), `/god`, `/speed`, `/egamemode`, `/ext`, `/burn`, `/eexp`, `/rest`, `/repair`, `/hat`, `/rename`, `/lore`, `/eenchant`, `/egive`, `/item`, `/more`, `/skull`, `/condense`, `/book`, 7 portable workstations, `/disposal`, `/break`, `/compass`, `/depth`, `/getpos`, `/recipe`, `/powertool`, `/unlimited` |
| `world` | `true` | `/etime`, `/day`, `/night`, `/eweather`, `/sun`, `/rain`, `/thunder`, `/ptime`, `/pweather`, Pixelmon-safe `/killall`/`/butcher`/`/remove`, `/spawnmob`, `/lightning`, zero-grief fun commands, `/spawner`, `/tree`, `/bigtree`, `/ice`, `/snow`, `/gc`, `/itemdb`, `/worlds`, `/world`, `keepinv`/`keepxp` |
| `economy` | `true` | `/balance`, `/baltop` (async cached), `/pay` (transactional + confirm), `/paytoggle`, `/payconfirmtoggle`, `/worth`, `/setworth`, `/sell`, `/sellgui`, command costs |
| `signs` | `true` | All 16 EssentialsX sign types (including `[Trade]`) with waxing, anti-forgery, break/support-block protection, and explosion protection |
| `rewards` | `true` | `/rewards`, `/daily` (30-day calendar), `/weekly`, `/monthly`, streak tracking, playtime gate, physical reward chest holograms, `/daily top`, `/daily stats`, `/daily edit`, and `%rc_daily_*%` placeholders |
| `crates` | `true` | `/crate` (`/crates`), 7 animation modes (`CSGO`, `ROULETTE`, `WHEEL`, `COSMIC`, `WONDER`, `QUICK`, `INSTANT`), physical/virtual keys, crash-safe pending claims, holograms, pity, `/crate edit`, and `%rc_crate_*%` placeholders |
| `discord` | `false` | Pure JDK 21 Discord Gateway v10 + REST v10 + Webhook + Log4j2 console + account link, anti-farming link rewards, `!list`/`!tps`/`!whois`, topic updater, nick/ban/mute sync, and link-to-join gate (`connections.toml` + `config/discord.toml`) |

## Pure Server-Side Vanish Notes

- Non-seers (`!rarecandyessentials.vanish.see`) receive per-viewer `ClientboundPlayerInfoRemovePacket` and `ClientboundRemoveEntitiesPacket`, hiding vanished staff from tablist and world without client mods or mixins.
- Authorized staff (`rarecandyessentials.vanish.see`) are NOT sent remove packets so they remain able to see vanished staff in tablist and world (subject to vanilla entity invisibility flag rendering without client-side packet rewriting).
- Vanished staff can right-click chests, double chests, barrels, and shulker boxes to inspect read-only snapshots with zero lid animation, zero sound, and zero item theft when `vanishSilentContainerPeek: true`.

## Placeholders (`PlaceholderRegistry` prefix: `ess`)

- Player: `%ess_nick%`, `%ess_nick_stripped%`, `%ess_realname%`, `%ess_homes_used%`, `%ess_homes_max%`, `%ess_afk%`, `%ess_afk_tag%`, `%ess_vanished%`, `%ess_playtime%`, `%ess_playtime_hours%`, `%ess_mail_unread%`, `%ess_bal%`, `%ess_bal_formatted%`, `%ess_world%`, `%ess_jail%`, `%ess_muted%`, `%ess_god%`, `%ess_fly%`, `%ess_discord_linked%`
- Server: `%ess_online_visible%`, `%ess_warps_count%`

## Essentials Signs Quick Reference

| Header | Line 2 | Line 3 | Line 4 |
| --- | --- | --- | --- |
| `[Buy]` | `<amount>` | `<item_id>` | `<price> [currency]` |
| `[Sell]` | `<amount|all>` | `<item_id>` | `[price] [currency]` |
| `[Balance]` | (blank) | (blank) | `[cost]` |
| `[Free]` | `<item_id>` | (blank) | (blank) |
| `[Disposal]` | (blank) | (blank) | (blank) |
| `[Kit]` | `<kit_name>` | (blank) | `[cost]` |
| `[Warp]` | `<warp_name>` | (blank) | `[cost]` |
| `[Heal]` | (blank) | (blank) | `[cost]` |
| `[Repair]` | `[hand|all]` | (blank) | `[cost]` |
| `[Time]` | `<day|night|ticks>` | (blank) | `[cost]` |
| `[Weather]` | `<sun|rain|storm>` | (blank) | `[cost]` |
| `[Gamemode]` | `<mode>` | (blank) | `[cost]` |
| `[Enchant]` | `<item|any>` | `<enchant>:<level>` | `[cost]` |
| `[Mail]` | (blank) | (blank) | (blank) |
| `[Spawnmob]` | `<amount>` | `<entity_id>` | `[cost]` |
| `[Trade]` | `<offered>` | `<requested>:<stock>` | `<owner>` (auto-filled) |

See [Migration and Coexistence](docs/migration.md) for FTB Essentials migration and FlectonePulse coexistence / full cutover steps.
