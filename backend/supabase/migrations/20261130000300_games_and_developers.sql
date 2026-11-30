-- BLOXA V2 — 0003 Developer and game systems.
-- developer_profiles, developer_permissions, game_categories, games, game_versions,
-- game_publications, game_assets, game_tags, game_favorites, game_reviews, game_daily_stats.
--
-- Publishing flow (see docs/ARCHITECTURE.md §Publishing):
--   apply_for_developer -> staff review_developer_application -> developer creates game (draft)
--   -> creates game_version, uploads package to storage -> submit_game_version
--   -> game_publications row (pending) -> staff review_publication -> game published.
-- Uploaded packages are DATA (manifest + declarative content), never executed server-side.

create type public.developer_application_status as enum ('pending', 'approved', 'rejected', 'revoked');
create type public.game_status as enum ('draft', 'pending', 'published', 'rejected', 'removed');
create type public.game_version_status as enum ('draft', 'submitted', 'approved', 'rejected');
create type public.publication_status as enum ('pending', 'approved', 'rejected', 'withdrawn');
create type public.game_asset_kind as enum ('thumbnail', 'screenshot', 'package');

-- ---------------------------------------------------------------------------
create table public.developer_profiles (
  user_id             uuid primary key references public.profiles (id) on delete cascade,
  studio_name         text not null check (char_length(btrim(studio_name)) between 2 and 40),
  about               text not null default '' check (char_length(about) <= 1000),
  website             text check (website is null or website ~ '^https://[^\s]{3,200}$'),
  application_status  public.developer_application_status not null default 'pending',
  review_note         text check (review_note is null or char_length(review_note) <= 500),
  reviewed_by         uuid references public.profiles (id) on delete set null,
  reviewed_at         timestamptz,
  created_at          timestamptz not null default now(),
  updated_at          timestamptz not null default now()
);
create index developer_profiles_status_idx on public.developer_profiles (application_status, created_at);
create trigger developer_profiles_updated_at before update on public.developer_profiles
  for each row execute function private.set_updated_at();

create table public.developer_permissions (
  user_id            uuid primary key references public.profiles (id) on delete cascade,
  can_publish        boolean not null default false,
  can_upload_assets  boolean not null default false,
  max_games          integer not null default 5 check (max_games between 0 and 100),
  granted_by         uuid references public.profiles (id) on delete set null,
  granted_at         timestamptz not null default now(),
  updated_at         timestamptz not null default now()
);
create trigger developer_permissions_updated_at before update on public.developer_permissions
  for each row execute function private.set_updated_at();

create table public.game_categories (
  id          smallint generated always as identity primary key,
  slug        text not null unique check (slug ~ '^[a-z0-9-]{2,32}$'),
  name        text not null check (char_length(name) between 2 and 40),
  sort_order  smallint not null default 0,
  created_at  timestamptz not null default now()
);

create table public.games (
  id                  uuid primary key default gen_random_uuid(),
  developer_id        uuid not null default auth.uid() references public.profiles (id) on delete cascade,
  title               text not null check (char_length(btrim(title)) between 3 and 60),
  slug                text not null unique check (slug ~ '^[a-z0-9-]{3,80}$'),
  description         text not null default '' check (char_length(description) <= 4000),
  thumbnail_url       text check (thumbnail_url is null or char_length(thumbnail_url) <= 500),
  category_id         smallint references public.game_categories (id) on delete set null,
  status              public.game_status not null default 'draft',
  current_version_id  uuid,
  play_count          bigint not null default 0 check (play_count >= 0),
  favorite_count      integer not null default 0 check (favorite_count >= 0),
  rating_sum          integer not null default 0 check (rating_sum >= 0),
  rating_count        integer not null default 0 check (rating_count >= 0),
  rating_avg          numeric(3,2) generated always as
                        (case when rating_count > 0 then round(rating_sum::numeric / rating_count, 2) end) stored,
  published_at        timestamptz,
  created_at          timestamptz not null default now(),
  updated_at          timestamptz not null default now()
);
create index games_published_idx on public.games (published_at desc) where status = 'published';
create index games_developer_idx on public.games (developer_id);
create index games_category_idx on public.games (category_id) where status = 'published';
create index games_popular_idx on public.games (play_count desc) where status = 'published';
create trigger games_updated_at before update on public.games
  for each row execute function private.set_updated_at();

