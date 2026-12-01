-- BLOXA V2 — 0013 BLOXA Studio AI helper: per-account daily quota.
--
-- The studio-ai Edge Function calls public.consume_ai_credit(prompt) with the signed-in user's JWT before it
-- calls the AI provider. The function checks the account is active, runs the prompt through the same blocked-term
-- filter as the rest of BLOXA, and counts at most 20 AI requests per account per day (UTC).
-- The AI provider key itself lives only in the Edge Function secret ANTHROPIC_API_KEY, never in the database or apps.

create table public.ai_usage (
  user_id   uuid not null references public.profiles (id) on delete cascade,
  day       date not null default (now() at time zone 'utc')::date,
  requests  integer not null default 0 check (requests >= 0),
  primary key (user_id, day)
);
alter table public.ai_usage enable row level security;
-- no policies: only the security-definer function below touches this table
revoke all on public.ai_usage from anon, authenticated;

create function public.consume_ai_credit(p_prompt text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  v_uid uuid := private.require_active();
  v_limit constant integer := 20;
  v_used integer;
begin
  if p_prompt is null or char_length(btrim(p_prompt)) < 3 or char_length(p_prompt) > 300 then
    perform private.raise_error('VALIDATION_FAILED', 'Tulis permintaan 3–300 huruf.');
  end if;
  if not private.text_is_clean(p_prompt) then
    perform private.raise_error('TEXT_REJECTED', 'That text is not allowed on BLOXA.');
  end if;
  insert into public.ai_usage (user_id, day, requests)
  values (v_uid, (now() at time zone 'utc')::date, 1)
  on conflict (user_id, day) do update set requests = public.ai_usage.requests + 1
  returning requests into v_used;
  if v_used > v_limit then
    perform private.raise_error('RATE_LIMITED', 'Jatah AI hari ini sudah habis (20 per hari). Coba lagi besok.');
  end if;
  return jsonb_build_object('used', v_used, 'limit', v_limit, 'remaining', v_limit - v_used);
end $$;
revoke all on function public.consume_ai_credit(text) from public, anon;
grant execute on function public.consume_ai_credit(text) to authenticated;
