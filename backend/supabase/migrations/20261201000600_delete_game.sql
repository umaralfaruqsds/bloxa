-- BLOXA V2 — 0017 Creators can delete their own games (any status), which frees a slot of the 100-game limit.
--
-- Called by the delete-game Edge Function (as the signed-in user), which afterwards removes the game's files from
-- Storage (game-packages/<id>/*, game-media/<id>/*) with the service role, because locked packages of approved
-- versions cannot be deleted by players and Storage files cannot be removed from SQL.
--
-- Rules:
--   * the owner may delete their game; admins may delete any game;
--   * a game removed by moderation, or one with an open report, can only be deleted by an admin (keeps evidence);
--   * the caller must type the game's title exactly (protects against accidental taps);
--   * versions, publications, reviews, favorites, stats, chat messages and reports go with it (on delete cascade).

create function public.delete_game(p_game_id uuid, p_confirm_title text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  v_uid   uuid := private.require_active();
  v_game  public.games;
  v_admin boolean := private.is_admin();
begin
  perform private.enforce_rate_limit('delete_game', 10, 3600);
  select * into v_game from public.games where id = p_game_id for update;
  if not found or (v_game.developer_id <> v_uid and not v_admin) then
    perform private.raise_error('NOT_FOUND', 'Game tidak ditemukan.');
  end if;
  if btrim(coalesce(p_confirm_title, '')) <> btrim(v_game.title) then
    perform private.raise_error('VALIDATION_FAILED', 'Nama game yang diketik tidak sama. Game tidak dihapus.');
  end if;
  if not v_admin and v_game.status = 'removed' then
    perform private.raise_error('FORBIDDEN', 'Game ini sudah diturunkan moderator dan hanya bisa dihapus oleh admin.');
  end if;
  if not v_admin and exists (select 1 from public.game_reports r where r.game_id = p_game_id and r.status = 'open') then
    perform private.raise_error('FORBIDDEN', 'Game ini sedang dilaporkan. Tunggu admin memeriksanya dulu, baru bisa dihapus.');
  end if;
  if v_admin and v_game.developer_id <> v_uid then
    perform private.log_moderation('game_deleted', 'game', p_game_id, jsonb_build_object('title', v_game.title));
  end if;
  delete from public.games where id = p_game_id;
  return jsonb_build_object('game_id', p_game_id, 'title', v_game.title);
end $$;
revoke all on function public.delete_game(uuid, text) from public, anon;
grant execute on function public.delete_game(uuid, text) to authenticated;
