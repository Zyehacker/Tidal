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

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicLong;

public final class TidalNowPlayingHud {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal");
    private static final Identifier COVER_TEXTURE =
            Identifier.fromNamespaceAndPath("tidal", "now_playing/cover");
    private static final int WIDTH = 312;
    private static final int HEIGHT = 108;
    private static final int COMPACT_WIDTH = 258;
    private static final int COMPACT_HEIGHT = 74;
    private static final long EXIT_RETENTION_MS = 400L;
    private static final NowPlayingBridge BRIDGE = new NowPlayingBridge(
            FabricLoader.getInstance().getConfigDir(), TidalNowPlayingHud::acceptTrack,
            TidalLyricsHud::acceptServiceLyrics);
    private static final AtomicLong ART_REVISION = new AtomicLong();
    private static volatile NowPlayingTrack track = NowPlayingPlatform.supported()
            ? NowPlayingTrack.empty()
            : NowPlayingTrack.unsupported("unsupported_os", System.currentTimeMillis());
    private static volatile boolean active;
    private static DynamicTexture coverTexture;
    private static int panelX;
    private static int panelY;
    private static float panelScale = 1.0f;
    private static boolean panelWasDrawn;
    private static long popupUntilMillis;
    private static long inactiveAt;

    private TidalNowPlayingHud() {}

    static int width(TidalModule module) {
        int padding = TidalHud.modulePadding(module);
        return (int) Math.ceil(((TidalConfig.nowPlayingCompact ? COMPACT_WIDTH : WIDTH)
                + padding * 2) * TidalHud.moduleScale(module));
    }

    static int height(TidalModule module) {
        int padding = TidalHud.modulePadding(module);
        return (int) Math.ceil(((TidalConfig.nowPlayingCompact ? COMPACT_HEIGHT : HEIGHT)
                + padding * 2) * TidalHud.moduleScale(module));
    }

    static void tick(Minecraft client) {
        if (!NowPlayingPlatform.supported()) {
            track = NowPlayingTrack.unsupported("unsupported_os", System.currentTimeMillis());
            return;
        }
        TidalModule module = TidalModules.byId("now_playing");
        TidalModule lyrics = TidalModules.byId("lyrics");
        boolean shouldRun = ((module != null && module.enabled)
                || (lyrics != null && lyrics.enabled) || TidalConfig.lyricsOnTitleScreen)
                && NowPlayingPlatform.supported();
        if (!shouldRun && !active) {
            if (inactiveAt != 0 && System.currentTimeMillis() - inactiveAt
                    >= EXIT_RETENTION_MS) {
                track = NowPlayingTrack.empty();
                releaseCover(client);
                inactiveAt = 0;
            }
            return;
        }
        if (shouldRun == active) return;
        active = shouldRun;
        panelWasDrawn = false;
        if (shouldRun) {
            inactiveAt = 0;
            BRIDGE.start();
        } else {
            inactiveAt = System.currentTimeMillis();
            BRIDGE.stop();
        }
    }

    static void close(Minecraft client) {
        active = false;
        inactiveAt = 0;
        popupUntilMillis = 0;
        panelWasDrawn = false;
        BRIDGE.close();
        track = NowPlayingTrack.empty();
        releaseCover(client);
    }

    static NowPlayingTrack currentTrack() {
        return track;
    }

    static void renderTitleCard(GuiGraphicsExtractor graphics, Minecraft client,
                                int viewportWidth, int viewportHeight) {
        TidalModule module = TidalModules.byId("now_playing");
        NowPlayingTrack current = track;
        long now = System.currentTimeMillis();
        if (module == null || !module.enabled || !current.isVisibleAt(now)
                || viewportWidth < 340 || viewportHeight < 220) return;

        int width = Math.min(340, viewportWidth - 24);
        int height = 94;
        int x = viewportWidth - width - 18;
        int y = Math.max(12, Math.min(viewportHeight - height - 52,
                viewportHeight / 2 + 76));
        TidalUi.cleanCard(graphics, x, y, width, height);
        if (current.isUnsupportedSource()) {
            TidalUi.strongLabel(graphics, client.font, "NOW PLAYING",
                    x + 14, y + 14, TidalUi.PRIMARY);
            TidalUi.label(graphics, client.font, statusText(current),
                    x + 14, y + 38, TidalUi.SECONDARY);
            return;
        }

        int textX = x + 12;
        if (TidalConfig.nowPlayingShowCover) {
            int coverSize = 52;
            int coverX = x + 12;
            int coverY = y + 12;
            TidalUi.roundedSdfFill(graphics, coverX, coverY, coverSize, coverSize,
                    TidalUi.withOpacity(module.backgroundColor, 0.7f), 7);
            if (coverTexture != null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, COVER_TEXTURE,
                        coverX, coverY, 0, 0, coverSize, coverSize,
                        96, 96, 96, 96, animatedColor(0xFFFFFFFF));
            }
            textX = coverX + coverSize + 10;
        }

