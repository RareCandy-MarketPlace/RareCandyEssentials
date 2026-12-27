package com.rarecandy.essentials.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.rarecandy.essentials.crates.CrateAnimationType;
import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.CrateService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.ui.CrateEditorGui;
import com.rarecandy.essentials.ui.CratePreviewGui;
import com.rarecandy.essentials.ui.CratesHubGui;
import com.rarecandy.essentials.util.PlayerLookupService;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class CrateCommands {

    private static final List<String> ANIM_NAMES = Arrays.stream(CrateAnimationType.values())
            .map(Enum::name).toList();
    private static final List<String> KEY_MODES = List.of("--virtual", "--physical");

    private CrateCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(buildRoot("crate"));
        dispatcher.register(buildRoot("crates"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildRoot(String literal) {
        return Commands.literal(literal)
                .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_USE))
                .executes(ctx -> openHub(ctx.getSource()))
                .then(Commands.literal("preview")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                .executes(ctx -> previewCrate(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("open")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                .executes(ctx -> openCrateCmd(ctx.getSource(), StringArgumentType.getString(ctx, "id"), 1))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                                        .executes(ctx -> openCrateCmd(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                IntegerArgumentType.getInteger(ctx, "amount")
                                        )))))
                .then(Commands.literal("keys")
                        .executes(ctx -> showKeysSelf(ctx.getSource()))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_KEYS_OTHERS))
                                .suggests(CommandHelper.suggestOnlinePlayers())
                                .executes(ctx -> showKeysOther(ctx.getSource(), StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("claim")
                        .executes(ctx -> claimPending(ctx.getSource())))
                .then(Commands.literal("create")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_ADMIN))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> createCrate(ctx.getSource(), StringArgumentType.getString(ctx, "id"), null))
                                .then(Commands.argument("animation", StringArgumentType.word())
                                        .suggests(CommandHelper.suggest(ANIM_NAMES))
                                        .executes(ctx -> createCrate(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "animation")
                                        )))))
                .then(Commands.literal("delete")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_ADMIN))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                .executes(ctx -> {
                                    CommandHelper.sendError(ctx.getSource(),
                                            "&cConfirm deletion with &e/crate delete " + StringArgumentType.getString(ctx, "id") + " --confirm");
                                    return 0;
                                })
                                .then(Commands.literal("--confirm")
                                        .executes(ctx -> deleteCrate(ctx.getSource(), StringArgumentType.getString(ctx, "id"))))))
                .then(Commands.literal("edit")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_EDIT))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                .executes(ctx -> editCrate(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("setblock")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_ADMIN))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                .executes(ctx -> setBlock(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("removeblock")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_ADMIN))
                        .executes(ctx -> removeBlock(ctx.getSource())))
                .then(Commands.literal("addcmd")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_EDIT))
                        .then(Commands.argument("crate", StringArgumentType.word())
                                .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                .then(Commands.argument("reward_id", StringArgumentType.word())
                                        .then(Commands.argument("command", StringArgumentType.greedyString())
                                                .executes(ctx -> addCommand(
                                                        ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "crate"),
                                                        StringArgumentType.getString(ctx, "reward_id"),
                                                        StringArgumentType.getString(ctx, "command")
                                                ))))))
                .then(Commands.literal("history")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_ADMIN))
                        .executes(ctx -> showHistory(ctx.getSource(), null, 1))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(CommandHelper.suggestOnlinePlayers())
                                .executes(ctx -> showHistory(ctx.getSource(), StringArgumentType.getString(ctx, "player"), 1))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1, 100))
                                        .executes(ctx -> showHistory(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                IntegerArgumentType.getInteger(ctx, "page")
                                        )))))
                .then(Commands.literal("reload")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_ADMIN))
                        .executes(ctx -> reloadCrates(ctx.getSource())))
                .then(Commands.literal("key")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.CRATE_ADMIN))
                        .then(Commands.literal("give")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests(CommandHelper.suggestOnlinePlayers())
                                        .then(Commands.argument("crate", StringArgumentType.word())
                                                .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 6400))
                                                        .executes(ctx -> keyModify(
                                                                ctx.getSource(),
                                                                StringArgumentType.getString(ctx, "player"),
                                                                StringArgumentType.getString(ctx, "crate"),
                                                                IntegerArgumentType.getInteger(ctx, "amount"),
                                                                false, false, false
                                                        ))
                                                        .then(Commands.argument("mode", StringArgumentType.word())
                                                                .suggests(CommandHelper.suggest(KEY_MODES))
                                                                .executes(ctx -> {
                                                                    String mode = StringArgumentType.getString(ctx, "mode");
                                                                    boolean physical = "--physical".equalsIgnoreCase(mode);
                                                                    return keyModify(
                                                                            ctx.getSource(),
                                                                            StringArgumentType.getString(ctx, "player"),
                                                                            StringArgumentType.getString(ctx, "crate"),
                                                                            IntegerArgumentType.getInteger(ctx, "amount"),
                                                                            false, false, physical
                                                                    );
                                                                }))))))
                        .then(Commands.literal("giveall")
                                .then(Commands.argument("crate", StringArgumentType.word())
                                        .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 6400))
                                                .executes(ctx -> keyGiveAll(
                                                        ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "crate"),
                                                        IntegerArgumentType.getInteger(ctx, "amount"),
                                                        false
                                                ))
                                                .then(Commands.argument("mode", StringArgumentType.word())
                                                        .suggests(CommandHelper.suggest(KEY_MODES))
                                                        .executes(ctx -> keyGiveAll(
                                                                ctx.getSource(),
                                                                StringArgumentType.getString(ctx, "crate"),
                                                                IntegerArgumentType.getInteger(ctx, "amount"),
                                                                "--physical".equalsIgnoreCase(StringArgumentType.getString(ctx, "mode"))
                                                        ))))))
                        .then(Commands.literal("take")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests(CommandHelper.suggestOnlinePlayers())
                                        .then(Commands.argument("crate", StringArgumentType.word())
                                                .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 6400))
                                                        .executes(ctx -> keyModify(
                                                                ctx.getSource(),
                                                                StringArgumentType.getString(ctx, "player"),
                                                                StringArgumentType.getString(ctx, "crate"),
                                                                -IntegerArgumentType.getInteger(ctx, "amount"),
                                                                false, true, false
                                                        ))))))
                        .then(Commands.literal("set")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .suggests(CommandHelper.suggestOnlinePlayers())
                                        .then(Commands.argument("crate", StringArgumentType.word())
                                                .suggests((ctx, b) -> CommandHelper.suggest(CrateService.getCrateIds()).getSuggestions(ctx, b))
                                                .then(Commands.argument("amount", IntegerArgumentType.integer(0, 64000))
                                                        .executes(ctx -> keyModify(
                                                                ctx.getSource(),
                                                                StringArgumentType.getString(ctx, "player"),
                                                                StringArgumentType.getString(ctx, "crate"),
                                                                IntegerArgumentType.getInteger(ctx, "amount"),
                                                                true, true, false
                                                        )))))));
    }

    private static int openHub(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            CommandHelper.sendError(source, "&cOnly players can open the Crates GUI.");
            return 0;
        }
        CratesHubGui.open(player);
        return 1;
    }

    private static int previewCrate(CommandSourceStack source, String crateId) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            CommandHelper.sendError(source, "&cOnly players can preview crates.");
            return 0;
        }
        Optional<CrateDefinition> opt = CrateService.getCrate(crateId);
        if (opt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown crate: &f" + crateId);
            return 0;
        }
        CratePreviewGui.open(player, opt.get());
        return 1;
    }

    private static int openCrateCmd(CommandSourceStack source, String crateId, int amount) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            CommandHelper.sendError(source, "&cOnly players can open crates.");
            return 0;
        }
        Optional<CrateDefinition> opt = CrateService.getCrate(crateId);
        if (opt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown crate: &f" + crateId);
            return 0;
        }
        return CrateService.openCrate(player, opt.get(), amount, amount > 1, null, false) ? 1 : 0;
    }

    private static int showKeysSelf(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            CommandHelper.sendError(source, "&cConsole usage: /crate keys <player>");
            return 0;
        }
        CommandHelper.sendSuccess(source, "&6&lYour Crate Keys:");
        for (CrateDefinition crate : CrateService.getAllCrates()) {
            int virt = CrateService.getVirtualKeys(player.getUUID(), crate.id());
            int phys = CrateService.countPhysicalKeys(player, crate.id());
            CommandHelper.sendSuccess(source, "&7 - " + crate.displayName() + "&7: &a" + virt + " virtual &8| &e" + phys + " physical");
        }
        return 1;
    }

    private static int showKeysOther(CommandSourceStack source, String query) {
        PlayerLookupService.LookupResult res = PlayerLookupService.resolve(source.getServer(), query);
        if (!res.isFound()) {
            sendLookupError(source, query, res);
            return 0;
        }
        UUID uuid = res.uuid();
        String name = res.name();
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(uuid);
        if (online != null) {
            CommandHelper.sendSuccess(source, "&6&lCrate Keys for &e" + name + "&6:");
            for (CrateDefinition crate : CrateService.getAllCrates()) {
                int virt = CrateService.getVirtualKeys(uuid, crate.id());
                int phys = CrateService.countPhysicalKeys(online, crate.id());
                CommandHelper.sendSuccess(source, "&7 - " + crate.displayName() + "&7: &a" + virt + " virtual &8| &e" + phys + " physical");
            }
            return 1;
        }
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadCrateKeysForUuidSync(uuid),
                java.util.Map.<String, EssentialsDatabase.CrateKeyRow>of()
        ).thenAccept(map -> Scheduler.sync(() -> {
            CommandHelper.sendSuccess(source, "&6&lOffline Virtual Keys for &e" + name + "&6:");
            for (CrateDefinition crate : CrateService.getAllCrates()) {
                EssentialsDatabase.CrateKeyRow row = map.get(crate.id().toLowerCase(Locale.ROOT));
                int virt = row != null ? row.amount() : 0;
                CommandHelper.sendSuccess(source, "&7 - " + crate.displayName() + "&7: &a" + virt + " virtual");
            }
        }));
        return 1;
    }

    private static int claimPending(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            CommandHelper.sendError(source, "&cOnly players can claim pending crate rewards.");
            return 0;
        }
        CrateService.deliverPendingClaimsAsync(player);
        CommandHelper.sendSuccess(source, "&eChecking for pending crate rewards...");
        return 1;
    }

    private static int createCrate(CommandSourceStack source, String rawId, String animRaw) {
        CrateAnimationType anim = animRaw != null ? CrateAnimationType.fromString(animRaw) : null;
        Optional<CrateDefinition> created = CrateService.createCrate(rawId, anim);
        if (created.isEmpty()) {
            CommandHelper.sendError(source, "&cA crate named &f" + rawId + " &calready exists.");
            return 0;
        }
        CrateDefinition def = created.get();
        CommandHelper.sendSuccess(source,
                "&aCreated crate &f" + def.id() + " &7(animation=" + def.animationType().name()
                        + "). Edit with &e/crate edit " + def.id());
        return 1;
    }

    private static int deleteCrate(CommandSourceStack source, String rawId) {
        if (!CrateService.deleteCrate(rawId)) {
            CommandHelper.sendError(source, "&cUnknown crate: &f" + rawId);
            return 0;
        }
        CommandHelper.sendSuccess(source, "&eDeleted crate &f" + rawId + " &eand removed its block bindings.");
        return 1;
    }

    private static int editCrate(CommandSourceStack source, String rawId) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            CommandHelper.sendError(source, "&cOnly players can open the Crate Editor GUI.");
            return 0;
        }
        Optional<CrateDefinition> opt = CrateService.getCrate(rawId);
        if (opt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown crate: &f" + rawId);
            return 0;
        }
        CrateEditorGui.openSettings(player, opt.get());
        return 1;
    }

    private static int setBlock(CommandSourceStack source, String rawId) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            CommandHelper.sendError(source, "&cOnly players can bind crate blocks.");
            return 0;
        }
        Optional<CrateDefinition> opt = CrateService.getCrate(rawId);
        if (opt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown crate: &f" + rawId);
            return 0;
        }
        BlockPos target = raycastBlock(player);
        if (target == null) {
            CommandHelper.sendError(source, "&cLook directly at a block within 6 blocks.");
            return 0;
        }
        CrateService.setCrateBlock(player.serverLevel(), target, opt.get());
        CommandHelper.sendSuccess(source,
                "&aBound block at &f" + target.getX() + ", " + target.getY() + ", " + target.getZ()
                        + " &ato crate &e" + opt.get().id() + "&a.");
        return 1;
    }

    private static int removeBlock(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            CommandHelper.sendError(source, "&cOnly players can unbind crate blocks.");
            return 0;
        }
        BlockPos target = raycastBlock(player);
        if (target == null) {
            CommandHelper.sendError(source, "&cLook directly at a crate block within 6 blocks.");
            return 0;
        }
        if (!CrateService.removeCrateBlock(player.serverLevel(), target)) {
            CommandHelper.sendError(source, "&cThat block is not bound to any crate.");
            return 0;
        }
        CommandHelper.sendSuccess(source, "&eRemoved crate block binding and hologram.");
        return 1;
    }

    private static int addCommand(CommandSourceStack source, String crateId, String rewardId, String rawCmd) {
        Optional<CrateDefinition> opt = CrateService.getCrate(crateId);
        if (opt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown crate: &f" + crateId);
            return 0;
        }
        CrateDefinition crate = opt.get();
        CrateReward target = crate.findReward(rewardId);
        if (target == null) {
            CommandHelper.sendError(source, "&cUnknown reward '&f" + rewardId + "&c' in crate &f" + crate.id());
            return 0;
        }
        String normalized = rawCmd.startsWith("/") ? rawCmd.substring(1).trim() : rawCmd.trim();
        List<String> nextCmds = new ArrayList<>(target.commands());
        nextCmds.add(normalized);
        CrateReward updatedReward = target.withCommands(nextCmds);
        List<CrateReward> nextRewards = new ArrayList<>();
        for (CrateReward existing : crate.rewards()) {
            nextRewards.add(existing.id().equals(updatedReward.id()) ? updatedReward : existing);
        }
        CrateService.updateCrateAndSave(crate.withRewards(nextRewards));
        CommandHelper.sendSuccess(source, "&aAdded command to &f" + crate.id() + "/" + updatedReward.id() + "&a: &f" + normalized);
        return 1;
    }

    private static int keyModify(
            CommandSourceStack source,
            String playerQuery,
            String crateId,
            int amount,
            boolean setExact,
            boolean virtualOnly,
            boolean physical
    ) {
        Optional<CrateDefinition> opt = CrateService.getCrate(crateId);
        if (opt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown crate: &f" + crateId);
            return 0;
        }
        CrateDefinition crate = opt.get();
        PlayerLookupService.LookupResult res = PlayerLookupService.resolve(source.getServer(), playerQuery);
        if (!res.isFound()) {
            sendLookupError(source, playerQuery, res);
            return 0;
        }
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(res.uuid());
        if (physical && !virtualOnly) {
            if (online == null) {
                CommandHelper.sendError(source, "&c" + res.name() + " is offline. Use --virtual to grant keys offline.");
                return 0;
            }
            CrateService.givePhysicalKeys(online, crate, amount);
            CommandHelper.sendSuccess(source, "&aGave &e" + amount + "x &aphysical " + crate.id() + " key(s) to &f" + res.name() + "&a.");
            CommandHelper.sendSuccess(online.createCommandSourceStack(),
                    "&aYou received &e" + amount + "x &f" + crate.keyDisplayName() + "&a!");
            return 1;
        }
        CrateService.modifyVirtualKeys(res.uuid(), crate.id(), amount, setExact);
        if (setExact) {
            CommandHelper.sendSuccess(source, "&aSet &f" + res.name() + "&a's virtual " + crate.id() + " keys to &e" + amount + "&a.");
        } else if (amount >= 0) {
            CommandHelper.sendSuccess(source, "&aGave &e" + amount + "x &avirtual " + crate.id() + " key(s) to &f" + res.name() + "&a.");
            if (online != null) {
                CommandHelper.sendSuccess(online.createCommandSourceStack(),
                        "&aYou received &e" + amount + "x &avirtual " + crate.displayName() + " &akey(s)!");
            }
        } else {
            CommandHelper.sendSuccess(source, "&eTook &f" + Math.abs(amount) + "x &evirtual " + crate.id() + " key(s) from &f" + res.name() + "&e.");
        }
        return 1;
    }

    private static int keyGiveAll(CommandSourceStack source, String crateId, int amount, boolean physical) {
        Optional<CrateDefinition> opt = CrateService.getCrate(crateId);
        if (opt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown crate: &f" + crateId);
            return 0;
        }
        CrateDefinition crate = opt.get();
        List<ServerPlayer> players = source.getServer().getPlayerList().getPlayers();
        for (ServerPlayer player : players) {
            if (physical) {
                CrateService.givePhysicalKeys(player, crate, amount);
            } else {
                CrateService.modifyVirtualKeys(player.getUUID(), crate.id(), amount, false);
            }
            CommandHelper.sendSuccess(player.createCommandSourceStack(),
                    "&aYou received &e" + amount + "x &f" + (physical ? crate.keyDisplayName() : crate.displayName() + " virtual key(s)") + "&a!");
        }
        CommandHelper.sendSuccess(source, "&aGave &e" + amount + "x &a" + (physical ? "physical" : "virtual")
                + " " + crate.id() + " key(s) to &f" + players.size() + " &aonline player(s).");
        return 1;
    }

    private static int showHistory(CommandSourceStack source, String playerQuery, int page) {
        UUID filterUuid = null;
        String label = "Global";
        if (playerQuery != null && !playerQuery.isBlank()) {
            PlayerLookupService.LookupResult res = PlayerLookupService.resolve(source.getServer(), playerQuery);
            if (!res.isFound()) {
                sendLookupError(source, playerQuery, res);
                return 0;
            }
            filterUuid = res.uuid();
            label = res.name();
        }
        UUID finalUuid = filterUuid;
        String finalLabel = label;
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadCrateHistorySync(finalUuid, 100),
                List.<EssentialsDatabase.CrateHistoryRow>of()
        ).thenAccept(rows -> Scheduler.sync(() -> {
            int perPage = 10;
            int totalPages = Math.max(1, (int) Math.ceil(rows.size() / (double) perPage));
            int safePage = Math.max(1, Math.min(page, totalPages));
            int start = (safePage - 1) * perPage;
            int end = Math.min(rows.size(), start + perPage);
            CommandHelper.sendSuccess(source, "&6&lCrate History (" + finalLabel + ") &7[" + safePage + "/" + totalPages + "]");
            if (rows.isEmpty()) {
                CommandHelper.sendSuccess(source, "&7No crate openings recorded.");
                return;
            }
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
            for (int i = start; i < end; i++) {
                EssentialsDatabase.CrateHistoryRow row = rows.get(i);
                CommandHelper.sendSuccess(source,
                        "&7[" + fmt.format(new Date(row.createdAtMs())) + "] &e" + row.playerName()
                                + " &7opened &f" + row.crateId() + " &7-> &b" + row.rewardId() + " &8(" + row.rarity() + ")");
            }
        }));
        return 1;
    }

    private static int reloadCrates(CommandSourceStack source) {
        int loaded = CrateService.reload(FMLPaths.CONFIGDIR.get());
        int locs = DatabaseManager.isAvailable() ? CrateService.reloadLocationsFromDatabase() : CrateService.locationSize();
        for (String id : CrateService.getCrateIds()) {
            CrateService.refreshAllHologramsForCrate(id);
        }
        CommandHelper.sendSuccess(source, "&aReloaded &e" + loaded + " &acrate definition(s) and &e" + locs + " &acrate block(s).");
        return 1;
    }

    private static BlockPos raycastBlock(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(6.0));
        BlockHitResult hit = player.serverLevel().clip(new ClipContext(
                eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
    }

    private static void sendLookupError(CommandSourceStack source, String query, PlayerLookupService.LookupResult res) {
        if (res.isAmbiguous()) {
            CommandHelper.sendError(source, "&cMultiple matches for '&f" + query + "&c': "
                    + PlayerLookupService.formatMatches(res.ambiguousMatches()));
        } else {
            CommandHelper.sendError(source, "&cPlayer '&f" + query + "&c' has never joined this server.");
        }
    }
}
