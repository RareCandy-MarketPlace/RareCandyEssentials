# Server-Side Crates Guide

`RareCandyEssentials` includes a full server-side crates system combining the mechanics of CrazyCrates and ExcellentCrates with zero client mods and zero embedded `jarJar` dependencies. All 7 animation modes work on vanilla 1.21.1 clients using standard chest menus, particles, sounds, `TextDisplay`/`ItemDisplay` holograms, and fireworks.

## Files and Directory Layout

- `config/rarecandyessentials/config/crates.toml`: global toggles, default animation, hologram Y offset, Shift+Right-Click instant/bulk open, max bulk count (`1..64`), history logging, optional Discord rare-win channel ID, and anti-dupe key tag.
- `config/rarecandyessentials/crates/<id>.toml`: individual crate definitions. Bundled defaults seeded on first boot are `vote.toml`, `rare.toml`, and `legendary.toml` (all using verified vanilla `minecraft:` item IDs).
- Modded or Pixelmon items, custom keys, and icons are handled via `RareCandyAPI 1.1.0` `ItemCodecHelper`: add via `/crate edit <id>`, inspect with `/rcapi iteminfo`, save reusable items with `/rcapi item save <id>` (referenced as `"@item:<id> x<count>"`), use inline bracket components or lossless 1.21.1 SNBT in `items = [...]`, add optional `[key].snbt` / `[key].components` or reward `icon_snbt` / `icon_components` / `icon_custom_model_data` / `icon_glint`, use structured `[[rewards.item_specs]]` tables, or run reward console commands.

## All 7 Animation Modes

| Mode | Inventory / World | Description |
| --- | --- | --- |
| `CSGO` | 27-slot Chest GUI | Smooth horizontal scrolling tape with easing stop; winning prize lands on center slot `13`. |
| `ROULETTE` | 27-slot Chest GUI | Dramatic cycling glass wave spotlighting center slot `13`. |
| `WHEEL` | 54-slot Chest GUI | 16-slot symmetric clockwise perimeter wheel mirroring the active item in center slot `22`. |
| `COSMIC` | 27-slot Chest GUI | Interactive pick-4 mystery chests, brief reveal of the other slots, then pick 1 final prize (auto-picks safely on timeout). |
| `WONDER` | 27-slot Chest GUI | Colorful shuffle locking outer columns inward until center slot `13` reveals the winner. |
| `QUICK` | In-world Display Entities | 3-second rising `ItemDisplay` + `TextDisplay` reveal with spiraling particles and automatic 60-tick cleanup (also cleaned on shutdown). |
| `INSTANT` | No GUI | Zero-animation instant roll supporting bulk opening (`1..max_bulk_open`) with aggregated win summaries. |

## Keys and Anti-Dupe Safety

- `key.mode` supports `BOTH`, `VIRTUAL`, or `PHYSICAL`.
- Physical keys are tagged with `DataComponents.CUSTOM_DATA` (`anti_dupe_key_tag = "rce_crate_key"`). They are blocked from block placement, anvil renaming, item frames, hoppers, droppers, dispensers, crafting tables, and crafters.
- Virtual keys persist in `rce_crate_keys` and support offline `give`, `take`, and `set` via `PlayerLookupService`.
- Anti-dupe & crash safety:
  1. Key availability (and optional economy fee) is checked first.
  2. Keys are deducted atomically BEFORE any animation begins (`UPDATE rce_crate_keys SET amount = amount - ? WHERE uuid = ? AND crate_id = ? AND amount >= ?`).
  3. The winning reward (respecting weights, pity threshold, and `max_wins_per_player` fallback commands) is pre-rolled immediately and stored in `rce_crate_pending_claims`.
  4. Closing the GUI early (ESC) or disconnecting mid-spin never refunds the key or double-claims; online players immediately receive the pre-rolled prize, and offline players receive it automatically on next login or `/crate claim`.

## Physical Crate Blocks and Holograms

- Look at any block and run `/crate setblock <id>` to bind it and spawn a floating `TextDisplay` hologram.
- Left-click previews rewards with exact percentages, rarity badges, owned keys, and pity progress.
- Right-click opens 1 key (physical held first, fallback virtual). Players with 0 keys receive gentle knockback and an error message.
- Shift+Right-Click performs instant or bulk opening when `shift_click_instant_open = true`.
- Crate blocks are protected from normal breaking and explosions (`ExplosionEvent.Detonate`). Admins can sneak+break or run `/crate removeblock`.

## In-Game Editor (`/crate edit <id>`)

Changes save two-way directly to `config/rarecandyessentials/crates/<id>.toml` and refresh holograms live:

- Toggle `enabled` and `hologram.enabled`.
- Cycle all 7 `animation_type` modes and `key.mode` (`BOTH`/`VIRTUAL`/`PHYSICAL`).
- Set key item & `CustomModelData` directly from your main hand.
- Adjust `pity_threshold` and `cooldown_seconds`.
- Run a free test spin without consuming keys or granting prizes.
- Open Rewards Manager to add held SNBT items or blank command rewards, adjust weights (`-10/-1/+1/+10`), cycle rarity (`COMMON` to `LEGENDARY`), toggle `broadcast`, add commands via chat prompt, replace items from inventory, set icon, or delete rewards.

## Reward Command Placeholders

Available inside `commands` and `fallback_commands` (leading `/` optional):

- `{player}`: player username
- `{uuid}`: player UUID
- `{crate}`: crate ID
- `{reward}`: reward ID
- `{tier}`: rarity tier name

## DailyRewards Integration Example

Grant a virtual Vote Crate key inside any `rewards/daily.toml` milestone:

```toml
commands = ["crate key give {player} vote 1 --virtual"]
```

## Placeholders (`RareCandyPlaceholders`)

- `%rc_crate_keys_total%`: total virtual keys owned across all crates (cached, non-blocking).
- `%rc_crate_opens_total%`: total crate openings recorded for the player (cached, non-blocking).

## Discord Rare-Win Embeds

Set `discord_rare_win_channel_id` inside `config/crates.toml` while the Discord bridge is active to post colored embeds whenever a reward has `broadcast = true` or tier `EPIC` / `LEGENDARY`.

## Commands and Permissions

See [Commands Reference](commands.md) and [Permissions Reference](permissions.md) for the complete command syntax and LuckPerms nodes (`rarecandyessentials.crate.use`, `crate.admin`, `crate.edit`, `crate.keys.others`).

## Advanced Security, Milestones, Global Caps & Crate-Ception

- `key.serial_keys = false`: stamps each physical key with a unique UUID in `CustomData` (`rce_key_serial`, forced stack size `1`), records spent serials in `rce_crate_spent_serials`, blocks reused/duped keys, and alerts online staff, console, and Discord `moderation_channel_id`.
- `key.portable_item_enabled = false`: allows portable crate items tagged with `rce_portable_crate` to open that crate anywhere on right-click.
- `[[milestones]]`: guaranteed bonus rewards triggered at configured open counts (`opens_required`, `repeatable`, `display_name`, `commands`) tracked in `rce_crate_milestones_claimed` and displayed in `/crate preview <id>`.
- Per-reward `global_max_wins` and `global_reset_hours`: server-wide win caps tracked in `rce_crate_global_limits`.
- Per-reward `grant_keys = ["vote:1:virtual", "rare:1:physical"]`: crate-ception rewards granting virtual or physical keys to other crates.
- Global `particle_and_hologram_radius = 24` and `max_concurrent_world_animations = 3` in `config/crates.toml` bound particle rendering distance and gracefully fall back saturated `QUICK` world animations to `CSGO` GUI.
