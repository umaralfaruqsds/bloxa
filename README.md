# BLOXA V2

A safe, original game platform with **one Supabase backend**, **one API contract** and **two independent apps**:
an Android app whose logic is C++ (NDK) and a Java/JavaFX desktop app. One account works on both.

| Path | What |
|---|---|
| `backend/supabase/` | PostgreSQL migrations (RLS, RPCs, storage), Edge Function, seed, config |
| `backend/tests/` | RLS / business-rule test suite (67 checks, self-rolling-back) |
| `shared/design/` | Design tokens shared by both apps |
| `shared/contracts/` | JSON Schemas, error table, endpoint list, avatar render spec, fixtures — the integration point |
| `android/native/` | C++17 core: Supabase client, auth, cache, services, avatar renderer, dispatch facade |
| `android/jni/` | the only JNI glue (TLS transport + Keystore storage + entry point) |
| `android/app/` | Android UI (Java Views) on top of the C++ core |
| `desktop/` | JavaFX desktop app (Gradle) |
| `web/play/` | Scene player for `bloxa-scene-v1` games (browser, WebGL) — see [Game runtime](docs/GAME_RUNTIME.md) |
| `games/` | Game package sources (data only); `node scripts/pack-game.mjs games/<name>` builds the `.bloxa` |
| `web/studio/` | BLOXA Studio (no-code editor, templates, blocks, custom objects, 🤖 AI helper — see [Studio AI](docs/STUDIO_AI.md)) |
| `docs/` | [Architecture](docs/ARCHITECTURE.md) · [Design system](docs/DESIGN_SYSTEM.md) · [Schema](docs/DATABASE_SCHEMA.md) · [API](docs/API_REFERENCE.md) · [Security](docs/SECURITY.md) · [Build](docs/BUILD_GUIDE.md) · [Plan & status](docs/IMPLEMENTATION_PLAN.md) |

## Quick start
```
cp .env.example .env                 # Supabase URL + PUBLISHABLE key only
cd desktop && ./gradlew run          # desktop app
cd android && ./gradlew assembleDebug  # needs Android SDK + NDK
```

## Distributables
```
cd desktop && ./gradlew dist     # dist/desktop/BLOXA-Desktop/BLOXA-Desktop.exe (self-contained) + BLOXA-Desktop.jar
cd android && ./gradlew dist     # dist/android/BLOXA-Android.apk
```
`dist/` is git-ignored. Installer and release signing: see [Build guide](docs/BUILD_GUIDE.md).

## Verified status
* Backend: 11 migrations live; 67/67 RLS & business-rule checks pass; public REST reads verified.
* Contracts & design: all schemas + fixtures validate (Ajv); one token file drives both apps ([Design system](docs/DESIGN_SYSTEM.md)).
* Desktop: 51/51 tests; every screen rendered off-screen and reviewed; packaged EXE self-check healthy against the live backend.
* Android: C++ core 14/14 test groups (553 checks); release APK builds, signs and lints clean.
  **Not yet run on a device/emulator** — none available on this machine. See
  [Implementation plan → Blockers](docs/IMPLEMENTATION_PLAN.md#blockers-exact).

## Safety
No private chat or voice, no real money, data-only game packages reviewed by moderators, block/report everywhere.
Public launch requires legal and parental-consent review — see [SECURITY.md](docs/SECURITY.md).
