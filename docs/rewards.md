# Daily, Weekly, and Monthly Rewards Guide

`RareCandyEssentials` includes a full DailyRewards+-style rewards system across three independent tracks (`daily`, `weekly`, `monthly`) backed by SQLite/MySQL via `RareCandyAPI 1.1.0`, multi-page server-side GUIs, physical reward chests with floating `TextDisplay` holograms, playtime gating, VIP bypass permissions, and an in-game GUI editor.

## Configuration Layout

- `config/rarecandyessentials/config/rewards.toml`: master toggle, reset mode (`cooldown` vs `calendar`), timezone, playtime gate, join reminder delay, sounds/particles, hologram offset/labels, overflow mode (`DROP` vs `REQUIRE_SPACE`), and per-track settings.
- `config/rarecandyessentials/rewards/daily.toml`: default 30-day streak calendar with milestones on Days `7`, `14`, `21`, and `30`.
- `config/rarecandyessentials/rewards/weekly.toml`: 4-week escalating reward track.
- `config/rarecandyessentials/rewards/monthly.toml`: 3-month escalating loyalty track.

Bundled templates use strictly verified vanilla item IDs (`minecraft:emerald`, `minecraft:diamond`, `minecraft:golden_apple`, `minecraft:experience_bottle`, and similar). Modded/Pixelmon items and crate keys are supported seamlessly through `RareCandyAPI 1.1.0` `ItemCodecHelper`: shorthand strings, `"@item:<id> x<count>"` references from `/rcapi item save <id>`, inline bracket components, lossless 1.21.1 DataComponents SNBT (created automatically by `/daily edit` or inspected via `/rcapi iteminfo`), optional `icon_snbt` / `icon_components` / `icon_custom_model_data` / `icon_glint` fields, structured `[[tiers.item_specs]]` tables, or console `commands = []` using `{player}`, `{uuid}`, `{day}`, `{streak}`, and `{track}`.

## Reset Modes

- `cooldown`: timer begins at the moment a player claims (default `86400`s daily, `604800`s weekly, `2592000`s monthly).
- `calendar`: resets at midnight in the configured IANA `timezone` (`daily`: next day, `weekly`: next Monday, `monthly`: 1st of next month).

## Playtime Gate and VIP Bypass Nodes

- `min_playtime_minutes` (default `15`) checks total tracked playtime from `UserRepository` before allowing claims.
- `rarecandyessentials.rewards.resetbypass`: preserves a player's streak even after exceeding `streak_reset_hours`.
- `rarecandyessentials.rewards.playtimebypass`: bypasses `min_playtime_minutes`.
- `rarecandyessentials.rewards.ipbypass`: bypasses `max_claims_per_ip` alt-farming cap (`0` = disabled in `config/rewards.toml`).
- `rarecandyessentials.rewards.autoclaim`: enables automatic claiming on login when `auto_claim_on_join = true`.

## Physical Reward Chests

1. Look directly at any block (for example a chest or custom decor block).
2. Run `/daily chest set hub` (or `daily`, `weekly`, `monthly`).
3. A floating `TextDisplay` hologram spawns above the block with gentle idle particles for nearby players.
4. Right-clicking opens the matching GUI cleanly. Breaking requires `rarecandyessentials.rewards.chest` and removes both the DB binding and hologram.
5. Run `/daily chest remove` while looking at the block to unbind it manually.

## Commands

| Command | Permission | Description |
| --- | --- | --- |
| `/rewards` | `rarecandyessentials.rewards.use` | Open the 27-slot Rewards Hub menu. |
| `/daily [claim]` | `rarecandyessentials.rewards.use` | Open the 54-slot paginated Daily Calendar or claim directly. |
| `/weekly` | `rarecandyessentials.rewards.use` | Open the Weekly Rewards menu. |
| `/monthly` | `rarecandyessentials.rewards.use` | Open the Monthly Rewards menu. |
| `/daily top` | `rarecandyessentials.rewards.top` | Open top 10 daily streak leaderboard GUI (console prints text). |
| `/daily stats` | `rarecandyessentials.rewards.stats` | Open admin retention statistics GUI (console prints text). |
| `/daily edit [daily\|weekly\|monthly]` | `rarecandyessentials.rewards.edit` | Open the in-game tier editor GUI and save back to TOML. |
| `/daily chest set [hub\|daily\|weekly\|monthly]` | `rarecandyessentials.rewards.chest` | Bind targeted block as a Reward Chest with hologram. |
| `/daily chest remove` | `rarecandyessentials.rewards.chest` | Unbind targeted Reward Chest and remove its hologram. |
| `/daily resetstreak <player> [track\|all]` | `rarecandyessentials.rewards.admin` | Reset streak (supports online and offline players). |
| `/daily reset <player> [track\|all]` | `rarecandyessentials.rewards.admin` | Clear claim cooldown so the player can claim immediately. |
| `/daily set <player> <track> <day>` | `rarecandyessentials.rewards.admin` | Set exact progress day and streak for a player. |
| `/daily erasedata <player\|all> [--confirm]` | `rarecandyessentials.rewards.admin` | Erase player reward data (`all` requires `--confirm`). |
| `/daily reload` | `rarecandyessentials.rewards.admin` | Reload `config/rewards.toml`, track TOML files, and chest cache. |

## RareCandyAPI / TAB Placeholders

All placeholders read strictly from non-blocking in-memory caches and are exposed to `TAB v5.5.1` via `RareCandyAPI 1.1.0` `RareCandyPlaceholders`:

- `%rc_daily_streak%`
- `%rc_daily_best_streak%`
- `%rc_daily_cooldown%`
- `%rc_weekly_cooldown%`
- `%rc_monthly_cooldown%`
- `%rc_rewards_ready%`
