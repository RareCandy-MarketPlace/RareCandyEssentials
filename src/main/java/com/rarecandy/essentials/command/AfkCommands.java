package com.rarecandy.essentials.command;

import com.mojang.brigadier.context.CommandContext;

import com.rarecandy.essentials.chat.TablistService;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.AfkService;
import com.rarecandy.rarecandyapi.libs.admiral.annotations.Command;
import com.rarecandy.rarecandyapi.libs.admiral.arguments.GreedyString;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

@Command("afk")
public final class AfkCommands {

    public AfkCommands() {
    }

    @Command
    public void toggle(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        executeToggleAfk(source, null);
    }

    @Command
    public void toggleWithReason(CommandContext<CommandSourceStack> ctx, GreedyString reason) {
        CommandSourceStack source = ctx.getSource();
        executeToggleAfk(source, reason != null ? reason.get() : null);
    }

    private static int executeToggleAfk(CommandSourceStack source, String reason) {
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        if (!EssentialsPermissions.has(source, EssentialsPermissions.CMD_AFK)) {
            CommandHelper.sendError(source, LocaleConfig.withPrefix(locale, "&cYou do not have permission."));
            return 0;
        }
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, LocaleConfig.withPrefix(locale, locale.playerOnly()));
        if (playerOpt.isEmpty()) {
            return 0;
        }
        ServerPlayer player = playerOpt.get();
        boolean currentlyAfk = AfkService.isAfk(player.getUUID());
        boolean nextAfk = !currentlyAfk || (reason != null && !reason.isBlank());
        AfkService.setAfk(player.getUUID(), nextAfk, nextAfk ? reason : null, System.currentTimeMillis());
        if (nextAfk) {
            AfkService.broadcastAfkEnter(player, reason);
        } else {
            AfkService.broadcastAfkExit(player);
        }
        TablistService.refreshPlayer(player);
        return 1;
    }
}
