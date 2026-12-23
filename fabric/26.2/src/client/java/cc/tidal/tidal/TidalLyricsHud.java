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
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class TidalLyricsHud {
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
    private static String outgoingLine = "";
    private static TidalMotion.Spring crossfade = new TidalMotion.Spring(1.0f);
    private static long inactiveAt;
    private static volatile boolean testMode;
    private static final String[] TEST_LINES = {
            "English — Tidal lyrics preview",
            "日本語の歌詞を表示します",
            "한국어 가사 미리보기",
            "显示简体中文歌词",
            "مرحبا بالعالم — كلمات عربية",
            "שלום עולם — מילים בעברית",
            "नमस्ते दुनिया — हिन्दी गीत",
            "สวัสดีชาวโลก — เนื้อเพลงไทย",
            "Привет, мир — текст песни",
            "Γειά σου κόσμε — ελληνικοί στίχοι"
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
        if (track == null || !track.isVisibleAt(System.currentTimeMillis())) {
            if (!requestedMedia.isEmpty()) clear();
            return;
        }
        if (!track.hasTrack()) {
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
        outgoingLine = "";
        crossfade = new TidalMotion.Spring(1.0f);
        long generation = ++requestGeneration;
        LYRICS_SERVICE.load(track).whenComplete((loaded, failure) ->
                Minecraft.getInstance().execute(() -> {
                    if (generation != requestGeneration || !key.equals(requestedMedia)) return;
                    lyrics = failure == null && loaded != null
                            ? loaded : SyncedLyrics.EMPTY;
                    lyricsLookupFailed = failure != null;
                    lyricsLookupFinished = true;
                    displayedLine = -1;
                    outgoingLine = "";
                    crossfade = new TidalMotion.Spring(1.0f);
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
            outgoingLine = "";
            crossfade = new TidalMotion.Spring(1.0f);
        });
    }

    static void toggleTest() {
        testMode = !testMode;
        if (!testMode) TidalLyricsRasterizer.clear();
    }

    static boolean testMode() {
        return testMode;
    }

    static void renderTest(GuiGraphicsExtractor graphics, Minecraft client) {
        int width = client.getWindow().getGuiScaledWidth();
        int lineWidth = Math.max(1, (int) (width * 0.78));
        int center = width / 2;
        int y = Math.max(12, client.getWindow().getGuiScaledHeight() / 16);
        TidalUi.cleanCard(graphics, center - Math.min(lineWidth, 560) / 2,
                y - 8, Math.min(lineWidth, 560), 250);
        for (int i = 0; i < TEST_LINES.length; i++) {
            int fontPx = i == 0 ? 20 : 16;
            TidalLyricsRasterizer.prewarm(TEST_LINES[i], lineWidth, fontPx,
                    LiquidGlassAssets.deviceScaleX(), LiquidGlassAssets.deviceScaleY());
            TidalLyricsRasterizer.draw(graphics, TEST_LINES[i], center,
                    y + i * 22, lineWidth, fontPx, TidalUi.PRIMARY);
        }
    }

    static boolean hasRenderableLine(long now) {
        SyncedLyrics current = lyrics;
        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        return !current.isEmpty() && track.isVisibleAt(now)
                && (current.currentLine(track.positionAt(now)) >= 0 || !current.plainText().isBlank());
    }

    private static void clear() {
        boolean hadLyrics = !requestedMedia.isEmpty() || displayedLine >= 0;
        inactiveAt = 0;
        requestedMedia = "";
        lyrics = SyncedLyrics.EMPTY;
        lyricsLookupFinished = false;
        lyricsLookupFailed = false;
        requestGeneration++;
        displayedLine = -1;
        outgoingLine = "";
        crossfade = new TidalMotion.Spring(1.0f);
        if (hadLyrics) TidalLyricsRasterizer.clear();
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

    static void render(GuiGraphicsExtractor graphics, Minecraft client,
                       TidalModule module, boolean preview) {
        if ((!module.enabled && !preview) || !TidalConfig.hudEnabled
                || client.player == null || client.gui.hud.isHidden()) return;
        SyncedLyrics current = lyrics;
        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        long now = System.currentTimeMillis();
        if (current.isEmpty() || !track.isVisibleAt(now)) return;

        int lineIndex = current.currentLine(track.positionAt(now));
        if (lineIndex < 0) {
            if (!current.plainText().isBlank()) {
                int viewportWidth = client.getWindow().getGuiScaledWidth();
                int viewportHeight = client.getWindow().getGuiScaledHeight();
                TidalLyricsRasterizer.draw(graphics, current.plainText().replace('\n', ' '),
                        viewportWidth / 2, Math.max(14, viewportHeight / 12) + 8,
                        Math.max(1, viewportWidth * 7 / 10), 16, TidalHud.moduleTextColor(module));
            }
            return;
        }
        if (lineIndex != displayedLine) {
            outgoingLine = displayedLine >= 0 && displayedLine < current.lines().size()
                    ? current.lines().get(displayedLine).text() : "";
            displayedLine = lineIndex;
            crossfade = new TidalMotion.Spring(outgoingLine.isEmpty() ? 1.0f : 0.0f);
            int viewportWidth = client.getWindow().getGuiScaledWidth();
            int prewarmWidth = Math.max(1, (int) (viewportWidth * 0.72));
            for (int i = Math.max(0, lineIndex - 2);
                 i <= Math.min(current.lines().size() - 1, lineIndex + 2); i++) {
                String text = current.lines().get(i).text();
                TidalLyricsRasterizer.prewarm(text, prewarmWidth, 22,
                        LiquidGlassAssets.deviceScaleX(), LiquidGlassAssets.deviceScaleY());
                TidalLyricsRasterizer.prewarm(text, prewarmWidth, 14,
                        LiquidGlassAssets.deviceScaleX(), LiquidGlassAssets.deviceScaleY());
            }
        }
        float progress = crossfade.step(1.0f, 220.0f, 0.92f);

        int viewportWidth = client.getWindow().getGuiScaledWidth();
        int viewportHeight = client.getWindow().getGuiScaledHeight();
        int x = TidalHud.x(module, viewportWidth);
        int y = TidalHud.y(module, viewportHeight);
        int scaledWidth = width(module);
        int scaledHeight = height(module);
        int padding = TidalHud.modulePadding(module);
        float scale = TidalHud.moduleScale(module);
        TidalHud.drawModuleBackground(graphics, module, x, y, scaledWidth, scaledHeight);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x + Math.round(padding * scale), y + Math.round(padding * scale));
        pose.scale(scale, scale);
        if (!outgoingLine.isEmpty() && progress < 1.0f) {
            drawModuleLine(graphics, client, module, outgoingLine, 8, 1.18f,
                    TidalUi.withOpacity(TidalHud.moduleTextColor(module), 1.0f - progress));
        }
        String currentLine = current.lines().get(lineIndex).text();
        drawModuleLine(graphics, client, module, currentLine, 8, 1.18f,
                TidalUi.withOpacity(TidalHud.moduleTextColor(module), progress));
        if (lineIndex + 1 < current.lines().size()) {
            drawModuleLine(graphics, client, module,
                    current.lines().get(lineIndex + 1).text(), 36, 0.84f,
                    TidalUi.withOpacity(TidalHud.moduleTextColor(module), 0.46f));
        }
        pose.popMatrix();
    }

    static void renderTitleOverlay(GuiGraphicsExtractor graphics, Minecraft client) {
        if (!TidalConfig.lyricsOnTitleScreen) return;
        SyncedLyrics current = lyrics;
        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        long now = System.currentTimeMillis();
        if (current.isEmpty() || !track.isVisibleAt(now)) return;
        int lineIndex = current.currentLine(track.positionAt(now));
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
        drawLine(graphics, current.lines().get(lineIndex).text(),
                x + width / 2, y + 9, 20, TidalUi.PRIMARY, width - 28);
        if (lineIndex + 1 < current.lines().size()) {
            drawLine(graphics, current.lines().get(lineIndex + 1).text(),
                    x + width / 2, y + 37, 14,
                    TidalUi.withOpacity(TidalUi.SECONDARY, 0.56f), width - 28);
        }
    }

    private static void drawLine(GuiGraphicsExtractor graphics, String text,
                                 int centerX, int y, int fontPx, int color, int maxWidth) {
        TidalLyricsRasterizer.draw(graphics, text, centerX, y, maxWidth, fontPx, color);
    }

    private static void drawModuleLine(GuiGraphicsExtractor graphics, Minecraft client,
                                       TidalModule module, String text, int y,
                                       float scale, int color) {
        int padding = TidalHud.modulePadding(module);
        int maxWidth = Math.max(1, WIDTH - padding * 2);
        float textWidth = TidalTextRenderer.exactWidth(text);
        int centerX = switch (TidalHud.moduleTextAlignment(module)) {
            case "left" -> Math.round(padding + textWidth / 2);
            case "right" -> Math.round(WIDTH - padding - textWidth / 2);
            default -> WIDTH / 2;
        };
        TidalLyricsRasterizer.draw(graphics, text, centerX, y,
                Math.max(1, Math.round(maxWidth / scale)),
                Math.max(1, Math.round(18 * scale)), color);
    }

    private static String mediaKey(NowPlayingTrack track) {
        return track.artist() + "\u0000" + track.title() + "\u0000" + track.album()
                + "\u0000" + track.durationMs();
    }
}
