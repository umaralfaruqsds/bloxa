-- BLOXA V2 — 0005 Moderation: user_reports, game_reports, moderation_actions, moderation_logs.
-- Staff (account_status.staff_role) are assigned only by an admin via set_staff_role, or for the very
-- first admin by the project owner in the SQL editor (docs/SECURITY.md §Bootstrapping staff).

create type public.report_status as enum ('open', 'reviewing', 'resolved', 'dismissed');
create type public.report_reason as enum ('harassment', 'inappropriate_content', 'cheating', 'scam',
                                          'impersonation', 'personal_information', 'other');
create type public.moderation_action_kind as enum ('warn', 'suspend', 'ban', 'restore',
                                                   'remove_game', 'restore_game');

create table public.user_reports (
  id                uuid primary key default gen_random_uuid(),
  reporter_id       uuid not null references public.profiles (id) on delete cascade,
  reported_user_id  uuid not null references public.profiles (id) on delete cascade,
  reason            public.report_reason not null,
  details           text not null default '' check (char_length(details) <= 1000),
  status            public.report_status not null default 'open',
  resolution_note   text check (resolution_note is null or char_length(resolution_note) <= 1000),
  resolved_by       uuid references public.profiles (id) on delete set null,
  resolved_at       timestamptz,
  created_at        timestamptz not null default now(),
  check (reporter_id <> reported_user_id)
);
create index user_reports_queue_idx on public.user_reports (status, created_at);
create index user_reports_target_idx on public.user_reports (reported_user_id);
create index user_reports_reporter_idx on public.user_reports (reporter_id);

create table public.game_reports (
  id               uuid primary key default gen_random_uuid(),
  reporter_id      uuid not null references public.profiles (id) on delete cascade,
  game_id          uuid not null references public.games (id) on delete cascade,
  reason           public.report_reason not null,
  details          text not null default '' check (char_length(details) <= 1000),
  status           public.report_status not null default 'open',
  resolution_note  text check (resolution_note is null or char_length(resolution_note) <= 1000),
  resolved_by      uuid references public.profiles (id) on delete set null,
  resolved_at      timestamptz,
  created_at       timestamptz not null default now()
);
create index game_reports_queue_idx on public.game_reports (status, created_at);
create index game_reports_game_idx on public.game_reports (game_id);
create index game_reports_reporter_idx on public.game_reports (reporter_id);

create table public.moderation_actions (
  id              uuid primary key default gen_random_uuid(),
  actor_id        uuid references public.profiles (id) on delete set null,
  action          public.moderation_action_kind not null,
  target_user_id  uuid references public.profiles (id) on delete cascade,
  target_game_id  uuid references public.games (id) on delete cascade,
  reason          text not null check (char_length(reason) between 3 and 500),
  expires_at      timestamptz,
  user_report_id  uuid references public.user_reports (id) on delete set null,
  game_report_id  uuid references public.game_reports (id) on delete set null,
  created_at      timestamptz not null default now(),
  check (num_nonnulls(target_user_id, target_game_id) = 1)
);
create index moderation_actions_user_idx on public.moderation_actions (target_user_id, created_at desc);
create index moderation_actions_game_idx on public.moderation_actions (target_game_id, created_at desc);
create index moderation_actions_actor_idx on public.moderation_actions (actor_id);
create index moderation_actions_user_report_idx on public.moderation_actions (user_report_id);
create index moderation_actions_game_report_idx on public.moderation_actions (game_report_id);

-- Append-only audit log written by SECURITY DEFINER functions.
create table public.moderation_logs (
  id           bigint generated always as identity primary key,
  actor_id     uuid references public.profiles (id) on delete set null,
  event        text not null check (char_length(event) between 3 and 64),
  entity_type  text not null check (entity_type in ('user', 'game', 'report', 'item')),
  entity_id    uuid,
  details      jsonb not null default '{}'::jsonb,
  created_at   timestamptz not null default now()
);
create index moderation_logs_entity_idx on public.moderation_logs (entity_type, entity_id, created_at desc);
create index moderation_logs_actor_idx on public.moderation_logs (actor_id);

create function private.reject_log_mutation() returns trigger
language plpgsql set search_path = '' as $$
begin
  raise exception 'moderation_logs is append-only';
end $$;
create trigger moderation_logs_append_only before update or delete on public.moderation_logs
  for each row execute function private.reject_log_mutation();

