# Complete Command Reference

Quick index of commands provided by `RareCandyEssentials` grouped by toggleable module (`config/core.toml`). See [Permissions Reference](permissions.md) for exact LuckPerms nodes and [Moderation Guide](moderation.md) for punishment flags and templates.

## Core (`core`)

| Command | Description |
| --- | --- |
| `/ess info` | Show version, backend DB, counts, and integration status. |
| `/ess modules` | Display master and sub-module enabled states (restart required to toggle). |
| `/ess reload` | Reload all TOML configs, locale, text files, kits, DB caches, and punishment caches. |
| `/ess module <list\|enable\|disable>` | Inspect or toggle modules (restart required). |
| `/ess debug <on\|off>` | Toggle verbose debug logging. |
| `/ess dump` | Write a redacted diagnostic report to `dumps/`. |
| `/ess customcommands` (`/ess cc`) | List loaded `custom_commands.toml` wrappers. |
| `/ess import ftb <dryrun\|apply> [overwrite] [path]` | Import FTB Essentials homes, warps, and nicknames. |

## Spawn and Info (`spawn`, `info`)

- `/spawn [player] [group]`, `/setspawn [group]`
- `/motd`, `/rules`, `/info [page]`, `/ehelp [page]`

## Teleport, Homes, Warps, RTP, and Inspection (`teleport`, `homes`, `warps`, `core`)

- `/invsee <player>` (`/inv`), `/endersee <player>` (`/ecsee`), `/enderchest [player]` (`/ec`): live and offline 6-row inventory / 3-row Ender Chest inspection with strict View-Only vs Edit permissions (controlled by `[inspection]` in `config/gameplay.toml`)

- `/back`, `/rtp [world]` (`/tpr`), `/settpr <minRadius> <maxRadius>`
- `/tpa <player>`, `/tpahere <player>`, `/tpaall`, `/tpaccept [player]`, `/tpdeny [player]`, `/tpcancel` (`/tpacancel`), `/tptoggle`, `/tpauto`
- `/etp` (`/tp` if overridden), `/tpo`, `/tphere`, `/tpohere` (supports `@s`, `@p`, `@a`, `@r`, `@e[type=player]` selectors), `/tppos <x> <y> <z> [yaw] [pitch] [world]`, `/tpall`, `/tpoff` (`/tpoffline`)
- `/top`, `/jump` (`/j`), `/thru`, `/ascend` (`/asc`), `/descend` (`/desc`)
- `/sethome [name]`, `/home [name\|bed]`, `/renamehome <old> <new>`, `/delhome <name>`, `/homes [gui\|list\|player]`
- `/setwarp <name>`, `/warp <name> [player]`, `/delwarp <name>`, `/warps [gui\|list]`

## Chat, Social, AFK, and Mail (`chat`, `afk`, `mail`)

- `/emsg` (`/msg` if overridden), `/etell` (`/tell` if overridden), `/r` (`/reply`), `/msgtoggle`, `/ignore [player\|list]`, `/socialspy`
- `/staffchat` (`/sc`) `[message]`, `/broadcast` (`/bc`), `/broadcastworld`, `/esay` (`/say` if overridden), `/eme` (`/me` if overridden), `/helpop` (`/ac`)
- `/nick <name\|off> [player]`, `/realname <query>`
- `/seen <player>`, `/whois <player>`, `/playtime [player]`, `/list`, `/ping [player]`, `/near [radius]`, `/suicide`
- `/afk [reason]`
- `/mail <send\|read\|clear\|sendall>`

## Moderation, Jails, Vanish, and Inspection (`moderation`)

