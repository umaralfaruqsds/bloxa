-- BLOXA V2 — 0006 Storage buckets and policies.
--   profile-assets  public read; each user writes only to "<user_id>/..."
--   avatar-assets   public read; written only by staff tooling (service role / dashboard)
--   game-media      public read; game owner with upload permission writes "<game_id>/..."
--   game-packages   private; owner/staff read, everyone may read packages of approved versions
--                   of published games (clients request signed URLs).

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types) values
  ('profile-assets', 'profile-assets', true,  2097152,  array['image/png', 'image/jpeg', 'image/webp']),
  ('avatar-assets',  'avatar-assets',  true,  5242880,  array['image/png', 'image/webp', 'image/svg+xml']),
  ('game-media',     'game-media',     true,  5242880,  array['image/png', 'image/jpeg', 'image/webp']),
  ('game-packages',  'game-packages',  false, 52428800, array['application/zip', 'application/octet-stream'])
on conflict (id) do nothing;

create function private.can_write_game_folder(p_object_name text) returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare v_folder text := split_part(p_object_name, '/', 1);
begin
  if v_folder !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
    return false;
  end if;
  return private.can_upload() and exists (
    select 1 from public.games g
    where g.id = v_folder::uuid and g.developer_id = (select auth.uid()) and g.status <> 'removed');
end $$;

create function private.package_is_public(p_object_name text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.game_versions v join public.games g on g.id = v.game_id
    where v.package_path = p_object_name and v.status = 'approved' and g.status = 'published');
$$;

create function private.package_is_locked(p_object_name text) returns boolean
language sql stable security definer set search_path = '' as $$
  -- Submitted/approved packages are immutable so reviewers approve exactly what players download.
  select exists (select 1 from public.game_versions v
                 where v.package_path = p_object_name and v.status in ('submitted', 'approved'));
$$;

revoke execute on function private.can_write_game_folder(text), private.package_is_public(text),
  private.package_is_locked(text) from public;
grant execute on function private.can_write_game_folder(text), private.package_is_public(text),
  private.package_is_locked(text) to anon, authenticated;

-- profile-assets
create policy "profile-assets owner read" on storage.objects for select to authenticated
  using (bucket_id = 'profile-assets' and split_part(name, '/', 1) = (select auth.uid())::text);
create policy "profile-assets owner insert" on storage.objects for insert to authenticated
  with check (bucket_id = 'profile-assets' and split_part(name, '/', 1) = (select auth.uid())::text
              and private.is_active());
create policy "profile-assets owner update" on storage.objects for update to authenticated
  using (bucket_id = 'profile-assets' and split_part(name, '/', 1) = (select auth.uid())::text)
  with check (bucket_id = 'profile-assets' and split_part(name, '/', 1) = (select auth.uid())::text
              and private.is_active());
create policy "profile-assets owner delete" on storage.objects for delete to authenticated
  using (bucket_id = 'profile-assets' and split_part(name, '/', 1) = (select auth.uid())::text);

-- game-media
create policy "game-media owner read" on storage.objects for select to authenticated
  using (bucket_id = 'game-media' and private.can_write_game_folder(name));
create policy "game-media owner insert" on storage.objects for insert to authenticated
  with check (bucket_id = 'game-media' and private.can_write_game_folder(name));
create policy "game-media owner update" on storage.objects for update to authenticated
  using (bucket_id = 'game-media' and private.can_write_game_folder(name))
  with check (bucket_id = 'game-media' and private.can_write_game_folder(name));
create policy "game-media owner delete" on storage.objects for delete to authenticated
  using (bucket_id = 'game-media' and private.can_write_game_folder(name));

-- game-packages
create policy "game-packages read" on storage.objects for select to anon, authenticated
  using (bucket_id = 'game-packages'
         and (private.package_is_public(name) or private.can_write_game_folder(name) or private.is_staff()));
create policy "game-packages owner insert" on storage.objects for insert to authenticated
  with check (bucket_id = 'game-packages' and private.can_write_game_folder(name) and name ~ '\.bloxa$');
create policy "game-packages owner update" on storage.objects for update to authenticated
  using (bucket_id = 'game-packages' and private.can_write_game_folder(name) and not private.package_is_locked(name))
  with check (bucket_id = 'game-packages' and private.can_write_game_folder(name) and name ~ '\.bloxa$');
create policy "game-packages owner delete" on storage.objects for delete to authenticated
  using (bucket_id = 'game-packages' and private.can_write_game_folder(name) and not private.package_is_locked(name));
