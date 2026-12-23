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

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class TidalLyricsHud {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal");
    private static final Set<String> RASTER_FAILURES = ConcurrentHashMap.newKeySet();
    private static final int WIDTH = 320;
    private static final int HEIGHT = 62;
    private static volatile SyncedLyrics lyrics = SyncedLyrics.EMPTY;
    private static volatile String requestedMedia = "";
    private static volatile boolean lyricsLookupFinished;
    private static volatile boolean lyricsLookupFailed;
    private static volatile long requestGeneration;
    private static final LyricsService LYRICS_SERVICE = new LyricsService(
            FabricLoader.getInstance().getConfigDir());
    private static int displayedLine = -1;
    private static TidalMotion.Tween crossfade = new TidalMotion.Tween(1.0f);
    private static long inactiveAt;
    private static volatile boolean testMode;
    private static final String[] TEST_LINES = {
            "夜に駆ける", "안녕하세요 세계", "你好，世界", "مرحبا بالعالم",
            "שלום עולם", "नमस्ते दुनिया", "สวัสดีชาวโลก", "Привет, мир",
            "Γειά σου Κόσμε", "Hello 🌊✨"
    };

    private TidalLyricsHud() {}

    static int width(TidalModule module) {
        return (int) Math.ceil((WIDTH + TidalHud.modulePadding(module) * 2)
                * TidalHud.moduleScale(module));
    }

    static int height(TidalModule module) {
        return (int) Math.ceil((HEIGHT + TidalHud.modulePadding(module) * 2)
                * TidalHud.moduleScale(module));
    }

    static void tick() {
        TidalModule module = TidalModules.byId("lyrics");
        boolean enabled = module != null && module.enabled;
        if (!enabled && !TidalConfig.lyricsOnTitleScreen) {
            long now = System.currentTimeMillis();
            if (inactiveAt == 0) inactiveAt = now;
            if (now - inactiveAt >= 400L && !requestedMedia.isEmpty()) clear();
            return;
        }
        inactiveAt = 0;

        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        if (track == null || !track.isVisibleAt(System.currentTimeMillis())
                || !track.hasTrack()) {
            if (!requestedMedia.isEmpty()) clear();
            return;
        }
        String key = mediaKey(track);
        if (key.equals(requestedMedia)) return;

        requestedMedia = key;
        lyrics = SyncedLyrics.EMPTY;
        lyricsLookupFinished = false;
        lyricsLookupFailed = false;
        displayedLine = -1;
        crossfade = new TidalMotion.Tween(1.0f);
        long generation = ++requestGeneration;
        LYRICS_SERVICE.load(track).whenComplete((loaded, failure) ->
                Minecraft.getInstance().execute(() -> {
                    if (generation != requestGeneration || !key.equals(requestedMedia)) return;
                    lyrics = failure == null && loaded != null
                            ? loaded : SyncedLyrics.EMPTY;
                    lyricsLookupFailed = failure != null;
                    lyricsLookupFinished = true;
                    displayedLine = -1;
                    crossfade = new TidalMotion.Tween(1.0f);
                }));
    }

    static void close() {
        clear();
    }

    static void acceptServiceLyrics(String trackId, SyncedLyrics loaded) {
        Minecraft.getInstance().execute(() -> {
            NowPlayingTrack current = TidalNowPlayingHud.currentTrack();
            if (current == null || !current.hasTrack()) return;
            requestedMedia = mediaKey(current);
            lyrics = loaded == null ? SyncedLyrics.EMPTY : loaded;
            lyricsLookupFailed = false;
            lyricsLookupFinished = true;
            displayedLine = -1;
            crossfade = new TidalMotion.Tween(1.0f);
        });
    }

    static void toggleTest() { testMode = !testMode; }

    static boolean testMode() { return testMode; }

    static void renderTest(GuiGraphics graphics, Minecraft client) {
        int width = client.getWindow().getGuiScaledWidth();
        int lineWidth = Math.max(1, (int) (width * 0.70));
        int center = width / 2;
        int y = Math.max(12, client.getWindow().getGuiScaledHeight() / 14);
        TidalUi.cleanCard(graphics, center - Math.min(lineWidth, 520) / 2,
                y - 8, Math.min(lineWidth, 520), 250);
        for (int i = 0; i < TEST_LINES.length; i++) {
            int fontPx = i == 0 ? 22 : 18;
            TidalLyricsRasterizer.prewarm(TEST_LINES[i], lineWidth, fontPx,
                    LiquidGlassAssets.deviceScaleX(), LiquidGlassAssets.deviceScaleY());
            TidalLyricsRasterizer.draw(graphics, TEST_LINES[i], center,
                    y + i * 23, lineWidth, fontPx, TidalUi.PRIMARY);
        }
    }

    static boolean hasRenderableLine(long now) {
        SyncedLyrics current = lyrics;
        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        return !current.isEmpty() && track.hasTrack()
                && (current.currentLine(track.positionAt(now)) >= 0 || !current.plainText().isBlank());
    }

    private static void clear() {
        inactiveAt = 0;
        requestedMedia = "";
        lyrics = SyncedLyrics.EMPTY;
        lyricsLookupFinished = false;
        lyricsLookupFailed = false;
        requestGeneration++;
        displayedLine = -1;
        crossfade = new TidalMotion.Tween(1.0f);
        TidalLyricsRasterizer.clear();
    }

    static String currentLineText(long now) {
        String key = requestedMedia;
        if (key.isEmpty()) return "";
        SyncedLyrics current = lyrics;
        if (current.isEmpty()) {
            if (!lyricsLookupFinished) return "Loading synced lyrics…";
            return lyricsLookupFailed ? "Lyrics unavailable" : "No synced lyrics found";
        }
        int index = current.currentLine(
                TidalNowPlayingHud.currentTrack().positionAt(now));
        return index >= 0 ? current.lines().get(index).text() : "";
    }

    static void render(GuiGraphics graphics, Minecraft client,
                       TidalModule module, boolean preview) {
        if ((!module.enabled && !preview) || !TidalConfig.hudEnabled
                || client.player == null || client.options.hideGui) return;
        SyncedLyrics current = lyrics;
        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        if (current.isEmpty() || !track.hasTrack()) return;

        int lineIndex = current.currentLine(track.positionAt(System.currentTimeMillis()));
        if (lineIndex < 0) {
            if (!current.plainText().isBlank()) {
                int vw = client.getWindow().getGuiScaledWidth();
                int vh = client.getWindow().getGuiScaledHeight();
                TidalLyricsRasterizer.draw(graphics, current.plainText().replace('\n', ' '),
                        vw / 2, Math.max(14, vh / 12) + 8, Math.max(1, vw * 7 / 10), 16,
                        TidalHud.moduleTextColor(module));
            }
            return;
        }
        int viewportWidth = client.getWindow().getGuiScaledWidth();
        int viewportHeight = client.getWindow().getGuiScaledHeight();
        if (lineIndex != displayedLine) {
            boolean hasPriorLine = displayedLine >= 0;
            displayedLine = lineIndex;
            crossfade = new TidalMotion.Tween(hasPriorLine ? 0.0f : 1.0f);
            if (hasPriorLine) crossfade.retarget(1.0f, 220);
            double sx = LiquidGlassAssets.deviceScaleX();
            double sy = LiquidGlassAssets.deviceScaleY();
            int width = Math.max(1, (int) Math.floor(viewportWidth * 0.70));
            for (int i = Math.max(0, lineIndex - 2);
                 i <= Math.min(current.lines().size() - 1, lineIndex + 2); i++) {
                String text = current.lines().get(i).text();
                TidalLyricsRasterizer.prewarm(text, width, 22, sx, sy);
                TidalLyricsRasterizer.prewarm(text, width, 12, sx, sy);
                TidalLyricsRasterizer.prewarm(text, width, 14, sx, sy);
            }
        }
        float progress = crossfade.step();
        int lineWidth = Math.max(1, (int) Math.floor(viewportWidth * 0.70));
        int centerX = viewportWidth / 2;
        int baseY = Math.max(14, viewportHeight / 12);
        if (TidalHud.moduleBackgroundEnabled(module)) {
            int glassWidth = Math.min(lineWidth, 520);
            TidalHud.drawModuleBackground(graphics, module,
                    centerX - glassWidth / 2, baseY - 8, glassWidth, 84);
        }
        int textColor = TidalHud.moduleTextColor(module);
        if (lineIndex > 0) {
            TidalLyricsRasterizer.draw(graphics, current.lines().get(lineIndex - 1).text(),
                    centerX, baseY - 12 - Math.round(progress * 4), lineWidth, 12,
                    TidalUi.withOpacity(textColor, 0.40f - progress * 0.12f));
        }
        TidalLyricsRasterizer.draw(graphics, current.lines().get(lineIndex).text(),
                centerX, baseY + 8 - Math.round((1.0f - progress) * 5),
                lineWidth, 22, TidalUi.withOpacity(textColor, progress));
        if (lineIndex + 1 < current.lines().size()) {
            TidalLyricsRasterizer.draw(graphics, current.lines().get(lineIndex + 1).text(),
                    centerX, baseY + 36, lineWidth, 14,
                    TidalUi.withOpacity(textColor, 0.55f));
        }
    }

    static void renderTitleOverlay(GuiGraphics graphics, Minecraft client) {
        if (!TidalConfig.lyricsOnTitleScreen) return;
        SyncedLyrics current = lyrics;
        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        if (current.isEmpty() || !track.hasTrack()) return;
        int lineIndex = current.currentLine(track.positionAt(System.currentTimeMillis()));
        if (lineIndex < 0) {
            if (!current.plainText().isBlank()) TidalLyricsRasterizer.draw(graphics,
                    current.plainText().replace('\n', ' '), client.getWindow().getGuiScaledWidth() / 2,
                    Math.max(12, client.getWindow().getGuiScaledHeight() - 108),
                    Math.min(460, client.getWindow().getGuiScaledWidth() - 24), 16, TidalUi.PRIMARY);
            return;
        }

        int width = Math.min(460, client.getWindow().getGuiScaledWidth() - 24);
        if (width < 180) return;
        int height = 62;
        int x = (client.getWindow().getGuiScaledWidth() - width) / 2;
        int y = Math.max(12, client.getWindow().getGuiScaledHeight() - height - 108);
        TidalUi.cleanCard(graphics, x, y, width, height);
        TidalLyricsRasterizer.draw(graphics, current.lines().get(lineIndex).text(),
                x + width / 2, y + 9, width - 28, 20, TidalUi.PRIMARY);
        if (lineIndex + 1 < current.lines().size()) {
            TidalLyricsRasterizer.draw(graphics, current.lines().get(lineIndex + 1).text(),
                    x + width / 2, y + 37, width - 28, 14,
                    TidalUi.withOpacity(TidalUi.SECONDARY, 0.56f));
        }
    }

    static void logRasterFailure(String text, Throwable failure) {
        String script = text.codePoints().mapToObj(Character.UnicodeScript::of)
                .map(Enum::name).distinct().sorted().reduce((a, b) -> a + "," + b)
                .orElse("UNKNOWN");
        if (RASTER_FAILURES.add(script)) {
            LOGGER.warn("Could not rasterize lyrics for Unicode script {}", script, failure);
        }
    }

    private static String mediaKey(NowPlayingTrack track) {
        return track.artist() + "\u0000" + track.title() + "\u0000" + track.album()
                + "\u0000" + track.durationMs();
    }
}