-- ---------------------------------------------------------------------------
-- RPCs — reporting (any active player)
-- ---------------------------------------------------------------------------
create function public.report_user(p_user_id uuid, p_reason public.report_reason, p_details text default '')
returns uuid language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := private.require_active(); v_id uuid;
begin
  perform private.enforce_rate_limit('report', 10, 3600);
  if p_user_id = v_uid then perform private.raise_error('VALIDATION_FAILED', 'You cannot report yourself.'); end if;
  if not exists (select 1 from public.profiles where id = p_user_id) then
    perform private.raise_error('NOT_FOUND', 'Player not found.');
  end if;
  insert into public.user_reports (reporter_id, reported_user_id, reason, details)
  values (v_uid, p_user_id, p_reason, left(coalesce(p_details, ''), 1000)) returning id into v_id;
  return v_id;
end $$;

create function public.report_game(p_game_id uuid, p_reason public.report_reason, p_details text default '')
returns uuid language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := private.require_active(); v_id uuid;
begin
  perform private.enforce_rate_limit('report', 10, 3600);
  if not private.game_is_public(p_game_id) then perform private.raise_error('NOT_FOUND', 'Game not found.'); end if;
  insert into public.game_reports (reporter_id, game_id, reason, details)
  values (v_uid, p_game_id, p_reason, left(coalesce(p_details, ''), 1000)) returning id into v_id;
  return v_id;
end $$;

-- ---------------------------------------------------------------------------
-- RPCs — staff
-- ---------------------------------------------------------------------------
create function public.moderate_user(p_user_id uuid, p_action public.moderation_action_kind, p_reason text,
                                     p_duration_hours integer default null, p_report_id uuid default null)
returns uuid language plpgsql security definer set search_path = '' as $$
declare v_staff uuid := private.require_staff(); v_target public.account_status; v_id uuid; v_until timestamptz;
begin
  if p_action not in ('warn', 'suspend', 'ban', 'restore') then
    perform private.raise_error('VALIDATION_FAILED', 'Invalid user action.');
  end if;
  if p_user_id = v_staff then perform private.raise_error('FORBIDDEN', 'You cannot moderate yourself.'); end if;
  select * into v_target from public.account_status where user_id = p_user_id for update;
  if not found then perform private.raise_error('NOT_FOUND', 'Player not found.'); end if;
  if v_target.staff_role = 'admin' or (v_target.staff_role is not null and not private.is_admin()) then
    perform private.raise_error('FORBIDDEN', 'Only an admin can moderate staff.');
  end if;
  if p_action = 'suspend' then
    if p_duration_hours is null or p_duration_hours not between 1 and 8760 then
      perform private.raise_error('VALIDATION_FAILED', 'Suspensions need a duration between 1 and 8760 hours.');
    end if;
    v_until := now() + make_interval(hours => p_duration_hours);
    update public.account_status set state = 'suspended', suspended_until = v_until, reason = p_reason
     where user_id = p_user_id;
  elsif p_action = 'ban' then
    update public.account_status set state = 'banned', suspended_until = null, reason = p_reason, staff_role = null
     where user_id = p_user_id;
  elsif p_action = 'restore' then
    update public.account_status set state = 'active', suspended_until = null, reason = null where user_id = p_user_id;
  end if;
  insert into public.moderation_actions (actor_id, action, target_user_id, reason, expires_at, user_report_id)
  values (v_staff, p_action, p_user_id, p_reason, v_until, p_report_id) returning id into v_id;
  if p_report_id is not null then
    update public.user_reports set status = 'resolved', resolved_by = v_staff, resolved_at = now(),
           resolution_note = p_reason where id = p_report_id;
  end if;
  perform private.notify(p_user_id, 'moderation_notice',
    jsonb_build_object('action', p_action, 'reason', p_reason, 'until', v_until));
  perform private.log_moderation('user_' || p_action::text, 'user', p_user_id,
    jsonb_build_object('reason', p_reason, 'until', v_until, 'action_id', v_id));
  return v_id;
end $$;

create function public.moderate_game(p_game_id uuid, p_action public.moderation_action_kind, p_reason text,
                                     p_report_id uuid default null)
