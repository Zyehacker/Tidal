package cc.tidal.tidal.graphine;

import cc.tidal.tidal.TidalConfig;
import cc.tidal.tidal.TidalUi;
import cc.tidal.tidal.GraphineGlassRenderer;
import cc.tidal.tidal.LiquidGlassAssets;
import cc.tidal.tidal.graphine.GraphineIconRegistry;
import dev.tidal.graphine.core.Graphine;
import dev.tidal.graphine.draw.DrawContext;
import dev.tidal.graphine.text.GraphineText;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;

public final class GraphineComposer {
    private static final GraphineMotionClock MOTION_CLOCK = new GraphineMotionClock();
    private static DrawContext drawContext;
    private static float uiScale = 1.0f;

    private GraphineComposer() {}

    public record Material(float tintOpacity, float hoverBoost,
                           float pressDim, float shadowOpacity) {
        public static final Material IDENTITY = new Material(1.0f, 0.08f, 0.04f, 1.0f);
        public static final Material WINDOW = new Material(0.34f, 0.05f, 0.03f, 0.26f);
        public static final Material CONTROL = new Material(0.22f, 0.10f, 0.05f, 0.12f);
        public static final Material HUD = new Material(0.34f, 0.06f, 0.04f, 0.18f);
    }

    public static GraphineMotionClock motion() {
        return MOTION_CLOCK;
    }

    public static boolean drawSurface(GuiGraphicsExtractor graphics,
                                      String assetPath,
                                      int x, int y, int width, int height,
                                      String componentId, boolean selected,
                                      boolean hovered, boolean pressed,
                                      Material material, float opacity,
                                      float hoverProgress, float pressProgress) {
        return GraphineGlassRenderer.register(graphics, assetPath, x, y, width, height,
                componentId, selected, hovered, pressed, material, opacity,
                hoverProgress, pressProgress);
    }

    public static void attach(DrawContext context, float screenUiScale) {
        drawContext = context;
        uiScale = Math.max(0.001f, screenUiScale);
    }

    public static void detach() {
        drawContext = null;
        uiScale = 1.0f;
    }

    public static boolean isRecording() {
        return drawContext != null;
    }

    public static DrawContext context() {
        return drawContext;
    }

    public static float uiScale() {
        return uiScale;
    }

    public static void fillRect(GuiGraphicsExtractor graphics, float x, float y,
                                float width, float height, float radius, int color) {
        if (drawContext != null) {
            drawContext.fillRoundRect(x, y, width, height, radius, color);
        } else if (graphics != null) {
            graphics.fill((int) x, (int) y, (int) (x + width), (int) (y + height), color);
        }
    }

    public static void pushClip(GuiGraphicsExtractor graphics, int x, int y,
                                int width, int height) {
        if (drawContext != null) {
            drawContext.push();
            drawContext.clipRoundRect(x, y, width, height, 0f);
        } else if (graphics != null) {
            graphics.enableScissor(x, y, x + width, y + height);
        }
    }

    public static void popClip(GuiGraphicsExtractor graphics) {
        if (drawContext != null) {
            drawContext.pop();
        } else if (graphics != null) {
            graphics.disableScissor();
        }
    }

    public static void drawText(GuiGraphicsExtractor graphics, Font font, String text,
                                float x, int y, int color, boolean bold) {
        if (drawContext == null) return;
        float size = font == null ? 8f
                : Math.max(1f, font.lineHeight / GraphineText.INSTANCE.lineHeight(1f));
        if (TidalConfig.uiTextShadow) {
            GraphineText.INSTANCE.draw(drawContext, text, x + 1f, y + 1f, size,
                    withAlpha(0xFF000000, (color >>> 24) * 3 / 4));
        }
        color = withAlpha(color, Math.round(TidalUi.frameAlpha() * 255f));
        GraphineText.INSTANCE.draw(drawContext, text, x, y, size, color);
        if (bold) GraphineText.INSTANCE.draw(drawContext, text, x + 0.18f, y, size, color);
    }

    public static int textWidth(Font font, String text) {
        if (drawContext == null) return font == null ? 0 : font.width(text);
        float size = font == null ? 8f
                : Math.max(1f, font.lineHeight / GraphineText.INSTANCE.lineHeight(1f));
        return Math.round(GraphineText.INSTANCE.measure(text, size));
    }

    public static String fitText(Font font, String text, int maxWidth) {
        if (drawContext == null) return text;
        float size = font == null ? 8f
                : Math.max(1f, font.lineHeight / GraphineText.INSTANCE.lineHeight(1f));
        return GraphineText.INSTANCE.ellipsize(text, size, Math.max(0, maxWidth));
    }

    public static void drawIcon(GuiGraphicsExtractor graphics, String iconId,
                                int x, int y, int size, int color) {
        if (drawContext == null || size <= 0) return;
        String path = GraphineIconRegistry.resolve(iconId);
        float scale = Math.min((float) size / LiquidGlassAssets.width(path),
                (float) size / LiquidGlassAssets.height(path));
        int width = Math.max(1, Math.round(LiquidGlassAssets.width(path) * scale));
        int height = Math.max(1, Math.round(LiquidGlassAssets.height(path) * scale));
        drawContext.image(path, x + (size - width) / 2f, y + (size - height) / 2f,
                width, height, color);
    }

    public static void drawSvgAsset(GuiGraphicsExtractor graphics, String assetPath,
                                    int x, int y, int width, int height, int color) {
        if (drawContext == null || width <= 0 || height <= 0) return;
        String path = GraphineIconRegistry.resolve(assetPath);
        drawContext.image(path, x, y, width, height, color);
    }

    private static int withAlpha(int color, int alpha) {
        int sourceAlpha = (color >>> 24) & 255;
        int outputAlpha = Math.round(sourceAlpha * Math.max(0, Math.min(255, alpha)) / 255f);
        return (outputAlpha << 24) | (color & 0x00FFFFFF);
    }

    public static float approach(float value, float target, float response,
                                 float deltaSeconds) {
        return MOTION_CLOCK.approach(value, target, response, deltaSeconds);
    }

    public static void beginFrame(float deltaSeconds) {
        if (!TidalConfig.uiAnimations || TidalConfig.reduceMotion) {
            MOTION_CLOCK.clear();
            return;
        }
        MOTION_CLOCK.advance(deltaSeconds);
    }

    public static void clearScreenAnimations() {
        MOTION_CLOCK.clear();
    }

    public static final class Density {
        public static int rowHeight() { return 34; }
        public static int controlHeight() { return 26; }
        public static int gap() { return 6; }
        public static int inset() { return 10; }
    }

    public static final class Duration {
        public static float micro() { return 110.0f; }
        public static float standard() { return 180.0f; }
        public static float page() { return 210.0f; }
        public static float window() { return 210.0f; }
    }
}
