# BLOXA V2 — Database Schema

Canonical source: `backend/supabase/migrations/*.sql` (applied to project `kccybeynaodahixmjrzw`, PostgreSQL 17).
This document summarizes; the SQL wins on any disagreement.

| # | Migration | Contents |
|---|---|---|
| 0001 | foundation | `private` schema, enums, text filter, rate limiter, `profiles`, `user_settings`, `account_status`, `wallets`, signup trigger, `username_available`, `get_my_account` |
| 0002 | social | `friendships`, `blocked_users`, `notifications` (+Realtime), friend/block/notification RPCs |
| 0003 | games_and_developers | developer program, games, versions, publications, assets, tags, favorites, reviews, daily stats, publishing RPCs |
| 0004 | avatar_and_marketplace | `avatar_catalog`, `avatar_inventory`, `avatar_equipment`, `marketplace_items`, `marketplace_transactions`, `credit_rewards`, ledger + purchase/reward/equip RPCs |
| 0005 | moderation | `user_reports`, `game_reports`, `moderation_actions`, `moderation_logs` (append-only), report & staff RPCs |
| 0006 | storage | buckets `profile-assets`, `avatar-assets`, `game-media`, `game-packages` + policies |
| 0007 | reference_data | categories, rewards, starter avatar catalog, store listings |
| 0008 | fk_indexes | covering indexes flagged by the performance advisor |
| 0009 | games_trigger_forbidden | non-developer game insert returns `FORBIDDEN` (found by tests) |
| 0010 | daily_reward_already_claimed | second daily claim returns `REWARD_LIMIT_REACHED` (found by tests) |
| 0011 | anon_developer_credit | anonymous visitors see `id, username, display_name` of published developers only (found by REST probe) |

## Tables

Legend — **R**: who can read (RLS) · **W**: what clients may write directly (column grants). "RPC" = only via functions.

### User system
| Table | Key columns | R | W |
|---|---|---|---|
| `profiles` | `id` PK→`auth.users`, `username` (unique, case-insensitive, `^[A-Za-z0-9_]{3,20}$`), `display_name` (1–32), `avatar_url` (must be own `profile-assets` folder), `bio` (≤200) | authenticated: all; anon: `id,username,display_name` of published developers | own row: `username`, `display_name`, `avatar_url`, `bio` (text-filtered, username change ≤2/day) |
| `user_settings` | `user_id` PK, `theme`, `language`, `allow_friend_requests`, `notify_*` | own | own: all listed columns |
| `account_status` | `user_id` PK, `state` (active/suspended/banned), `staff_role` (moderator/admin), `suspended_until`, `reason` | own, staff | none (RPC: `moderate_user`, `set_staff_role`) |
| `wallets` | `user_id` PK, `balance ≥ 0`, `lifetime_earned` | own | none (ledger RPCs only) |

### Social
| Table | Notes | R | W |
|---|---|---|---|
| `friendships` | unique unordered pair index, `status` pending/accepted | either party | RPC |
| `blocked_users` | PK (blocker, blocked) | blocker | RPC |
| `notifications` | `kind` enum-checked, `payload` jsonb, `read_at` | own | delete own; RPC `mark_notifications_read` |

### Games & developers
| Table | Notes | R | W |
|---|---|---|---|
| `developer_profiles` | application status pending/approved/rejected/revoked | own, staff, approved=public to authenticated | own approved: `studio_name`, `about`, `website` |
| `developer_permissions` | `can_publish`, `can_upload_assets`, `max_games` | own, staff | none |
| `game_categories` | slug, name, sort_order | everyone | none |
| `games` | `status` draft/pending/published/rejected/removed, counters, generated `rating_avg`, unique `slug` | published=everyone; own; staff | developer: insert `title, description, category_id` (forced draft, quota); update those + `thumbnail_url` (own game-media folder); delete own draft/rejected |
| `game_versions` | `version_label` semver, package path/sha256/size, manifest, status | approved+published=everyone; own; staff | own: insert label/changelog; update changelog while draft/rejected |
| `game_publications` | review queue, one pending per game | own, staff | RPC |
| `game_assets` | thumbnail/screenshot/package, path under `<game_id>/` | public media of published games; own; staff | own with upload permission |
| `game_tags` | ≤8 per game, text-filtered | like games | own |
| `game_favorites` | PK (user, game) | own | own (published games only) |
| `game_reviews` | 1 per user per game, rating 1–5, text-filtered, rate-limited | published games=everyone | own (not on own game) |
| `game_daily_stats` | plays/favorites per day (aggregate only) | game owner, staff | none |

### Avatar & marketplace
| Table | Notes | R | W |
|---|---|---|---|
| `avatar_catalog` | `slot`, `rarity`, vector `appearance` {shape, primary, secondary} | everyone (active) | none |
| `avatar_inventory` | PK (user, item), `source` | own | none |
| `avatar_equipment` | PK (user, slot), FK to own inventory | authenticated | RPC `equip_item`/`unequip_slot` |
| `marketplace_items` | official listings, price, window | everyone (listed) | none |
| `marketplace_transactions` | signed `amount`, `balance_after`, unique (user, idempotency_key) | own | none |
| `credit_rewards` | approved reward definitions, `daily_cap` | authenticated | none |

### Moderation
| Table | Notes | R | W |
|---|---|---|---|
| `user_reports`, `game_reports` | reason enum, status open/reviewing/resolved/dismissed | reporter (own), staff | RPC `report_user`/`report_game` (≤10/h) |
| `moderation_actions` | warn/suspend/ban/restore/remove_game/restore_game | target user, staff | RPC |
| `moderation_logs` | append-only audit (trigger blocks UPDATE/DELETE) | staff | written by RPCs |

### Private schema (not exposed by the API)
`private.blocked_terms` (moderator-maintained filter list), `private.rate_limits` (fixed windows), helper
functions (`is_active`, `is_staff`, `is_developer`, `owns_game`, `apply_credit_change`, …).

## Storage
| Bucket | Public | Limit | Write rule |
|---|---|---|---|
| `profile-assets` | yes | 2 MB, png/jpeg/webp | `<auth.uid()>/…`, active accounts |
| `avatar-assets` | yes | 5 MB | staff tooling only (service role) |
| `game-media` | yes | 5 MB, png/jpeg/webp | `<game_id>/…` for the game's developer with upload permission |
| `game-packages` | no | 50 MB, zip | `<game_id>/*.bloxa`; immutable once submitted/approved; readable by owner, staff, and everyone for approved versions of published games |
