import { createClient } from "npm:@supabase/supabase-js@2.49.4";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ACTIVE_WINDOW_MS = 90_000;
const MAX_BATCH = 100;
const CORS_HEADERS = {
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "authorization, x-client-info, apikey, content-type",
  "access-control-allow-methods": "POST, OPTIONS",
  "access-control-expose-headers": "x-request-id",
  "content-type": "application/json",
  "cache-control": "no-store",
};

function configuredKey(directName: string, keySetName: string): string | null {
  const direct = Deno.env.get(directName);
  if (direct) return direct;
  const raw = Deno.env.get(keySetName);
  if (!raw) return null;
  try {
    const keySet = JSON.parse(raw);
    return typeof keySet.default === "string" ? keySet.default : null;
  } catch {
    return raw;
  }
}

const json = (body: unknown, status = 200, requestId?: string) => {
  const headers = new Headers(CORS_HEADERS);
  headers.set("access-control-expose-headers", "x-request-id");
  if (requestId) headers.set("x-request-id", requestId);
  return new Response(JSON.stringify(body), {
    status,
    headers,
  });
};

function logBackendFailure(requestId: string, operation: string, failure: unknown): void {
  const record = failure && typeof failure === "object"
    ? failure as Record<string, unknown>
    : {};
  const code = typeof record.code === "string" && /^[a-z0-9._-]{1,32}$/i.test(record.code)
    ? record.code : undefined;
  const status = typeof record.status === "number" && Number.isInteger(record.status)
    ? record.status
    : typeof record.statusCode === "number" && Number.isInteger(record.statusCode)
    ? record.statusCode : undefined;
  const message = typeof record.message === "string"
    ? record.message
      .replace(/Bearer\s+\S+/gi, "Bearer [redacted]")
      .replace(/\b(?:https?|postgres(?:ql)?):\/\/\S+/gi, "[url]")
      .replace(/\b(token|password|secret|apikey)\s*[:=]\s*\S+/gi, "$1=[redacted]")
      .slice(0, 240)
    : undefined;
  console.error("Tidal presence backend failure", {
    requestId,
    operation,
    status,
    code,
    message,
  });
}

