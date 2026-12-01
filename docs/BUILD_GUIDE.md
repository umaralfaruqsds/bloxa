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
./gradlew test          # 51 unit, contract and design-token tests
./gradlew screenshots   # renders every screen OFF-SCREEN (no window) against contract fixtures -> build/screenshots/*.png
./gradlew run           # launch from source
./gradlew dist          # -> ../dist/desktop/BLOXA-Desktop.jar + ../dist/desktop/BLOXA-Desktop/BLOXA-Desktop.exe
```
`dist` runs `fatJar` (JavaFX for the build OS inside the JAR, plus `bloxa-client.env` = URL + publishable key from
`.env`; the build refuses secret/service keys), renders the `.ico` from the vector mark, then `jpackage --type
app-image` with a trimmed runtime. The `BLOXA-Desktop` folder is self-contained: copy it anywhere and run the EXE —
no Java or JavaFX installation needed.

* **Installer** — `./gradlew packageInstaller dist` builds `dist/desktop/installer/BLOXA-Desktop-2.0.0.exe`
  (per-user install, Start-menu entry, desktop shortcut). Requires **WiX Toolset 3.x** on `PATH`
  (`winget install WiXToolset.WiXToolset`). CI's `desktop-windows` job builds it on `windows-latest`, which has WiX.
* **Verify a package without opening a window** — `BLOXA-Desktop.exe --self-check report.txt` (or
  `java -jar BLOXA-Desktop.jar --self-check`): checks JavaFX, bundled resources, configuration and an HTTPS read from
  the backend; exit code 0 = healthy.

## 4. Android C++ core — host unit tests
Any C++17 compiler. Without CMake (Linux, macOS or WSL — e.g. `wsl sh scripts/run-native-tests.sh` on Windows):
```
sh scripts/run-native-tests.sh       # 14 test groups, 553 checks
```
With CMake (what CI runs):
```
cmake -S android/native -B build/native -DCMAKE_BUILD_TYPE=Release
cmake --build build/native --config Release
ctest --test-dir build/native -C Release --output-on-failure
```

## 5. Android APK
Requires Android SDK (platform 35), NDK `27.2.12479018`, CMake `3.22.1` and `android/local.properties`
(`sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk` — forward slashes) or `ANDROID_HOME`.
```
cd android
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew dist              # release (R8-minified, resources shrunk) -> ../dist/android/BLOXA-Android.apk
adb install -r ../dist/android/BLOXA-Android.apk
```
ABIs: `arm64-v8a`, `armeabi-v7a`, `x86_64`. **Signing:** put `storeFile`, `storePassword`, `keyAlias`, `keyPassword`
in `android/keystore.properties` (git-ignored) or set `BLOXA_KEYSTORE`, `BLOXA_KEYSTORE_PASSWORD`, `BLOXA_KEY_ALIAS`,
`BLOXA_KEY_PASSWORD`. Without them the release APK is signed with the local **debug** key — installable for testing
and sideloading, not for store distribution (the build prints a warning).

## 6. Regenerating shared assets
```
node scripts/generate-android-tokens.mjs   # colors.xml from shared/design/tokens.json
node scripts/generate-android-icons.mjs    # vector drawables from desktop Icons.java
node scripts/generate-android-brand.mjs    # launcher icon, monochrome icon and in-app mark
```

## 7. Everything
`pwsh scripts/build-all.ps1` — runs every step available on the machine and prints a pass/fail summary.
CI (`.github/workflows/ci.yml`) runs contracts, desktop tests, Windows packaging + screenshots, native tests and the
APK build on every push/PR.
