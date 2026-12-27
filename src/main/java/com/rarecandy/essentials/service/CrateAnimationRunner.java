package com.rarecandy.essentials.service;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.crates.CrateAnimationState;
import com.rarecandy.essentials.crates.CrateAnimationType;
import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.rarecandyapi.gui.GuiItem;
import com.rarecandy.rarecandyapi.gui.RareCandyGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

public final class CrateAnimationRunner {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Random RNG = new Random();
    private static final Item[] GLASS_CYCLE = {
            Items.RED_STAINED_GLASS_PANE,
            Items.ORANGE_STAINED_GLASS_PANE,
            Items.YELLOW_STAINED_GLASS_PANE,
            Items.LIME_STAINED_GLASS_PANE,
            Items.CYAN_STAINED_GLASS_PANE,
            Items.LIGHT_BLUE_STAINED_GLASS_PANE,
            Items.PURPLE_STAINED_GLASS_PANE,
            Items.MAGENTA_STAINED_GLASS_PANE
    };

    private CrateAnimationRunner() {
    }

    public static void start(ServerPlayer player, CrateService.ActiveSpinSession session) {
        CrateAnimationType type = session.state().type();
        if (type == CrateAnimationType.QUICK) {
            spawnQuickWorldDisplays(player, session);
            return;
        }
        int rows = type == CrateAnimationType.WHEEL ? 6 : 3;
        RareCandyGui gui = RareCandyGui.of(rows, session.crate().displayName());
        gui.setClickCooldownMillis(0L);
        gui.onClose(closedPlayer -> CrateService.completeAndDeliverSession(closedPlayer.getUUID()));
        session.setGui(gui);
        renderFrame(player, session, gui);
        gui.open(player);
    }