returns uuid language plpgsql security definer set search_path = '' as $$
declare v_staff uuid := private.require_staff(); v_game public.games; v_id uuid;
begin
  if p_action not in ('remove_game', 'restore_game') then
    perform private.raise_error('VALIDATION_FAILED', 'Invalid game action.');
  end if;
  select * into v_game from public.games where id = p_game_id for update;
  if not found then perform private.raise_error('NOT_FOUND', 'Game not found.'); end if;
  if p_action = 'remove_game' then
    update public.games set status = 'removed' where id = p_game_id;
  else
    update public.games set status = case when current_version_id is not null then 'published' else 'draft' end::public.game_status
     where id = p_game_id;
  end if;
  insert into public.moderation_actions (actor_id, action, target_game_id, reason, game_report_id)
  values (v_staff, p_action, p_game_id, p_reason, p_report_id) returning id into v_id;
  if p_report_id is not null then
    update public.game_reports set status = 'resolved', resolved_by = v_staff, resolved_at = now(),
           resolution_note = p_reason where id = p_report_id;
  end if;
  perform private.notify(v_game.developer_id, 'moderation_notice',
    jsonb_build_object('action', p_action, 'game_id', p_game_id, 'reason', p_reason));
  perform private.log_moderation(p_action::text, 'game', p_game_id, jsonb_build_object('reason', p_reason, 'action_id', v_id));
  return v_id;
end $$;

create function public.resolve_report(p_report_type text, p_report_id uuid, p_status public.report_status, p_note text)
returns void language plpgsql security definer set search_path = '' as $$
declare v_staff uuid := private.require_staff();
begin
  if p_status not in ('reviewing', 'resolved', 'dismissed') then
    perform private.raise_error('VALIDATION_FAILED', 'Invalid report status.');
  end if;
  if p_report_type = 'user' then
    update public.user_reports set status = p_status, resolution_note = p_note,
           resolved_by = case when p_status = 'reviewing' then null else v_staff end,
           resolved_at = case when p_status = 'reviewing' then null else now() end
     where id = p_report_id;
  elsif p_report_type = 'game' then
    update public.game_reports set status = p_status, resolution_note = p_note,
           resolved_by = case when p_status = 'reviewing' then null else v_staff end,
           resolved_at = case when p_status = 'reviewing' then null else now() end
     where id = p_report_id;
  else
    perform private.raise_error('VALIDATION_FAILED', 'p_report_type must be user or game.');
  end if;
  if not found then perform private.raise_error('NOT_FOUND', 'Report not found.'); end if;
  perform private.log_moderation('report_' || p_status::text, 'report', p_report_id,
    jsonb_build_object('type', p_report_type, 'note', p_note));
end $$;

create function public.set_staff_role(p_user_id uuid, p_role public.staff_role) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform private.require_active();
  if not private.is_admin() then perform private.raise_error('FORBIDDEN', 'Admin permissions are required.'); end if;
  if p_user_id = auth.uid() then perform private.raise_error('FORBIDDEN', 'You cannot change your own role.'); end if;
  update public.account_status set staff_role = p_role where user_id = p_user_id and state = 'active';
  if not found then perform private.raise_error('NOT_FOUND', 'Active player not found.'); end if;
  perform private.log_moderation('staff_role_set', 'user', p_user_id, jsonb_build_object('role', p_role));
end $$;

-- ---------------------------------------------------------------------------
-- RLS + privileges
-- ---------------------------------------------------------------------------
alter table public.user_reports       enable row level security;
alter table public.game_reports       enable row level security;
alter table public.moderation_actions enable row level security;
alter table public.moderation_logs    enable row level security;

revoke all on public.user_reports, public.game_reports, public.moderation_actions, public.moderation_logs
  from anon, authenticated;
grant select on public.user_reports, public.game_reports, public.moderation_actions, public.moderation_logs
  to authenticated;

-- Reporters can see the status of their own reports; staff see everything.
create policy user_reports_select on public.user_reports for select to authenticated
  using (reporter_id = (select auth.uid()) or private.is_staff());
create policy game_reports_select on public.game_reports for select to authenticated
  using (reporter_id = (select auth.uid()) or private.is_staff());
create policy moderation_actions_select on public.moderation_actions for select to authenticated
  using (target_user_id = (select auth.uid()) or private.is_staff());
create policy moderation_logs_select_staff on public.moderation_logs for select to authenticated
  using (private.is_staff());

revoke execute on function private.reject_log_mutation() from public;
revoke execute on function public.report_user(uuid, public.report_reason, text),
  public.report_game(uuid, public.report_reason, text),
  public.moderate_user(uuid, public.moderation_action_kind, text, integer, uuid),
  public.moderate_game(uuid, public.moderation_action_kind, text, uuid),
  public.resolve_report(text, uuid, public.report_status, text),
  public.set_staff_role(uuid, public.staff_role) from public, anon;
grant execute on function public.report_user(uuid, public.report_reason, text),
  public.report_game(uuid, public.report_reason, text),
  public.moderate_user(uuid, public.moderation_action_kind, text, integer, uuid),
  public.moderate_game(uuid, public.moderation_action_kind, text, uuid),
  public.resolve_report(text, uuid, public.report_status, text),
  public.set_staff_role(uuid, public.staff_role) to authenticated;