        int contentWidth = Math.max(1, x + width - textX - 12);
        TidalUi.strongLabel(graphics, client.font,
                TidalUi.fitText(client.font, current.title(), contentWidth),
                textX, y + 12, TidalUi.PRIMARY);
        if (!current.artist().isBlank()) {
            TidalUi.label(graphics, client.font,
                    TidalUi.fitText(client.font, current.artist(), contentWidth),
                    textX, y + 30, TidalUi.SECONDARY);
        }
        TidalUi.label(graphics, client.font, TidalUi.fitText(client.font,
                TidalLyricsHud.currentLineText(now), contentWidth),
                textX, y + 48, TidalUi.withOpacity(TidalUi.PRIMARY, 0.88f));
        if (TidalConfig.nowPlayingShowProgress) {
            int progressY = y + height - 12;
            int progressWidth = Math.max(1, x + width - textX - 12);
            graphics.fill(textX, progressY, textX + progressWidth, progressY + 3,
                    TidalUi.withOpacity(TidalUi.SECONDARY,
                            0.35f * TidalUi.frameAlpha()));
            long duration = current.durationMs();
            if (duration > 0) {
                int filled = (int) Math.round(progressWidth
                        * Math.max(0, Math.min(1,
                        current.positionAt(now) / (double) duration)));
                if (filled > 0) {
                    graphics.fill(textX, progressY, textX + filled, progressY + 3,
                            animatedColor(module.accentColor));
                }
            }
        }
    }

    static void render(GuiGraphicsExtractor graphics, Minecraft client, TidalModule module,
                       boolean preview) {
        panelWasDrawn = false;
        NowPlayingTrack current = track;
        long now = System.currentTimeMillis();
        if ((!module.enabled && !preview) || !current.isVisibleAt(now)) return;

        int viewportWidth = client.getWindow().getGuiScaledWidth();
        int viewportHeight = client.getWindow().getGuiScaledHeight();
        int baseWidth = TidalConfig.nowPlayingCompact ? COMPACT_WIDTH : WIDTH;
        int baseHeight = TidalConfig.nowPlayingCompact ? COMPACT_HEIGHT : HEIGHT;
        int padding = TidalHud.modulePadding(module);
        float scale = TidalHud.moduleScale(module);
        int scaledWidth = (int) Math.ceil((baseWidth + padding * 2) * scale);
        int scaledHeight = (int) Math.ceil((baseHeight + padding * 2) * scale);
        boolean popup = popupUntilMillis > now && client.gui.screen() == null;
        int x = popup ? Math.max(12, viewportWidth - scaledWidth - 12)
                : TidalHud.x(module, viewportWidth);
        int y = popup ? 12 : TidalHud.y(module, viewportHeight);
        TidalHud.drawModuleBackground(graphics, module, x, y, scaledWidth, scaledHeight);
        if (current.isUnsupportedSource()) {
            TidalUi.label(graphics, client.font, statusText(current),
                    x + 10, y + Math.max(4, scaledHeight / 2 - client.font.lineHeight / 2),
                    TidalTheme.PRIMARY);
            return;
        }
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x + Math.round(padding * scale), y + Math.round(padding * scale));
        pose.scale(scale, scale);
        if (TidalConfig.nowPlayingCompact) {
            drawCompact(graphics, client, module, current, baseWidth, baseHeight, now);
        } else {
            drawStandard(graphics, client, module, current, baseWidth, baseHeight, now);
        }
        pose.popMatrix();
        panelX = x;
        panelY = y;
        panelScale = scale;
        panelWasDrawn = true;
    }

    private static String statusText(NowPlayingTrack current) {
        return "unsupported_os".equals(current.app())
                ? "Now Playing is unsupported on this operating system"
                : "Now Playing only works with Spotify";
    }

    private static void drawStandard(GuiGraphicsExtractor graphics, Minecraft client,
                                     TidalModule module, NowPlayingTrack current,
                                     int width, int height, long now) {
        int padding = TidalHud.modulePadding(module);
        int side = TidalConfig.nowPlayingShowCover ? 76 : 0;
        int left = padding + (side == 0 ? 0 : side + 12);
        int right = width - padding;
        if (side > 0) drawCover(graphics, client, module, padding, 16, side);
        int contentWidth = Math.max(1, right - left);
        float titleWidth = TidalTextRenderer.exactWidth(current.title());
        int titleX = switch (TidalHud.moduleTextAlignment(module)) {
            case "left" -> left + Math.round(titleWidth / 2);
            case "right" -> right - Math.round(titleWidth / 2);
            default -> left + contentWidth / 2;
        };
        TidalLyricsRasterizer.draw(graphics, current.title(),
                titleX + Math.round(titleWidth / 2), 16, contentWidth, 18,
                TidalHud.moduleTextColor(module));
        if (!current.artist().isEmpty()) {
            int textColor = TidalHud.moduleTextColor(module);
            float artistWidth = TidalTextRenderer.exactWidth(current.artist());
            int artistX = TidalHud.moduleTextAlignment(module).equals("left") ? left
                    : TidalHud.moduleTextAlignment(module).equals("right")
                    ? right - Math.round(artistWidth) : left + (contentWidth
                    - Math.round(artistWidth)) / 2;
            TidalLyricsRasterizer.draw(graphics, current.artist(),
                    artistX + Math.round(artistWidth / 2), 34, contentWidth, 14,
                    textColor == TidalTheme.PRIMARY ? TidalTheme.SECONDARY : textColor);
        }
        if (TidalConfig.nowPlayingShowControls) {
            drawControls(graphics, module, left + 10, 58, 24, 10, current.playing());
        }
        if (TidalConfig.nowPlayingShowProgress) {
            drawProgress(graphics, client, module, current, left, right, 88, now, false);
        }
    }

    private static void drawCompact(GuiGraphicsExtractor graphics, Minecraft client,
                                    TidalModule module, NowPlayingTrack current,
                                    int width, int height, long now) {
        int padding = TidalHud.modulePadding(module);
        int side = TidalConfig.nowPlayingShowCover ? 50 : 0;
        int left = padding + (side == 0 ? 0 : side + 10);
        int right = width - padding;
        if (side > 0) drawCover(graphics, client, module, padding, 12, side);
        int contentWidth = Math.max(1, right - left);
        float titleWidth = TidalTextRenderer.exactWidth(current.title());
        int titleX = switch (TidalHud.moduleTextAlignment(module)) {
            case "left" -> left + Math.round(titleWidth / 2);
            case "right" -> right - Math.round(titleWidth / 2);
            default -> left + contentWidth / 2;
        };
        TidalLyricsRasterizer.draw(graphics, current.title(),
                titleX + Math.round(titleWidth / 2), 11, contentWidth, 16,
                TidalHud.moduleTextColor(module));
        if (!current.artist().isEmpty()) {
            int textColor = TidalHud.moduleTextColor(module);
            float artistWidth = TidalTextRenderer.exactWidth(current.artist());
            int artistX = TidalHud.moduleTextAlignment(module).equals("left") ? left
                    : TidalHud.moduleTextAlignment(module).equals("right")
                    ? right - Math.round(artistWidth) : left
                    + (contentWidth - Math.round(artistWidth)) / 2;
            TidalLyricsRasterizer.draw(graphics, current.artist(),
                    artistX + Math.round(artistWidth / 2), 27, contentWidth, 12,
                    textColor == TidalTheme.PRIMARY ? TidalTheme.SECONDARY : textColor);
        }
        if (TidalConfig.nowPlayingShowControls) {
            drawControls(graphics, module, left + 8, 48, 18, 8, current.playing());
        }
        if (TidalConfig.nowPlayingShowProgress) {
            drawProgress(graphics, client, module, current, left, right, 66, now, true);
        }
    }

    private static void drawCover(GuiGraphicsExtractor graphics, Minecraft client,
                                  TidalModule module, int x, int y, int size) {
        TidalUi.roundedSdfFill(graphics, x, y, size, size,
                TidalUi.withOpacity(TidalHud.moduleBackgroundColor(module),
                        TidalHud.moduleBackgroundOpacity(module) / 100.0f),
                TidalHud.cornerRadius(module, size, size));
        if (coverTexture != null) {
            graphics.blit(RenderPipelines.GUI_TEXTURED, COVER_TEXTURE,
                    x, y, 0, 0, size, size, 96, 96, 96, 96,
                    animatedColor(0xFFFFFFFF));
            return;
        }
        int centerX = x + size / 2;
        int centerY = y + size / 2;
        int color = TidalUi.withOpacity(module.accentColor,
                0.9f * TidalUi.frameAlpha());
        int barWidth = Math.max(2, size / 12);
        int[] heights = {size / 5, size / 3, size / 2, size / 3};
        for (int i = 0; i < heights.length; i++) {
            int barX = centerX - size / 4 + i * (barWidth + 3);
            graphics.fill(barX, centerY - heights[i] / 2,
                    barX + barWidth, centerY + (heights[i] + 1) / 2, color);
        }
    }

    private static void drawControls(GuiGraphicsExtractor graphics, TidalModule module,
                                     int x, int y, int buttonSize, int gap, boolean playing) {
        drawControl(graphics, module, x, y, buttonSize, 0);
        drawControl(graphics, module, x + buttonSize + gap, y, buttonSize,
                playing ? 1 : 2);
        drawControl(graphics, module, x + (buttonSize + gap) * 2, y, buttonSize, 3);
    }

    private static void drawControl(GuiGraphicsExtractor graphics, TidalModule module,
                                    int x, int y, int size, int kind) {
        int fill = TidalUi.withOpacity(TidalHud.moduleBackgroundColor(module),
                TidalHud.moduleBackgroundOpacity(module) / 100.0f);
        TidalUi.roundedSdfFill(graphics, x, y, size, size, fill,
                Math.min(size / 2, TidalHud.cornerRadius(module, size, size)));
        int centerX = x + size / 2;
        int centerY = y + size / 2;
        int color = animatedColor(TidalHud.moduleTextColor(module));
        if (kind == 0) {
            graphics.fill(centerX + 2, centerY - 5, centerX + 4, centerY + 5, color);
            graphics.fill(centerX - 4, centerY - 1, centerX + 2, centerY + 1, color);
            graphics.fill(centerX - 4, centerY - 5, centerX - 1, centerY + 5, color);
        } else if (kind == 3) {
            graphics.fill(centerX - 4, centerY - 5, centerX - 2, centerY + 5, color);
            graphics.fill(centerX - 2, centerY - 1, centerX + 4, centerY + 1, color);
            graphics.fill(centerX + 2, centerY - 5, centerX + 5, centerY + 5, color);
        } else if (kind == 1) {
            graphics.fill(centerX - 4, centerY - 5, centerX - 1, centerY + 5, color);
            graphics.fill(centerX + 1, centerY - 5, centerX + 4, centerY + 5, color);
        } else {
            graphics.fill(centerX - 3, centerY - 5, centerX + 4, centerY, color);
            graphics.fill(centerX - 3, centerY, centerX + 4, centerY + 5, color);
        }
    }

    private static void drawProgress(GuiGraphicsExtractor graphics, Minecraft client,
                                     TidalModule module, NowPlayingTrack current,
                                     int left, int right, int y, long now, boolean compact) {
        int width = Math.max(1, right - left);
        int barHeight = compact ? 2 : 3;
        graphics.fill(left, y, right, y + barHeight,
                TidalUi.withOpacity(module.textColor, 0.22f * TidalUi.frameAlpha()));
        long duration = current.durationMs();
        if (duration > 0) {
            double fraction = Math.max(0, Math.min(1,
                    current.positionAt(now) / (double) duration));
            int progressWidth = (int) Math.round(width * fraction);
            if (progressWidth > 0) {
                graphics.fill(left, y, left + progressWidth, y + barHeight,
                        animatedColor(module.accentColor));
            }
        }
        if (!compact) {
            String elapsed = formatTime(current.positionAt(now));
            String total = formatTime(duration);
            TidalUi.label(graphics, client.font, elapsed, left, y + 6, TidalTheme.SECONDARY);
            TidalUi.label(graphics, client.font, total,
                    right - TidalUi.textWidth(client.font, total), y + 6,
                    TidalTheme.SECONDARY);
        }
    }

    private static String formatTime(long milliseconds) {
        long totalSeconds = Math.max(0, milliseconds) / 1000;
        return String.format(java.util.Locale.ROOT, "%d:%02d",
                totalSeconds / 60, totalSeconds % 60);
    }

    private static int animatedColor(int color) {
        return TidalUi.withOpacity(color, TidalUi.frameAlpha());
    }

    public static boolean handleMouseClick(Minecraft client, int button) {
        if (button != 0 || !panelWasDrawn || client.player == null
                || client.gui.screen() == null || client.gui.hud.isHidden()
                || client.gui.screen() instanceof TidalScreen
                || client.gui.screen() instanceof TidalHudEditorScreen
                || !TidalConfig.hudEnabled || !TidalConfig.nowPlayingShowControls) {
            return false;
        }
        NowPlayingTrack current = track;
        if (!current.isVisibleAt(System.currentTimeMillis())) return false;
        TidalModule module = TidalModules.byId("now_playing");
        if (module == null) return false;
        double x = (client.mouseHandler.xpos() - panelX) / panelScale
                - TidalHud.modulePadding(module);
        double y = (client.mouseHandler.ypos() - panelY) / panelScale
                - TidalHud.modulePadding(module);
        int left = TidalConfig.nowPlayingCompact
                ? (TidalConfig.nowPlayingShowCover ? 70 : 10)
                : (TidalConfig.nowPlayingShowCover ? 100 : 12);
        int size = TidalConfig.nowPlayingCompact ? 18 : 24;
        int gap = TidalConfig.nowPlayingCompact ? 8 : 10;
        int controlY = TidalConfig.nowPlayingCompact ? 48 : 58;
        int controlX = left + (TidalConfig.nowPlayingCompact ? 8 : 10);
        if (y < controlY || y >= controlY + size) return false;
        int first = controlX;
        int second = first + size + gap;
        int third = second + size + gap;
        if (inside(x, first, size)) return BRIDGE.send("prev");
        if (inside(x, second, size)) return BRIDGE.send("playpause");
        if (inside(x, third, size)) return BRIDGE.send("next");
        return false;
    }

    private static boolean inside(double x, int left, int size) {
        return x >= left && x < left + size;
    }

    private static void acceptTrack(NowPlayingTrack updated) {
        if (!active) return;
        NowPlayingTrack previous = track;
        boolean mediaChanged = previous == null || !previous.sameMedia(updated);
        boolean artChanged = mediaChanged || !previous.sameArtwork(updated);
        if (mediaChanged && updated.isVisibleAt(System.currentTimeMillis())) {
            popupUntilMillis = System.currentTimeMillis() + 8000;
        }
        if (mediaChanged) TidalLyricsRasterizer.clear();
        track = updated;
        if (!artChanged) return;
        long revision = ART_REVISION.incrementAndGet();
        byte[] encoded = updated.artworkData();
        NowPlayingCover decoded = null;
        if (encoded != null && encoded.length > 0) {
            try {
                decoded = NowPlayingCover.decode(encoded);
            } catch (IOException | RuntimeException exception) {
                LOGGER.warn("Could not decode media-session artwork", exception);
            }
        }
        NowPlayingCover ready = decoded;
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            if (revision != ART_REVISION.get()) return;
            releaseCover(client);
            if (!active || ready == null) return;
            uploadCover(client, ready);
        });
    }

    private static void uploadCover(Minecraft client, NowPlayingCover cover) {
        NativeImage image = new NativeImage(NativeImage.Format.RGBA,
                cover.width(), cover.height(), false);
        try {
            int[] pixels = cover.pixels();
            for (int y = 0; y < cover.height(); y++) {
                for (int x = 0; x < cover.width(); x++) {
                    image.setPixel(x, y, ARGB.toABGR(pixels[y * cover.width() + x]));
                }
            }
            coverTexture = new CoverTexture(image);
            client.getTextureManager().register(COVER_TEXTURE, coverTexture);
        } catch (RuntimeException | Error exception) {
            image.close();
            LOGGER.warn("Could not upload media-session artwork", exception);
        }
    }

    private static void releaseCover(Minecraft client) {
        if (coverTexture == null) return;
        client.getTextureManager().release(COVER_TEXTURE);
        coverTexture = null;
    }

    private static final class CoverTexture extends DynamicTexture {
        private CoverTexture(NativeImage image) {
            super(() -> "Tidal media cover", image);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }
}
