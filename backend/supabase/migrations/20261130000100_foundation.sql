-- BLOXA V2 — 0001 Foundation
-- Private helper schema, enums, user system (profiles, user_settings, account_status, wallets),
-- text filtering, rate limiting and the auth.users signup hook.
--
-- Conventions
--   * Every RPC raises errors as SQLSTATE P0001 with MESSAGE = machine code and DETAIL = human text.
--     Clients map that to {"error":{"code":MESSAGE,"message":DETAIL}} (shared/contracts/common/error.schema.json).
--   * Table privileges are granted explicitly per column; RLS is enabled on every table.
--   * Helpers live in schema "private", which is NOT exposed through PostgREST.

create schema if not exists private;
revoke all on schema private from public;
grant usage on schema private to anon, authenticated, service_role;

-- ---------------------------------------------------------------------------
-- Enums
-- ---------------------------------------------------------------------------
create type public.account_state as enum ('active', 'suspended', 'banned');
create type public.staff_role as enum ('moderator', 'admin');
create type public.app_theme as enum ('system', 'light', 'dark');

-- ---------------------------------------------------------------------------
-- Generic helpers
-- ---------------------------------------------------------------------------
create function private.set_updated_at() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.updated_at := now();
  return new;
end $$;

create function private.raise_error(p_code text, p_message text) returns void
language plpgsql set search_path = '' as $$
begin
  raise exception using errcode = 'P0001', message = p_code, detail = p_message;
end $$;

-- Moderator-maintained list of disallowed whole words (lower case).
create table private.blocked_terms (
  term       text primary key check (term = lower(term) and char_length(term) between 2 and 64),
  created_at timestamptz not null default now()
);

create function private.text_is_clean(p_text text) returns boolean
language sql stable security definer set search_path = '' as $$
  select p_text is null or not exists (
    select 1 from private.blocked_terms t
    where lower(p_text) ~ ('\m' || regexp_replace(t.term, '([.^$*+?()\[\]{}|\\])', '\\\1', 'g') || '\M')
  );
$$;

-- Fixed-window per-user rate limiting.
create table private.rate_limits (
  user_id      uuid        not null,
  bucket       text        not null,
  window_start timestamptz not null,
  hits         integer     not null default 1,
  primary key (user_id, bucket, window_start)
);

create function private.enforce_rate_limit(p_bucket text, p_max integer, p_window_seconds integer) returns void
language plpgsql security definer set search_path = '' as $$
declare
  v_uid    uuid := auth.uid();
  v_window timestamptz := to_timestamp(floor(extract(epoch from now()) / p_window_seconds) * p_window_seconds);
  v_hits   integer;
begin
  if v_uid is null then
    perform private.raise_error('UNAUTHORIZED', 'You must be signed in.');
  end if;
  insert into private.rate_limits as r (user_id, bucket, window_start, hits)
  values (v_uid, p_bucket, v_window, 1)
  on conflict (user_id, bucket, window_start) do update set hits = r.hits + 1
  returning hits into v_hits;
  if v_hits > p_max then
    perform private.raise_error('RATE_LIMITED', 'Too many requests. Please wait and try again.');
  end if;
  -- opportunistic cleanup of stale windows
  if random() < 0.01 then
    delete from private.rate_limits where window_start < now() - interval '2 days';
  end if;
end $$;

-- ---------------------------------------------------------------------------
-- profiles — public identity. id = auth.users.id. No private data lives here.
-- ---------------------------------------------------------------------------
create table public.profiles (
  id           uuid primary key references auth.users (id) on delete cascade,
  username     text not null check (username ~ '^[A-Za-z0-9_]{3,20}$'),
  display_name text not null check (char_length(btrim(display_name)) between 1 and 32),
  avatar_url   text check (avatar_url is null or char_length(avatar_url) <= 500),
  bio          text check (bio is null or char_length(bio) <= 200),
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now()
);
create unique index profiles_username_lower_key on public.profiles (lower(username));

