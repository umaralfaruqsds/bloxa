-- BLOXA V2 — RLS / authorization / business-rule test suite.
--
-- Runs entirely inside ONE DO block and ALWAYS ends by raising an exception, so every row it
-- creates (test auth users included) is rolled back. Safe to run against any environment.
--   * Success output:  ERROR:  BLOXA_TESTS_PASSED: <n> checks
--   * Failure output:  ERROR:  <assertion message>   (or TESTFAIL: ...)
-- Run with:  scripts/run-backend-tests.ps1   or paste into the Supabase SQL editor.

do $tests$
declare
  a uuid := gen_random_uuid();   -- player / later developer
  b uuid := gen_random_uuid();   -- player
  s uuid := gen_random_uuid();   -- moderator
  d uuid := gen_random_uuid();   -- signup with a taken username
  n integer := 0;
  v_int integer; v_text text; v_json jsonb; v_uuid uuid;
  g uuid; ver uuid; pub uuid; scarf uuid; crown uuid; scarf_cat uuid; crown_cat uuid;
  manifest jsonb := '{"format":"bloxa-package","format_version":"1","runtime":"bloxa-scene-v1","entry_scene":"scenes/main.json","title":"Test"}';
begin
  -- ===== signup hook ========================================================================
  insert into auth.users (id, instance_id, aud, role, email, encrypted_password, raw_user_meta_data, created_at, updated_at)
  values
    (a, '00000000-0000-0000-0000-000000000000', 'authenticated', 'authenticated', 'a@test.bloxa.invalid', '', '{"username":"TestAlpha","display_name":"Alpha"}', now(), now()),
    (b, '00000000-0000-0000-0000-000000000000', 'authenticated', 'authenticated', 'b@test.bloxa.invalid', '', '{"username":"TestBravo"}', now(), now()),
    (s, '00000000-0000-0000-0000-000000000000', 'authenticated', 'authenticated', 's@test.bloxa.invalid', '', '{"username":"TestStaff"}', now(), now()),
    (d, '00000000-0000-0000-0000-000000000000', 'authenticated', 'authenticated', 'd@test.bloxa.invalid', '', '{"username":"testalpha"}', now(), now());

  select username into v_text from public.profiles where id = a;
  assert v_text = 'TestAlpha', 'signup: profile username from metadata'; n := n + 1;
  select display_name into v_text from public.profiles where id = b;
  assert v_text = 'TestBravo', 'signup: display_name falls back to username'; n := n + 1;
  select username into v_text from public.profiles where id = d;
  assert v_text like 'player\_%', 'signup: taken username (case-insensitive) falls back to generated'; n := n + 1;
  assert (select count(*) from public.user_settings where user_id = a) = 1, 'signup: settings row'; n := n + 1;
  assert (select state from public.account_status where user_id = a) = 'active', 'signup: account active'; n := n + 1;
  assert (select balance from public.wallets where user_id = a) = 0, 'signup: wallet at zero'; n := n + 1;
  assert (select count(*) from public.avatar_inventory where user_id = a and source = 'default') = 5, 'signup: 5 default items'; n := n + 1;
  assert (select count(*) from public.avatar_equipment where user_id = a) = 5, 'signup: 5 equipped slots'; n := n + 1;

  update public.account_status set staff_role = 'moderator' where user_id = s;  -- bootstrap as owner
  insert into private.blocked_terms (term) values ('zzbadword');
  select id, catalog_item_id into scarf, scarf_cat from public.marketplace_items mi
    where catalog_item_id = (select id from public.avatar_catalog where slug = 'acc-scarf-mint');
  select id, catalog_item_id into crown, crown_cat from public.marketplace_items mi
    where catalog_item_id = (select id from public.avatar_catalog where slug = 'hat-crown-gold');

  -- ===== anon ===============================================================================
  perform set_config('request.jwt.claims', '{"role":"anon"}', true);
  set local role anon;
  assert (select count(*) from public.game_categories) >= 8, 'anon: can list categories'; n := n + 1;
  assert (select count(*) from public.marketplace_items) >= 13, 'anon: can browse store'; n := n + 1;
  -- anon: only id/username/display_name of developers with a published game (migration 0011)
  assert (select count(*) from public.profiles) = 0, 'anon: no profiles visible without published games'; n := n + 1;
  begin
    perform bio from public.profiles limit 1;
    raise exception 'TESTFAIL: anon must not read profile bio';
  exception when insufficient_privilege then n := n + 1; end;
  assert public.username_available('FreshName') and not public.username_available('testalpha'),
    'anon: username_available'; n := n + 1;
  reset role;

  -- ===== player A: own data only ============================================================
  perform set_config('request.jwt.claims', json_build_object('sub', a, 'role', 'authenticated')::text, true);
  set local role authenticated;

  v_json := public.get_my_account();
  assert v_json #>> '{profile,username}' = 'TestAlpha' and (v_json #>> '{wallet,balance}')::int = 0, 'A: get_my_account'; n := n + 1;

  update public.profiles set display_name = 'Hacked' where id = b;
  get diagnostics v_int = row_count;
  assert v_int = 0, 'A: cannot update another profile'; n := n + 1;

  update public.profiles set display_name = 'Alpha Prime', bio = 'hello' where id = a;
  get diagnostics v_int = row_count;
  assert v_int = 1, 'A: can update own profile'; n := n + 1;

  begin
    update public.profiles set created_at = now() - interval '9 years' where id = a;
    raise exception 'TESTFAIL: created_at must not be client-writable';
  exception when insufficient_privilege then n := n + 1; end;

  begin
    update public.account_status set staff_role = 'admin' where user_id = a;
    raise exception 'TESTFAIL: account_status must not be client-writable';
  exception when insufficient_privilege then n := n + 1; end;

  begin
    update public.wallets set balance = 999999 where user_id = a;
    raise exception 'TESTFAIL: wallets must not be client-writable';
  exception when insufficient_privilege then n := n + 1; end;

  begin
    insert into public.developer_permissions (user_id, can_publish) values (a, true);
    raise exception 'TESTFAIL: developer_permissions must not be client-writable';
  exception when insufficient_privilege then n := n + 1; end;

  begin
    insert into public.games (title) values ('Sneaky Game');
    raise exception 'TESTFAIL: non-developer must not create games';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'FORBIDDEN', 'A: non-developer game insert -> FORBIDDEN, got ' || sqlerrm; n := n + 1;
  end;

  begin
    perform public.grant_reward(a, 'daily_login', 'self-grant-0001');
    raise exception 'TESTFAIL: grant_reward must be service-role only';
  exception when insufficient_privilege then n := n + 1; end;

  begin
    perform public.review_developer_application(a, true, 'self');
    raise exception 'TESTFAIL: players must not approve developers';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'FORBIDDEN', 'A: review_developer_application -> FORBIDDEN, got ' || sqlerrm; n := n + 1;
  end;

  assert (select count(*) from public.wallets) = 1, 'A: sees only own wallet'; n := n + 1;
  assert (select count(*) from public.account_status) = 1, 'A: sees only own account_status'; n := n + 1;

  -- text filter
  begin
    update public.profiles set display_name = 'hi zzbadword' where id = a;
    raise exception 'TESTFAIL: blocked term accepted';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'TEXT_REJECTED', 'text filter -> TEXT_REJECTED, got ' || sqlerrm; n := n + 1;
  end;

  -- ===== economy ============================================================================
  v_json := public.claim_daily_reward();
  assert (v_json ->> 'balance')::int = 25, 'economy: daily reward credits 25'; n := n + 1;
  begin
    perform public.claim_daily_reward();
    raise exception 'TESTFAIL: daily reward claimed twice';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'REWARD_LIMIT_REACHED', 'economy: second claim -> REWARD_LIMIT_REACHED, got ' || sqlerrm; n := n + 1;
  end;
  begin
    perform public.purchase_item(crown, 'purchase-crown-0001');
    raise exception 'TESTFAIL: purchase without funds succeeded';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'INSUFFICIENT_FUNDS', 'economy: INSUFFICIENT_FUNDS, got ' || sqlerrm; n := n + 1;
  end;
  reset role;
  perform private.apply_credit_change(a, 100, 'adjustment', 'test top-up', 'test-topup-0001');
  set local role authenticated;

  v_json := public.purchase_item(scarf, 'purchase-scarf-0001');
  assert (v_json ->> 'balance')::int = 90, 'economy: purchase deducts price (125-35)'; n := n + 1;
  v_json := public.purchase_item(scarf, 'purchase-scarf-0001');
  assert (v_json ->> 'balance')::int = 90, 'economy: idempotent replay does not double-charge'; n := n + 1;
  begin
    perform public.purchase_item(scarf, 'purchase-scarf-0002');
    raise exception 'TESTFAIL: bought an owned item';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'ALREADY_OWNED', 'economy: ALREADY_OWNED, got ' || sqlerrm; n := n + 1;
  end;
  perform public.equip_item(scarf_cat);
  assert (select item_id from public.avatar_equipment where user_id = a and slot = 'accessory') = scarf_cat,
    'avatar: equip owned item'; n := n + 1;
  begin
    perform public.equip_item(crown_cat);
    raise exception 'TESTFAIL: equipped an unowned item';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'NOT_OWNED', 'avatar: NOT_OWNED, got ' || sqlerrm; n := n + 1;
  end;
  assert (select count(*) from public.marketplace_transactions) = 3, 'economy: A sees own 3 ledger rows'; n := n + 1;

  -- ===== social =============================================================================
  v_json := public.send_friend_request('testbravo');
  assert v_json ->> 'status' = 'pending' and v_json ->> 'direction' = 'outgoing', 'social: request sent'; n := n + 1;
  reset role;
  perform set_config('request.jwt.claims', json_build_object('sub', b, 'role', 'authenticated')::text, true);
  set local role authenticated;
  v_json := public.list_friends();
  assert v_json -> 0 ->> 'direction' = 'incoming', 'social: B sees incoming request'; n := n + 1;
  assert (select count(*) from public.notifications where kind = 'friend_request') = 1, 'social: B notified'; n := n + 1;
  perform public.respond_friend_request((v_json -> 0 ->> 'id')::uuid, true);
  assert public.list_friends() -> 0 ->> 'direction' = 'mutual', 'social: accepted -> mutual'; n := n + 1;
  perform public.block_user(a);
  assert jsonb_array_length(public.list_friends()) = 0, 'social: block removes friendship'; n := n + 1;
  reset role;
  perform set_config('request.jwt.claims', json_build_object('sub', a, 'role', 'authenticated')::text, true);
  set local role authenticated;
  begin
    perform public.send_friend_request('TestBravo');
    raise exception 'TESTFAIL: request to a player who blocked you';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'FORBIDDEN', 'social: blocked -> FORBIDDEN, got ' || sqlerrm; n := n + 1;
  end;
  assert (select count(*) from public.blocked_users) = 0, 'social: A cannot see B''s block list'; n := n + 1;

  -- ===== developer program & publishing =====================================================
  v_json := public.apply_for_developer('Alpha Studio', 'We make obbies.', 'https://alpha.example');
  assert v_json ->> 'application_status' = 'pending', 'dev: application pending'; n := n + 1;
  reset role;
  perform set_config('request.jwt.claims', json_build_object('sub', s, 'role', 'authenticated')::text, true);
  set local role authenticated;
  perform public.review_developer_application(a, true, 'Welcome');
  reset role;
  perform set_config('request.jwt.claims', json_build_object('sub', a, 'role', 'authenticated')::text, true);
  set local role authenticated;
  assert (select can_publish from public.developer_permissions where user_id = a), 'dev: approved -> can_publish'; n := n + 1;

  insert into public.games (title, description, category_id)
  values ('Sky Obby', 'Jump across floating islands.', (select id from public.game_categories where slug = 'obby'))
  returning id into g;
  assert (select status from public.games where id = g) = 'draft', 'dev: new game is draft'; n := n + 1;
  begin
    update public.games set status = 'published' where id = g;
    raise exception 'TESTFAIL: developer self-published';
  exception when insufficient_privilege then n := n + 1; end;
  insert into public.game_versions (game_id, version_label, changelog) values (g, '1.0.0', 'First release') returning id into ver;
  begin
    perform public.submit_game_version(ver, g::text || '/v1.bloxa', repeat('a', 64), manifest);
    raise exception 'TESTFAIL: submitted without an uploaded package';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'INVALID_PACKAGE', 'dev: missing package -> INVALID_PACKAGE, got ' || sqlerrm; n := n + 1;
  end;
  reset role;
  insert into storage.objects (bucket_id, name, owner, metadata)
  values ('game-packages', g::text || '/v1.bloxa', a, '{"size": 2048, "mimetype": "application/zip"}');
  set local role authenticated;
  begin
    perform public.submit_game_version(ver, g::text || '/v1.bloxa', repeat('a', 64), manifest || '{"scripts":["x.lua"]}');
    raise exception 'TESTFAIL: manifest with scripts accepted';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'INVALID_PACKAGE', 'dev: scripts rejected, got ' || sqlerrm; n := n + 1;
  end;
  v_json := public.submit_game_version(ver, g::text || '/v1.bloxa', repeat('a', 64), manifest);
  pub := (v_json ->> 'id')::uuid;
  assert (select status from public.games where id = g) = 'pending', 'dev: submit -> pending'; n := n + 1;

  reset role;
  perform set_config('request.jwt.claims', json_build_object('sub', b, 'role', 'authenticated')::text, true);
  set local role authenticated;
  assert not exists (select 1 from public.games where id = g), 'visibility: B cannot see pending game'; n := n + 1;
  reset role;
  perform set_config('request.jwt.claims', json_build_object('sub', s, 'role', 'authenticated')::text, true);
  set local role authenticated;
  perform public.review_publication(pub, true, 'Looks good');
  reset role;
  perform set_config('request.jwt.claims', '{"role":"anon"}', true);
  set local role anon;
  assert exists (select 1 from public.games where id = g and status = 'published'), 'visibility: anon sees published game'; n := n + 1;
  assert exists (select 1 from public.game_versions where id = ver), 'visibility: anon sees approved version'; n := n + 1;
  assert (select username from public.profiles where id = a) = 'TestAlpha', 'visibility: anon sees published developer credit'; n := n + 1;
  assert not exists (select 1 from public.profiles where id = b), 'visibility: anon cannot see non-developer players'; n := n + 1;
  reset role;

  perform set_config('request.jwt.claims', json_build_object('sub', b, 'role', 'authenticated')::text, true);
  set local role authenticated;
  insert into public.game_favorites (game_id) values (g);
  insert into public.game_reviews (game_id, rating, body) values (g, 5, 'Great jumps!');
  perform public.record_play(g);
  perform public.record_play(g);  -- inside 10-minute window: ignored
  reset role;
  assert (select favorite_count from public.games where id = g) = 1, 'games: favorite_count maintained'; n := n + 1;
  assert (select rating_avg from public.games where id = g) = 5.00, 'games: rating_avg maintained'; n := n + 1;
  assert (select play_count from public.games where id = g) = 1, 'games: play counted once per window'; n := n + 1;
  assert exists (select 1 from public.notifications where user_id = a and kind = 'game_approved'), 'games: developer notified'; n := n + 1;

  perform set_config('request.jwt.claims', json_build_object('sub', a, 'role', 'authenticated')::text, true);
  set local role authenticated;
  begin
    insert into public.game_reviews (game_id, rating) values (g, 5);
    raise exception 'TESTFAIL: developer reviewed own game';
  exception when insufficient_privilege then n := n + 1; end;
  assert (select count(*) from public.game_daily_stats where game_id = g) = 1, 'analytics: developer sees daily stats'; n := n + 1;
  reset role;

  -- ===== moderation =========================================================================
  perform set_config('request.jwt.claims', json_build_object('sub', b, 'role', 'authenticated')::text, true);
  set local role authenticated;
  v_uuid := public.report_user(a, 'harassment', 'test report');
  assert (select count(*) from public.user_reports) = 1, 'moderation: reporter sees own report'; n := n + 1;
  begin
    perform public.moderate_user(a, 'ban', 'nope');
    raise exception 'TESTFAIL: player used moderation';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'FORBIDDEN', 'moderation: player -> FORBIDDEN, got ' || sqlerrm; n := n + 1;
  end;
  reset role;
  perform set_config('request.jwt.claims', json_build_object('sub', s, 'role', 'authenticated')::text, true);
  set local role authenticated;
  perform public.moderate_user(a, 'suspend', 'Test suspension', 1, v_uuid);
  assert (select status from public.user_reports where id = v_uuid) = 'resolved', 'moderation: report resolved'; n := n + 1;
  assert (select count(*) from public.moderation_logs) >= 3, 'moderation: staff read audit log'; n := n + 1;
  reset role;
  perform set_config('request.jwt.claims', json_build_object('sub', a, 'role', 'authenticated')::text, true);
  set local role authenticated;
  begin
    perform public.send_friend_request('TestStaff');
    raise exception 'TESTFAIL: suspended player acted';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    assert sqlerrm = 'ACCOUNT_RESTRICTED', 'moderation: suspended -> ACCOUNT_RESTRICTED, got ' || sqlerrm; n := n + 1;
  end;
  begin
    perform 1 from public.moderation_logs;
    assert not found, 'moderation: players cannot read audit log'; n := n + 1;
  end;
  reset role;
  begin
    delete from public.moderation_logs;
    raise exception 'TESTFAIL: audit log deletable';
  exception when others then
    if sqlerrm like 'TESTFAIL%' then raise; end if;
    n := n + 1;
  end;

  raise exception 'BLOXA_TESTS_PASSED: % checks', n;
end
$tests$;
