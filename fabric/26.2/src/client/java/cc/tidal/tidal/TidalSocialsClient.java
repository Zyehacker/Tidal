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
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CancellationException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

final class TidalSocialsClient implements AutoCloseable {
    private static final System.Logger LOGGER =
            System.getLogger(TidalSocialsClient.class.getName());
    private static final String BASE_URL = TidalSupabaseClient.projectUrl();
    private static final int PAGE_SIZE = 50;
    private static final int MAX_FRIENDS = 100;
    private static final long REQUEST_TIMEOUT_SECONDS = 12;

    record Profile(UUID id, String username, String displayName, String avatarUrl) {}

    record Friend(Profile profile, String status, String activity, String details) {}

    record FriendRequest(UUID id, Profile profile, String createdAt) {}

    record SocialSnapshot(List<Friend> friends, List<FriendRequest> incoming,
                          List<FriendRequest> outgoing, List<Profile> blocked) {}

    record RequestSnapshot(List<FriendRequest> incoming, List<FriendRequest> outgoing) {}

    record DirectConversation(UUID id, Profile friend, int unreadCount, String lastMessage) {
        DirectConversation(UUID id, Profile friend, int unreadCount) {
            this(id, friend, unreadCount, "");
        }
    }

    record DirectMessage(UUID id, UUID senderId, String body, boolean encrypted,
                         String createdAt) {}

    record Cosmetic(String id, String name, String description, String category,
                    long priceCrystals, boolean featured, String assetUrl,
                    String previewUrl) {}

    static final class BackendException extends RuntimeException {
        private final String code;
        private final int statusCode;
        private final String requestId;

        BackendException(String code, int statusCode) {
            this(code, statusCode, null);
        }

        BackendException(String code, int statusCode, String requestId) {
            super(userMessage(code, statusCode));
            this.code = code;
            this.statusCode = statusCode;
            this.requestId = requestId;
        }

        String code() {
            return code;
        }

        int statusCode() {
            return statusCode;
        }

        String requestId() {
            return requestId;
        }
    }

    private final TidalAquaIntegration aqua;
    private final ThreadPoolExecutor io = newExecutor("Tidal-Socials", 4, 64);
    private final ThreadPoolExecutor httpIo = newExecutor("Tidal-Socials-HTTP", 4, 64);
    private final HttpClient http;
    private final Map<UUID, UUID> conversationIds = new java.util.concurrent.ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile TidalAquaIntegration.SupabaseSession lastSession;
    private volatile long catalogExpiresAtMillis;
    private final Runnable sessionChangeListener = this::sessionChanged;

