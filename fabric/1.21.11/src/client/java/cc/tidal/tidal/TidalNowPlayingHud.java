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
            FabricLoader.getInstance().getConfigDir(), TidalNowPlayingHud::acceptTrack);
    private static final AtomicLong ART_REVISION = new AtomicLong();
    private static volatile NowPlayingTrack track = NowPlayingTrack.empty();
    private static volatile boolean active;
    private static DynamicTexture coverTexture;
    private static long inactiveAt;

    private TidalNowPlayingHud() {}

    static int width(TidalModule module) {
        return (int) Math.ceil(WIDTH * module.scale);
    }

    static int height(TidalModule module) {
        return (int) Math.ceil(HEIGHT * module.scale);
    }

    static void tick(Minecraft client) {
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
        int x = TidalHud.x(module, viewportWidth);
        int y = TidalHud.y(module, viewportHeight);
        int scaledWidth = width(module);
        int scaledHeight = height(module);
        TidalHud.drawModuleBackground(graphics, module, x, y, scaledWidth, scaledHeight);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(module.scale, module.scale);

        int textX = 12;
        int right = WIDTH - 12;
        if (TidalConfig.nowPlayingShowCover) {
            int coverSize = 62;
            TidalUi.roundedFillSmooth(graphics, 12, 12, coverSize, coverSize,
                    TidalUi.withOpacity(module.backgroundColor, 0.72f),
                    TidalHud.cornerRadius(module, coverSize, coverSize));
            if (coverTexture != null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, COVER_TEXTURE,
                        12, 12, 0, 0, coverSize, coverSize, 96, 96);
            } else {
                graphics.fill(28, 38, 34, 50, animatedColor(module.accentColor));
                graphics.fill(38, 31, 44, 57, animatedColor(module.accentColor));
                graphics.fill(48, 36, 54, 52, animatedColor(module.accentColor));
            }
            textX = 88;
        }
        int contentWidth = Math.max(1, right - textX);
        TidalUi.strongLabel(graphics, client.font,
                TidalUi.fitText(client.font, current.title(), contentWidth),
                textX, 15, module.textColor);
        if (!current.artist().isBlank()) {
            TidalUi.label(graphics, client.font,
                    TidalUi.fitText(client.font, current.artist(), contentWidth),
                    textX, 34, module.textColor == TidalTheme.PRIMARY
                            ? TidalTheme.SECONDARY : module.textColor);
        }
        if (TidalConfig.nowPlayingShowProgress) {
            int progressY = 68;
            int progressWidth = Math.max(1, right - textX);
            graphics.fill(textX, progressY, textX + progressWidth, progressY + 3,
                    TidalUi.withOpacity(module.textColor,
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
        int width = Math.min(300, viewportWidth - 24);
        int height = 78;
        int x = viewportWidth - width - 18;
        int y = Math.max(12, Math.min(viewportHeight - height - 52,
                viewportHeight / 2 + 76));
        TidalUi.cleanCard(graphics, x, y, width, height);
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
        TidalUi.strongLabel(graphics, client.font,
                TidalUi.fitText(client.font, current.title(), contentWidth),
                textX, y + 12, TidalUi.PRIMARY);
        if (!current.artist().isBlank()) {
            TidalUi.label(graphics, client.font,
                    TidalUi.fitText(client.font, current.artist(), contentWidth),
                    textX, y + 30, TidalUi.SECONDARY);
        }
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

    private static int animatedColor(int color) {
        return TidalUi.withOpacity(color, TidalUi.frameAlpha());
    }

    private static void acceptTrack(NowPlayingTrack updated) {
        if (!active) return;
        NowPlayingTrack previous = track;
        boolean artChanged = previous == null || !previous.sameMedia(updated)
                || !previous.sameArtwork(updated);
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
