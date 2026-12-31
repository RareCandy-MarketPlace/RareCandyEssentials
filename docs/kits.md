# Categorized Kits Guide

RareCandyEssentials includes a PlayerKits 2-style categorized kit system backed by TOML files and persistent database claim tracking (`rce_kit_claims`).

## Directory Layout

- `config/rarecandyessentials/config/kits.toml`: global kit settings and category definitions (`starter`, `rank`, `gym`, `event`, plus custom categories).
- `config/rarecandyessentials/kits/<id>.toml`: one file per kit. Example files (`starter.toml`, `rank_vip.toml`, `gym_badge_1.toml`) are created only when the `kits/` folder is empty and no legacy database kits exist.
- Existing rows in SQLite/MySQL `rce_kits` are exported automatically into `kits/<id>.toml` under category `starter` if no matching file exists on disk.

## Item Formats

Item parsing and serialization across Kits, Rewards, and GUI icons are delegated to `RareCandyAPI 1.1.0` `ItemCodecHelper` and `CustomItemRegistry`.

Each entry in `items = [...]` accepts any of these formats:

1. Shorthand string (hand-editable): `"minecraft:cooked_beef x16"`, `"pixelmon:ultra_ball x10"`, or `"minecraft:diamond"` (count defaults to `1`).
2. Named custom item reference: `"@item:starter_blade x1"` (saved in `config/rarecandyapi/custom_items.toml` using `/rcapi item save <id>`).
3. Inline 1.21.1 bracket component syntax: `"minecraft:paper[custom_model_data=1005] x2"`.
4. Lossless 1.21.1 SNBT string (generated automatically by `/kit create`, `/kit setitems`, and `/rcapi iteminfo` using `ItemStack.save` + `DataComponentPatch.CODEC`), preserving enchantments, custom names, lore, `custom_model_data`, potions, and Pixelmon item components.

Categories (`[categories.<id>]`) and kits (`kits/<id>.toml`) also accept optional `icon_snbt`, `icon_components`, `icon_custom_model_data`, and `icon_glint` fields, and kits support optional `[[item_specs]]` tables (`material`, `item`, `amount`, `display_name`, `lore`, `custom_model_data`, `glint`, `components`, `snbt`).

Items belonging to uninstalled mods are logged and skipped without crashing the server.

## Command Rewards

Kits can execute console commands when claimed:

- `commands = ["eco give {player} 500"]`
- `command_descriptions = ["$500 bonus currency"]`

Supported placeholders: `{player}`, `{uuid}`, `{kit}`.

## Player Menus

- `/kits` or `/kit`: opens `KitCategoryGui` showing claimable counts per category.
- `/kits <category>`: opens `KitListGui` for that category directly.
- Left-click a kit to claim (refreshes status in-place; paid kits open `SeamlessConfirmGui` first). Right-click to open `KitPreviewGui` (claiming in preview also refreshes status in-place).
- `/kit preview <name>`: opens preview directly.

## Configurable GUI Sizing and Locked Decorations

Every kit `ChestMenu` (`[gui.hub]`, `[gui.category_default]`, `[gui.categories.<category_id>]`, `[gui.preview]`) inside `config/rarecandyessentials/config/kits.toml` defaults to `rows = 6` (`54` slots) with a `minecraft:tinted_glass` outer frame, `minecraft:black_stained_glass_pane` interior fill (`hide_tooltip = true`), 1-slot item spacing, and `back_button_material = "minecraft:oak_door"`:

