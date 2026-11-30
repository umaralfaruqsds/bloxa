# BLOXA V2 — Build Guide

## 0. Configure (once)
```
cp .env.example .env      # set BLOXA_SUPABASE_URL and BLOXA_SUPABASE_PUBLISHABLE_KEY (publishable key ONLY)
```
Both apps read `.env` from the repo root (Desktop: working directory or any parent; Android: at build time into
`BuildConfig`). Environment variables override the file.

## 1. Contracts
```
cd scripts/contracts && npm ci && node validate.mjs
```

## 2. Backend (Supabase)
Migrations: `backend/supabase/migrations/` (already applied to the BLOXA project).
* Local stack: `supabase start` from `backend/` (Supabase CLI + Docker), then `supabase db reset` applies
  migrations + `seed/seed.sql`.
* Remote: `supabase link --project-ref <ref>` then `supabase db push`.
* Tests: run `backend/tests/rls_behaviour_tests.sql` in the SQL editor (or `psql`). It always ends with
  `ERROR: BLOXA_TESTS_PASSED: <n> checks` and rolls back everything.
* Edge Function: `supabase functions deploy grant-reward --no-verify-jwt` and
  `supabase secrets set REWARD_SERVER_SECRET=<≥32 random chars>`.

## 3. Desktop (Java 17)
```
cd desktop
./gradlew test          # 46 unit/contract tests
./gradlew run           # launch
./gradlew fatJar        # build/libs/bloxa-desktop-2.0.0-all.jar  ->  java -jar …
```
Windows installer (optional): `jpackage --input build/libs --main-jar bloxa-desktop-2.0.0-all.jar
--main-class com.bloxa.app.Launcher --name BLOXA --type msi` (needs WiX Toolset).

## 4. Android C++ core — desktop unit tests
Any C++17 compiler (MSVC 2022+ with the "Desktop development with C++" workload + Windows SDK, clang, or GCC):
```
cmake -S android/native -B build/native -DCMAKE_BUILD_TYPE=Release
cmake --build build/native --config Release
ctest --test-dir build/native -C Release --output-on-failure
```

## 5. Android APK
Requires Android SDK (platform 35), NDK `27.2.12479018`, CMake `3.22.1` (install via Android Studio SDK Manager or
`sdkmanager "platforms;android-35" "ndk;27.2.12479018" "cmake;3.22.1"`), and `ANDROID_HOME` or `android/local.properties`.
```
cd android
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 6. Everything
`pwsh scripts/build-all.ps1` — runs every step available on the machine and prints a pass/fail summary.
CI (`.github/workflows/ci.yml`) runs contracts, desktop, native tests and the APK build on every push/PR.
