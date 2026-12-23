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

import java.util.Base64;
import java.util.regex.Pattern;

public final class NowPlayingTrack {
    public static final long MAX_DURATION_MS = 86_400_000L;
    private static final int MAX_TEXT_LENGTH = 512;
    private static final int MAX_ART_BYTES = 2 * 1024 * 1024;
    private static final int MAX_ART_BASE64_LENGTH = ((MAX_ART_BYTES + 2) / 3) * 4;
    private static final long PAUSED_RETENTION_MS = 300_000L;
    private static final Pattern SPOTIFY_APP = Pattern.compile(
            "^(?:spotify(?:\\.exe|d)?|spotifyab\\.spotifymusic_[a-z0-9._-]+!spotify)$",
            Pattern.CASE_INSENSITIVE);

    private static final NowPlayingTrack EMPTY =
            new NowPlayingTrack("", "", "", "", false, 0, 0, 0, null);

    private final String title;
    private final String artist;
    private final String album;
    private final String app;
    private final boolean playing;
    private final long positionMs;
    private final long durationMs;
    private final long receivedAtMs;
    private final byte[] artwork;

    private NowPlayingTrack(String title, String artist, String album, String app,
                            boolean playing, long positionMs, long durationMs,
                            long receivedAtMs, byte[] artwork) {
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.app = app;
        this.playing = playing;
        this.positionMs = positionMs;
        this.durationMs = durationMs;
        this.receivedAtMs = receivedAtMs;
        this.artwork = artwork;
    }

    public static NowPlayingTrack empty() {
        return EMPTY;
    }

    public static NowPlayingTrack unsupported(String source, long receivedAtMs) {
        String app = source == null ? "" : source.strip();
        if (app.isEmpty()) return EMPTY;
        return new NowPlayingTrack("", "", "", app, false, 0, 0,
                Math.max(0, receivedAtMs), null);
    }

    public static NowPlayingTrack parse(String line, long receivedAtMs,
                                        NowPlayingTrack previous) {
        if (line == null || line.length() > MAX_ART_BASE64_LENGTH + 4096) {
            throw new IllegalArgumentException("Media state line exceeds its limit");
        }
        JsonElement parsed = JsonParser.parseString(line);
        if (!parsed.isJsonObject()) {
            throw new IllegalArgumentException("Media state must be a JSON object");
        }
        JsonObject state = parsed.getAsJsonObject();
        String title = text(state, "title");
        String artist = text(state, "artist");
        String album = text(state, "album");
        String app = text(state, "app");
        if (app.isBlank()) app = text(state, "player");
        // Validate protocol types before filtering unrelated applications so malformed
        // bridge state is still caught and reported by the bridge supervisor.
        boolean playing = state.has("status")
                ? "PLAYING".equalsIgnoreCase(text(state, "status")) : bool(state, "playing");
        if (title.isBlank()) return EMPTY;
        if (!isSpotifyApplication(app)) return unsupported(app, receivedAtMs);
        long duration = boundedNumber(state, "duration_ms", MAX_DURATION_MS);
        long position = Math.min(boundedNumber(state, "position_ms", MAX_DURATION_MS),
                duration == 0 ? MAX_DURATION_MS : duration);
        byte[] artwork = artwork(state);

        NowPlayingTrack result = new NowPlayingTrack(title, artist, album, app, playing,
                position, duration, Math.max(0, receivedAtMs), artwork);
        if (artwork == null && previous != null && previous.sameMedia(result)) {
            long receivedAt = !playing ? previous.receivedAtMs : Math.max(0, receivedAtMs);
            return new NowPlayingTrack(title, artist, album, app, playing, position, duration,
                    receivedAt, previous.artwork);
        }
        if (!playing && previous != null && previous.sameMedia(result)) {
            return new NowPlayingTrack(title, artist, album, app, false, position, duration,
                    previous.receivedAtMs, artwork);
        }
        return result;
    }