create function private.validate_profile() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.display_name := btrim(new.display_name);
  if not private.text_is_clean(new.username) or not private.text_is_clean(new.display_name)
     or not private.text_is_clean(new.bio) then
    perform private.raise_error('TEXT_REJECTED', 'That text is not allowed on BLOXA.');
  end if;
  -- Profile images must come from the user's own folder in the profile-assets bucket.
  if new.avatar_url is not null and new.avatar_url !~ (
       '^https://[a-z0-9-]+\.supabase\.co/storage/v1/object/public/profile-assets/' || new.id::text || '/[A-Za-z0-9._-]+$') then
    perform private.raise_error('VALIDATION_FAILED', 'avatar_url must point to your own profile-assets folder.');
  end if;
  if tg_op = 'UPDATE' and lower(new.username) <> lower(old.username) then
    perform private.enforce_rate_limit('username_change', 2, 86400);
    if exists (select 1 from public.profiles p where lower(p.username) = lower(new.username) and p.id <> new.id) then
      perform private.raise_error('USERNAME_TAKEN', 'That username is already taken.');
    end if;
  end if;
  return new;
end $$;

create trigger profiles_validate before insert or update on public.profiles
  for each row execute function private.validate_profile();
create trigger profiles_updated_at before update on public.profiles
  for each row execute function private.set_updated_at();

-- ---------------------------------------------------------------------------
-- user_settings — private per-user preferences
-- ---------------------------------------------------------------------------
create table public.user_settings (
  user_id                 uuid primary key references public.profiles (id) on delete cascade,
  theme                   public.app_theme not null default 'system',
  language                text not null default 'en' check (language ~ '^[a-z]{2}(-[A-Z]{2})?$'),
  allow_friend_requests   boolean not null default true,
  notify_friend_requests  boolean not null default true,
  notify_game_updates     boolean not null default true,
  updated_at              timestamptz not null default now()
);
create trigger user_settings_updated_at before update on public.user_settings
  for each row execute function private.set_updated_at();

-- ---------------------------------------------------------------------------
-- account_status — moderation state and staff role. Never client-writable.
-- ---------------------------------------------------------------------------
create table public.account_status (
  user_id          uuid primary key references public.profiles (id) on delete cascade,
  state            public.account_state not null default 'active',
  staff_role       public.staff_role,
  suspended_until  timestamptz,
  reason           text check (reason is null or char_length(reason) <= 500),
  updated_at       timestamptz not null default now(),
  check (state <> 'suspended' or suspended_until is not null)
);
create index account_status_staff_idx on public.account_status (staff_role) where staff_role is not null;
create trigger account_status_updated_at before update on public.account_status
  for each row execute function private.set_updated_at();

-- ---------------------------------------------------------------------------
-- wallets — server-authoritative virtual credit balance (no real money in V2)
-- ---------------------------------------------------------------------------
create table public.wallets (
  user_id          uuid primary key references public.profiles (id) on delete cascade,
  balance          integer not null default 0 check (balance >= 0),
  lifetime_earned  integer not null default 0 check (lifetime_earned >= 0),
  updated_at       timestamptz not null default now()
);
create trigger wallets_updated_at before update on public.wallets
  for each row execute function private.set_updated_at();

-- ---------------------------------------------------------------------------
-- Authorization helpers (SECURITY DEFINER to avoid RLS recursion)
-- ---------------------------------------------------------------------------
create function private.is_active() returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.account_status s
    where s.user_id = (select auth.uid())
      and (s.state = 'active' or (s.state = 'suspended' and s.suspended_until <= now()))
  );
$$;

create function private.is_staff() returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.account_status s
    where s.user_id = (select auth.uid()) and s.staff_role is not null and s.state = 'active'
  );
$$;

create function private.is_admin() returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.account_status s
    where s.user_id = (select auth.uid()) and s.staff_role = 'admin' and s.state = 'active'
  );
$$;

create function private.require_active() returns uuid
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then
    perform private.raise_error('UNAUTHORIZED', 'You must be signed in.');
  end if;
  if not private.is_active() then
    perform private.raise_error('ACCOUNT_RESTRICTED', 'Your account is currently restricted.');
  end if;
  return v_uid;
end $$;

create function private.require_staff() returns uuid
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := private.require_active();
begin
  if not private.is_staff() then
    perform private.raise_error('FORBIDDEN', 'Moderator permissions are required.');
  end if;
  return v_uid;
end $$;

-- ---------------------------------------------------------------------------
-- Signup hook: every auth user gets exactly one profile, settings, status and wallet.
-- Username comes from sign-up metadata {"username","display_name"}; invalid or taken
-- names fall back to a generated one (clients pre-check with username_available()).
-- ---------------------------------------------------------------------------
create function private.handle_new_user() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  v_username text := new.raw_user_meta_data ->> 'username';
  v_display  text := btrim(coalesce(new.raw_user_meta_data ->> 'display_name', ''));
