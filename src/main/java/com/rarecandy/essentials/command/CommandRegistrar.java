package com.rarecandy.essentials.command;

import com.mojang.brigadier.CommandDispatcher;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.customcmd.CustomCommandService;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.rarecandyapi.command.CommandRegistry;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;

import java.util.ArrayList;
import java.util.List;

public final class CommandRegistrar {

    public record HelpEntry(String module, String permission, String command, String description) {
    }

    private static final List<HelpEntry> HELP_ENTRIES = List.of(
            new HelpEntry("core", EssentialsPermissions.ADMIN, "/ess info", "Show version, database, module, and integration diagnostics."),
            new HelpEntry("core", EssentialsPermissions.ADMIN, "/ess modules", "Display master and sub-module enabled states."),
            new HelpEntry("core", EssentialsPermissions.CMD_RELOAD, "/ess reload", "Reload config, locale, text files, spawns, and warps."),
            new HelpEntry("core", EssentialsPermissions.CMD_MODULE, "/ess module <list|enable|disable>", "Inspect or toggle modules in config/core.toml."),
            new HelpEntry("core", EssentialsPermissions.CMD_DEBUG, "/ess debug <on|off>", "Toggle verbose debug logging."),
            new HelpEntry("core", EssentialsPermissions.ADMIN, "/ess import ftb <dryrun|apply> [overwrite] [path]", "Import homes, warps, and nicks from FTB Essentials."),
            new HelpEntry("spawn", EssentialsPermissions.CMD_SPAWN, "/spawn [player] [group]", "Teleport to default or group spawn."),
            new HelpEntry("spawn", EssentialsPermissions.CMD_SETSPAWN, "/setspawn [group]", "Set default or group spawn at your location."),
            new HelpEntry("info", EssentialsPermissions.CMD_MOTD, "/motd", "Display the server message of the day."),
            new HelpEntry("info", EssentialsPermissions.CMD_RULES, "/rules", "Display the server rules."),
            new HelpEntry("info", EssentialsPermissions.CMD_INFO, "/info [page]", "Display server info or a custom text page."),
            new HelpEntry("info", EssentialsPermissions.CMD_HELP, "/ehelp [page]", "Display paginated commands available to you."),
            new HelpEntry("homes", EssentialsPermissions.CMD_SETHOME, "/sethome [name]", "Set a named home at your location."),
            new HelpEntry("homes", EssentialsPermissions.CMD_HOME, "/home [name]", "Teleport to one of your homes."),
            new HelpEntry("homes", EssentialsPermissions.CMD_DELHOME, "/delhome <name>", "Delete a saved home."),
            new HelpEntry("homes", EssentialsPermissions.CMD_HOMES, "/homes [player]", "List your saved homes."),
            new HelpEntry("warps", EssentialsPermissions.CMD_WARP, "/warp <name> [player]", "Teleport to a server warp."),
            new HelpEntry("warps", EssentialsPermissions.CMD_WARPS, "/warps", "List available server warps."),
            new HelpEntry("warps", EssentialsPermissions.CMD_SETWARP, "/setwarp <name>", "Create or update a server warp."),
            new HelpEntry("warps", EssentialsPermissions.CMD_DELWARP, "/delwarp <name>", "Delete a server warp."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_BACK, "/back", "Return to your previous or death location."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPA, "/tpa <player>", "Request to teleport to a player."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPAHERE, "/tpahere <player>", "Request a player to teleport to you."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPACCEPT, "/tpaccept [player]", "Accept a pending teleport request."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPDENY, "/tpdeny [player]", "Deny a pending teleport request."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPCANCEL, "/tpcancel [player]", "Cancel your outgoing teleport request."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPTOGGLE, "/tptoggle", "Toggle incoming teleport requests."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPAUTO, "/tpauto", "Toggle auto-accept for teleport requests."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TP, "/etp <target> [dest]", "Admin instant teleport."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPHERE, "/tphere <player>", "Summon a player to you."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPPOS, "/tppos <x> <y> <z> [yaw] [pitch] [world]", "Teleport to exact coordinates."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPALL, "/tpall [player]", "Teleport all online players to a target."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TOP, "/top", "Teleport to the highest safe block above you."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_JUMP, "/jump (/j)", "Teleport to the block you are looking at."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_THRU, "/thru", "Teleport through the wall you are facing."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_ASCEND, "/ascend (/asc) [levels]", "Move up to the next safe floor."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_DESCEND, "/descend (/desc) [levels]", "Move down to the next safe floor."),
            new HelpEntry("chat", EssentialsPermissions.CMD_MSG, "/emsg <player> <message>", "Send a private message."),
            new HelpEntry("chat", EssentialsPermissions.CMD_REPLY, "/r <message>", "Reply to your last private message."),
            new HelpEntry("chat", EssentialsPermissions.CMD_MSGTOGGLE, "/msgtoggle", "Toggle incoming private messages."),
            new HelpEntry("chat", EssentialsPermissions.CMD_IGNORE, "/ignore [player|list]", "Ignore or unignore a player."),
            new HelpEntry("chat", EssentialsPermissions.CMD_SOCIALSPY, "/socialspy", "Monitor private messages."),
            new HelpEntry("chat", EssentialsPermissions.CMD_NICK, "/nick <name|off> [player]", "Set or reset a nickname."),
            new HelpEntry("chat", EssentialsPermissions.CMD_REALNAME, "/realname <query>", "Find real usernames matching a nickname."),
            new HelpEntry("chat", EssentialsPermissions.CMD_BROADCAST, "/broadcast (/bc) <message>", "Broadcast a message server-wide."),
            new HelpEntry("chat", EssentialsPermissions.CMD_BROADCASTWORLD, "/broadcastworld <world> <message>", "Broadcast a message to one world."),
            new HelpEntry("chat", EssentialsPermissions.CMD_ME, "/eme <action>", "Send a roleplay action message."),
            new HelpEntry("chat", EssentialsPermissions.CMD_HELPOP, "/helpop (/ac) <message>", "Send a message to online staff."),
            new HelpEntry("chat", EssentialsPermissions.CMD_SEEN, "/seen <player>", "Check when a player was last online."),
            new HelpEntry("chat", EssentialsPermissions.CMD_LIST, "/list", "List online players by group."),
            new HelpEntry("chat", EssentialsPermissions.CMD_WHOIS, "/whois <player>", "Inspect a player's status and info."),
            new HelpEntry("chat", EssentialsPermissions.CMD_PING, "/ping [player]", "Show network latency in ms."),
            new HelpEntry("chat", EssentialsPermissions.CMD_NEAR, "/near [radius]", "List nearby players in your world."),
            new HelpEntry("chat", EssentialsPermissions.CMD_SUICIDE, "/suicide", "Kill your character."),
            new HelpEntry("afk", EssentialsPermissions.CMD_AFK, "/afk [reason]", "Toggle away-from-keyboard status."),
            new HelpEntry("mail", EssentialsPermissions.CMD_MAIL, "/mail <send|read|clear>", "Send or read offline mail."),
            new HelpEntry("mail", EssentialsPermissions.CMD_MAIL_SENDALL, "/mail sendall <message>", "Send mail to all known players."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_BAN, "/eban <player> [reason] [flags|@tpl]", "Permanently ban a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_TEMPBAN, "/tempban <player> <duration> [reason] [flags]", "Temporarily ban a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_IPBAN, "/ipban <player|ip|wildcard> [reason] [flags]", "IP-ban a player, IP, or wildcard."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_TEMPIPBAN, "/tempipban <player|ip> <duration> [reason]", "Temporarily IP-ban a target."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_UNBAN, "/unban <player|uuid> [flags]", "Unban a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_UNBANIP, "/unbanip <ip|wildcard> [flags]", "Remove an IP ban."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_KICK, "/ekick <player> [reason] [flags]", "Kick a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_KICKALL, "/kickall [reason] [flags]", "Kick all non-exempt players."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_MUTE, "/mute <player> [duration] [reason] [flags]", "Mute a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_TEMPMUTE, "/tempmute <player> <duration> [reason]", "Temporarily mute a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_IPMUTE, "/ipmute <player|ip> [duration] [reason]", "Mute an IP or wildcard."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_TEMPIPMUTE, "/tempipmute <player|ip> <duration> [reason]", "Temporarily IP-mute a target."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_UNMUTE, "/unmute <player> [flags]", "Unmute a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_UNMUTEIP, "/unmuteip <ip|player> [flags]", "Remove an IP mute."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_WARN, "/warn <player> [reason] [flags|@tpl]", "Issue a warning with auto-escalation."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_TEMPWARN, "/tempwarn <player> <duration> [reason]", "Issue a temporary warning."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_UNWARN, "/unwarn <player> [id|last|all]", "Remove warnings from a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_WARNINGS, "/warnings <player> [page]", "View active warnings."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_HISTORY, "/history <player> [page]", "View punishment history."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_STAFFHISTORY, "/staffhistory <staff> [page]", "View punishments issued by staff."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_CHECKBAN, "/checkban <player|uuid|ip>", "Check active ban status."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_CHECKMUTE, "/checkmute <player|uuid|ip>", "Check active mute status."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_BANLIST, "/banlist [page]", "List active bans."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_MUTELIST, "/mutelist [page]", "List active mutes."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_WARNLIST, "/warnlist [page]", "List active warnings."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_DUPEIP, "/dupeip (/alts) <player|ip>", "List linked accounts sharing an IP."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_IPHISTORY, "/iphistory <player> [page]", "View recorded login IPs."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_PRUNEHISTORY, "/prunehistory <player> [duration]", "Delete punishment history records."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_STAFFROLLBACK, "/staffrollback <staff> <duration>", "Revert active staff punishments."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_LOCKDOWN, "/lockdown [reason|end]", "Toggle server lockdown mode."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_CLEARCHAT, "/clearchat [-s]", "Clear chat for non-bypass players."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_MUTECHAT, "/mutechat [reason]", "Toggle global chat mute."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_TOGGLECHAT, "/togglechat", "Hide or show public player chat."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_ALLOW, "/allow <player|remove|list>", "Allow players to bypass IP bans on shared networks."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_UNLINK, "/unlink <player>", "Clear recorded IP associations for /dupeip."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_IPREPORT, "/ipreport", "Report online players sharing IP addresses."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_NAMEHISTORY, "/namehistory <target>", "View recorded username history."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_LASTUUID, "/lastuuid <target>", "Look up the latest UUID for a username."),
            new HelpEntry("rewards", EssentialsPermissions.REWARDS_USE, "/rewards", "Open the Daily, Weekly, and Monthly rewards hub."),
            new HelpEntry("rewards", EssentialsPermissions.REWARDS_USE, "/daily [claim]", "Open the 30-day streak calendar or claim today's reward."),
            new HelpEntry("rewards", EssentialsPermissions.REWARDS_USE, "/weekly | /monthly", "Open the weekly or monthly reward menu."),
            new HelpEntry("rewards", EssentialsPermissions.REWARDS_TOP, "/daily top", "View the top 10 daily streak leaderboard."),
            new HelpEntry("rewards", EssentialsPermissions.REWARDS_STATS, "/daily stats", "View admin reward retention statistics."),
            new HelpEntry("rewards", EssentialsPermissions.REWARDS_EDIT, "/daily edit [track]", "Edit rewards in-game and save to TOML."),
            new HelpEntry("rewards", EssentialsPermissions.REWARDS_CHEST, "/daily chest <set|remove> [target]", "Bind or unbind a physical reward chest block."),
            new HelpEntry("rewards", EssentialsPermissions.REWARDS_ADMIN, "/daily <reset|resetstreak|set|erasedata|reload>", "Administer player reward data and configs."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_SETJAIL, "/setjail <name>", "Create or move a jail."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_DELJAIL, "/deljail <name>", "Delete a jail."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_JAILS, "/jails", "List configured jails."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_JAIL, "/jail <player> <jail> [duration] [reason]", "Jail a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_UNJAIL, "/unjail <player>", "Release a jailed player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_VANISH, "/vanish (/v) [player] [on|off]", "Toggle server-side vanish."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_VANISH_LIST, "/vanish list (/vlist)", "List vanished players visible to you."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_VANISH_INTERACT, "/vanish interact (/vi)", "Toggle block/container interaction while vanished."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_EDITPUNISHMENT, "/editpunishment <id> <reason|duration|proof> <value>", "Modify an existing punishment."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_SHADOWMUTE, "/shadowmute <player> [duration] [reason]", "Soft-mute a player so only staff see their chat."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_NOTE, "/note <player> <add|list|remove|clear>", "Manage staff notes for a player."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_PROOF, "/proof <id> [url]", "View or attach evidence URL to a punishment."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_GEOIP, "/geoip <player>", "Look up IP geolocation when [geoip] is enabled."),
            new HelpEntry("core", EssentialsPermissions.CMD_FREEZE, "/freeze (/unfreeze) <player>", "Freeze or unfreeze a player in place."),
            new HelpEntry("core", EssentialsPermissions.CMD_POTION, "/potion <effect|clear> ...", "Apply or clear potion effects."),
            new HelpEntry("core", EssentialsPermissions.CMD_CUSTOMTEXT, "/customtext [name]", "Show a text file from customtext/."),
            new HelpEntry("core", EssentialsPermissions.CMD_BACKUP, "/backup", "Save world and zip RareCandyEssentials configs."),
            new HelpEntry("core", EssentialsPermissions.CMD_USERDATA, "/userdata purge <player> --confirm", "Purge offline player userdata (keeps punishments)."),
            new HelpEntry("core", EssentialsPermissions.INVSEE, "/invsee (/inv) <player>", "Inspect a player's live or offline inventory."),
            new HelpEntry("core", EssentialsPermissions.ENDERSEE, "/endersee (/ecsee) <player>", "Inspect a player's live or offline Ender Chest."),
            new HelpEntry("core", EssentialsPermissions.ENDERCHEST, "/enderchest (/ec) [player]", "Open your Ender Chest or inspect another player's."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_CLEAR, "/clearinventory (/ci) [player] [item]", "Clear inventory items."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_SUDO, "/sudo <player> <cmd|c:msg>", "Run a command or chat as a player."),
            new HelpEntry("core", EssentialsPermissions.ADMIN, "/ess customcommands (/ess cc)", "List loaded custom_commands.toml wrappers."),
            new HelpEntry("kits", EssentialsPermissions.CMD_KIT, "/kit [name|preview <name>]", "Browse categories, claim, or preview a kit."),
            new HelpEntry("kits", EssentialsPermissions.CMD_KITS, "/kits [category|list]", "Open kit categories or list available kits."),
            new HelpEntry("kits", EssentialsPermissions.KIT_ADMIN, "/kit edit <id>", "Open the visual kit editor GUI."),
            new HelpEntry("kits", EssentialsPermissions.KIT_ADMIN, "/kit give <player> <id>", "Grant a kit bypassing cooldown and cost."),
            new HelpEntry("kits", EssentialsPermissions.KIT_ADMIN, "/kit reset <player> <id|all>", "Clear kit claim cooldowns for a player."),
            new HelpEntry("kits", EssentialsPermissions.CMD_CREATEKIT, "/createkit <name> <cooldown> [oneTime]", "Create a kit from your inventory."),
            new HelpEntry("kits", EssentialsPermissions.CMD_DELKIT, "/delkit <name>", "Delete a kit."),
            new HelpEntry("utility", EssentialsPermissions.CMD_HEAL, "/heal [player]", "Restore health, hunger, and clear fire."),
            new HelpEntry("utility", EssentialsPermissions.CMD_FEED, "/feed [player]", "Restore hunger and saturation."),
            new HelpEntry("utility", EssentialsPermissions.CMD_FLY, "/fly [on|off|player]", "Toggle flight mode."),
            new HelpEntry("utility", EssentialsPermissions.CMD_GOD, "/god [on|off|player]", "Toggle god mode."),
            new HelpEntry("utility", EssentialsPermissions.CMD_SPEED, "/speed [walk|fly] <value>", "Set walk or fly speed."),
            new HelpEntry("utility", EssentialsPermissions.GAMEMODE_SURVIVAL, "/egamemode (/gms|/gmc|/gma|/gmsp)", "Change gamemode."),
            new HelpEntry("utility", EssentialsPermissions.CMD_EXT, "/ext [player]", "Extinguish a player."),
            new HelpEntry("utility", EssentialsPermissions.CMD_BURN, "/burn <player> <seconds>", "Ignite a player."),
            new HelpEntry("utility", EssentialsPermissions.CMD_EXP, "/eexp <show|set|give|take>", "Manage experience."),
            new HelpEntry("utility", EssentialsPermissions.CMD_REST, "/rest [player]", "Reset phantom insomnia timer."),
            new HelpEntry("utility", EssentialsPermissions.CMD_REPAIR, "/repair [hand|all]", "Repair damaged items."),
            new HelpEntry("utility", EssentialsPermissions.CMD_HAT, "/hat", "Wear held item as helmet."),
            new HelpEntry("utility", EssentialsPermissions.CMD_RENAME, "/rename <name|clear>", "Rename held item."),
            new HelpEntry("utility", EssentialsPermissions.CMD_LORE, "/lore <add|set|remove|clear>", "Edit held item lore."),
            new HelpEntry("utility", EssentialsPermissions.CMD_ENCHANT, "/eenchant <enchant> <level>", "Enchant held item."),
            new HelpEntry("utility", EssentialsPermissions.CMD_GIVE, "/egive <player> <item> [amount]", "Give items to a player."),
            new HelpEntry("utility", EssentialsPermissions.CMD_ITEM, "/item (/i) <item> [amount]", "Give items to yourself."),
            new HelpEntry("utility", EssentialsPermissions.CMD_MORE, "/more", "Fill held stack to max size."),
            new HelpEntry("utility", EssentialsPermissions.CMD_SKULL, "/skull [player]", "Spawn a player head."),
            new HelpEntry("utility", EssentialsPermissions.CMD_CONDENSE, "/condense [hand|all]", "Condense plain items into blocks."),
            new HelpEntry("utility", EssentialsPermissions.CMD_BOOK, "/book", "Unlock a written book."),
            new HelpEntry("utility", EssentialsPermissions.CMD_WORKBENCH, "/workbench (/wb|/craft)", "Open portable crafting table."),
            new HelpEntry("utility", EssentialsPermissions.CMD_ANVIL, "/anvil", "Open portable anvil."),
            new HelpEntry("utility", EssentialsPermissions.CMD_CARTOGRAPHY, "/cartography", "Open portable cartography table."),
            new HelpEntry("utility", EssentialsPermissions.CMD_GRINDSTONE, "/grindstone", "Open portable grindstone."),
            new HelpEntry("utility", EssentialsPermissions.CMD_LOOM, "/loom", "Open portable loom."),
            new HelpEntry("utility", EssentialsPermissions.CMD_SMITHING, "/smithingtable", "Open portable smithing table."),
            new HelpEntry("utility", EssentialsPermissions.CMD_STONECUTTER, "/stonecutter", "Open portable stonecutter."),
            new HelpEntry("utility", EssentialsPermissions.CMD_DISPOSAL, "/disposal (/trash)", "Open trash disposal menu."),
            new HelpEntry("utility", EssentialsPermissions.CMD_BREAK, "/break", "Break the block you look at."),
            new HelpEntry("utility", EssentialsPermissions.CMD_COMPASS, "/compass", "Show facing cardinal direction."),
            new HelpEntry("utility", EssentialsPermissions.CMD_DEPTH, "/depth", "Show elevation relative to sea level."),
            new HelpEntry("utility", EssentialsPermissions.CMD_GETPOS, "/getpos [player]", "Show exact coordinates and chunk."),
            new HelpEntry("utility", EssentialsPermissions.CMD_RECIPE, "/recipe [item]", "Show crafting recipes for an item."),
            new HelpEntry("utility", EssentialsPermissions.CMD_POWERTOOL, "/powertool (/pt) [cmd|clear|list]", "Bind command to held item."),
            new HelpEntry("utility", EssentialsPermissions.CMD_UNLIMITED, "/unlimited [item|list|clear]", "Toggle unlimited item supply."),
            new HelpEntry("world", EssentialsPermissions.CMD_TIME, "/etime (/day|/night) <time> [world]", "Set world time."),
            new HelpEntry("world", EssentialsPermissions.CMD_WEATHER, "/eweather (/sun|/rain|/thunder)", "Set world weather."),
            new HelpEntry("world", EssentialsPermissions.CMD_PTIME, "/ptime <time|@time|reset> [player]", "Set personal client time."),
            new HelpEntry("world", EssentialsPermissions.CMD_PWEATHER, "/pweather <type|reset> [player]", "Set personal client weather."),
            new HelpEntry("world", EssentialsPermissions.CMD_KILL, "/ekill [player]", "Kill a player."),
            new HelpEntry("world", EssentialsPermissions.CMD_KILLALL, "/killall <type> [radius] [world]", "Remove matching entities safely."),
            new HelpEntry("world", EssentialsPermissions.CMD_BUTCHER, "/butcher [radius]", "Remove hostile mobs safely."),
            new HelpEntry("world", EssentialsPermissions.CMD_REMOVE, "/remove <type> [radius] [world]", "Remove drops or entities."),
            new HelpEntry("world", EssentialsPermissions.CMD_SPAWNMOB, "/spawnmob <entity> [count] [player]", "Summon entities."),
            new HelpEntry("world", EssentialsPermissions.CMD_LIGHTNING, "/lightning (/smite|/thor) [player]", "Strike lightning."),
            new HelpEntry("world", EssentialsPermissions.CMD_FIREBALL, "/fireball [speed]", "Launch a fireball."),
            new HelpEntry("world", EssentialsPermissions.CMD_NUKE, "/nuke [player]", "Spawn a TNT ring."),
            new HelpEntry("world", EssentialsPermissions.CMD_ANTIOCH, "/antioch", "Spawn TNT at target block."),
            new HelpEntry("world", EssentialsPermissions.CMD_KITTYCANNON, "/kittycannon", "Launch a harmless cat projectile."),
            new HelpEntry("world", EssentialsPermissions.CMD_BEEZOOKA, "/beezooka", "Launch a harmless bee projectile."),
            new HelpEntry("world", EssentialsPermissions.CMD_SPAWNER, "/spawner <entity>", "Change a mob spawner type."),
            new HelpEntry("world", EssentialsPermissions.CMD_TREE, "/tree | /bigtree <type>", "Place a tree at target block."),
            new HelpEntry("world", EssentialsPermissions.CMD_ICE, "/ice [radius]", "Freeze exposed water."),
            new HelpEntry("world", EssentialsPermissions.CMD_SNOW, "/snow [radius]", "Cover ground with snow layers."),
            new HelpEntry("world", EssentialsPermissions.CMD_GC, "/gc (/lag|/mem)", "Show TPS, MSPT, memory, and chunks."),
            new HelpEntry("world", EssentialsPermissions.CMD_ITEMDB, "/itemdb [item]", "Inspect item ID and metadata."),
            new HelpEntry("world", EssentialsPermissions.CMD_WORLDS, "/worlds", "List loaded dimensions."),
            new HelpEntry("world", EssentialsPermissions.CMD_WORLD, "/world <dimension> [player]", "Teleport to a dimension."),
            new HelpEntry("economy", EssentialsPermissions.CMD_BALANCE, "/balance (/bal|/money) [player] [currency]", "Check your or another player's balance."),
            new HelpEntry("economy", EssentialsPermissions.CMD_BALANCETOP, "/balancetop (/baltop) [page|refresh] [currency]", "View or refresh richest players leaderboard."),
            new HelpEntry("economy", EssentialsPermissions.CMD_PAY, "/pay <player> <amount> [currency]", "Send money to another player."),
            new HelpEntry("economy", EssentialsPermissions.CMD_PAYTOGGLE, "/paytoggle", "Toggle incoming payments."),
            new HelpEntry("economy", EssentialsPermissions.CMD_PAYCONFIRMTOGGLE, "/payconfirmtoggle", "Toggle large payment confirmation."),
            new HelpEntry("economy", EssentialsPermissions.CMD_WORTH, "/worth [hand|item] [amount]", "Check item worth."),
            new HelpEntry("economy", EssentialsPermissions.CMD_SETWORTH, "/setworth <hand|item> <price|remove>", "Configure item worth price."),
            new HelpEntry("economy", EssentialsPermissions.CMD_SELL, "/sell <hand|all|blocks|item> [amount]", "Sell plain items for money."),
            new HelpEntry("economy", EssentialsPermissions.CMD_SELLGUI, "/sellgui", "Open sell chest menu."),
            new HelpEntry("chat", EssentialsPermissions.CMD_STAFFCHAT, "/staffchat (/sc) [message]", "Toggle or send staff chat (or prefix with #)."),
            new HelpEntry("chat", EssentialsPermissions.CMD_TELL, "/etell (/tell) <player> <message>", "Send a private message."),
            new HelpEntry("chat", EssentialsPermissions.CMD_SAY, "/esay (/say) <message>", "Broadcast a formatted server announcement."),
            new HelpEntry("core", EssentialsPermissions.CMD_PLAYTIME, "/playtime [player]", "Show total playtime."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPOFF, "/tpoff (/tpoffline) <player>", "Teleport to an offline player's logout location."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_TPAALL, "/tpaall", "Request all online players to teleport to you."),
            new HelpEntry("core", EssentialsPermissions.CMD_EDITSIGN, "/editsign <1-4> <text>", "Edit a line on the sign you are looking at."),
            new HelpEntry("utility", EssentialsPermissions.CMD_NIGHTVISION, "/nv (/nightvision) [player]", "Toggle infinite night vision."),
            new HelpEntry("core", EssentialsPermissions.ADMIN, "/ess dump", "Create a redacted diagnostic dump file."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_RTP, "/rtp [world] (/tpr)", "Randomly teleport to a safe spot."),
            new HelpEntry("teleport", EssentialsPermissions.CMD_SET_TPR, "/settpr <minRadius> <maxRadius>", "Set the RTP center and radius for your world."),
            new HelpEntry("homes", EssentialsPermissions.CMD_RENAMEHOME, "/renamehome <old> <new>", "Rename one of your saved homes."),
            new HelpEntry("homes", EssentialsPermissions.CMD_HOME_BED, "/home bed", "Teleport to your bed or respawn anchor."),
            new HelpEntry("homes", EssentialsPermissions.CMD_HOMES, "/homes gui", "Browse your homes in a visual menu."),
            new HelpEntry("warps", EssentialsPermissions.CMD_WARPS, "/warps gui", "Browse server warps in a visual menu."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_CI_CONFIRM_TOGGLE, "/clearinventoryconfirmtoggle", "Require double-confirm before /ci."),
            new HelpEntry("moderation", EssentialsPermissions.CMD_STAFFGUI, "/staffgui", "Open the staff player browser menu.")
    );

