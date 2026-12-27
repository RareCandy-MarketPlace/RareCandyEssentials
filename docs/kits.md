# Categorized Kits Guide

RareCandyEssentials includes a PlayerKits 2-style categorized kit system backed by TOML files and persistent database claim tracking (`rce_kit_claims`).

## Directory Layout

- `config/rarecandyessentials/config/kits.toml`: global kit settings and category definitions (`starter`, `rank`, `gym`, `event`, plus custom categories).
- `config/rarecandyessentials/kits/<id>.toml`: one file per kit. Example files (`starter.toml`, `rank_vip.toml`, `gym_badge_1.toml`) are created only when the `kits/` folder is empty and no legacy database kits exist.
- Existing rows in SQLite/MySQL `rce_kits` are exported automatically into `kits/<id>.toml` under category `starter` if no matching file exists on disk.

## Item Formats

Item parsing and serialization across Kits, Rewards, Crates, and GUI icons are delegated to `RareCandyAPI 1.1.0` `ItemCodecHelper` and `CustomItemRegistry`.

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
- Left-click a kit to claim (paid kits prompt `ConfirmGui` first). Right-click to open `KitPreviewGui`.
- `/kit preview <name>`: opens preview directly.

## Admin Commands (`rarecandyessentials.kit.admin`, OP 2)

- `/kit create <id> [category]`: snapshots inventory, armor, and offhand into `kits/<id>.toml`.
- `/kit setitems <id>`: replaces items from current inventory.
- `/kit setcategory <id> <category>`
- `/kit setcooldown <id> <seconds>`
- `/kit setcost <id> <amount> [currency]`
- `/kit setonetime <id> <true|false>`
- `/kit setfirstjoin <id> <true|false>`
- `/kit seticon <id>`: uses held main-hand item.
- `/kit addcmd <id> <command>` and `/kit clearcmds <id>`
- `/kit edit <id>`: opens visual `KitEditorGui`.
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
