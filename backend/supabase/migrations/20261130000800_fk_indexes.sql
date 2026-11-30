-- BLOXA V2 — 0008 Covering indexes for foreign keys flagged by the Supabase performance advisor.
create index if not exists developer_permissions_granted_by_idx on public.developer_permissions (granted_by);
create index if not exists developer_profiles_reviewed_by_idx  on public.developer_profiles (reviewed_by);
create index if not exists game_assets_uploaded_by_idx         on public.game_assets (uploaded_by);
create index if not exists game_publications_reviewed_by_idx   on public.game_publications (reviewed_by);
create index if not exists game_publications_submitted_by_idx  on public.game_publications (submitted_by);
create index if not exists game_reports_resolved_by_idx        on public.game_reports (resolved_by);
create index if not exists games_current_version_idx           on public.games (current_version_id);
create index if not exists user_reports_resolved_by_idx        on public.user_reports (resolved_by);