    private CommandRegistrar() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        register(dispatcher, null);
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        EssentialsAdminCommand.register(dispatcher);
        if (EssentialsConfig.masterModules().essentialsCore()) {
            StaffUtilityCommands.registerInspectionCommands(dispatcher);
            EssentialsExtraCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("spawn")) {
            SpawnCommand.register(dispatcher);
        }
        if (config.isModuleEnabled("info")) {
            InfoCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("homes")) {
            HomeCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("warps")) {
            WarpCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("teleport")) {
            TeleportCommands.register(dispatcher);
            NavigationCommands.register(dispatcher);
            RtpCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("chat")) {
            MessagingCommands.register(dispatcher);
            NicknameCommands.register(dispatcher);
            SocialCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("afk")) {
            CommandRegistry.register(dispatcher, buildContext, AfkCommands.class);
        }
        if (config.isModuleEnabled("mail")) {
            MailCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("moderation")) {
            PunishmentCommands.register(dispatcher);
            ModerationInvestigationCommands.register(dispatcher);
            ModerationExtraCommands.register(dispatcher);
            ChatControlCommands.register(dispatcher);
            JailCommands.register(dispatcher);
            VanishCommands.register(dispatcher);
            StaffUtilityCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("kits")) {
            KitCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("utility")) {
            PlayerUtilityCommands.register(dispatcher);
            ItemUtilityCommands.register(dispatcher);
            WorkstationAndMiscCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("world")) {
            WorldTimeWeatherCommands.register(dispatcher);
            EntityControlCommands.register(dispatcher);
            DiagnosticsAndWorldCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("economy")) {
            EconomyCommands.register(dispatcher);
            WorthAndSellCommands.register(dispatcher);
        }
        if (config.isModuleEnabled("rewards")) {
            RewardCommands.register(dispatcher);
        }
        CutoverAndParityCommands.register(dispatcher);
        CustomCommandService.registerCommands(dispatcher);
    }

    public static List<HelpEntry> buildVisibleHelpEntries(CommandSourceStack source) {
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        List<HelpEntry> visible = new ArrayList<>();
        for (HelpEntry entry : HELP_ENTRIES) {
            if (!config.isModuleEnabled(entry.module())) {
                continue;
            }
            if (EssentialsPermissions.has(source, entry.permission())) {
                visible.add(entry);
            }
        }
        return visible;
    }
}
