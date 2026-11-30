-- BLOXA V2 — 0011 Anonymous visitors can see developer credit on published games.
-- Found by probing shared/contracts/common/queries.json "games_list" with the publishable key: the
-- developer:profiles(...) embed failed with 42501 for anon. Exposure is deliberately minimal:
--   * columns: id, username, display_name only (no bio, no avatar_url, no timestamps)
--   * rows: only profiles that are the developer of at least one PUBLISHED game
-- Review authors therefore embed as null for anonymous callers (reviewers may be minors).
create function private.is_published_developer(p_user_id uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.games g where g.developer_id = p_user_id and g.status = 'published');
$$;
revoke execute on function private.is_published_developer(uuid) from public;
grant execute on function private.is_published_developer(uuid) to anon, authenticated;

grant select (id, username, display_name) on public.profiles to anon;
create policy profiles_select_anon_published_developers on public.profiles
  for select to anon using (private.is_published_developer(id));
