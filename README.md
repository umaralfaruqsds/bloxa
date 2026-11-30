# BLOXA V2

A safe, original game platform with **one Supabase backend**, **one API contract** and **two independent apps**:
an Android app whose logic is C++ (NDK) and a Java/JavaFX desktop app. One account works on both.

| Path | What |
|---|---|
| `backend/supabase/` | PostgreSQL migrations (RLS, RPCs, storage), Edge Function, seed, config |
| `backend/tests/` | RLS / business-rule test suite (67 checks, self-rolling-back) |
| `shared/contracts/` | JSON Schemas, error table, endpoint list, avatar render spec, fixtures — the integration point |
| `android/native/` | C++17 core: Supabase client, auth, cache, services, avatar renderer, dispatch facade |
| `android/jni/` | the only JNI glue (TLS transport + Keystore storage + entry point) |
| `android/app/` | Android UI (Java Views) on top of the C++ core |
| `desktop/` | JavaFX desktop app (Gradle) |
| `docs/` | [Architecture](docs/ARCHITECTURE.md) · [Schema](docs/DATABASE_SCHEMA.md) · [API](docs/API_REFERENCE.md) · [Security](docs/SECURITY.md) · [Build](docs/BUILD_GUIDE.md) · [Plan & status](docs/IMPLEMENTATION_PLAN.md) |

## Quick start
```
cp .env.example .env                 # Supabase URL + PUBLISHABLE key only
cd desktop && ./gradlew run          # desktop app
cd android && ./gradlew assembleDebug  # needs Android SDK + NDK
```

## Verified status
* Backend: 11 migrations live; 67/67 RLS & business-rule checks pass; public REST reads verified.
* Contracts: all schemas + fixtures validate (Ajv).
* Desktop: 46/46 tests pass; runnable JAR builds and launches.
* Android C++ core & APK: written, **not yet compiled on this machine** (no C++ toolchain / Android SDK) — see
  [Implementation plan → Blockers](docs/IMPLEMENTATION_PLAN.md#blockers-exact). CI builds both.

## Safety
No private chat or voice, no real money, data-only game packages reviewed by moderators, block/report everywhere.
Public launch requires legal and parental-consent review — see [SECURITY.md](docs/SECURITY.md).
