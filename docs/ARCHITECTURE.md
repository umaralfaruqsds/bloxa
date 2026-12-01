# BLOXA V2 — Architecture

**One database. One API contract. One account system. Two independent apps.**

```
        ┌───────────────────────────┐            ┌───────────────────────────┐
        │  BLOXA Android            │            │  BLOXA Desktop            │
        │  Java UI (Activity/Views) │            │  JavaFX UI                │
        │        │ NativeBridge     │            │        │                  │
        │  ┌─────▼──────────────┐   │            │  ┌─────▼──────────────┐   │
        │  │ C++ core (libbloxa)│   │            │  │ Java core          │   │
        │  │ auth · http · json │   │            │  │ auth · http · json │   │
        │  │ cache · services   │   │            │  │ cache · services   │   │
        │  └─────┬──────────────┘   │            │  └─────┬──────────────┘   │
        │   JNI: TLS socket +       │            │   java.net.http           │
        │   Keystore storage only   │            │   DPAPI session store     │
        └────────┼──────────────────┘            └────────┼──────────────────┘
                 │      same endpoints, JSON names, errors │
                 └──────────────────┬──────────────────────┘
                                    ▼
             ┌──────────────────────────────────────────────┐
             │ Supabase project (single source of truth)    │
             │ Auth · PostgREST · RLS · RPCs · Storage ·    │
             │ Realtime · Edge Function (grant-reward)      │
             └──────────────────────────────────────────────┘
                                    ▲
                     shared/contracts (JSON Schema, error table,
                     endpoint list, avatar render spec, fixtures)
```

## The contract is the integration point

`shared/contracts/` is the only place API shapes are defined. Both clients consume it **mechanically**, not by copy:

| Contract file | Desktop (Java) | Android (C++) |
|---|---|---|
| `common/error-codes.json` | packaged into the JAR by Gradle, loaded by `ErrorMapper` | embedded at build time by CMake, loaded by `ErrorMapper` |
| `common/queries.json` | `Endpoints` constants; `ErrorAndEndpointContractTest` fails on drift | `api::all_endpoints()`; `endpoints_match_shared_contract` fails on drift |
| `avatars/avatar-render-spec.json` | `AvatarRenderSpec` (golden-tested) | `avatar::render` (same golden test) |
| `fixtures/**` | `ContractFixturesTest` round-trips every fixture | `every_fixture_round_trips_through_cpp_models` |
| `*.schema.json` | typed records (Jackson, snake_case) | typed structs (nlohmann/json) |

`scripts/contracts/validate.mjs` validates every fixture against its schema (Ajv, JSON Schema 2020-12). Three fixtures
(`live_*`) were captured verbatim from the deployed RPCs, so the contracts are checked against real server output.

Changing a field = edit the schema + fixture → both test suites fail until both clients are updated.

## Backend (Supabase)

* **Schema**: 11 SQL migrations in `backend/supabase/migrations/` (canonical). See `DATABASE_SCHEMA.md`.
* **Identity**: `profiles.id = auth.users.id`. A trigger on `auth.users` creates `profiles`, `user_settings`,
  `account_status`, `wallets` and default avatar items atomically on sign-up. No password table exists.
* **Authorization**: RLS on every table + explicit column-level `GRANT`s (clients can only write the columns
  listed in `DATABASE_SCHEMA.md`). Every state transition with business rules (friendship, purchase, rewards,
  publishing, moderation) is a `SECURITY DEFINER` RPC that re-checks the caller. Helpers live in schema `private`,
  which PostgREST does not expose.
* **Errors**: RPCs raise `SQLSTATE P0001` with `MESSAGE = <BLOXA code>` and `DETAIL = <human text>`; both clients
  normalize every Supabase error shape into `{"error":{"code","message"}}` with the same table.
* **Economy**: server-authoritative ledger (`marketplace_transactions`) with row-locked, idempotent
  `private.apply_credit_change`. Clients have no write privilege on `wallets`.
* **Realtime**: `notifications` is in the `supabase_realtime` publication (RLS-filtered). Desktop currently polls
  every 30 s; a websocket subscriber is listed in the implementation plan.
* **Edge Function** `grant-reward`: lets trusted game servers grant approved rewards using a shared secret;
  fails closed (503) until `REWARD_SERVER_SECRET` is set.

## Android

* **C++ owns the application logic** (`android/native`): models, Supabase client, auth with single-flight token
  refresh, error mapping, offline cache, all domain services, avatar rendering, and an `App::dispatch(op, json)`
  facade.
