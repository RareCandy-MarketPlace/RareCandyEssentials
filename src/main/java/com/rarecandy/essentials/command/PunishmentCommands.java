package com.rarecandy.essentials.command;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.ModerationConfig;
import com.rarecandy.essentials.moderation.IpMatcher;
import com.rarecandy.essentials.moderation.ModerationPolicyEngine;
import com.rarecandy.essentials.moderation.PunishmentDurationParser;
import com.rarecandy.essentials.moderation.PunishmentFlagParser;
import com.rarecandy.essentials.moderation.PunishmentType;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.util.PlayerLookupService;
import com.rarecandy.essentials.command.CommandHelper;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.player.PlayerUtil;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class PunishmentCommands {

    private static final List<String> FLAGS = List.of("-s", "-S", "-p", "--override");

    private PunishmentCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        boolean override = EssentialsConfig.get().overrideVanillaModeration();

        registerWithFallback(dispatcher, "eban", override ? "ban" : null,
                EssentialsPermissions.CMD_BAN, PunishmentType.BAN, false, false);
        registerPair(dispatcher, "tempban", "etempban",
                EssentialsPermissions.CMD_TEMPBAN, PunishmentType.TEMPBAN, false, true);
        registerWithFallback(dispatcher, "ebanip", override ? "ban-ip" : null,
                EssentialsPermissions.CMD_BANIP, PunishmentType.BANIP, true, false);
        registerPair(dispatcher, "ipban", "eipban",
                EssentialsPermissions.CMD_IPBAN, PunishmentType.BANIP, true, false);
        registerPair(dispatcher, "tempipban", "etempipban",
                EssentialsPermissions.CMD_TEMPIPBAN, PunishmentType.TEMPBANIP, true, true);

        registerUnban(dispatcher, "eunban");
        registerUnban(dispatcher, "unban");
        if (override) {
            registerUnban(dispatcher, "pardon");
        }
        registerUnbanIp(dispatcher, "eunbanip");
        registerUnbanIp(dispatcher, "unbanip");
        if (override) {
            registerUnbanIp(dispatcher, "pardon-ip");
        }

        registerPair(dispatcher, "mute", "emute",
                EssentialsPermissions.CMD_MUTE, PunishmentType.MUTE, false, false);
        registerPair(dispatcher, "tempmute", "etempmute",
                EssentialsPermissions.CMD_TEMPMUTE, PunishmentType.TEMPMUTE, false, true);
        registerPair(dispatcher, "ipmute", "eipmute",
                EssentialsPermissions.CMD_IPMUTE, PunishmentType.MUTEIP, true, false);
        registerPair(dispatcher, "tempipmute", "etempipmute",
                EssentialsPermissions.CMD_TEMPIPMUTE, PunishmentType.TEMPMUTEIP, true, true);

        registerUnmute(dispatcher, "unmute");
        registerUnmute(dispatcher, "eunmute");
        registerUnmuteIp(dispatcher, "unmuteip");
        registerUnmuteIp(dispatcher, "eunmuteip");

        registerPair(dispatcher, "warn", "ewarn",
                EssentialsPermissions.CMD_WARN, PunishmentType.WARN, false, false);
        registerPair(dispatcher, "tempwarn", "etempwarn",
                EssentialsPermissions.CMD_TEMPWARN, PunishmentType.TEMPWARN, false, true);

        registerUnwarn(dispatcher, "unwarn");
        registerUnwarn(dispatcher, "eunwarn");

        registerKick(dispatcher, "ekick");
        if (override) {
            registerKick(dispatcher, "kick");
        }

        registerKickAll(dispatcher, "kickall");
        registerKickAll(dispatcher, "ekickall");
    }

    private static void registerWithFallback(
            CommandDispatcher<CommandSourceStack> dispatcher,
            String primary,
            String optionalVanilla,
            String permission,
            PunishmentType defaultType,
            boolean ipScoped,
            boolean requireDuration
    ) {
        dispatcher.register(buildPunishLiteral(primary, permission, defaultType, ipScoped, requireDuration));
        if (optionalVanilla != null) {
            dispatcher.register(buildPunishLiteral(optionalVanilla, permission, defaultType, ipScoped, requireDuration));
        }
    }

    private static void registerPair(
            CommandDispatcher<CommandSourceStack> dispatcher,
            String a,
            String b,
            String permission,
            PunishmentType defaultType,
            boolean ipScoped,
            boolean requireDuration
    ) {
        dispatcher.register(buildPunishLiteral(a, permission, defaultType, ipScoped, requireDuration));
        dispatcher.register(buildPunishLiteral(b, permission, defaultType, ipScoped, requireDuration));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildPunishLiteral(
            String literal,
            String permission,
            PunishmentType defaultType,
            boolean ipScoped,
            boolean requireDuration
    ) {
        return Commands.literal(literal)
                .requires(EssentialsPermissions.require(permission))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> suggestPunishArgs(ctx.getSource(), builder, requireDuration))
                        .executes(ctx -> executePunish(
                                ctx.getSource(),
                                StringArgumentType.getString(ctx, "args"),
                                defaultType,
                                ipScoped,
                                requireDuration
                        )));
    }

    private static void registerUnban(CommandDispatcher<CommandSourceStack> dispatcher, String literal) {
        dispatcher.register(Commands.literal(literal)
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_UNBAN))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> suggestUnbanArgs(ctx.getSource(), builder))
                        .executes(ctx -> executeUnban(ctx.getSource(), StringArgumentType.getString(ctx, "args")))));
    }

    private static void registerUnbanIp(CommandDispatcher<CommandSourceStack> dispatcher, String literal) {
        dispatcher.register(Commands.literal(literal)
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_UNBANIP))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .executes(ctx -> executeUnbanIp(ctx.getSource(), StringArgumentType.getString(ctx, "args")))));
    }

    private static void registerUnmute(CommandDispatcher<CommandSourceStack> dispatcher, String literal) {
        dispatcher.register(Commands.literal(literal)
                .requires(source -> EssentialsPermissions.has(source, EssentialsPermissions.CMD_UNMUTE)
                        || EssentialsPermissions.has(source, EssentialsPermissions.UNMUTE_OWN))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> suggestPunishArgs(ctx.getSource(), builder, false))
                        .executes(ctx -> executeUnmute(ctx.getSource(), StringArgumentType.getString(ctx, "args")))));
    }

    private static void registerUnmuteIp(CommandDispatcher<CommandSourceStack> dispatcher, String literal) {
        dispatcher.register(Commands.literal(literal)
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_UNMUTEIP))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .executes(ctx -> executeUnmuteIp(ctx.getSource(), StringArgumentType.getString(ctx, "args")))));
    }

    private static void registerUnwarn(CommandDispatcher<CommandSourceStack> dispatcher, String literal) {
        dispatcher.register(Commands.literal(literal)
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_UNWARN))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> suggestPunishArgs(ctx.getSource(), builder, false))
                        .executes(ctx -> executeUnwarn(ctx.getSource(), StringArgumentType.getString(ctx, "args")))));
    }

    private static void registerKick(CommandDispatcher<CommandSourceStack> dispatcher, String literal) {
        dispatcher.register(Commands.literal(literal)
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_KICK))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> suggestPunishArgs(ctx.getSource(), builder, false))
                        .executes(ctx -> executeKick(ctx.getSource(), StringArgumentType.getString(ctx, "args")))));
    }

    private static void registerKickAll(CommandDispatcher<CommandSourceStack> dispatcher, String literal) {
        dispatcher.register(Commands.literal(literal)
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_KICKALL))
                .executes(ctx -> executeKickAll(ctx.getSource(), ""))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .executes(ctx -> executeKickAll(ctx.getSource(), StringArgumentType.getString(ctx, "args")))));
    }

    private static int executePunish(
            CommandSourceStack source,
            String rawArgs,
            PunishmentType defaultType,
            boolean ipScoped,
            boolean requireDuration
    ) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        MinecraftServer server = source.getServer();
        ServerPlayer actor = source.getEntity() instanceof ServerPlayer sp ? sp : null;
        UUID actorUuid = actor != null ? actor.getUUID() : null;
        String actorName = actor != null ? actor.getGameProfile().getName() : "Console";

        PunishmentFlagParser.ParsedArgs flags = PunishmentFlagParser.parse(rawArgs);
        if (flags.override() && actor != null && !EssentialsPermissions.hasBypass(actor, EssentialsPermissions.MOD_OVERRIDE)) {
            CommandHelper.sendError(source, "&cYou lack permission to use --override.");
            return 0;
        }
        List<String> tokens = flags.remainingTokens();
        if (tokens.isEmpty()) {
            CommandHelper.sendError(source, "&cUsage: specify a target player or IP address.");
            return 0;
        }

        String rawTarget = tokens.get(0);
        String resolvedIp = null;
        GameProfile profile = null;
        ServerPlayer onlineTarget = PlayerUtil.resolveOnline(server, rawTarget).orElse(null);

        if (ipScoped && IpMatcher.isValidIpOrWildcard(rawTarget)) {
            resolvedIp = IpMatcher.normalize(rawTarget);
            profile = new GameProfile(null, resolvedIp);
        } else {
            Optional<GameProfile> profileOpt = resolveProfile(server, rawTarget);
            if (profileOpt.isEmpty() && !ipScoped) {
                CommandHelper.sendError(source, "&cPlayer '" + rawTarget + "' has never joined this server.");
                return 0;
            }
            if (profileOpt.isEmpty()) {
                CommandHelper.sendError(source, "&cInvalid IP/wildcard or unknown player '" + rawTarget + "'.");
                return 0;
            }
            profile = profileOpt.get();
            if (onlineTarget == null) {
                onlineTarget = server.getPlayerList().getPlayer(profile.getId());
            }
            if (onlineTarget != null) {
                resolvedIp = onlineTarget.getIpAddress();
            } else {
                resolvedIp = EssentialsDatabase.findLastKnownIpSync(profile.getId()).orElse(null);
            }
            if (ipScoped && (resolvedIp == null || resolvedIp.isBlank())) {
                CommandHelper.sendError(source, "&cNo recorded IP address found for '" + profile.getName() + "'. Pass an IP/wildcard directly.");
                return 0;
            }
        }

        PunishmentType finalType = defaultType;
        long durationMs = 0L;
        String reason = "";
        String templateId = null;

        if (flags.hasTemplate()) {
            if (!cfg.templatesEnabled()) {
                CommandHelper.sendError(source, "&cPunishment templates are currently disabled in config/moderation.toml.");
                return 0;
            }
            ModerationPolicyEngine.TemplateLadder ladder = cfg.templates().get(flags.templateId());
            if (ladder == null) {
                CommandHelper.sendError(source, "&cUnknown punishment template '@" + flags.templateId() + "'.");
                return 0;
            }
            templateId = ladder.id();
            int prior = EssentialsDatabase.countOffensesByTemplateSync(profile.getId(), resolvedIp, templateId);
            ModerationPolicyEngine.TemplateStep step = ladder.resolveStep(prior);
            finalType = step.type();
            durationMs = step.durationMs();
            if (tokens.size() > 1) {
                reason = String.join(" ", tokens.subList(1, tokens.size())).trim();
            } else {
                reason = ladder.reason();
            }
            if (finalType.isIpScoped() && (resolvedIp == null || resolvedIp.isBlank())) {
                CommandHelper.sendError(source, "&cTemplate step requires an IP address, but none is recorded for '" + profile.getName() + "'.");
                return 0;
            }
        } else if (requireDuration) {
            if (tokens.size() < 2) {
                CommandHelper.sendError(source, "&cMissing duration. Example: 30m, 2h, 7d, 1mo, 1y, 1d12h30m.");
                return 0;
            }
            Optional<PunishmentDurationParser.ParsedDuration> durOpt = PunishmentDurationParser.parse(tokens.get(1));
            if (durOpt.isEmpty()) {
                CommandHelper.sendError(source, "&cInvalid duration '" + tokens.get(1) + "'. Use e.g. 30m, 2h, 7d, 1mo, 1y, perm.");
                return 0;
            }
            durationMs = durOpt.get().permanent() ? 0L : durOpt.get().durationMs();
            if (tokens.size() > 2) {
                reason = String.join(" ", tokens.subList(2, tokens.size())).trim();
            }
        } else if (tokens.size() > 1) {
            String second = tokens.get(1);
            Optional<PunishmentDurationParser.ParsedDuration> maybeDur = parseInlineDuration(second);
            if ((defaultType.isMute() || defaultType.isWarn()) && maybeDur.isPresent()) {
                durationMs = maybeDur.get().permanent() ? 0L : maybeDur.get().durationMs();
                if (tokens.size() > 2) {
                    reason = String.join(" ", tokens.subList(2, tokens.size())).trim();
                }
            } else {
                reason = String.join(" ", tokens.subList(1, tokens.size())).trim();
            }
        }

        if (cfg.requireReason() && reason.isBlank() && actor != null) {
            CommandHelper.sendError(source, "&cA reason or @template is required.");
            return 0;
        }

        String legacyExempt = finalType.isBan() ? EssentialsPermissions.BAN_EXEMPT
                : (finalType.isMute() ? EssentialsPermissions.MUTE_EXEMPT
                : (finalType.isKick() ? EssentialsPermissions.KICK_EXEMPT : null));
        String modExempt = finalType.isBan() ? EssentialsPermissions.MOD_EXEMPT_BAN
                : (finalType.isMute() ? EssentialsPermissions.MOD_EXEMPT_MUTE
                : (finalType.isWarn() ? EssentialsPermissions.MOD_EXEMPT_WARN : EssentialsPermissions.MOD_EXEMPT_KICK));

        if (profile.getId() != null) {
            ModerationPolicyEngine.Decision hierarchy = PunishmentService.checkHierarchy(
                    source, onlineTarget, profile.getId(), profile.getName(), legacyExempt, modExempt);
            if (!hierarchy.allowed()) {
                CommandHelper.sendError(source, "&c" + hierarchy.denyMessage());
                return 0;
            }
        }

        ModerationPolicyEngine.Decision limit = PunishmentService.checkDurationLimit(source, finalType, durationMs);
        if (!limit.allowed()) {
            CommandHelper.sendError(source, "&c" + limit.denyMessage());
            return 0;
        }

        PunishmentFlagParser.Visibility visibility = flags.resolveVisibility(cfg.silentByDefault());
        boolean allowOverride = actor == null || flags.override();
        PunishmentService.PunishmentResult result;
        long now = System.currentTimeMillis();

        if (finalType == PunishmentType.KICK) {
            if (onlineTarget == null) {
                CommandHelper.sendError(source, "&cPlayer '" + profile.getName() + "' is not online.");
                return 0;
            }
            String safeReason = reason.isBlank() ? cfg.defaultKickReason() : reason;
            long id = PunishmentService.executeKickRecord(
                    onlineTarget.getUUID(), onlineTarget.getGameProfile().getName(),
                    actorUuid, actorName, safeReason, templateId, visibility);
            onlineTarget.connection.disconnect(ColorUtils.format(PunishmentService.formatKickScreen(safeReason, actorName)));
            result = PunishmentService.PunishmentResult.success(id, PunishmentType.KICK, 0L, safeReason, null);
        } else if (finalType == PunishmentType.BAN || finalType == PunishmentType.TEMPBAN) {
            result = PunishmentService.executeBan(
                    server, profile, resolvedIp, actorUuid, actorName, reason, durationMs, templateId, visibility, allowOverride);
        } else if (finalType == PunishmentType.BANIP || finalType == PunishmentType.TEMPBANIP) {
            result = PunishmentService.executeIpBan(
                    server, resolvedIp, profile.getId(), profile.getName(), actorUuid, actorName,
                    reason, durationMs, templateId, visibility, allowOverride);
        } else if (finalType == PunishmentType.MUTE || finalType == PunishmentType.TEMPMUTE) {
            result = PunishmentService.executeMute(
                    profile.getId(), profile.getName(), resolvedIp, actorUuid, actorName,
                    reason, durationMs, templateId, visibility, allowOverride);
            if (result.ok() && cfg.notifyTargetOnMute() && onlineTarget != null) {
                String label = PunishmentService.formatDurationLabel(result.expiresAtMs(), now);
                CommandHelper.sendError(onlineTarget.createCommandSourceStack(),
                        "&cYou have been muted (" + label + "): &f" + result.reason());
            }
        } else if (finalType == PunishmentType.MUTEIP || finalType == PunishmentType.TEMPMUTEIP) {
            result = PunishmentService.executeIpMute(
                    server, resolvedIp, profile.getId(), profile.getName(), actorUuid, actorName,
                    reason, durationMs, templateId, visibility, allowOverride);
        } else {
            result = PunishmentService.executeWarn(
                    server, profile, resolvedIp, actorUuid, actorName, reason, durationMs, templateId, visibility);
        }

        if (!result.ok()) {
            CommandHelper.sendError(source, "&c" + result.errorMessage());
            return 0;
        }

        String displayTarget = (finalType.isIpScoped() && !profile.getName().equals(resolvedIp))
                ? profile.getName() + " (" + resolvedIp + ")"
                : profile.getName();
        String durationLabel = result.expiresAtMs() > 0L
                ? PunishmentDurationParser.formatDuration(Math.max(0L, result.expiresAtMs() - now))
                : "Permanent";
        Map<String, String> placeholders = buildPlaceholders(
                result.id(), displayTarget, actorName, result.reason(),
                durationLabel, result.expiresAtMs(), now, templateId, resolvedIp
        );

        String bodyTpl = selectBroadcastTemplate(cfg.broadcasts(), result.type());
        String body = ModerationPolicyEngine.render(bodyTpl, placeholders);
        String hover = ModerationPolicyEngine.render(cfg.broadcasts().hoverTooltip(), placeholders);
        PunishmentService.broadcastPunishment(server, body, hover, visibility);
        if (visibility != PunishmentFlagParser.Visibility.PUBLIC) {
            CommandHelper.sendSuccess(source, "&aExecuted " + result.type().displayName()
                    + " #" + result.id() + " on " + displayTarget + ".");
        }
        if (result.autoActionSummary() != null) {
            CommandHelper.sendSuccess(source, "&eWarning threshold triggered automatic action: &f" + result.autoActionSummary());
        }
        return 1;
    }

    private static int executeUnban(CommandSourceStack source, String rawArgs) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        MinecraftServer server = source.getServer();
        String actorName = source.getEntity() instanceof ServerPlayer sp ? sp.getGameProfile().getName() : "Console";
        PunishmentFlagParser.ParsedArgs flags = PunishmentFlagParser.parse(rawArgs);
        if (flags.remainingTokens().isEmpty()) {
            CommandHelper.sendError(source, "&cUsage: /unban <player|uuid> [reason] [-s|-S|-p]");
            return 0;
        }
        String trimmed = flags.remainingTokens().get(0);
        String reason = flags.remainingTokens().size() > 1
                ? String.join(" ", flags.remainingTokens().subList(1, flags.remainingTokens().size())).trim()
                : null;

        List<PunishmentService.UnbanTarget> dbBans = new ArrayList<>();
        for (EssentialsDatabase.PunishmentRecord rec : EssentialsDatabase.findActiveBansByNameSync(trimmed)) {
            dbBans.add(new PunishmentService.UnbanTarget(rec.targetUuid(), rec.targetName()));
        }
        List<PunishmentService.UnbanTarget> vanillaBans = server != null
                ? PunishmentService.readVanillaBanTargets(server.getPlayerList().getBans())
                : List.of();
        List<PunishmentService.UnbanTarget> knownUsers = new ArrayList<>();
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(server, trimmed);
        if (lookup.isFound()) {
            knownUsers.add(new PunishmentService.UnbanTarget(lookup.uuid(), lookup.name()));
        }
        resolveProfile(server, trimmed).ifPresent(p -> knownUsers.add(new PunishmentService.UnbanTarget(p.getId(), p.getName())));

        Optional<PunishmentService.UnbanTarget> targetOpt =
                PunishmentService.resolveUnbanTarget(trimmed, dbBans, vanillaBans, knownUsers);
        if (targetOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cPlayer '" + trimmed + "' was not found in active bans or known players.");
            return 0;
        }
        PunishmentService.UnbanTarget target = targetOpt.get();
        String displayName = (target.name() != null && !target.name().isBlank()) ? target.name() : trimmed;
        PunishmentFlagParser.Visibility visibility = flags.resolveVisibility(cfg.silentByDefault());
        boolean removed = PunishmentService.unbanPlayer(server, displayName, target.uuid(), actorName, reason, visibility);
        if (!removed) {
            CommandHelper.sendError(source, "&eNo active ban was found for " + displayName + ".");
            return 0;
        }
        String body = ModerationPolicyEngine.render(cfg.broadcasts().unban(), Map.of(
                "actor", actorName, "target", displayName, "reason", reason != null ? reason : "Unbanned"
        ));
        PunishmentService.broadcastPunishment(server, body, "", visibility);
        return 1;
    }

    private static int executeUnbanIp(CommandSourceStack source, String rawArgs) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String actorName = source.getEntity() instanceof ServerPlayer sp ? sp.getGameProfile().getName() : "Console";
        PunishmentFlagParser.ParsedArgs flags = PunishmentFlagParser.parse(rawArgs);
        if (flags.remainingTokens().isEmpty()) {
            CommandHelper.sendError(source, "&cUsage: /unbanip <ip|pattern> [reason] [-s|-S|-p]");
            return 0;
        }
        String ip = flags.remainingTokens().get(0);
        if (!IpMatcher.isValidIpOrWildcard(ip)) {
            CommandHelper.sendError(source, "&cInvalid IP address or wildcard pattern '" + ip + "'.");
            return 0;
        }
        String reason = flags.remainingTokens().size() > 1
                ? String.join(" ", flags.remainingTokens().subList(1, flags.remainingTokens().size())).trim()
                : null;
        PunishmentFlagParser.Visibility visibility = flags.resolveVisibility(cfg.silentByDefault());
        boolean removed = PunishmentService.unbanIp(source.getServer(), ip, actorName, reason, visibility);
        if (!removed) {
            CommandHelper.sendError(source, "&eNo active IP ban found for " + ip + ".");
            return 0;
        }
        String body = ModerationPolicyEngine.render(cfg.broadcasts().unbanIp(), Map.of(
                "actor", actorName, "target", ip, "reason", reason != null ? reason : "IP unbanned"
        ));
        PunishmentService.broadcastPunishment(source.getServer(), body, "", visibility);
        return 1;
    }

    public static boolean canUnmuteMute(
            boolean isConsole,
            boolean hasFullUnmute,
            boolean hasUnmuteOwn,
            UUID actorUuid,
            String actorName,
            UUID muteActorUuid,
            String muteActorName
    ) {
        if (isConsole || hasFullUnmute) {
            return true;
        }
        if (!hasUnmuteOwn) {
            return false;
        }
        if (actorUuid != null && muteActorUuid != null) {
            return actorUuid.equals(muteActorUuid);
        }
        return actorName != null && muteActorName != null && actorName.equalsIgnoreCase(muteActorName);
    }

    private static int executeUnmute(CommandSourceStack source, String rawArgs) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        ServerPlayer actor = source.getEntity() instanceof ServerPlayer sp ? sp : null;
        String actorName = actor != null ? actor.getGameProfile().getName() : "Console";
        UUID actorUuid = actor != null ? actor.getUUID() : null;
        boolean hasFullUnmute = actor == null || EssentialsPermissions.has(actor, EssentialsPermissions.CMD_UNMUTE);
        boolean hasUnmuteOwn = actor != null && EssentialsPermissions.has(actor, EssentialsPermissions.UNMUTE_OWN);
        PunishmentFlagParser.ParsedArgs flags = PunishmentFlagParser.parse(rawArgs);
        if (flags.remainingTokens().isEmpty()) {
            CommandHelper.sendError(source, "&cUsage: /unmute <player> [reason] [-s|-S|-p]");
            return 0;
        }
        String rawTarget = flags.remainingTokens().get(0);
        String reason = flags.remainingTokens().size() > 1
                ? String.join(" ", flags.remainingTokens().subList(1, flags.remainingTokens().size())).trim()
                : null;
        Optional<GameProfile> profileOpt = resolveProfile(source.getServer(), rawTarget);
        if (profileOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cPlayer '" + rawTarget + "' has never joined this server.");
            return 0;
        }
        GameProfile profile = profileOpt.get();
        if (!hasFullUnmute) {
            List<EssentialsDatabase.PunishmentRecord> activeMutes =
                    EssentialsDatabase.loadActiveMutesForTargetSync(profile.getId(), System.currentTimeMillis());
            if (activeMutes.isEmpty()) {
                CommandHelper.sendError(source, "&e" + profile.getName() + " is not currently muted.");
                return 0;
            }
            boolean ownsAll = true;
            for (EssentialsDatabase.PunishmentRecord rec : activeMutes) {
                if (!canUnmuteMute(false, false, hasUnmuteOwn, actorUuid, actorName, rec.actorUuid(), rec.actorName())) {
                    ownsAll = false;
                    break;
                }
            }
            if (!ownsAll) {
                CommandHelper.sendError(source, "&cYou can only unmute players that you muted.");
                return 0;
            }
        }
        PunishmentFlagParser.Visibility visibility = flags.resolveVisibility(cfg.silentByDefault());
        boolean removed = PunishmentService.unmutePlayer(profile.getId(), profile.getName(), actorName, reason, visibility);
        if (!removed) {
            CommandHelper.sendError(source, "&e" + profile.getName() + " is not currently muted.");
            return 0;
        }
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(profile.getId());
        if (online != null && cfg.notifyTargetOnMute()) {
            CommandHelper.sendSuccess(online.createCommandSourceStack(), "&aYou have been unmuted.");
        }
        String body = ModerationPolicyEngine.render(cfg.broadcasts().unmute(), Map.of(
                "actor", actorName, "target", profile.getName(), "reason", reason != null ? reason : "Unmuted"
        ));
        PunishmentService.broadcastPunishment(source.getServer(), body, "", visibility);
        return 1;
    }

    private static int executeUnmuteIp(CommandSourceStack source, String rawArgs) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String actorName = source.getEntity() instanceof ServerPlayer sp ? sp.getGameProfile().getName() : "Console";
        PunishmentFlagParser.ParsedArgs flags = PunishmentFlagParser.parse(rawArgs);
        if (flags.remainingTokens().isEmpty()) {
            CommandHelper.sendError(source, "&cUsage: /unmuteip <ip|pattern|player> [reason] [-s|-S|-p]");
            return 0;
        }
        String first = flags.remainingTokens().get(0);
        String ip;
        if (IpMatcher.isValidIpOrWildcard(first)) {
            ip = first;
        } else {
            Optional<GameProfile> prof = resolveProfile(source.getServer(), first);
            if (prof.isEmpty()) {
                CommandHelper.sendError(source, "&cInvalid IP/wildcard or unknown player '" + first + "'.");
                return 0;
            }
            ServerPlayer online = source.getServer().getPlayerList().getPlayer(prof.get().getId());
            ip = online != null ? online.getIpAddress() : EssentialsDatabase.findLastKnownIpSync(prof.get().getId()).orElse(null);
            if (ip == null || ip.isBlank()) {
                CommandHelper.sendError(source, "&cNo recorded IP address found for '" + prof.get().getName() + "'.");
                return 0;
            }
        }
        String reason = flags.remainingTokens().size() > 1
                ? String.join(" ", flags.remainingTokens().subList(1, flags.remainingTokens().size())).trim()
                : null;
        PunishmentFlagParser.Visibility visibility = flags.resolveVisibility(cfg.silentByDefault());
        boolean removed = PunishmentService.unmuteIp(ip, actorName, reason, visibility);
        if (!removed) {
            CommandHelper.sendError(source, "&eNo active IP mute found for " + ip + ".");
            return 0;
        }
        String body = ModerationPolicyEngine.render(cfg.broadcasts().unmuteIp(), Map.of(
                "actor", actorName, "target", ip, "reason", reason != null ? reason : "IP unmuted"
        ));
        PunishmentService.broadcastPunishment(source.getServer(), body, "", visibility);
        return 1;
    }

    private static int executeUnwarn(CommandSourceStack source, String rawArgs) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String actorName = source.getEntity() instanceof ServerPlayer sp ? sp.getGameProfile().getName() : "Console";
        PunishmentFlagParser.ParsedArgs flags = PunishmentFlagParser.parse(rawArgs);
        List<String> tokens = flags.remainingTokens();
        if (tokens.isEmpty()) {
            CommandHelper.sendError(source, "&cUsage: /unwarn <player> [id|last|all] [-s|-S|-p]");
            return 0;
        }
        String rawTarget = tokens.get(0);
        Optional<GameProfile> profileOpt = resolveProfile(source.getServer(), rawTarget);
        if (profileOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cPlayer '" + rawTarget + "' has never joined this server.");
            return 0;
        }
        GameProfile profile = profileOpt.get();
        String mode = tokens.size() > 1 ? tokens.get(1).trim().toLowerCase(Locale.ROOT) : "last";
        long now = System.currentTimeMillis();
        int removed;
        if ("all".equals(mode)) {
            removed = EssentialsDatabase.revokeAllWarningsSync(profile.getId(), actorName, "Unwarned all", now);
        } else if ("last".equals(mode)) {
            removed = EssentialsDatabase.revokeLastWarningSync(profile.getId(), actorName, "Unwarned last", now);
        } else {
            long warnId;
            try {
                warnId = Long.parseLong(mode.startsWith("#") ? mode.substring(1) : mode);
            } catch (NumberFormatException ex) {
                CommandHelper.sendError(source, "&cInvalid warning selector '" + mode + "'. Use id, last, or all.");
                return 0;
            }
            removed = EssentialsDatabase.revokeWarningByIdSync(warnId, profile.getId(), actorName, "Unwarned by ID", now);
        }
        if (removed <= 0) {
            CommandHelper.sendError(source, "&eNo matching active warnings removed for " + profile.getName() + ".");
            return 0;
        }
        PunishmentFlagParser.Visibility visibility = flags.resolveVisibility(cfg.silentByDefault());
        String body = ModerationPolicyEngine.render(cfg.broadcasts().unwarn(), Map.of(
                "actor", actorName, "target", profile.getName(), "count", String.valueOf(removed)
        ));
        PunishmentService.broadcastPunishment(source.getServer(), body, "", visibility);
        return 1;
    }

    private static int executeKick(CommandSourceStack source, String rawArgs) {
        return executePunish(source, rawArgs, PunishmentType.KICK, false, false);
    }

    private static int executeKickAll(CommandSourceStack source, String rawArgs) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        ServerPlayer actor = source.getEntity() instanceof ServerPlayer sp ? sp : null;
        UUID actorUuid = actor != null ? actor.getUUID() : null;
        String actorName = actor != null ? actor.getGameProfile().getName() : "Console";
        PunishmentFlagParser.ParsedArgs flags = PunishmentFlagParser.parse(rawArgs);
        String reason = flags.joinedReason().isBlank() ? cfg.defaultKickReason() : flags.joinedReason();
        PunishmentFlagParser.Visibility visibility = flags.resolveVisibility(cfg.silentByDefault());

        int kicked = 0;
        for (ServerPlayer target : new ArrayList<>(source.getServer().getPlayerList().getPlayers())) {
            if (actor != null && target.getUUID().equals(actor.getUUID())) {
                continue;
            }
            boolean exempt = EssentialsPermissions.hasBypass(target, EssentialsPermissions.MOD_EXEMPT)
                    || EssentialsPermissions.hasBypass(target, EssentialsPermissions.MOD_EXEMPT_KICK)
                    || EssentialsPermissions.hasBypass(target, EssentialsPermissions.KICK_EXEMPT);
            if (exempt) {
                continue;
            }
            PunishmentService.executeKickRecord(
                    target.getUUID(), target.getGameProfile().getName(), actorUuid, actorName, reason, null, visibility);
            target.connection.disconnect(ColorUtils.format(PunishmentService.formatKickScreen(reason, actorName)));
            kicked++;
        }
        String body = ModerationPolicyEngine.render(cfg.broadcasts().kickAll(), Map.of(
                "actor", actorName, "count", String.valueOf(kicked), "reason", reason
        ));
        PunishmentService.broadcastPunishment(source.getServer(), body, "", visibility);
        return 1;
    }

    private static Optional<PunishmentDurationParser.ParsedDuration> parseInlineDuration(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String lower = token.trim().toLowerCase(Locale.ROOT);
        if ("0".equals(lower)) {
            return Optional.empty();
        }
        return PunishmentDurationParser.parse(lower);
    }

    private static Map<String, String> buildPlaceholders(
            long id,
            String target,
            String actor,
            String reason,
            String duration,
            long expiresAtMs,
            long nowMs,
            String templateId,
            String ip
    ) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("id", id > 0L ? String.valueOf(id) : "-");
        map.put("target", target != null ? target : "unknown");
        map.put("actor", actor != null ? actor : "Console");
        map.put("reason", reason != null ? reason : "");
        map.put("duration", duration != null ? duration : "Permanent");
        map.put("remaining", PunishmentDurationParser.formatRemaining(expiresAtMs, nowMs));
        map.put("expires", ModerationPolicyEngine.formatExpiryTimestamp(expiresAtMs));
        map.put("server", ModerationConfig.get().serverName());
        map.put("template", (templateId != null && !templateId.isBlank()) ? "@" + templateId : "none");
        map.put("ip", ip != null ? ip : "");
        return map;
    }

    private static String selectBroadcastTemplate(ModerationConfig.BroadcastTemplates b, PunishmentType type) {
        return switch (type) {
            case BAN -> b.ban();
            case TEMPBAN -> b.tempBan();
            case BANIP -> b.ipBan();
            case TEMPBANIP -> b.tempIpBan();
            case MUTE -> b.mute();
            case TEMPMUTE -> b.tempMute();
            case MUTEIP -> b.ipMute();
            case TEMPMUTEIP -> b.tempIpMute();
            case WARN -> b.warn();
            case TEMPWARN -> b.tempWarn();
            case KICK -> b.kick();
        };
    }

    static Optional<GameProfile> resolveProfile(MinecraftServer server, String targetName) {
        if (targetName == null || targetName.isBlank()) {
            return Optional.empty();
        }
        String trimmed = targetName.trim();
        try {
            UUID parsed = UUID.fromString(trimmed);
            if (server != null) {
                ServerPlayer online = server.getPlayerList().getPlayer(parsed);
                if (online != null) {
                    return Optional.of(online.getGameProfile());
                }
            }
            if (DatabaseManager.isAvailable()) {
                for (EssentialsDatabase.KnownUserEntry entry : EssentialsDatabase.findAllKnownUsers()) {
                    if (parsed.equals(entry.uuid())) {
                        return Optional.of(new GameProfile(entry.uuid(), entry.username()));
                    }
                }
            }
            return Optional.of(new GameProfile(parsed, trimmed));
        } catch (IllegalArgumentException ex) {
            if (server != null) {
                Optional<ServerPlayer> online = PlayerUtil.resolveOnline(server, trimmed);
                if (online.isPresent()) {
                    return Optional.of(online.get().getGameProfile());
                }
                if (server.getProfileCache() != null) {
                    Optional<GameProfile> cached = server.getProfileCache().get(trimmed);
                    if (cached.isPresent()) {
                        return cached;
                    }
                }
            }
            Optional<UUID> fromDb = EssentialsDatabase.findUserUuidByNameSync(trimmed);
            return fromDb.map(uuid -> new GameProfile(uuid, trimmed));
        }
    }

    private static CompletableFuture<Suggestions> suggestPunishArgs(
            CommandSourceStack source,
            SuggestionsBuilder builder,
            boolean suggestDuration
    ) {
        String remaining = builder.getRemaining();
        int lastSpace = remaining.lastIndexOf(' ');
        String prefix = lastSpace >= 0 ? remaining.substring(lastSpace + 1) : remaining;
        SuggestionsBuilder offset = lastSpace >= 0 ? builder.createOffset(builder.getStart() + lastSpace + 1) : builder;
        if (prefix.startsWith("@")) {
            for (String tpl : ModerationConfig.get().templates().keySet()) {
                String token = "@" + tpl;
                if (token.startsWith(prefix.toLowerCase(Locale.ROOT))) {
                    offset.suggest(token);
                }
            }
            return offset.buildFuture();
        }
        if (prefix.startsWith("-")) {
            for (String flag : FLAGS) {
                if (flag.startsWith(prefix)) {
                    offset.suggest(flag);
                }
            }
            return offset.buildFuture();
        }
        if (lastSpace < 0 && source.getServer() != null) {
            for (ServerPlayer p : source.getServer().getPlayerList().getPlayers()) {
                String name = p.getGameProfile().getName();
                if (name.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
                    offset.suggest(name);
                }
            }
        } else if (suggestDuration) {
            for (String d : List.of("15m", "1h", "6h", "1d", "7d", "30d", "perm")) {
                if (d.startsWith(prefix.toLowerCase(Locale.ROOT))) {
                    offset.suggest(d);
                }
            }
        }
        return offset.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestUnbanArgs(CommandSourceStack source, SuggestionsBuilder builder) {
        if (source.getServer() != null) {
            String lower = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (String name : source.getServer().getPlayerList().getBans().getUserList()) {
                if (name != null && name.toLowerCase(Locale.ROOT).startsWith(lower)) {
                    builder.suggest(name);
                }
            }
        }
        return builder.buildFuture();
    }
}
