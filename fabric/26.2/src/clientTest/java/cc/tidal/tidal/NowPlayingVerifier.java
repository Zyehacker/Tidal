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

public final class NowPlayingVerifier {
    private NowPlayingVerifier() {}

    public static void main(String[] args) {
        verifyTrackValidationAndProgress();
        verifyCommands();
        verifySyncedLyrics();
    }

    private static void verifyTrackValidationAndProgress() {
        String title = "x".repeat(600);
        NowPlayingTrack playing = NowPlayingTrack.parse(
                "{\"title\":\"" + title + "\",\"artist\":\" A\\nB \","
                        + "\"album\":\"Album\",\"app\":\"Player\",\"playing\":true,"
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
                        + "\"duration_ms\":10000}", 1000, NowPlayingTrack.empty());
        require(paused.isVisibleAt(301000), "A recent paused track was hidden");
        require(!paused.isVisibleAt(301001), "A long-paused track remained visible");

        boolean invalidFlagRejected = false;
        try {
            NowPlayingTrack.parse("{\"title\":\"Bad\",\"playing\":\"true\"}",
                    1000, NowPlayingTrack.empty());
        } catch (IllegalArgumentException expected) {
            invalidFlagRejected = true;
        }
        require(invalidFlagRejected, "A non-boolean playback flag was accepted");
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

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