* **JNI glue is deliberately tiny** (`android/jni/bloxa_jni.cpp`), and documented here:
  1. `NativeBridge.init/call` — Java → C++, one string-in/bytes-out entry point.
  2. `PlatformHttp.send` — C++ → Java, moves bytes over TLS with `HttpURLConnection` (Android system trust store).
     Rationale: shipping OpenSSL+libcurl per ABI adds ~3 MB/ABI and a TLS stack to patch; the platform stack is
     maintained by Android. It does not interpret responses.
  3. `SecureStore.load/save/clear` — C++ → Java, AES-256-GCM with a non-exportable Android Keystore key.
  JSON and bodies cross JNI as `byte[]` (JNI "modified UTF-8" would corrupt emoji).
* **UI** is programmatic Java Views: `ui/MainActivity` (edge-to-edge shell, bottom navigation, back stack, sheets,
  toasts, state restore) plus screen classes `AuthScreens`, `PlayScreens`, `StyleScreens`, `SocialScreens`,
  `AccountScreens`, all rendering JSON returned by C++. The only Java-side I/O besides the JNI glue is downloading
  game thumbnails for display (`CoverView`). No API networking, JSON contract parsing
  beyond display, or business rules live in Java.

## Desktop

`desktop/` — Java 17, JavaFX 21, Gradle, Jackson, `java.net.http`. Packages: `app` (composition root),
`core` (config, errors), `networking`, `authentication`, `serialization`, `models`, `storage` (DPAPI session,
atomic cache), `services`, `features/avatar`, `ui` (shell, auth, design-system components) + `ui/screens`.
UI is code-built JavaFX styled by one stylesheet; packaged as a self-contained Windows app image (`jpackage`, trimmed
runtime, JavaFX inside the app JAR) with client config (URL + publishable key only) bundled at build time.

## Cross-platform consistency & sync

* Same UUID identity, same tables, same RPCs. A profile saved on Android is the row Desktop reads next.
* Each client caches **non-secret** reads per user (`<data>/cache/<user_id>/<key>.json`, envelope
  `{"saved_at","data"}`, identical format). Strategy: network-first; on `NETWORK_ERROR` show the cached copy with an
  "offline" banner; every successful write invalidates the affected keys (`my_account`, `friends`, `library`,
  `inventory`, `equipment`, ...). Writes are never queued offline (avoids conflicting economy actions).
* Writes are atomic (temp file + rename); a failed write never corrupts the previous entry; sign-out wipes the
  user's cache.

## Publishing

```
player ─apply_for_developer─▶ developer_profiles(pending) ─staff review─▶ developer_permissions(can_publish)
developer ─insert games (forced draft)─▶ insert game_versions ─upload .bloxa to game-packages/<game>/…
          ─submit_game_version─▶ server validates path, size, manifest ─▶ game_publications(pending), game pending
staff ─review_publication─▶ approved: version approved, game published, developer notified
                           rejected: version rejected, developer notified with note
```

Submitted/approved packages are **immutable** in storage (policy `package_is_locked`), so players get exactly what
moderators approved. Anyone may download only *approved versions of published games* (signed URLs).

## Game packages

A `.bloxa` file is a ZIP containing `manifest.json` (`shared/contracts/games/game-package-manifest.schema.json`),
`scenes/*.json` and media (`textures/*.png|webp`, `audio/*.ogg`, `models/*.glb`).

* **Data only in V2.** `runtime` must be `bloxa-scene-v1`; any `scripts` key, executable or script file
  (`.exe .dll .so .js .lua .py .wasm …`), absolute path or `..` entry is rejected — on the client before upload
  *and* by `private.validate_manifest` on the server.
* **Nothing uploaded is ever executed** by the backend or the apps.
* **Runtime architecture (V2.1, not yet shipped)**: a BLOXA-owned scene player (C++ shared by both platforms)
  that loads declarative scenes into a fixed set of engine components (blocks, spawn points, checkpoints,
  collectibles, timers). Any future scripting will run in a separate, memory-limited WASM sandbox with no
  filesystem/network capabilities and a deterministic API; it requires its own security review before enabling.
  Until then the "Play" buttons are visibly disabled with an explanation — no fake player.
* **Web player (shipped)**: `web/play/` runs `bloxa-scene-v1` packages in the browser (WebGL), same data-only rules.
  See [GAME_RUNTIME.md](GAME_RUNTIME.md). First game: `games/operasi-pelabuhan` (FPS).

## Design system

See **[DESIGN_SYSTEM.md](DESIGN_SYSTEM.md)**. Tokens live once in `shared/design/tokens.json` (near-black charcoal
`#0A0B0F`, graphite surfaces, electric-violet accent `#7B61FF`, cyan secondary `#22D3EE`) and are enforced on both
platforms by `DesignTokensTest`. Icons are an original 24×24 vector set defined once in `desktop/.../ui/Icons.java`
and generated into Android vector drawables; the BLOXA mark is generated for every platform from one geometry.
Game covers without uploaded art are procedural (same algorithm and seed on Desktop and Android). Avatars render from
the shared vector spec behind a pluggable `AvatarRenderer` (2D front view today; a 3D backend can replace it without
touching screens). Every screen has loading, error-with-retry, empty and offline states.
