-- BLOXA local development seed (supabase db reset). NEVER run against production.
-- Reference data (categories, catalog, store, rewards) lives in migration 0007 so every environment has it.
-- Local dev accounts are created through the normal sign-up flow (or Studio) so passwords are never stored here.
-- After signing up locally, promote yourself to admin to use moderation tools:
--   update public.account_status set staff_role = 'admin'
--   where user_id = (select id from auth.users where email = 'you@example.test');

-- Example moderator-maintained filter term for local testing of TEXT_REJECTED:
insert into private.blocked_terms (term) values ('zzbadword') on conflict do nothing;
