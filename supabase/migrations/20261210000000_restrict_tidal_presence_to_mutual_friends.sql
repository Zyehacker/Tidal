create table if not exists public.tidal_presence (
  user_id uuid primary key references auth.users(id) on delete cascade,
  client_version text not null default 'unknown'
    check (char_length(client_version) between 1 and 32),
  last_seen_at timestamptz not null default now(),
  created_at timestamptz not null default now()
);

create index if not exists tidal_presence_last_seen_idx
  on public.tidal_presence (last_seen_at);

alter table public.tidal_presence enable row level security;
revoke all on table public.tidal_presence from public, anon, authenticated;
grant select, insert, update, delete on table public.tidal_presence to service_role;

comment on table public.tidal_presence is
  'Tidal-only online presence. Reads and writes are restricted to the authenticated '
  'Edge Function using service_role; clients cannot directly access presence. '
  'Friend relationships are checked through the canonical are_users_friends RPC.';
