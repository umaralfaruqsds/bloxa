-- BLOXA V2 â€” 0004 Avatar system and marketplace.
-- Virtual credits only: earned through approved rewards, spent on cosmetic items.
-- No real money, no withdrawals, no user-to-user trading in V2.
-- Every balance change goes through private.apply_credit_change (row-locked, idempotent, ledgered).

create type public.avatar_slot as enum ('hat', 'hair', 'face', 'shirt', 'pants', 'shoes', 'accessory', 'back');
create type public.item_rarity as enum ('common', 'uncommon', 'rare', 'epic', 'legendary');
create type public.inventory_source as enum ('default', 'purchase', 'reward', 'grant');
create type public.transaction_kind as enum ('reward', 'purchase', 'refund', 'adjustment');

create table public.avatar_catalog (
  id          uuid primary key default gen_random_uuid(),
  slug        text not null unique check (slug ~ '^[a-z0-9-]{2,48}$'),
  name        text not null check (char_length(name) between 2 and 48),
  slot        public.avatar_slot not null,
  rarity      public.item_rarity not null default 'common',
  -- Vector appearance rendered natively by both clients (no bitmap assets required):
  -- {"shape": "<shape key>", "primary": "#RRGGBB", "secondary": "#RRGGBB"}
  appearance  jsonb not null check (
                jsonb_typeof(appearance) = 'object'
                and (appearance ->> 'shape') ~ '^[a-z0-9_]{2,32}$'
                and (appearance ->> 'primary') ~ '^#[0-9A-Fa-f]{6}$'
                and (appearance ->> 'secondary') ~ '^#[0-9A-Fa-f]{6}$'),
  asset_path  text check (asset_path is null or char_length(asset_path) <= 300),
  is_default  boolean not null default false,
  is_active   boolean not null default true,
  created_at  timestamptz not null default now()
);
create index avatar_catalog_slot_idx on public.avatar_catalog (slot) where is_active;

create table public.avatar_inventory (
  user_id      uuid not null references public.profiles (id) on delete cascade,
  item_id      uuid not null references public.avatar_catalog (id) on delete restrict,
  source       public.inventory_source not null,
  acquired_at  timestamptz not null default now(),
  primary key (user_id, item_id)
);
create index avatar_inventory_item_idx on public.avatar_inventory (item_id);

create table public.avatar_equipment (
  user_id     uuid not null references public.profiles (id) on delete cascade,
  slot        public.avatar_slot not null,
  item_id     uuid not null references public.avatar_catalog (id) on delete cascade,
  updated_at  timestamptz not null default now(),
  primary key (user_id, slot),
  foreign key (user_id, item_id) references public.avatar_inventory (user_id, item_id) on delete cascade
);
create index avatar_equipment_item_idx on public.avatar_equipment (item_id);
create index avatar_equipment_user_item_idx on public.avatar_equipment (user_id, item_id);

create table public.marketplace_items (
  id                uuid primary key default gen_random_uuid(),
  catalog_item_id   uuid not null unique references public.avatar_catalog (id) on delete cascade,
  price_credits     integer not null check (price_credits between 1 and 1000000),
  is_listed         boolean not null default true,
  available_from    timestamptz,
  available_until   timestamptz,
  created_at        timestamptz not null default now(),
  check (available_until is null or available_from is null or available_until > available_from)
);
create index marketplace_items_listed_idx on public.marketplace_items (is_listed, price_credits);

create table public.marketplace_transactions (
  id                   bigint generated always as identity primary key,
  user_id              uuid not null references public.profiles (id) on delete cascade,
  kind                 public.transaction_kind not null,
  amount               integer not null check (amount <> 0),
  balance_after        integer not null check (balance_after >= 0),
  marketplace_item_id  uuid references public.marketplace_items (id) on delete set null,
  reward_id            text,
  reason               text not null check (char_length(reason) between 1 and 200),
  idempotency_key      text not null check (char_length(idempotency_key) between 8 and 100),
  created_at           timestamptz not null default now(),
  unique (user_id, idempotency_key)
);
create index marketplace_transactions_user_idx on public.marketplace_transactions (user_id, created_at desc);
create index marketplace_transactions_item_idx on public.marketplace_transactions (marketplace_item_id);

-- Approved reward definitions (what credits can be earned for, and how often).
create table public.credit_rewards (
  id           text primary key check (id ~ '^[a-z0-9_]{2,40}$'),
  description  text not null,
  amount       integer not null check (amount between 1 and 10000),
  daily_cap    integer not null default 1 check (daily_cap between 1 and 100),
  is_active    boolean not null default true,
  created_at   timestamptz not null default now()
);

-- ---------------------------------------------------------------------------
-- Ledger core
-- ---------------------------------------------------------------------------
create function private.apply_credit_change(
  p_user_id uuid, p_amount integer, p_kind public.transaction_kind, p_reason text,
  p_idempotency_key text, p_marketplace_item_id uuid default null, p_reward_id text default null)
