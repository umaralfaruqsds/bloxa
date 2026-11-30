-- BLOXA V2 — 0002 Social system: friendships, blocked_users, notifications.
-- V2 has NO private messaging or voice chat (safety by design). All state transitions go
-- through RPCs so Android and Desktop share identical behaviour.

create type public.friendship_status as enum ('pending', 'accepted');

create table public.friendships (
  id            uuid primary key default gen_random_uuid(),
  requester_id  uuid not null references public.profiles (id) on delete cascade,
  addressee_id  uuid not null references public.profiles (id) on delete cascade,
  status        public.friendship_status not null default 'pending',
  created_at    timestamptz not null default now(),
  responded_at  timestamptz,
  check (requester_id <> addressee_id)
);
create unique index friendships_pair_key on public.friendships
  (least(requester_id, addressee_id), greatest(requester_id, addressee_id));
create index friendships_addressee_idx on public.friendships (addressee_id, status);
create index friendships_requester_idx on public.friendships (requester_id, status);

create table public.blocked_users (
  blocker_id  uuid not null references public.profiles (id) on delete cascade,
  blocked_id  uuid not null references public.profiles (id) on delete cascade,
  created_at  timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);
create index blocked_users_blocked_idx on public.blocked_users (blocked_id);

create table public.notifications (
  id          uuid primary key default gen_random_uuid(),
  user_id     uuid not null references public.profiles (id) on delete cascade,
  kind        text not null check (kind in (
                'friend_request', 'friend_accepted', 'game_approved', 'game_rejected',
                'developer_approved', 'developer_rejected', 'moderation_notice',
                'reward_granted', 'system')),
  payload     jsonb not null default '{}'::jsonb check (jsonb_typeof(payload) = 'object'),
  read_at     timestamptz,
  created_at  timestamptz not null default now()
);
create index notifications_user_created_idx on public.notifications (user_id, created_at desc);
create index notifications_user_unread_idx on public.notifications (user_id) where read_at is null;

-- ---------------------------------------------------------------------------
-- Helpers
-- ---------------------------------------------------------------------------
create function private.is_blocked_either(p_a uuid, p_b uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.blocked_users b
                 where (b.blocker_id = p_a and b.blocked_id = p_b)
                    or (b.blocker_id = p_b and b.blocked_id = p_a));
$$;

create function private.notify(p_user_id uuid, p_kind text, p_payload jsonb) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if p_kind = 'friend_request' and exists (
       select 1 from public.user_settings s where s.user_id = p_user_id and not s.notify_friend_requests) then
    return;
  end if;
  if p_kind in ('game_approved', 'game_rejected') and exists (
       select 1 from public.user_settings s where s.user_id = p_user_id and not s.notify_game_updates) then
    return;
  end if;
  insert into public.notifications (user_id, kind, payload) values (p_user_id, p_kind, coalesce(p_payload, '{}'::jsonb));
end $$;

create function private.public_profile_json(p_user_id uuid) returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name,
                            'avatar_url', p.avatar_url, 'created_at', p.created_at)
  from public.profiles p where p.id = p_user_id;
$$;

