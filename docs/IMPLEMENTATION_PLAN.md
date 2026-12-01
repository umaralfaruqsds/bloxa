# BLOXA V2 — Implementation Plan & Status

Status as of 2026-11-30. "Verified" means a command was actually run and passed on this machine or against the
live Supabase project.

## Phase 1 — Inspection & architecture ✅
* No prior BLOXA V2 repository existed; inputs were `bloxa_legacy_mysql_structure_only.sql` (legacy PHP/MySQL
  schema, structure only) and an empty Supabase project. Repo created at `Documents/BLOXA`.
* Legacy concepts carried forward: users→profiles+auth, wallets/coin_log→wallets+ledger, user_items/user_equip→
  avatar inventory/equipment, dm_blocks→blocked_users, dev_log→moderation_logs, rate_limits→private.rate_limits.
  Dropped by design: DMs and group chat (child safety), AI moderation tables, plaintext IP logging, legacy
  `password_hash` (users must re-register or be migrated through Supabase Auth's import tooling with consent).
* Tooling found: Git, Node 26, JDK 17, CMake 4.4. Missing: Gradle (downloaded wrapper), Android SDK/NDK, a usable
  MSVC compiler (Build Tools present but without the C++ toolset/Windows SDK), GitHub CLI / GitHub connector.

## Phase 2 — Contracts & schema ✅ Verified
26 JSON Schemas, error table (17 cases), endpoint list, avatar render spec, 13 fixtures (3 captured live).
`node validate.mjs` passes. 11 migrations applied.

## Phase 3 — Auth, RLS, Storage ✅ Verified
Signup trigger, RLS + column grants, RPCs, 4 buckets + policies, Edge Function deployed (fails closed).
`rls_behaviour_tests.sql`: **67/67 checks pass**. REST probes with the publishable key pass for public reads.
Tests found and fixed 3 real defects (migrations 0009–0011).

## Phase 4 — Android C++ core ✅ Compiled & tested (update below)
`android/native`: models, client, auth, cache, services, renderer, dispatch facade; `android/tests/native_tests.cpp`
(originally 12 test groups; now 14). Originally blocked by the lack of a C++ compiler; now built and run with g++ in
WSL (`scripts/run-native-tests.sh`) and compiled for 3 Android ABIs by the NDK. CI job `native` runs it on Ubuntu.

## Phase 5 — Desktop Java core ✅ Verified
`./gradlew test`: **46/46 pass**. `fatJar` builds; app launched and rendered the login screen.

## Phase 6 — Auth & cross-platform profiles ✅ (Desktop verified; Android compiled, not device-tested)
Same sign-up/sign-in/refresh semantics, same `get_my_account`, same profile PATCH, same cache keys.
Not yet exercised: an end-to-end run with a real account (needs a test account in the project — see blockers).

## Phase 7 — Discovery, library, publishing ✅ backend + Desktop; Android: browse/detail/library/apply
Publishing UI (package submit, thumbnails, analytics) is on Desktop; Android lists developer games and links to Desktop.
**Not implemented:** the game runtime (V2.1, architecture in ARCHITECTURE.md).

## Phase 8 — Avatar, inventory, marketplace ✅
Server-authoritative ledger, idempotent purchases, daily reward, shared vector avatar renderer (golden-tested on Desktop).

## Phase 9 — Social, moderation, security ✅ backend; clients have friends/block/report/notifications
**Not implemented:** staff moderation console UI (RPCs exist), Realtime websocket on Desktop (polls every 30 s).

## Phase 10 — Integration, builds, docs ✅ (update below)
Docs complete. Desktop build verified. APK build **not run** (no Android SDK/NDK). Native tests **not run** locally.

## V2 visual redesign & packaging (2026-11-30) ✅ Verified unless marked
"Verified" = actually run on this machine.

**Design system** — new identity (near-black/graphite, electric violet `#7B61FF`, cyan `#22D3EE`), single token file
`shared/design/tokens.json`, spec in [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md), 55 original vector icons, new BLOXA mark
generated for desktop window/taskbar icon, Windows `.ico`, Android adaptive + monochrome launcher icons.
`DesignTokensTest` enforces Desktop CSS + Android colors/UI kit = tokens.

**Desktop (JavaFX)** — rebuilt shell (sectioned sidebar that auto-collapses < 1120 px, search with Ctrl+K, credits
chip, notification badge, profile menu, back history, page transitions, reduced-motion support) and every screen:
Welcome / Sign in / Sign up / Recovery (live validation, password visibility, strength meter, loading/error/success),
Home dashboard (welcome + avatar, featured, jump back in, top rated, new releases, categories, activity), Discover,
Game details (version, compatibility, reviews, report), Library (saved / recently viewed), Profile (+ privacy),
Avatar editor (try-on preview, slot picker), **Inventory (new)**, Marketplace (filters, sort, detail modal, two-step
purchase, transaction history), Friends (friends / requests / sent / **blocked + unblock**), Notifications
(categories, unread state, deep links), Developer (stats tiles, new-game modal, store page editor, versions, analytics),
Settings (account, appearance, notifications, privacy, application). In-app modals replace native dialogs.
* `./gradlew test` → **51/51 pass** (46 original + password policy + 4 design-token tests).
* `./gradlew screenshots` → **5/5 pass**: all 11 routes + game details + narrow window + light theme + offline +
  welcome rendered OFF-SCREEN (no window opened) against contract fixtures, asserting no error states; PNGs reviewed.
* `./gradlew dist` → `dist/desktop/BLOXA-Desktop.jar` (15 MB) and `dist/desktop/BLOXA-Desktop/BLOXA-Desktop.exe`
  (self-contained app image, 70 MB with trimmed runtime). `BLOXA-Desktop.exe --self-check`, run from an unrelated
  folder with no `.env`, reported **HEALTHY** (JavaFX present, bundled config, HTTPS read of 8 categories from the
  live Supabase project).

**Android** — C++ core gained `games.recent` (recently viewed kept in the C++ cache, same key/format as Desktop),
`games.version`, `users.blocked` (with profiles), `avatar.render_user`, `dev.versions`, `dev.stats`, `app.clear_cache`
and a shared password policy (`auth.check_password`, enforced in `sign_up`; same rule in the Java `AuthService`).
New Java Views UI: edge-to-edge shell (status/nav bar + keyboard insets), bottom navigation, back stack + system
Back, bottom sheets, toasts, state restore after process death, lifecycle-aware polling, reduced motion, 48 dp
targets and content descriptions; screens Welcome, Sign in, Sign up, Recovery, Home, Discover, Game details, Library,
Profile, Avatar editor, Friends, Notifications, Inventory, Marketplace (+ transactions), Developer, Settings.
* C++ host tests via `scripts/run-native-tests.sh` (g++ 16 in WSL) → **14 groups, 553 checks, 0 failures**. This was
  the first time the C++ core compiled/ran on this machine; it exposed and fixed a missing `#include` in
  `services.hpp` and a broken assertion in `endpoints_match_shared_contract`.
* `./gradlew assembleDebug`, `lintDebug` (0 errors) and `dist` → `dist/android/BLOXA-Android.apk` (5.8 MB, R8-minified;
  `apksigner verify` OK; native libs for arm64-v8a, armeabi-v7a, x86_64; targetSdk 35).
* ⚠️ **Not run on a device/emulator** — no emulator or device is available here (see blockers).

**Shared** — `node validate.mjs` → all contracts valid. No database migrations or RLS changed.

## Blockers (exact)
1. **Android runtime testing** — the SDK has no emulator or system image and no device is connected (`adb devices`
   empty). Fix: plug in a phone with USB debugging and run `adb install -r dist/android/BLOXA-Android.apk`, or install
   an emulator (`sdkmanager "emulator" "system-images;android-35;google_apis;x86_64"`, ~2 GB) and create an AVD.
2. **Windows installer (.exe/.msi)** — needs WiX Toolset 3.x, not installed here. Fix: `winget install
   WiXToolset.WiXToolset`, then `cd desktop && ./gradlew packageInstaller dist`. CI's `desktop-windows` job builds it.
3. **Release signing** — no release keystore exists, so `BLOXA-Android.apk` is signed with the debug key (installable,
   not store-ready). Fix: create a keystore you control and add `android/keystore.properties` (see BUILD_GUIDE §5).
4. **End-to-end with real accounts** — email confirmation is on in the Supabase project; UI flows were verified against
   contract fixtures and public live reads, not a signed-in live account.
5. **GitHub** — repo is local; CI runs once pushed.
6. **Legal/parental review** before any public release (SECURITY.md).

## Next steps (V2.1)
Scene runtime (shared C++) to enable Play, 3D avatar renderer behind `AvatarRenderer`, Android light theme, Desktop
Realtime subscriber, staff console, image moderation, Android publishing screens, instrumentation tests on an emulator.
