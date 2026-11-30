-- BLOXA V2 — 0010 claim_daily_reward returns REWARD_LIMIT_REACHED on a second claim the same UTC day.
-- Previously the idempotency key turned the second call into a silent replay (no double credit, but the
-- client could not tell the player it was already claimed). Found by backend/tests/rls_behaviour_tests.sql.
create or replace function public.claim_daily_reward() returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  v_uid uuid := private.require_active();
  v_key text := 'daily_login:' || to_char(now() at time zone 'utc', 'YYYY-MM-DD');
  v_tx  public.marketplace_transactions;
begin
  if exists (select 1 from public.marketplace_transactions where user_id = v_uid and idempotency_key = v_key) then
    perform private.raise_error('REWARD_LIMIT_REACHED', 'You already claimed today''s reward.');
  end if;
  v_tx := private.grant_reward_internal(v_uid, 'daily_login', v_key);
  return jsonb_build_object('transaction', private.tx_json(v_tx), 'balance', v_tx.balance_after);
end $$;
