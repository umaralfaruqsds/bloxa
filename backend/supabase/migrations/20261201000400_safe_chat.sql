-- BLOXA V2 — 0015 Safe text chat in multiplayer rooms.
--
-- Players never broadcast chat themselves. The BLOXA player calls public.send_chat(game, room, text); the server
--   * checks the account is active, the game is published, the player is not muted and not spamming,
--   * censors bad words (letters swapped for digits/symbols and stretched letters are caught too) and hides phone
--     numbers and links, replacing them with ***,
--   * gives a strike for bad words: 1st = warning, 2nd = chat muted 1 hour, 3rd and later = muted 4 hours
--     (strikes are forgotten after 24 hours without a new one),
--   * stores the (censored) message for 7 days so reports have evidence, then sends it to the room's private
--     Realtime topic chat:<game id>:<room> with realtime.send. Players may only READ that topic (no insert policy).
-- Players can report a message (goes to the existing Admin → user reports queue) and block the sender (existing
-- blocked_users; the player hides blocked people's messages). There is no voice chat (child safety).

-- ---------------------------------------------------------------------------
-- Word list. Moderators can add more words to private.chat_terms (or whole words to private.blocked_terms).
-- private.text_is_clean (usernames, bios, AI prompts …) now uses the same matching.
--   mode 'word' = the whole word must match (short words that hide inside innocent words, e.g. tai/pantai)
--   mode 'part' = also matches inside a longer word (e.g. anjinglu, fuckyou)
-- Matching runs on a normalized form: lower case, 4→a @→a 3→e 1→i !→i 0→o $→s 5→s 7→t, only letters,
-- repeated letters collapsed (anjiiing → anjing).
-- ---------------------------------------------------------------------------
create table private.chat_terms (
  term  text primary key check (term = lower(term) and char_length(term) between 2 and 32),
  mode  text not null default 'word' check (mode in ('word', 'part'))
);

create function private.chat_normalize(p_word text) returns text
language sql immutable set search_path = '' as $$
  select regexp_replace(
           regexp_replace(translate(lower(coalesce(p_word, '')), '4@31!0$57', 'aaeiiosst'), '[^a-z]', '', 'g'),
           '(.)\1+', '\1', 'g');
$$;

insert into private.chat_terms (term, mode) values
  -- Indonesian / regional
  ('anjing', 'part'), ('anjir', 'word'), ('anjay', 'word'), ('anjg', 'word'), ('ajg', 'word'), ('njing', 'word'),
  ('bangsat', 'part'), ('bajingan', 'part'), ('brengsek', 'part'), ('kampret', 'part'), ('keparat', 'part'),
  ('kontol', 'part'), ('memek', 'part'), ('ngentot', 'part'), ('entot', 'part'), ('ngewe', 'word'),
  ('jembut', 'part'), ('peler', 'word'), ('pepek', 'part'), ('pantek', 'part'), ('puki', 'word'), ('pukimak', 'part'),
  ('kimak', 'word'), ('tolol', 'part'), ('goblok', 'part'), ('goblog', 'part'), ('bego', 'word'), ('idiot', 'part'),
  ('tai', 'word'), ('taik', 'word'), ('tahi', 'word'), ('asu', 'word'), ('jancok', 'part'), ('jancuk', 'part'),
  ('dancok', 'part'), ('cok', 'word'), ('cuk', 'word'), ('bacot', 'part'), ('bangke', 'part'), ('bangkai', 'word'),
  ('lonte', 'part'), ('pelacur', 'part'), ('sundal', 'part'), ('perek', 'word'), ('jablay', 'part'),
  ('bencong', 'part'), ('banci', 'word'), ('kafir', 'word'), ('bokep', 'part'), ('coli', 'word'), ('colmek', 'part'),
  ('sange', 'word'), ('toket', 'part'), ('tetek', 'word'), ('itil', 'word'), ('ngaceng', 'part'), ('mampus', 'word'),
  -- English
  ('fuck', 'part'), ('fuk', 'word'), ('fck', 'word'), ('wtf', 'word'), ('stfu', 'word'), ('shit', 'part'),
  ('bitch', 'part'), ('bastard', 'part'), ('ashole', 'part'), ('dick', 'word'), ('cock', 'word'),
  ('pusy', 'part'), ('cunt', 'part'), ('whore', 'part'), ('slut', 'part'), ('niger', 'word'), ('niga', 'word'),
  ('nigah', 'word'), ('fagot', 'part'), ('fag', 'word'), ('retard', 'part'), ('porn', 'part'), ('sex', 'word'),
  ('sexy', 'word'), ('nude', 'word'), ('nudes', 'word'), ('rape', 'word'), ('kys', 'word'), ('penis', 'part'),
  ('vagina', 'part'), ('horny', 'part'), ('dumbas', 'part'), ('bulshit', 'part'),
  ('motherfucker', 'part');


-- Censor: returns the text with bad words, phone numbers and links replaced by *** and how many bad words it had.
create function private.chat_censor(p_text text, out censored text, out bad_words integer)
language plpgsql stable security definer set search_path = '' as $$
declare
  v_word text;
  v_norm text;
  v_hit  boolean;
  v_out  text[] := '{}';
begin
  bad_words := 0;
  foreach v_word in array regexp_split_to_array(btrim(p_text), '\s+') loop
    v_norm := private.chat_normalize(v_word);
    v_hit := v_norm <> '' and exists (
      select 1 from private.chat_terms t
       where (t.mode = 'word' and v_norm = private.chat_normalize(t.term))
          or (t.mode = 'part' and strpos(v_norm, private.chat_normalize(t.term)) > 0))
      or exists (select 1 from private.blocked_terms b where v_norm = private.chat_normalize(b.term));
    if v_hit then
      bad_words := bad_words + 1;
      v_out := v_out || repeat('*', least(greatest(char_length(v_word), 3), 10));
    elsif char_length(regexp_replace(v_word, '\D', '', 'g')) >= 8
       or v_word ~* '(https?:|www\.|\.(com|net|org|id|gg|io|me|co|ly|xyz)(/|$)|discord|wa\.me|t\.me|bit\.ly)' then
      -- personal info protection: phone numbers and links are hidden (no strike)
      v_out := v_out || '***'::text;
    else
      v_out := v_out || v_word;
    end if;
  end loop;
  censored := array_to_string(v_out, ' ');
end $$;

-- The general text filter (usernames, bios, reviews, AI prompts …) also uses the chat word list now.
create or replace function private.text_is_clean(p_text text) returns boolean
language sql stable security definer set search_path = '' as $$
  select p_text is null or (
    not exists (
      select 1 from private.blocked_terms t
      where lower(p_text) ~ ('\m' || regexp_replace(t.term, '([.^$*+?()\[\]{}|\\])', '\\\1', 'g') || '\M'))
    and (select c.bad_words = 0 from private.chat_censor(regexp_replace(p_text, '[_.-]+', ' ', 'g')) c));
$$;

-- ---------------------------------------------------------------------------
-- Strikes / mutes and stored messages. No client policies: only the functions below touch them.
-- ---------------------------------------------------------------------------
create table public.chat_strikes (
  user_id         uuid primary key references public.profiles (id) on delete cascade,
  strikes         integer not null default 0 check (strikes >= 0),
  last_strike_at  timestamptz,
  muted_until     timestamptz
);
alter table public.chat_strikes enable row level security;
revoke all on public.chat_strikes from anon, authenticated;

create table public.chat_messages (
  id          uuid primary key default gen_random_uuid(),
  game_id     uuid not null references public.games (id) on delete cascade,
  room        smallint not null check (room between 1 and 50),
  user_id     uuid not null references public.profiles (id) on delete cascade,
  body        text not null check (char_length(body) between 1 and 200),
  had_bad_words boolean not null default false,
  created_at  timestamptz not null default now()
);
create index chat_messages_created_idx on public.chat_messages (created_at);
create index chat_messages_user_idx on public.chat_messages (user_id);
create index chat_messages_game_idx on public.chat_messages (game_id);
alter table public.chat_messages enable row level security;
revoke all on public.chat_messages from anon, authenticated;
create policy chat_messages_staff_read on public.chat_messages for select to authenticated using (private.is_staff());
grant select on public.chat_messages to authenticated;

-- ---------------------------------------------------------------------------
-- send_chat
-- ---------------------------------------------------------------------------
create function public.send_chat(p_game_id uuid, p_room integer, p_text text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  v_uid     uuid := private.require_active();
  v_text    text := btrim(regexp_replace(coalesce(p_text, ''), '[\r\n\t]+', ' ', 'g'));
  v_strike  public.chat_strikes;
  v_clean   record;
  v_name    text;
  v_id      uuid;
  v_warning text;
  v_mute    integer := 0;
begin
  if char_length(v_text) < 1 or char_length(v_text) > 120 then
    perform private.raise_error('VALIDATION_FAILED', 'Pesan harus 1–120 huruf.');
  end if;
  if p_room is null or p_room < 1 or p_room > 50
     or not exists (select 1 from public.games g where g.id = p_game_id and g.status = 'published') then
    perform private.raise_error('NOT_FOUND', 'Ruangan chat tidak ditemukan.');
  end if;

  select * into v_strike from public.chat_strikes where user_id = v_uid for update;
  if found and v_strike.muted_until is not null and v_strike.muted_until > now() then
    perform private.raise_error('RATE_LIMITED', format('🔇 Chat kamu dimatikan %s menit lagi karena berkata kasar.',
      ceil(extract(epoch from (v_strike.muted_until - now())) / 60)::integer));
  end if;
  perform private.enforce_rate_limit('chat', 6, 15);

  select * into v_clean from private.chat_censor(v_text);
  if v_clean.bad_words > 0 then
    insert into public.chat_strikes as s (user_id, strikes, last_strike_at)
    values (v_uid, 1, now())
    on conflict (user_id) do update
      set strikes = case when s.last_strike_at is null or s.last_strike_at < now() - interval '24 hours' then 1 else s.strikes + 1 end,
          last_strike_at = now()
    returning * into v_strike;
    if v_strike.strikes = 1 then
      v_warning := '⚠️ Kata kasar disensor. Kalau berkata kasar lagi, chat kamu dimatikan 1 jam.';
    else
      v_mute := case when v_strike.strikes = 2 then 60 else 240 end;
      update public.chat_strikes set muted_until = now() + make_interval(mins => v_mute) where user_id = v_uid;
      v_warning := format('🔇 Kamu berkata kasar lagi. Chat kamu dimatikan %s jam.', v_mute / 60);
    end if;
  end if;

  select p.username into v_name from public.profiles p where p.id = v_uid;
  insert into public.chat_messages (game_id, room, user_id, body, had_bad_words)
  values (p_game_id, p_room, v_uid, v_clean.censored, v_clean.bad_words > 0) returning id into v_id;
  perform realtime.send(
    jsonb_build_object('id', v_id, 'k', v_uid, 'name', v_name, 'text', v_clean.censored),
    'chat', format('chat:%s:%s', p_game_id, p_room), true);

  if random() < 0.02 then
    delete from public.chat_messages where created_at < now() - interval '7 days';
  end if;
  return jsonb_build_object('id', v_id, 'text', v_clean.censored, 'censored', v_clean.censored <> regexp_replace(v_text, '\s+', ' ', 'g'),
                            'warning', v_warning, 'muted_minutes', v_mute);
end $$;
revoke all on function public.send_chat(uuid, integer, text) from public, anon;
grant execute on function public.send_chat(uuid, integer, text) to authenticated;

-- Report a chat message: files a user report (Admin → reports) with the message and the sender's recent lines.
create function public.report_chat_message(p_message_id uuid, p_reason public.report_reason) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  v_uid  uuid := private.require_active();
  v_msg  public.chat_messages;
  v_ctx  text;
  v_game text;
begin
  select * into v_msg from public.chat_messages where id = p_message_id;
  if not found then perform private.raise_error('NOT_FOUND', 'Pesan tidak ditemukan (pesan lama dihapus setelah 7 hari).'); end if;
  select title into v_game from public.games where id = v_msg.game_id;
  select string_agg(to_char(m.created_at at time zone 'utc', 'HH24:MI') || ' ' || m.body, ' | ' order by m.created_at)
    into v_ctx
    from (select * from public.chat_messages
           where user_id = v_msg.user_id and game_id = v_msg.game_id and room = v_msg.room
             and created_at between v_msg.created_at - interval '10 minutes' and v_msg.created_at + interval '2 minutes'
           order by created_at desc limit 8) m;
  return public.report_user(v_msg.user_id, p_reason,
    left(format('Chat di game "%s" ruangan %s. Pesan: "%s". Pesan lain (UTC): %s', v_game, v_msg.room, v_msg.body, v_ctx), 1000));
end $$;
revoke all on function public.report_chat_message(uuid, public.report_reason) from public, anon;
grant execute on function public.report_chat_message(uuid, public.report_reason) to authenticated;

-- ---------------------------------------------------------------------------
-- Realtime: players may RECEIVE on chat:<game>:<room> of a published game; nobody may send there directly.
-- ---------------------------------------------------------------------------
create function private.can_read_chat_room(p_topic text) returns boolean
language sql stable security definer set search_path = '' as $$
  select private.is_active()
     and p_topic ~ '^chat:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}:[0-9]{1,2}$'
     and exists (select 1 from public.games g where g.id = (split_part(p_topic, ':', 2))::uuid and g.status = 'published');
$$;
revoke all on function private.can_read_chat_room(text) from public, anon;
grant execute on function private.can_read_chat_room(text) to authenticated;

create policy "bloxa chat rooms: receive"
  on realtime.messages for select to authenticated
  using (realtime.messages.extension = 'broadcast' and private.can_read_chat_room((select realtime.topic())));
