/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TidalSupabaseClient implements AutoCloseable {
    private static final String PROJECT_URL = "https://utdljwcrvilnytizejyv.supabase.co";
    private static final URI ENDPOINT = URI.create(
            PROJECT_URL + "/functions/v1/tidal-presence");
    private static final String PUBLISHABLE_KEY = "sb_publishable_SHgVkrj7rdJsfEUGFHd9NA_UBOaibKZ";
    private static final int MAX_BATCH_SIZE = 100;
    private static final int MAX_RELEVANT_PLAYERS = 1000;
    private static final long CACHE_TTL_NANOS = TimeUnit.SECONDS.toNanos(45);
    private static final long LOOKUP_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(35);
    private static final long MIN_RETRY_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long MAX_RETRY_NANOS = TimeUnit.MINUTES.toNanos(5);

    public record RankBadge(String rankId, String rankName, Integer color) {}

    public enum NameEffect {
        ANIMATED_GRADIENT("animated_gradient"),
        RAINBOW("rainbow"),
        SHIMMER("shimmer"),
        GLOW("glow"),
        PULSE("pulse");

        private final String wireValue;

        NameEffect(String wireValue) {
            this.wireValue = wireValue;
        }

        public static NameEffect fromWireValue(String value) {
            for (NameEffect effect : values()) {
                if (effect.wireValue.equals(value)) return effect;
            }
            return null;
        }
    }

    private record CacheEntry(boolean online, RankBadge badge, NameEffect effect,
                              long expiresAtNanos) {}

    private enum Status {
        PRESENCE_OFF,
        AQUA_SESSION_REQUIRED,
        AQUA_SESSION_READY,
        SESSION_EXPIRED,
        MINECRAFT_LINK_REQUIRED,
        CONNECTED,
        UNAVAILABLE
    }

    private final TidalAquaIntegration aquaIntegration;
    private final ThreadPoolExecutor ioExecutor;
    private final ThreadPoolExecutor httpExecutor;
    private final ScheduledExecutorService scheduler;
    private final HttpClient httpClient;
    private final ConcurrentHashMap<UUID, CacheEntry> rankCache = new ConcurrentHashMap<>();
    private final Object presenceRequestLock = new Object();
    private final AtomicBoolean heartbeatInFlight = new AtomicBoolean();
    private final AtomicBoolean lookupInFlight = new AtomicBoolean();
    private final AtomicBoolean leaveInFlight = new AtomicBoolean();
    private volatile boolean presenceEnabled;
    private volatile boolean capePresenceRequired;
    private volatile boolean presenceActive;
    private volatile boolean rankDisplayEnabled;
    private volatile boolean nameEffectsEnabled;
    private volatile boolean presenceBlocked;
    private volatile boolean closed;
    private volatile Status status = Status.AQUA_SESSION_REQUIRED;
    private volatile long nextHeartbeatNanos;
    private volatile long nextLookupNanos;
    private volatile int heartbeatFailures;
    private volatile int lookupFailures;
    private volatile ScheduledFuture<?> heartbeatTask;
    private volatile TidalAquaIntegration.SupabaseSession lastKnownSession;
    private final Runnable sessionChangedListener = this::sessionChanged;

    public TidalSupabaseClient(TidalAquaIntegration aquaIntegration,
                               boolean sharePresence, boolean showRankBadges) {
        this.aquaIntegration = aquaIntegration;
        ThreadFactory workerFactory = task -> {
            Thread thread = new Thread(task, "Tidal-Supabase");
            thread.setDaemon(true);
            return thread;
        };
        ioExecutor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(64), workerFactory,
                new ThreadPoolExecutor.AbortPolicy());
        httpExecutor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(64), task -> {
                    Thread thread = new Thread(task, "Tidal-HTTP");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
        scheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "Tidal-Presence");
            thread.setDaemon(true);
            return thread;
        });
        httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .executor(httpExecutor)
                .version(HttpClient.Version.HTTP_2)
                .build();
        lastKnownSession = aquaIntegration.supabaseSession();
        if (lastKnownSession != null) status = Status.AQUA_SESSION_READY;
        rankDisplayEnabled = showRankBadges;
        if (!sharePresence && !showRankBadges) status = Status.PRESENCE_OFF;
        aquaIntegration.addSessionChangeListener(sessionChangedListener);
        presenceEnabled = sharePresence;
        reconcilePresence();
    }

    public void setPresenceEnabled(boolean enabled) {
        if (closed || presenceEnabled == enabled) return;
        presenceEnabled = enabled;
        reconcilePresence();
    }

    public void setCapePresenceRequired(boolean required) {
        if (closed || capePresenceRequired == required) return;
        capePresenceRequired = required;
        reconcilePresence();
    }

    private void reconcilePresence() {
        boolean active = presenceEnabled || capePresenceRequired;
        if (active == presenceActive) return;
        boolean wasActive = presenceActive;
        presenceActive = active;
        presenceBlocked = false;
        heartbeatFailures = 0;
        nextHeartbeatNanos = 0;
        if (heartbeatTask != null) {
            heartbeatTask.cancel(false);
            heartbeatTask = null;
        }
        if (active) {
            heartbeatTask = scheduler.scheduleAtFixedRate(
                    this::heartbeatTick, 0, 30, TimeUnit.SECONDS);
            return;
        }
        rankCache.clear();
        if (wasActive) {
            TidalAquaIntegration.SupabaseSession session = aquaIntegration.supabaseSession();
            sendLeave(session == null ? lastKnownSession : session);
        }
        if (rankDisplayEnabled) {
            status = aquaIntegration.supabaseSession() == null
                    ? Status.AQUA_SESSION_REQUIRED : Status.AQUA_SESSION_READY;
        } else {
            status = Status.PRESENCE_OFF;
        }
    }

    public void setRankDisplayEnabled(boolean enabled) {
        if (rankDisplayEnabled == enabled) return;
        rankDisplayEnabled = enabled;
        if (!enabled) {
            if (!nameEffectsEnabled) rankCache.clear();
            nextLookupNanos = nameEffectsEnabled ? 0 : Long.MAX_VALUE;
            if (!presenceActive) status = Status.PRESENCE_OFF;
        } else {
            nextLookupNanos = 0;
            if (!presenceActive && status == Status.PRESENCE_OFF) {
                status = aquaIntegration.supabaseSession() == null
                        ? Status.AQUA_SESSION_REQUIRED : Status.AQUA_SESSION_READY;
            }
        }
    }

    public void setNameEffectsEnabled(boolean enabled) {
        if (nameEffectsEnabled == enabled) return;
        nameEffectsEnabled = enabled;
        if (enabled) {
            nextLookupNanos = 0;
        } else if (!rankDisplayEnabled) {
            rankCache.clear();
            nextLookupNanos = Long.MAX_VALUE;
        }
    }

    public void refreshRanks(Collection<UUID> relevantPlayers) {
        if ((!rankDisplayEnabled && !nameEffectsEnabled) || closed) {
            rankCache.clear();
            return;
        }
        List<UUID> players = relevantPlayers.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .limit(MAX_RELEVANT_PLAYERS)
                .toList();
        if (players.isEmpty()) {
            rankCache.clear();
            return;
        }
        Set<UUID> relevant = new HashSet<>(players);
        rankCache.keySet().removeIf(uuid -> !relevant.contains(uuid));
        long now = System.nanoTime();
        if (now < nextLookupNanos || !lookupInFlight.compareAndSet(false, true)) return;
        nextLookupNanos = now + LOOKUP_INTERVAL_NANOS;
        try {
            ioExecutor.execute(() -> lookupRanks(players));
        } catch (RejectedExecutionException exception) {
            lookupInFlight.set(false);
            rankCache.clear();
            status = Status.UNAVAILABLE;
            nextLookupNanos = now + MIN_RETRY_NANOS;
        }
    }

    public RankBadge rank(UUID playerId) {
        if (!rankDisplayEnabled || playerId == null) return null;
        CacheEntry entry = rankCache.get(playerId);
        if (entry == null) return null;
        if (entry.expiresAtNanos() <= System.nanoTime()) {
            rankCache.remove(playerId, entry);
            return null;
        }
        return entry.badge();
    }

    public NameEffect nameEffect(UUID playerId) {
        if (!nameEffectsEnabled || playerId == null) return null;
        CacheEntry entry = rankCache.get(playerId);
        if (entry == null) return null;
        if (entry.expiresAtNanos() <= System.nanoTime()) {
            rankCache.remove(playerId, entry);
            return null;
        }
        return entry.effect();
    }

    public boolean isTidalPlayer(UUID playerId) {
        if (!rankDisplayEnabled || playerId == null) return false;
        CacheEntry entry = rankCache.get(playerId);
        if (entry == null) return false;
        if (entry.expiresAtNanos() <= System.nanoTime()) {
            rankCache.remove(playerId, entry);
            return false;
        }
        return entry.online();
    }

    public void clearRankCache() {
        rankCache.clear();
        nextLookupNanos = 0;
    }

    public boolean isUnavailable() {
        return status == Status.UNAVAILABLE;
    }

    public String statusMessage() {
        return switch (status) {
            case PRESENCE_OFF -> "Presence sharing is off.";
            case AQUA_SESSION_REQUIRED ->
                    "Sign in to Aqua Client to use presence and verified rank badges.";
            case AQUA_SESSION_READY ->
                    "Aqua session is ready; waiting for server verification.";
            case SESSION_EXPIRED ->
                    "The Aqua session expired; sign in again to restore presence and badges.";
            case MINECRAFT_LINK_REQUIRED ->
                    "Link a Minecraft account in Aqua Client before sharing presence.";
            case CONNECTED -> presenceActive
                    ? "Aqua account connected; Tidal presence is active."
                    : "Aqua account connected; verified rank badges are available.";
            case UNAVAILABLE ->
                    "Aqua services are unavailable; rank decorations are hidden.";
        };
    }

    private void heartbeatTick() {
        long now = System.nanoTime();
        if (presenceBlocked && now >= nextHeartbeatNanos) presenceBlocked = false;
        if (!presenceActive || presenceBlocked || closed
                || now < nextHeartbeatNanos
                || !heartbeatInFlight.compareAndSet(false, true)) return;
        try {
            ioExecutor.execute(this::sendHeartbeat);
        } catch (RejectedExecutionException exception) {
            heartbeatInFlight.set(false);
            status = Status.UNAVAILABLE;
            nextHeartbeatNanos = System.nanoTime() + MIN_RETRY_NANOS;
        }
    }

    private void sendHeartbeat() {
        try {
            synchronized (presenceRequestLock) {
                if (!presenceActive || closed) return;
                TidalAquaIntegration.SupabaseSession session = aquaIntegration.supabaseSession();
                if (session == null) {
                    aquaIntegration.requestSupabaseSessionRefresh();
                    status = Status.AQUA_SESSION_REQUIRED;
                    nextHeartbeatNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
                    return;
                }
                JsonObject body = new JsonObject();
                body.addProperty("action", "heartbeat");
                body.addProperty("client_version", "1.0.0");
                HttpResponse<String> response = post(body, session);
                if (response.statusCode() == 200 && isOk(response.body())) {
                    heartbeatFailures = 0;
                    nextHeartbeatNanos = 0;
                    status = Status.CONNECTED;
                    return;
                }
                handleHeartbeatFailure(response.statusCode());
            }
        } catch (IOException | InterruptedException | RuntimeException exception) {
            if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
            handleHeartbeatFailure(0);
        } finally {
            heartbeatInFlight.set(false);
        }
    }

    private void handleHeartbeatFailure(int statusCode) {
        if (!presenceActive) return;
        if (statusCode == 409) {
            presenceBlocked = true;
            status = Status.MINECRAFT_LINK_REQUIRED;
            nextHeartbeatNanos = System.nanoTime() + MAX_RETRY_NANOS;
            return;
        }
        rankCache.clear();
        if (statusCode == 401 || statusCode == 403) {
            status = Status.SESSION_EXPIRED;
            aquaIntegration.requestSupabaseSessionRefresh();
        } else {
            status = Status.UNAVAILABLE;
        }
        heartbeatFailures++;
        nextHeartbeatNanos = System.nanoTime()
                + retryDelay(heartbeatFailures, statusCode == 429);
    }

    private void lookupRanks(List<UUID> players) {
        try {
            if (closed || (!rankDisplayEnabled && !nameEffectsEnabled)) return;
            TidalAquaIntegration.SupabaseSession session = aquaIntegration.supabaseSession();
            if (session == null) {
                rankCache.clear();
                aquaIntegration.requestSupabaseSessionRefresh();
                status = Status.AQUA_SESSION_REQUIRED;
                nextLookupNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
                return;
            }
            Map<UUID, RankBadge> results = new HashMap<>();
            Map<UUID, NameEffect> effects = new HashMap<>();
            Set<UUID> onlinePlayers = new HashSet<>();
            for (int offset = 0; offset < players.size(); offset += MAX_BATCH_SIZE) {
                if (closed || (!rankDisplayEnabled && !nameEffectsEnabled)) {
                    rankCache.clear();
                    return;
                }
                List<UUID> batch = players.subList(offset,
                        Math.min(players.size(), offset + MAX_BATCH_SIZE));
                JsonObject body = new JsonObject();
                body.addProperty("action", "lookup");
                body.addProperty("include_name_effects", nameEffectsEnabled);
                JsonArray uuids = new JsonArray();
                batch.forEach(uuid -> uuids.add(uuid.toString()));
                body.add("minecraft_uuids", uuids);
                HttpResponse<String> response = post(body, session);
                if (response.statusCode() != 200) {
                    handleLookupFailure(response.statusCode());
                    return;
                }
                parsePlayers(response.body(), new HashSet<>(batch), results, effects,
                        onlinePlayers);
            }
            if (closed || (!rankDisplayEnabled && !nameEffectsEnabled)) {
                rankCache.clear();
                return;
            }
            long expiresAt = System.nanoTime() + CACHE_TTL_NANOS;
            for (UUID player : players) {
                rankCache.put(player, new CacheEntry(
                        onlinePlayers.contains(player), results.get(player),
                        effects.get(player), expiresAt));
            }
            if (rankCache.size() > MAX_RELEVANT_PLAYERS) rankCache.clear();
            lookupFailures = 0;
            nextLookupNanos = System.nanoTime() + LOOKUP_INTERVAL_NANOS;
            if (!presenceBlocked) status = Status.CONNECTED;
        } catch (IOException | InterruptedException | RuntimeException exception) {
            if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
            handleLookupFailure(0);
        } finally {
            lookupInFlight.set(false);
        }
    }

    private void handleLookupFailure(int statusCode) {
        rankCache.clear();
        if (statusCode == 401 || statusCode == 403) {
            status = Status.SESSION_EXPIRED;
            aquaIntegration.requestSupabaseSessionRefresh();
        } else {
            status = Status.UNAVAILABLE;
        }
        lookupFailures++;
        nextLookupNanos = System.nanoTime()
                + retryDelay(lookupFailures, statusCode == 429);
    }

    private HttpResponse<String> post(JsonObject body,
                                      TidalAquaIntegration.SupabaseSession session)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(ENDPOINT)
                .timeout(Duration.ofSeconds(10))
                .header("apikey", PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + session.accessToken())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private void sendLeave(TidalAquaIntegration.SupabaseSession session) {
        if (session == null || !leaveInFlight.compareAndSet(false, true)) return;
        try {
            ioExecutor.execute(() -> {
                try {
                    synchronized (presenceRequestLock) {
                        JsonObject body = new JsonObject();
                        body.addProperty("action", "leave");
                        post(body, session);
                    }
                } catch (IOException | InterruptedException | RuntimeException exception) {
                    if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
                } finally {
                    leaveInFlight.set(false);
                }
            });
        } catch (RejectedExecutionException exception) {
            leaveInFlight.set(false);
        }
    }

    private void sessionChanged() {
        TidalAquaIntegration.SupabaseSession previous = lastKnownSession;
        TidalAquaIntegration.SupabaseSession current = aquaIntegration.supabaseSession();
        lastKnownSession = current;
        rankCache.clear();
        nextLookupNanos = 0;
        nextHeartbeatNanos = 0;
        heartbeatFailures = 0;
        lookupFailures = 0;
        presenceBlocked = false;
        if (current == null && previous != null && presenceActive) sendLeave(previous);
        if (current == null) {
            if (presenceActive || rankDisplayEnabled) status = Status.AQUA_SESSION_REQUIRED;
            return;
        }
        status = Status.AQUA_SESSION_READY;
        if (presenceActive) {
            try {
                scheduler.execute(this::heartbeatTick);
            } catch (RejectedExecutionException ignored) {
                status = Status.UNAVAILABLE;
            }
        }
    }

    private static void parsePlayers(String responseBody, Set<UUID> requested,
                                     Map<UUID, RankBadge> results,
                                     Map<UUID, NameEffect> effects,
                                     Set<UUID> onlinePlayers) {
        JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
        JsonElement element = root.get("players");
        if (element == null || !element.isJsonArray()) {
            throw new IllegalArgumentException("Invalid rank response");
        }
        for (JsonElement value : element.getAsJsonArray()) {
            if (!value.isJsonObject()) continue;
            JsonObject player = value.getAsJsonObject();
            if (!player.has("online") || !player.get("online").getAsBoolean()) continue;
            UUID uuid = UUID.fromString(requiredString(player, "minecraft_uuid", 36));
            if (!requested.contains(uuid)) continue;
            onlinePlayers.add(uuid);
            JsonElement nameEffect = player.get("name_effect");
            if (nameEffect != null && nameEffect.isJsonPrimitive()
                    && nameEffect.getAsJsonPrimitive().isString()) {
                NameEffect effect = NameEffect.fromWireValue(nameEffect.getAsString());
                if (effect != null) effects.put(uuid, effect);
            }
            if (!player.has("rank_id") && !player.has("rank_name")) continue;
            String rankId = requiredString(player, "rank_id", 40);
            String rankName = cleanRankName(requiredString(player, "rank_name", 40));
            if (rankName.isBlank()) continue;
            Integer color = parseColor(player.get("rank_color"));
            results.put(uuid, new RankBadge(rankId, rankName, color));
        }
    }

    private static String requiredString(JsonObject object, String key, int maxLength) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Invalid rank field");
        }
        String text = value.getAsString();
        if (text.isBlank() || text.length() > maxLength) {
            throw new IllegalArgumentException("Invalid rank field");
        }
        return text;
    }

    private static String cleanRankName(String value) {
        StringBuilder cleaned = new StringBuilder(Math.min(value.length(), 32));
        for (int index = 0; index < value.length() && cleaned.length() < 32; index++) {
            char character = value.charAt(index);
            if (!Character.isISOControl(character)) cleaned.append(character);
        }
        return cleaned.toString().trim();
    }

    private static Integer parseColor(JsonElement value) {
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()) return null;
        if (value.getAsJsonPrimitive().isNumber()) {
            int color = value.getAsInt();
            return color >= 0 && color <= 0xFFFFFF ? color : null;
        }
        if (!value.getAsJsonPrimitive().isString()) return null;
        String color = value.getAsString();
        if (color.startsWith("#")) color = color.substring(1);
        if (!color.matches("[0-9a-fA-F]{6}")) return null;
        return Integer.parseInt(color, 16);
    }

    private static boolean isOk(String responseBody) {
        JsonObject response = JsonParser.parseString(responseBody).getAsJsonObject();
        return response.has("ok") && response.get("ok").getAsBoolean();
    }

    private static long retryDelay(int failures, boolean rateLimited) {
        long multiplier = 1L << Math.min(4, Math.max(0, failures - 1));
        long backoff = Math.min(MAX_RETRY_NANOS, MIN_RETRY_NANOS * multiplier);
        return rateLimited ? Math.max(backoff, TimeUnit.MINUTES.toNanos(1)) : backoff;
    }

    static String projectUrl() {
        return PROJECT_URL;
    }

    static String publishableKey() {
        return PUBLISHABLE_KEY;
    }

    @Override
    public void close() {
        if (closed) return;
        if (heartbeatTask != null) heartbeatTask.cancel(false);
        if (presenceActive) {
            TidalAquaIntegration.SupabaseSession session = aquaIntegration.supabaseSession();
            sendLeave(session == null ? lastKnownSession : session);
        }
        presenceEnabled = false;
        capePresenceRequired = false;
        presenceActive = false;
        closed = true;
        lastKnownSession = null;
        rankCache.clear();
        aquaIntegration.removeSessionChangeListener(sessionChangedListener);
        scheduler.shutdownNow();
        ioExecutor.shutdown();
        httpExecutor.shutdown();
    }
}