returns public.marketplace_transactions
language plpgsql security definer set search_path = '' as $$
declare v_wallet public.wallets; v_tx public.marketplace_transactions;
begin
  select * into v_tx from public.marketplace_transactions
   where user_id = p_user_id and idempotency_key = p_idempotency_key;
  if found then
    return v_tx; -- replay of an already-applied request
  end if;
  select * into v_wallet from public.wallets where user_id = p_user_id for update;
  if not found then perform private.raise_error('NOT_FOUND', 'Wallet not found.'); end if;
  if v_wallet.balance + p_amount < 0 then
    perform private.raise_error('INSUFFICIENT_FUNDS', 'Not enough credits.');
  end if;
  update public.wallets
     set balance = balance + p_amount,
         lifetime_earned = lifetime_earned + greatest(p_amount, 0) * (p_kind = 'reward')::int
   where user_id = p_user_id
   returning * into v_wallet;
  insert into public.marketplace_transactions
    (user_id, kind, amount, balance_after, marketplace_item_id, reward_id, reason, idempotency_key)
  values (p_user_id, p_kind, p_amount, v_wallet.balance, p_marketplace_item_id, p_reward_id, p_reason, p_idempotency_key)
  returning * into v_tx;
  return v_tx;
end $$;

create function private.grant_reward_internal(p_user_id uuid, p_reward_id text, p_idempotency_key text)
returns public.marketplace_transactions
language plpgsql security definer set search_path = '' as $$
declare v_reward public.credit_rewards; v_today integer; v_tx public.marketplace_transactions;
begin
  select * into v_reward from public.credit_rewards where id = p_reward_id and is_active;
  if not found then perform private.raise_error('NOT_FOUND', 'Unknown or inactive reward.'); end if;
  select * into v_tx from public.marketplace_transactions
   where user_id = p_user_id and idempotency_key = p_idempotency_key;
  if found then return v_tx; end if;
  perform pg_advisory_xact_lock(hashtext(p_user_id::text || p_reward_id));
  select count(*) into v_today from public.marketplace_transactions
   where user_id = p_user_id and reward_id = p_reward_id and created_at >= date_trunc('day', now());
  if v_today >= v_reward.daily_cap then
    perform private.raise_error('REWARD_LIMIT_REACHED', 'This reward has already been claimed today.');
  end if;
  v_tx := private.apply_credit_change(p_user_id, v_reward.amount, 'reward', v_reward.description,
                                      p_idempotency_key, null, p_reward_id);
  perform private.notify(p_user_id, 'reward_granted',
    jsonb_build_object('reward_id', p_reward_id, 'amount', v_reward.amount));
  return v_tx;
end $$;

create function private.tx_json(p_tx public.marketplace_transactions) returns jsonb
language sql immutable set search_path = '' as $$
  select jsonb_build_object('id', p_tx.id, 'kind', p_tx.kind, 'amount', p_tx.amount,
    'balance_after', p_tx.balance_after, 'marketplace_item_id', p_tx.marketplace_item_id,
    'reward_id', p_tx.reward_id, 'reason', p_tx.reason, 'created_at', p_tx.created_at);
$$;

-- New players receive every default catalog item and wear the first default per slot.
create function private.grant_default_items() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  insert into public.avatar_inventory (user_id, item_id, source)
  select new.id, c.id, 'default' from public.avatar_catalog c where c.is_default and c.is_active
  on conflict do nothing;
  insert into public.avatar_equipment (user_id, slot, item_id)
  select distinct on (c.slot) new.id, c.slot, c.id
    from public.avatar_catalog c where c.is_default and c.is_active
   order by c.slot, c.created_at, c.slug
  on conflict do nothing;
  return new;
end $$;
create trigger profiles_grant_default_items after insert on public.profiles
  for each row execute function private.grant_default_items();