    TidalSocialsClient(TidalAquaIntegration aqua) {
        this.aqua = aqua;
        http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(6))
                .executor(httpIo)
                .version(HttpClient.Version.HTTP_2)
                .build();
        lastSession = aqua.supabaseSession();
        aqua.addSessionChangeListener(sessionChangeListener);
    }

    private static ThreadPoolExecutor newExecutor(String name, int threads, int queueSize) {
        ThreadFactory factory = task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        };
        return new ThreadPoolExecutor(threads, threads, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueSize), factory,
                new ThreadPoolExecutor.AbortPolicy());
    }

    UUID currentUserId() {
        TidalAquaIntegration.SupabaseSession session = aqua.supabaseSession();
        return session == null ? null : session.userId();
    }

    CompletableFuture<Profile> loadOwnProfile() {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            UUID self = requireUserId(session);
            Profile profile = fetchProfiles(session, Set.of(self)).get(self);
            if (profile == null) throw new BackendException("profile_unavailable", 404);
            return profile;
        });
    }

    CompletableFuture<List<Friend>> loadFriends() {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            UUID self = requireUserId(session);
            List<JsonObject> friendships = new ArrayList<>();
            friendships.addAll(getRows(session, "friendships",
                    "select=user_id,friend_id&user_id=eq." + self + "&limit=" + MAX_FRIENDS));
            friendships.addAll(getRows(session, "friendships",
                    "select=user_id,friend_id&friend_id=eq." + self + "&limit=" + MAX_FRIENDS));
            Set<UUID> friendIds = new java.util.LinkedHashSet<>();
            for (JsonObject row : friendships) {
                UUID user = uuid(row, "user_id");
                UUID friend = uuid(row, "friend_id");
                if (self.equals(user) && friend != null && !self.equals(friend)) {
                    friendIds.add(friend);
                } else if (self.equals(friend) && user != null && !self.equals(user)) {
                    friendIds.add(user);
                }
            }
            Map<UUID, Profile> profiles = fetchProfiles(session, friendIds);
            List<Friend> friends = new ArrayList<>();
            for (UUID id : friendIds) {
                Profile profile = profiles.get(id);
                if (profile != null) friends.add(new Friend(profile, "unknown", "", ""));
            }
            friends.sort(Comparator.comparing((Friend friend) -> friend.profile().username(),
                    String.CASE_INSENSITIVE_ORDER).thenComparing(friend -> friend.profile().id()));
            return List.copyOf(friends);
        });
    }

    CompletableFuture<RequestSnapshot> loadFriendRequests() {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            UUID self = requireUserId(session);
            List<JsonObject> incomingRows = getRows(session, "friend_requests",
                    "select=id,sender_id,receiver_id,created_at&status=eq.pending&receiver_id=eq."
                            + self + "&order=created_at.desc&limit=" + MAX_FRIENDS);
            List<JsonObject> outgoingRows = getRows(session, "friend_requests",
                    "select=id,sender_id,receiver_id,created_at&status=eq.pending&sender_id=eq."
                            + self + "&order=created_at.desc&limit=" + MAX_FRIENDS);
            Set<UUID> relatedIds = new java.util.LinkedHashSet<>();
            incomingRows.stream().map(row -> uuid(row, "sender_id"))
                    .filter(java.util.Objects::nonNull).forEach(relatedIds::add);
            outgoingRows.stream().map(row -> uuid(row, "receiver_id"))
                    .filter(java.util.Objects::nonNull).forEach(relatedIds::add);
            Map<UUID, Profile> profiles = fetchProfiles(session, relatedIds);
            return new RequestSnapshot(mapRequests(incomingRows, "sender_id", profiles),
                    mapRequests(outgoingRows, "receiver_id", profiles));
        });
    }

    CompletableFuture<List<Profile>> loadBlockedUsers() {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            Set<UUID> blockedIds = fetchBlockedIds(session);
            Map<UUID, Profile> profiles = fetchProfiles(session, blockedIds);
            return blockedIds.stream().map(profiles::get)
                    .filter(java.util.Objects::nonNull)
                    .sorted(Comparator.comparing(Profile::username,
                            String.CASE_INSENSITIVE_ORDER))
                    .toList();
        });
    }

    CompletableFuture<List<Friend>> loadFriendPresence(List<Friend> friends) {
        List<Friend> input = List.copyOf(friends);
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            Set<UUID> friendIds = input.stream().map(friend -> friend.profile().id())
                    .collect(java.util.stream.Collectors.toCollection(
                            java.util.LinkedHashSet::new));
            if (friendIds.isEmpty()) return input;
            Map<UUID, JsonObject> settings = fetchRowsById(session, "account_settings",
                    "user_id", friendIds,
                    "user_id,show_online_status");
            String friendUserIds = String.join(",", friendIds.stream()
                    .map(UUID::toString).toList());
            List<JsonObject> links = getRows(session, "minecraft_links",
                    "select=user_id,minecraft_uuid&user_id=in.(" + friendUserIds
                            + ")&limit=" + MAX_FRIENDS);
            Map<UUID, UUID> minecraftByUser = new HashMap<>();
            JsonArray minecraftIds = new JsonArray();
            for (JsonObject link : links) {
                UUID userId = uuid(link, "user_id");
                UUID minecraftId = uuid(link, "minecraft_uuid");
                if (userId == null || minecraftId == null) continue;
                minecraftByUser.put(userId, minecraftId);
                minecraftIds.add(minecraftId.toString());
            }
            Set<UUID> onlineMinecraftIds = new HashSet<>();
            if (!minecraftIds.isEmpty()) {
                JsonObject lookup = new JsonObject();
                lookup.addProperty("action", "lookup");
                lookup.add("minecraft_uuids", minecraftIds);
                JsonElement presenceResponse = requestJson(session, "POST",
                        BASE_URL + "/functions/v1/tidal-presence", lookup);
                if (!presenceResponse.isJsonObject()
                        || !presenceResponse.getAsJsonObject().has("players")
                        || !presenceResponse.getAsJsonObject().get("players").isJsonArray()) {
                    throw new BackendException("invalid_response", 502);
                }
                for (JsonElement entry : presenceResponse.getAsJsonObject()
                        .getAsJsonArray("players")) {
                    if (!entry.isJsonObject()) continue;
                    UUID minecraftId = uuid(entry.getAsJsonObject(), "minecraft_uuid");
                    if (minecraftId != null) onlineMinecraftIds.add(minecraftId);
                }
            }
            List<Friend> enrichedFriends = new ArrayList<>();
            for (Friend friend : input) {
                UUID id = friend.profile().id();
                JsonObject privacy = settings.get(id);
                boolean showOnline = bool(privacy, "show_online_status", true);
                UUID minecraftId = minecraftByUser.get(id);
                String status = !showOnline ? "hidden" : minecraftId == null ? "unknown"
                        : onlineMinecraftIds.contains(minecraftId) ? "online" : "offline";
                enrichedFriends.add(new Friend(friend.profile(), status, "", ""));
            }
            enrichedFriends.sort(Comparator.comparingInt(friend ->
                    friend.status().equals("offline") ? 1 : 0));
            return List.copyOf(enrichedFriends);
        });
    }

    CompletableFuture<List<DirectConversation>> loadConversations(List<Friend> friends) {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            List<DirectConversation> conversations = new ArrayList<>();
            for (Friend friend : friends.stream().limit(MAX_FRIENDS).toList()) {
                UUID friendId = friend.profile().id();
                UUID conversationId = conversationIds.get(friendId);
                if (conversationId == null) continue;
                int unread = unreadCount(session, conversationId);
                String preview = latestMessagePreview(session, conversationId);
                conversations.add(new DirectConversation(conversationId,
                        friend.profile(), unread, preview));
            }
            conversations.sort(Comparator.comparingInt(DirectConversation::unreadCount)
                    .reversed().thenComparing(conversation ->
                            conversation.friend().username(),
                            String.CASE_INSENSITIVE_ORDER));
            return List.copyOf(conversations);
        });
    }

    private String latestMessagePreview(TidalAquaIntegration.SupabaseSession session,
                                        UUID conversationId)
            throws IOException, InterruptedException {
        String query = "select=body,enc_version&conversation_id=eq." + conversationId
                + "&order=created_at.desc&limit=1";
        List<JsonObject> rows = getRows(session, "direct_messages", query);
        if (rows.isEmpty()) return "";
        JsonObject row = rows.getFirst();
        return integer(row, "enc_version", 0) == 0
                ? text(row, "body", "") : "Encrypted message";
    }

    CompletableFuture<List<DirectMessage>> loadMessages(UUID conversationId, String before) {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            String query = "select=id,sender_id,body,enc_version,created_at"
                    + "&conversation_id=eq." + conversationId
                    + (before == null || before.isBlank() ? ""
                            : "&created_at=lt." + enc(before))
                    + "&order=created_at.desc&limit=" + PAGE_SIZE;
            List<JsonObject> rows = getRows(session, "direct_messages", query);
            List<DirectMessage> messages = new ArrayList<>(rows.size());
            for (JsonObject row : rows) {
                UUID id = uuid(row, "id");
                UUID sender = uuid(row, "sender_id");
                String body = text(row, "body", "");
                int version = integer(row, "enc_version", 0);
                if (id == null || sender == null) continue;
                messages.add(new DirectMessage(id, sender, body, version != 0,
                        text(row, "created_at", "")));
            }
            messages.sort(Comparator.comparing(DirectMessage::createdAt));
            return List.copyOf(messages);
        });
    }

    CompletableFuture<UUID> openConversation(UUID friendId) {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            UUID id = conversationId(rpc(session, "get_or_create_direct_conversation",
                    object("p_friend_id", friendId.toString())));
            conversationIds.put(friendId, id);
            return id;
        });
    }

    CompletableFuture<Void> markRead(UUID conversationId) {
        return async(() -> {
            rpc(requireSession(), "mark_direct_messages_read",
                    object("p_conversation_id", conversationId.toString()));
            return null;
        });
    }

    CompletableFuture<Void> sendMessage(UUID conversationId, String body) {
        String message = body == null ? "" : body.strip();
        if (message.isEmpty()) return CompletableFuture.failedFuture(
                new IllegalArgumentException("Write a message before sending."));
        if (message.codePointCount(0, message.length()) > 2000) return CompletableFuture.failedFuture(
                new IllegalArgumentException("Messages are limited to 2000 characters."));
        return async(() -> {
            rpc(requireSession(), "send_direct_message", object(
                    "p_conversation_id", conversationId.toString(), "p_body", message));
            return null;
        });
    }

    CompletableFuture<Void> sendFriendRequest(String exactUsername) {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            String username = exactUsername == null ? "" : exactUsername.strip();
            if (username.isEmpty() || username.length() > 64) {
                throw new IllegalArgumentException("Enter an exact username.");
            }
            List<JsonObject> rows = getRows(session, "profiles",
                    "select=id,username&username=eq." + enc(username) + "&limit=2");
            if (rows.isEmpty()) throw new BackendException("user_not_found", 404);
            if (rows.size() != 1) throw new BackendException("username_not_unique", 409);
            UUID receiver = uuid(rows.get(0), "id");
            if (receiver == null) throw new BackendException("invalid_profile", 502);
            rpc(session, "send_friend_request", object("p_receiver_id", receiver.toString()));
            return null;
        });
    }

    CompletableFuture<Void> respondFriendRequest(UUID requestId, boolean accept) {
        return async(() -> {
            rpc(requireSession(), "respond_friend_request", object(
                    "request_id", requestId.toString(),
                    "next_status", accept ? "accepted" : "declined"));
            return null;
        });
    }

    CompletableFuture<Void> cancelFriendRequest(UUID requestId) {
        return async(() -> {
            rpc(requireSession(), "respond_friend_request", object(
                    "request_id", requestId.toString(), "next_status", "cancelled"));
            return null;
        });
    }

    CompletableFuture<Void> removeFriend(UUID friendId) {
        return async(() -> {
            rpc(requireSession(), "remove_friend", object("p_friend_id", friendId.toString()));
            conversationIds.remove(friendId);
            return null;
        });
    }

    CompletableFuture<Void> blockUser(UUID userId) {
        return async(() -> {
            rpc(requireSession(), "block_social_user", object("p_user_id", userId.toString()));
            conversationIds.remove(userId);
            return null;
        });
    }

    CompletableFuture<Void> unblockUser(UUID userId) {
        return async(() -> {
            rpc(requireSession(), "unblock_social_user", object("p_user_id", userId.toString()));
            return null;
        });
    }

    CompletableFuture<List<Cosmetic>> loadCapeCatalogue() {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            JsonElement catalogResponse = requestJson(session, "POST",
                    BASE_URL + "/functions/v1/marketplace-catalog", new JsonObject());
            if (!catalogResponse.isJsonObject()) {
                throw new BackendException("catalog_unavailable", 502);
            }
            JsonObject catalog = catalogResponse.getAsJsonObject();
            JsonElement itemElement = catalog.get("items");
            if (itemElement == null || !itemElement.isJsonArray()) {
                throw new BackendException("catalog_unavailable", 502);
            }
            List<Cosmetic> capes = new ArrayList<>();
            for (JsonElement element : itemElement.getAsJsonArray()) {
                if (!element.isJsonObject()) continue;
                JsonObject item = element.getAsJsonObject();
                if (!"cape".equals(text(item, "category", ""))) continue;
                String id = text(item, "id", "");
                String name = text(item, "name", "");
                if (id.isBlank() || name.isBlank()) continue;
                capes.add(new Cosmetic(id, name, text(item, "description", ""),
                        "cape", Math.max(0, number(item, "price_crystals", 0)),
                        bool(item, "featured", false), text(item, "asset_url", ""),
                        text(item, "preview_url", "")));
            }
            capes.sort(Comparator.comparing(Cosmetic::featured).reversed()
                    .thenComparing(Cosmetic::name, String.CASE_INSENSITIVE_ORDER));
            long expiresIn = Math.max(60, Math.min(3600,
                    number(catalog, "expires_in", 3600)));
            catalogExpiresAtMillis = System.currentTimeMillis() + expiresIn * 1000L;
            return List.copyOf(capes);
        });
    }

    CompletableFuture<Set<String>> loadOwnedCapeIds() {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            UUID self = requireUserId(session);
            List<JsonObject> purchases = getRows(session, "marketplace_purchases",
                    "select=item_id&user_id=eq." + self
                            + "&status=eq.completed&limit=1000");
            Set<String> owned = new HashSet<>();
            for (JsonObject purchase : purchases) {
                String itemId = text(purchase, "item_id", "");
                if (!itemId.isBlank()) owned.add(itemId);
            }
            return Set.copyOf(owned);
        });
    }

    CompletableFuture<String> loadEquippedCapeId() {
        return async(() -> {
            TidalAquaIntegration.SupabaseSession session = requireSession();
            UUID self = requireUserId(session);
            List<JsonObject> equipped = getRows(session, "marketplace_equipped",
                    "select=item_id,category&user_id=eq." + self + "&category=eq.cape&limit=1");
            return equipped.isEmpty() ? "" : text(equipped.get(0), "item_id", "");
        });
    }

    boolean catalogExpired() {
        return catalogExpiresAtMillis > 0
                && System.currentTimeMillis() >= catalogExpiresAtMillis;
    }

    CompletableFuture<Void> equipCosmetic(String itemId) {
        return async(() -> {
            rpc(requireSession(), "equip_marketplace_item",
                    object("p_item_id", itemId));
            return null;
        });
    }

    CompletableFuture<Void> unequipCape() {
        return async(() -> {
            rpc(requireSession(), "unequip_marketplace_category",
                    object("p_category", "cape"));
            return null;
        });
    }

    CompletableFuture<byte[]> downloadImageAsset(String url) {
        return async(() -> {
            URI uri;
            try {
                uri = URI.create(url);
            } catch (IllegalArgumentException exception) {
                throw new BackendException("invalid_asset_url", 502);
            }
            String projectHost = URI.create(BASE_URL).getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !projectHost.equalsIgnoreCase(uri.getHost())) {
                throw new BackendException("invalid_asset_url", 502);
            }
            long startedNanos = System.nanoTime();
            String resource = uri.getPath();
            LOGGER.log(System.Logger.Level.DEBUG,
                    "Social image request started: GET {0}", resource);
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(15))
                    .header("Accept", "image/png,image/jpeg,image/gif,image/webp")
                    .GET().build();
            HttpResponse<InputStream> response = http.send(request,
                    HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                try (InputStream ignored = response.body()) {
                    LOGGER.log(System.Logger.Level.WARNING,
                            "Social image request failed: status={0}, durationMs={1}",
                            response.statusCode(), elapsedMillis(startedNanos));
                    throw new BackendException("preview_unavailable", response.statusCode());
                }
            }
            byte[] data;
            try (InputStream body = response.body()) {
                data = body.readNBytes(8 * 1024 * 1024 + 1);
            }
            if (data.length == 0 || data.length > 8 * 1024 * 1024) {
                throw new BackendException("preview_unavailable", response.statusCode());
            }
            LOGGER.log(System.Logger.Level.DEBUG,
                    "Social image request completed: status={0}, durationMs={1}, bytes={2}",
                    response.statusCode(), elapsedMillis(startedNanos), data.length);
            return data;
        });
    }

    private List<FriendRequest> mapRequests(List<JsonObject> rows, String targetField,
                                            Map<UUID, Profile> profiles) {
        List<FriendRequest> result = new ArrayList<>();
        for (JsonObject row : rows) {
            UUID id = uuid(row, "id");
            UUID target = uuid(row, targetField);
            Profile profile = target == null ? null : profiles.get(target);
            if (id != null && profile != null) {
                result.add(new FriendRequest(id, profile, text(row, "created_at", "")));
            }
        }
        return List.copyOf(result);
    }

    private Map<UUID, Profile> fetchProfiles(TidalAquaIntegration.SupabaseSession session,
                                             Set<UUID> ids) throws IOException,
            InterruptedException {
        if (ids.isEmpty()) return Map.of();
        Map<UUID, Profile> profiles = new HashMap<>();
        List<UUID> batch = ids.stream().limit(500).toList();
        for (int offset = 0; offset < batch.size(); offset += 100) {
            List<UUID> chunk = batch.subList(offset, Math.min(batch.size(), offset + 100));
            String joined = String.join(",", chunk.stream().map(UUID::toString).toList());
            List<JsonObject> rows = getRows(session, "profiles",
                    "select=id,username,display_name,avatar_url&id=in.(" + joined + ")&limit=100");
            for (JsonObject row : rows) {
                UUID id = uuid(row, "id");
                String username = text(row, "username", "");
                if (id == null || username.isBlank()) continue;
                profiles.put(id, new Profile(id, username,
                        text(row, "display_name", ""), text(row, "avatar_url", "")));
            }
        }
        return profiles;
    }

    private Map<UUID, JsonObject> fetchRowsById(TidalAquaIntegration.SupabaseSession session,
                                                String table, String column, Set<UUID> ids,
                                                String fields) throws IOException,
            InterruptedException {
        if (ids.isEmpty()) return Map.of();
        Map<UUID, JsonObject> result = new HashMap<>();
        List<UUID> batch = ids.stream().limit(500).toList();
        for (int offset = 0; offset < batch.size(); offset += 100) {
            List<UUID> chunk = batch.subList(offset, Math.min(batch.size(), offset + 100));
            String joined = String.join(",", chunk.stream().map(UUID::toString).toList());
            for (JsonObject row : getRows(session, table, "select=" + fields + "&" + column
                    + "=in.(" + joined + ")&limit=100")) {
                UUID id = uuid(row, column);
                if (id != null) result.put(id, row);
            }
        }
        return result;
    }

    private Set<UUID> fetchBlockedIds(TidalAquaIntegration.SupabaseSession session)
            throws IOException, InterruptedException {
        JsonElement response = rpc(session, "get_social_blocks", new JsonObject());
        if (!response.isJsonArray()) throw new BackendException("invalid_response", 502);
        Set<UUID> result = new HashSet<>();
        for (JsonElement element : response.getAsJsonArray()) {
            UUID id = element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
                    ? parseUuid(element.getAsString())
                    : element.isJsonObject() ? firstUuid(element.getAsJsonObject(),
                    "user_id", "blocked_id", "blocked_user_id")
                    : null;
            if (id == null) throw new BackendException("invalid_response", 502);
            result.add(id);
        }
        return result;
    }

    private int unreadCount(TidalAquaIntegration.SupabaseSession session, UUID conversationId)
            throws IOException, InterruptedException {
        JsonElement value = rpc(session, "get_direct_unread_count",
                object("p_conversation_id", conversationId.toString()));
        if (value.isJsonArray() && !value.getAsJsonArray().isEmpty()) {
            value = value.getAsJsonArray().get(0);
        }
        if (value.isJsonObject()) {
            value = value.getAsJsonObject().get("get_direct_unread_count");
        }
        try {
            if (value != null && value.isJsonPrimitive()
                    && value.getAsJsonPrimitive().isNumber()) {
                return Math.max(0, value.getAsInt());
            }
        } catch (RuntimeException ignored) {
            throw new BackendException("invalid_response", 502);
        }
        throw new BackendException("invalid_response", 502);
    }

    private JsonElement rpc(TidalAquaIntegration.SupabaseSession session, String name,
                            JsonObject body) throws IOException, InterruptedException {
        return requestJson(session, "POST", BASE_URL + "/rest/v1/rpc/" + name, body);
    }

    private List<JsonObject> getRows(TidalAquaIntegration.SupabaseSession session, String table,
                                     String query) throws IOException, InterruptedException {
        JsonElement value = requestJson(session, "GET", BASE_URL + "/rest/v1/" + table
                + "?" + query, null);
        if (!value.isJsonArray()) throw new BackendException("invalid_response", 502);
        List<JsonObject> result = new ArrayList<>();
        for (JsonElement row : value.getAsJsonArray()) {
            if (row.isJsonObject()) result.add(row.getAsJsonObject());
        }
        return result;
    }

    private JsonElement requestJson(TidalAquaIntegration.SupabaseSession session, String method,
                                    String url, JsonObject body)
            throws IOException, InterruptedException {
        long startedNanos = System.nanoTime();
        String resource = requestResource(url);
        LOGGER.log(System.Logger.Level.DEBUG,
                "Supabase request started: {0} {1}", method, resource);
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(REQUEST_TIMEOUT_SECONDS))
                    .header("apikey", TidalSupabaseClient.publishableKey())
                    .header("Authorization", "Bearer " + session.accessToken())
                    .header("Accept", "application/json");
            if (body != null) {
                builder.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(
                                body.toString(), StandardCharsets.UTF_8));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            HttpResponse<String> response = http.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            String responseBody = response.body() == null ? "" : response.body();
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String code = errorCode(responseBody, response.statusCode());
                String requestId = response.headers().firstValue("x-request-id").orElse(null);
                LOGGER.log(System.Logger.Level.WARNING,
                        "Supabase request failed: {0} {1}, status={2}, code={3}, requestId={4}, durationMs={5}",
                        method, resource, response.statusCode(), code, requestId,
                        elapsedMillis(startedNanos));
                throw new BackendException(code, response.statusCode(), requestId);
            }
            if (responseBody.isBlank()) {
                LOGGER.log(System.Logger.Level.DEBUG,
                        "Supabase request completed: {0} {1}, status={2}, durationMs={3}",
                        method, resource, response.statusCode(), elapsedMillis(startedNanos));
                return new JsonObject();
            }
            try {
                JsonElement parsed = JsonParser.parseString(responseBody);
                LOGGER.log(System.Logger.Level.DEBUG,
                        "Supabase request completed: {0} {1}, status={2}, durationMs={3}",
                        method, resource, response.statusCode(), elapsedMillis(startedNanos));
                return parsed;
            } catch (RuntimeException exception) {
                LOGGER.log(System.Logger.Level.WARNING,
                        "Supabase response was invalid: {0} {1}, status={2}, durationMs={3}",
                        method, resource, response.statusCode(), elapsedMillis(startedNanos));
                throw new BackendException("invalid_response", 502);
            }
        } catch (HttpTimeoutException exception) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "Supabase request timed out: {0} {1}, durationMs={2}",
                    method, resource, elapsedMillis(startedNanos));
            throw new BackendException("request_timeout", 504);
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "Supabase network request failed: {0} {1}, durationMs={2}",
                    method, resource, elapsedMillis(startedNanos));
            throw exception;
        } catch (InterruptedException exception) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "Supabase request interrupted: {0} {1}, durationMs={2}",
                    method, resource, elapsedMillis(startedNanos));
            throw exception;
        }
    }

    private <T> CompletableFuture<T> async(CheckedSupplier<T> action) {
        if (closed.get()) return CompletableFuture.failedFuture(
                new BackendException("service_closed", 503));
        try {
            CompletableFuture<T> future = CompletableFuture.supplyAsync(() -> {
                try {
                    return action.get();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new BackendException("request_interrupted", 503);
                } catch (IOException exception) {
                    throw new BackendException("network_unavailable", 503);
                }
            }, io);
            future.whenComplete((unused, failure) -> {
                if (failure != null) {
                    Throwable cause = rootCause(failure);
                    if (cause instanceof CancellationException) return;
                    String code = cause instanceof BackendException backend
                            ? backend.code() : cause.getClass().getSimpleName();
                    LOGGER.log(System.Logger.Level.WARNING,
                            "Supabase operation failed: code={0}", code);
                }
            });
            return future;
        } catch (RejectedExecutionException exception) {
            return CompletableFuture.failedFuture(
                    new BackendException("service_busy", 503));
        }
    }

    private static String requestResource(String url) {
        try {
            return URI.create(url).getPath();
        } catch (IllegalArgumentException exception) {
            return "invalid-url";
        }
    }

    private static long elapsedMillis(long startedNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }

    private TidalAquaIntegration.SupabaseSession requireSession() {
        TidalAquaIntegration.SupabaseSession session = aqua.supabaseSession();
        if (session == null) {
            LOGGER.log(System.Logger.Level.WARNING,
                    "Supabase request requires an active Aqua session");
            aqua.requestSupabaseSessionRefresh();
            throw new BackendException("auth_required", 401);
        }
        return session;
    }

    private static UUID requireUserId(TidalAquaIntegration.SupabaseSession session) {
        if (session.userId() == null) throw new BackendException("auth_required", 401);
        return session.userId();
    }

    private void sessionChanged() {
        TidalAquaIntegration.SupabaseSession previous = lastSession;
        TidalAquaIntegration.SupabaseSession current = aqua.supabaseSession();
        lastSession = current;
        conversationIds.clear();
        catalogExpiresAtMillis = 0;
        if (current == null && previous != null && !closed.get()) {
            try {
                io.execute(() -> {
                    try {
                        rpc(previous, "set_social_presence",
                                object("p_status", "offline", "p_activity", "", "p_details", ""));
                    } catch (IOException | InterruptedException ignored) {
                        if (Thread.currentThread().isInterrupted()) {
                            Thread.currentThread().interrupt();
                        }
                    }
                });
            } catch (RejectedExecutionException ignored) {
                // Session changes during shutdown do not interrupt sign-out.
            }
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        aqua.removeSessionChangeListener(sessionChangeListener);
        conversationIds.clear();
        TidalAquaIntegration.SupabaseSession session = aqua.supabaseSession();
        if (session != null) {
            try {
                CompletableFuture.runAsync(() -> {
                    try {
                        rpc(session, "set_social_presence",
                                object("p_status", "offline", "p_activity", "", "p_details", ""));
                    } catch (IOException | InterruptedException ignored) {
                        if (Thread.currentThread().isInterrupted()) {
                            Thread.currentThread().interrupt();
                        }
                    }
                }, io).whenComplete((unused, failure) -> io.shutdown());
            } catch (RejectedExecutionException ignored) {
                io.shutdown();
            }
        } else {
            io.shutdownNow();
        }
        try {
            if (!io.awaitTermination(2, TimeUnit.SECONDS)) io.shutdownNow();
            httpIo.shutdown();
            if (!httpIo.awaitTermination(2, TimeUnit.SECONDS)) httpIo.shutdownNow();
        } catch (InterruptedException exception) {
            io.shutdownNow();
            httpIo.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static UUID conversationId(JsonElement value) {
        JsonElement candidate = value;
        if (value != null && value.isJsonArray() && !value.getAsJsonArray().isEmpty()) {
            candidate = value.getAsJsonArray().get(0);
        }
        if (value != null && value.isJsonObject()) {
            JsonObject object = value.getAsJsonObject();
            candidate = object.get("get_or_create_direct_conversation");
            if (candidate == null) candidate = object.get("id");
        }
        UUID id = candidate != null && candidate.isJsonPrimitive()
                ? parseUuid(candidate.getAsString()) : null;
        if (id == null) throw new BackendException("invalid_conversation", 502);
        return id;
    }

    private static String errorCode(String body, int status) {
        try {
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            for (String key : List.of("code", "error", "message")) {
                JsonElement value = json.get(key);
                if (value != null && value.isJsonPrimitive()) {
                    String text = value.getAsString().toLowerCase(java.util.Locale.ROOT);
                    if (text.contains("friend_request_disabled")
                            || text.contains("requests_disabled")) return "friend_requests_disabled";
                    if (text.contains("blocked")) return "blocked";
                    if (text.contains("already_friends") || text.contains("already friends")) {
                        return "already_friends";
                    }
                    if (text.contains("rate")) return "rate_limited";
                    if (text.contains("not_found") || text.contains("not found")) {
                        return "user_not_found";
                    }
                    if (text.contains("not_friends")) return "not_friends";
                    if (text.contains("content")) return "content_rejected";
                }
            }
        } catch (RuntimeException ignored) {
            // Return the status-based message below when the service response is not JSON.
        }
        return switch (status) {
            case 401 -> "auth_required";
            case 403 -> "permission_denied";
            case 404 -> "endpoint_not_found";
            case 409 -> "already_friends";
            case 429 -> "rate_limited";
            default -> "service_unavailable";
        };
    }

    static String userMessage(String code, int status) {
        return switch (code) {
            case "auth_required" -> "Sign in to your Aqua account to use this feature.";
            case "permission_denied" -> "Supabase denied access to this data.";
            case "request_timeout" -> "The request to Aqua services timed out. Retry in a moment.";
            case "endpoint_not_found" -> "The requested Aqua service endpoint is unavailable.";
            case "profile_unavailable" -> "The authenticated Aqua profile could not be loaded.";
            case "user_not_found" -> "No user was found with that exact username.";
            case "username_not_unique" -> "That username does not identify one account.";
            case "friend_requests_disabled" -> "This user is not accepting friend requests.";
            case "already_friends" -> "You are already friends with this user.";
            case "blocked" -> "This action is blocked by a user's privacy settings.";
            case "not_friends" -> "You can message friends only.";
            case "content_rejected" -> "The message was rejected by the content filter.";
            case "rate_limited" -> "Too many requests. Wait a moment and try again.";
            case "invalid_conversation" -> "The conversation could not be opened.";
            case "invalid_response", "catalog_unavailable" ->
                    "Aqua returned an invalid response. Try again later.";
            case "ownership_unavailable" -> "Owned cape records could not be retrieved.";
            case "equipment_unavailable" -> "Equipped cape state could not be retrieved.";
            case "invalid_asset_url", "preview_unavailable" ->
                    "This cape preview is temporarily unavailable.";
            case "network_unavailable", "service_unavailable", "request_interrupted",
                    "service_busy", "service_closed" ->
                    "Aqua services are unavailable right now. Check your connection and retry.";
            default -> status == 401 || status == 403
                    ? "Your Aqua session expired. Sign in again."
                    : "This action could not be completed. Try again.";
        };
    }

    private static JsonObject object(String... values) {
        JsonObject result = new JsonObject();
        for (int i = 0; i + 1 < values.length; i += 2) {
            result.addProperty(values[i], values[i + 1]);
        }
        return result;
    }

    private static UUID uuid(JsonObject object, String key) {
        return object == null || !object.has(key) || object.get(key).isJsonNull()
                ? null : parseUuid(object.get(key).getAsString());
    }

    private static UUID firstUuid(JsonObject object, String... keys) {
        for (String key : keys) {
            UUID value = uuid(object, key);
            if (value != null) return value;
        }
        return null;
    }

    private static UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException | NullPointerException exception) {
            return null;
        }
    }

    private static String text(JsonObject object, String key, String fallback) {
        if (object == null) return fallback;
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive()
                && value.getAsJsonPrimitive().isString()
                ? boundedText(value.getAsString(), 2048) : fallback;
    }

    private static String boundedText(String value, int maxLength) {
        if (value == null) return "";
        StringBuilder safe = new StringBuilder(Math.min(maxLength, value.length()));
        for (int i = 0; i < value.length() && safe.length() < maxLength; i++) {
            char character = value.charAt(i);
            if (!Character.isISOControl(character) || character == '\n') safe.append(character);
        }
        return safe.toString().strip();
    }

    private static boolean bool(JsonObject object, String key, boolean fallback) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) return fallback;
        JsonElement value = object.get(key);
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                ? value.getAsBoolean() : fallback;
    }

    private static int integer(JsonObject object, String key, int fallback) {
        try {
            return object != null && object.has(key) ? object.get(key).getAsInt() : fallback;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private static long number(JsonObject object, String key, long fallback) {
        try {
            return object != null && object.has(key) ? object.get(key).getAsLong() : fallback;
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    @FunctionalInterface
    private interface CheckedSupplier<T> {
        T get() throws IOException, InterruptedException;
    }
}
