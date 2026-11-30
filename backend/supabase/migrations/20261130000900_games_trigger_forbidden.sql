-- BLOXA V2 — 0009 games_before_write: report FORBIDDEN (not QUOTA_EXCEEDED) for non-developers.
-- BEFORE triggers run ahead of the RLS WITH CHECK, so the trigger must check developer access first
-- to return the documented error code. (Found by backend/tests/rls_behaviour_tests.sql.)
create or replace function private.games_before_write() returns trigger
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
      if not private.is_developer() or new.developer_id is distinct from auth.uid() then
        perform private.raise_error('FORBIDDEN', 'Developer access is required.');
      end if;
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
