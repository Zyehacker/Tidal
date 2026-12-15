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
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class LyricsService {
    private static final URI API = URI.create("https://lrclib.net/api/get");
    private static final URI SEARCH = URI.create("https://lrclib.net/api/search");
    private static final String USER_AGENT =
            "Tidal/1.0 (https://github.com/Zyehacker/Tidal)";
    private static final int MAX_RESPONSE_BYTES = 262_144;
    private static final long REQUEST_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(1);
    private static final long CACHE_TTL_MILLIS = TimeUnit.DAYS.toMillis(30);
    private static final int CACHE_MAX_ENTRIES = 200;
    private static final long CACHE_MAX_BYTES = 20L * 1024 * 1024;
    private static final Object RATE_LOCK = new Object();
    private static long nextRequestNanos;
    private static final ExecutorService IO = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "Tidal-Lyrics");
        thread.setDaemon(true);
        return thread;
    });
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .executor(IO)
            .version(HttpClient.Version.HTTP_2)
            .build();

    private final Path cacheDirectory;
    private final ConcurrentHashMap<String, CompletableFuture<SyncedLyrics>> requests =
            new ConcurrentHashMap<>();

    public LyricsService(Path configDirectory) {
        cacheDirectory = configDirectory.resolve("tidal").resolve("lyrics");
    }

    public CompletableFuture<SyncedLyrics> load(NowPlayingTrack track) {
        if (track == null || track.title().isBlank() || track.artist().isBlank()) {
            return CompletableFuture.completedFuture(SyncedLyrics.EMPTY);
        }
        String key = cacheKey(track);
        return requests.computeIfAbsent(key, ignored -> CompletableFuture
                .supplyAsync(() -> readCache(key), IO)
                .thenCompose(cached -> cached.isEmpty()
                        ? CompletableFuture.supplyAsync(() -> fetch(track, key), IO)
                        : CompletableFuture.completedFuture(cached))
                .exceptionally(failure -> SyncedLyrics.EMPTY)
                .whenComplete((result, failure) -> requests.remove(key)));
    }

    /** Blocking fetch with one retry; always runs on the IO executor. */
    private SyncedLyrics fetch(NowPlayingTrack track, String key) {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(500L * attempt);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return SyncedLyrics.EMPTY;
                }
            }
            try {
                String synced = requestSynced(track);
                if (synced == null) return SyncedLyrics.EMPTY;
                SyncedLyrics lyrics = SyncedLyrics.parse(synced);
                if (!lyrics.isEmpty()) writeCache(key, synced);
                return lyrics;
            } catch (IOException | RuntimeException exception) {
                // Retry once with backoff.
            }
        }
        return SyncedLyrics.EMPTY;
    }

    /** Returns the synced lyrics text, or null when the track has no entry. */
    private String requestSynced(NowPlayingTrack track) throws IOException {
        StringBuilder query = new StringBuilder("track_name=")
                .append(encode(track.title()))
                .append("&artist_name=").append(encode(track.artist()));
        if (!track.album().isBlank()) {
            query.append("&album_name=").append(encode(track.album()));
        }
        long durationSeconds = Math.round(track.durationMs() / 1000.0);
        if (durationSeconds >= 1 && durationSeconds <= 3600) {
            query.append("&duration=").append(durationSeconds);
        }
        HttpResponse<byte[]> response = send(URI.create(API + "?" + query));
        if (response.statusCode() == 200) {
            JsonElement parsed = parseJson(response);
            return parsed != null && parsed.isJsonObject()
                    ? syncedText(parsed.getAsJsonObject()) : "";
        }
        if (response.statusCode() != 404) {
            throw new IOException("LRCLIB get failed: " + response.statusCode());
        }
        String searchQuery = "track_name=" + encode(track.title())
                + "&artist_name=" + encode(track.artist());
        HttpResponse<byte[]> search = send(URI.create(SEARCH + "?" + searchQuery));
        if (search.statusCode() != 200) {
            throw new IOException("LRCLIB search failed: " + search.statusCode());
        }
        JsonElement parsed = parseJson(search);
        if (parsed == null || !parsed.isJsonArray()) return null;
        JsonArray results = parsed.getAsJsonArray();
        double expected = track.durationMs() / 1000.0;
        for (JsonElement element : results) {
            if (!element.isJsonObject()) continue;
            JsonObject record = element.getAsJsonObject();
            JsonElement duration = record.get("duration");
            if (track.durationMs() > 0 && duration != null && duration.isJsonPrimitive()
                    && Math.abs(duration.getAsDouble() - expected) > 3.0) {
                continue;
            }
            String synced = syncedText(record);
            if (!synced.isBlank()) return synced;
        }
        return null;
    }

    private static String syncedText(JsonObject record) {
        JsonElement synced = record.get("syncedLyrics");
        if (synced == null || synced.isJsonNull() || !synced.isJsonPrimitive()
                || !synced.getAsJsonPrimitive().isString()) {
            return "";
        }
        return synced.getAsString();
    }

    private static JsonElement parseJson(HttpResponse<byte[]> response) {
        if (response.body().length > MAX_RESPONSE_BYTES) return null;
        try {
            return JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8));
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static HttpResponse<byte[]> send(URI uri) throws IOException {
        throttle();
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(5))
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
        try {
            return HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while fetching lyrics", exception);
        }
    }

    /** At most one LRCLIB request per second across both worker threads. */
    private static void throttle() {
        synchronized (RATE_LOCK) {
            long wait = nextRequestNanos - System.nanoTime();
            if (wait > 0) {
                try {
                    TimeUnit.NANOSECONDS.sleep(wait);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            nextRequestNanos = System.nanoTime() + REQUEST_INTERVAL_NANOS;
        }
    }

    private SyncedLyrics readCache(String key) {
        Path file = cacheDirectory.resolve(key + ".lrc");
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_RESPONSE_BYTES) {
                return SyncedLyrics.EMPTY;
            }
            if (System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis()
                    > CACHE_TTL_MILLIS) {
                Files.deleteIfExists(file);
                return SyncedLyrics.EMPTY;
            }
            return SyncedLyrics.parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException exception) {
            return SyncedLyrics.EMPTY;
        }
    }

    private void writeCache(String key, String lyrics) {
        Path target = cacheDirectory.resolve(key + ".lrc");
        Path temporary = cacheDirectory.resolve(key + ".tmp");
        try {
            Files.createDirectories(cacheDirectory);
            Files.writeString(temporary, lyrics, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            pruneCache();
        } catch (IOException | RuntimeException ignored) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException ignoredCleanup) {
                // Cache failures do not affect lyrics rendering.
            }
        }
    }

    /** Keeps the cache under 200 entries and 20 MB, dropping the oldest first. */
    private void pruneCache() {
        List<Path> entries = new ArrayList<>();
        long now = System.currentTimeMillis();
        try (var stream = Files.list(cacheDirectory)) {
            for (Path path : (Iterable<Path>) stream.filter(
                    file -> file.getFileName().toString().endsWith(".lrc"))::iterator) {
                try {
                    if (now - Files.getLastModifiedTime(path).toMillis() > CACHE_TTL_MILLIS) {
                        Files.deleteIfExists(path);
                        continue;
                    }
                    entries.add(path);
                } catch (IOException exception) {
                    // Skip entries that cannot be inspected.
                }
            }
        } catch (IOException exception) {
            return;
        }
        entries.sort(java.util.Comparator.comparingLong(LyricsService::lastModified));
        long totalBytes = 0;
        for (Path path : entries) {
            try {
                totalBytes += Files.size(path);
            } catch (IOException exception) {
                // Treat unreadable entries as empty.
            }
        }
        int index = 0;
        while ((entries.size() - index > CACHE_MAX_ENTRIES || totalBytes > CACHE_MAX_BYTES)
                && index < entries.size()) {
            Path path = entries.get(index++);
            try {
                totalBytes -= Files.size(path);
                Files.deleteIfExists(path);
            } catch (IOException exception) {
                // Keep going; a stuck entry must not block pruning.
            }
        }
    }

    private static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException exception) {
            return 0L;
        }
    }

    private static String cacheKey(NowPlayingTrack track) {
        String value = track.artist().toLowerCase(java.util.Locale.ROOT) + "\n"
                + track.title().toLowerCase(java.util.Locale.ROOT) + "\n"
                + track.album().toLowerCase(java.util.Locale.ROOT) + "\n"
                + Math.round(track.durationMs() / 1000.0);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