    public static void tickAll(MinecraftServer server) {
        if (server == null || CrateService.getActiveSessions().isEmpty()) {
            return;
        }
        List<UUID> uuids = new ArrayList<>(CrateService.getActiveSessions().keySet());
        for (UUID uuid : uuids) {
            CrateService.ActiveSpinSession session = CrateService.getActiveSessions().get(uuid);
            if (session == null) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player == null || player.hasDisconnected()) {
                CrateService.completeAndDeliverSession(uuid);
                continue;
            }

            CrateAnimationState state = session.state();
            boolean changed = state.advanceTick();

            if (state.type() == CrateAnimationType.QUICK) {
                updateQuickWorldDisplays(player, session);
                if (state.isFinished()) {
                    CrateService.completeAndDeliverSession(uuid);
                }
                continue;
            }

            RareCandyGui gui = session.gui();
            if (gui == null) {
                CrateService.completeAndDeliverSession(uuid);
                continue;
            }

            if (changed) {
                renderFrame(player, session, gui);
                if (state.type() != CrateAnimationType.COSMIC) {
                    CrateService.playSound(player, session.crate().spinSound(), 0.45f, 1.0f + Math.min(0.8f, state.stepCount() * 0.02f));
                }
                if (state.isFinished()) {
                    UUID finalUuid = uuid;
                    Scheduler.syncDelayed(() -> CrateService.completeAndDeliverSession(finalUuid), 25L);
                }
            }
        }
    }

    private static void renderFrame(ServerPlayer player, CrateService.ActiveSpinSession session, RareCandyGui gui) {
        CrateAnimationState state = session.state();
        switch (state.type()) {
            case CSGO -> renderCsgo(player, session, gui);
            case ROULETTE -> renderRoulette(player, session, gui);
            case WHEEL -> renderWheel(player, session, gui);
            case WONDER -> renderWonder(player, session, gui);
            case COSMIC -> renderCosmic(player, session, gui);
            default -> {
            }
        }
        gui.refresh(player);
    }

    private static void renderCsgo(ServerPlayer player, CrateService.ActiveSpinSession session, RareCandyGui gui) {
        CrateAnimationState state = session.state();
        int colorIdx = state.stepCount();
        for (int s = 0; s < 9; s++) {
            gui.setItem(s, pane(GLASS_CYCLE[(colorIdx + s) % GLASS_CYCLE.length]));
            gui.setItem(18 + s, pane(GLASS_CYCLE[(colorIdx + s) % GLASS_CYCLE.length]));
        }
        gui.setItem(4, GuiItem.of(ItemBuilder.of(Items.HOPPER).name("&e&lWINNER").build()));
        gui.setItem(22, GuiItem.of(ItemBuilder.of(Items.COMPASS).name("&e&lWINNER").build()));

        for (int i = 0; i < 9; i++) {
            CrateReward reward = state.getCsgoItemAtDisplayIndex(i);
            boolean center = (i == 4);
            gui.setItem(9 + i, rewardIcon(player, reward, center && state.isFinished()));
        }
    }

    private static void renderRoulette(ServerPlayer player, CrateService.ActiveSpinSession session, RareCandyGui gui) {
        CrateAnimationState state = session.state();
        List<CrateReward> pool = session.crate().rewards();
        int step = state.stepCount();
        for (int s = 0; s < 27; s++) {
            if (s == CrateAnimationState.CSGO_WINNER_SLOT) {
                CrateReward displayed = state.isFinished() ? state.winner() : pool.get(step % pool.size());
                gui.setItem(s, rewardIcon(player, displayed, state.isFinished()));
            } else {
                Item glass = GLASS_CYCLE[(step + (s % 9)) % GLASS_CYCLE.length];
                gui.setItem(s, pane(glass));
            }
        }
        gui.setItem(4, GuiItem.of(ItemBuilder.of(Items.GOLD_INGOT).name("&e&lPRIZE").build()));
        gui.setItem(22, GuiItem.of(ItemBuilder.of(Items.GOLD_INGOT).name("&e&lPRIZE").build()));
    }

    private static void renderWheel(ServerPlayer player, CrateService.ActiveSpinSession session, RareCandyGui gui) {
        CrateAnimationState state = session.state();
        List<CrateReward> pool = session.crate().rewards();
        int step = state.stepCount();
        for (int s = 0; s < 54; s++) {
            gui.setItem(s, pane(Items.BLACK_STAINED_GLASS_PANE));
        }
        int activeSlot = state.currentWheelSlot();
        int[] ring = CrateAnimationState.WHEEL_RING_SLOTS;
        for (int i = 0; i < ring.length; i++) {
            int slot = ring[i];
            CrateReward r = (state.isFinished() && slot == activeSlot)
                    ? state.winner()
                    : pool.get((i + step) % pool.size());
            gui.setItem(slot, rewardIcon(player, r, slot == activeSlot));
        }
        CrateReward center = state.isFinished()
                ? state.winner()
                : pool.get(step % pool.size());
        gui.setItem(CrateAnimationState.WHEEL_CENTER_SLOT, rewardIcon(player, center, state.isFinished()));
        gui.setItem(13, pane(state.isFinished() ? Items.LIME_STAINED_GLASS_PANE : Items.YELLOW_STAINED_GLASS_PANE));
        gui.setItem(31, pane(state.isFinished() ? Items.LIME_STAINED_GLASS_PANE : Items.YELLOW_STAINED_GLASS_PANE));
        gui.setItem(21, pane(state.isFinished() ? Items.LIME_STAINED_GLASS_PANE : Items.YELLOW_STAINED_GLASS_PANE));
        gui.setItem(23, pane(state.isFinished() ? Items.LIME_STAINED_GLASS_PANE : Items.YELLOW_STAINED_GLASS_PANE));
    }

    private static void renderWonder(ServerPlayer player, CrateService.ActiveSpinSession session, RareCandyGui gui) {
        CrateAnimationState state = session.state();
        List<CrateReward> pool = session.crate().rewards();
        int locked = state.wonderLockedColumns();
        for (int col = 0; col < 9; col++) {
            int distFromEdge = Math.min(col, 8 - col);
            boolean isLocked = distFromEdge < locked || state.isFinished();
            Item topGlass = isLocked ? Items.WHITE_STAINED_GLASS_PANE : GLASS_CYCLE[RNG.nextInt(GLASS_CYCLE.length)];
            gui.setItem(col, pane(topGlass));
            gui.setItem(18 + col, pane(topGlass));
            if (col == 4) {
                CrateReward mid = state.isFinished() ? state.winner() : pool.get(state.stepCount() % pool.size());
                gui.setItem(CrateAnimationState.WONDER_CENTER_SLOT, rewardIcon(player, mid, state.isFinished()));
            } else {
                Item midGlass = isLocked ? Items.GRAY_STAINED_GLASS_PANE : GLASS_CYCLE[RNG.nextInt(GLASS_CYCLE.length)];
                gui.setItem(9 + col, pane(midGlass));
            }
        }
    }

    private static void renderCosmic(ServerPlayer player, CrateService.ActiveSpinSession session, RareCandyGui gui) {
        CrateAnimationState state = session.state();
        CrateAnimationState.CosmicPhase phase = state.cosmicPhase();
        List<Integer> picked = state.cosmicPickedSlots();
        List<CrateReward> pool = session.crate().rewards();

        for (int slot = 0; slot < 27; slot++) {
            int s = slot;
            boolean isPicked = picked.contains(slot);
            if (phase == CrateAnimationState.CosmicPhase.PICK_FOUR) {
                if (isPicked) {
                    gui.setItem(slot, GuiItem.of(
                            ItemBuilder.of(Items.ENDER_CHEST)
                                    .name("&dMystery Crate &7(Selected)")
                                    .lore("&7Picked " + picked.size() + "/4")
                                    .glint(true)
                                    .build()
                    ));
                } else {
                    gui.setItem(slot, GuiItem.of(
                            ItemBuilder.of(Items.CHEST)
                                    .name("&eMystery Crate #" + (slot + 1))
                                    .lore("&7Click to select (" + picked.size() + "/4).")
                                    .build(),
                            ctx -> {
                                if (state.selectCosmicSlot(s)) {
                                    CrateService.playSound(player, session.crate().spinSound(), 0.7f, 1.2f);
                                    renderCosmic(player, session, gui);
                                    gui.refresh(player);
                                }
                            }
                    ));
                }
            } else if (phase == CrateAnimationState.CosmicPhase.REVEAL_OTHERS) {
                if (isPicked) {
                    gui.setItem(slot, GuiItem.of(
                            ItemBuilder.of(Items.ENDER_CHEST)
                                    .name("&d&lYOUR PICK")
                                    .lore("&7Revealing shortly...")
                                    .glint(true)
                                    .build()
                    ));
                } else {
                    CrateReward teaser = pool.get(Math.floorMod(slot + state.stepCount(), pool.size()));
                    gui.setItem(slot, rewardIcon(player, teaser, false));
                }
            } else if (phase == CrateAnimationState.CosmicPhase.PICK_FINAL) {
                if (isPicked) {
                    gui.setItem(slot, GuiItem.of(
                            ItemBuilder.of(Items.NETHER_STAR)
                                    .name("&6&lFINAL CHOICE!")
                                    .lore("&eClick to open your prize!")
                                    .glint(true)
                                    .build(),
                            ctx -> {
                                if (state.selectCosmicSlot(s)) {
                                    renderCosmic(player, session, gui);
                                    gui.refresh(player);
                                    Scheduler.syncDelayed(() -> CrateService.completeAndDeliverSession(player.getUUID()), 20L);
                                }
                            }
                    ));
                } else {
                    gui.setItem(slot, pane(Items.BLACK_STAINED_GLASS_PANE));
                }
            } else {
                if (slot == CrateAnimationState.CSGO_WINNER_SLOT) {
                    gui.setItem(slot, rewardIcon(player, state.winner(), true));
                } else {
                    gui.setItem(slot, pane(Items.LIME_STAINED_GLASS_PANE));
                }
            }
        }
    }

    private static void spawnQuickWorldDisplays(ServerPlayer player, CrateService.ActiveSpinSession session) {
        ServerLevel level = player.serverLevel();
        BlockPos anchor = session.anchorPos();
        double x = anchor.getX() + 0.5;
        double y = anchor.getY() + session.state().quickRiseOffset();
        double z = anchor.getZ() + 0.5;
        String tagKey = CrateService.getQuickEntityTag();

        try {
            Display.ItemDisplay itemDisplay = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
            CompoundTag itemTag = new CompoundTag();
            itemTag.putString("billboard", "center");
            itemTag.putString("item_display", "ground");
            ListTag iTags = new ListTag();
            iTags.add(StringTag.valueOf(tagKey));
            itemTag.put("Tags", iTags);
            itemDisplay.load(itemTag);
            CrateReward won = session.outcome().reward();
            ItemStack iconStack = KitItemSerializer.resolveIconStack(
                    won.icon(), won.iconSnbt(), won.iconComponents(),
                    won.iconCustomModelData(), won.iconGlint(), level.registryAccess(), Items.CHEST
            );
            itemDisplay.getSlot(0).set(iconStack);
            itemDisplay.setPos(x, y, z);
            level.addFreshEntity(itemDisplay);
            session.setQuickItemEntity(itemDisplay);

            Display.TextDisplay textDisplay = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
            Component label = ColorUtils.format(session.outcome().reward().displayName());
            CompoundTag textTag = new CompoundTag();
            textTag.putString("text", Component.Serializer.toJson(label, level.registryAccess()));
            textTag.putString("billboard", "center");
            textTag.putString("alignment", "center");
            textTag.putBoolean("shadow", true);
            textTag.putInt("background", 0x55000000);
            ListTag tTags = new ListTag();
            tTags.add(StringTag.valueOf(tagKey));
            textTag.put("Tags", tTags);
            textDisplay.load(textTag);
            textDisplay.setPos(x, y + 0.55, z);
            level.addFreshEntity(textDisplay);
            session.setQuickTextEntity(textDisplay);
            CrateService.playSound(player, session.crate().spinSound(), 0.8f, 1.0f);
        } catch (Exception ex) {
            LOGGER.warn("[RareCandyEssentials] Failed spawning quick crate display entities: {}", ex.getMessage());
            CrateService.completeAndDeliverSession(player.getUUID());
        }
    }

    private static void updateQuickWorldDisplays(ServerPlayer player, CrateService.ActiveSpinSession session) {
        CrateAnimationState state = session.state();
        BlockPos anchor = session.anchorPos();
        double x = anchor.getX() + 0.5;
        double y = anchor.getY() + state.quickRiseOffset();
        double z = anchor.getZ() + 0.5;
        if (session.quickItemEntity() != null) {
            session.quickItemEntity().setPos(x, y, z);
        }
        if (session.quickTextEntity() != null) {
            session.quickTextEntity().setPos(x, y + 0.55, z);
        }
        if (state.tick() % 4 == 0) {
            double angle = state.tick() * 0.45;
            double px = x + Math.cos(angle) * 0.55;
            double pz = z + Math.sin(angle) * 0.55;
            CrateService.spawnParticleAt(player.serverLevel(), session.crate().particleType(), px, y, pz, 2, 0.05);
        }
    }

    private static GuiItem pane(Item glass) {
        return GuiItem.of(ItemBuilder.of(glass).name(" ").build());
    }

    private static GuiItem rewardIcon(ServerPlayer player, CrateReward reward, boolean glint) {
        if (reward == null) {
            return pane(Items.GRAY_STAINED_GLASS_PANE);
        }
        ItemStack base = KitItemSerializer.resolveIconStack(
                reward.icon(),
                reward.iconSnbt(),
                reward.iconComponents(),
                reward.iconCustomModelData(),
                reward.iconGlint(),
                player != null ? player.registryAccess() : null,
                Items.CHEST
        );
        List<String> lore = new ArrayList<>();
        lore.add("&7Tier: " + reward.rarity().colorCode() + reward.rarity().name());
        lore.addAll(reward.lore());
        ItemBuilder builder = ItemBuilder.of(base)
                .name(reward.displayName())
                .lore(lore);
        if (glint || reward.rarity().isEpicOrAbove() || Boolean.TRUE.equals(reward.iconGlint())) {
            builder.glint(true);
        }
        return GuiItem.of(builder.build());
    }
}
