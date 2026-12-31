package com.rarecandy.essentials.command;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.rarecandy.rarecandyapi.command.CommandFeedback;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.function.Supplier;

public final class CommandHelper {

    private CommandHelper() {
    }

    public static Optional<ServerPlayer> requirePlayerOrSendError(CommandSourceStack source, String message) {
        if (source != null && source.getEntity() instanceof ServerPlayer player) {
            return Optional.of(player);
        }
        if (source != null && message != null) {
            sendError(source, message);
        }
        return Optional.empty();
    }

    public static void sendSuccess(CommandSourceStack source, String message) {
        if (source == null || message == null) {
            return;
        }
        ServerPlayer player = source.getEntity() instanceof ServerPlayer sp ? sp : null;
        CommandFeedback.info(source, ColorUtils.format(message, player));
    }

    public static void sendError(CommandSourceStack source, String message) {
        if (source == null || message == null) {
            return;
        }
        ServerPlayer player = source.getEntity() instanceof ServerPlayer sp ? sp : null;
        source.sendFailure(ColorUtils.format(message, player));
    }

    public static SuggestionProvider<CommandSourceStack> suggest(Collection<String> values) {
        Collection<String> safe = values != null ? values : Collections.emptyList();
        return (context, builder) -> SharedSuggestionProvider.suggest(safe, builder);
    }

    public static SuggestionProvider<CommandSourceStack> suggest(Supplier<? extends Collection<String>> supplier) {
        return (context, builder) -> {
            Collection<String> values = supplier != null ? supplier.get() : null;
            return SharedSuggestionProvider.suggest(values != null ? values : Collections.emptyList(), builder);
        };
    }

    public static SuggestionProvider<CommandSourceStack> suggestOnlinePlayers() {
        return (context, builder) -> SharedSuggestionProvider.suggest(context.getSource().getOnlinePlayerNames(), builder);
    }

    public static SuggestionProvider<CommandSourceStack> suggestItems() {
        return (context, builder) -> SharedSuggestionProvider.suggest(
                BuiltInRegistries.ITEM.keySet().stream().map(ResourceLocation::toString),
                builder
        );
    }
}