create table public.game_versions (
  id              uuid primary key default gen_random_uuid(),
  game_id         uuid not null references public.games (id) on delete cascade,
  version_label   text not null check (version_label ~ '^[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}$'),
  changelog       text not null default '' check (char_length(changelog) <= 2000),
  package_path    text check (package_path is null or char_length(package_path) <= 300),
  package_sha256  text check (package_sha256 is null or package_sha256 ~ '^[a-f0-9]{64}$'),
  package_size    bigint check (package_size is null or package_size > 0),
  manifest        jsonb check (manifest is null or jsonb_typeof(manifest) = 'object'),
  status          public.game_version_status not null default 'draft',
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now(),
  unique (game_id, version_label)
);
create index game_versions_game_idx on public.game_versions (game_id, created_at desc);
create trigger game_versions_updated_at before update on public.game_versions
  for each row execute function private.set_updated_at();

alter table public.games add constraint games_current_version_fkey
  foreign key (current_version_id) references public.game_versions (id) on delete set null;

create table public.game_publications (
  id            uuid primary key default gen_random_uuid(),
  game_id       uuid not null references public.games (id) on delete cascade,
  version_id    uuid not null references public.game_versions (id) on delete cascade,
  submitted_by  uuid not null references public.profiles (id) on delete cascade,
  status        public.publication_status not null default 'pending',
  review_note   text check (review_note is null or char_length(review_note) <= 1000),
  reviewed_by   uuid references public.profiles (id) on delete set null,
  submitted_at  timestamptz not null default now(),
  reviewed_at   timestamptz
);
create unique index game_publications_one_pending on public.game_publications (game_id) where status = 'pending';
create index game_publications_queue_idx on public.game_publications (status, submitted_at);
create index game_publications_version_idx on public.game_publications (version_id);

create table public.game_assets (
  id            uuid primary key default gen_random_uuid(),
  game_id       uuid not null references public.games (id) on delete cascade,
  uploaded_by   uuid not null default auth.uid() references public.profiles (id) on delete cascade,
  kind          public.game_asset_kind not null,
  storage_path  text not null unique check (char_length(storage_path) <= 300),
  content_type  text not null check (content_type in ('image/png', 'image/jpeg', 'image/webp', 'application/zip')),
  size_bytes    bigint not null check (size_bytes > 0 and size_bytes <= 52428800),
  created_at    timestamptz not null default now()
);
create index game_assets_game_idx on public.game_assets (game_id, kind);

create table public.game_tags (
  game_id     uuid not null references public.games (id) on delete cascade,
  tag         text not null check (tag ~ '^[a-z0-9-]{2,24}$'),
  created_at  timestamptz not null default now(),
  primary key (game_id, tag)
);
create index game_tags_tag_idx on public.game_tags (tag);

create table public.game_favorites (
  user_id     uuid not null references public.profiles (id) on delete cascade,
  game_id     uuid not null references public.games (id) on delete cascade,
  created_at  timestamptz not null default now(),
  primary key (user_id, game_id)
);
create index game_favorites_game_idx on public.game_favorites (game_id);

create table public.game_reviews (
  id          uuid primary key default gen_random_uuid(),
  game_id     uuid not null references public.games (id) on delete cascade,
  user_id     uuid not null default auth.uid() references public.profiles (id) on delete cascade,
  rating      smallint not null check (rating between 1 and 5),
  body        text not null default '' check (char_length(body) <= 1000),
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now(),
  unique (game_id, user_id)
);
create index game_reviews_game_idx on public.game_reviews (game_id, created_at desc);
create index game_reviews_user_idx on public.game_reviews (user_id);
create trigger game_reviews_updated_at before update on public.game_reviews
  for each row execute function private.set_updated_at();

