-- BLOXA V2 — 0016 Safe chat: also hide phone numbers typed in groups of digits ("0812 3456 7890").

create or replace function private.chat_censor(p_text text, out censored text, out bad_words integer)
language plpgsql stable security definer set search_path = '' as $$
declare
  v_word text;
  v_norm text;
  v_hit  boolean;
  v_out  text[] := '{}';
begin
  bad_words := 0;
  -- phone numbers typed in groups ("0812 3456 7890", "0812-3456-7890", "+62 812…"): 8+ digits with single separators
  p_text := regexp_replace(p_text, '\+?\d([\s.-]?\d){7,}', '***', 'g');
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
