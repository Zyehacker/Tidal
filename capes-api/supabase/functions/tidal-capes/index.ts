import { createClient } from "npm:@supabase/supabase-js@2.49.4";

// Self-only edition: only the authenticated Aqua account's own linked Minecraft UUID
// can receive a cape. The request's UUID list is intentionally ignored.
const BUCKET = "aqua-cosmetics";
const TTL = 180;
const ACTIVE_MS = 90_000;
const MAX_FRAMES = 64;
const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "authorization, x-client-info, apikey, content-type",
  "access-control-allow-methods": "POST, OPTIONS",
  "content-type": "application/json",
  "cache-control": "no-store, max-age=0",
};
const json = (body: unknown, status = 200, headers: Record<string,string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { ...CORS, ...headers } });
function key(direct: string, object: string): string | null {
  const value = Deno.env.get(direct);
  if (value) return value;
  const raw = Deno.env.get(object);
  if (!raw) return null;
  try { const parsed = JSON.parse(raw); return typeof parsed.default === "string" ? parsed.default : null; }
  catch { return raw; }
}
function first(value: any): any { return Array.isArray(value) ? (value[0] ?? null) : (value ?? null); }
async function fingerprint(asset: any, frames: any[]): Promise<string> {
  const source = [asset.id, asset.updated_at, asset.byte_size, asset.storage_path,
    ...frames.map(f => [f.frame_index, f.storage_path, f.content_type, f.duration_ms].join(":"))].join("|");
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(source));
  return [...new Uint8Array(digest)].map(x => x.toString(16).padStart(2, "0")).join("");
}
Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  const url = Deno.env.get("SUPABASE_URL");
  const anon = key("SUPABASE_ANON_KEY", "SUPABASE_PUBLISHABLE_KEYS");
  const secret = key("SUPABASE_SERVICE_ROLE_KEY", "SUPABASE_SECRET_KEYS");
  const auth = req.headers.get("authorization") ?? "";
  const token = auth.startsWith("Bearer ") ? auth.slice(7) : "";
  if (!url || !anon || !secret) return json({ error: "service_unavailable" }, 503);
  if (!token) return json({ error: "auth_required" }, 401);
  const userClient = createClient(url, anon, { global: { headers: { Authorization: auth } }, auth: { persistSession: false, autoRefreshToken: false } });
  const { data: authData, error: authError } = await userClient.auth.getUser(token);
  if (authError || !authData.user) return json({ error: "auth_required" }, 401);
  const userId = authData.user.id;
  const admin = createClient(url, secret, { auth: { persistSession: false, autoRefreshToken: false } });
  let body: any;
  try { body = await req.json(); } catch { return json({ error: "invalid_json" }, 400); }
  if (!body || !["self", "lookup"].includes(body.action)) return json({ error: "unknown_action" }, 400);
  if (body.action === "lookup" && !Array.isArray(body.minecraft_uuids)) return json({ error: "minecraft_uuids_must_be_an_array" }, 400);

  const { data: allowed, error: gateError } = await userClient.rpc("aqua_online_services_allowed");
  if (gateError || allowed !== true) return json({ error: "services_unavailable" }, 503);
  const cutoff = new Date(Date.now() - ACTIVE_MS).toISOString();
  const { data: presence, error: presenceError } = await admin.from("tidal_presence")
    .select("last_seen_at").eq("user_id", userId).gt("last_seen_at", cutoff).maybeSingle();
  if (presenceError) return json({ error: "service_unavailable" }, 503);
  if (!presence) return json({ error: "tidal_session_not_active", locked: true, retry_after_seconds: 30 }, 409);

  const cached = new Set(Array.isArray(body.cached_asset_versions) ? body.cached_asset_versions.filter((x: any) => typeof x === "string").slice(0, 256) : []);
  const { data: rate, error: rateError } = await admin.rpc("consume_tidal_cape_rate_limit", {
    p_user_id: userId, p_action: "self", p_limit: 6, p_window_seconds: 60,
  });
  if (rateError) return json({ error: "service_unavailable" }, 503);
  const rateRow = Array.isArray(rate) ? rate[0] : rate;
  if (!rateRow?.allowed) {
    const retry = Math.max(1, Math.min(60, Number(rateRow?.retry_after_seconds) || 60));
    return json({ error: "rate_limited", retry_after_seconds: retry }, 429, { "retry-after": String(retry) });
  }

  const { data: link, error: linkError } = await admin.from("minecraft_links")
    .select("minecraft_uuid").eq("user_id", userId).maybeSingle();
  if (linkError) return json({ error: "service_unavailable" }, 503);
  const uuid = String(link?.minecraft_uuid ?? "").toLowerCase();
  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(uuid))
    return json({ error: "minecraft_account_not_linked", locked: true }, 409);

  const { data: rows, error: equippedError } = await admin.from("marketplace_equipped")
    .select(`user_id,item_id,item:marketplace_items!marketplace_equipped_item_id_fkey(
      id,slug,name,category,active,asset:cosmetic_assets!marketplace_items_cosmetic_asset_id_fkey(
        id,name,category,storage_path,content_type,byte_size,updated_at,active,animation_fps,animation_loop,
        frames:cosmetic_asset_frames(frame_index,storage_path,content_type,duration_ms)))`)
    .eq("user_id", userId).eq("category", "cape");
  if (equippedError) return json({ error: "service_unavailable" }, 503);
  const entries = (rows ?? []).flatMap((row: any) => {
    const item = first(row.item), asset = first(item?.asset);
    return item?.category === "cape" && item.active === true && asset?.category === "cape" && asset.active === true
      ? [{ item, asset }] : [];
  });
  if (!entries.length) return json({ ok: true, authenticated: true, tidal_active: true, players: [], visibility: "self_only" });
  const ids = [...new Set(entries.map((e: any) => String(e.item.id)))];
  const { data: purchases, error: purchaseError } = await admin.from("marketplace_purchases")
    .select("item_id").eq("user_id", userId).in("item_id", ids).eq("status", "completed");
  if (purchaseError) return json({ error: "service_unavailable" }, 503);
  const owned = new Set((purchases ?? []).map((p: any) => String(p.item_id)));
  const valid = entries.filter((e: any) => owned.has(String(e.item.id)));
  if (!valid.length) return json({ ok: true, authenticated: true, tidal_active: true, players: [], visibility: "self_only" });

  const prepared = await Promise.all(valid.map(async (e: any) => {
    const raw = Array.isArray(e.asset.frames) ? [...e.asset.frames].sort((a: any,b: any) => Number(a.frame_index)-Number(b.frame_index)) : [];
    const frames = (raw.length ? raw : [{ frame_index: 0, storage_path: e.asset.storage_path,
      content_type: e.asset.content_type, duration_ms: e.asset.animation_fps ? Math.max(40, Math.round(1000 / Number(e.asset.animation_fps))) : 100 }]).slice(0, MAX_FRAMES);
    const version = await fingerprint(e.asset, frames);
    return { ...e, frames, version, cached: cached.has(version) };
  }));
  const paths = [...new Set(prepared.filter((e: any) => !e.cached).flatMap((e: any) => e.frames.map((f: any) => String(f.storage_path ?? "")))]
    .filter(p => p && !p.includes("..") && !p.startsWith("/") && !/^https?:/i.test(p));
  const signed = new Map<string,string>();
  for (let i = 0; i < paths.length; i += 100) {
    const { data, error } = await admin.storage.from(BUCKET).createSignedUrls(paths.slice(i, i + 100), TTL);
    if (error) return json({ error: "asset_signing_failed" }, 503);
    for (const item of data ?? []) if (item.path && item.signedUrl && !item.error) signed.set(String(item.path), String(item.signedUrl));
  }
  const players = prepared.flatMap((e: any) => {
    const frames = e.frames.map((f: any) => ({ index: Number(f.frame_index) || 0,
      url: e.cached ? null : signed.get(String(f.storage_path)) ?? null,
      content_type: String(f.content_type || e.asset.content_type || "image/png"),
      duration_ms: Math.max(20, Math.min(10_000, Number(f.duration_ms) || 100)) }));
    if (!e.cached && frames.some((f: any) => !f.url)) return [];
    return [{ minecraft_uuid: uuid, cape: { id: String(e.item.slug || e.item.id), item_id: String(e.item.id),
      asset_id: String(e.asset.id), asset_version: e.version, cached: e.cached, name: String(e.item.name),
      content_type: String(e.asset.content_type || "image/png"), animation_fps: e.asset.animation_fps == null ? null : Number(e.asset.animation_fps),
      animation_loop: e.asset.animation_loop !== false, frame_count: frames.length, frames } }];
  });
  return json({ ok: true, authenticated: true, tidal_active: true, players, visibility: "self_only",
    asset_cache_ttl_seconds: 86_400, signed_url_ttl_seconds: TTL });
});