-- Aggregated analytics for the developer dashboard (no per-player tracking).
create table public.game_daily_stats (
  game_id    uuid not null references public.games (id) on delete cascade,
  day        date not null,
  plays      integer not null default 0 check (plays >= 0),
  favorites  integer not null default 0,
  primary key (game_id, day)
);

-- ---------------------------------------------------------------------------
-- Helpers
-- ---------------------------------------------------------------------------
create function private.is_developer() returns boolean
language sql stable security definer set search_path = '' as $$
  select private.is_active() and exists (
    select 1 from public.developer_permissions d
    where d.user_id = (select auth.uid()) and d.can_publish);
$$;

create function private.can_upload() returns boolean
language sql stable security definer set search_path = '' as $$
  select private.is_active() and exists (
    select 1 from public.developer_permissions d
    where d.user_id = (select auth.uid()) and d.can_upload_assets);
$$;

create function private.owns_game(p_game_id uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.games g where g.id = p_game_id and g.developer_id = (select auth.uid()));
$$;

create function private.game_is_public(p_game_id uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.games g where g.id = p_game_id and g.status = 'published');
$$;

create function private.log_moderation(p_event text, p_entity_type text, p_entity_id uuid, p_details jsonb)
returns void language plpgsql security definer set search_path = '' as $$
begin
  -- moderation_logs is created in migration 0005; until then this is a no-op guard.
  if to_regclass('public.moderation_logs') is not null then
    execute 'insert into public.moderation_logs (actor_id, event, entity_type, entity_id, details)
             values ($1, $2, $3, $4, $5)'
      using auth.uid(), p_event, p_entity_type, p_entity_id, coalesce(p_details, '{}'::jsonb);
  end if;
end $$;

create function private.slugify(p_text text) returns text
language sql immutable set search_path = '' as $$
  select trim(both '-' from regexp_replace(lower(p_text), '[^a-z0-9]+', '-', 'g'));
$$;

-- games: validate text, enforce draft-on-insert, quota, slug and thumbnail location.
create function private.games_before_write() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v_max integer; v_count integer; v_base text;
begin
  new.title := btrim(new.title);
  if not private.text_is_clean(new.title) or not private.text_is_clean(new.description) then
    perform private.raise_error('TEXT_REJECTED', 'That text is not allowed on BLOXA.');
  end if;
  if new.thumbnail_url is not null and new.thumbnail_url !~ (
       '^https://[a-z0-9-]+\.supabase\.co/storage/v1/object/public/game-media/' || new.id::text || '/[A-Za-z0-9._-]+$') then
    perform private.raise_error('VALIDATION_FAILED', 'thumbnail_url must point to this game''s game-media folder.');
  end if;
  if tg_op = 'INSERT' then
    if coalesce(auth.role(), '') <> 'service_role' and auth.uid() is not null then
      new.status := 'draft';
      new.current_version_id := null;
      new.play_count := 0; new.favorite_count := 0; new.rating_sum := 0; new.rating_count := 0;
      new.published_at := null;
      select d.max_games into v_max from public.developer_permissions d where d.user_id = new.developer_id;
      select count(*) into v_count from public.games g where g.developer_id = new.developer_id and g.status <> 'removed';
      if v_count >= coalesce(v_max, 0) then
        perform private.raise_error('QUOTA_EXCEEDED', 'You have reached your game limit.');
      end if;
    end if;
    v_base := left(nullif(private.slugify(new.title), ''), 60);
    new.slug := coalesce(v_base, 'game') || '-' || substr(replace(new.id::text, '-', ''), 1, 8);
  end if;
  return new;
