# BLOXA scene runtime (`bloxa-scene-v1`) — web player

Games on BLOXA are **data, not code**. A creator writes a scene (JSON) and the BLOXA-owned player turns it into a
playable 3D game. Nothing inside a package is executed, so non-developers can build games safely and moderators only
review data.

| Path | What |
|---|---|
| `web/play/` | The player (HTML + ES modules + vendored Three.js r170, MIT). Static files, no build step. |
| `web/play/games/*.bloxa` | Packages the player can load (`play/?pkg=games/<name>.bloxa`). |
| `games/<name>/` | Package sources: `manifest.json` + `scenes/*.json` (+ optional `textures/ audio/ models/`). |
| `scripts/pack-game.mjs` | Validates a package folder and writes `dist/games/<name>.bloxa` (+ web copy), printing size and SHA-256 for `submit_game_version`. |

```
node scripts/pack-game.mjs games/operasi-pelabuhan
cd web && python -m http.server 8080      # open http://localhost:8080/play/
```

The player can also open any local `.bloxa` file ("Buka .bloxa…"). It validates packages with the same rules as the
server (`private.validate_manifest`): allowed paths only, no `scripts`, `max_players` 1–8 (see Multiplayer below).

## Scene format (v1)

```jsonc
{
  "format": "bloxa-scene", "format_version": "1",
  "name": "…", "genre": "fps", "description": "…",
  "environment": {
    "sky": { "zenith": "#hex", "horizon": "#hex", "ground": "#hex" },
    "sun": { "direction": [x, y, z], "color": "#hex", "intensity": 3 },
    "ambient": { "sky": "#hex", "ground": "#hex", "intensity": 0.9 },
    "fog": { "color": "#hex", "density": 0.01 },
    "bounds": [x0, z0, x1, z1]               // playable area, also the AI navigation grid
  },
  "blocks": [ { "pos": [x, y, z], "size": [w, h, d], "material": "concrete", "color": "#hex", "solid": true, "shadow": true } ],
  "lights": [ { "pos": [x, y, z], "color": "#hex", "intensity": 10, "range": 12 } ],
  "player": { "spawn": [x, y, z], "yaw": 0, "health": 100, "regen": { "delay": 5, "rate": 7 },
              "move": { "walk": 4.3, "sprint": 6.8, "crouch": 2, "jump": 5.4 }, "loadout": ["weaponId", …] },
  "weapons": { "id": { "name": "…", "mode": "auto|semi|bolt", "damage": 30, "headshot": 2.4, "rpm": 700,
                        "magazine": 30, "reserve": 150, "reload": 2.3, "reload_empty": 2.9,
                        "spread": { "hip": 3, "ads": 0.1, "move": 2.5 }, "recoil": { "vertical": 0.6, "horizontal": 0.3 },
                        "range": 200, "falloff": { "start": 35, "end": 95, "min": 0.65 },
                        "ads_fov": 50, "ads_time": 0.2, "scope": false, "pellets": 1,
                        "model": "rifle|pistol|sniper", "sound": "rifle|smg|pistol|sniper" } },
  "enemy_types": { "id": { "name": "…", "health": 100, "damage": 11, "rpm": 520, "burst": [3, 6], "spread": 2.6,
                           "reaction": 0.6, "view": 70, "fov": 115, "walk": 1.6, "run": 3.6, "range": 20,
                           "outfit": "#hex", "sound": "rifle", "glint": false } },
  "enemies": [ { "type": "id", "pos": [x, y, z], "yaw": 0, "patrol": [[x, z], …], "static": false } ],
  "pickups": [ { "kind": "health|ammo|weapon", "pos": [x, y, z], "amount": 50, "weapon": "id" } ],
  "objective": { "type": "eliminate_all", "title": "…", "brief": "…" }
}
```

### Objects and rules (BLOXA Studio, all optional)

```jsonc
"objects": [ { "id": "lava3", "type": "hazard", "pos": [0, -0.3, -8], "size": [14, 0.4, 14] },
             { "id": "pintu5", "type": "door", "pos": [0, 6.5, -16], "size": [6, 4, 0.3] } ],
"rules":   [ { "id": "r1", "when": { "event": "touch", "target": "lava3" }, "do": [ { "action": "kill" } ] },
             { "id": "r2", "when": { "event": "coins_at_least", "count": 5 },
               "do": [ { "action": "open", "target": "pintu5" }, { "action": "message", "text": "Pintu terbuka!" } ] } ],
"player":  { "on_death": "respawn" }
```

