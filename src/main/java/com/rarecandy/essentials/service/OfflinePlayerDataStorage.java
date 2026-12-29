package com.rarecandy.essentials.service;

import com.mojang.logging.LogUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

public final class OfflinePlayerDataStorage {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG_INVENTORY = "Inventory";
    private static final String TAG_ENDER_ITEMS = "EnderItems";
    private static final String TAG_SLOT = "Slot";

    private OfflinePlayerDataStorage() {
    }

    public static Path resolvePlayerDataPath(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) {
            return null;
        }
        return server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(uuid + ".dat");
    }

    public static boolean hasPlayerData(MinecraftServer server, UUID uuid) {
        Path path = resolvePlayerDataPath(server, uuid);
        return path != null && Files.isRegularFile(path);
    }

    public static Optional<ItemStack[]> loadInventory(Path datPath, HolderLookup.Provider registries) {
        if (datPath == null || registries == null || !Files.isRegularFile(datPath)) {
            return Optional.empty();
        }
        try {
            CompoundTag root = NbtIo.readCompressed(datPath, NbtAccounter.unlimitedHeap());
            ItemStack[] items = new ItemStack[InspectionLayout.INV_TOTAL_SLOTS];
            Arrays.fill(items, ItemStack.EMPTY);
            if (root.contains(TAG_INVENTORY, Tag.TAG_LIST)) {
                ListTag list = root.getList(TAG_INVENTORY, Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag entry = list.getCompound(i);
                    int unsignedSlot = entry.getByte(TAG_SLOT) & 255;
                    int invIndex = InspectionLayout.mapNbtSlotToInventoryIndex(unsignedSlot);
                    if (invIndex < 0 || invIndex >= items.length) {
                        continue;
                    }
                    ItemStack parsed = ItemStack.parseOptional(registries, entry);
                    items[invIndex] = parsed != null ? parsed : ItemStack.EMPTY;
                }
            }
            return Optional.of(items);
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load offline inventory from {}: {}", datPath, ex.getMessage());
            return Optional.empty();
        }
    }

    public static boolean saveInventory(Path datPath, HolderLookup.Provider registries, ItemStack[] items) {
        if (datPath == null || registries == null || items == null || !Files.isRegularFile(datPath)) {
            return false;
        }
        try {
            CompoundTag root = NbtIo.readCompressed(datPath, NbtAccounter.unlimitedHeap());
            ListTag list = new ListTag();
            int limit = Math.min(items.length, InspectionLayout.INV_TOTAL_SLOTS);
            for (int invIndex = 0; invIndex < limit; invIndex++) {
                ItemStack stack = items[invIndex];
                if (stack == null || stack.isEmpty()) {
                    continue;
                }
                int nbtSlot = InspectionLayout.mapInventoryIndexToNbtSlot(invIndex);
                if (nbtSlot < 0) {
                    continue;
                }
                CompoundTag entry = new CompoundTag();
                entry.putByte(TAG_SLOT, (byte) nbtSlot);
                list.add(stack.save(registries, entry));
            }
            root.put(TAG_INVENTORY, list);
            return writeAtomic(datPath, root);
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save offline inventory to {}: {}", datPath, ex.getMessage());
            return false;
        }
    }

    public static Optional<PlayerEnderChestContainer> loadEnderChest(Path datPath, HolderLookup.Provider registries) {
        if (datPath == null || registries == null || !Files.isRegularFile(datPath)) {
            return Optional.empty();
        }
        try {
            CompoundTag root = NbtIo.readCompressed(datPath, NbtAccounter.unlimitedHeap());
            PlayerEnderChestContainer container = new PlayerEnderChestContainer();
            if (root.contains(TAG_ENDER_ITEMS, Tag.TAG_LIST)) {
                ListTag list = root.getList(TAG_ENDER_ITEMS, Tag.TAG_COMPOUND);
                container.fromTag(list, registries);
            }
            return Optional.of(container);
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to load offline ender chest from {}: {}", datPath, ex.getMessage());
            return Optional.empty();
        }
    }

    public static boolean saveEnderChest(Path datPath, HolderLookup.Provider registries, Container container) {
        if (datPath == null || registries == null || container == null || !Files.isRegularFile(datPath)) {
            return false;
        }
        try {
            CompoundTag root = NbtIo.readCompressed(datPath, NbtAccounter.unlimitedHeap());
            PlayerEnderChestContainer ec = new PlayerEnderChestContainer();
            int limit = Math.min(ec.getContainerSize(), container.getContainerSize());
            for (int i = 0; i < limit; i++) {
                ItemStack stack = container.getItem(i);
                ec.setItem(i, stack != null ? stack.copy() : ItemStack.EMPTY);
            }
            root.put(TAG_ENDER_ITEMS, ec.createTag(registries));
            return writeAtomic(datPath, root);
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("[RareCandyEssentials] Failed to save offline ender chest to {}: {}", datPath, ex.getMessage());
            return false;
        }
    }

    private static boolean writeAtomic(Path targetPath, CompoundTag root) throws IOException {
        Path tempPath = targetPath.resolveSibling(targetPath.getFileName().toString() + ".rce.tmp");
        try {
            NbtIo.writeCompressed(root, tempPath);
            try {
                Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException ex) {
            try {
                Files.deleteIfExists(tempPath);
            } catch (IOException cleanupEx) {
                LOGGER.warn("[RareCandyEssentials] Failed to clean temp playerdata file {}: {}", tempPath, cleanupEx.getMessage());
            }
            throw ex;
        }
    }
}
