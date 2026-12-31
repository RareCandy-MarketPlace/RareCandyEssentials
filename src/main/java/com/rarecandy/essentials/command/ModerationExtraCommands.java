package com.rarecandy.essentials.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.rarecandy.essentials.moderation.PunishmentDurationParser;
import com.rarecandy.essentials.moderation.PunishmentType;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.service.StaffNotesAndExtrasService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.util.PlayerLookupService;
import com.rarecandy.essentials.command.CommandHelper;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class ModerationExtraCommands {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);

    private ModerationExtraCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("editpunishment")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_EDITPUNISHMENT))
                .then(Commands.argument("id", LongArgumentType.longArg(1))
                        .then(Commands.literal("reason")
                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                        .executes(ctx -> editReason(
                                                ctx.getSource(),
                                                LongArgumentType.getLong(ctx, "id"),
                                                StringArgumentType.getString(ctx, "value")
                                        ))))
                        .then(Commands.literal("duration")
                                .then(Commands.argument("value", StringArgumentType.word())
                                        .executes(ctx -> editDuration(
                                                ctx.getSource(),
                                                LongArgumentType.getLong(ctx, "id"),
                                                StringArgumentType.getString(ctx, "value")
                                        ))))
                        .then(Commands.literal("proof")
                                .then(Commands.argument("url", StringArgumentType.greedyString())
                                        .executes(ctx -> setProof(
                                                ctx.getSource(),
                                                LongArgumentType.getLong(ctx, "id"),
                                                StringArgumentType.getString(ctx, "url")
                                        ))))));

        dispatcher.register(Commands.literal("proof")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_PROOF))
                .then(Commands.argument("id", LongArgumentType.longArg(1))
                        .executes(ctx -> showProof(ctx.getSource(), LongArgumentType.getLong(ctx, "id")))
                        .then(Commands.argument("url", StringArgumentType.greedyString())
                                .executes(ctx -> setProof(
                                        ctx.getSource(),
                                        LongArgumentType.getLong(ctx, "id"),
                                        StringArgumentType.getString(ctx, "url")
                                )))));

        dispatcher.register(Commands.literal("shadowmute")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_SHADOWMUTE))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> applyShadowMute(ctx.getSource(), StringArgumentType.getString(ctx, "player"), "perm", "Shadow muted by staff."))
                        .then(Commands.argument("duration", StringArgumentType.word())
                                .executes(ctx -> applyShadowMute(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player"),
                                        StringArgumentType.getString(ctx, "duration"),
                                        "Shadow muted by staff."
                                ))
                                .then(Commands.argument("reason", StringArgumentType.greedyString())
                                        .executes(ctx -> applyShadowMute(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                StringArgumentType.getString(ctx, "duration"),
                                                StringArgumentType.getString(ctx, "reason")
                                        ))))));

        dispatcher.register(Commands.literal("unshadowmute")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_SHADOWMUTE))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> clearShadowMute(ctx.getSource(), StringArgumentType.getString(ctx, "player")))));

        dispatcher.register(Commands.literal("note")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_NOTE))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .then(Commands.literal("list")
                                .executes(ctx -> listNotes(ctx.getSource(), StringArgumentType.getString(ctx, "player"))))
                        .then(Commands.literal("clear")
                                .executes(ctx -> clearNotes(ctx.getSource(), StringArgumentType.getString(ctx, "player"))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("id", LongArgumentType.longArg(1))
                                        .executes(ctx -> removeNote(ctx.getSource(), LongArgumentType.getLong(ctx, "id")))))
                        .then(Commands.literal("add")
                                .then(Commands.argument("text", StringArgumentType.greedyString())
                                        .executes(ctx -> addNote(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                StringArgumentType.getString(ctx, "text")
                                        ))))));

        dispatcher.register(Commands.literal("geoip")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_GEOIP))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .executes(ctx -> lookupGeoIp(ctx.getSource(), StringArgumentType.getString(ctx, "player")))));

        dispatcher.register(Commands.literal("historyfilter")
                .requires(EssentialsPermissions.require(EssentialsPermissions.CMD_HISTORY))
                .then(Commands.argument("target", StringArgumentType.word())
                        .suggests(CommandHelper.suggestOnlinePlayers())
                        .then(Commands.argument("filter", StringArgumentType.word())
                                .suggests(CommandHelper.suggest(List.of("all", "active", "bans", "mutes", "warns", "kicks")))
                                .executes(ctx -> filteredHistory(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "target"),
                                        StringArgumentType.getString(ctx, "filter"),
                                        1
                                ))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(ctx -> filteredHistory(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "target"),
                                                StringArgumentType.getString(ctx, "filter"),
                                                IntegerArgumentType.getInteger(ctx, "page")
                                        ))))));

        dispatcher.register(Commands.literal("importpunishments")
                .requires(EssentialsPermissions.require(EssentialsPermissions.ADMIN))
                .then(Commands.literal("vanilla")
                        .then(Commands.literal("dryrun")
                                .executes(ctx -> importVanilla(ctx.getSource(), false)))
                        .then(Commands.literal("apply")
                                .executes(ctx -> importVanilla(ctx.getSource(), true))))
                .then(Commands.literal("csv")
                        .then(Commands.literal("dryrun")
                                .then(Commands.argument("path", StringArgumentType.greedyString())
                                        .executes(ctx -> importCsv(ctx.getSource(), StringArgumentType.getString(ctx, "path"), false))))
                        .then(Commands.literal("apply")
                                .then(Commands.argument("path", StringArgumentType.greedyString())
                                        .executes(ctx -> importCsv(ctx.getSource(), StringArgumentType.getString(ctx, "path"), true))))));
    }

    private static int editReason(CommandSourceStack source, long id, String reason) {
        if (!DatabaseManager.isAvailable()) {
            CommandHelper.sendError(source, "&cDatabase unavailable.");
            return 0;
        }
        DatabaseManager.runAsyncDbTask(() -> {
            boolean ok = EssentialsDatabase.updatePunishmentReasonSync(id, reason);
            if (ok) {
                PunishmentService.warmCachesFromDatabase(System.currentTimeMillis());
            }
            Scheduler.sync(() -> {
                if (ok) {
                    CommandHelper.sendSuccess(source, "&aUpdated reason for punishment &f#" + id + "&a.");
                } else {
                    CommandHelper.sendError(source, "&cPunishment #" + id + " not found.");
                }
            });
        });
        return 1;
    }

    private static int editDuration(CommandSourceStack source, long id, String durationRaw) {
        Optional<PunishmentDurationParser.ParsedDuration> parsedOpt = PunishmentDurationParser.parse(durationRaw);
        if (parsedOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cInvalid duration: &f" + durationRaw);
            return 0;
        }
        long now = System.currentTimeMillis();
        long expiresAt = parsedOpt.get().toExpiresAtMs(now);
        DatabaseManager.runAsyncDbTask(() -> {
            boolean ok = EssentialsDatabase.updatePunishmentExpirySync(id, expiresAt);
            if (ok) {
                PunishmentService.warmCachesFromDatabase(now);
            }
            Scheduler.sync(() -> {
                if (ok) {
                    String label = expiresAt > 0L ? PunishmentDurationParser.formatRemaining(expiresAt, now) : "permanent";
                    CommandHelper.sendSuccess(source, "&aUpdated duration for punishment &f#" + id + "&a -> &f" + label + "&a.");
                } else {
                    CommandHelper.sendError(source, "&cPunishment #" + id + " not found.");
                }
            });
        });
        return 1;
    }

    private static int setProof(CommandSourceStack source, long id, String url) {
        if (!StaffNotesAndExtrasService.isValidEvidenceUrl(url)) {
            CommandHelper.sendError(source, "&cEvidence URL must start with http:// or https://");
            return 0;
        }
        String actor = source.getTextName();
        long now = System.currentTimeMillis();
        DatabaseManager.runAsyncDbTask(() -> {
            Optional<EssentialsDatabase.PunishmentRecord> rec = EssentialsDatabase.getPunishmentByIdSync(id);
            boolean ok = rec.isPresent() && EssentialsDatabase.upsertPunishmentEvidenceSync(id, url, actor, now);
            Scheduler.sync(() -> {
                if (ok) {
                    CommandHelper.sendSuccess(source, "&aAttached evidence URL to punishment &f#" + id + "&a.");
                } else {
                    CommandHelper.sendError(source, "&cPunishment #" + id + " not found.");
                }
            });
        });
        return 1;
    }

    private static int showProof(CommandSourceStack source, long id) {
        DatabaseManager.runAsyncDbTask(() -> {
            Optional<EssentialsDatabase.EvidenceRow> ev = EssentialsDatabase.getPunishmentEvidenceSync(id);
            Scheduler.sync(() -> {
                if (ev.isEmpty()) {
                    CommandHelper.sendSuccess(source, "&7No evidence URL attached to punishment #" + id + ".");
                    return;
                }
                EssentialsDatabase.EvidenceRow row = ev.get();
                CommandHelper.sendSuccess(source, "&7Proof for &f#" + id + "&7 (by &e" + row.addedBy() + "&7): &b" + row.evidenceUrl());
            });
        });
        return 1;
    }

    private static int applyShadowMute(CommandSourceStack source, String playerName, String durationRaw, String reason) {
        Optional<PunishmentDurationParser.ParsedDuration> parsedOpt = PunishmentDurationParser.parse(durationRaw);
        if (parsedOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cInvalid duration: &f" + durationRaw);
            return 0;
        }
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), playerName);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + playerName + "' has never joined this server.");
            return 0;
        }
        long now = System.currentTimeMillis();
        long expiresAt = parsedOpt.get().toExpiresAtMs(now);
        StaffNotesAndExtrasService.setShadowMute(lookup.uuid(), source.getTextName(), reason, expiresAt, now);
        String label = expiresAt > 0L ? PunishmentDurationParser.formatRemaining(expiresAt, now) : "permanent";
        CommandHelper.sendSuccess(source, "&aShadow-muted &f" + lookup.name() + "&a (&f" + label + "&a): &7" + reason);
        return 1;
    }

    private static int clearShadowMute(CommandSourceStack source, String playerName) {
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), playerName);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + playerName + "' has never joined this server.");
            return 0;
        }
        boolean removed = StaffNotesAndExtrasService.clearShadowMute(lookup.uuid());
        CommandHelper.sendSuccess(source, removed
                ? "&aRemoved shadow-mute from &f" + lookup.name() + "&a."
                : "&e" + lookup.name() + " was not shadow-muted.");
        return 1;
    }

    private static int addNote(CommandSourceStack source, String targetName, String text) {
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), targetName);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' has never joined this server.");
            return 0;
        }
        String actor = source.getTextName();
        long now = System.currentTimeMillis();
        DatabaseManager.runAsyncDbTask(() -> {
            long id = EssentialsDatabase.addPlayerNoteSync(lookup.uuid(), lookup.name(), actor, text, now);
            Scheduler.sync(() -> {
                if (id > 0L) {
                    CommandHelper.sendSuccess(source, "&aAdded note &f#" + id + "&a for &f" + lookup.name() + "&a.");
                } else {
                    CommandHelper.sendError(source, "&cFailed to save note.");
                }
            });
        });
        return 1;
    }

    private static int listNotes(CommandSourceStack source, String targetName) {
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), targetName);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' has never joined this server.");
            return 0;
        }
        DatabaseManager.runAsyncDbTask(() -> {
            List<EssentialsDatabase.PlayerNoteRow> notes = EssentialsDatabase.loadPlayerNotesSync(lookup.uuid());
            Scheduler.sync(() -> {
                if (notes.isEmpty()) {
                    CommandHelper.sendSuccess(source, "&7No staff notes for &f" + lookup.name() + "&7.");
                    return;
                }
                CommandHelper.sendSuccess(source, "<#33CCFF>--- Staff Notes: &f" + lookup.name() + " (" + notes.size() + ") <#33CCFF>---");
                for (EssentialsDatabase.PlayerNoteRow row : notes) {
                    CommandHelper.sendSuccess(source, "&7[#" + row.id() + "] &e" + row.actorName()
                            + " &8(" + TS_FMT.format(Instant.ofEpochMilli(row.createdAtMs())) + ")&7: &f" + row.note());
                }
            });
        });
        return 1;
    }

    private static int removeNote(CommandSourceStack source, long id) {
        DatabaseManager.runAsyncDbTask(() -> {
            boolean ok = EssentialsDatabase.deletePlayerNoteSync(id);
            Scheduler.sync(() -> CommandHelper.sendSuccess(source, ok
                    ? "&aRemoved staff note #" + id + "."
                    : "&cNote #" + id + " not found."));
        });
        return 1;
    }

    private static int clearNotes(CommandSourceStack source, String targetName) {
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), targetName);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' has never joined this server.");
            return 0;
        }
        DatabaseManager.runAsyncDbTask(() -> {
            int deleted = EssentialsDatabase.clearPlayerNotesSync(lookup.uuid());
            Scheduler.sync(() -> CommandHelper.sendSuccess(source,
                    "&aCleared &f" + deleted + "&a staff note(s) for &f" + lookup.name() + "&a."));
        });
        return 1;
    }

    private static int lookupGeoIp(CommandSourceStack source, String targetName) {
        ServerPlayer online = source.getServer().getPlayerList().getPlayerByName(targetName);
        String resolvedIp = online != null ? online.getIpAddress() : "";
        if (!resolvedIp.isEmpty()) {
            StaffNotesAndExtrasService.fetchGeoIpSummaryAsync(resolvedIp)
                    .thenAccept(summary -> Scheduler.sync(() -> CommandHelper.sendSuccess(source, "&7[GeoIP] &f" + targetName + ": &e" + summary)));
            return 1;
        }
        DatabaseManager.runAsyncDbTask(() -> {
            List<EssentialsDatabase.IpHistoryRow> rows = EssentialsDatabase.loadIpHistorySync(null, targetName);
            String lastIp = rows.isEmpty() ? "" : rows.get(0).ipAddress();
            StaffNotesAndExtrasService.fetchGeoIpSummaryAsync(lastIp)
                    .thenAccept(summary -> Scheduler.sync(() -> CommandHelper.sendSuccess(source, "&7[GeoIP] &f" + targetName + ": &e" + summary)));
        });
        return 1;
    }

    private static int filteredHistory(CommandSourceStack source, String targetName, String filter, int page) {
        long now = System.currentTimeMillis();
        DatabaseManager.runAsyncDbTask(() -> {
            PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), targetName);
            UUID uuid = lookup.isFound() ? lookup.uuid() : null;
            List<EssentialsDatabase.PunishmentRecord> all = EssentialsDatabase.loadPunishmentHistorySync(uuid, targetName);
            List<EssentialsDatabase.PunishmentRecord> matched = all.stream()
                    .filter(rec -> StaffNotesAndExtrasService.matchesHistoryFilter(
                            PunishmentType.fromDb(rec.punishmentType()),
                            rec.active(),
                            rec.expiresAtMs(),
                            now,
                            filter))
                    .toList();
            Scheduler.sync(() -> {
                if (matched.isEmpty()) {
                    CommandHelper.sendSuccess(source, "&7No matching history entries for &f" + targetName + "&7 (filter=" + filter + ").");
                    return;
                }
                int perPage = 8;
                int totalPages = Math.max(1, (int) Math.ceil(matched.size() / (double) perPage));
                int clamped = Math.min(Math.max(1, page), totalPages);
                int start = (clamped - 1) * perPage;
                int end = Math.min(matched.size(), start + perPage);
                CommandHelper.sendSuccess(source, "<#33CCFF>--- History: &f" + targetName + " &7[" + filter + " " + clamped + "/" + totalPages + "] <#33CCFF>---");
                for (int i = start; i < end; i++) {
                    EssentialsDatabase.PunishmentRecord r = matched.get(i);
                    CommandHelper.sendSuccess(source, "&7[#" + r.id() + "] &e" + r.punishmentType()
                            + (r.active() ? " &a[ACTIVE]" : " &8[EXPIRED]")
                            + " &7by &f" + r.actorName() + "&7: &f" + r.reason());
                }
            });
        });
        return 1;
    }

    private static int importVanilla(CommandSourceStack source, boolean apply) {
        long now = System.currentTimeMillis();
        DatabaseManager.runAsyncDbTask(() -> {
            StaffNotesAndExtrasService.PunishmentImportReport report =
                    StaffNotesAndExtrasService.importVanillaBans(source.getServer(), apply, now);
            if (apply && report.imported() > 0) {
                PunishmentService.warmCachesFromDatabase(now);
            }
            Scheduler.sync(() -> CommandHelper.sendSuccess(source,
                    "&7Vanilla ban import (" + (apply ? "apply" : "dryrun") + "): scanned=&f" + report.scanned()
                            + "&7, imported=&a" + report.imported()
                            + "&7, skipped=&e" + report.skipped()
                            + "&7, failed=&c" + report.failed()));
        });
        return 1;
    }

    private static int importCsv(CommandSourceStack source, String pathStr, boolean apply) {
        long now = System.currentTimeMillis();
        DatabaseManager.runAsyncDbTask(() -> {
            StaffNotesAndExtrasService.PunishmentImportReport report =
                    StaffNotesAndExtrasService.importPunishmentsCsv(Path.of(pathStr.trim()), apply, now);
            if (apply && report.imported() > 0) {
                PunishmentService.warmCachesFromDatabase(now);
            }
            Scheduler.sync(() -> CommandHelper.sendSuccess(source,
                    "&7CSV punishment import (" + (apply ? "apply" : "dryrun") + "): scanned=&f" + report.scanned()
                            + "&7, imported=&a" + report.imported()
                            + "&7, skipped=&e" + report.skipped()
                            + "&7, failed=&c" + report.failed()));
        });
        return 1;
    }
}
