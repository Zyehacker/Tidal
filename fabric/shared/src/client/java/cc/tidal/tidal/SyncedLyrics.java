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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record SyncedLyrics(List<Line> lines, String plainText) {
    private static final Pattern TIMESTAMP =
            Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,3}))?\\]");
    public static final SyncedLyrics EMPTY = new SyncedLyrics(List.of(), "");

    public SyncedLyrics(List<Line> lines) { this(lines, ""); }

    public record Line(long atMs, String text) {}

    public SyncedLyrics {
        lines = List.copyOf(lines);
        plainText = plainText == null ? "" : plainText;
    }

    public boolean isEmpty() {
        return lines.isEmpty() && plainText.isBlank();
    }

    public int currentLine(long positionMs) {
        int low = 0;
        int high = lines.size() - 1;
        int found = -1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            if (lines.get(middle).atMs() <= positionMs) {
                found = middle;
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return found;
    }

    public static SyncedLyrics parse(String lrc) {
        if (lrc == null || lrc.isBlank() || lrc.length() > 262_144) return EMPTY;
        List<Line> parsed = new ArrayList<>();
        for (String rawLine : lrc.split("\\R")) {
            if (rawLine.length() > 2048) continue;
            Matcher matcher = TIMESTAMP.matcher(rawLine);
            List<Long> timestamps = new ArrayList<>();
            int afterLastTimestamp = 0;
            while (matcher.find()) {
                try {
                    int minutes = Integer.parseInt(matcher.group(1));
                    int seconds = Integer.parseInt(matcher.group(2));
                    if (seconds > 59) continue;
                    String fraction = matcher.group(3);
                    int millis = fraction == null ? 0
                            : Integer.parseInt((fraction + "00").substring(0, 3));
                    timestamps.add((minutes * 60L + seconds) * 1000L + millis);
                    afterLastTimestamp = matcher.end();
                } catch (NumberFormatException ignored) {
                    timestamps.clear();
                    break;
                }
            }
            String text = rawLine.substring(afterLastTimestamp).trim();
            if (timestamps.isEmpty() || text.isEmpty()) continue;
            if (text.length() > 512) text = text.substring(0, 512);
            for (long timestamp : timestamps) parsed.add(new Line(timestamp, text));
            if (parsed.size() >= 10_000) break;
        }
        if (parsed.isEmpty()) return EMPTY;
        parsed.sort(Comparator.comparingLong(Line::atMs));
        return new SyncedLyrics(parsed);
    }
}