- Bans: `/eban` (`/ban`), `/tempban`, `/ipban` (`/ban-ip`), `/tempipban`, `/unban` (`/pardon`), `/unbanip` (`/pardon-ip`)
- Mutes: `/mute`, `/tempmute`, `/ipmute`, `/tempipmute`, `/unmute`, `/unmuteip`
- Warnings & Kicks: `/warn`, `/tempwarn`, `/unwarn`, `/warnings`, `/ekick` (`/kick`), `/kickall`
- Investigation: `/history`, `/staffhistory`, `/checkban`, `/checkmute`, `/banlist`, `/mutelist`, `/warnlist`, `/dupeip` (`/alts`), `/iphistory`, `/ipreport`, `/namehistory`, `/lastuuid`, `/allow <player|remove|list>`, `/unlink <player>`, `/prunehistory`, `/staffrollback`
- Server & Chat Control: `/lockdown [reason\|end]`, `/clearchat [-s]`, `/mutechat [reason]`, `/togglechat`
- Jails & Vanish: `/setjail`, `/deljail`, `/jails`, `/jail` (`/togglejail`), `/unjail`, `/vanish` (`/v`) `[player] [on|off]`, `/vanish list` (`/vlist`), `/vanish interact` (`/vi`) (SuperVanish-style translucent F5 self-view, preloaded zero-flash relog, layered levels, fake join/quit, action-bar, staff notify, auto-fly/night-vision, sculk/vibration/XP/trample/projectile stealth, silent sleep, and expanded silent container peek)
- Advanced LiteBans Tools: `/editpunishment <id> <reason|duration|proof> <value>`, `/proof <id> [url]`, `/shadowmute <player> [duration] [reason]`, `/unshadowmute <player>`, `/note <player> <add|list|remove|clear>`, `/historyfilter <target> <all|active|bans|mutes|warns|kicks> [page]`, `/geoip <player>`, `/importpunishments <vanilla|csv>` (plus optional alt-on-join alerts, `max_accounts_per_ip`, MySQL cross-server polling sync, and `[chat_filter]`)
- Staff Tools (`moderation`): `/clearinventory` (`/ci`), `/clearinventoryconfirmtoggle`, `/staffgui`, `/sudo`, `/freeze` (`/unfreeze`)
- Extra Core & Utility (`core`): `/potion <effect|clear> ...`, `/customtext [name]`, `/backup`, `/userdata purge <player> --confirm` (plus optional `[antibuild]` in `config/gameplay.toml`)

## Kits (`kits`)

- `/kit [name|preview <name>]`, `/kits [category|list]`, `/showkit <name>`
- Admin: `/kit create <id> [--empty] [category]`, `/kit setitems <id>`, `/kit addhand <id>`, `/kit seticon <id> [state]`, `/kit edit [id]`, `/kit setcategory|setcooldown|setcost|setonetime|setfirstjoin|addcmd|clearcmds|delete|give|reset|category`, `/createkit`, `/delkit`

## Utility, Items, and Workstations (`utility`)

- `/heal`, `/feed`, `/fly`, `/god` (all support player selectors on target argument), `/speed`, `/walkspeed`, `/flyspeed`, `/egamemode` (`/gms`, `/gmc`, `/gma`, `/gmsp`), `/ext`, `/burn`, `/eexp`, `/rest`, `/nv` (`/nightvision`)
- `/repair`, `/hat`, `/rename`, `/lore`, `/eenchant`, `/egive` (`/give` if overridden; supports `@s`/`@p`/`@a`/`@r`/`@e[type=player]`, bracket components, SNBT, and `@item:<id>`), `/item` (`/i`), `/more`, `/skull` (`/head`), `/condense`, `/book`, `/break`, `/powertool` (`/pt`), `/unlimited`
- `/workbench` (`/wb`, `/craft`), `/anvil`, `/cartography`, `/grindstone`, `/loom`, `/smithingtable`, `/stonecutter`, `/disposal` (`/trash`)
- `/compass`, `/depth`, `/getpos`, `/recipe`

## World, Entities, and Diagnostics (`world`)

- `/etime`, `/day`, `/night`, `/eweather`, `/sun`, `/rain`, `/thunder`, `/ptime`, `/pweather`
- `/ekill` (`/kill`), `/killall`, `/butcher`, `/remove`, `/spawnmob`, `/lightning` (`/smite`, `/thor`)
- `/fireball`, `/nuke`, `/antioch`, `/kittycannon`, `/beezooka`, `/spawner`, `/tree`, `/bigtree`, `/ice`, `/snow`
- `/gc` (`/lag`, `/mem`), `/itemdb`, `/worlds`, `/world`

## Economy, Signs, and Rewards (`economy`, `signs`, `rewards`)

- `/balance` (`/bal`, `/money`), `/balancetop` (`/baltop`), `/pay`, `/paytoggle`, `/payconfirmtoggle`
- `/worth`, `/setworth`, `/sell`, `/sellgui`, `/editsign <1-4> <text>`
- `/rewards`, `/daily [claim]`, `/weekly`, `/monthly`, `/daily top`, `/daily stats`, `/daily edit [track]`, `/daily chest <set|remove> [target]`, `/daily resetstreak <player> [track|all]`, `/daily reset <player> [track|all]`, `/daily set <player> <track> <day>`, `/daily erasedata <player|all> [--confirm]`, `/daily reload`
