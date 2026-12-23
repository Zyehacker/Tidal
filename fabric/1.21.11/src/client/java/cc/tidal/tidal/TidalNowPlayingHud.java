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
import com.mojang.blaze3d.textures.FilterMode;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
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
    private static final int HEIGHT = 86;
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
    private static long popupUntilMillis;
    private static long inactiveAt;

    private TidalNowPlayingHud() {}

    static int width(TidalModule module) {
        return (int) Math.ceil((WIDTH + TidalHud.modulePadding(module) * 2)
                * TidalHud.moduleScale(module));
    }

    static int height(TidalModule module) {
        return (int) Math.ceil((HEIGHT + TidalHud.modulePadding(module) * 2)
                * TidalHud.moduleScale(module));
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
        BRIDGE.close();
        track = NowPlayingTrack.empty();
        releaseCover(client);
    }

    static NowPlayingTrack currentTrack() {
        return track;
    }

    static void render(GuiGraphics graphics, Minecraft client,
                       TidalModule module, boolean preview) {
        NowPlayingTrack current = track;
        long now = System.currentTimeMillis();
        if ((!module.enabled && !preview) || !current.isVisibleAt(now)) return;
        int viewportWidth = client.getWindow().getGuiScaledWidth();
        int viewportHeight = client.getWindow().getGuiScaledHeight();
        int scaledWidth = width(module);
        int scaledHeight = height(module);
        int padding = TidalHud.modulePadding(module);
        float scale = TidalHud.moduleScale(module);
        boolean popup = popupUntilMillis > now && client.screen == null;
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

        int textX = padding;
        int right = WIDTH - padding;
        if (TidalConfig.nowPlayingShowCover) {
            int coverSize = 62;
            TidalUi.roundedFillSmooth(graphics, padding, 12, coverSize, coverSize,
                    TidalUi.withOpacity(TidalHud.moduleBackgroundColor(module),
                            TidalHud.moduleBackgroundOpacity(module) / 100.0f),
                    TidalHud.cornerRadius(module, coverSize, coverSize));
            if (coverTexture != null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, COVER_TEXTURE,
                        padding, 12, 0, 0, coverSize, coverSize, 96, 96);
            } else {
                graphics.fill(padding + 16, 38, padding + 22, 50,
                        animatedColor(module.accentColor));
                graphics.fill(padding + 26, 31, padding + 32, 57,
                        animatedColor(module.accentColor));
                graphics.fill(padding + 36, 36, padding + 42, 52,
                        animatedColor(module.accentColor));
            }
            textX = padding + 76;
        }
        int contentWidth = Math.max(1, right - textX);
        int titleColor = TidalHud.moduleTextColor(module);
        String title = current.title();
        int titleWidth = TidalUi.textWidth(client.font, title);
        int titleCenterX = switch (TidalHud.moduleTextAlignment(module)) {
            case "left" -> textX + titleWidth / 2;
            case "right" -> right - titleWidth / 2;
            default -> textX + contentWidth / 2;
        };
        TidalLyricsRasterizer.draw(graphics, current.title(),
                titleCenterX, 14, contentWidth, 14, titleColor);
        if (!current.artist().isBlank()) {
            int artistWidth = TidalUi.textWidth(client.font, current.artist());
            int artistCenterX = switch (TidalHud.moduleTextAlignment(module)) {
                case "left" -> textX + artistWidth / 2;
                case "right" -> right - artistWidth / 2;
                default -> textX + contentWidth / 2;
            };
            TidalLyricsRasterizer.draw(graphics, current.artist(),
                    artistCenterX, 34, contentWidth, 12,
                    titleColor == TidalTheme.PRIMARY ? TidalTheme.SECONDARY : titleColor);
        }
        if (TidalConfig.nowPlayingShowProgress) {
            int progressY = 68;
            int progressWidth = Math.max(1, right - textX);
            graphics.fill(textX, progressY, textX + progressWidth, progressY + 3,
                    TidalUi.withOpacity(titleColor,
                            0.22f * TidalUi.frameAlpha()));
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
        pose.popMatrix();
    }

    static void renderTitleCard(GuiGraphics graphics, Minecraft client,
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
            TidalUi.roundedFillSmooth(graphics, coverX, coverY, coverSize, coverSize,
                    TidalUi.withOpacity(module.backgroundColor, 0.72f), 7);
            if (coverTexture != null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, COVER_TEXTURE,
                        coverX, coverY, 0, 0, coverSize, coverSize, 96, 96);
            }
            textX = coverX + coverSize + 10;
        }
        int contentWidth = Math.max(1, x + width - textX - 12);
        TidalLyricsRasterizer.draw(graphics, current.title(),
                textX + contentWidth / 2, y + 12, contentWidth, 14, TidalUi.PRIMARY);
        if (!current.artist().isBlank()) {
            TidalLyricsRasterizer.draw(graphics, current.artist(),
                    textX + contentWidth / 2, y + 30, contentWidth, 12, TidalUi.SECONDARY);
        }
        TidalLyricsRasterizer.draw(graphics, TidalLyricsHud.currentLineText(now),
                textX + contentWidth / 2, y + 48, contentWidth, 12, TidalUi.PRIMARY);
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

    private static String statusText(NowPlayingTrack current) {
        return "unsupported_os".equals(current.app())
                ? "Now Playing is unsupported on this operating system"
                : "Now Playing only works with Spotify";
    }

    private static int animatedColor(int color) {
        return TidalUi.withOpacity(color, TidalUi.frameAlpha());
    }

    private static void acceptTrack(NowPlayingTrack updated) {
        if (!active) return;
        NowPlayingTrack previous = track;
        boolean mediaChanged = previous == null || !previous.sameMedia(updated);
        boolean artChanged = mediaChanged
                || !previous.sameArtwork(updated);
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
