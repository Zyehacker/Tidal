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
    private static final LyricsService SERVICE =
            new LyricsService(FabricLoader.getInstance().getConfigDir());
    private static volatile SyncedLyrics lyrics = SyncedLyrics.EMPTY;
    private static volatile String requestedMedia = "";
    private static int displayedLine = -1;
    private static String outgoingLine = "";
    private static TidalMotion.Spring crossfade = new TidalMotion.Spring(1.0f);
    private static long inactiveAt;

    private TidalLyricsHud() {}

    static int width(TidalModule module) {
        return (int) Math.ceil(WIDTH * module.scale);
    }

    static int height(TidalModule module) {
        return (int) Math.ceil(HEIGHT * module.scale);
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
        if (track == null || !track.hasTrack()) {
            clear();
            return;
        }
        String key = mediaKey(track);
        if (key.equals(requestedMedia)) return;

        requestedMedia = key;
        lyrics = SyncedLyrics.EMPTY;
        displayedLine = -1;
        outgoingLine = "";
        crossfade = new TidalMotion.Spring(1.0f);
        SERVICE.load(track).whenComplete((loaded, failure) -> {
            if (key.equals(requestedMedia)) {
                lyrics = loaded == null ? SyncedLyrics.EMPTY : loaded;
            }
        });
    }

    static void close() {
        clear();
    }

    static boolean hasRenderableLine(long now) {
        SyncedLyrics current = lyrics;
        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        return !current.isEmpty() && track.hasTrack()
                && current.currentLine(track.positionAt(now)) >= 0;
    }

    private static void clear() {
        inactiveAt = 0;
        requestedMedia = "";
        lyrics = SyncedLyrics.EMPTY;
        displayedLine = -1;
        outgoingLine = "";
        crossfade = new TidalMotion.Spring(1.0f);
    }

    static void render(GuiGraphicsExtractor graphics, Minecraft client,
                       TidalModule module, boolean preview) {
        if ((!module.enabled && !preview) || !TidalConfig.hudEnabled
                || client.player == null || client.gui.hud.isHidden()) return;
        SyncedLyrics current = lyrics;
        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        if (current.isEmpty() || !track.hasTrack()) return;

        int lineIndex = current.currentLine(track.positionAt(System.currentTimeMillis()));
        if (lineIndex < 0) return;
        if (lineIndex != displayedLine) {
            outgoingLine = displayedLine >= 0 && displayedLine < current.lines().size()
                    ? current.lines().get(displayedLine).text() : "";
            displayedLine = lineIndex;
            crossfade = new TidalMotion.Spring(outgoingLine.isEmpty() ? 1.0f : 0.0f);
        }
        float progress = crossfade.step(1.0f, 190.0f, 0.92f);

        int viewportWidth = client.getWindow().getGuiScaledWidth();
        int viewportHeight = client.getWindow().getGuiScaledHeight();
        int x = TidalHud.x(module, viewportWidth);
        int y = TidalHud.y(module, viewportHeight);
        int scaledWidth = width(module);
        int scaledHeight = height(module);
        TidalHud.drawModuleBackground(graphics, module, x, y, scaledWidth, scaledHeight);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(module.scale, module.scale);
        if (!outgoingLine.isEmpty() && progress < 1.0f) {
            drawLine(graphics, client, outgoingLine, WIDTH / 2, 8, 1.18f,
                    TidalUi.withOpacity(module.textColor, 1.0f - progress), WIDTH - 24);
        }
        String currentLine = current.lines().get(lineIndex).text();
        drawLine(graphics, client, currentLine, WIDTH / 2, 8, 1.18f,
                TidalUi.withOpacity(module.textColor, progress), WIDTH - 24);
        if (lineIndex + 1 < current.lines().size()) {
            drawLine(graphics, client, current.lines().get(lineIndex + 1).text(),
                    WIDTH / 2, 36, 0.84f,
                    TidalUi.withOpacity(module.textColor, 0.46f), WIDTH - 24);
        }
        pose.popMatrix();
    }

    static void renderTitleOverlay(GuiGraphicsExtractor graphics, Minecraft client) {
        if (!TidalConfig.lyricsOnTitleScreen) return;
        SyncedLyrics current = lyrics;
        NowPlayingTrack track = TidalNowPlayingHud.currentTrack();
        if (current.isEmpty() || !track.hasTrack()) return;
        int lineIndex = current.currentLine(track.positionAt(System.currentTimeMillis()));
        if (lineIndex < 0) return;

        int width = Math.min(460, client.getWindow().getGuiScaledWidth() - 24);
        if (width < 180) return;
        int height = 62;
        int x = (client.getWindow().getGuiScaledWidth() - width) / 2;
        int y = Math.max(12, client.getWindow().getGuiScaledHeight() - height - 108);
        TidalUi.cleanCard(graphics, x, y, width, height);
        drawLine(graphics, client, current.lines().get(lineIndex).text(),
                x + width / 2, y + 9, 1.22f, TidalUi.PRIMARY, width - 28);
        if (lineIndex + 1 < current.lines().size()) {
            drawLine(graphics, client, current.lines().get(lineIndex + 1).text(),
                    x + width / 2, y + 37, 0.88f,
                    TidalUi.withOpacity(TidalUi.SECONDARY, 0.56f), width - 28);
        }
    }

    private static void drawLine(GuiGraphicsExtractor graphics, Minecraft client,
                                 String text, int centerX, int y, float scale,
                                 int color, int maxWidth) {
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(centerX, y);
        pose.scale(scale, scale);
        String fitted = TidalUi.fitText(client.font, text,
                Math.max(1, (int) (maxWidth / scale)));
        TidalUi.centeredLabel(graphics, client.font, fitted, 0, 0, color);
        pose.popMatrix();
    }

    private static String mediaKey(NowPlayingTrack track) {
        return track.artist() + "\u0000" + track.title() + "\u0000" + track.album()
                + "\u0000" + track.durationMs();
    }
}
