-- Tidal cape integration.
--
-- Tidal does not own a separate cape system. The cape source of truth is the
-- existing Aqua cosmetics/marketplace schema:
--   cosmetic_assets -> cosmetic_asset_frames -> marketplace_items
--   marketplace_purchases (ownership) + marketplace_equipped (selection)
--   private Storage bucket "aqua-cosmetics"
--
-- This migration only provisions/repairs the pieces the deployed tidal-capes
-- Edge Function and the Tidal client depend on. It is intentionally additive:
-- every statement is safe to re-run and a no-op on an already-provisioned
-- database. Publishing, purchase, and equip writes stay in the existing
-- service-role/admin RPCs; nothing here grants clients a second ownership path.

-- ---------------------------------------------------------------------------
-- Cosmetic assets (cape texture + animation metadata)
-- ---------------------------------------------------------------------------
create table if not exists public.cosmetic_assets (
  id uuid primary key default gen_random_uuid(),
  name text not null default '',
  description text not null default '',
  category text not null default 'cape',
  active boolean not null default false,
  status text not null default 'draft',
  storage_path text not null default '',
  preview_path text,
  content_type text not null default 'image/png',
  byte_size bigint not null default 0,
  animation_fps numeric not null default 0,
  animation_loop boolean not null default true,
  animation_frame_count integer not null default 1,
  resolution_width integer not null default 64,
  resolution_height integer not null default 32,
  frame_count integer not null default 1,
  frame_rate integer not null default 1,
  animation_format text not null default 'static',
  animation_frames jsonb not null default '[]'::jsonb,
  cape_config jsonb not null default '{}'::jsonb,
  created_by uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.cosmetic_assets
  add column if not exists name text not null default '',
  add column if not exists description text not null default '',
  add column if not exists category text not null default 'cape',
  add column if not exists active boolean not null default false,
  add column if not exists status text not null default 'draft',
  add column if not exists storage_path text not null default '',
  add column if not exists preview_path text,
  add column if not exists content_type text not null default 'image/png',
  add column if not exists byte_size bigint not null default 0,
  add column if not exists animation_fps numeric not null default 0,
  add column if not exists animation_loop boolean not null default true,
  add column if not exists animation_frame_count integer not null default 1,
  add column if not exists resolution_width integer not null default 64,
  add column if not exists resolution_height integer not null default 32,
  add column if not exists frame_count integer not null default 1,
  add column if not exists frame_rate integer not null default 1,
  add column if not exists animation_format text not null default 'static',
  add column if not exists animation_frames jsonb not null default '[]'::jsonb,
  add column if not exists cape_config jsonb not null default '{}'::jsonb,
  add column if not exists created_by uuid references auth.users(id) on delete set null,
  add column if not exists created_at timestamptz not null default now(),
  add column if not exists updated_at timestamptz not null default now();

-- ---------------------------------------------------------------------------
-- Cosmetic asset frames (one row per rendered animation frame)
-- ---------------------------------------------------------------------------
create table if not exists public.cosmetic_asset_frames (
  id uuid primary key default gen_random_uuid(),
  cosmetic_asset_id uuid not null references public.cosmetic_assets(id) on delete cascade,
  frame_index integer not null,
  storage_path text not null,
  content_type text not null default 'image/png',
  duration_ms integer not null default 100,
  created_at timestamptz not null default now(),
  constraint cosmetic_asset_frames_index_check
    check (frame_index between 0 and 63),
  constraint cosmetic_asset_frames_duration_check
    check (duration_ms between 20 and 10000),
  constraint cosmetic_asset_frames_unique_frame
    unique (cosmetic_asset_id, frame_index)
);

alter table public.cosmetic_asset_frames
  add column if not exists cosmetic_asset_id uuid references public.cosmetic_assets(id) on delete cascade,
  add column if not exists frame_index integer,
  add column if not exists storage_path text,
  add column if not exists content_type text not null default 'image/png',
  add column if not exists duration_ms integer not null default 100,
  add column if not exists created_at timestamptz not null default now();

-- cosmetic_asset_frames is the normalized read model used by tidal-capes and
-- marketplace-catalog. The existing Studio/admin writer keeps it aligned with
-- cosmetic_assets.animation_frames; this migration only provisions the storage
-- and does not overwrite frames that writer owns.
--
-- Normalize legacy metadata so the catalogue reader never sees nulls.
update public.cosmetic_assets
set animation_fps = coalesce(nullif(frame_rate, 0), 1)
where animation_fps is null;
update public.cosmetic_assets set animation_loop = true where animation_loop is null;
update public.cosmetic_assets a
set animation_frame_count = (
  select count(*)::integer
    from public.cosmetic_asset_frames f
   where f.cosmetic_asset_id = a.id
)
where a.animation_frame_count is null;

-- ---------------------------------------------------------------------------
-- Marketplace items and ownership/equip state
-- ---------------------------------------------------------------------------
create table if not exists public.marketplace_items (
  id uuid primary key default gen_random_uuid(),
  slug text not null unique,
  name text not null,
  description text not null default '',
  category text not null default 'cosmetic',
  price_crystals integer not null default 0 check (price_crystals >= 0),
  featured boolean not null default false,
  active boolean not null default true,
  asset_url text,
  preview_url text,
  cosmetic_asset_id uuid references public.cosmetic_assets(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.marketplace_items
  add column if not exists slug text,
  add column if not exists name text,
  add column if not exists description text not null default '',
  add column if not exists category text not null default 'cosmetic',
  add column if not exists price_crystals integer not null default 0,
  add column if not exists featured boolean not null default false,
  add column if not exists active boolean not null default true,
  add column if not exists asset_url text,
  add column if not exists preview_url text,
  add column if not exists cosmetic_asset_id uuid,
  add column if not exists created_at timestamptz not null default now(),
  add column if not exists updated_at timestamptz not null default now();

create table if not exists public.marketplace_purchases (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  item_id uuid not null references public.marketplace_items(id) on delete cascade,
  status text not null default 'pending',
  price_paid integer not null default 0,
  created_at timestamptz not null default now()
);

alter table public.marketplace_purchases
  add column if not exists user_id uuid,
  add column if not exists item_id uuid,
  add column if not exists status text not null default 'pending',
  add column if not exists price_paid integer not null default 0,
  add column if not exists created_at timestamptz not null default now();

create table if not exists public.marketplace_equipped (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  category text not null default 'cape',
  item_id uuid not null references public.marketplace_items(id) on delete cascade,
  equipped_at timestamptz not null default now()
);

alter table public.marketplace_equipped
  add column if not exists user_id uuid,
  add column if not exists category text not null default 'cape',
  add column if not exists item_id uuid,
  add column if not exists equipped_at timestamptz not null default now();

-- The deployed tidal-capes function embeds these relations by their PostgREST
-- foreign-key names. Add them only when missing, and leave existing constraints
-- untouched. NOT VALID keeps the migration from failing on pre-existing orphan
-- rows; PostgREST still resolves the relationship.
do $$
begin
  if to_regclass('public.marketplace_items') is null
     or to_regclass('public.cosmetic_assets') is null then
    return;
  end if;
  if not exists (
    select 1
    from pg_constraint
    where conrelid = 'public.marketplace_items'::regclass
      and contype = 'f'
      and conname = 'marketplace_items_cosmetic_asset_id_fkey'
  ) then
    alter table public.marketplace_items
      add constraint marketplace_items_cosmetic_asset_id_fkey
      foreign key (cosmetic_asset_id)
      references public.cosmetic_assets(id)
      on delete set null
      not valid;
  end if;
end $$;

do $$
begin
  if to_regclass('public.marketplace_equipped') is null
     or to_regclass('public.marketplace_items') is null then
    return;
  end if;
  if not exists (
    select 1
    from pg_constraint
    where conrelid = 'public.marketplace_equipped'::regclass
      and contype = 'f'
      and conname = 'marketplace_equipped_item_id_fkey'
  ) then
    alter table public.marketplace_equipped
      add constraint marketplace_equipped_item_id_fkey
      foreign key (item_id)
      references public.marketplace_items(id)
      on delete cascade
      not valid;
  end if;
end $$;

do $$
begin
  if to_regclass('public.cosmetic_asset_frames') is null
     or to_regclass('public.cosmetic_assets') is null then
    return;
  end if;
  if not exists (
    select 1
    from pg_constraint c
    join pg_attribute a
      on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
    where c.conrelid = 'public.cosmetic_asset_frames'::regclass
      and c.contype = 'f'
      and a.attname = 'cosmetic_asset_id'
  ) then
    alter table public.cosmetic_asset_frames
      add constraint cosmetic_asset_frames_cosmetic_asset_id_fkey
      foreign key (cosmetic_asset_id)
      references public.cosmetic_assets(id)
      on delete cascade
      not valid;
  end if;
end $$;

-- ---------------------------------------------------------------------------
-- Indexes for the exact queries used by tidal-capes and the Tidal client
-- ---------------------------------------------------------------------------
create index if not exists cosmetic_assets_category_active_idx
  on public.cosmetic_assets (category, active);

create index if not exists cosmetic_asset_frames_asset_frame_idx
  on public.cosmetic_asset_frames (cosmetic_asset_id, frame_index);

create index if not exists marketplace_items_asset_idx
  on public.marketplace_items (cosmetic_asset_id);

create index if not exists marketplace_items_active_category_idx
  on public.marketplace_items (active, category);

create index if not exists marketplace_purchases_user_status_item_idx
  on public.marketplace_purchases (user_id, status, item_id);

create index if not exists marketplace_equipped_user_category_idx
  on public.marketplace_equipped (user_id, category);

-- ---------------------------------------------------------------------------
-- Row level security
-- ---------------------------------------------------------------------------
alter table public.cosmetic_assets enable row level security;
alter table public.cosmetic_asset_frames enable row level security;
alter table public.marketplace_items enable row level security;
alter table public.marketplace_purchases enable row level security;
alter table public.marketplace_equipped enable row level security;

-- Authenticated clients may read published/active assets. Owners additionally
-- manage their own drafts (Cape Studio). Service-role writes bypass RLS.
drop policy if exists tidal_capes_asset_select on public.cosmetic_assets;
create policy tidal_capes_asset_select on public.cosmetic_assets
for select to authenticated
using (active = true or created_by = (select auth.uid()));

drop policy if exists tidal_capes_asset_insert on public.cosmetic_assets;
create policy tidal_capes_asset_insert on public.cosmetic_assets
for insert to authenticated
with check (created_by = (select auth.uid()));

drop policy if exists tidal_capes_asset_update on public.cosmetic_assets;
create policy tidal_capes_asset_update on public.cosmetic_assets
for update to authenticated
using (created_by = (select auth.uid()))
with check (created_by = (select auth.uid()));

drop policy if exists tidal_capes_asset_delete on public.cosmetic_assets;
create policy tidal_capes_asset_delete on public.cosmetic_assets
for delete to authenticated
using (created_by = (select auth.uid()));

drop policy if exists tidal_capes_frame_select on public.cosmetic_asset_frames;
create policy tidal_capes_frame_select on public.cosmetic_asset_frames
for select to authenticated
using (exists (
  select 1 from public.cosmetic_assets a
  where a.id = cosmetic_asset_id
    and (a.active = true or a.created_by = (select auth.uid()))
));

drop policy if exists tidal_capes_frame_write on public.cosmetic_asset_frames;
create policy tidal_capes_frame_write on public.cosmetic_asset_frames
for all to authenticated
using (exists (
  select 1 from public.cosmetic_assets a
  where a.id = cosmetic_asset_id
    and a.created_by = (select auth.uid())
))
with check (exists (
  select 1 from public.cosmetic_assets a
  where a.id = cosmetic_asset_id
    and a.created_by = (select auth.uid())
));

drop policy if exists tidal_capes_marketplace_item_select on public.marketplace_items;
create policy tidal_capes_marketplace_item_select on public.marketplace_items
for select to authenticated
using (active = true);

drop policy if exists tidal_capes_purchase_select on public.marketplace_purchases;
create policy tidal_capes_purchase_select on public.marketplace_purchases
for select to authenticated
using (user_id = (select auth.uid()));

drop policy if exists tidal_capes_equipped_select on public.marketplace_equipped;
create policy tidal_capes_equipped_select on public.marketplace_equipped
for select to authenticated
using (user_id = (select auth.uid()));

-- Explicit privileges. RLS remains the gate; writes to ownership/equip state
-- stay in the service-role RPCs (equip_marketplace_item,
-- unequip_marketplace_category) rather than direct client writes.
grant select, insert, update, delete
  on public.cosmetic_assets, public.cosmetic_asset_frames, public.marketplace_items
  to authenticated;
grant select
  on public.marketplace_purchases, public.marketplace_equipped
  to authenticated;
grant all
  on public.cosmetic_assets, public.cosmetic_asset_frames,
     public.marketplace_items, public.marketplace_purchases,
     public.marketplace_equipped
  to service_role;

-- ---------------------------------------------------------------------------
-- Private cosmetics Storage bucket and owner-scoped Cape Studio uploads
-- ---------------------------------------------------------------------------
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
  'aqua-cosmetics',
  'aqua-cosmetics',
  false,
  10485760,
  array['image/png', 'image/jpeg', 'image/webp', 'image/gif', 'image/apng']
)
on conflict (id) do nothing;

-- Studio frames live at cape-studio/<auth.uid()>/<session>/<frame>.png.
-- Owners may only touch their own folder; everyone else reads via the signed
-- URLs minted by tidal-capes / admin-api with the service role.
drop policy if exists "tidal cape studio upload" on storage.objects;
create policy "tidal cape studio upload" on storage.objects
for insert to authenticated
with check (
  bucket_id = 'aqua-cosmetics'
  and (storage.foldername(name))[1] = 'cape-studio'
  and (storage.foldername(name))[2] = (select auth.uid())::text
);

drop policy if exists "tidal cape studio update" on storage.objects;
create policy "tidal cape studio update" on storage.objects
for update to authenticated
using (
  bucket_id = 'aqua-cosmetics'
  and (storage.foldername(name))[1] = 'cape-studio'
  and (storage.foldername(name))[2] = (select auth.uid())::text
)
with check (
  bucket_id = 'aqua-cosmetics'
  and (storage.foldername(name))[1] = 'cape-studio'
  and (storage.foldername(name))[2] = (select auth.uid())::text
);

drop policy if exists "tidal cape studio delete" on storage.objects;
create policy "tidal cape studio delete" on storage.objects
for delete to authenticated
using (
  bucket_id = 'aqua-cosmetics'
  and (storage.foldername(name))[1] = 'cape-studio'
  and (storage.foldername(name))[2] = (select auth.uid())::text
);

drop policy if exists "tidal cape studio read" on storage.objects;
create policy "tidal cape studio read" on storage.objects
for select to authenticated
using (
  bucket_id = 'aqua-cosmetics'
  and (storage.foldername(name))[1] = 'cape-studio'
  and (storage.foldername(name))[2] = (select auth.uid())::text
);

-- ---------------------------------------------------------------------------
-- Fixed-window rate limit consumed by tidal-capes
-- ---------------------------------------------------------------------------
create table if not exists public.tidal_cape_rate_limits (
  user_id uuid not null references auth.users(id) on delete cascade,
  action text not null,
  window_start timestamptz not null,
  hits integer not null default 0,
  primary key (user_id, action, window_start)
);

alter table public.tidal_cape_rate_limits enable row level security;
revoke all on public.tidal_cape_rate_limits from public, anon, authenticated;
grant all on public.tidal_cape_rate_limits to service_role;

create or replace function public.consume_tidal_cape_rate_limit(
  p_user_id uuid,
  p_action text,
  p_limit integer default 6,
  p_window_seconds integer default 60
)
returns table (allowed boolean, remaining integer, retry_after_seconds integer)
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_window_seconds integer := greatest(1, least(coalesce(p_window_seconds, 60), 3600));
  v_limit integer := greatest(1, least(coalesce(p_limit, 6), 600));
  v_window_start timestamptz;
  v_hits integer;
begin
  if p_user_id is null or p_action is null or btrim(p_action) = '' then
    return query select false, 0, v_window_seconds;
    return;
  end if;

  v_window_start := to_timestamp(
    (floor(extract(epoch from now()) / v_window_seconds) * v_window_seconds)::double precision
  );

  insert into public.tidal_cape_rate_limits as r (user_id, action, window_start, hits)
  values (p_user_id, p_action, v_window_start, 1)
  on conflict (user_id, action, window_start)
  do update set hits = r.hits + 1
  returning r.hits into v_hits;

  delete from public.tidal_cape_rate_limits
  where user_id = p_user_id
    and action = p_action
    and window_start < now() - interval '1 hour';

  return query
  select
    v_hits <= v_limit,
    greatest(0, v_limit - v_hits),
    case
      when v_hits <= v_limit then 0
      else greatest(
        1,
        ceil(extract(epoch from (
          v_window_start + make_interval(secs => v_window_seconds) - now()
        )))::integer
      )
    end;
end;
$$;

revoke all on function public.consume_tidal_cape_rate_limit(uuid, text, integer, integer)
  from public, anon, authenticated;
grant execute on function public.consume_tidal_cape_rate_limit(uuid, text, integer, integer)
  to service_role;

comment on table public.tidal_cape_rate_limits is
  'Tidal cape lookup counters. Service-role only; tidal-capes enforces the window.';

-- Manual rollback (run only if this migration must be withdrawn):
--   drop function if exists public.consume_tidal_cape_rate_limit(uuid, text, integer, integer);
--   drop table if exists public.tidal_cape_rate_limits;
--   drop policy if exists "tidal cape studio read" on storage.objects;
--   drop policy if exists "tidal cape studio delete" on storage.objects;
--   drop policy if exists "tidal cape studio update" on storage.objects;
--   drop policy if exists "tidal cape studio upload" on storage.objects;
--   drop policy if exists tidal_capes_equipped_select on public.marketplace_equipped;
--   drop policy if exists tidal_capes_purchase_select on public.marketplace_purchases;
--   drop policy if exists tidal_capes_marketplace_item_select on public.marketplace_items;
--   drop policy if exists tidal_capes_frame_write on public.cosmetic_asset_frames;
--   drop policy if exists tidal_capes_frame_select on public.cosmetic_asset_frames;
--   drop policy if exists tidal_capes_asset_delete on public.cosmetic_assets;
--   drop policy if exists tidal_capes_asset_update on public.cosmetic_assets;
--   drop policy if exists tidal_capes_asset_insert on public.cosmetic_assets;
--   drop policy if exists tidal_capes_asset_select on public.cosmetic_assets;
-- Core cosmetic_assets / marketplace_* tables are shared infrastructure and are
-- deliberately left in place by this rollback.