* Object types: `block stairs spawn checkpoint finish coin hazard door mover trampoline enemy weapon health ammo light sign`.
  Static objects are merged into `blocks` at load; interactive ones (doors, movers, coins…) stay live.
* Events: `start touch coins_at_least score_at_least enemies_cleared timer_done player_died`.
  Actions: `win lose kill respawn add_score add_coins open close show hide message start_timer sound`.
* The vocabulary lives in `web/play/js/schema.js` and is validated identically by the player, BLOXA Studio and
  `scripts/pack-game.mjs`. Rules are data interpreted by the engine: nothing in a package is executable.
* `weapons`, `enemies` and `player.loadout` are optional, so parkour / collect / time-trial games need no weapons.
* Visual blocks (stage 3) add `if` (`cond`: `compare` variable/coins/score/health/timer, or `touching`), `repeat`
  (1–100), `wait` (0.1–600 s), `set_var` / `change_var` on `variables: [{name, value, show}]`, `move_by`, `teleport`
  and the event `every` (≥ 0.5 s). Messages can use `{name}`, `{koin}`, `{skor}`, `{waktu}`, `{nyawa}`.
  The engine runs each rule as a bounded thread: depth ≤ 6, ≤ 200 actions per rule, ≤ 2000 actions per frame,
  ≤ 64 threads — a heavy rule spreads over frames instead of freezing the game.

* Units are metres, Y is up, `yaw` is in degrees clockwise from north (−Z).
* Blocks are axis-aligned boxes. Materials: `asphalt concrete container roof metal wood sandbag brick dirt paint hazard
  lamp glass water` (procedural textures with normal maps; `color` tints them).
* Enemies with `y > 0.3` or `static: true` hold position (towers, rooftops); others patrol and path-find on the ground.
* Limits: 5000 blocks, 200 enemies.

## Player comfort features
Third-person camera with zoom (`I` / `O`, mouse wheel when no weapon, 🔍 buttons on touch; weapon-less games start in
third person), collision-aware so it never looks through walls; the player's own blocky character (`avatar.js`) with
walk animation and 5 emotes (`G` / 😀: Lambai, Joget, Tepuk tangan, Hore, Duduk); local best time per game and badges
(first win, flawless, all coins, 5 headshots, under a minute) shown on the win screen.

Studio custom objects: multi-select (Shift+click / "Pilih banyak"), groups that move/rotate/duplicate together,
"⭐ Simpan jadi benda buatan" → reusable custom objects in the hotbar ("Buatanku", kept on the device, across games).

## Engine features
Hitscan ballistics with spread/bloom, recoil, damage fall-off and head/body/leg multipliers; ADS and scoped zoom with
sway (Shift holds breath); reload/bolt timings; AABB collision with step-up stairs; enemy perception (view cone,
line-of-sight, awareness build-up, hearing gunshots/sprinting), A* navigation, strafing, bursts, sniper glint; real
cover (enemy bullets are raycast too); decals, particles, tracers, muzzle flashes; spatial synthesised audio with
echo; directional damage indicators; keyboard/mouse with pointer lock and full touch controls (tablets/phones);
quality presets.

## In the apps
* **Desktop**: Play (game details / library) downloads the approved package (RLS + SHA-256 check), serves the bundled
  player on a loopback-only port with a per-run secret path (`features/play/GamePlayer`) and opens the browser
  (JavaFX WebView has no WebGL).
* **Android**: Play asks the C++ core for a 10-minute signed URL (`games.package_url`), then `PlayerActivity` runs the
  player from `assets/play` in a full-screen WebView on a private origin; only the package is fetched from the network.
* Both record a play (`record_play`). The player files are copied from `web/play` at build time (Gradle).

