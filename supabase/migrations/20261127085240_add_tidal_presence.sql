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
  'Tidal-only online presence. Rows are written by authenticated server-side Edge Functions; stale rows are treated as offline and periodically purged. No IP, location, or hardware data is stored.';

do $$
begin
  if not exists (
    select 1 from cron.job where jobname = 'purge-stale-tidal-presence'
  ) then
    perform cron.schedule(
      'purge-stale-tidal-presence',
      '*/10 * * * *',
      $job$delete from public.tidal_presence where last_seen_at < now() - interval '10 minutes'$job$
    );
  end if;
end
$$;
