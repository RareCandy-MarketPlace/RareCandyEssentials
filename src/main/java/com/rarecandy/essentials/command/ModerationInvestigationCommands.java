package com.rarecandy.essentials.command;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.rarecandy.essentials.config.ModerationConfig;
import com.rarecandy.essentials.config.TextFileStore;
import com.rarecandy.essentials.moderation.IpMatcher;
import com.rarecandy.essentials.moderation.ModerationPolicyEngine;
import com.rarecandy.essentials.moderation.PunishmentDurationParser;
import com.rarecandy.essentials.moderation.PunishmentType;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.command.CommandHelper;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.TimeUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class ModerationInvestigationCommands {

    private ModerationInvestigationCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("history")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_HISTORY))
                .then(Commands.argument("target", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeHistory(ctx.getSource(), StringArgumentType.getString(ctx, "target"), 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> executeHistory(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "target"),
                                        IntegerArgumentType.getInteger(ctx, "page")
                                )))));

        dispatcher.register(Commands.literal("staffhistory")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_STAFFHISTORY))
                .then(Commands.argument("staff", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeStaffHistory(ctx.getSource(), StringArgumentType.getString(ctx, "staff"), 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> executeStaffHistory(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "staff"),
                                        IntegerArgumentType.getInteger(ctx, "page")
                                )))));

        for (String alias : List.of("warnings", "ewarnings")) {
            dispatcher.register(Commands.literal(alias)
                    .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_WARNINGS))
                    .then(Commands.argument("target", StringArgumentType.word())
                            .suggests(CommandHelper.suggestOnlinePlayers())
                            .executes(ctx -> executeWarnings(ctx.getSource(), StringArgumentType.getString(ctx, "target"), 1))
                            .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                    .executes(ctx -> executeWarnings(
                                            ctx.getSource(),
                                            StringArgumentType.getString(ctx, "target"),
                                            IntegerArgumentType.getInteger(ctx, "page")
                                    )))));
        }

        dispatcher.register(Commands.literal("checkban")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_CHECKBAN))
                .then(Commands.argument("target", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeCheckBan(ctx.getSource(), StringArgumentType.getString(ctx, "target")))));

        dispatcher.register(Commands.literal("checkmute")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_CHECKMUTE))
                .then(Commands.argument("target", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeCheckMute(ctx.getSource(), StringArgumentType.getString(ctx, "target")))));

        dispatcher.register(Commands.literal("banlist")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_BANLIST))
                .executes(ctx -> executeBanList(ctx.getSource(), 1))
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> executeBanList(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page")))));

        dispatcher.register(Commands.literal("mutelist")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_MUTELIST))
                .executes(ctx -> executeMuteList(ctx.getSource(), 1))
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> executeMuteList(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page")))));

        dispatcher.register(Commands.literal("warnlist")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_WARNLIST))
                .executes(ctx -> executeWarnList(ctx.getSource(), 1))
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> executeWarnList(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page")))));

        for (String alias : List.of("dupeip", "alts")) {
            dispatcher.register(Commands.literal(alias)
                    .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_DUPEIP))
                    .then(Commands.argument("target", StringArgumentType.word())
                            .suggests(CommandHelper.suggestOnlinePlayers())
                            .executes(ctx -> executeDupeIp(ctx.getSource(), StringArgumentType.getString(ctx, "target")))));
        }

        dispatcher.register(Commands.literal("iphistory")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_IPHISTORY))
                .then(Commands.argument("target", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeIpHistory(ctx.getSource(), StringArgumentType.getString(ctx, "target"), 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> executeIpHistory(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "target"),
                                        IntegerArgumentType.getInteger(ctx, "page")
                                )))));

        dispatcher.register(Commands.literal("allow")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_ALLOW))
                .then(Commands.literal("list")
                        .executes(ctx -> executeAllowList(ctx.getSource())))
                .then(Commands.literal("remove")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(CommandHelper.suggestOnlinePlayers())
                                .executes(ctx -> executeAllowRemove(ctx.getSource(), StringArgumentType.getString(ctx, "player")))))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeAllowAdd(ctx.getSource(), StringArgumentType.getString(ctx, "player")))));

        dispatcher.register(Commands.literal("unlink")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_UNLINK))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeUnlink(ctx.getSource(), StringArgumentType.getString(ctx, "player")))));

        dispatcher.register(Commands.literal("ipreport")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_IPREPORT))
                .executes(ctx -> executeIpReport(ctx.getSource())));

        dispatcher.register(Commands.literal("namehistory")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_NAMEHISTORY))
                .then(Commands.argument("target", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeNameHistory(ctx.getSource(), StringArgumentType.getString(ctx, "target")))));

        dispatcher.register(Commands.literal("lastuuid")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_LASTUUID))
                .then(Commands.argument("target", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeLastUuid(ctx.getSource(), StringArgumentType.getString(ctx, "target")))));

        dispatcher.register(Commands.literal("prunehistory")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_PRUNEHISTORY))
                .then(Commands.argument("target", StringArgumentType.word())
                        .executes(ctx -> executePruneHistory(ctx.getSource(), StringArgumentType.getString(ctx, "target"), null))
                        .then(Commands.argument("duration", StringArgumentType.word())
                                .executes(ctx -> executePruneHistory(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "target"),
                                        StringArgumentType.getString(ctx, "duration")
                                )))));

        dispatcher.register(Commands.literal("staffrollback")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_STAFFROLLBACK))
                .then(Commands.argument("staff", StringArgumentType.word())
                        .then(Commands.argument("duration", StringArgumentType.word())
                                .executes(ctx -> executeStaffRollback(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "staff"),
                                        StringArgumentType.getString(ctx, "duration")
                                )))));
    }

    private static int executeHistory(CommandSourceStack source, String targetName, int requestedPage) {
        Optional<GameProfile> profOpt = PunishmentCommands.resolveProfile(source.getServer(), targetName);
        UUID targetUuid = profOpt.map(GameProfile::getId).orElse(null);
        long now = System.currentTimeMillis();
        boolean canHover = !(source.getEntity() instanceof ServerPlayer sp)
                || EssentialsPermissions.hasBypass(sp, EssentialsPermissions.MOD_HOVER_TEXT);
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadPunishmentHistorySync(targetUuid, targetName),
                List.<EssentialsDatabase.PunishmentRecord>of()
        ).thenAccept(records -> Scheduler.sync(() -> renderPunishmentPage(
                source, "Punishment History: " + targetName, records, requestedPage, now, canHover, false
        )));
        return 1;
    }

    private static int executeStaffHistory(CommandSourceStack source, String staffName, int requestedPage) {
        Optional<GameProfile> profOpt = PunishmentCommands.resolveProfile(source.getServer(), staffName);
        UUID staffUuid = profOpt.map(GameProfile::getId).orElse(null);
        long now = System.currentTimeMillis();
        boolean canHover = !(source.getEntity() instanceof ServerPlayer sp)
                || EssentialsPermissions.hasBypass(sp, EssentialsPermissions.MOD_HOVER_TEXT);
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadStaffHistorySync(staffUuid, staffName),
                List.<EssentialsDatabase.PunishmentRecord>of()
        ).thenAccept(records -> Scheduler.sync(() -> renderPunishmentPage(
                source, "Staff History: " + staffName, records, requestedPage, now, canHover, true
        )));
        return 1;
    }

    private static int executeWarnings(CommandSourceStack source, String targetName, int requestedPage) {
        Optional<GameProfile> profOpt = PunishmentCommands.resolveProfile(source.getServer(), targetName);
        if (profOpt.isEmpty() || profOpt.get().getId() == null) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' has never joined this server.");
            return 0;
        }
        GameProfile profile = profOpt.get();
        long now = System.currentTimeMillis();
        boolean canHover = !(source.getEntity() instanceof ServerPlayer sp)
                || EssentialsPermissions.hasBypass(sp, EssentialsPermissions.MOD_HOVER_TEXT);
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadActiveWarningsSync(profile.getId(), now),
                List.<EssentialsDatabase.PunishmentRecord>of()
        ).thenAccept(records -> Scheduler.sync(() -> renderPunishmentPage(
                source, "Active Warnings: " + profile.getName(), records, requestedPage, now, canHover, false
        )));
        return 1;
    }

    private static int executeCheckBan(CommandSourceStack source, String target) {
        long now = System.currentTimeMillis();
        if (IpMatcher.isValidIpOrWildcard(target)) {
            Optional<PunishmentService.CachedPunishment> ipBan = PunishmentService.getActiveIpBanCached(target, now);
            if (ipBan.isEmpty()) {
                CommandHelper.sendSuccess(source, "&aIP " + target + " is not banned.");
                return 1;
            }
            sendCheckDetails(source, target, ipBan.get(), now);
            return 1;
        }
        Optional<GameProfile> profOpt = PunishmentCommands.resolveProfile(source.getServer(), target);
        if (profOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cPlayer '" + target + "' was not found.");
            return 0;
        }
        GameProfile prof = profOpt.get();
        Optional<PunishmentService.CachedPunishment> ban = PunishmentService.getActiveBanCached(prof.getId(), now);
        if (ban.isPresent()) {
            sendCheckDetails(source, prof.getName(), ban.get(), now);
            return 1;
        }
        String lastIp = EssentialsDatabase.findLastKnownIpSync(prof.getId()).orElse(null);
        if (lastIp != null) {
            Optional<PunishmentService.CachedPunishment> ipBan = PunishmentService.getActiveIpBanCached(lastIp, now);
            if (ipBan.isPresent()) {
                sendCheckDetails(source, prof.getName() + " (via IP " + lastIp + ")", ipBan.get(), now);
                return 1;
            }
        }
        CommandHelper.sendSuccess(source, "&a" + prof.getName() + " is not currently banned.");
        return 1;
    }

    private static int executeCheckMute(CommandSourceStack source, String target) {
        long now = System.currentTimeMillis();
        if (IpMatcher.isValidIpOrWildcard(target)) {
            Optional<PunishmentService.CachedPunishment> ipMute = PunishmentService.getActiveIpMuteCached(target, now);
            if (ipMute.isEmpty()) {
                CommandHelper.sendSuccess(source, "&aIP " + target + " is not muted.");
                return 1;
            }
            sendCheckDetails(source, target, ipMute.get(), now);
            return 1;
        }
        Optional<GameProfile> profOpt = PunishmentCommands.resolveProfile(source.getServer(), target);
        if (profOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cPlayer '" + target + "' was not found.");
            return 0;
        }
        GameProfile prof = profOpt.get();
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(prof.getId());
        String ip = online != null ? online.getIpAddress() : EssentialsDatabase.findLastKnownIpSync(prof.getId()).orElse(null);
        Optional<PunishmentService.ActiveMute> mute = PunishmentService.getActiveMute(prof.getId(), ip, now);
        if (mute.isEmpty()) {
            CommandHelper.sendSuccess(source, "&a" + prof.getName() + " is not currently muted.");
            return 1;
        }
        PunishmentService.ActiveMute m = mute.get();
        String rem = PunishmentDurationParser.formatRemaining(m.expiresAtMs(), now);
        CommandHelper.sendSuccess(source, "&c" + prof.getName() + " is muted (" + rem + "): &f" + m.reason());
        CommandHelper.sendSuccess(source, "&7Expires: &f" + ModerationPolicyEngine.formatExpiryTimestamp(m.expiresAtMs()));
        return 1;
    }

    private static int executeBanList(CommandSourceStack source, int requestedPage) {
        long now = System.currentTimeMillis();
        int perPage = ModerationConfig.get().banlistEntriesPerPage();
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadActiveBansSync(now),
                List.<EssentialsDatabase.PunishmentRecord>of()
        ).thenAccept(records -> Scheduler.sync(() -> {
            if (records.isEmpty()) {
                CommandHelper.sendSuccess(source, "&7No active bans.");
                return;
            }
            TextFileStore.PageResult<EssentialsDatabase.PunishmentRecord> page = TextFileStore.paginate(records, requestedPage, perPage);
            CommandHelper.sendSuccess(source, "<#33CCFF>--- Active Bans (Page " + page.page() + "/" + page.totalPages()
                    + ", Total: " + records.size() + ") ---");
            for (EssentialsDatabase.PunishmentRecord rec : page.items()) {
                String rem = PunishmentDurationParser.formatRemaining(rec.expiresAtMs(), now);
                CommandHelper.sendSuccess(source, "&7[#" + rec.id() + "] &c" + rec.punishmentType()
                        + " &f" + rec.targetName() + " &7(" + rem + ") &eby " + rec.actorName()
                        + " &7- &f" + rec.reason());
            }
        }));
        return 1;
    }

    private static int executeMuteList(CommandSourceStack source, int requestedPage) {
        long now = System.currentTimeMillis();
        int perPage = ModerationConfig.get().banlistEntriesPerPage();
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadActiveMutesSync(now),
                List.<EssentialsDatabase.PunishmentRecord>of()
        ).thenAccept(records -> Scheduler.sync(() -> {
            if (records.isEmpty()) {
                CommandHelper.sendSuccess(source, "&7No active mutes.");
                return;
            }
            TextFileStore.PageResult<EssentialsDatabase.PunishmentRecord> page = TextFileStore.paginate(records, requestedPage, perPage);
            CommandHelper.sendSuccess(source, "<#33CCFF>--- Active Mutes (Page " + page.page() + "/" + page.totalPages()
                    + ", Total: " + records.size() + ") ---");
            for (EssentialsDatabase.PunishmentRecord rec : page.items()) {
                String rem = PunishmentDurationParser.formatRemaining(rec.expiresAtMs(), now);
                CommandHelper.sendSuccess(source, "&7[#" + rec.id() + "] &e" + rec.punishmentType()
                        + " &f" + rec.targetName() + " &7(" + rem + ") &eby " + rec.actorName()
                        + " &7- &f" + rec.reason());
            }
        }));
        return 1;
    }

    private static int executeWarnList(CommandSourceStack source, int requestedPage) {
        long now = System.currentTimeMillis();
        int perPage = ModerationConfig.get().banlistEntriesPerPage();
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadAllActiveWarningsSync(now),
                List.<EssentialsDatabase.PunishmentRecord>of()
        ).thenAccept(records -> Scheduler.sync(() -> {
            if (records.isEmpty()) {
                CommandHelper.sendSuccess(source, "&7No active warnings.");
                return;
            }
            TextFileStore.PageResult<EssentialsDatabase.PunishmentRecord> page = TextFileStore.paginate(records, requestedPage, perPage);
            CommandHelper.sendSuccess(source, "<#33CCFF>--- Active Warnings (Page " + page.page() + "/" + page.totalPages()
                    + ", Total: " + records.size() + ") ---");
            for (EssentialsDatabase.PunishmentRecord rec : page.items()) {
                String rem = PunishmentDurationParser.formatRemaining(rec.expiresAtMs(), now);
                CommandHelper.sendSuccess(source, "&7[#" + rec.id() + "] &6" + rec.punishmentType()
                        + " &f" + rec.targetName() + " &7(" + rem + ") &eby " + rec.actorName()
                        + " &7- &f" + rec.reason());
            }
        }));
        return 1;
    }

    private static int executeDupeIp(CommandSourceStack source, String rawTarget) {
        MinecraftServer server = source.getServer();
        long now = System.currentTimeMillis();
        DatabaseManager.supplyAsyncDbTask(() -> {
            List<String> ips = new ArrayList<>();
            if (IpMatcher.isValidIpOrWildcard(rawTarget)) {
                ips.add(IpMatcher.normalize(rawTarget));
            } else {
                Optional<GameProfile> profOpt = PunishmentCommands.resolveProfile(server, rawTarget);
                if (profOpt.isPresent() && profOpt.get().getId() != null) {
                    ips.addAll(EssentialsDatabase.findIpsForUuidSync(profOpt.get().getId()));
                    ServerPlayer online = server.getPlayerList().getPlayer(profOpt.get().getId());
                    if (online != null && !ips.contains(online.getIpAddress())) {
                        ips.add(online.getIpAddress());
                    }
                }
            }
            Map<UUID, EssentialsDatabase.IpHistoryRow> accounts = new LinkedHashMap<>();
            for (String ip : ips) {
                for (EssentialsDatabase.IpHistoryRow row : EssentialsDatabase.findAccountsByIpSync(ip)) {
                    accounts.putIfAbsent(row.uuid(), row);
                }
            }
            return new DupeResult(ips, new ArrayList<>(accounts.values()));
        }, new DupeResult(List.of(), List.of())).thenAccept(res -> Scheduler.sync(() -> {
            if (res.ips().isEmpty() || res.accounts().isEmpty()) {
                CommandHelper.sendSuccess(source, "&7No linked accounts found for '" + rawTarget + "'.");
                return;
            }
            CommandHelper.sendSuccess(source, "<#33CCFF>--- DupeIP for " + rawTarget + " (" + res.ips().size() + " IP(s)) ---");
            CommandHelper.sendSuccess(source, "&7Legend: &aOnline &7| &7Offline &7| &eMuted &7| &cBanned");
            List<String> formatted = new ArrayList<>();
            for (EssentialsDatabase.IpHistoryRow row : res.accounts()) {
                boolean banned = PunishmentService.getActiveBanCached(row.uuid(), now).isPresent()
                        || PunishmentService.getActiveIpBanCached(row.ipAddress(), now).isPresent();
                boolean muted = PunishmentService.getActiveMute(row.uuid(), row.ipAddress(), now).isPresent();
                boolean online = server.getPlayerList().getPlayer(row.uuid()) != null;
                String color = banned ? "&c" : (muted ? "&e" : (online ? "&a" : "&7"));
                formatted.add(color + row.username());
            }
            CommandHelper.sendSuccess(source, String.join("&7, ", formatted));
        }));
        return 1;
    }

    private static int executeIpHistory(CommandSourceStack source, String targetName, int requestedPage) {
        Optional<GameProfile> profOpt = PunishmentCommands.resolveProfile(source.getServer(), targetName);
        UUID uuid = profOpt.map(GameProfile::getId).orElse(null);
        long now = System.currentTimeMillis();
        int perPage = ModerationConfig.get().historyEntriesPerPage();
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadIpHistorySync(uuid, targetName),
                List.<EssentialsDatabase.IpHistoryRow>of()
        ).thenAccept(rows -> Scheduler.sync(() -> {
            if (rows.isEmpty()) {
                CommandHelper.sendSuccess(source, "&7No IP history recorded for '" + targetName + "'.");
                return;
            }
            TextFileStore.PageResult<EssentialsDatabase.IpHistoryRow> page = TextFileStore.paginate(rows, requestedPage, perPage);
            CommandHelper.sendSuccess(source, "<#33CCFF>--- IP History: " + targetName + " (Page "
                    + page.page() + "/" + page.totalPages() + ") ---");
            for (EssentialsDatabase.IpHistoryRow row : page.items()) {
                String age = TimeUtil.formatCompact(Math.max(0L, now - row.lastSeenMs()));
                CommandHelper.sendSuccess(source, "&f" + row.ipAddress() + " &7(" + row.username() + ") &8last seen " + age + " ago");
            }
        }));
        return 1;
    }

    private static int executePruneHistory(CommandSourceStack source, String targetName, String durationInput) {
        Optional<GameProfile> profOpt = PunishmentCommands.resolveProfile(source.getServer(), targetName);
        UUID uuid = profOpt.map(GameProfile::getId).orElse(null);
        long cutoffMs = 0L;
        if (durationInput != null && !durationInput.isBlank()) {
            Optional<PunishmentDurationParser.ParsedDuration> parsed = PunishmentDurationParser.parse(durationInput);
            if (parsed.isEmpty() || parsed.get().permanent()) {
                CommandHelper.sendError(source, "&cInvalid prune duration '" + durationInput + "'. Example: 30d, 6mo, 1y.");
                return 0;
            }
            cutoffMs = System.currentTimeMillis() - parsed.get().durationMs();
        }
        long finalCutoff = cutoffMs;
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.pruneHistorySync(uuid, targetName, finalCutoff),
                0
        ).thenAccept(deleted -> Scheduler.sync(() -> CommandHelper.sendSuccess(
                source, "&aPruned &f" + deleted + " &apunishment history row(s) for " + targetName + "."
        )));
        return 1;
    }

    private static int executeStaffRollback(CommandSourceStack source, String staffName, String durationInput) {
        Optional<PunishmentDurationParser.ParsedDuration> parsed = PunishmentDurationParser.parse(durationInput);
        if (parsed.isEmpty() || parsed.get().permanent()) {
            CommandHelper.sendError(source, "&cInvalid rollback window '" + durationInput + "'. Example: 1h, 24h, 7d.");
            return 0;
        }
        Optional<GameProfile> profOpt = PunishmentCommands.resolveProfile(source.getServer(), staffName);
        UUID staffUuid = profOpt.map(GameProfile::getId).orElse(null);
        long now = System.currentTimeMillis();
        long sinceMs = now - parsed.get().durationMs();
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.staffRollbackSync(staffUuid, staffName, sinceMs, now),
                List.<EssentialsDatabase.PunishmentRecord>of()
        ).thenAccept(rolledBack -> Scheduler.sync(() -> {
            PunishmentService.applyRollbackSideEffects(source.getServer(), rolledBack);
            CommandHelper.sendSuccess(source, "&aRolled back &f" + rolledBack.size()
                    + " &aactive punishment(s) issued by &f" + staffName + " &ain the last "
                    + PunishmentDurationParser.formatDuration(parsed.get().durationMs()) + ".");
        }));
        return 1;
    }

    private static void sendCheckDetails(
            CommandSourceStack source,
            String label,
            PunishmentService.CachedPunishment p,
            long nowMs
    ) {
        String statusWord = p.type().isBan() ? "currently banned" : "currently muted";
        CommandHelper.sendSuccess(source, "&c[#" + p.id() + "] " + label + " is " + statusWord + " (" + p.type().displayName() + ").");
        CommandHelper.sendSuccess(source, "&7Reason: &f" + p.reason() + " &7| By: &e" + p.actorName());
        CommandHelper.sendSuccess(source, "&7Remaining: &e" + PunishmentDurationParser.formatRemaining(p.expiresAtMs(), nowMs)
                + " &7| Expires: &f" + ModerationPolicyEngine.formatExpiryTimestamp(p.expiresAtMs()));
        if (p.templateId() != null && !p.templateId().isBlank()) {
            CommandHelper.sendSuccess(source, "&7Template: &f@" + p.templateId());
        }
    }

    private static void renderPunishmentPage(
            CommandSourceStack source,
            String title,
            List<EssentialsDatabase.PunishmentRecord> records,
            int requestedPage,
            long now,
            boolean canHover,
            boolean showTarget
    ) {
        if (records.isEmpty()) {
            CommandHelper.sendSuccess(source, "&7No records found for " + title + ".");
            return;
        }
        int perPage = ModerationConfig.get().historyEntriesPerPage();
        TextFileStore.PageResult<EssentialsDatabase.PunishmentRecord> page = TextFileStore.paginate(records, requestedPage, perPage);
        CommandHelper.sendSuccess(source, "<#33CCFF>--- " + title + " (Page " + page.page() + "/" + page.totalPages() + ") ---");
        for (EssentialsDatabase.PunishmentRecord rec : page.items()) {
            String age = TimeUtil.formatCompact(Math.max(0L, now - rec.createdAtMs()));
            String status = rec.active() ? "&aactive" : (rec.revokedBy() != null ? "&7revoked:" + rec.revokedBy() : "&7done");
            String who = showTarget ? "&f" + rec.targetName() : "&eby " + rec.actorName();
            String line = "&7[#" + rec.id() + "] &c" + rec.punishmentType() + " &7(" + status + "&7) "
                    + who + " &7- &f" + rec.reason() + " &8[" + age + "]";
            Component base = ColorUtils.format(line);
            if (canHover && source.getEntity() instanceof ServerPlayer viewer) {
                String hover = "&7ID: &f#" + rec.id()
                        + "\n&7Type: &f" + PunishmentType.fromDb(rec.punishmentType()).displayName()
                        + "\n&7Target: &f" + rec.targetName()
                        + "\n&7Actor: &e" + rec.actorName()
                        + "\n&7Created: &f" + ModerationPolicyEngine.formatExpiryTimestamp(rec.createdAtMs())
                        + "\n&7Expires: &f" + ModerationPolicyEngine.formatExpiryTimestamp(rec.expiresAtMs())
                        + "\n&7Silent: &f" + rec.silent() + " &7| IP-Scope: &f" + rec.ipScope()
                        + (rec.templateId() != null ? "\n&7Template: &f@" + rec.templateId() : "")
                        + (rec.removedReason() != null ? "\n&7Removed Reason: &f" + rec.removedReason() : "");
                MessageUtil.send(viewer, PunishmentService.attachHover(base, hover));
            } else {
                CommandHelper.sendSuccess(source, line);
            }
        }
    }

    private static int executeAllowAdd(CommandSourceStack source, String playerQuery) {
        var lookup = com.rarecandy.essentials.util.PlayerLookupService.resolve(source.getServer(), playerQuery);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '&f" + playerQuery + "&c' has never joined this server.");
            return 0;
        }
        String actor = source.getPlayer() != null ? source.getPlayer().getGameProfile().getName() : "Console";
        if (PunishmentService.allowPlayer(lookup.uuid(), lookup.name(), actor)) {
            CommandHelper.sendSuccess(source, "&aAllowlisted &f" + lookup.name() + " &ato bypass IP bans on shared networks.");
            return 1;
        }
        CommandHelper.sendError(source, "&cFailed to save allowlist entry for &f" + lookup.name() + "&c.");
        return 0;
    }

    private static int executeAllowRemove(CommandSourceStack source, String playerQuery) {
        var lookup = com.rarecandy.essentials.util.PlayerLookupService.resolve(source.getServer(), playerQuery);
        UUID uuid = lookup.isFound() ? lookup.uuid() : null;
        String name = lookup.isFound() ? lookup.name() : playerQuery;
        if (PunishmentService.removeAllowedPlayer(uuid, name)) {
            CommandHelper.sendSuccess(source, "&eRemoved &f" + name + " &efrom the IP-ban allowlist.");
            return 1;
        }
        CommandHelper.sendError(source, "&cNo allowlist entry found for &f" + name + "&c.");
        return 0;
    }

    private static int executeAllowList(CommandSourceStack source) {
        List<EssentialsDatabase.AllowlistRow> rows = PunishmentService.listAllowedPlayers();
        CommandHelper.sendSuccess(source, "&6&lIP-Ban Allowlist (" + rows.size() + "):");
        if (rows.isEmpty()) {
            CommandHelper.sendSuccess(source, "&7No players currently allowlisted.");
            return 1;
        }
        for (EssentialsDatabase.AllowlistRow row : rows) {
            CommandHelper.sendSuccess(source, "&7 - &f" + row.username() + " &8(added by " + row.addedBy() + ")");
        }
        return 1;
    }

    private static int executeUnlink(CommandSourceStack source, String playerQuery) {
        var lookup = com.rarecandy.essentials.util.PlayerLookupService.resolve(source.getServer(), playerQuery);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '&f" + playerQuery + "&c' has never joined this server.");
            return 0;
        }
        int cleared = PunishmentService.unlinkPlayerIps(lookup.uuid());
        CommandHelper.sendSuccess(source, "&aCleared &e" + cleared + " &arecorded IP link(s) for &f" + lookup.name()
                + "&a. They will re-link only if they join again from that IP.");
        return 1;
    }

    private static int executeIpReport(CommandSourceStack source) {
        Map<String, List<String>> shared = PunishmentService.findOnlineSharedIpGroups(source.getServer());
        CommandHelper.sendSuccess(source, "&6&lOnline Shared-IP Report:");
        if (shared.isEmpty()) {
            CommandHelper.sendSuccess(source, "&aNo online players share an IP address.");
            return 1;
        }
        for (Map.Entry<String, List<String>> entry : shared.entrySet()) {
            CommandHelper.sendSuccess(source, "&e" + entry.getKey() + " &7(" + entry.getValue().size() + "): &f"
                    + String.join(", ", entry.getValue()));
        }
        return 1;
    }

    private static int executeNameHistory(CommandSourceStack source, String target) {
        UUID parsedUuid = null;
        try {
            parsedUuid = UUID.fromString(target.trim());
        } catch (IllegalArgumentException ignored) {
            var lookup = com.rarecandy.essentials.util.PlayerLookupService.resolve(source.getServer(), target);
            if (lookup.isFound()) {
                parsedUuid = lookup.uuid();
            }
        }
        UUID finalUuid = parsedUuid;
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.findNameHistorySync(finalUuid, target),
                List.<EssentialsDatabase.NameHistoryEntry>of()
        ).thenAccept(rows -> Scheduler.sync(() -> {
            CommandHelper.sendSuccess(source, "&6&lName History for &e" + target + "&6:");
            if (rows.isEmpty()) {
                CommandHelper.sendSuccess(source, "&7No recorded usernames found.");
                return;
            }
            for (EssentialsDatabase.NameHistoryEntry row : rows) {
                CommandHelper.sendSuccess(source, "&7 - &f" + row.username() + " &8(" + row.uuid() + ")");
            }
        }));
        return 1;
    }

    private static int executeLastUuid(CommandSourceStack source, String target) {
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.findLatestUuidByNameSync(target),
                Optional.<EssentialsDatabase.AllowlistRow>empty()
        ).thenAccept(opt -> Scheduler.sync(() -> {
            if (opt.isEmpty()) {
                CommandHelper.sendError(source, "&cNo recorded UUID found for username '&f" + target + "&c'.");
                return;
            }
            EssentialsDatabase.AllowlistRow row = opt.get();
            CommandHelper.sendSuccess(source, "&aLatest UUID for &f" + row.username() + "&a: &e" + row.uuid());
        }));
        return 1;
    }

    private record DupeResult(List<String> ips, List<EssentialsDatabase.IpHistoryRow> accounts) {
    }
}