    private static String text(JsonObject state, String key) {
        JsonElement value = state.get(key);
        if (value == null || value.isJsonNull()) return "";
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Media state text field has the wrong type");
        }
        String source = value.getAsString();
        StringBuilder cleaned = new StringBuilder(Math.min(source.length(), MAX_TEXT_LENGTH));
        boolean previousSpace = true;
        for (int i = 0; i < source.length() && cleaned.length() < MAX_TEXT_LENGTH; i++) {
            char character = source.charAt(i);
            if (Character.isISOControl(character) || Character.isWhitespace(character)) {
                if (!previousSpace && cleaned.length() < MAX_TEXT_LENGTH) {
                    cleaned.append(' ');
                    previousSpace = true;
                }
            } else {
                cleaned.append(character);
                previousSpace = false;
            }
        }
        if (!cleaned.isEmpty() && cleaned.charAt(cleaned.length() - 1) == ' ') {
            cleaned.setLength(cleaned.length() - 1);
        }
        return cleaned.toString();
    }

    private static boolean bool(JsonObject state, String key) {
        JsonElement value = state.get(key);
        if (value == null || value.isJsonNull()) return false;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("Media state flag has the wrong type");
        }
        return value.getAsBoolean();
    }

    private static long boundedNumber(JsonObject state, String key, long maximum) {
        JsonElement value = state.get(key);
        if (value == null || value.isJsonNull()) return 0;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Media state number has the wrong type");
        }
        try {
            return Math.max(0, Math.min(maximum, value.getAsLong()));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Media state number is invalid", exception);
        }
    }

    private static byte[] artwork(JsonObject state) {
        JsonElement value = state.get("art");
        if (value == null || value.isJsonNull()) return null;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Media artwork has the wrong type");
        }
        String encoded = value.getAsString();
        if (encoded.isEmpty()) return null;
        if (encoded.length() > MAX_ART_BASE64_LENGTH) {
            throw new IllegalArgumentException("Media artwork exceeds its limit");
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(encoded);
            return decoded.length <= MAX_ART_BYTES ? decoded : null;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Media artwork is not valid base64", exception);
        }
    }

    public boolean hasTrack() {
        return !title.isEmpty();
    }

    public static boolean isSpotifyApplication(String app) {
        return app != null && SPOTIFY_APP.matcher(app.strip()).matches();
    }

    public boolean isVisibleAt(long nowMs) {
        if (!hasTrack() && !app.isBlank()) {
            return nowMs >= receivedAtMs && nowMs - receivedAtMs <= 5_000L;
        }
        return hasTrack() && (playing || nowMs >= receivedAtMs
                && nowMs - receivedAtMs <= PAUSED_RETENTION_MS);
    }

    public boolean isUnsupportedSource() {
        return !hasTrack() && !app.isBlank();
    }

    public boolean sameMedia(NowPlayingTrack other) {
        return other != null && title.equals(other.title) && artist.equals(other.artist)
                && album.equals(other.album) && app.equals(other.app);
    }

    public boolean sameArtwork(NowPlayingTrack other) {
        return other != null && (artwork == other.artwork
                || java.util.Arrays.equals(artwork, other.artwork));
    }

    byte[] artworkData() {
        return artwork;
    }

    public long positionAt(long nowMs) {
        long elapsed = playing && nowMs > receivedAtMs ? nowMs - receivedAtMs : 0;
        long position = elapsed >= MAX_DURATION_MS - positionMs
                ? MAX_DURATION_MS : positionMs + elapsed;
        return durationMs == 0 ? position : Math.min(position, durationMs);
    }

    public String title() {
        return title;
    }

    public String artist() {
        return artist;
    }

    public String album() {
        return album;
    }

    public String app() {
        return app;
    }

    public boolean playing() {
        return playing;
    }

    public long positionMs() {
        return positionMs;
    }

    public long durationMs() {
        return durationMs;
    }

    public byte[] artwork() {
        return artwork == null ? null : artwork.clone();
    }
}
