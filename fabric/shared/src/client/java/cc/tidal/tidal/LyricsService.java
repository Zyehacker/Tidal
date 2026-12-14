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
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LyricsService {
    private static final URI API = URI.create("https://lrclib.net/api/get");
    private static final int MAX_RESPONSE_BYTES = 262_144;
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
                .thenCompose(cached -> cached.isEmpty() ? fetch(track, key)
                        : CompletableFuture.completedFuture(cached))
                .exceptionally(failure -> SyncedLyrics.EMPTY)
                .whenComplete((result, failure) -> requests.remove(key)));
    }

    private CompletableFuture<SyncedLyrics> fetch(NowPlayingTrack track, String key) {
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
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(API + "?" + query))
                .timeout(Duration.ofSeconds(5))
                .header("Accept", "application/json")
                .header("User-Agent",
                        "Tidal/1.0 (https://github.com/Zyehacker/Tidal)")
                .GET()
                .build();
        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray())
                .orTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .thenApplyAsync(response -> {
                    if (response.statusCode() != 200
                            || response.body().length > MAX_RESPONSE_BYTES) {
                        return SyncedLyrics.EMPTY;
                    }
                    try {
                        JsonElement parsed = JsonParser.parseString(
                                new String(response.body(), StandardCharsets.UTF_8));
                        if (!parsed.isJsonObject()) return SyncedLyrics.EMPTY;
                        JsonObject record = parsed.getAsJsonObject();
                        JsonElement synced = record.get("syncedLyrics");
                        if (synced == null || synced.isJsonNull()
                                || !synced.isJsonPrimitive()
                                || !synced.getAsJsonPrimitive().isString()) {
                            return SyncedLyrics.EMPTY;
                        }
                        SyncedLyrics lyrics = SyncedLyrics.parse(synced.getAsString());
                        if (!lyrics.isEmpty()) writeCache(key, synced.getAsString());
                        return lyrics;
                    } catch (RuntimeException exception) {
                        return SyncedLyrics.EMPTY;
                    }
                }, IO)
                .exceptionally(failure -> SyncedLyrics.EMPTY);
    }

    private SyncedLyrics readCache(String key) {
        Path file = cacheDirectory.resolve(key + ".lrc");
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_RESPONSE_BYTES) {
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
        } catch (IOException | RuntimeException ignored) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException ignoredCleanup) {
                // Cache failures do not affect lyrics rendering.
            }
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
