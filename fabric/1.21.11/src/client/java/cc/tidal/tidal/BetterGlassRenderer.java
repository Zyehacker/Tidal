package cc.tidal.tidal;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.tidal.framegen.client.render.FrameGenRenderTargets;
import dev.tidal.framegen.client.render.gl.GlPostCore;
import dev.tidal.framegen.client.render.gl.GlTarget;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public final class BetterGlassRenderer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Better Glass");
    private static final float BEND_FLOOR = 0.65f;
    private static final float DISPERSION_FLOOR = 0.16f;
    private static final int UBO_FLOATS = 40;
    private static final List<GlassSurface> PENDING = new ArrayList<>();
    private static GlTarget backdrop;
    private static boolean unsupportedReported;
    private static boolean renderFailureReported;
    private static boolean disabledForSession;

    private BetterGlassRenderer() {}

    static void registerScreenHooks() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
                ScreenEvents.beforeRender(screen).register((current, graphics,
                        mouseX, mouseY, tickDelta) -> beginFrame()));
    }

    static void beginFrame() {
        PENDING.clear();
    }

    static boolean surface(int x, int y, int width, int height, int radius, String tierId) {
        if (!TidalConfig.betterGlassEnabled || width <= 0 || height <= 0) return false;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (!canQueue(main)) return false;

        double scaleX = LiquidGlassAssets.deviceScaleX();
        double scaleY = LiquidGlassAssets.deviceScaleY();
        int left = TidalUi.snapDevicePixel(x, scaleX);
        int top = TidalUi.snapDevicePixel(y, scaleY);
        int right = TidalUi.snapDevicePixel(x + width, scaleX);
        int bottom = TidalUi.snapDevicePixel(y + height, scaleY);
        int drawWidth = right - left;
        int drawHeight = bottom - top;
        int scissorY = main.height - bottom;
        if (!insideTarget(main, left, scissorY, drawWidth, drawHeight)) return false;

        GlassStyle style = style(tierId);
        float[] config = new float[UBO_FLOATS];
        config[0] = left;
        config[1] = scissorY;
        config[2] = drawWidth;
        config[3] = drawHeight;
        config[4] = Math.min(radius * (float) Math.min(scaleX, scaleY),
                Math.min(drawWidth, drawHeight) * 0.5f);
        config[5] = Math.max(BEND_FLOOR, TidalGlassConfig.settings().bend());
        config[6] = Math.max(DISPERSION_FLOOR, TidalGlassConfig.settings().dispersion());
        config[7] = TidalGlassConfig.settings().frostPx()
                * (float) Math.min(scaleX, scaleY);
        putTint(config, style.tintColor(), style.tintOpacity());
        putScreen(config, main, 0.0f, 0.0f);
        putGrade(config);
        PENDING.add(new GlassSurface(left, scissorY, drawWidth, drawHeight, config));
        return true;
    }

    static boolean radialSector(float centerX, float centerY, float innerRadius, float outerRadius,
                                float centerAngle, float halfAngle, boolean hovered) {
        if (!TidalConfig.betterGlassEnabled || outerRadius <= innerRadius) return false;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (!canQueue(main)) return false;

        double scaleX = LiquidGlassAssets.deviceScaleX();
        double scaleY = LiquidGlassAssets.deviceScaleY();
        int cx = TidalUi.snapDevicePixel(centerX, scaleX);
        int cyTop = TidalUi.snapDevicePixel(centerY, scaleY);
        int outerX = Math.round(outerRadius * (float) scaleX);
        int outerY = Math.round(outerRadius * (float) scaleY);
        int left = cx - outerX;
        int top = cyTop - outerY;
        int scissorY = main.height - top - outerY * 2;
        int scissorWidth = outerX * 2;
        int scissorHeight = outerY * 2;
        if (!insideTarget(main, left, scissorY, scissorWidth, scissorHeight)) return false;

        GlassStyle style = style("card");
        int tintColor = hovered ? TidalTheme.HOVER : style.tintColor();
        float scale = (float) Math.min(scaleX, scaleY);
        float[] config = new float[UBO_FLOATS];
        config[0] = cx;
        config[1] = main.height - cyTop;
        config[2] = innerRadius * scale;
        config[3] = outerRadius * scale;
        config[5] = Math.max(BEND_FLOOR, TidalGlassConfig.settings().bend());
        config[6] = Math.max(DISPERSION_FLOOR, TidalGlassConfig.settings().dispersion());
        config[7] = TidalGlassConfig.settings().frostPx() * scale;
        putTint(config, tintColor, style.tintOpacity());
        putScreen(config, main, 1.0f, 360.0f - centerAngle);
        putGrade(config);
        config[19] = halfAngle;
        PENDING.add(new GlassSurface(left, scissorY, scissorWidth, scissorHeight, config));
        return true;
    }

    private static boolean canQueue(RenderTarget main) {
        if (disabledForSession) return false;
        if (FrameGenRenderTargets.supports(main)) return true;
        if (!unsupportedReported) {
            unsupportedReported = true;
            LOGGER.warn("Better Glass requires the OpenGL render backend; keeping the standard glass appearance");
        }
        return false;
    }

    public static void renderPending() {
        if (PENDING.isEmpty()) return;
        try {
            if (disabledForSession) return;
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            if (!FrameGenRenderTargets.supports(main)) {
                if (!unsupportedReported) {
                    unsupportedReported = true;
                    LOGGER.warn("Better Glass requires the OpenGL render backend; keeping the standard glass appearance");
                }
                return;
            }
            if (backdrop == null) {
                backdrop = new GlTarget("Tidal Better Glass Backdrop",
                        main.width, main.height, false);
            } else {
                backdrop.resize(main.width, main.height);
            }
            GlPostCore.blitColor(FrameGenRenderTargets.framebuffer(main),
                    backdrop.fbo(), main.width, main.height);

            GlPostCore core = GlPostCore.get();
            int program = core.program("better_glass");
            for (GlassSurface surface : PENDING) {
                core.uploadUbo(surface.config());
                core.runPassScissored(program, FrameGenRenderTargets.framebuffer(main),
                        main.width, main.height, new String[]{"InSampler"},
                        new int[]{backdrop.colorTexture()}, true,
                        surface.x(), surface.y(), surface.width(), surface.height());
            }
        } catch (RuntimeException exception) {
            reportFailure(exception);
        } finally {
            PENDING.clear();
        }
    }

    private static void putTint(float[] config, int color, float opacity) {
        config[8] = ((color >>> 16) & 255) / 255.0f;
        config[9] = ((color >>> 8) & 255) / 255.0f;
        config[10] = (color & 255) / 255.0f;
        config[11] = opacity;
    }

    private static void putScreen(float[] config, RenderTarget target,
                                  float mode, float angle) {
        config[12] = target.width;
        config[13] = target.height;
        config[14] = mode;
        config[15] = angle;
    }

    private static void putGrade(float[] config) {
        TidalGlassConfig.Settings settings = TidalGlassConfig.settings();
        config[16] = settings.saturation();
        config[17] = settings.brightness();
        config[18] = settings.contrast();
    }

    private static GlassStyle style(String tierId) {
        TidalGlassConfig.Tier tier = TidalGlassConfig.settings().tiers().get(tierId);
        if (tier == null) tier = TidalGlassConfig.settings().tiers().get("card");
        float opacity = Math.min(0.18f,
                tier.tintOpacity() + TidalGlassConfig.settings().backgroundDim());
        return new GlassStyle(tier.tintColor(), opacity);
    }

    private static boolean insideTarget(RenderTarget target, int x, int y,
                                        int width, int height) {
        return width > 0 && height > 0 && x >= 0 && y >= 0
                && x + width <= target.width && y + height <= target.height;
    }

    private static void reportFailure(RuntimeException exception) {
        disabledForSession = true;
        if (!renderFailureReported) {
            renderFailureReported = true;
            LOGGER.error("Better Glass rendering failed; standard glass will remain active",
                    exception);
        }
    }

    static void close() {
        if (backdrop != null) {
            backdrop.destroy();
            backdrop = null;
        }
        PENDING.clear();
    }

    private record GlassSurface(int x, int y, int width, int height, float[] config) {}
    private record GlassStyle(int tintColor, float tintOpacity) {}
}
