-- BLOXA V2 — 0014 Multiplayer rooms (Supabase Realtime private channels).
--
-- Games with max_players > 1 put players of the same game into rooms. The player connects to the private channel
-- topic  game:<game uuid>:<room number>  with the signed-in user's JWT and uses Broadcast (positions, emotes) and
-- Presence (who is in the room). These policies on realtime.messages decide who may join:
--   * signed in (role authenticated) and the account is active (not banned/suspended),
--   * the topic is a well-formed room of a PUBLISHED game.
-- There is no chat in this stage: messages are small state updates sent by the BLOXA player.
-- Realtime keeps RLS enabled on realtime.messages; do not alter the table itself.

create function private.can_join_game_room(p_topic text) returns boolean
language sql stable security definer set search_path = '' as $$
  select private.is_active()
     and p_topic ~ '^game:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}:[0-9]{1,3}$'
     and exists (
       select 1 from public.games g
        where g.id = (split_part(p_topic, ':', 2))::uuid
          and g.status = 'published');
$$;
revoke all on function private.can_join_game_room(text) from public, anon;
grant execute on function private.can_join_game_room(text) to authenticated;

create policy "bloxa game rooms: receive"
  on realtime.messages for select to authenticated
  using (realtime.messages.extension in ('broadcast', 'presence')
         and private.can_join_game_room((select realtime.topic())));

create policy "bloxa game rooms: send"
  on realtime.messages for insert to authenticated
  with check (realtime.messages.extension in ('broadcast', 'presence')
              and private.can_join_game_room((select realtime.topic())));

-- Package manifests may now ask for 1-8 players per room (absent = 1).
create or replace function private.validate_manifest(p_manifest jsonb) returns void
language plpgsql immutable set search_path = '' as $$
begin
  if p_manifest is null or jsonb_typeof(p_manifest) <> 'object'
     or (p_manifest ->> 'format') is distinct from 'bloxa-package'
     or (p_manifest ->> 'format_version') is distinct from '1'
     or jsonb_typeof(p_manifest -> 'entry_scene') <> 'string'
     or (p_manifest ->> 'entry_scene') !~ '^scenes/[A-Za-z0-9_-]{1,64}\.json$'
     or jsonb_typeof(p_manifest -> 'runtime') <> 'string'
     or (p_manifest ->> 'runtime') <> 'bloxa-scene-v1'
     or (p_manifest ? 'scripts')
     or (p_manifest ? 'max_players' and (jsonb_typeof(p_manifest -> 'max_players') <> 'number'
                                         or (p_manifest ->> 'max_players') !~ '^[1-8]$')) then
    perform private.raise_error('INVALID_PACKAGE',
      'Package manifest is invalid. See the BLOXA package format (no executable scripts in V2).');
  end if;
end $$;
