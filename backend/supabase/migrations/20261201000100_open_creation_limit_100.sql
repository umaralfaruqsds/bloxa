-- BLOXA V2 — 0012 Everyone can create games; game limit 100.
--
-- Product decision (2026-12-01): every BLOXA account may create games without applying for the developer
-- program, up to 100 games each. Safety is unchanged: packages stay data-only and every publication is still
-- reviewed by a moderator (review_publication). Staff can still take creator access away (revoke_developer).

alter table public.developer_permissions alter column max_games set default 100;
update public.developer_permissions set max_games = 100 where max_games < 100;

-- Give every new account creator access at signup.
create function private.provision_creator() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  insert into public.developer_profiles (user_id, studio_name, application_status, review_note, reviewed_at)
  values (new.id, new.username, 'approved', 'Automatic creator access', now())
  on conflict (user_id) do nothing;
  insert into public.developer_permissions (user_id, can_publish, can_upload_assets, max_games)
  values (new.id, true, true, 100)
  on conflict (user_id) do nothing;
  return new;
end $$;
revoke all on function private.provision_creator() from public, anon, authenticated;

create trigger profiles_provision_creator after insert on public.profiles
  for each row execute function private.provision_creator();

-- Existing accounts: same access (pending/rejected applications become approved; revoked stays revoked).
insert into public.developer_profiles (user_id, studio_name, application_status, review_note, reviewed_at)
select p.id, p.username, 'approved', 'Automatic creator access', now()
from public.profiles p
on conflict (user_id) do update
  set application_status = 'approved', review_note = 'Automatic creator access', reviewed_at = now()
  where public.developer_profiles.application_status in ('pending', 'rejected');

insert into public.developer_permissions (user_id, can_publish, can_upload_assets, max_games)
select p.id, true, true, 100
from public.profiles p
join public.developer_profiles d on d.user_id = p.id and d.application_status = 'approved'
on conflict (user_id) do update set can_publish = true, can_upload_assets = true, max_games = 100;
