package com.rarecandy.essentials.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.VanishService;
import com.rarecandy.essentials.command.CommandHelper;
import com.rarecandy.rarecandyapi.player.PlayerUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class VanishCommands {

    private VanishCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(buildTree("vanish"));
        dispatcher.register(buildTree("v"));
        dispatcher.register(Commands.literal("vlist")
                .requires(source -> EssentialsPermissions.has(source, EssentialsPermissions.CMD_VANISH_LIST)
                        || EssentialsPermissions.has(source, EssentialsPermissions.VANISH_SEE))
                .executes(ctx -> executeList(ctx.getSource())));
        dispatcher.register(Commands.literal("vi")
                .requires(source -> EssentialsPermissions.has(source, EssentialsPermissions.CMD_VANISH_INTERACT)
                        || EssentialsPermissions.has(source, EssentialsPermissions.VANISH_INTERACT))
                .executes(ctx -> executeInteract(ctx.getSource())));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildTree(String literal) {
        return Commands.literal(literal)
                .requires(source -> EssentialsPermissions.has(source, EssentialsPermissions.CMD_VANISH)
                        || EssentialsPermissions.has(source, EssentialsPermissions.CMD_VANISH_LIST)
                        || EssentialsPermissions.has(source, EssentialsPermissions.CMD_VANISH_INTERACT))
                .executes(ctx -> executeSelf(ctx.getSource(), null))
                .then(Commands.literal("on")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_VANISH))
                        .executes(ctx -> executeSelf(ctx.getSource(), true)))
                .then(Commands.literal("off")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_VANISH))
                        .executes(ctx -> executeSelf(ctx.getSource(), false)))
                .then(Commands.literal("list")
                        .requires(source -> EssentialsPermissions.has(source, EssentialsPermissions.CMD_VANISH_LIST)
                                || EssentialsPermissions.has(source, EssentialsPermissions.VANISH_SEE))
                        .executes(ctx -> executeList(ctx.getSource())))
                .then(Commands.literal("interact")
                        .requires(source -> EssentialsPermissions.has(source, EssentialsPermissions.CMD_VANISH_INTERACT)
                                || EssentialsPermissions.has(source, EssentialsPermissions.VANISH_INTERACT))
                        .executes(ctx -> executeInteract(ctx.getSource())))
                .then(Commands.argument("player", StringArgumentType.word())
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_VANISH_OTHERS))
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> executeOther(ctx.getSource(), StringArgumentType.getString(ctx, "player"), null))
                        .then(Commands.literal("on")
                                .executes(ctx -> executeOther(ctx.getSource(), StringArgumentType.getString(ctx, "player"), true)))
                        .then(Commands.literal("off")
                                .executes(ctx -> executeOther(ctx.getSource(), StringArgumentType.getString(ctx, "player"), false))));
    }

    private static int executeSelf(CommandSourceStack source, Boolean forcedState) {
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        if (!EssentialsPermissions.has(source, EssentialsPermissions.CMD_VANISH)) {
            CommandHelper.sendError(source, LocaleConfig.withPrefix(locale, "&cYou do not have permission."));
            return 0;
        }
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, LocaleConfig.withPrefix(locale, locale.playerOnly()));
        if (playerOpt.isEmpty()) {
            return 0;
        }
        ServerPlayer player = playerOpt.get();
        boolean next = forcedState != null ? forcedState : !VanishService.isVanished(player.getUUID());
        VanishService.setVanished(player, next, true);
        CommandHelper.sendSuccess(source, LocaleConfig.withPrefix(locale, next ? locale.vanishEnabled() : locale.vanishDisabled()));
        return 1;
    }

    private static int executeOther(CommandSourceStack source, String targetName, Boolean forcedState) {
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        Optional<ServerPlayer> targetOpt = PlayerUtil.resolveOnline(source.getServer(), targetName);
        if (targetOpt.isEmpty()) {
            CommandHelper.sendError(source, LocaleConfig.withPrefix(locale,
                    LocaleConfig.render(locale.unknownPlayer(), Map.of("player", targetName))));
            return 0;
        }
        ServerPlayer target = targetOpt.get();
        boolean next = forcedState != null ? forcedState : !VanishService.isVanished(target.getUUID());
        VanishService.setVanished(target, next, true);
        String msg = LocaleConfig.render(next ? locale.vanishEnabledOther() : locale.vanishDisabledOther(),
                Map.of("player", target.getGameProfile().getName()));
        CommandHelper.sendSuccess(source, LocaleConfig.withPrefix(locale, msg));
        CommandHelper.sendSuccess(target.createCommandSourceStack(),
                LocaleConfig.withPrefix(locale, next ? locale.vanishEnabled() : locale.vanishDisabled()));
        return 1;
    }

    private static int executeList(CommandSourceStack source) {
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        ServerPlayer viewer = source.getEntity() instanceof ServerPlayer sp ? sp : null;
        List<String> names = VanishService.listVanishedNames(source.getServer(), viewer);
        if (names.isEmpty()) {
            CommandHelper.sendSuccess(source, LocaleConfig.withPrefix(locale, "&7No vanished players visible to you."));
            return 1;
        }
        CommandHelper.sendSuccess(source, LocaleConfig.withPrefix(locale,
                "&7Vanished (" + names.size() + "): &f" + String.join(", ", names)));
        return 1;
    }

    private static int executeInteract(CommandSourceStack source) {
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, LocaleConfig.withPrefix(locale, locale.playerOnly()));
        if (playerOpt.isEmpty()) {
            return 0;
        }
        ServerPlayer player = playerOpt.get();
        if (!VanishService.isVanished(player.getUUID())) {
            CommandHelper.sendError(source, LocaleConfig.withPrefix(locale, "&cYou are not currently vanished."));
            return 0;
        }
        boolean allowed = VanishService.toggleInteract(player.getUUID());
        CommandHelper.sendSuccess(source, LocaleConfig.withPrefix(locale,
                allowed
                        ? "&aVanish interact enabled. You can now edit blocks and containers while vanished."
                        : "&eVanish interact disabled. Back to silent read-only mode."));
        return 1;
    }
}
