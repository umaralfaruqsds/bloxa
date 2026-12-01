# BLOXA V2 — Security & Safety

BLOXA's audience may include minors. **Do not launch publicly before a qualified legal review** (COPPA/GDPR-K/
UK Age Appropriate Design Code or local equivalents, parental-consent flows, terms, privacy policy, moderation
staffing and escalation procedures). This codebase implements safety-by-design foundations, not legal compliance.

## Keys & secrets
* Clients contain only the Supabase URL and the **publishable** key. Both clients refuse to start with an
  `sb_secret_…` key or a JWT whose role is `service_role` (`AppConfig.validateClientKey`, `Config::validate`).
* Local configuration lives in `.env` (git-ignored); `.env.example` documents it. CI uses repository *variables*
  for the publishable values only.
* The service-role key exists only inside the Supabase Edge runtime. `REWARD_SERVER_SECRET` is set with
  `supabase secrets set` and shared only with trusted game servers.

## Authentication & sessions
* Supabase Auth only; passwords are never stored or logged by BLOXA. Minimum password length 10 (`config.toml`;
  set the same in the dashboard: Authentication → Policies).
* Access tokens refresh 60 s before expiry with single-flight refresh; refresh tokens rotate and are persisted
  before use. A rejected refresh signs the user out.
* Session storage: Android — AES-256-GCM with a non-exportable Android Keystore key, excluded from backup;
  Windows — DPAPI (current user). Other desktop OSes: memory only (no plaintext fallback).
* Offline caches contain only non-secret API data, one directory per user, wiped on sign-out.

## Authorization model
* RLS on every table; explicit per-column `GRANT`s; privileged changes only through `SECURITY DEFINER` RPCs that
  re-check `auth.uid()`, account state and role. The Supabase advisor warnings about these RPCs being callable are
  intentional — each function performs its own authorization.
* Clients cannot: change balances, grant inventory, grant themselves developer/staff roles, publish or un-remove
  games, read others' settings/status/wallets/reports, or edit counters/timestamps.
* Banned/suspended accounts can sign in and read, but every write path checks `private.is_active()`.
* Verified by `backend/tests/rls_behaviour_tests.sql` (67 checks, runs in a rolled-back transaction).

## Bootstrapping staff
The first admin must be set by the project owner in the SQL editor:
```sql
update public.account_status set staff_role = 'admin'
where user_id = (select id from auth.users where email = '<email-admin-kamu@contoh.com>');
```
After that, admins use `set_staff_role`. Staff cannot moderate themselves; moderators cannot act on staff.

## Child-safety features (V2)
* **No private messaging, no voice chat, no free-text chat.** Social = friend requests by exact username.
* Profiles expose only username, display name, optional picture (must be uploaded to BLOXA storage — no external
  links) and a 200-character bio. No real names, ages, locations or contact details are collected.
* Anonymous visitors see only the names of developers of published games — never players or reviewers.
* Users can disable friend requests, block, and report players and games; reports go to a staff queue with an
  append-only audit log.
* Text filter on usernames, display names, bios, game titles/descriptions, tags and reviews (moderator-maintained
  `private.blocked_terms`; a word list must be curated before launch).
* Rate limits on friend requests, reviews, reports, purchases, applications and username changes.
* Every developer and every game version is reviewed by staff before players can see it; packages are data-only
  and never executed.
* Virtual credits only: no real money, no cash-out, no trading between users.

## Known gaps before production
1. Curate the blocked-terms list and add server-side image moderation for uploads.
2. Enable leaked-password protection and CAPTCHA on sign-up in the Supabase dashboard.
3. Parental consent / age gate flow (requires legal input).
4. Moderator tooling UI (RPCs exist; there is no staff console yet).
5. Penetration test of RLS and Storage policies by a third party.
