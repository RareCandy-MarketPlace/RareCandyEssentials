package com.rarecandy.essentials.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.TextFileStore;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.FreezeService;
import com.rarecandy.essentials.service.TeleportService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.util.PlayerLookupService;
import com.rarecandy.essentials.command.CommandHelper;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.player.PlayerUtil;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class EssentialsExtraCommands {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DateTimeFormatter BACKUP_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private EssentialsExtraCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("freeze")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_FREEZE))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> setFreeze(ctx.getSource(), StringArgumentType.getString(ctx, "player"), true))));

        dispatcher.register(Commands.literal("unfreeze")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_FREEZE))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> setFreeze(ctx.getSource(), StringArgumentType.getString(ctx, "player"), false))));

        dispatcher.register(Commands.literal("potion")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_POTION))
                .then(Commands.literal("clear")
                        .executes(ctx -> clearEffects(ctx.getSource(), null))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_POTION_OTHERS))
                                .suggests(CommandHelper.suggestOnlinePlayers())
                                .executes(ctx -> clearEffects(ctx.getSource(), StringArgumentType.getString(ctx, "player")))))
                .then(Commands.argument("effect", StringArgumentType.word())
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 86400))
                                .executes(ctx -> applyPotion(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "effect"),
                                        IntegerArgumentType.getInteger(ctx, "seconds"),
                                        0,
                                        null
                                ))
                                .then(Commands.argument("amplifier", IntegerArgumentType.integer(0, 255))
                                        .executes(ctx -> applyPotion(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "effect"),
                                                IntegerArgumentType.getInteger(ctx, "seconds"),
                                                IntegerArgumentType.getInteger(ctx, "amplifier"),
                                                null
                                        ))
                                        .then(Commands.argument("player", StringArgumentType.word())
                                                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_POTION_OTHERS))
                                                .suggests(CommandHelper.suggestOnlinePlayers())
                                                .executes(ctx -> applyPotion(
                                                        ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "effect"),
                                                        IntegerArgumentType.getInteger(ctx, "seconds"),
                                                        IntegerArgumentType.getInteger(ctx, "amplifier"),
                                                        StringArgumentType.getString(ctx, "player")
                                                )))))));

        dispatcher.register(Commands.literal("customtext")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_CUSTOMTEXT))
                .executes(ctx -> listCustomTexts(ctx.getSource()))
                .then(Commands.argument("name", StringArgumentType.word())
                        .executes(ctx -> showCustomText(ctx.getSource(), StringArgumentType.getString(ctx, "name")))));

        dispatcher.register(Commands.literal("backup")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_BACKUP))
                .executes(ctx -> runBackup(ctx.getSource())));

        dispatcher.register(Commands.literal("userdata")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_USERDATA))
                .then(Commands.literal("purge")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.literal("--confirm")
                                        .executes(ctx -> purgeUserData(ctx.getSource(), StringArgumentType.getString(ctx, "player")))))));
    }

    private static int setFreeze(CommandSourceStack source, String targetName, boolean freeze) {
        Optional<ServerPlayer> targetOpt = PlayerUtil.resolveOnline(source.getServer(), targetName);
        if (targetOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' is not online.");
            return 0;
        }
        ServerPlayer target = targetOpt.get();
        if (freeze) {
            if (EssentialsPermissions.hasBypass(target, EssentialsPermissions.FREEZE_EXEMPT) && source.getEntity() instanceof ServerPlayer) {
                CommandHelper.sendError(source, "&cThat player is exempt from being frozen.");
                return 0;
            }
            FreezeService.freeze(target.getUUID(), TeleportService.captureLocation(target));
            CommandHelper.sendSuccess(source, "&aFroze &f" + target.getGameProfile().getName() + "&a.");
            MessageUtil.send(target, "&cYou have been frozen by staff. Do not log out.");
        } else {
            boolean removed = FreezeService.unfreeze(target.getUUID());
            CommandHelper.sendSuccess(source, removed
                    ? "&aUnfroze &f" + target.getGameProfile().getName() + "&a."
                    : "&e" + target.getGameProfile().getName() + " was not frozen.");
            if (removed) {
                MessageUtil.send(target, "&aYou have been unfrozen.");
            }
        }
        return 1;
    }

    private static int clearEffects(CommandSourceStack source, String targetName) {
        ServerPlayer target = resolvePotionTarget(source, targetName);
        if (target == null) {
            return 0;
        }
        target.removeAllEffects();
        CommandHelper.sendSuccess(source, "&aCleared all potion effects from &f" + target.getGameProfile().getName() + "&a.");
        return 1;
    }

    private static int applyPotion(CommandSourceStack source, String rawEffect, int seconds, int amplifier, String targetName) {
        ServerPlayer target = resolvePotionTarget(source, targetName);
        if (target == null) {
            return 0;
        }
        String normalized = rawEffect.trim().toLowerCase(Locale.ROOT);
        if (!normalized.contains(":")) {
            normalized = "minecraft:" + normalized;
        }
        ResourceLocation effectId = ResourceLocation.tryParse(normalized);
        if (effectId == null) {
            CommandHelper.sendError(source, "&cInvalid effect ID: &f" + rawEffect);
            return 0;
        }
        Optional<Holder.Reference<MobEffect>> holderOpt = BuiltInRegistries.MOB_EFFECT.getHolder(effectId);
        if (holderOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown effect: &f" + effectId);
            return 0;
        }
        target.addEffect(new MobEffectInstance(holderOpt.get(), seconds * 20, amplifier, false, true, true));
        CommandHelper.sendSuccess(source, "&aApplied &f" + effectId + " " + (amplifier + 1)
                + "&a for &f" + seconds + "s&a to &f" + target.getGameProfile().getName() + "&a.");
        return 1;
    }

    private static ServerPlayer resolvePotionTarget(CommandSourceStack source, String targetName) {
        if (targetName == null || targetName.isBlank()) {
            Optional<ServerPlayer> self = CommandHelper.requirePlayerOrSendError(source, "&cSpecify a player from console.");
            return self.orElse(null);
        }
        Optional<ServerPlayer> target = PlayerUtil.resolveOnline(source.getServer(), targetName);
        if (target.isEmpty()) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' is not online.");
            return null;
        }
        return target.get();
    }

    private static int listCustomTexts(CommandSourceStack source) {
        var names = TextFileStore.get().customPageNames();
        if (names.isEmpty()) {
            CommandHelper.sendSuccess(source, "&7No custom text files found in customtext/.");
            return 1;
        }
        CommandHelper.sendSuccess(source, "&7Custom texts: &f" + String.join(", ", names));
        return 1;
    }

    private static int showCustomText(CommandSourceStack source, String rawName) {
        String key = rawName.trim().toLowerCase(Locale.ROOT);
        if (key.contains("..") || key.contains("/") || key.contains("\\")) {
            CommandHelper.sendError(source, "&cInvalid custom text name.");
            return 0;
        }
        List<String> lines = TextFileStore.get().getCustomPage(key);
        if (lines == null || lines.isEmpty()) {
            CommandHelper.sendError(source, "&cCustom text '&f" + key + "&c' not found.");
            return 0;
        }
        String playerName = source.getTextName();
        for (String line : lines) {
            CommandHelper.sendSuccess(source, line.replace("{player}", playerName));
        }
        return 1;
    }

    private static int runBackup(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        server.saveEverything(false, true, true);
        Path baseDir = EssentialsConfig.resolveModDir(FMLPaths.CONFIGDIR.get());
        Path backupsDir = TomlConfigLoader.backupsDir(baseDir);
        String fileName = "backup-" + BACKUP_TS.format(Instant.now()) + ".zip";
        Path zipPath = backupsDir.resolve(fileName);
        CommandHelper.sendSuccess(source, "&7Saved world and started config backup: &f" + fileName + "&7...");
        Scheduler.async(() -> {
            try {
                Files.createDirectories(backupsDir);
                zipDirectory(baseDir, zipPath, backupsDir);
                Scheduler.sync(() -> CommandHelper.sendSuccess(source, "&aBackup completed: &f" + zipPath));
            } catch (IOException ex) {
                LOGGER.error("[RareCandyEssentials] Backup failed: {}", ex.getMessage(), ex);
                Scheduler.sync(() -> CommandHelper.sendError(source, "&cBackup failed: " + ex.getMessage()));
            }
        });
        return 1;
    }

    private static void zipDirectory(Path rootDir, Path zipPath, Path excludeDir) throws IOException {
        Path dumpsDir = rootDir.resolve("dumps");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath));
             Stream<Path> walk = Files.walk(rootDir)) {
            List<Path> files = walk.filter(Files::isRegularFile).toList();
            for (Path file : files) {
                if (file.startsWith(excludeDir) || file.startsWith(dumpsDir) || file.equals(zipPath)) {
                    continue;
                }
                String entryName = rootDir.relativize(file).toString().replace('\\', '/');
                zos.putNextEntry(new ZipEntry(entryName));
                Files.copy(file, zos);
                zos.closeEntry();
            }
        }
    }

    private static int purgeUserData(CommandSourceStack source, String targetName) {
        if (!DatabaseManager.isAvailable()) {
            CommandHelper.sendError(source, "&cDatabase unavailable.");
            return 0;
        }
        if (source.getServer().getPlayerList().getPlayerByName(targetName) != null) {
            CommandHelper.sendError(source, "&cPlayer must be offline before purging userdata.");
            return 0;
        }
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), targetName);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' has never joined this server.");
            return 0;
        }
        DatabaseManager.runAsyncDbTask(() -> {
            int rows = EssentialsDatabase.purgePlayerDataSync(lookup.uuid());
            Scheduler.sync(() -> CommandHelper.sendSuccess(source,
                    "&aPurged &f" + rows + "&a userdata row(s) for &f" + lookup.name()
                            + "&a (punishments and IP history preserved)."));
        });
        return 1;
    }
}
