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
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class CapeBackendBridge implements AutoCloseable {
    private static final System.Logger LOGGER =
            System.getLogger(CapeBackendBridge.class.getName());
    private static final URI ENDPOINT = URI.create(
            "https://utdljwcrvilnytizejyv.supabase.co/functions/v1/tidal-capes");
    private static final String ASSET_HOST = ENDPOINT.getHost();
    private static final String ASSET_PATH_PREFIX = "/storage/v1/object/";
    private static final String PUBLISHABLE_KEY =
            "sb_publishable_SHgVkrj7rdJsfEUGFHd9NA_UBOaibKZ";
    private static final long LOOKUP_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(60);
    private static final long MIN_RETRY_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long MAX_RETRY_NANOS = TimeUnit.MINUTES.toNanos(5);

    private static volatile CapeBackendBridge instance;

    public static CapeBackendBridge start(TidalAquaIntegration aqua,
                                          TidalSupabaseClient presence) {
        CapeBackendBridge bridge = new CapeBackendBridge(aqua, presence);
        instance = bridge;
        return bridge;
    }

    public static void refreshEquippedCape() {
        CapeBackendBridge bridge = instance;
        if (bridge == null || bridge.closed) return;
        bridge.clearCapeState();
        bridge.forceFresh = true;
        bridge.nextLookupNanos = 0;
    }

    public static Identifier textureForPlayer(int entityId) {
        CapeBackendBridge bridge = instance;
        if (bridge == null || bridge.closed || entityId < 0) return null;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.player.getId() != entityId) return null;
        return textureForPlayer(client.player.getUUID());
    }

    public static Identifier textureForPlayer(UUID playerId) {
        CapeBackendBridge bridge = instance;
        if (bridge == null || bridge.closed || playerId == null) return null;
        Minecraft client = Minecraft.getInstance();
        UUID currentPlayerId = currentLocalPlayerId(client);
        if (currentPlayerId == null || !currentPlayerId.equals(playerId)) return null;
        UUID local = bridge.localPlayerId;
        if (local == null || !local.equals(currentPlayerId)) return null;
        Active active = bridge.current;
        return active != null && active.status == Status.READY ? active.textureId : null;
    }

    private static UUID currentLocalPlayerId(Minecraft client) {
        if (client.player != null) return client.player.getUUID();
        var profile = client.getGameProfile();
        return profile == null ? null : profile.id();
    }

    public static String errorMessage() {
        CapeBackendBridge bridge = instance;
        return bridge == null ? null : bridge.lastError;
    }

    private enum Status { DOWNLOADING, READY, FAILED }

    private record Frame(int index, String url, String contentType, int durationMs) {}

    private record CapeData(String uuid, String capeId, String assetId, String assetVersion,
                            boolean cached, boolean animationLoop, String name,
                            List<Frame> frames) {}

    private record LookupResult(CapeData cape, int statusCode, String error,
                                long retryAfterNanos, boolean forced) {}

    private static final class Active {
        final CapeData cape;
        volatile Identifier textureId;
        volatile Status status = Status.DOWNLOADING;
        volatile DynamicTexture texture;
        volatile List<int[]> animationFrames = List.of();
        volatile int[] frameDurationsMs = new int[0];
        volatile int frameIndex;
        volatile long nextFrameNanos;

        Active(CapeData cape) {
            this.cape = cape;
        }
    }

    private final TidalAquaIntegration aqua;
    private final TidalSupabaseClient presence;
    private final Runnable sessionListener = this::onSessionChanged;
    private final ExecutorService io;
    private final HttpClient http;
    private final AtomicBoolean lookupInFlight = new AtomicBoolean();
    private final AtomicLong generation = new AtomicLong();
    private final ConcurrentLinkedQueue<Identifier> texturesToRelease =
            new ConcurrentLinkedQueue<>();

    private volatile boolean closed;
    private volatile UUID localPlayerId;
    private volatile Active current;
    private volatile Active pending;
    private volatile String registeredVersion;
    private volatile String lastError;
    private volatile long nextLookupNanos;
    private volatile int lookupFailures;
    private volatile boolean forceFresh;
    private volatile boolean presenceRequired;

    private CapeBackendBridge(TidalAquaIntegration aqua, TidalSupabaseClient presence) {
        this.aqua = aqua;
        this.presence = presence;
        io = Executors.newFixedThreadPool(2, task -> {
            Thread thread = new Thread(task, "Tidal-Capes");
            thread.setDaemon(true);
            return thread;
        });
        http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        aqua.addSessionChangeListener(sessionListener);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        aqua.removeSessionChangeListener(sessionListener);
        if (presence != null && presenceRequired) {
            presence.setCapePresenceRequired(false);
        }
        queueRelease(current);
        queueRelease(pending);
        current = null;
        pending = null;
        io.shutdownNow();
        if (instance == this) instance = null;
        Minecraft.getInstance().execute(this::releaseStaleTextures);
    }

    private void onSessionChanged() {
        generation.incrementAndGet();
        lookupFailures = 0;
        forceFresh = false;
        nextLookupNanos = 0;
        if (aqua.supabaseSession() != null) return;
        clearCapeState();
        lastError = null;
    }

    /** Called on the client thread; network and image decoding run on the worker. */
    public void tick(Minecraft client) {
        if (closed) return;
        UUID local = currentLocalPlayerId(client);
        if (!Objects.equals(local, localPlayerId)) {
            localPlayerId = local;
            if (local == null) clearCapeState();
            else nextLookupNanos = 0;
        }

        if (!presenceRequired && presence != null) {
            presence.setCapePresenceRequired(true);
            presenceRequired = true;
        }

        releaseStaleTextures();
        advancePending();
        tickAnimation(current);

        long now = System.nanoTime();
        if (local == null || now < nextLookupNanos
                || !lookupInFlight.compareAndSet(false, true)) return;
        TidalAquaIntegration.SupabaseSession session = aqua.supabaseSession();
        if (session == null) {
            lookupInFlight.set(false);
            aqua.requestSupabaseSessionRefresh();
            nextLookupNanos = now + TimeUnit.SECONDS.toNanos(30);
            return;
        }
        nextLookupNanos = now + LOOKUP_INTERVAL_NANOS;
        long requestGeneration = generation.get();
        try {
            io.execute(() -> lookup(session, local, requestGeneration));
        } catch (RejectedExecutionException exception) {
            lookupInFlight.set(false);
            lastError = "Cape service is unavailable.";
            lookupFailures++;
            nextLookupNanos = now + retryDelay(lookupFailures);
        }
    }

    private void lookup(TidalAquaIntegration.SupabaseSession session, UUID local,
                        long requestGeneration) {
        try {
            LookupResult result = fetch(session);
            if (closed || requestGeneration != generation.get()
                    || !local.equals(localPlayerId)) return;
            apply(result, local);
        } finally {
            lookupInFlight.set(false);
        }
    }

    private LookupResult fetch(TidalAquaIntegration.SupabaseSession session) {
        boolean forced = forceFresh;
        if (forced) forceFresh = false;
        JsonObject body = new JsonObject();
        body.addProperty("action", "self");
        JsonArray cached = new JsonArray();
        String version = registeredVersion;
        Active active = current;
        if (!forced && version != null && active != null && active.status == Status.READY) {
            cached.add(version);
        }
        body.add("cached_asset_versions", cached);

        try {
            HttpRequest request = HttpRequest.newBuilder(ENDPOINT)
                    .timeout(Duration.ofSeconds(15))
                    .header("apikey", PUBLISHABLE_KEY)
                    .header("Authorization", "Bearer " + session.accessToken())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            body.toString(), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = http.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int code = response.statusCode();
            if (code == 200) {
                return new LookupResult(parseCape(response.body()), code, null, 0, forced);
            }
            return new LookupResult(null, code, parseError(response.body()),
                    retryAfter(response, response.body()), forced);
        } catch (IOException | RuntimeException exception) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "Cape request failed: {0}", exception.getClass().getSimpleName());
            return new LookupResult(null, 0, "io", 0, forced);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return new LookupResult(null, 0, "io", 0, forced);
        }
    }

    private void apply(LookupResult result, UUID local) {
        long now = System.nanoTime();
        int code = result.statusCode();
        if (code == 200) {
            CapeData cape = result.cape();
            if (cape == null || !local.toString().equalsIgnoreCase(cape.uuid())) {
                applyNoCape();
                return;
            }
            lookupFailures = 0;
            applyCape(cape, result.forced());
            return;
        }
        if (code == 401 || code == 403) {
            lastError = "Sign in to Tidal again to load your cape.";
            aqua.requestSupabaseSessionRefresh();
            applyNoCape();
            nextLookupNanos = now + TimeUnit.SECONDS.toNanos(60);
            return;
        }
        if (code == 409) {
            if ("tidal_session_not_active".equals(result.error())) {
                lastError = "Tidal presence is not active; cape loading will retry.";
                nextLookupNanos = now + Math.max(TimeUnit.SECONDS.toNanos(5),
                        result.retryAfterNanos());
            } else if ("minecraft_account_not_linked".equals(result.error())) {
                lastError = "Link your Minecraft account to Tidal to load your cape.";
                applyNoCape();
                nextLookupNanos = now + MAX_RETRY_NANOS;
            } else {
                lastError = "Cape service is temporarily unavailable.";
                nextLookupNanos = now + TimeUnit.SECONDS.toNanos(60);
            }
            return;
        }
        if (code == 429) {
            lastError = "Cape service rate limit reached; loading will retry.";
            nextLookupNanos = now + Math.max(TimeUnit.SECONDS.toNanos(1),
                    result.retryAfterNanos());
            return;
        }
        lastError = code == 0 ? "Could not connect to the cape service."
                : "Cape service request failed (HTTP " + code + ").";
        lookupFailures++;
        nextLookupNanos = now + retryDelay(lookupFailures);
    }

    private void applyNoCape() {
        clearCapeState();
        nextLookupNanos = System.nanoTime() + LOOKUP_INTERVAL_NANOS;
    }

    private void clearCapeState() {
        Active old = current;
        Active inFlight = pending;
        current = null;
        pending = null;
        registeredVersion = null;
        if (old != null) queueRelease(old);
        if (inFlight != null) queueRelease(inFlight);
    }

    private void applyCape(CapeData cape, boolean forced) {
        Active active = current;
        if (active != null && active.status == Status.READY
                && active.cape.assetVersion().equals(cape.assetVersion())) {
            lastError = null;
            nextLookupNanos = System.nanoTime() + LOOKUP_INTERVAL_NANOS;
            return;
        }
        Active inFlight = pending;
        if (inFlight != null && inFlight.cape.assetVersion().equals(cape.assetVersion())
                && inFlight.status != Status.FAILED) return;
        if (cape.cached()) {
            if (!forced) {
                forceFresh = true;
                nextLookupNanos = 0;
            } else {
                lastError = "Cape assets are still unavailable; loading will retry.";
                nextLookupNanos = System.nanoTime() + LOOKUP_INTERVAL_NANOS;
            }
            return;
        }
        if (cape.frames().isEmpty()) {
            lastError = "The equipped cape has no image frames.";
            applyNoCape();
            return;
        }
        lastError = null;
        nextLookupNanos = System.nanoTime() + LOOKUP_INTERVAL_NANOS;
        startPending(cape);
    }

    private void startPending(CapeData cape) {
        if (closed) return;
        Active active = new Active(cape);
        Active previous = pending;
        pending = active;
        if (previous != null) queueRelease(previous);
        try {
            io.execute(() -> prepare(active));
        } catch (RejectedExecutionException exception) {
            pending = null;
            lastError = "Cape download could not be started.";
            lookupFailures++;
            nextLookupNanos = System.nanoTime() + retryDelay(lookupFailures);
        }
    }

    /** Downloads and decodes every frame off the render thread, including animated GIFs. */
    private void prepare(Active active) {
        CapeData cape = active.cape;
        List<byte[]> payloads = new ArrayList<>(cape.frames().size());
        int[] delays = new int[cape.frames().size()];
        try {
            long total = 0;
            for (int i = 0; i < cape.frames().size(); i++) {
                Frame frame = cape.frames().get(i);
                if (frame.url() == null) throw new IOException("missing frame URL");
                byte[] bytes = downloadBytes(frame.url());
                total += bytes.length;
                if (total > CapeImages.MAX_TOTAL_BYTES) {
                    throw new IOException("cape asset too large");
                }
                payloads.add(bytes);
                delays[i] = frame.durationMs();
            }
            CapeImages.Decoded decoded = CapeImages.decode(payloads, delays);
            Minecraft.getInstance().execute(() -> register(active, decoded));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            fail(active, "Cape download was interrupted.");
        } catch (IOException | RuntimeException exception) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "Cape download failed: {0}", rootMessage(exception));
            fail(active, "Cape image could not be downloaded or decoded.");
        }
    }

    private void register(Active active, CapeImages.Decoded decoded) {
        if (closed || pending != active) return;
        Identifier textureId = Identifier.fromNamespaceAndPath("tidal",
                "cape/" + shortHash(String.valueOf(active.cape.capeId()))
                        + "_" + decoded.contentHash());
        NativeImage pixels = null;
        try {
            pixels = CapeImages.toNativeImage(decoded.frames().getFirst(),
                    decoded.width(), decoded.height());
            DynamicTexture texture = new TidalCapeTexture(
                    () -> "Tidal cape " + String.valueOf(active.cape.capeId()), pixels);
            pixels = null;
            Minecraft.getInstance().getTextureManager().register(textureId, texture);
            active.textureId = textureId;
            active.texture = texture;
            active.animationFrames = decoded.frames();
            active.frameDurationsMs = decoded.delaysMs();
            active.frameIndex = 0;
            active.nextFrameNanos = System.nanoTime()
                    + TimeUnit.MILLISECONDS.toNanos(decoded.delaysMs()[0]);
            active.status = Status.READY;
        } catch (RuntimeException exception) {
            if (pixels != null) pixels.close();
            LOGGER.log(System.Logger.Level.WARNING,
                    "Cape texture registration failed: {0}", rootMessage(exception));
            fail(active, "Cape image could not be registered.");
        }
    }

    private void tickAnimation(Active active) {
        if (active == null || active.status != Status.READY
                || active.animationFrames.size() < 2 || active.texture == null) return;
        if (active.frameDurationsMs.length != active.animationFrames.size()) return;
        long now = System.nanoTime();
        if (now < active.nextFrameNanos) return;
        int next = active.frameIndex + 1;
        if (next >= active.animationFrames.size()) {
            if (!active.cape.animationLoop()) return;
            next = 0;
        }
        NativeImage pixels = active.texture.getPixels();
        if (pixels == null) return;
        CapeImages.copyInto(pixels, active.animationFrames.get(next));
        active.texture.upload();
        active.frameIndex = next;
        active.nextFrameNanos = now + TimeUnit.MILLISECONDS.toNanos(
                active.frameDurationsMs[next]);
    }

    private void advancePending() {
        Active active = pending;
        if (active == null) return;
        if (active.status == Status.READY) {
            pending = null;
            Active previous = current;
            current = active;
            registeredVersion = active.cape.assetVersion();
            lastError = null;
            if (previous != null
                    && !Objects.equals(previous.textureId, active.textureId)) {
                queueRelease(previous);
            }
            return;
        }
        if (active.status == Status.FAILED) {
            pending = null;
            queueRelease(active);
            lookupFailures++;
            nextLookupNanos = System.nanoTime() + retryDelay(lookupFailures);
        }
    }

    private void fail(Active active, String message) {
        active.status = Status.FAILED;
        if (pending == active) lastError = message;
    }

    private void queueRelease(Active active) {
        if (active != null && active.texture != null) texturesToRelease.add(active.textureId);
    }

    private void releaseStaleTextures() {
        Identifier id;
        while ((id = texturesToRelease.poll()) != null) {
            Minecraft.getInstance().getTextureManager().release(id);
        }
    }

    private byte[] downloadBytes(String url) throws IOException, InterruptedException {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException exception) {
            throw new IOException("cape asset URL is invalid");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !ASSET_HOST.equalsIgnoreCase(uri.getHost())
                || uri.getRawUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)
                || uri.getPath() == null
                || !uri.getPath().startsWith(ASSET_PATH_PREFIX)) {
            throw new IOException("cape asset URL is not a Tidal storage URL");
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build();
        HttpResponse<byte[]> response =
                http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) throw new IOException("cape asset request failed");
        byte[] bytes = response.body();
        if (bytes == null || bytes.length == 0 || bytes.length > CapeImages.MAX_FRAME_BYTES) {
            throw new IOException("cape asset size is out of bounds");
        }
        return bytes;
    }

    private static CapeData parseCape(String responseBody) {
        JsonElement rootElement = JsonParser.parseString(responseBody);
        if (!rootElement.isJsonObject()) return null;
        JsonObject root = rootElement.getAsJsonObject();
        if (!root.has("ok") || !root.get("ok").getAsBoolean()) return null;
        JsonElement playersElement = root.get("players");
        if (playersElement == null || !playersElement.isJsonArray()) return null;
        for (JsonElement entry : playersElement.getAsJsonArray()) {
            if (!entry.isJsonObject()) continue;
            JsonObject player = entry.getAsJsonObject();
            String uuid = stringField(player, "minecraft_uuid");
            JsonElement capeElement = player.get("cape");
            if (uuid == null || capeElement == null || !capeElement.isJsonObject()) continue;
            JsonObject cape = capeElement.getAsJsonObject();
            String assetVersion = stringField(cape, "asset_version");
            String assetId = stringField(cape, "asset_id");
            if (assetVersion == null || assetId == null) continue;
            String capeId = stringField(cape, "id");
            String name = stringField(cape, "name");
            boolean cached = booleanField(cape, "cached");
            boolean loop = !cape.has("animation_loop") || booleanField(cape, "animation_loop");
            List<Frame> frames = parseFrames(cape.get("frames"));
            if (!cached && (frames.isEmpty()
                    || frames.stream().anyMatch(frame -> frame.url() == null))) continue;
            return new CapeData(uuid, capeId, assetId, assetVersion, cached, loop, name, frames);
        }
        return null;
    }

    private static List<Frame> parseFrames(JsonElement element) {
        List<Frame> frames = new ArrayList<>();
        if (element == null || !element.isJsonArray()) return frames;
        for (JsonElement value : element.getAsJsonArray()) {
            if (!value.isJsonObject()) continue;
            JsonObject frame = value.getAsJsonObject();
            frames.add(new Frame(
                    intField(frame, "index"),
                    stringField(frame, "url"),
                    stringField(frame, "content_type"),
                    intField(frame, "duration_ms")));
            if (frames.size() >= CapeImages.MAX_FRAMES) break;
        }
        frames.sort(Comparator.comparingInt(Frame::index));
        return frames;
    }

    private static String parseError(String responseBody) {
        try {
            JsonElement root = JsonParser.parseString(responseBody);
            return root.isJsonObject() ? stringField(root.getAsJsonObject(), "error") : null;
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static long retryAfter(HttpResponse<String> response, String body) {
        String header = response.headers().firstValue("retry-after").orElse(null);
        if (header != null) {
            try {
                return TimeUnit.SECONDS.toNanos(Math.max(1, Long.parseLong(header.trim())));
            } catch (NumberFormatException ignored) {
                // Use the JSON retry hint when the header is not a number.
            }
        }
        try {
            JsonElement root = JsonParser.parseString(body);
            if (root.isJsonObject()) {
                JsonElement value = root.getAsJsonObject().get("retry_after_seconds");
                if (value != null && value.isJsonPrimitive()
                        && value.getAsJsonPrimitive().isNumber()) {
                    return TimeUnit.SECONDS.toNanos(Math.max(1, value.getAsLong()));
                }
            }
        } catch (RuntimeException ignored) {
            // A missing or malformed hint falls back to local retry timing.
        }
        return 0;
    }

    private static long retryDelay(int failures) {
        long multiplier = 1L << Math.min(4, Math.max(0, failures - 1));
        return Math.min(MAX_RETRY_NANOS, MIN_RETRY_NANOS * multiplier);
    }

    private static String stringField(JsonObject object, String field) {
        JsonElement value = object.get(field);
        if (value == null || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isString()) return null;
        String text = value.getAsString();
        return text.isEmpty() ? null : text;
    }

    private static boolean booleanField(JsonObject object, String field) {
        JsonElement value = object.get(field);
        return value != null && value.isJsonPrimitive()
                && value.getAsJsonPrimitive().isBoolean() && value.getAsBoolean();
    }

    private static int intField(JsonObject object, String field) {
        JsonElement value = object.get(field);
        if (value == null || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isNumber()) return 0;
        return value.getAsInt();
    }

    private static String shortHash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (Exception exception) {
            return Integer.toHexString(value.hashCode());
        }
    }

    private static String rootMessage(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
        String message = cause.getMessage();
        return cause.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    private static final class TidalCapeTexture extends DynamicTexture {
        private TidalCapeTexture(java.util.function.Supplier<String> label, NativeImage pixels) {
            super(label, pixels);
            // Keep pixel-art and HD cape seams crisp without wrap bleed on OpenGL or Vulkan.
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        }
    }
}