end $$;
create trigger games_before_write before insert or update on public.games
  for each row execute function private.games_before_write();

create function private.reviews_before_write() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if not private.text_is_clean(new.body) then
    perform private.raise_error('TEXT_REJECTED', 'That text is not allowed on BLOXA.');
  end if;
  if tg_op = 'INSERT' then
    perform private.enforce_rate_limit('review', 10, 3600);
  end if;
  return new;
end $$;
create trigger game_reviews_before_write before insert or update on public.game_reviews
  for each row execute function private.reviews_before_write();

create function private.reviews_after_write() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if tg_op in ('UPDATE', 'DELETE') then
    update public.games set rating_sum = rating_sum - old.rating, rating_count = rating_count - 1
    where id = old.game_id;
  end if;
  if tg_op in ('INSERT', 'UPDATE') then
    update public.games set rating_sum = rating_sum + new.rating, rating_count = rating_count + 1
    where id = new.game_id;
  end if;
  return null;
end $$;
create trigger game_reviews_after_write after insert or update of rating or delete on public.game_reviews
  for each row execute function private.reviews_after_write();

create function private.favorites_after_write() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if tg_op = 'INSERT' then
    update public.games set favorite_count = favorite_count + 1 where id = new.game_id;
    insert into public.game_daily_stats as s (game_id, day, favorites) values (new.game_id, current_date, 1)
      on conflict (game_id, day) do update set favorites = s.favorites + 1;
  else
    update public.games set favorite_count = greatest(favorite_count - 1, 0) where id = old.game_id;
  end if;
  return null;
end $$;
create trigger game_favorites_after_write after insert or delete on public.game_favorites
  for each row execute function private.favorites_after_write();

create function private.tags_before_write() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if not private.text_is_clean(replace(new.tag, '-', ' ')) then
    perform private.raise_error('TEXT_REJECTED', 'That tag is not allowed on BLOXA.');
  end if;
  if (select count(*) from public.game_tags t where t.game_id = new.game_id) >= 8 then
    perform private.raise_error('QUOTA_EXCEEDED', 'A game can have at most 8 tags.');
  end if;
  return new;
end $$;
create trigger game_tags_before_insert before insert on public.game_tags
  for each row execute function private.tags_before_write();

