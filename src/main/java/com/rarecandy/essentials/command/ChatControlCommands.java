package com.rarecandy.essentials.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.rarecandy.essentials.config.ModerationConfig;
import com.rarecandy.essentials.moderation.ModerationPolicyEngine;
import com.rarecandy.essentials.moderation.PunishmentFlagParser;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;

import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;

public final class ChatControlCommands {

    private static final int CLEAR_CHAT_LINES = 100;

    private ChatControlCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("lockdown")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_LOCKDOWN))
                .executes(ctx -> executeLockdown(ctx.getSource(), null))
                .then(Commands.literal("end")
                        .executes(ctx -> executeLockdownEnd(ctx.getSource())))
                .then(Commands.argument("reason", StringArgumentType.greedyString())
                        .executes(ctx -> executeLockdown(ctx.getSource(), StringArgumentType.getString(ctx, "reason")))));

        dispatcher.register(Commands.literal("clearchat")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_CLEARCHAT))
                .executes(ctx -> executeClearChat(ctx.getSource(), ""))
                .then(Commands.argument("flags", StringArgumentType.greedyString())
                        .executes(ctx -> executeClearChat(ctx.getSource(), StringArgumentType.getString(ctx, "flags")))));

        dispatcher.register(Commands.literal("mutechat")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_MUTECHAT))
                .executes(ctx -> executeMuteChat(ctx.getSource(), null))
                .then(Commands.argument("reason", StringArgumentType.greedyString())
                        .executes(ctx -> executeMuteChat(ctx.getSource(), StringArgumentType.getString(ctx, "reason")))));

        dispatcher.register(Commands.literal("togglechat")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_TOGGLECHAT))
                .executes(ctx -> executeToggleChat(ctx.getSource())));
    }

    private static int executeLockdown(CommandSourceStack source, String reason) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String actorName = source.getEntity() instanceof ServerPlayer sp ? sp.getGameProfile().getName() : "Console";
        String safeReason = (reason == null || reason.isBlank()) ? cfg.lockdownReason() : reason.trim();
        PunishmentService.setLockdown(true, safeReason, FMLPaths.CONFIGDIR.get());

        String body = ModerationPolicyEngine.render(cfg.broadcasts().lockdownOn(), Map.of(
                "actor", actorName, "reason", safeReason
        ));
        PunishmentService.broadcastPunishment(source.getServer(), body, "", PunishmentFlagParser.Visibility.PUBLIC);

        if (cfg.lockdownKickOnEnable() && source.getServer() != null) {
            Component kickMsg = ColorUtils.format(PunishmentService.formatLockdownScreen(safeReason));
            for (ServerPlayer player : new ArrayList<>(source.getServer().getPlayerList().getPlayers())) {
                if (!EssentialsPermissions.hasBypass(player, EssentialsPermissions.MOD_LOCKDOWN_BYPASS)) {
                    player.connection.disconnect(kickMsg);
                }
            }
        }
        return 1;
    }

    private static int executeLockdownEnd(CommandSourceStack source) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String actorName = source.getEntity() instanceof ServerPlayer sp ? sp.getGameProfile().getName() : "Console";
        PunishmentService.setLockdown(false, cfg.lockdownReason(), FMLPaths.CONFIGDIR.get());
        String body = ModerationPolicyEngine.render(cfg.broadcasts().lockdownOff(), Map.of("actor", actorName));
        PunishmentService.broadcastPunishment(source.getServer(), body, "", PunishmentFlagParser.Visibility.PUBLIC);
        return 1;
    }

    private static int executeClearChat(CommandSourceStack source, String rawFlags) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String actorName = source.getEntity() instanceof ServerPlayer sp ? sp.getGameProfile().getName() : "Console";
        PunishmentFlagParser.ParsedArgs flags = PunishmentFlagParser.parse(rawFlags);
        MinecraftServer server = source.getServer();
        if (server != null) {
            Component blank = Component.literal(" ");
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (EssentialsPermissions.hasBypass(player, EssentialsPermissions.MOD_CLEARCHAT_BYPASS)) {
                    continue;
                }
                for (int i = 0; i < CLEAR_CHAT_LINES; i++) {
                    MessageUtil.send(player, blank);
                }
            }
        }
        String body = ModerationPolicyEngine.render(cfg.broadcasts().clearChat(), Map.of("actor", actorName));
        PunishmentFlagParser.Visibility visibility = flags.resolveVisibility(false);
        PunishmentService.broadcastPunishment(server, body, "", visibility);
        if (visibility != PunishmentFlagParser.Visibility.PUBLIC) {
            CommandHelper.sendSuccess(source, "&aChat cleared silently.");
        }
        return 1;
    }

    private static int executeMuteChat(CommandSourceStack source, String reason) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String actorName = source.getEntity() instanceof ServerPlayer sp ? sp.getGameProfile().getName() : "Console";
        boolean nextMuted = !PunishmentService.isChatMuted() || (reason != null && !reason.isBlank());
        String safeReason = (reason == null || reason.isBlank()) ? "Chat is temporarily muted." : reason.trim();
        PunishmentService.setChatMuted(nextMuted, safeReason);

        String tpl = nextMuted ? cfg.broadcasts().muteChatOn() : cfg.broadcasts().muteChatOff();
        String body = ModerationPolicyEngine.render(tpl, Map.of("actor", actorName, "reason", safeReason));
        PunishmentService.broadcastPunishment(source.getServer(), body, "", PunishmentFlagParser.Visibility.PUBLIC);
        return 1;
    }

    private static int executeToggleChat(CommandSourceStack source) {
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, "&cOnly players can use /togglechat.");
        if (playerOpt.isEmpty()) {
            return 0;
        }
        boolean hidden = PunishmentService.toggleChatHidden(playerOpt.get().getUUID());
        CommandHelper.sendSuccess(source, hidden
                ? "&ePublic chat is now &chidden&e. Staff and system messages remain visible."
                : "&ePublic chat is now &avisible&e.");
        return 1;
    }
}
