import { withSupabase } from "npm:@supabase/server@^1";
import { createClient } from "npm:@supabase/supabase-js@2.49.4";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ACTIVE_WINDOW_MS = 90_000;
const MAX_BATCH = 100;

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json", "cache-control": "no-store" },
  });

export default {
  fetch: withSupabase({ auth: "user" }, async (req, ctx) => {
    if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);

    let payload: unknown;
    try {
      payload = await req.json();
    } catch {
      return json({ error: "invalid_json" }, 400);
    }
    if (!payload || typeof payload !== "object" || Array.isArray(payload)) {
      return json({ error: "invalid_request" }, 400);
    }
    const body = payload as Record<string, unknown>;

    const serviceUrl = Deno.env.get("SUPABASE_URL");
    const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!serviceUrl || !serviceKey) {
      console.error("Tidal presence service configuration is missing");
      return json({ error: "service_unavailable" }, 503);
    }

    const admin = createClient(serviceUrl, serviceKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const userId = ctx.user.id;

    if (body.action === "heartbeat") {
      const clientVersion =
        typeof body.client_version === "string"
          ? body.client_version.trim().slice(0, 32)
          : "unknown";
      if (!clientVersion) return json({ error: "invalid_client_version" }, 400);

      const { data: link, error: linkError } = await admin
        .from("minecraft_links")
        .select("minecraft_uuid")
        .eq("user_id", userId)
        .limit(1)
        .maybeSingle();

      if (linkError) {
        console.error("Tidal presence link lookup failed", linkError.message);
        return json({ error: "service_unavailable" }, 503);
      }
      if (!link) return json({ error: "minecraft_account_not_linked" }, 409);

      const { error } = await admin.from("tidal_presence").upsert(
        { user_id: userId, client_version: clientVersion, last_seen_at: new Date().toISOString() },
        { onConflict: "user_id" },
      );
      if (error) {
        console.error("Tidal presence heartbeat failed", error.message);
        return json({ error: "service_unavailable" }, 503);
      }
      return json({ ok: true });
    }

    if (body.action === "leave") {
      const { error } = await admin.from("tidal_presence").delete().eq("user_id", userId);
      if (error) {
        console.error("Tidal presence cleanup failed", error.message);
        return json({ error: "service_unavailable" }, 503);
      }
      return json({ ok: true });
    }

    if (body.action === "lookup") {
      if (!Array.isArray(body.minecraft_uuids)) {
        return json({ error: "minecraft_uuids_must_be_an_array" }, 400);
      }
      if (body.minecraft_uuids.length > MAX_BATCH) {
        return json({ error: "batch_limit_exceeded", limit: MAX_BATCH }, 400);
      }

      const uuids = [...new Set(body.minecraft_uuids.map((value) =>
        typeof value === "string" ? value.toLowerCase() : ""
      ))];
      if (uuids.some((uuid) => !UUID_RE.test(uuid))) {
        return json({ error: "invalid_minecraft_uuid" }, 400);
      }
      if (uuids.length === 0) return json({ players: [] });

      const { data: links, error: linksError } = await admin
        .from("minecraft_links")
        .select("minecraft_uuid,user_id,minecraft_name")
        .in("minecraft_uuid", uuids);
      if (linksError) {
        console.error("Tidal badge link lookup failed", linksError.message);
        return json({ error: "service_unavailable" }, 503);
      }
      if (!links?.length) return json({ players: [] });

      const userIds = [...new Set(links.map((link) => link.user_id))];
      const cutoff = new Date(Date.now() - ACTIVE_WINDOW_MS).toISOString();
      const { data: presences, error: presenceError } = await admin
        .from("tidal_presence")
        .select("user_id")
        .in("user_id", userIds)
        .gt("last_seen_at", cutoff);
      if (presenceError) {
        console.error("Tidal active-presence lookup failed", presenceError.message);
        return json({ error: "service_unavailable" }, 503);
      }

      const activeUserIds = new Set((presences ?? []).map((row) => row.user_id));
      const activeLinks = links.filter((link) => activeUserIds.has(link.user_id));
      if (activeLinks.length === 0) return json({ players: [] });

      const { data: rankData, error: rankError } = await ctx.supabase.rpc(
        "get_ranks_by_minecraft_uuid",
        { p_uuids: activeLinks.map((link) => link.minecraft_uuid) },
      );
      if (rankError) {
        console.error("Tidal rank lookup failed", rankError.message);
        return json({ error: "rank_lookup_unavailable" }, 503);
      }

      if (!Array.isArray(rankData)) {
        console.error("Tidal rank RPC returned a non-array response");
        return json({ error: "rank_backend_configuration_error" }, 503);
      }

      const rankByUuid = new Map<string, Record<string, unknown>>();
      for (const row of rankData) {
        if (!row || typeof row !== "object" || Array.isArray(row)) {
          console.error("Tidal rank RPC returned a malformed row");
          return json({ error: "rank_backend_configuration_error" }, 503);
        }
        const rank = row as Record<string, unknown>;
        if (typeof rank.minecraft_uuid !== "string"
          || !UUID_RE.test(rank.minecraft_uuid)) {
          console.error("Tidal rank RPC returned a row without a valid Minecraft UUID");
          return json({ error: "rank_backend_configuration_error" }, 503);
        }
        const normalizedUuid = rank.minecraft_uuid.toLowerCase();
        if (rankByUuid.has(normalizedUuid)) {
          console.error("Tidal rank RPC returned duplicate rows for a Minecraft UUID");
          return json({ error: "rank_backend_configuration_error" }, 503);
        }
        rankByUuid.set(normalizedUuid, rank);
      }

      const players: Record<string, unknown>[] = [];
      for (const link of activeLinks) {
        const rank = rankByUuid.get(link.minecraft_uuid.toLowerCase());
        if (!rank) {
          console.error(
            "Tidal rank RPC omitted a verified Minecraft account; check the default-rank configuration",
          );
          return json({ error: "rank_backend_configuration_error" }, 503);
        }
        if (typeof rank.rank_id !== "string"
          || rank.rank_id.trim().length === 0
          || rank.rank_id.length > 40
          || typeof rank.name !== "string"
          || rank.name.trim().length === 0
          || rank.name.length > 40
          || !("icon_path" in rank)
          || (rank.icon_path !== null && typeof rank.icon_path !== "string")
          || !("color" in rank)
          || (rank.color !== null
            && typeof rank.color !== "string"
            && typeof rank.color !== "number")
          || typeof rank.priority !== "number"
          || !Number.isFinite(rank.priority)) {
          console.error("Tidal rank RPC returned incomplete rank metadata");
          return json({ error: "rank_backend_configuration_error" }, 503);
        }
        players.push({
          minecraft_uuid: link.minecraft_uuid,
          username: link.minecraft_name,
          rank_id: rank.rank_id,
          rank_name: rank.name,
          rank_icon_path: rank.icon_path,
          rank_color: rank.color,
          rank_priority: rank.priority,
          online: true,
        });
      }
      return json({ players });
    }

    return json({ error: "unknown_action" }, 400);
  }),
};
