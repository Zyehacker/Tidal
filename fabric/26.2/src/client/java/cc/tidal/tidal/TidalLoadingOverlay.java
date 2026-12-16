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

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

final class TidalLoadingOverlay extends AbstractWidget {
    private static final Identifier BRAND_LOGO = Identifier.fromNamespaceAndPath(
            "tidal", "textures/gui/liquid-glass/tidal/brand/logo.png");
    private static final Map<Screen, TidalLoadingOverlay> OVERLAYS = new WeakHashMap<>();
    private static final long COMPLETION_FADE_NANOS = 320_000_000L;
    private final WeakReference<Screen> loadingScreen;
    private final String stage;
    private boolean registered;
    private long readyAtNanos;

    TidalLoadingOverlay(int width, int height, Screen loadingScreen) {
        super(0, 0, width, height, Component.literal("Tidal loading overlay"));
        this.loadingScreen = new WeakReference<>(loadingScreen);
        this.stage = stageFor(loadingScreen);
        active = false;
    }

    static TidalLoadingOverlay forScreen(Screen screen, int width, int height) {
        synchronized (OVERLAYS) {
            TidalLoadingOverlay overlay = OVERLAYS.get(screen);
            if (overlay == null) {
                overlay = new TidalLoadingOverlay(width, height, screen);
                OVERLAYS.put(screen, overlay);
            }
            return overlay;
        }
    }

    boolean markRegistered() {
        if (registered) return false;
        registered = true;
        return true;
    }

    private static String stageFor(Screen screen) {
        return switch (screen.getClass().getSimpleName()) {
            case "ConnectScreen" -> "Connecting to server";
            case "ReceivingLevelScreen" -> "Receiving world data";
            default -> "Loading terrain";
        };
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                             int mouseY, float delta) {
        float alpha = 1.0f;
        Screen screen = loadingScreen.get();
        if (screen instanceof LevelLoadingScreen levelLoading
                && ((cc.tidal.tidal.mixin.TidalLevelLoadingScreenAccessor) levelLoading)
                .tidal$getLoadTracker().isLevelReady()) {
            if (readyAtNanos == 0) readyAtNanos = System.nanoTime();
            float t = Math.min(1.0f, (System.nanoTime() - readyAtNanos)
                    / (float) COMPLETION_FADE_NANOS);
            alpha = 1.0f - TidalMotion.easeStandard(t);
        } else {
            readyAtNanos = 0;
        }
        int screenWidth = net.minecraft.client.Minecraft.getInstance()
                .getWindow().getGuiScaledWidth();
        int screenHeight = net.minecraft.client.Minecraft.getInstance()
                .getWindow().getGuiScaledHeight();
        graphics.fill(0, 0, screenWidth, screenHeight,
                TidalUi.withAlpha(0xFF07090E, Math.round(alpha * 255)));
        int centerX = screenWidth / 2;
        int centerY = screenHeight / 2;
        var font = net.minecraft.client.Minecraft.getInstance().font;
        int logoSize = 48;
        graphics.blit(RenderPipelines.GUI_TEXTURED, BRAND_LOGO,
                centerX - logoSize / 2, centerY - 74, 0, 0,
                logoSize, logoSize, 1920, 1920, 1920, 1920,
                TidalUi.withAlpha(0xFFFFFFFF, Math.round(alpha * 255)));
        TidalUi.centeredLabel(graphics, font, "TIDAL", centerX, centerY - 18,
                TidalUi.withAlpha(0xFFF3F5F9, Math.round(alpha * 255)));
        TidalUi.centeredLabel(graphics, font, stage, centerX, centerY + 1,
                TidalUi.withAlpha(0xFFB8C0CC, Math.round(alpha * 255)));

        int trackWidth = Math.max(1, Math.min(screenWidth - 32,
                Math.min(196, Math.max(112, screenWidth / 4))));
        int trackX = centerX - trackWidth / 2;
        int trackY = centerY + 29;
        graphics.fill(trackX, trackY, trackX + trackWidth, trackY + 2,
                TidalUi.withAlpha(0xFF29303D, Math.round(alpha * 255)));
        if (screen instanceof LevelLoadingScreen levelLoading
                && ((cc.tidal.tidal.mixin.TidalLevelLoadingScreenAccessor) levelLoading)
                .tidal$getLoadTracker().hasProgress()) {
            float progress = Math.max(0.0f, Math.min(1.0f,
                    ((cc.tidal.tidal.mixin.TidalLevelLoadingScreenAccessor) levelLoading)
                            .tidal$getLoadTracker().serverProgress()));
            graphics.fill(trackX, trackY, trackX + Math.round(trackWidth * progress),
                    trackY + 2,
                    TidalUi.withAlpha(TidalTheme.ACCENT, Math.round(alpha * 255)));
        } else {
            int segmentWidth = Math.min(trackWidth, Math.max(24, trackWidth / 4));
            int travel = trackWidth - segmentWidth;
            int segmentX = trackX;
            if (travel > 0) {
                int position = (int) ((System.nanoTime() / 8_000_000L) % (travel * 2L));
                segmentX += position <= travel ? position : travel * 2 - position;
            }
            graphics.fill(segmentX, trackY, segmentX + segmentWidth, trackY + 2,
                    TidalUi.withAlpha(TidalTheme.ACCENT, Math.round(alpha * 255)));
        }
    }

    @Override
    protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
