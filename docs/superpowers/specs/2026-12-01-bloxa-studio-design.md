# BLOXA Studio — stage 1 design (2026-12-01)

## Intent
Anyone — including people who cannot code — builds BLOXA games by clicking: place objects in a 3D world, set their
properties, attach "Ketika… maka…" (when… then…) rules, test-play, save a `.bloxa` and upload it. "All kinds of
games" (obby/parkour, collect, time trial, shooter and mixes). Look is BLOXA's own (layout B, approved via mockup):
big 3D viewport, bottom hotbar of objects, right panel (Sifat / Aturan) that appears when something is selected.

## Goals (stage 1)
* Web app `web/studio/` reusing the player's engine pieces; opened from Desktop (Developer → "Buka BLOXA Studio",
  or "Edit di Studio" on a game) in its own app window, like Play.
* Objects: block, floor, wall, stairs, spawn, checkpoint, finish, coin, hazard (lava), door, moving platform,
  trampoline, enemy, weapon pickup, health/ammo pickup, light, sign.
* Rules (data, never code). Events: game start, player touches [object], coins ≥ N, all enemies defeated, timer
  ends, player died. Actions: win, lose, kill player, respawn at checkpoint, add score, add coins, open/close door,
  show/hide object, show message, start timer, play sound.
* Test play inside Studio (embedded player), Save (.bloxa download + autosave), Upload (Desktop does create game +
  submit version for moderator review).
* Player runtime understands objects + rules; weapons/enemies become optional so non-shooter games work.

## Non-goals (later stages)
Templates (stage 2), visual block code (stage 3), multiplayer, custom textures/audio/models, Android Studio UI polish.

## Anti-goals
* No executable code in packages (BLOXA rule): rules are an allow-listed data vocabulary, validated by player,
  packer and Studio.
* Existing games (Operasi Pelabuhan) must keep working unchanged.

## Approaches considered
* **Rules as data + visual editor (chosen)** — safe, covers most genres, foundation for templates and blocks.
* Templates only — too narrow for "all kinds of games".
* Block code first — needs a sandbox + security review; deferred to stage 3 on top of the same rule data.
* Native JavaFX editor — JavaFX has no usable WebGL path and would duplicate the engine; rejected.

## Format additions (scene format_version stays "1"; all optional)
* `objects[]`: `{id, type, pos, size?, color?, material?, ...type props}`; types as listed above.
* `rules[]`: `{id, when: {event, target?, count?}, do: [{action, target?, amount?, text?, seconds?, sound?}]}`.
* `player.on_death`: `"lose"` (default) | `"respawn"`; `player.loadout` may be empty; `weapons`, `enemies`,
  `enemy_types` optional; `objective.type` may be `"rules"`.
* Limits: 3000 objects, 300 rules, 10 actions per rule, texts ≤ 140 chars.

## Builder calls (made by Claude, user opted out of further questions)
Desktop first (mouse/keyboard), layout responsive enough for tablets; grid snap 0.5 m; rotation in 90° steps;
upload uses the signed-in Desktop account through the loopback server (per-run secret path, POST only, Origin check).