-- ---------------------------------------------------------------------------
-- RPCs — developer program
-- ---------------------------------------------------------------------------
create function public.apply_for_developer(p_studio_name text, p_about text, p_website text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := private.require_active(); v_row public.developer_profiles;
begin
  perform private.enforce_rate_limit('developer_application', 3, 86400);
  if not private.text_is_clean(p_studio_name) or not private.text_is_clean(p_about) then
    perform private.raise_error('TEXT_REJECTED', 'That text is not allowed on BLOXA.');
  end if;
  select * into v_row from public.developer_profiles where user_id = v_uid for update;
  if found and v_row.application_status in ('pending', 'approved') then
    perform private.raise_error('CONFLICT', 'You already have an application or developer access.');
  end if;
  if found and v_row.application_status = 'revoked' then
    perform private.raise_error('FORBIDDEN', 'Developer access was revoked. Contact support.');
  end if;
  insert into public.developer_profiles (user_id, studio_name, about, website)
  values (v_uid, btrim(p_studio_name), coalesce(p_about, ''), nullif(btrim(p_website), ''))
  on conflict (user_id) do update set studio_name = excluded.studio_name, about = excluded.about,
    website = excluded.website, application_status = 'pending', review_note = null,
    reviewed_by = null, reviewed_at = null
  returning * into v_row;
  return to_jsonb(v_row);
end $$;

create function public.review_developer_application(p_user_id uuid, p_approve boolean, p_note text default null)
returns void language plpgsql security definer set search_path = '' as $$
declare v_staff uuid := private.require_staff();
begin
  update public.developer_profiles
     set application_status = case when p_approve then 'approved' else 'rejected' end::public.developer_application_status,
         review_note = p_note, reviewed_by = v_staff, reviewed_at = now()
   where user_id = p_user_id and application_status = 'pending';
  if not found then perform private.raise_error('NOT_FOUND', 'No pending application for that user.'); end if;
  if p_approve then
    insert into public.developer_permissions (user_id, can_publish, can_upload_assets, granted_by)
    values (p_user_id, true, true, v_staff)
    on conflict (user_id) do update set can_publish = true, can_upload_assets = true, granted_by = v_staff, granted_at = now();
  end if;
  perform private.notify(p_user_id, case when p_approve then 'developer_approved' else 'developer_rejected' end,
                         jsonb_build_object('note', p_note));
  perform private.log_moderation('developer_application_' || case when p_approve then 'approved' else 'rejected' end,
                                 'user', p_user_id, jsonb_build_object('note', p_note));
end $$;

create function public.revoke_developer(p_user_id uuid, p_reason text) returns void
language plpgsql security definer set search_path = '' as $$
declare v_staff uuid := private.require_staff();
begin
  update public.developer_permissions set can_publish = false, can_upload_assets = false where user_id = p_user_id;
  update public.developer_profiles set application_status = 'revoked', review_note = p_reason,
         reviewed_by = v_staff, reviewed_at = now() where user_id = p_user_id;
  perform private.notify(p_user_id, 'moderation_notice', jsonb_build_object('action', 'developer_revoked', 'reason', p_reason));
  perform private.log_moderation('developer_revoked', 'user', p_user_id, jsonb_build_object('reason', p_reason));
end $$;

-- ---------------------------------------------------------------------------
-- RPCs — publishing
-- ---------------------------------------------------------------------------
-- Manifest contract: shared/contracts/games/game-package-manifest.schema.json
create function private.validate_manifest(p_manifest jsonb) returns void
language plpgsql immutable set search_path = '' as $$
begin
  if p_manifest is null or jsonb_typeof(p_manifest) <> 'object'
     or (p_manifest ->> 'format') is distinct from 'bloxa-package'
     or (p_manifest ->> 'format_version') is distinct from '1'
     or jsonb_typeof(p_manifest -> 'entry_scene') <> 'string'
     or (p_manifest ->> 'entry_scene') !~ '^scenes/[A-Za-z0-9_-]{1,64}\.json$'
     or jsonb_typeof(p_manifest -> 'runtime') <> 'string'
     or (p_manifest ->> 'runtime') <> 'bloxa-scene-v1'
     or (p_manifest ? 'scripts') then
    perform private.raise_error('INVALID_PACKAGE',
      'Package manifest is invalid. See the BLOXA package format (no executable scripts in V2).');
  end if;
end $$;

create function public.submit_game_version(p_version_id uuid, p_package_path text, p_package_sha256 text, p_manifest jsonb)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  v_uid  uuid := private.require_active();
  v_ver  public.game_versions;
  v_game public.games;
  v_size bigint;
  v_pub  public.game_publications;
begin
  if not private.is_developer() then perform private.raise_error('FORBIDDEN', 'Developer access is required.'); end if;
  select * into v_ver from public.game_versions where id = p_version_id for update;
  if not found then perform private.raise_error('NOT_FOUND', 'Version not found.'); end if;
  select * into v_game from public.games where id = v_ver.game_id for update;
  if v_game.developer_id <> v_uid then perform private.raise_error('FORBIDDEN', 'You do not own this game.'); end if;
  if v_game.status = 'removed' then perform private.raise_error('FORBIDDEN', 'This game was removed by moderation.'); end if;
  if v_ver.status not in ('draft', 'rejected') then
    perform private.raise_error('CONFLICT', 'This version was already submitted.');
  end if;
  if p_package_path !~ ('^' || v_game.id::text || '/[A-Za-z0-9._-]+\.bloxa$') then
    perform private.raise_error('INVALID_PACKAGE', 'Package must be uploaded to <game_id>/<name>.bloxa in game-packages.');
  end if;
  select (o.metadata ->> 'size')::bigint into v_size from storage.objects o
   where o.bucket_id = 'game-packages' and o.name = p_package_path;
  if v_size is null then perform private.raise_error('INVALID_PACKAGE', 'Package file was not found in storage.'); end if;
  if p_package_sha256 !~ '^[a-f0-9]{64}$' then
    perform private.raise_error('VALIDATION_FAILED', 'package_sha256 must be a lower-case hex SHA-256.');
  end if;
  perform private.validate_manifest(p_manifest);

  update public.game_versions set package_path = p_package_path, package_sha256 = p_package_sha256,
         package_size = v_size, manifest = p_manifest, status = 'submitted'
   where id = v_ver.id;
  update public.game_publications set status = 'withdrawn' where game_id = v_game.id and status = 'pending';
  insert into public.game_publications (game_id, version_id, submitted_by)
  values (v_game.id, v_ver.id, v_uid) returning * into v_pub;
  if v_game.status in ('draft', 'rejected') then
    update public.games set status = 'pending' where id = v_game.id;
  end if;
  return to_jsonb(v_pub);
end $$;

create function public.review_publication(p_publication_id uuid, p_approve boolean, p_note text default null)
returns void language plpgsql security definer set search_path = '' as $$
declare v_staff uuid := private.require_staff(); v_pub public.game_publications; v_game public.games;
begin
  select * into v_pub from public.game_publications where id = p_publication_id and status = 'pending' for update;
  if not found then perform private.raise_error('NOT_FOUND', 'No pending publication with that id.'); end if;
  select * into v_game from public.games where id = v_pub.game_id for update;
  update public.game_publications set status = case when p_approve then 'approved' else 'rejected' end::public.publication_status,
         review_note = p_note, reviewed_by = v_staff, reviewed_at = now() where id = v_pub.id;
  if p_approve then
    update public.game_versions set status = 'approved' where id = v_pub.version_id;
    update public.games set status = 'published', current_version_id = v_pub.version_id,
           published_at = coalesce(published_at, now()) where id = v_game.id;
  else
    update public.game_versions set status = 'rejected' where id = v_pub.version_id;
    if v_game.status = 'pending' then
      update public.games set status = 'rejected' where id = v_game.id;
    end if;
  end if;
  perform private.notify(v_game.developer_id, case when p_approve then 'game_approved' else 'game_rejected' end,
    jsonb_build_object('game_id', v_game.id, 'title', v_game.title, 'note', p_note));
  perform private.log_moderation(case when p_approve then 'publication_approved' else 'publication_rejected' end,
    'game', v_game.id, jsonb_build_object('publication_id', v_pub.id, 'note', p_note));
end $$;

create function public.withdraw_publication(p_game_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := private.require_active(); v_pub public.game_publications;
begin
  if not private.owns_game(p_game_id) then perform private.raise_error('FORBIDDEN', 'You do not own this game.'); end if;
  update public.game_publications set status = 'withdrawn'
   where game_id = p_game_id and status = 'pending' returning * into v_pub;
  if not found then perform private.raise_error('NOT_FOUND', 'Nothing pending for this game.'); end if;
  update public.game_versions set status = 'draft' where id = v_pub.version_id;
  update public.games set status = 'draft' where id = p_game_id and status = 'pending';
end $$;

-- Counts one play per player per game per 10 minutes.
create function public.record_play(p_game_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := private.require_active();
begin
  if not private.game_is_public(p_game_id) then perform private.raise_error('NOT_FOUND', 'Game not found.'); end if;
  begin
    perform private.enforce_rate_limit('play:' || p_game_id::text, 1, 600);
  exception when sqlstate 'P0001' then
    return; -- silently ignore repeat plays inside the window
  end;
  update public.games set play_count = play_count + 1 where id = p_game_id;
  insert into public.game_daily_stats as s (game_id, day, plays) values (p_game_id, current_date, 1)
    on conflict (game_id, day) do update set plays = s.plays + 1;
end $$;

-- ---------------------------------------------------------------------------
-- RLS + privileges
-- ---------------------------------------------------------------------------
alter table public.developer_profiles    enable row level security;
alter table public.developer_permissions enable row level security;
alter table public.game_categories       enable row level security;
alter table public.games                 enable row level security;
alter table public.game_versions         enable row level security;
alter table public.game_publications     enable row level security;
alter table public.game_assets           enable row level security;
alter table public.game_tags             enable row level security;
alter table public.game_favorites        enable row level security;
alter table public.game_reviews          enable row level security;
alter table public.game_daily_stats      enable row level security;

revoke all on public.developer_profiles, public.developer_permissions, public.game_categories, public.games,
  public.game_versions, public.game_publications, public.game_assets, public.game_tags, public.game_favorites,
  public.game_reviews, public.game_daily_stats from anon, authenticated;

-- developer_profiles: approved studios are public (studio name / about / website only exist here).
grant select on public.developer_profiles to authenticated;
grant update (studio_name, about, website) on public.developer_profiles to authenticated;
create policy developer_profiles_select on public.developer_profiles for select to authenticated
  using (user_id = (select auth.uid()) or application_status = 'approved' or private.is_staff());
create policy developer_profiles_update_own_approved on public.developer_profiles for update to authenticated
  using (user_id = (select auth.uid()) and application_status = 'approved')
  with check (user_id = (select auth.uid()) and application_status = 'approved' and private.is_active());

grant select on public.developer_permissions to authenticated;
create policy developer_permissions_select on public.developer_permissions for select to authenticated
  using (user_id = (select auth.uid()) or private.is_staff());

grant select on public.game_categories to anon, authenticated;
create policy game_categories_select_all on public.game_categories for select to anon, authenticated using (true);

grant select on public.games to anon, authenticated;
grant insert (title, description, category_id) on public.games to authenticated;
grant update (title, description, category_id, thumbnail_url) on public.games to authenticated;
grant delete on public.games to authenticated;
create policy games_select_public on public.games for select to anon, authenticated
  using (status = 'published' or developer_id = (select auth.uid()) or private.is_staff());
create policy games_insert_developer on public.games for insert to authenticated
  with check (developer_id = (select auth.uid()) and private.is_developer());
create policy games_update_own on public.games for update to authenticated
  using (developer_id = (select auth.uid()) and status <> 'removed')
  with check (developer_id = (select auth.uid()) and private.is_developer());
create policy games_delete_own_unpublished on public.games for delete to authenticated
  using (developer_id = (select auth.uid()) and status in ('draft', 'rejected'));

grant select on public.game_versions to anon, authenticated;
grant insert (game_id, version_label, changelog) on public.game_versions to authenticated;
grant update (changelog) on public.game_versions to authenticated;
grant delete on public.game_versions to authenticated;
create policy game_versions_select on public.game_versions for select to anon, authenticated
  using ((status = 'approved' and private.game_is_public(game_id)) or private.owns_game(game_id) or private.is_staff());
create policy game_versions_insert_own on public.game_versions for insert to authenticated
  with check (private.owns_game(game_id) and private.is_developer());
create policy game_versions_update_own_draft on public.game_versions for update to authenticated
  using (private.owns_game(game_id) and status in ('draft', 'rejected'))
  with check (private.owns_game(game_id) and status in ('draft', 'rejected'));
create policy game_versions_delete_own_draft on public.game_versions for delete to authenticated
  using (private.owns_game(game_id) and status in ('draft', 'rejected'));

grant select on public.game_publications to authenticated;
create policy game_publications_select on public.game_publications for select to authenticated
  using (private.owns_game(game_id) or private.is_staff());

grant select on public.game_assets to anon, authenticated;
grant insert (game_id, kind, storage_path, content_type, size_bytes) on public.game_assets to authenticated;
grant delete on public.game_assets to authenticated;
create policy game_assets_select on public.game_assets for select to anon, authenticated
  using ((kind in ('thumbnail', 'screenshot') and private.game_is_public(game_id))
         or private.owns_game(game_id) or private.is_staff());
create policy game_assets_insert_own on public.game_assets for insert to authenticated
  with check (uploaded_by = (select auth.uid()) and private.owns_game(game_id) and private.can_upload()
              and storage_path like game_id::text || '/%');
create policy game_assets_delete_own on public.game_assets for delete to authenticated
  using (private.owns_game(game_id));

grant select on public.game_tags to anon, authenticated;
grant insert, delete on public.game_tags to authenticated;
create policy game_tags_select on public.game_tags for select to anon, authenticated
  using (private.game_is_public(game_id) or private.owns_game(game_id) or private.is_staff());
create policy game_tags_insert_own on public.game_tags for insert to authenticated
  with check (private.owns_game(game_id) and private.is_developer());
create policy game_tags_delete_own on public.game_tags for delete to authenticated
  using (private.owns_game(game_id));

grant select, delete on public.game_favorites to authenticated;
grant insert (game_id) on public.game_favorites to authenticated;
alter table public.game_favorites alter column user_id set default auth.uid();
create policy game_favorites_select_own on public.game_favorites for select to authenticated
  using (user_id = (select auth.uid()));
create policy game_favorites_insert_own on public.game_favorites for insert to authenticated
  with check (user_id = (select auth.uid()) and private.game_is_public(game_id) and private.is_active());
create policy game_favorites_delete_own on public.game_favorites for delete to authenticated
  using (user_id = (select auth.uid()));

grant select on public.game_reviews to anon, authenticated;
grant insert (game_id, rating, body) on public.game_reviews to authenticated;
grant update (rating, body) on public.game_reviews to authenticated;
grant delete on public.game_reviews to authenticated;
create policy game_reviews_select on public.game_reviews for select to anon, authenticated
  using (private.game_is_public(game_id) or user_id = (select auth.uid()) or private.is_staff());
create policy game_reviews_insert_own on public.game_reviews for insert to authenticated
  with check (user_id = (select auth.uid()) and private.is_active() and private.game_is_public(game_id)
              and not private.owns_game(game_id));
create policy game_reviews_update_own on public.game_reviews for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()) and private.is_active());
create policy game_reviews_delete_own_or_staff on public.game_reviews for delete to authenticated
  using (user_id = (select auth.uid()) or private.is_staff());

grant select on public.game_daily_stats to authenticated;
create policy game_daily_stats_select_own on public.game_daily_stats for select to authenticated
  using (private.owns_game(game_id) or private.is_staff());

revoke execute on all functions in schema private from public;
grant execute on function private.is_developer(), private.can_upload(), private.owns_game(uuid),
  private.game_is_public(uuid), private.is_active(), private.is_staff(), private.is_admin(),
  private.text_is_clean(text), private.raise_error(text, text), private.enforce_rate_limit(text, integer, integer),
  private.require_active(), private.require_staff(), private.is_blocked_either(uuid, uuid)
  to anon, authenticated;

revoke execute on function public.apply_for_developer(text, text, text),
  public.review_developer_application(uuid, boolean, text), public.revoke_developer(uuid, text),
  public.submit_game_version(uuid, text, text, jsonb), public.review_publication(uuid, boolean, text),
  public.withdraw_publication(uuid), public.record_play(uuid) from public, anon;
grant execute on function public.apply_for_developer(text, text, text),
  public.review_developer_application(uuid, boolean, text), public.revoke_developer(uuid, text),
  public.submit_game_version(uuid, text, text, jsonb), public.review_publication(uuid, boolean, text),
  public.withdraw_publication(uuid), public.record_play(uuid) to authenticated;
