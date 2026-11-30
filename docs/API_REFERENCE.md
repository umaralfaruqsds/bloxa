# BLOXA V2 — API Reference

Base URL: `BLOXA_SUPABASE_URL` (e.g. `https://<ref>.supabase.co`). The exact paths and PostgREST select strings
are in `shared/contracts/common/queries.json` — both clients assert byte-equality with that file.

## Conventions
* Headers: `apikey: <publishable key>` always; `Authorization: Bearer <access_token>` when signed in (never sent
  to `/auth/v1/token`, `/signup`, `/recover`). JSON bodies use `Content-Type: application/json`.
* Field names are snake_case exactly as in `shared/contracts/**/*.schema.json`.
* Timestamps are ISO-8601 with offset; UUIDs are lower-case strings; nullable fields are present with `null`.
* Pagination: `limit` (default 24, max 50) + `offset`; send `Prefer: count=exact` and read the total from
  `Content-Range: 0-23/120`.
* Writes that return rows use `Prefer: return=representation` (PostgREST returns an array; clients take `[0]`).

## Errors
Every failure is surfaced to UI code as:
```json
{ "error": { "code": "INSUFFICIENT_FUNDS", "message": "Not enough credits." } }
```
Codes and the normalization algorithm: `shared/contracts/common/error-codes.json`; 17 executable cases in
`fixtures/errors/error_cases.json`. RPC business errors arrive from PostgREST as
`{"code":"P0001","message":"<CODE>","details":"<text>"}`. Retryable: `NETWORK_ERROR`, `SERVER_ERROR`, `RATE_LIMITED`.
On `SESSION_EXPIRED`/`UNAUTHORIZED` clients refresh the token once and retry.

## Auth
| Operation | Request | Response |
|---|---|---|
| Sign up | `POST /auth/v1/signup` `SignUpRequest` (`data.username`, `data.display_name`) — call `rpc/username_available` first | Session, or user only when email confirmation is required |
| Sign in | `POST /auth/v1/token?grant_type=password` `SignInRequest` | `Session` |
| Refresh | `POST /auth/v1/token?grant_type=refresh_token` `{refresh_token}` | `Session` (refresh token rotates — persist atomically) |
| Sign out | `POST /auth/v1/logout?scope=local` | 204 |
| Password reset | `POST /auth/v1/recover` `{email}` | 200 |

## RPCs (`POST /rest/v1/rpc/<name>`)
| RPC | Body | Returns | Notes |
|---|---|---|---|
| `username_available` | `{p_username}` | boolean | anon allowed |
| `get_my_account` | `{}` | `MyAccount` | profile, settings, status, wallet |
| `send_friend_request` | `{p_username}` | `FriendEntry` | auto-accepts a reverse pending request; 20/h; respects blocks & settings |
| `respond_friend_request` | `{p_friendship_id, p_accept}` | void | addressee only |
| `remove_friend` / `block_user` / `unblock_user` | `{p_user_id}` | void | block also removes friendship |
| `list_friends` | `{}` | `FriendEntry[]` | direction incoming/outgoing/mutual |
| `mark_notifications_read` | `{p_ids?}` | integer | null = all |
| `report_user` / `report_game` | `{p_user_id|p_game_id, p_reason, p_details}` | uuid | 10/h |
| `apply_for_developer` | `{p_studio_name, p_about, p_website}` | developer profile | 3/day |
| `submit_game_version` | `SubmitGameVersionRequest` | publication | validates storage object + manifest |
| `withdraw_publication` | `{p_game_id}` | void | |
| `record_play` | `{p_game_id}` | void | 1 per player/game/10 min |
| `equip_item` | `{p_item_id}` | void | must own item |
| `unequip_slot` | `{p_slot}` | void | |
| `purchase_item` | `{p_marketplace_item_id, p_idempotency_key}` | `CreditResult` | idempotent per key; `INSUFFICIENT_FUNDS`, `ALREADY_OWNED` |
| `claim_daily_reward` | `{}` | `CreditResult` | once per UTC day (`REWARD_LIMIT_REACHED`) |
| `grant_reward` | `{p_user_id, p_reward_id, p_idempotency_key}` | `CreditResult` | **service_role only** (via Edge Function) |
| Staff: `review_developer_application`, `revoke_developer`, `review_publication`, `moderate_user`, `moderate_game`, `resolve_report`, `set_staff_role` (admin) | see migrations | | `FORBIDDEN` for non-staff |

## Tables (REST)
See `queries.json` keys: `profile_by_id`, `update_profile`, `update_settings`, `categories`, `games_list`,
`game_detail`, `my_games`, `create_game`, `update_game`, `game_reviews`, `upsert_review`, `favorites`,
`add_favorite`, `remove_favorite`, `game_versions`, `create_version`, `game_stats`, `developer_profile`,
`developer_permissions`, `blocked_users`, `notifications`, `avatar_catalog`, `avatar_equipment`, `avatar_inventory`,
`marketplace_items`, `transactions`.

Discovery filters appended to `games_list`: `title=ilike.*term*`, `category_id=eq.N`,
`order=play_count.desc,published_at.desc | published_at.desc | rating_avg.desc.nullslast,rating_count.desc`.

## Storage
* Upload: `POST /storage/v1/object/<bucket>/<path>` with `x-upsert: true`.
* Public URL: `/storage/v1/object/public/<bucket>/<path>`.
* Package download: `POST /storage/v1/object/sign/game-packages/<path>` (approved versions of published games).

## Edge Function
`POST /functions/v1/grant-reward` — header `x-bloxa-reward-secret`; body
`{user_id, reward_id, idempotency_key}`; for trusted game servers only. Returns 503 until configured.

## Realtime
Subscribe to `postgres_changes` INSERT on `public.notifications` filtered `user_id=eq.<uid>` (RLS enforced).
