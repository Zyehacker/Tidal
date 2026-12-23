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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;

public final class NowPlayingVerifier {
    private NowPlayingVerifier() {}

    public static void main(String[] args) throws IOException {
        verifyTrackValidationAndProgress();
        verifyCommands();
        verifySyncedLyrics();
        verifyMultilingualLyricsRasterization();
        verifyVersionedSidecarExtraction();
    }

    private static void verifyTrackValidationAndProgress() {
        String title = "x".repeat(600);
        NowPlayingTrack playing = NowPlayingTrack.parse(
                "{\"title\":\"" + title + "\",\"artist\":\" A\\nB \","
                + "\"album\":\"Album\",\"app\":\"Spotify.exe\",\"playing\":true,"
                        + "\"position_ms\":90000000,\"duration_ms\":900000000}",
                1000, NowPlayingTrack.empty());
        require(playing.title().length() == 512, "Title length was not bounded");
        require("A B".equals(playing.artist()), "Control characters were not normalized");
        require(playing.durationMs() == NowPlayingTrack.MAX_DURATION_MS,
                "Duration was not capped");
        require(playing.positionMs() == playing.durationMs(),
                "Position was not capped to the duration");
        require(playing.positionAt(2000) == playing.durationMs(),
                "Playing position did not stop at the duration");

        NowPlayingTrack paused = NowPlayingTrack.parse(
                "{\"title\":\"Paused\",\"playing\":false,\"position_ms\":5000,"
                        + "\"duration_ms\":10000,\"app\":\"Spotify\"}",
                1000, NowPlayingTrack.empty());
        require(paused.isVisibleAt(301000), "A recent paused track was hidden");
        require(!paused.isVisibleAt(301001), "A long-paused track remained visible");
        NowPlayingTrack repeatedPaused = NowPlayingTrack.parse(
                "{\"title\":\"Paused\",\"playing\":false,\"position_ms\":5000,"
                        + "\"duration_ms\":10000,\"app\":\"Spotify\"}",
                200_000, paused);
        require(!repeatedPaused.isVisibleAt(301001),
                "Repeated paused updates extended stale media retention");

        boolean invalidFlagRejected = false;
        try {
            NowPlayingTrack.parse("{\"title\":\"Bad\",\"playing\":\"true\"}",
                    1000, NowPlayingTrack.empty());
        } catch (IllegalArgumentException expected) {
            invalidFlagRejected = true;
        }
        require(invalidFlagRejected, "A non-boolean playback flag was accepted");

        require(NowPlayingTrack.isSpotifyApplication("Spotify.exe")
                        && NowPlayingTrack.isSpotifyApplication(
                        "SpotifyAB.SpotifyMusic_test!Spotify")
                        && NowPlayingTrack.isSpotifyApplication("spotify"),
                "A supported Spotify session identity was rejected");
        require(!NowPlayingTrack.isSpotifyApplication("chrome.exe")
                        && !NowPlayingTrack.isSpotifyApplication("Spotify Web Player"),
                "A non-Spotify application was accepted");
        NowPlayingTrack unrelated = NowPlayingTrack.parse(
                "{\"title\":\"Unrelated\",\"artist\":\"Other\",\"app\":\"vlc\","
                        + "\"playing\":true}", 1000, playing);
        require(!unrelated.hasTrack(),
                "A non-Spotify media session was exposed as Now Playing");
    }

    private static void verifyCommands() {
        require(NowPlayingBridge.isValidCommand("playpause"), "Play/pause was rejected");
        require(NowPlayingBridge.isValidCommand("next"), "Next was rejected");
        require(NowPlayingBridge.isValidCommand("prev"), "Previous was rejected");
        require(NowPlayingBridge.isValidCommand("seek:0"), "A valid seek was rejected");
        require(NowPlayingBridge.isValidCommand("seek:86400000"),
                "A boundary seek was rejected");
        require(!NowPlayingBridge.isValidCommand("seek:-1"), "A negative seek was accepted");
        require(!NowPlayingBridge.isValidCommand("seek:86400001"),
                "An out-of-range seek was accepted");
        require(!NowPlayingBridge.isValidCommand("seek:1x"), "A malformed seek was accepted");
        require(!NowPlayingBridge.isValidCommand("playpause;next"),
                "A compound command was accepted");
        require(!NowPlayingBridge.isValidCommand("stop"), "An unsupported command was accepted");
    }

    private static void verifyVersionedSidecarExtraction() throws IOException {
        Path temporaryDirectory = Files.createTempDirectory("tidal-now-playing-verifier-");
        Path runtimeDirectory = temporaryDirectory.resolve("runtime-v1");
        byte[] previous = {1, 2, 3};
        byte[] current = {4, 5, 6};
        try {
            Path previousExecutable = NowPlayingBridge.extractExecutable(
                    runtimeDirectory, "tidal-media-service.exe", previous, false);
            Path currentExecutable = NowPlayingBridge.extractExecutable(
                    runtimeDirectory, "tidal-media-service.exe", current, false);

            require(!previousExecutable.equals(currentExecutable),
                    "A new sidecar build reused the previous executable path");
            require(Arrays.equals(Files.readAllBytes(previousExecutable), previous),
                    "Extracting a new sidecar build replaced the previous executable");
            require(Arrays.equals(Files.readAllBytes(currentExecutable), current),
                    "The current sidecar build was not extracted");
            require(NowPlayingBridge.extractExecutable(runtimeDirectory,
                    "tidal-media-service.exe", current, false).equals(currentExecutable),
                    "An unchanged sidecar build did not reuse its extracted executable");
        } finally {
            if (Files.exists(runtimeDirectory)) {
                try (var paths = Files.walk(runtimeDirectory)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
            Files.deleteIfExists(temporaryDirectory);
        }
    }

    private static void verifySyncedLyrics() {
        SyncedLyrics lyrics = SyncedLyrics.parse(
        "[ar:Artist]\n[00:01.2]First line\n[00:02.30][00:03.4]Repeated line\n"
                + "[00:60.00]Invalid timestamp\n[00:04.00]\n");
        require(lyrics.lines().size() == 3, "LRC timestamps were not parsed correctly");
        require(lyrics.lines().get(0).atMs() == 1200,
        "Single-digit timestamp fractions were not normalized");
        require(lyrics.lines().get(1).atMs() == 2300
                && lyrics.lines().get(2).atMs() == 3400,
        "Multiple timestamps on one line were not expanded");
        require(lyrics.currentLine(1199) == -1, "Lyrics appeared before their timestamp");
        require(lyrics.currentLine(1200) == 0, "The current lyric line was not selected");
        require(SyncedLyrics.parse("[00:01.00]\n[00:60.00]bad").isEmpty(),
        "Timestamp-only or invalid LRC lines were accepted");
    }

    private static void verifyMultilingualLyricsRasterization() {
        for (String text : new String[] {
                "こんにちは、世界",
                "안녕하세요 세계",
                "你好，世界",
                "مرحبا بالعالم",
                "שלום עולם",
                "नमस्ते दुनिया",
                "สวัสดีชาวโลก",
                "Привет, мир",
                "Γειά σου κόσμε"
        }) {
            require(TidalLyricsRasterizer.verifyTextCoverage(text),
                    "Lyrics renderer could not rasterize multilingual text: " + text);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
