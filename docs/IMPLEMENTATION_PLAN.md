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

## Phase 4 — Android C++ core ⚠️ Written, not yet compiled here
`android/native`: models, client, auth, cache, services, renderer, dispatch facade; `android/tests/native_tests.cpp`
(12 test groups incl. shared fixtures/errors/endpoints/golden). **Blocker:** no working C++ compiler on this machine
(see "Blockers"). CI job `native` builds and runs it on Ubuntu.

## Phase 5 — Desktop Java core ✅ Verified
`./gradlew test`: **46/46 pass**. `fatJar` builds; app launched and rendered the login screen.

## Phase 6 — Auth & cross-platform profiles ✅ (Desktop verified, Android pending compile)
Same sign-up/sign-in/refresh semantics, same `get_my_account`, same profile PATCH, same cache keys.
Not yet exercised: an end-to-end run with a real account (needs a test account in the project — see blockers).

## Phase 7 — Discovery, library, publishing ✅ backend + Desktop; Android: browse/detail/library/apply
Publishing UI (package submit, thumbnails, analytics) is on Desktop; Android lists developer games and links to Desktop.
**Not implemented:** the game runtime (V2.1, architecture in ARCHITECTURE.md).

## Phase 8 — Avatar, inventory, marketplace ✅
Server-authoritative ledger, idempotent purchases, daily reward, shared vector avatar renderer (golden-tested on Desktop).

## Phase 9 — Social, moderation, security ✅ backend; clients have friends/block/report/notifications
**Not implemented:** staff moderation console UI (RPCs exist), Realtime websocket on Desktop (polls every 30 s).

## Phase 10 — Integration, builds, docs ⚠️
Docs complete. Desktop build verified. APK build **not run** (no Android SDK/NDK). Native tests **not run** locally.

## Blockers (exact)
1. **C++ compiler** — `C:\Program Files (x86)\Microsoft Visual Studio\18\BuildTools` has no `cl.exe` and no Windows SDK.
   A portable llvm-mingw toolchain was downloaded to the session scratchpad, but running it was blocked by the
   permission policy. Fix: allow running it, or install the VS "Desktop development with C++" workload, then
   `cmake -S android/native -B build/native && cmake --build build/native && ctest --test-dir build/native`.
2. **Android SDK/NDK** — not installed. Install via Android Studio (SDK 35, NDK 27.2.12479018, CMake 3.22.1), then
   `cd android && ./gradlew assembleDebug`.
3. **GitHub** — no GitHub connector/CLI available in this session; repo is local with commits. Push with
   `git remote add origin <url> && git push -u origin main`; CI then builds everything.
4. **End-to-end with real accounts** — Supabase email confirmation is on; creating real test users in the project
   needs the owner's decision (use a dedicated test project or disable confirmations temporarily).
5. **Legal/parental review** before any public release (SECURITY.md).

## Next steps (V2.1)
Scene runtime (shared C++), Desktop Realtime subscriber, staff console, image moderation, Android publishing
screens, jpackage installer in CI, Android instrumentation tests on an emulator.
