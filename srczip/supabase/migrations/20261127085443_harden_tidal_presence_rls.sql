create policy "No direct client access to Tidal presence"
  on public.tidal_presence
  as restrictive
  for all
  to anon, authenticated
  using (false)
  with check (false);