-- ---------------------------------------------------------------------------
-- RPCs
-- ---------------------------------------------------------------------------
create function public.send_friend_request(p_username text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  v_uid    uuid := private.require_active();
  v_target uuid;
  v_row    public.friendships;
begin
  perform private.enforce_rate_limit('friend_request', 20, 3600);
  select p.id into v_target from public.profiles p where lower(p.username) = lower(p_username);
  if v_target is null then
    perform private.raise_error('NOT_FOUND', 'No player with that username.');
  end if;
  if v_target = v_uid then
    perform private.raise_error('VALIDATION_FAILED', 'You cannot add yourself.');
  end if;
  if private.is_blocked_either(v_uid, v_target) then
    perform private.raise_error('FORBIDDEN', 'You cannot send a request to this player.');
  end if;

  select * into v_row from public.friendships f
  where least(f.requester_id, f.addressee_id) = least(v_uid, v_target)
    and greatest(f.requester_id, f.addressee_id) = greatest(v_uid, v_target)
  for update;

  if found then
    if v_row.status = 'accepted' then
      perform private.raise_error('CONFLICT', 'You are already friends.');
    elsif v_row.requester_id = v_uid then
      perform private.raise_error('CONFLICT', 'Friend request already sent.');
    end if;
    -- The other player already asked us: accept.
    update public.friendships set status = 'accepted', responded_at = now()
      where id = v_row.id returning * into v_row;
    perform private.notify(v_target, 'friend_accepted', jsonb_build_object('user_id', v_uid));
  else
    if exists (select 1 from public.user_settings s where s.user_id = v_target and not s.allow_friend_requests) then
      perform private.raise_error('FORBIDDEN', 'This player is not accepting friend requests.');
    end if;
    insert into public.friendships (requester_id, addressee_id) values (v_uid, v_target) returning * into v_row;
    perform private.notify(v_target, 'friend_request',
      jsonb_build_object('friendship_id', v_row.id, 'user_id', v_uid));
  end if;

  return jsonb_build_object('id', v_row.id, 'status', v_row.status,
    'direction', case when v_row.status = 'accepted' then 'mutual' else 'outgoing' end,
    'user', private.public_profile_json(v_target), 'created_at', v_row.created_at);
end $$;

create function public.respond_friend_request(p_friendship_id uuid, p_accept boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := private.require_active(); v_row public.friendships;
begin
  select * into v_row from public.friendships f
  where f.id = p_friendship_id and f.addressee_id = v_uid and f.status = 'pending' for update;
  if not found then
    perform private.raise_error('NOT_FOUND', 'Friend request not found.');
  end if;
  if p_accept then
    update public.friendships set status = 'accepted', responded_at = now() where id = v_row.id;
    perform private.notify(v_row.requester_id, 'friend_accepted', jsonb_build_object('user_id', v_uid));
  else
    delete from public.friendships where id = v_row.id;
  end if;
end $$;

create function public.remove_friend(p_user_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then perform private.raise_error('UNAUTHORIZED', 'You must be signed in.'); end if;
  delete from public.friendships f
  where least(f.requester_id, f.addressee_id) = least(v_uid, p_user_id)
    and greatest(f.requester_id, f.addressee_id) = greatest(v_uid, p_user_id);
end $$;

create function public.list_friends() returns jsonb
language sql stable security definer set search_path = '' as $$
  select coalesce(jsonb_agg(jsonb_build_object(
           'id', f.id,
           'status', f.status,
           'direction', case when f.status = 'accepted' then 'mutual'
                             when f.requester_id = (select auth.uid()) then 'outgoing'
                             else 'incoming' end,
           'user', private.public_profile_json(
                     case when f.requester_id = (select auth.uid()) then f.addressee_id else f.requester_id end),
           'created_at', f.created_at)
         order by f.status desc, f.created_at desc), '[]'::jsonb)
  from public.friendships f
  where (select auth.uid()) in (f.requester_id, f.addressee_id);
$$;

create function public.block_user(p_user_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then perform private.raise_error('UNAUTHORIZED', 'You must be signed in.'); end if;
  if p_user_id = v_uid then perform private.raise_error('VALIDATION_FAILED', 'You cannot block yourself.'); end if;
  if not exists (select 1 from public.profiles where id = p_user_id) then
    perform private.raise_error('NOT_FOUND', 'Player not found.');
  end if;
  insert into public.blocked_users (blocker_id, blocked_id) values (v_uid, p_user_id) on conflict do nothing;
  delete from public.friendships f
  where least(f.requester_id, f.addressee_id) = least(v_uid, p_user_id)
    and greatest(f.requester_id, f.addressee_id) = greatest(v_uid, p_user_id);
end $$;

create function public.unblock_user(p_user_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if auth.uid() is null then perform private.raise_error('UNAUTHORIZED', 'You must be signed in.'); end if;
  delete from public.blocked_users where blocker_id = auth.uid() and blocked_id = p_user_id;
end $$;

create function public.mark_notifications_read(p_ids uuid[] default null) returns integer
language plpgsql security definer set search_path = '' as $$
declare v_count integer;
begin
  if auth.uid() is null then perform private.raise_error('UNAUTHORIZED', 'You must be signed in.'); end if;
  update public.notifications set read_at = now()
  where user_id = auth.uid() and read_at is null and (p_ids is null or id = any (p_ids));
  get diagnostics v_count = row_count;
  return v_count;
end $$;

-- ---------------------------------------------------------------------------
-- RLS + privileges
-- ---------------------------------------------------------------------------
alter table public.friendships   enable row level security;
alter table public.blocked_users enable row level security;
alter table public.notifications enable row level security;
revoke all on public.friendships, public.blocked_users, public.notifications from anon, authenticated;

grant select on public.friendships to authenticated;
create policy friendships_select_party on public.friendships
  for select to authenticated using ((select auth.uid()) in (requester_id, addressee_id));

grant select on public.blocked_users to authenticated;
create policy blocked_users_select_own on public.blocked_users
  for select to authenticated using (blocker_id = (select auth.uid()));

grant select, delete on public.notifications to authenticated;
create policy notifications_select_own on public.notifications
  for select to authenticated using (user_id = (select auth.uid()));
create policy notifications_delete_own on public.notifications
  for delete to authenticated using (user_id = (select auth.uid()));

-- Realtime: clients subscribe to INSERTs on their own notifications (RLS applies).
alter publication supabase_realtime add table public.notifications;

revoke execute on function private.is_blocked_either(uuid, uuid), private.notify(uuid, text, jsonb),
  private.public_profile_json(uuid) from public;
grant execute on function private.is_blocked_either(uuid, uuid) to authenticated;

revoke execute on function public.send_friend_request(text), public.respond_friend_request(uuid, boolean),
  public.remove_friend(uuid), public.list_friends(), public.block_user(uuid), public.unblock_user(uuid),
  public.mark_notifications_read(uuid[]) from public, anon;
grant execute on function public.send_friend_request(text), public.respond_friend_request(uuid, boolean),
  public.remove_friend(uuid), public.list_friends(), public.block_user(uuid), public.unblock_user(uuid),
  public.mark_notifications_read(uuid[]) to authenticated;
