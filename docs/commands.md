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
| `/ess discord <status\|test\|reload>` | Inspect, validate, or restart the Discord bridge. |

## Spawn and Info (`spawn`, `info`)

- `/spawn [player] [group]`, `/setspawn [group]`
- `/motd`, `/rules`, `/info [page]`, `/ehelp [page]`

## Teleport, Homes, Warps, and RTP (`teleport`, `homes`, `warps`)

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
- Investigation: `/history`, `/staffhistory`, `/checkban`, `/checkmute`, `/banlist`, `/dupeip` (`/alts`), `/iphistory`, `/ipreport`, `/namehistory`, `/lastuuid`, `/allow <player|remove|list>`, `/unlink <player>`, `/prunehistory`, `/staffrollback`
- Server & Chat Control: `/lockdown [reason\|end]`, `/clearchat [-s]`, `/mutechat [reason]`, `/togglechat`
- Jails & Vanish: `/setjail`, `/deljail`, `/jails`, `/jail` (`/togglejail`), `/unjail`, `/vanish` (`/v`)
- Inspection & Staff Tools: `/invsee`, `/enderchest` (`/ec`), `/clearinventory` (`/ci`), `/clearinventoryconfirmtoggle`, `/staffgui`, `/sudo`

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

## Economy, Signs, Rewards, and Crates (`economy`, `signs`, `rewards`, `crates`)

- `/balance` (`/bal`, `/money`), `/balancetop` (`/baltop`), `/pay`, `/paytoggle`, `/payconfirmtoggle`
- `/worth`, `/setworth`, `/sell`, `/sellgui`, `/editsign <1-4> <text>`
- `/rewards`, `/daily [claim]`, `/weekly`, `/monthly`, `/daily top`, `/daily stats`, `/daily edit [track]`, `/daily chest <set|remove> [target]`, `/daily resetstreak <player> [track|all]`, `/daily reset <player> [track|all]`, `/daily set <player> <track> <day>`, `/daily erasedata <player|all> [--confirm]`, `/daily reload`
- `/crate` (`/crates`), `/crate preview <id>`, `/crate open <id> [amount]`, `/crate keys [player]`, `/crate claim`
- Crate admin: `/crate create <id> [animation]`, `/crate delete <id> --confirm`, `/crate edit <id>`, `/crate setblock <id>`, `/crate removeblock`, `/crate key give|giveall|take|set`, `/crate addcmd <crate> <reward_id> <command...>`, `/crate history [player] [page]`, `/crate reload`

## Discord Bridge (`discord`)

- `/discord [status\|link\|unlink]`, `/discord broadcast <chat\|staff\|channelId> <message>`, `/discord resync [player]`
