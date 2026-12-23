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

import java.util.List;
import java.util.UUID;

public final class TidalSocialsVerifier {
    private TidalSocialsVerifier() {}

    public static void main(String[] args) {
        verifyMessageRefreshKeepsHistory();
        verifyMessageOrderingAndDeduplication();
        verifyScrollAnchoring();
        verifyMessageRowHeight();
        require(TidalTheme.DEFAULT_ACCENT == 0xFFB2A9D9,
                "The default accent does not match the PolyGlass token");
    }

    private static void verifyMessageRefreshKeepsHistory() {
        TidalSocialsClient.DirectMessage first = message(1, "2026-12-15T10:00:00Z", "First");
        TidalSocialsClient.DirectMessage second = message(2, "2026-12-15T10:01:00Z", "Second");
        TidalSocialsClient.DirectMessage latest = message(3, "2026-12-15T10:02:00Z", "Latest");

        List<TidalSocialsClient.DirectMessage> merged =
                TidalSocialsScreen.mergeMessages(List.of(first, second), List.of(second, latest));
        require(merged.equals(List.of(first, second, latest)),
                "A periodic refresh discarded existing message history or duplicated a message");
    }

    private static void verifyMessageOrderingAndDeduplication() {
        TidalSocialsClient.DirectMessage sameIdOld =
                message(2, "2026-12-15T10:01:00Z", "Stale");
        TidalSocialsClient.DirectMessage sameIdFresh =
                message(2, "2026-12-15T10:01:00Z", "Updated");
        TidalSocialsClient.DirectMessage later =
                message(3, "2026-12-15T10:02:00Z", "Later");
        TidalSocialsClient.DirectMessage earlier =
                message(1, "2026-12-15T10:00:00Z", "Earlier");

        List<TidalSocialsClient.DirectMessage> merged = TidalSocialsScreen.mergeMessages(
                List.of(later, sameIdOld), List.of(earlier, sameIdFresh));
        require(merged.equals(List.of(earlier, sameIdFresh, later)),
                "Messages were not deduplicated by ID and ordered chronologically");
    }

    private static void verifyScrollAnchoring() {
        require(TidalSocialsScreen.preserveMessageScroll(50, 100, 140, 50) == 90,
                "A bottom-pinned conversation did not stay at the bottom");
        require(TidalSocialsScreen.preserveMessageScroll(20, 100, 140, 50) == 20,
                "A message refresh shifted the user's reading position");
        require(TidalSocialsScreen.preserveMessageScrollAfterPrepend(20, 100, 140) == 60,
                "Loading older messages shifted the user's reading position");
    }

    private static void verifyMessageRowHeight() {
        int lineHeight = 9;
        require(TidalSocialsScreen.messageEntryHeight(true, true, 1, lineHeight) == 67,
                "Message scrolling height does not include the full rendered row");
    }

    private static TidalSocialsClient.DirectMessage message(
            long id, String createdAt, String body) {
        return new TidalSocialsClient.DirectMessage(
                new UUID(0, id), new UUID(0, 99), body, false, createdAt);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
