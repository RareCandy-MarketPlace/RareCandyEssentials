package com.rarecandy.essentials.listener;

import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.kits.KitDefinition;
import com.rarecandy.essentials.service.KitService;
import com.rarecandy.essentials.ui.KitEditorGui;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.ServerChatEvent;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class KitListener {

    private static final ConcurrentHashMap<UUID, Boolean> CREATE_PROMPTS = new ConcurrentHashMap<>();

    public static void requestCreateKitPrompt(UUID adminUuid) {
        if (adminUuid != null) {
            CREATE_PROMPTS.put(adminUuid, Boolean.TRUE);
        }
    }

    public static void clearPrompt(UUID adminUuid) {
        if (adminUuid != null) {
            CREATE_PROMPTS.remove(adminUuid);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onCreateKitChatPrompt(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player == null || CREATE_PROMPTS.remove(player.getUUID()) == null) {
            return;
        }
        event.setCanceled(true);
        String raw = event.getRawText() != null ? event.getRawText().trim() : "";
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        if (raw.isEmpty() || "cancel".equalsIgnoreCase(raw)) {
            CommandHelper.sendSuccess(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&eKit creation cancelled."));
            Scheduler.sync(() -> KitEditorGui.openManager(player));
            return;
        }
        String id = KitService.normalizeName(raw);
        if (!KitService.isValidName(id)) {
            CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cKit ID must be 1-32 alphanumeric, underscore, or hyphen characters."));
            Scheduler.sync(() -> KitEditorGui.openManager(player));
            return;
        }
        if (KitService.getDefinition(id).isPresent()) {
            CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cKit '" + id + "' already exists. Opening editor."));
            Optional<KitDefinition> existing = KitService.getDefinition(id);
            Scheduler.sync(() -> existing.ifPresent(kit -> KitEditorGui.open(player, kit)));
            return;
        }
        Scheduler.sync(() -> {
            int count = KitService.createOrUpdateKitFromInventory(player, id, "starter", 0L, false);
            if (count < 0) {
                CommandHelper.sendError(player.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&cFailed creating kit '" + id + "'."));
                return;
            }
            CommandHelper.sendSuccess(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&aCreated kit '&f" + id + "&a' with &f" + count + " &aitem(s). Opening editor..."));
            KitService.getDefinition(id).ifPresent(created -> KitEditorGui.open(player, created));
        });
    }
}