begin
  if v_username is null
     or v_username !~ '^[A-Za-z0-9_]{3,20}$'
     or not private.text_is_clean(v_username)
     or exists (select 1 from public.profiles p where lower(p.username) = lower(v_username)) then
    v_username := 'player_' || substr(replace(new.id::text, '-', ''), 1, 12);
  end if;
  if char_length(v_display) not between 1 and 32 or not private.text_is_clean(v_display) then
    v_display := v_username;
  end if;
  insert into public.profiles (id, username, display_name) values (new.id, v_username, v_display);
  insert into public.user_settings (user_id) values (new.id);
  insert into public.account_status (user_id) values (new.id);
  insert into public.wallets (user_id) values (new.id);
  return new;
end $$;

create trigger on_auth_user_created after insert on auth.users
  for each row execute function private.handle_new_user();

-- ---------------------------------------------------------------------------
-- RPCs
-- ---------------------------------------------------------------------------
create function public.username_available(p_username text) returns boolean
language sql stable security definer set search_path = '' as $$
  select p_username ~ '^[A-Za-z0-9_]{3,20}$'
     and private.text_is_clean(p_username)
     and not exists (select 1 from public.profiles p where lower(p.username) = lower(p_username));
$$;

-- Returns the caller's own private account snapshot (one round trip after sign-in).
create function public.get_my_account() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v jsonb;
begin
  if v_uid is null then
    perform private.raise_error('UNAUTHORIZED', 'You must be signed in.');
  end if;
  select jsonb_build_object(
    'profile', to_jsonb(p),
    'settings', to_jsonb(s) - 'user_id',
    'status', jsonb_build_object(
       'state', a.state, 'staff_role', a.staff_role,
       'suspended_until', a.suspended_until, 'reason', a.reason),
    'wallet', jsonb_build_object('balance', w.balance, 'lifetime_earned', w.lifetime_earned)
  ) into v
  from public.profiles p
  join public.user_settings s on s.user_id = p.id
  join public.account_status a on a.user_id = p.id
  join public.wallets w on w.user_id = p.id
  where p.id = v_uid;
  if v is null then
    perform private.raise_error('NOT_FOUND', 'Account not found.');
  end if;
  return v;
end $$;

-- ---------------------------------------------------------------------------
-- RLS + privileges
-- ---------------------------------------------------------------------------
alter table public.profiles       enable row level security;
alter table public.user_settings  enable row level security;
alter table public.account_status enable row level security;
alter table public.wallets        enable row level security;
alter table private.blocked_terms enable row level security;
alter table private.rate_limits   enable row level security;

revoke all on public.profiles, public.user_settings, public.account_status, public.wallets from anon, authenticated;

grant select on public.profiles to authenticated;
grant update (username, display_name, avatar_url, bio) on public.profiles to authenticated;
create policy profiles_select_authenticated on public.profiles
  for select to authenticated using (true);
create policy profiles_update_own on public.profiles
  for update to authenticated
  using (id = (select auth.uid()))
  with check (id = (select auth.uid()) and private.is_active());

grant select on public.user_settings to authenticated;
grant update (theme, language, allow_friend_requests, notify_friend_requests, notify_game_updates)
  on public.user_settings to authenticated;
create policy user_settings_select_own on public.user_settings
  for select to authenticated using (user_id = (select auth.uid()));
create policy user_settings_update_own on public.user_settings
  for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

grant select on public.account_status to authenticated;
create policy account_status_select_own_or_staff on public.account_status
  for select to authenticated using (user_id = (select auth.uid()) or private.is_staff());

grant select on public.wallets to authenticated;
create policy wallets_select_own on public.wallets
  for select to authenticated using (user_id = (select auth.uid()));

revoke execute on all functions in schema private from public;
-- Helpers referenced from RLS policies / invoker triggers. Schema "private" is not exposed
-- through the API, so these are reachable only from inside the database.
grant execute on function private.is_active(), private.is_staff(), private.is_admin(),
  private.text_is_clean(text), private.raise_error(text, text),
  private.enforce_rate_limit(text, integer, integer),
  private.require_active(), private.require_staff() to anon, authenticated;

revoke execute on function public.username_available(text), public.get_my_account() from public, anon;
grant execute on function public.username_available(text) to anon, authenticated;
grant execute on function public.get_my_account() to authenticated;