## BLOXA Studio (`web/studio/`)
No-code editor (design: `docs/superpowers/specs/2026-12-01-bloxa-studio-design.md`). Big 3D viewport, object hotbar,
right panel with **Sifat** (properties) and **Aturan** (when… then… rules), world settings when nothing is selected.
Place (click), drag to move, arrows / size handles, rotate 90°, duplicate, undo/redo, autosave, **Coba main** (the
real player embedded via `play/?embed=1` + postMessage), **Simpan** (.bloxa download), **Unggah** (Desktop only:
`POST api/upload` on the loopback server → create game if needed → next version → moderator review).
**Templates** (stage 2, `web/studio/js/templates.js`): Dunia kosong, Parkour, Buru Koin, Balap Waktu, Arena Tembak,
Cari Harta, Bertahan Hidup — generators of ordinary projects. **🧩 Blok kode** (stage 3, `web/studio/js/blocks.js`):
drag-and-drop block workspace; every stack under a KETIKA hat is a rule in the same `rules` data. Rules with control
blocks show read-only in the Aturan panel with "Buka di Blok kode".
Desktop: **Create** (formerly "Developer") → **Buka BLOXA Studio** or **Edit di Studio** on a game (opens its newest package).
Android/tablets: **Create → Buka BLOXA Studio** (or **Edit di BLOXA Studio** on a game) opens `StudioActivity`, a
full-screen WebView serving `assets/studio` + `assets/play` on a private origin. Touch UI: tap an item then tap the
world to place, tap to select, drag a selected object or its (larger) arrows, one finger turns the camera, two fingers
pan/zoom; the panel becomes a drawer (☰) on narrow screens. Save uses the Android file picker and Unggah goes through
the C++ core (`dev.publish_package`: create game if needed → next version → storage upload → submit). Editing an
existing game downloads its newest package via `dev.latest_package_url` (signed URL, SHA-256 checked).
Standalone: `cd web && python -m http.server 8080` → `http://localhost:8080/studio/` (everything but Unggah).

## Publishing a game
Since migration 0012 every account can create games (limit 100, no developer application). Desktop → Create →
menu Create → New game (or BLOXA Studio) → upload the `.bloxa` → a moderator approves it in Admin → it appears in Discover on both apps.

**Deleting a game:** Create → game → Hapus (Desktop list or Manage page; Android Manage game) → type the exact title.
The `delete-game` Edge Function calls `public.delete_game` as the user (owner or admin; a game removed by moderation
or with an open report can only be deleted by an admin), which deletes the game and everything that references it,
then empties its Storage folders (`game-packages/<id>/`, `game-media/<id>/`). This frees a slot of the 100-game limit.

## Multiplayer (rooms)
`manifest.max_players` 2–8 (Studio: Dunia → Pemain) turns on shared rooms for a **published** game played in the
Desktop or Android app with a signed-in account:
* The player joins the Supabase Realtime **private** channel `game:<game id>:<room>` (room 1, 2, … — the next room is
  used when one is full; at most 50 rooms) with the user's JWT (Desktop: loopback `api/session?game=<id>`, same-origin
  only and only for the game being served; Android: `BloxaHost.session()` → C++ op `auth.realtime`).
* Presence = who is in the room (key = user id, meta = username). Broadcast event `s` ≈5×/s while moving (plus a
  keep-alive every 2.5 s): position, yaw, speed, crouch, emote, dead flag. Others are drawn as avatars with name
  tags and smoothed between updates.
* Each player still runs their own copy of the world (coins, doors, enemies, logic are local; no PvP).
* Authorization: migration 0014 policies on `realtime.messages` (`private.can_join_game_room`): active account +
  well-formed topic of a published game.
* Studio test play and the website stay offline (single-player).
* Code: `web/play/js/net.js`.

### Safe chat (text only)
* Enter / T (or the 💬 button) opens chat; Esc closes. Max 120 characters.
* Players never broadcast chat themselves: the player calls `public.send_chat(game, room, text)` (PostgREST, user JWT).
  The server checks active account + published game + mute + rate limit (6 per 15 s), **censors** bad words with
  `***` (`private.chat_terms`, normalized so `4nj1ng`, `anjiiing`, `f.u.c.k` are caught; short words only as whole words
  so `pantai`, `asuransi` stay clean), hides phone numbers (8+ digits) and links, then sends the message with
  `realtime.send` to the private topic `chat:<game id>:<room>`. Players may only **read** that topic (migration 0015).
* Strikes for bad words: 1st = warning, 2nd = chat muted **1 hour**, 3rd and later = muted **4 hours**; strikes are
  forgotten after 24 h without a new one. Messages are kept 7 days as evidence for reports.
* Click a name → 🚩 Laporkan (reason; goes to Admin → user reports with the message and recent lines) or 🚫 Blokir
  (existing `blocked_users`; their messages are hidden). A safety tip is shown the first time chat opens.
* `private.text_is_clean` (usernames, bios, AI prompts…) uses the same word list.
* **No voice chat** (child safety: it would mean recording children's voices, and filters cannot catch grooming).

## Not yet
Shared world state between players (coins, enemies), custom textures/models/audio from the package (paths are
validated but the player uses its built-in presets).