- `[gui.hub]`: `rows = 6`, `content_slots = ["19", "21", "23", "25", "37", "39", "41", "43"]`, `close_button_slot = 49`.
- `[gui.category_default]`: `rows = 6`, `content_slots = ["10", "12", "14", "16", "28", "30", "32", "34"]`, `prev_page_slot = 45`, `back_button_slot = 48`, `page_info_slot = 49`, `next_page_slot = 53`.
- `[gui.preview]`: `rows = 6`, `item_slots = ["10-16", "19-25", "28-34", "37-43"]`, `back_button_slot = 45`, `command_info_slot = 49`, `claim_button_slot = 53`.
- Configurable button materials (all parsed through `RareCandyAPI 1.1.0` `ItemCodecHelper`): `back_button_material`, `prev_page_material`, `next_page_material`, `close_button_material`, `claim_button_material`, `page_info_material`, `command_info_material`.
- Strict rendering order: (1) `fill_empty` background, (2) `[[decorations]]`, (3) `content_slots` / `item_slots`, (4) navigation and action buttons LAST so decorations can never overwrite a button or its click handler.
- All menu-to-menu navigation transitions use `SeamlessMenuNavigator.openOrSwapDeferred(...)` (zero close packet, `100ms` debounce, stale-menu guard) so screen switches never drop clicks or reset the mouse cursor; claims and `/kit edit` toggles refresh in-place.
- Per-kit overrides inside `kits/<id>.toml`: `preview_rows` (`1` to `6`, auto-anchoring bottom-row buttons to the kit's last row while preserving configured columns) and `[[preview_decorations]]`.
- `[display_icons]` state overrides (`available`, `no_permission`, `on_cooldown`, `one_time_claimed`, `requirements_not_met`) parse full 1.21.1 SNBT or `"@item:<id>"` directly without being overridden by the kit's base `icon_snbt`.
- Custom `[gui.categories.<id>]` sections are skipped by default auto-merge so server edits stay intact.

## Five-Layer Creative-Safe Anti-Dupe Protection

All kit menus run on `LockedChestMenu` with five independent protection layers:

1. Hard click and transfer cancellation: `ReadOnlySlot` (`mayPlace = false`, `mayPickup = false`), cancellation of `PICKUP`, `QUICK_MOVE`, `SWAP`, `CLONE`, `THROW`, `QUICK_CRAFT`, and `PICKUP_ALL` on locked slots, `canTakeItemForPickAll = false`, `canDragTo = false`, 150 ms per-player click debounce, clearing carried locked stacks, and `broadcastFullState()`.
2. Sentinel tagging: copies inserted into read-only slots receive `CustomData` byte `"rce_gui_locked" = 1b` without mutating cached stacks; real kit grants strip `"rce_gui_locked"` defensively.
3. Close sweep and delayed post-close Creative watch: `LockedChestMenu.removed` and `PlayerContainerEvent.Close` clear carried stacks, sweep the inventory, call `inventoryMenu.broadcastFullState()`, and register a 10-tick post-close watch checked on `ServerTickEvent.Post` (ticks `1`, `3`, `5`, and `10`) to wipe delayed Creative `ServerboundSetCreativeModeSlotPacket` re-insertions with zero idle overhead.
4. `EventPriority.HIGHEST` interaction/drop/login blocks (`GuiSecurityListener`, always registered): cancels and deletes `"rce_gui_locked"` stacks on `EntityInteract`, `EntityInteractSpecific`, `RightClickItem`, `RightClickBlock`, `LivingEntityUseItemEvent.Start`, `ItemTossEvent`, `PlayerContainerEvent.Close`, and `PlayerLoggedInEvent` with a concise `WARN`.
5. Capture isolation: `/kit create`, `/kit setitems`, `/kit addhand`, and `/kit edit` contents grids silently skip or reject any stack carrying `"rce_gui_locked" = 1b`.

## Admin Commands (`rarecandyessentials.kit.admin`, OP 2)

- `/kit create <id> [category]`: snapshots full 41-slot inventory (36 main/hotbar + 4 armor + offhand) losslessly into `kits/<id>.toml`.
- `/kit create <id> --empty [category]`: creates a blank kit ready for `/kit edit <id>`.
- `/kit setitems <id>`: replaces kit items from current 41-slot inventory while preserving existing extras and metadata.
- `/kit addhand <id>`: appends the held main-hand item losslessly to `kits/<id>.toml`.
- `/kit setcategory <id> <category>`
- `/kit setcooldown <id> <seconds>`
- `/kit setcost <id> <amount> [currency]`
- `/kit setonetime <id> <true|false>`
- `/kit setfirstjoin <id> <true|false>`
- `/kit seticon <id> [available|no_permission|on_cooldown|one_time_claimed|requirements_not_met]`: uses held main-hand item for the base icon or a specific per-state display icon.
- `/kit addcmd <id> <command>` and `/kit clearcmds <id>`
- `/kit edit`: opens the Kits Admin Manager GUI with a `[+ Create New Kit]` chat prompt.
- `/kit edit <id>`: opens the 4-row Kit Settings Editor GUI (preview rows, auto-armor, auto-offhand, one-time, drop-on-full, cooldown, cost, category, icon, preview, save & reload, delete) and the 54-slot `[Edit Kit Items]` grid (top 45 writable slots, bottom row locked controls). Closing the items editor restores the admin's exact 41-slot snapshot so items can never be lost or duplicated.
- `/kit delete <id>`
- `/kit give <player> <id>`: console-safe grant bypassing permission, cooldown, and cost.
- `/kit reset <player> <id|all>`: clears claim/cooldown rows in `rce_kit_claims` (supports fuzzy player lookup).
- `/kit category create <id> <displayName>` and `/kit category delete <id>` (preserves TOML comments).

## PlayerKits 2 Hardening Options

Per-kit options supported inside `kits/<id>.toml` (all optional with safe defaults):

- `auto_armor = false`: equips armor into empty slots only; if a kit holds both a chestplate and an Elytra, the chestplate is always prioritized and the Elytra goes into normal inventory.
- `auto_offhand = false`: equips shield or totem into an empty offhand slot.
- `drop_on_full_inventory = false`: when `false`, requires free inventory space before claiming.
- `[requirements]`: `placeholder_conditions = ["%rc_dex_percent_raw% >= 10"]` (supports `==`, `!=`, `>=`, `<=`, `>`, `<`) and `one_time_requirements = false` (records completed unlocks in `rce_kit_unlocks`).
- `[display_icons]`: optional per-state GUI icons (`available`, `no_permission`, `on_cooldown`, `one_time_claimed`, `requirements_not_met`).
- `on_claim = []` and `on_error = []`: action commands run on successful claim or error.
- Global `claim_kit_short_command = true` in `config/kits.toml` toggles direct `/kit <id>` claiming.
- Pre-claim atomic per-UUID locks record cooldown / `one_time` state before delivering items so disconnect-mid-claim cannot reset a kit.