Deno.serve(async (req: Request) => {
    const requestId = crypto.randomUUID();
    const respond = (body: unknown, status = 200) => json(body, status, requestId);
    if (req.method === "OPTIONS") {
      const headers = new Headers(CORS_HEADERS);
      headers.set("x-request-id", requestId);
      return new Response("ok", { headers });
    }
    try {
    if (req.method !== "POST") return respond({ error: "method_not_allowed" }, 405);

    let payload: unknown;
    try {
      payload = await req.json();
    } catch {
      return respond({ error: "invalid_json" }, 400);
    }
    if (!payload || typeof payload !== "object" || Array.isArray(payload)) {
      return respond({ error: "invalid_request" }, 400);
    }
    const body = payload as Record<string, unknown>;

    const serviceUrl = Deno.env.get("SUPABASE_URL");
    const anonKey = configuredKey("SUPABASE_ANON_KEY", "SUPABASE_PUBLISHABLE_KEYS");
    const serviceKey = configuredKey("SUPABASE_SERVICE_ROLE_KEY", "SUPABASE_SECRET_KEYS");
    if (!serviceUrl || !anonKey || !serviceKey) {
      console.error("Tidal presence service configuration is missing", {
        requestId,
        hasUrl: Boolean(serviceUrl),
        hasAnonKey: Boolean(anonKey),
        hasServiceKey: Boolean(serviceKey),
      });
      return respond({ error: "service_unavailable" }, 503);
    }

    const authorization = req.headers.get("authorization") ?? "";
    const token = authorization.startsWith("Bearer ") ? authorization.slice(7) : "";
    if (!token) return respond({ error: "auth_required" }, 401);

    const userClient = createClient(serviceUrl, anonKey, {
      global: { headers: { Authorization: authorization } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: authData, error: authError } = await userClient.auth.getUser(token);
    if (authError) logBackendFailure(requestId, "authenticate_user", authError);
    if (authError || !authData.user) return respond({ error: "auth_required" }, 401);

    const admin = createClient(serviceUrl, serviceKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const userId = authData.user.id;

    if (body.action === "heartbeat") {
      const clientVersion = typeof body.client_version === "string"
        ? body.client_version.trim().slice(0, 32)
        : "unknown";
      if (!clientVersion) return respond({ error: "invalid_client_version" }, 400);

      const { data: link, error } = await admin
        .from("minecraft_links")
        .select("minecraft_uuid")
        .eq("user_id", userId)
        .limit(1)
        .maybeSingle();
      if (error) {
        logBackendFailure(requestId, "heartbeat_link_lookup", error);
        return respond({ error: "service_unavailable" }, 503);
      }
      if (!link) return respond({ error: "minecraft_account_not_linked" }, 409);

      const { error: heartbeatError } = await admin.from("tidal_presence").upsert(
        {
          user_id: userId,
          client_version: clientVersion,
          last_seen_at: new Date().toISOString(),
        },
        { onConflict: "user_id" },
      );
      if (heartbeatError) {
        logBackendFailure(requestId, "heartbeat_upsert", heartbeatError);
        return respond({ error: "service_unavailable" }, 503);
      }
      return respond({ ok: true });
    }

    if (body.action === "leave") {
      const { error } = await admin.from("tidal_presence").delete().eq("user_id", userId);
      if (error) {
        logBackendFailure(requestId, "presence_cleanup", error);
        return respond({ error: "service_unavailable" }, 503);
      }
      return respond({ ok: true });
    }

    if (body.action === "lookup") {
      if (!Array.isArray(body.minecraft_uuids)) {
        return respond({ error: "minecraft_uuids_must_be_an_array" }, 400);
      }
      if (body.minecraft_uuids.length > MAX_BATCH) {
        return respond({ error: "batch_limit_exceeded", limit: MAX_BATCH }, 400);
      }

      const uuids = [...new Set(body.minecraft_uuids.map((value) =>
        typeof value === "string" ? value.toLowerCase() : ""
      ))];
      if (uuids.some((uuid) => !UUID_RE.test(uuid))) {
        return respond({ error: "invalid_minecraft_uuid" }, 400);
      }
      if (uuids.length === 0) return respond({ players: [] });

      const { data: ownLink, error: ownLinkError } = await admin
        .from("minecraft_links")
        .select("user_id")
        .eq("user_id", userId)
        .limit(1)
        .maybeSingle();
      if (ownLinkError) {
        logBackendFailure(requestId, "account_verification", ownLinkError);
        return respond({ error: "service_unavailable" }, 503);
      }
      if (!ownLink) return respond({ error: "minecraft_account_not_linked" }, 409);

      const { data: links, error: linksError } = await admin
        .from("minecraft_links")
        .select("minecraft_uuid,user_id,minecraft_name")
        .in("minecraft_uuid", uuids);
      if (linksError) {
        logBackendFailure(requestId, "player_lookup", linksError);
        return respond({ error: "service_unavailable" }, 503);
      }
      if (!links?.length) return respond({ players: [] });

      const ownLinks = links.filter((link) => link.user_id === userId);

      const candidateUserIds = [...new Set(links.map((link) => link.user_id))]
        .filter((id) => id !== userId);

      const relationshipChecks: {
        friendId: string;
        data: unknown;
        error: unknown;
      }[] = [];
      for (let offset = 0; offset < candidateUserIds.length; offset += 20) {
        const batch = candidateUserIds.slice(offset, offset + 20);
        const checks = await Promise.all(batch.map(async (friendId) => {
          const { data, error } = await userClient.rpc("are_users_friends", {
            p_user_a: userId,
            p_user_b: friendId,
          });
          return { friendId, data, error };
        }));
        relationshipChecks.push(...checks);
      }
      if (relationshipChecks.some((check) => check.error)) {
        logBackendFailure(requestId, "friendship_relationship_lookup",
          relationshipChecks.find((check) => check.error)?.error);
        return respond({ error: "relationship_lookup_unavailable" }, 503);
      }
      if (relationshipChecks.some((check) => typeof check.data !== "boolean")) {
        console.error("Tidal presence backend returned malformed data", {
          requestId,
          operation: "friendship_relationship_lookup",
        });
        return respond({ error: "relationship_lookup_unavailable" }, 503);
      }
      const mutualFriendIds = new Set(
        relationshipChecks.filter((check) => check.data === true)
          .map((check) => check.friendId),
      );

      const friendLinks = links.filter((link) => mutualFriendIds.has(link.user_id));
      let activeLinks: typeof friendLinks = [];
      if (mutualFriendIds.size > 0) {
        const { data: settings, error: settingsError } = await admin
          .from("account_settings")
          .select("user_id,show_online_status")
          .in("user_id", [...mutualFriendIds]);
        if (settingsError) {
          logBackendFailure(requestId, "presence_privacy_lookup", settingsError);
          return respond({ error: "service_unavailable" }, 503);
        }
        const hiddenUserIds = new Set((settings ?? [])
          .filter((setting) => setting.show_online_status === false)
          .map((setting) => setting.user_id));
        const cutoff = new Date(Date.now() - ACTIVE_WINDOW_MS).toISOString();
        const { data: presences, error: presenceError } = await admin
          .from("tidal_presence")
          .select("user_id")
          .in("user_id", [...mutualFriendIds])
          .gt("last_seen_at", cutoff);
        if (presenceError) {
          logBackendFailure(requestId, "active_presence_lookup", presenceError);
          return respond({ error: "service_unavailable" }, 503);
        }

        const activeUserIds = new Set((presences ?? []).map((row) => row.user_id));
        activeLinks = friendLinks.filter((link) => activeUserIds.has(link.user_id)
          && !hiddenUserIds.has(link.user_id));
      }

      const rankByUuid = new Map<string, Record<string, unknown>>();
      if (activeLinks.length > 0) {
        const { data: rankData, error: rankError } = await userClient.rpc(
          "get_ranks_by_minecraft_uuid",
          { p_uuids: activeLinks.map((link) => link.minecraft_uuid) },
        );
        if (rankError || !Array.isArray(rankData)) {
          if (rankError) logBackendFailure(requestId, "rank_lookup", rankError);
          else console.error("Tidal rank lookup returned malformed data", {
            requestId,
            operation: "rank_lookup",
          });
          return respond({ error: "rank_lookup_unavailable" }, 503);
        }

        for (const row of rankData) {
          if (!row || typeof row !== "object" || Array.isArray(row)) {
            console.error("Tidal rank lookup returned malformed data", {
              requestId,
              operation: "rank_lookup",
            });
            return respond({ error: "rank_backend_configuration_error" }, 503);
          }
          const rank = row as Record<string, unknown>;
          if (typeof rank.minecraft_uuid !== "string" || !UUID_RE.test(rank.minecraft_uuid)) {
            console.error("Tidal rank lookup returned an invalid player identifier", {
              requestId,
              operation: "rank_lookup",
            });
            return respond({ error: "rank_backend_configuration_error" }, 503);
          }
          const uuid = rank.minecraft_uuid.toLowerCase();
          if (rankByUuid.has(uuid)) {
            console.error("Tidal rank lookup returned duplicate players", {
              requestId,
              operation: "rank_lookup",
            });
            return respond({ error: "rank_backend_configuration_error" }, 503);
          }
          rankByUuid.set(uuid, rank);
        }
      }

      const players: Record<string, unknown>[] = [];
      for (const link of activeLinks) {
        const rank = rankByUuid.get(link.minecraft_uuid.toLowerCase());
        if (!rank
          || typeof link.minecraft_name !== "string"
          || !link.minecraft_name.trim()
          || typeof rank.rank_id !== "string"
          || !rank.rank_id.trim()
          || typeof rank.name !== "string"
          || !rank.name.trim()
          || typeof rank.priority !== "number"
          || !Number.isFinite(rank.priority)
          || !("icon_path" in rank)
          || (rank.icon_path !== null && typeof rank.icon_path !== "string")
          || !("color" in rank)
          || (rank.color !== null
            && typeof rank.color !== "string"
            && typeof rank.color !== "number")) {
          console.error("Tidal rank lookup returned incomplete metadata", {
            requestId,
            operation: "rank_lookup",
          });
          return respond({ error: "rank_backend_configuration_error" }, 503);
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
      for (const link of ownLinks) {
        if (typeof link.minecraft_name !== "string" || !link.minecraft_name.trim()) continue;
        players.push({
          minecraft_uuid: link.minecraft_uuid,
          username: link.minecraft_name,
          online: true,
        });
      }
      return respond({ players });
    }

    return respond({ error: "unknown_action" }, 400);
    } catch (failure) {
      logBackendFailure(requestId, "request_handler", failure);
      return respond({ error: "service_unavailable" }, 503);
    }
});