-- ---------------------------------------------------------------------------
-- RPCs
-- ---------------------------------------------------------------------------
create function public.purchase_item(p_marketplace_item_id uuid, p_idempotency_key text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  v_uid  uuid := private.require_active();
  v_item public.marketplace_items;
  v_tx   public.marketplace_transactions;
begin
  perform private.enforce_rate_limit('purchase', 30, 3600);
  select * into v_tx from public.marketplace_transactions
   where user_id = v_uid and idempotency_key = p_idempotency_key;
  if found then
    return jsonb_build_object('transaction', private.tx_json(v_tx), 'balance', v_tx.balance_after);
  end if;
  select * into v_item from public.marketplace_items where id = p_marketplace_item_id;
  if not found or not v_item.is_listed
     or (v_item.available_from is not null and v_item.available_from > now())
     or (v_item.available_until is not null and v_item.available_until <= now()) then
    perform private.raise_error('NOT_FOUND', 'This item is not for sale.');
  end if;
  if exists (select 1 from public.avatar_inventory where user_id = v_uid and item_id = v_item.catalog_item_id) then
    perform private.raise_error('ALREADY_OWNED', 'You already own this item.');
  end if;
  v_tx := private.apply_credit_change(v_uid, -v_item.price_credits, 'purchase',
                                      'Marketplace purchase', p_idempotency_key, v_item.id, null);
  insert into public.avatar_inventory (user_id, item_id, source) values (v_uid, v_item.catalog_item_id, 'purchase');
  return jsonb_build_object('transaction', private.tx_json(v_tx), 'balance', v_tx.balance_after);
end $$;

create function public.claim_daily_reward() returns jsonb
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := private.require_active(); v_tx public.marketplace_transactions;
begin
  v_tx := private.grant_reward_internal(v_uid, 'daily_login', 'daily_login:' || to_char(now() at time zone 'utc', 'YYYY-MM-DD'));
  return jsonb_build_object('transaction', private.tx_json(v_tx), 'balance', v_tx.balance_after);
end $$;

-- Trusted game servers only (service_role via the grant-reward Edge Function).
create function public.grant_reward(p_user_id uuid, p_reward_id text, p_idempotency_key text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare v_tx public.marketplace_transactions;
begin
  if coalesce(auth.role(), '') <> 'service_role' then
    perform private.raise_error('FORBIDDEN', 'Rewards can only be granted by the BLOXA server.');
  end if;
  v_tx := private.grant_reward_internal(p_user_id, p_reward_id, p_idempotency_key);
  return jsonb_build_object('transaction', private.tx_json(v_tx), 'balance', v_tx.balance_after);
end $$;

create function public.equip_item(p_item_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := private.require_active(); v_slot public.avatar_slot;
begin
  select c.slot into v_slot from public.avatar_catalog c
   join public.avatar_inventory i on i.item_id = c.id and i.user_id = v_uid
   where c.id = p_item_id;
  if v_slot is null then perform private.raise_error('NOT_OWNED', 'You do not own this item.'); end if;
  insert into public.avatar_equipment (user_id, slot, item_id) values (v_uid, v_slot, p_item_id)
  on conflict (user_id, slot) do update set item_id = excluded.item_id, updated_at = now();
end $$;

create function public.unequip_slot(p_slot public.avatar_slot) returns void
language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := private.require_active();
begin
  delete from public.avatar_equipment where user_id = v_uid and slot = p_slot;
end $$;

-- ---------------------------------------------------------------------------
-- RLS + privileges
-- ---------------------------------------------------------------------------
alter table public.avatar_catalog           enable row level security;
alter table public.avatar_inventory         enable row level security;
alter table public.avatar_equipment         enable row level security;
alter table public.marketplace_items        enable row level security;
alter table public.marketplace_transactions enable row level security;
alter table public.credit_rewards           enable row level security;

revoke all on public.avatar_catalog, public.avatar_inventory, public.avatar_equipment, public.marketplace_items,
  public.marketplace_transactions, public.credit_rewards from anon, authenticated;

grant select on public.avatar_catalog to anon, authenticated;
create policy avatar_catalog_select_active on public.avatar_catalog for select to anon, authenticated
  using (is_active or private.is_staff());

grant select on public.avatar_inventory to authenticated;
create policy avatar_inventory_select_own on public.avatar_inventory for select to authenticated
  using (user_id = (select auth.uid()));

grant select on public.avatar_equipment to authenticated;
create policy avatar_equipment_select_authenticated on public.avatar_equipment for select to authenticated
  using (true);

grant select on public.marketplace_items to anon, authenticated;
create policy marketplace_items_select_listed on public.marketplace_items for select to anon, authenticated
  using (is_listed or private.is_staff());

grant select on public.marketplace_transactions to authenticated;
create policy marketplace_transactions_select_own on public.marketplace_transactions for select to authenticated
  using (user_id = (select auth.uid()));

grant select on public.credit_rewards to authenticated;
create policy credit_rewards_select_active on public.credit_rewards for select to authenticated using (is_active);

revoke execute on function private.apply_credit_change(uuid, integer, public.transaction_kind, text, text, uuid, text),
  private.grant_reward_internal(uuid, text, text), private.tx_json(public.marketplace_transactions)
  from public, anon, authenticated;

revoke execute on function public.purchase_item(uuid, text), public.claim_daily_reward(),
  public.grant_reward(uuid, text, text), public.equip_item(uuid), public.unequip_slot(public.avatar_slot)
  from public, anon;
grant execute on function public.purchase_item(uuid, text), public.claim_daily_reward(),
  public.equip_item(uuid), public.unequip_slot(public.avatar_slot) to authenticated;
revoke execute on function public.grant_reward(uuid, text, text) from authenticated;
grant execute on function public.grant_reward(uuid, text, text) to service_role;
