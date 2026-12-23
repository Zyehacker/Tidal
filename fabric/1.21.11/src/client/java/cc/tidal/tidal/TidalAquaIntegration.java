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
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.CharBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public final class TidalAquaIntegration implements AutoCloseable {
    public static final int SCHEMA_VERSION = 1;
    public static final String PROFILE_FILE_NAME = "profile.json";
    public static final String NOTIFICATIONS_FILE_NAME = "notifications.jsonl";
    public static final String ACKNOWLEDGEMENTS_FILE_NAME = "notifications-ack.json";
    public static final String SESSION_FILE_NAME = "session.json";
    private static final System.Logger LOGGER =
            System.getLogger(TidalAquaIntegration.class.getName());
    private static final long MAX_PROFILE_BYTES = 64 * 1024;
    private static final long MAX_EVENTS_BYTES = 256 * 1024;
    private static final long MAX_SESSION_BYTES = 16 * 1024;
    private static final URI AUTH_ENDPOINT = URI.create(
            "https://utdljwcrvilnytizejyv.supabase.co/auth/v1/token");
    static final String EMAIL_NOT_CONFIRMED_MESSAGE =
            "Confirm your email in the Aqua launcher first, then sign in again.";
    private static final String PUBLISHABLE_KEY =
            "sb_publishable_SHgVkrj7rdJsfEUGFHd9NA_UBOaibKZ";
    private static final Path DIRECTORY = applicationDataDirectory()
            .resolve("AquaClient").resolve("Tidal").resolve("bridge-v1");
    private static final Path PROFILE_FILE = DIRECTORY.resolve(PROFILE_FILE_NAME);
    private static final Path EVENTS_FILE = DIRECTORY.resolve(NOTIFICATIONS_FILE_NAME);
    private static final Path ACK_FILE = DIRECTORY.resolve(ACKNOWLEDGEMENTS_FILE_NAME);
    private static final Path SESSION_FILE = DIRECTORY.resolve(SESSION_FILE_NAME);

    public static Path contractDirectory() {
        return DIRECTORY;
    }

    public record SkinMetadata(String assetId, String textureHash) {}
    public record CapeEntitlement(UUID accountUuid, String capeAssetId, long issuedAt,
                                  long expiresAt, String signature) {}
    public record CapeMetadata(String assetId, String assetHash,
                               CapeEntitlement entitlement) {}
    public static final class SupabaseSession {
        private final String accessToken;
        private final long expiresAt;

        private SupabaseSession(String accessToken, long expiresAt) {
            this.accessToken = accessToken;
            this.expiresAt = expiresAt;
        }

        public String accessToken() {
            return accessToken;
        }

        public long expiresAt() {
            return expiresAt;
        }

        public UUID userId() {
            try {
                String[] parts = accessToken.split("\\.");
                if (parts.length != 3) return null;
                JsonObject claims = JsonParser.parseString(new String(
                        Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                return claims.has("sub") ? UUID.fromString(claims.get("sub").getAsString()) : null;
            } catch (IllegalArgumentException | IllegalStateException | JsonParseException exception) {
                return null;
            }
        }

        @Override
        public String toString() {
            return "SupabaseSession[redacted]";
        }
    }
    public record SignInResult(String message, long retryAfterSeconds, String username) {
        public boolean succeeded() {
            return username != null;
        }
    }

    public record ProfileState(int schemaVersion, long updatedAt, UUID accountUuid,
                               String profileName, SkinMetadata skin, CapeMetadata cape) {}
    public record NotificationEvent(UUID eventId, String type, UUID accountUuid,
                                   String title, String message, long createdAt) {}

    public enum AccountStatus {
        CONNECTED, NOT_SIGNED_IN, SESSION_EXPIRED, CONNECTION_UNAVAILABLE, OFFLINE_ACCOUNT
    }

    @FunctionalInterface
    public interface CapeEntitlementVerifier {
        boolean verify(CapeEntitlement entitlement, UUID expectedAccount, long nowMillis);
    }

    private static final CapeEntitlementVerifier DENY_CAPES =
            (entitlement, account, now) -> false;

    private final ConcurrentLinkedQueue<NotificationEvent> pending = new ConcurrentLinkedQueue<>();
    private final Set<UUID> queuedIds = new java.util.HashSet<>();
    private final Set<UUID> acknowledgedIds = new java.util.LinkedHashSet<>();
    private final CopyOnWriteArrayList<Runnable> sessionChangeListeners =
            new CopyOnWriteArrayList<>();
    private volatile ProfileState profile;
    private volatile SupabaseSession supabaseSession;
    private volatile Runnable sessionChangeListener;
    private volatile boolean sawExpiredSession;
    private volatile String refreshToken;
    private final AtomicLong sessionGeneration = new AtomicLong();
    private final AtomicBoolean refreshInFlight = new AtomicBoolean();
    private final AtomicLong refreshRetryAtMillis = new AtomicLong();
    private final AtomicLong refreshBackoffMillis = new AtomicLong(5_000L);
    private volatile String authenticatedName;
    private final ScheduledExecutorService authExecutor =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "Tidal-Aqua-Auth");
                thread.setDaemon(true);
                return thread;
            });
    private final HttpClient authHttp = HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(5))
            .build();
    private volatile boolean closed;
    private WatchService watchService;
    private Thread watcherThread;

    private TidalAquaIntegration() {}

    public static TidalAquaIntegration start() {
        TidalAquaIntegration integration = new TidalAquaIntegration();
        try {
            if (Files.isSymbolicLink(DIRECTORY)) {
                throw new IOException("Aqua bridge directory cannot be a symbolic link");
            }
            Files.createDirectories(DIRECTORY);
            if (!Files.isDirectory(DIRECTORY, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Aqua bridge path is not a directory");
            }
            securePrivatePermissions(DIRECTORY, true);
            integration.loadAcknowledgements();
            integration.reloadProfile();
            integration.reloadSupabaseSession();
            integration.reloadNotifications();
            integration.watchService = FileSystems.getDefault().newWatchService();
            DIRECTORY.register(integration.watchService,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE);
            integration.watcherThread = new Thread(integration::watch,
                    "Tidal-Aqua-Bridge");
            integration.watcherThread.setDaemon(true);
            integration.watcherThread.start();
            integration.authExecutor.scheduleWithFixedDelay(
                    integration::refreshStoredSession, 5, 20, TimeUnit.SECONDS);
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "Aqua Client integration could not start", exception);
            integration.close();
        }
        return integration;
    }

    public ProfileState profileFor(UUID activeAccount) {
        ProfileState current = profile;
        return activeAccount != null && current != null
                && activeAccount.equals(current.accountUuid()) ? current : null;
    }

    public void refresh() {
        try {
            reloadProfile();
            reloadSupabaseSession();
        } catch (IOException exception) {
            profile = null;
            LOGGER.log(System.Logger.Level.WARNING,
                    "Could not refresh Aqua cosmetic state", exception);
        }
    }

    public SupabaseSession supabaseSession() {
        SupabaseSession current = supabaseSession;
        return current != null && current.expiresAt() > System.currentTimeMillis() + 15_000L
                ? current : null;
    }

    public void setSessionChangeListener(Runnable listener) {
        Runnable previous = sessionChangeListener;
        if (previous != null) sessionChangeListeners.remove(previous);
        sessionChangeListener = listener;
        if (listener != null) sessionChangeListeners.addIfAbsent(listener);
    }

    public void addSessionChangeListener(Runnable listener) {
        if (listener != null) sessionChangeListeners.addIfAbsent(listener);
    }

    public void removeSessionChangeListener(Runnable listener) {
        if (listener != null) sessionChangeListeners.remove(listener);
    }

    public void requestSupabaseSessionRefresh() {
        refreshStoredSession();
    }

    public void authenticate(String email, char[] password,
                             Consumer<SignInResult> completion) {
        long generation = sessionGeneration.incrementAndGet();
        try {
            authExecutor.execute(() -> {
                SensitiveBody body = null;
                byte[] payload = null;
                try {
                    body = passwordPayload(email, password);
                    payload = body.copy();
                    HttpRequest request = HttpRequest.newBuilder(
                                    URI.create(AUTH_ENDPOINT + "?grant_type=password"))
                            .timeout(java.time.Duration.ofSeconds(10))
                            .header("apikey", PUBLISHABLE_KEY)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
                            .build();
                    HttpResponse<String> response = authHttp.send(request,
                            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                    if (response.statusCode() == 429) {
                        complete(completion, new SignInResult("Rate limited",
                                retryAfter(response), null));
                        return;
                    }
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        String error = response.body().toLowerCase(Locale.ROOT);
                        String message = isEmailNotConfirmed(response.body())
                                ? EMAIL_NOT_CONFIRMED_MESSAGE
                                : error.contains("invalid login credentials")
                                || error.contains("invalid_credentials")
                                || error.contains("invalid_grant")
                                ? "Incorrect email or password"
                                : "Aqua sign-in is unavailable right now.";
                        complete(completion, new SignInResult(message, 0, null));
                        return;
                    }
                    JsonObject session =
                            JsonParser.parseString(response.body()).getAsJsonObject();
                    JsonObject user = optionalObject(session, "user");
                    String access = text(session, "access_token", 8192);
                    String refresh = text(session, "refresh_token", 8192);
                    long expiresAt = System.currentTimeMillis()
                            + Math.max(60, number(session, "expires_in")) * 1000L;
                    String username = username(user, email);
                    if (generation != sessionGeneration.get() || closed) return;
                    persistRefreshToken(refresh);
                    refreshToken = refresh;
                    authenticatedName = username;
                    sawExpiredSession = false;
                    resetRefreshBackoff();
                    replaceSupabaseSession(new SupabaseSession(access, expiresAt));
                    complete(completion, new SignInResult("", 0, username));
                } catch (BackendAuthException exception) {
                    complete(completion, new SignInResult(
                            "Aqua sign-in is unavailable right now.", 0, null));
                } catch (IOException exception) {
                    complete(completion, new SignInResult(
                            "No connection. Check your internet and retry.", 0, null));
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    complete(completion, new SignInResult(
                            "Aqua sign-in is unavailable right now.", 0, null));
                } catch (RuntimeException exception) {
                    complete(completion, new SignInResult(
                            "Aqua sign-in is unavailable right now.", 0, null));
                } finally {
                    Arrays.fill(password, '\0');
                    if (payload != null) Arrays.fill(payload, (byte) 0);
                    if (body != null) body.wipe();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException exception) {
            Arrays.fill(password, '\0');
            complete(completion, new SignInResult(
                    "Aqua sign-in is unavailable right now.", 0, null));
        }
    }

    public void signOutLocally() {
        sessionGeneration.incrementAndGet();
        refreshToken = null;
        authenticatedName = null;
        sawExpiredSession = false;
        replaceSupabaseSession(null);
        try {
            Files.deleteIfExists(SESSION_FILE);
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING, "Could not clear the Aqua session");
        }
    }

    public AccountStatus accountStatus() {
        return accountStatus(false);
    }

    public AccountStatus accountStatus(boolean minecraftOffline) {
        if (minecraftOffline) return AccountStatus.OFFLINE_ACCOUNT;
        if (supabaseSession() != null) return AccountStatus.CONNECTED;
        if (sawExpiredSession) return AccountStatus.SESSION_EXPIRED;
        return AccountStatus.NOT_SIGNED_IN;
    }

    public String authenticatedUsername() {
        return supabaseSession() == null ? null : authenticatedName;
    }

    public boolean hasVerifiedCape(ProfileState state, long nowMillis) {
        if (state == null || state.cape() == null || state.cape().entitlement() == null) {
            return false;
        }
        CapeEntitlement entitlement = state.cape().entitlement();
        return entitlement.accountUuid().equals(state.accountUuid())
                && entitlement.capeAssetId().equals(state.cape().assetId())
                && nowMillis >= entitlement.issuedAt() && nowMillis < entitlement.expiresAt()
                && DENY_CAPES.verify(entitlement, state.accountUuid(), nowMillis);
    }

    public List<NotificationEvent> drainNotifications(UUID activeAccount) {
        if (activeAccount == null) return List.of();
        List<NotificationEvent> result = new ArrayList<>();
        NotificationEvent event;
        while ((event = pending.poll()) != null) {
            synchronized (this) {
                queuedIds.remove(event.eventId());
                if (!acknowledgedIds.add(event.eventId())) continue;
                if (acknowledgedIds.size() > 1024) {
                    acknowledgedIds.remove(acknowledgedIds.iterator().next());
                }
            }
            if (event.accountUuid().equals(activeAccount)) result.add(event);
        }
        persistAcknowledgements();
        return result;
    }

    private void watch() {
        while (!closed) {
            try {
                WatchKey key = watchService.take();
                boolean profileChanged = false;
                boolean eventsChanged = false;
                boolean sessionChanged = false;
                for (var event : key.pollEvents()) {
                    if (!(event.context() instanceof Path changed)) continue;
                    profileChanged |= changed.equals(PROFILE_FILE.getFileName());
                    eventsChanged |= changed.equals(EVENTS_FILE.getFileName());
                    sessionChanged |= changed.equals(SESSION_FILE.getFileName());
                }
                if (!key.reset()) break;
                if (profileChanged) reloadProfile();
                if (eventsChanged) reloadNotifications();
                if (sessionChanged) reloadSupabaseSession();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                break;
            } catch (IOException | RuntimeException exception) {
                if (!closed) LOGGER.log(System.Logger.Level.WARNING,
                        "Aqua Client integration update was rejected", exception);
            }
        }
    }

    private void reloadProfile() throws IOException {
        if (!Files.isRegularFile(PROFILE_FILE, LinkOption.NOFOLLOW_LINKS)
                || Files.size(PROFILE_FILE) > MAX_PROFILE_BYTES) {
            profile = null;
            return;
        }

        try {
            JsonObject root = JsonParser.parseString(Files.readString(PROFILE_FILE)).getAsJsonObject();
            if (integer(root, "schemaVersion") != SCHEMA_VERSION) {
                profile = null;
                return;
            }
            long updatedAt = number(root, "updatedAt");
            if (updatedAt <= 0 || updatedAt > System.currentTimeMillis() + 300_000L) {
                profile = null;
                return;
            }
            UUID account = UUID.fromString(text(root, "accountUuid", 36));
            String name = text(root, "profileName", 32);
            if (name.isBlank()) {
                profile = null;
                return;
            }
            SkinMetadata skin = parseSkin(optionalObject(root, "skin"));
            CapeMetadata cape = parseCape(optionalObject(root, "cape"));
            profile = new ProfileState(SCHEMA_VERSION, updatedAt, account, name, skin, cape);
        } catch (RuntimeException exception) {
            profile = null;
            LOGGER.log(System.Logger.Level.WARNING, "Invalid Aqua profile contract was rejected");
        }
    }

    private void reloadSupabaseSession() {
        try {
            if (!Files.isRegularFile(SESSION_FILE, LinkOption.NOFOLLOW_LINKS)
                    || Files.size(SESSION_FILE) > MAX_SESSION_BYTES) {
                refreshToken = null;
                sawExpiredSession = false;
                replaceSupabaseSession(null);
                return;
            }
            securePrivatePermissions(SESSION_FILE, false);
            JsonObject root =
                    JsonParser.parseString(Files.readString(SESSION_FILE)).getAsJsonObject();
            if (integer(root, "schemaVersion") != 2) {
                Files.deleteIfExists(SESSION_FILE);
                refreshToken = null;
                sawExpiredSession = false;
                replaceSupabaseSession(null);
                return;
            }
            String token = text(root, "refreshToken", 8192);
            if (!token.matches("[A-Za-z0-9_-]+")) {
                Files.deleteIfExists(SESSION_FILE);
                refreshToken = null;
                replaceSupabaseSession(null);
                return;
            }
            refreshToken = token;
            requestSupabaseSessionRefresh();
        } catch (IOException | RuntimeException exception) {
            sawExpiredSession = false;
            refreshToken = null;
            replaceSupabaseSession(null);
            LOGGER.log(System.Logger.Level.WARNING,
                    "Invalid Aqua session was rejected");
        }
    }

    private void refreshStoredSession() {
        String currentRefreshToken = refreshToken;
        long now = System.currentTimeMillis();
        SupabaseSession currentSession = supabaseSession;
        if (closed || currentRefreshToken == null
                || currentSession != null
                && currentSession.expiresAt() > now + 60_000L
                || now < refreshRetryAtMillis.get()
                || !refreshInFlight.compareAndSet(false, true)) return;
        try {
            authExecutor.execute(() -> {
                long generation = sessionGeneration.get();
                try {
                    JsonObject payload = new JsonObject();
                    payload.addProperty("refresh_token", currentRefreshToken);
                    HttpRequest request = HttpRequest.newBuilder(
                                    URI.create(AUTH_ENDPOINT + "?grant_type=refresh_token"))
                            .timeout(java.time.Duration.ofSeconds(10))
                            .header("apikey", PUBLISHABLE_KEY)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(payload.toString(),
                                    StandardCharsets.UTF_8))
                            .build();
                    HttpResponse<String> response = authHttp.send(request,
                            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                    if (generation != sessionGeneration.get() || closed) return;
                    if (response.statusCode() == 400 || response.statusCode() == 401) {
                        sawExpiredSession = true;
                        refreshToken = null;
                        authenticatedName = null;
                        replaceSupabaseSession(null);
                        Files.deleteIfExists(SESSION_FILE);
                        return;
                    }
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        backOffRefresh();
                        return;
                    }
                    JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
                    String access = text(body, "access_token", 8192);
                    String nextRefresh = text(body, "refresh_token", 8192);
                    long expiresAt = System.currentTimeMillis()
                            + Math.max(60, number(body, "expires_in")) * 1000L;
                    persistRefreshToken(nextRefresh);
                    refreshToken = nextRefresh;
                    JsonObject user = optionalObject(body, "user");
                    authenticatedName = username(user, userEmail(user));
                    sawExpiredSession = false;
                    resetRefreshBackoff();
                    replaceSupabaseSession(new SupabaseSession(access, expiresAt));
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (IOException | RuntimeException exception) {
                    backOffRefresh();
                    LOGGER.log(System.Logger.Level.DEBUG,
                            "Aqua session refresh did not complete");
                } finally {
                    refreshInFlight.set(false);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException exception) {
            refreshInFlight.set(false);
        }
    }

    private void backOffRefresh() {
        long delay = refreshBackoffMillis.getAndUpdate(
                previous -> Math.min(300_000L, previous * 2));
        refreshRetryAtMillis.set(System.currentTimeMillis() + delay);
    }

    private void resetRefreshBackoff() {
        refreshBackoffMillis.set(5_000L);
        refreshRetryAtMillis.set(0L);
    }

    private void persistRefreshToken(String refresh) throws IOException {
        JsonObject stored = new JsonObject();
        stored.addProperty("schemaVersion", 2);
        stored.addProperty("refreshToken", refresh);
        writeAtomically(SESSION_FILE, stored.toString().getBytes(StandardCharsets.UTF_8));
    }

    private void replaceSupabaseSession(SupabaseSession replacement) {
        SupabaseSession current = supabaseSession;
        if (current != null && replacement != null
                && Objects.equals(current.accessToken(), replacement.accessToken())
                && current.expiresAt() == replacement.expiresAt()) return;
        if (current == null && replacement == null) return;
        supabaseSession = replacement;
        for (Runnable listener : sessionChangeListeners) {
            try {
                listener.run();
            } catch (RuntimeException exception) {
                LOGGER.log(System.Logger.Level.WARNING,
                        "Aqua session change handler failed");
            }
        }
    }

    private void reloadNotifications() throws IOException {
        if (!Files.isRegularFile(EVENTS_FILE, LinkOption.NOFOLLOW_LINKS)
                || Files.size(EVENTS_FILE) > MAX_EVENTS_BYTES) return;
        long now = System.currentTimeMillis();
        int count = 0;
        for (String line : Files.readAllLines(EVENTS_FILE)) {
            if (++count > 1000 || line.length() > 8192) break;
            try {
                JsonObject json = JsonParser.parseString(line).getAsJsonObject();
                UUID id = UUID.fromString(text(json, "eventId", 36));
                UUID account = UUID.fromString(text(json, "accountUuid", 36));
                String type = text(json, "type", 32).toUpperCase(Locale.ROOT);
                if (!Set.of("DIRECT_MESSAGE", "FRIEND_REQUEST", "FRIEND_ACTIVITY",
                        "ACCOUNT_UPDATE", "COSMETIC_UPDATE").contains(type)) continue;
                String title = cleanText(text(json, "title", 120), 120);
                String message = cleanText(text(json, "message", 400), 400);
                long createdAt = number(json, "createdAt");
                if (title.isBlank() || message.isBlank() || createdAt <= 0
                        || createdAt > now + 300_000L || now - createdAt > 86_400_000L) continue;
                synchronized (this) {
                    if (acknowledgedIds.contains(id) || !queuedIds.add(id)) continue;
                }
                pending.offer(new NotificationEvent(id, type, account, title, message, createdAt));
            } catch (RuntimeException exception) {
                LOGGER.log(System.Logger.Level.DEBUG,
                        "Malformed Aqua notification event was ignored", exception);
            }
        }
    }

    private void loadAcknowledgements() throws IOException {
        if (!Files.isRegularFile(ACK_FILE, LinkOption.NOFOLLOW_LINKS)
                || Files.size(ACK_FILE) > 64 * 1024) return;
        try {
            JsonArray ids = JsonParser.parseString(Files.readString(ACK_FILE)).getAsJsonArray();
            for (JsonElement value : ids) {
                if (acknowledgedIds.size() == 1024) break;
                acknowledgedIds.add(UUID.fromString(value.getAsString()));
            }
        } catch (RuntimeException exception) {
            acknowledgedIds.clear();
            LOGGER.log(System.Logger.Level.WARNING, "Invalid Aqua notification cursor was ignored");
        }
    }

    private void persistAcknowledgements() {
        JsonArray ids = new JsonArray();
        synchronized (this) {
            for (UUID id : acknowledgedIds) ids.add(id.toString());
        }
        try {
            writeAtomically(ACK_FILE, ids.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING, "Could not persist Aqua notification cursor", exception);
        }
    }

    private static SkinMetadata parseSkin(JsonObject json) {
        if (json == null) return null;
        return new SkinMetadata(assetId(text(json, "assetId", 128)),
                hash(text(json, "textureHash", 64)));
    }

    private static CapeMetadata parseCape(JsonObject json) {
        if (json == null) return null;
        CapeEntitlement entitlement = null;
        JsonObject signed = optionalObject(json, "entitlement");
        if (signed != null) {
            UUID account = UUID.fromString(text(signed, "accountUuid", 36));
            String capeId = assetId(text(signed, "capeAssetId", 128));
            long issuedAt = number(signed, "issuedAt");
            long expiresAt = number(signed, "expiresAt");
            String signature = text(signed, "signature", 256);
            byte[] decoded = Base64.getDecoder().decode(signature);
            if (decoded.length != 64 || expiresAt <= issuedAt) {
                throw new IllegalArgumentException("Invalid cape entitlement");
            }
            entitlement = new CapeEntitlement(account, capeId, issuedAt, expiresAt, signature);
        }
        return new CapeMetadata(assetId(text(json, "assetId", 128)),
                hash(text(json, "assetHash", 64)), entitlement);
    }

    private static JsonObject optionalObject(JsonObject parent, String key) {
        JsonElement element = parent.get(key);
        return element == null || element.isJsonNull() ? null : element.getAsJsonObject();
    }

    private static boolean isEmailNotConfirmed(String responseBody) {
        try {
            JsonElement parsed = JsonParser.parseString(responseBody);
            if (!parsed.isJsonObject()) return false;
            JsonObject error = parsed.getAsJsonObject();
            return hasErrorCode(error, "error_code")
                    || hasErrorCode(error, "error");
        } catch (com.google.gson.JsonParseException exception) {
            return false;
        }
    }

    private static boolean hasErrorCode(JsonObject error, String field) {
        JsonElement value = error.get(field);
        return value != null && value.isJsonPrimitive()
                && value.getAsJsonPrimitive().isString()
                && "email_not_confirmed".equals(value.getAsString());
    }

    private static String text(JsonObject object, String key, int maxLength) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Missing field: " + key);
        }
        String text = value.getAsString();
        if (text.length() > maxLength) throw new IllegalArgumentException("Oversized field: " + key);
        return text;
    }

    private static int integer(JsonObject object, String key) {
        return object.get(key).getAsInt();
    }

    private static long number(JsonObject object, String key) {
        return object.get(key).getAsLong();
    }

    private static String assetId(String value) {
        if (!value.matches("[A-Za-z0-9._:-]{1,128}")) {
            throw new IllegalArgumentException("Invalid asset identifier");
        }
        return value;
    }

    private static String hash(String value) {
        if (!value.matches("[A-Fa-f0-9]{64}")) throw new IllegalArgumentException("Invalid asset hash");
        return value.toLowerCase(Locale.ROOT);
    }

    private static String cleanText(String value, int limit) {
        StringBuilder cleaned = new StringBuilder(Math.min(value.length(), limit));
        for (int i = 0; i < value.length() && cleaned.length() < limit; i++) {
            char character = value.charAt(i);
            if (!Character.isISOControl(character)) cleaned.append(character);
        }
        return cleaned.toString().trim();
    }

    private static SensitiveBody passwordPayload(String email, char[] password) {
        SensitiveBody body = new SensitiveBody();
        body.writeBytes("{\"email\":".getBytes(StandardCharsets.UTF_8));
        appendJsonString(body, email);
        body.writeBytes(",\"password\":".getBytes(StandardCharsets.UTF_8));
        appendJsonString(body, CharBuffer.wrap(password));
        body.write('}');
        return body;
    }

    private static void appendJsonString(SensitiveBody body, CharSequence value) {
        body.write('"');
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (current == '"' || current == '\\') {
                body.write('\\');
                body.write(current);
            } else if (current < 0x20) {
                String escaped = String.format(Locale.ROOT, "\\u%04x", (int) current);
                body.writeBytes(escaped.getBytes(StandardCharsets.US_ASCII));
            } else if (Character.isHighSurrogate(current) && i + 1 < value.length()
                    && Character.isLowSurrogate(value.charAt(i + 1))) {
                appendUtf8(body, Character.toCodePoint(current, value.charAt(++i)));
            } else {
                appendUtf8(body, current);
            }
        }
        body.write('"');
    }

    private static void appendUtf8(SensitiveBody body, int codePoint) {
        if (codePoint <= 0x7F) {
            body.write(codePoint);
        } else if (codePoint <= 0x7FF) {
            body.write(0xC0 | codePoint >> 6);
            body.write(0x80 | codePoint & 0x3F);
        } else if (codePoint <= 0xFFFF) {
            body.write(0xE0 | codePoint >> 12);
            body.write(0x80 | codePoint >> 6 & 0x3F);
            body.write(0x80 | codePoint & 0x3F);
        } else {
            body.write(0xF0 | codePoint >> 18);
            body.write(0x80 | codePoint >> 12 & 0x3F);
            body.write(0x80 | codePoint >> 6 & 0x3F);
            body.write(0x80 | codePoint & 0x3F);
        }
    }

    private static String username(JsonObject user, String email) {
        JsonObject metadata = user == null ? null : optionalObject(user, "user_metadata");
        if (metadata != null) {
            for (String key : List.of("username", "display_name", "full_name")) {
                JsonElement name = metadata.get(key);
                if (name != null && name.isJsonPrimitive()) {
                    String value = cleanText(name.getAsString(), 32);
                    if (!value.isBlank()) return value;
                }
            }
        }
        return email;
    }

    private static String userEmail(JsonObject user) {
        JsonElement email = user == null ? null : user.get("email");
        return email != null && email.isJsonPrimitive()
                ? cleanText(email.getAsString(), 320) : "";
    }

    private static long retryAfter(HttpResponse<?> response) {
        try {
            return Math.max(1, Math.min(3600,
                    Long.parseLong(response.headers().firstValue("Retry-After").orElse("60"))));
        } catch (NumberFormatException exception) {
            return 60;
        }
    }

    private static void complete(Consumer<SignInResult> completion, SignInResult result) {
        if (completion != null) completion.accept(result);
    }

    private static Path applicationDataDirectory() {
        String appData = System.getenv("APPDATA");
        return appData == null || appData.isBlank()
                ? Path.of(System.getProperty("user.home"), ".config")
                : Path.of(appData);
    }

    private static void writeAtomically(Path target, byte[] bytes) throws IOException {
        Path temporary = Files.createTempFile(target.getParent(), "tidal-", ".tmp");
        try {
            securePrivatePermissions(temporary, false);
            Files.write(temporary, bytes);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            securePrivatePermissions(target, false);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static final class SensitiveBody extends ByteArrayOutputStream {
        byte[] copy() {
            return Arrays.copyOf(buf, count);
        }

        void wipe() {
            Arrays.fill(buf, (byte) 0);
            reset();
        }
    }

    private static final class BackendAuthException extends IOException {}

    private static void securePrivatePermissions(Path path, boolean directory)
            throws IOException {
        AclFileAttributeView aclView = Files.getFileAttributeView(
                path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (aclView != null) {
            var owner = Files.getOwner(path, LinkOption.NOFOLLOW_LINKS);
            AclEntry.Builder ownerEntry = AclEntry.newBuilder()
                    .setType(AclEntryType.ALLOW)
                    .setPrincipal(owner)
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class));
            if (directory) {
                ownerEntry.setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT);
            }
            aclView.setAcl(List.of(ownerEntry.build()));
            return;
        }
        PosixFileAttributeView posixView = Files.getFileAttributeView(
                path, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posixView != null) {
            Set<PosixFilePermission> permissions = directory
                    ? EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                            PosixFilePermission.OWNER_EXECUTE)
                    : EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
            posixView.setPermissions(permissions);
            return;
        }
        throw new IOException("Private bridge permissions are not supported");
    }

    @Override
    public void close() {
        closed = true;
        supabaseSession = null;
        refreshToken = null;
        authenticatedName = null;
        authExecutor.shutdownNow();
        sessionChangeListeners.clear();
        sessionChangeListener = null;
        if (watchService != null) {
            try {
                watchService.close();
            } catch (IOException exception) {
                LOGGER.log(System.Logger.Level.WARNING, "Could not close Aqua file watcher", exception);
            }
        }
        if (watcherThread != null) watcherThread.interrupt();
    }
}
