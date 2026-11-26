package cc.tidal.tidal;

import cc.tidal.tidal.graphine.GraphineComposer;
import dev.tidal.graphine.core.Graphine;
import dev.tidal.graphine.draw.DrawContext;
import dev.tidal.graphine.draw.DrawList;
import dev.tidal.graphine.draw.RectLayout;
import dev.tidal.graphine.ui.UiRoot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class GraphineGlassRenderer {
    private static final Set<RegionKey> PENDING = new HashSet<>();
    private static final DrawList STAGING_LIST = new DrawList(1);
    private static UiRoot activeRoot;
    private static int viewportWidthPx;
    private static int viewportHeightPx;

    private GraphineGlassRenderer() {}

    public static boolean register(
            GuiGraphicsExtractor graphics,
            String assetPath, int x, int y, int width, int height, String componentId,
            boolean selected, boolean hovered, boolean pressed,
            GraphineComposer.Material material, float opacity,
            float hoverProgress, float pressProgress) {
        if (graphics == null || width <= 0 || height <= 0) return false;
        if (material == null) material = GraphineComposer.Material.IDENTITY;
        if (!TidalClient.GRAPHINE_BACKEND.isPrepared()) return false;

        LiquidGlassAssets.Asset asset = LiquidGlassAssets.require(assetPath);
        String sourceId = componentId == null || componentId.isBlank()
                ? "asset:" + asset.path() : componentId;
        TidalGlassFrostConfig.Settings settings = TidalGlassFrostConfig.settings();
        int logicalWidth = Math.max(1,
                (int) Math.round(width / LiquidGlassAssets.deviceScaleX()));
        int logicalHeight = Math.max(1,
                (int) Math.round(height / LiquidGlassAssets.deviceScaleY()));
        TidalGlassFrostConfig.Style style = settings.styleFor(
                sourceId, asset.path(), logicalWidth, logicalHeight,
                selected, hovered, pressed);
        if (style == null) {
            TidalGlassFrostConfig.Tier card = settings.tiers().get("card");
            if (card == null) return false;
            style = new TidalGlassFrostConfig.Style(sourceId, settings.frostPx(),
                    Math.min(12, settings.shapeRules().maxRadius()), card,
                    hovered, pressed, card.fill().stops(), card.rim(), settings.bend());
        }

        DrawContext context = GraphineComposer.context();
        if (context != null) {
            List<TidalGlassFrostConfig.Stop> stops = style.fills();
            if (stops.isEmpty()) return false;
            float interactionOpacity = material.tintOpacity()
                    + hoverProgress * material.hoverBoost()
                    - pressProgress * material.pressDim();
            float surfaceOpacity = clamp(opacity * interactionOpacity);
            context.push();
            context.getPaint().reset();
            context.getPaint().radius(style.radius());
            context.getPaint().rim = style.tier().rim() == null
                    ? 0f : style.tier().rim().intensity();
            context.getPaint().backdropBlur = TidalConfig.reduceTransparency
                    ? 0f : style.frostPx() / GraphineComposer.uiScale();
            context.getPaint().saturation = settings.grade().saturation();
            context.getPaint().fillA = color(stops.get(0),
                    style.tier().backing().opacity(), surfaceOpacity);
            context.getPaint().fillB = color(stops.get(stops.size() - 1),
                    style.tier().backing().opacity(), surfaceOpacity);
            context.rect(x, y, width, height);
            context.pop();
            return true;
        }

        Region region = transform(graphics.pose(), style, x, y, width, height,
                material, clamp(opacity), clamp(hoverProgress), clamp(pressProgress));
        if (region == null) return false;
        RegionKey key = new RegionKey(region.x(), region.y(), region.width(),
                region.height(), style.componentId());
        if (PENDING.contains(key)) return true;
        if (!submitGlassRegion(region)) return false;
        PENDING.add(key);
        return true;
    }

    private static boolean submitGlassRegion(Region region) {
        TidalGlassFrostConfig.Style style = region.style();
        List<TidalGlassFrostConfig.Stop> stops = style.fills();
        if (stops.isEmpty()) return false;
        float interactionOpacity = region.material().tintOpacity()
                + region.hoverProgress() * region.material().hoverBoost()
                - region.pressProgress() * region.material().pressDim();
        float opacity = region.opacity() * clamp(interactionOpacity);
        float backingOpacity = style.tier().backing().opacity();

        DrawList list = activeRoot == null ? STAGING_LIST : activeRoot.getList();
        list.clear();
        int f = list.reserveRect();
        int i = list.getLastIntBase();
        list.floats[f + RectLayout.X] = region.x();
        list.floats[f + RectLayout.Y] = region.y();
        list.floats[f + RectLayout.W] = region.width();
        list.floats[f + RectLayout.H] = region.height();
        float radius = Math.max(0f, Math.min(region.radius(),
                Math.min(region.width(), region.height()) * 0.5f));
        list.floats[f + RectLayout.R_TL] = radius;
        list.floats[f + RectLayout.R_TR] = radius;
        list.floats[f + RectLayout.R_BR] = radius;
        list.floats[f + RectLayout.R_BL] = radius;
        list.floats[f + RectLayout.RIM] = style.tier().rim() == null
                ? 0f : style.tier().rim().intensity();
        list.floats[f + RectLayout.ALPHA] = 1f;
        float scale = (float) Math.max(LiquidGlassAssets.deviceScaleX(),
                LiquidGlassAssets.deviceScaleY());
        float blur = TidalConfig.reduceTransparency ? 0f : style.frostPx() * scale;
        list.floats[f + RectLayout.BACKDROP_BLUR] = blur;
        list.floats[f + RectLayout.SATURATION] =
                TidalGlassFrostConfig.settings().grade().saturation();
        list.ints[i + RectLayout.FILL_A] = color(stops.get(0), backingOpacity, opacity);
        list.ints[i + RectLayout.FILL_B] =
                color(stops.get(stops.size() - 1), backingOpacity, opacity);
        list.maxBackdropBlurPx = blur;
        Graphine.INSTANCE.submit(list, viewportWidthPx, viewportHeightPx);
        list.clear();
        return true;
    }

    private static int color(TidalGlassFrostConfig.Stop stop,
                             float backingOpacity, float opacity) {
        int alpha = Math.round(clamp(stop.opacity() + backingOpacity)
                * clamp(opacity) * 255f);
        return (alpha << 24) | (stop.color() & 0x00FFFFFF);
    }

    private static Region transform(
            Matrix3x2fStack pose, TidalGlassFrostConfig.Style style,
            int x, int y, int width, int height, GraphineComposer.Material material,
            float opacity, float hoverProgress, float pressProgress) {
        float x1 = pose.m00() * x + pose.m10() * y + pose.m20();
        float y1 = pose.m01() * x + pose.m11() * y + pose.m21();
        float x2 = pose.m00() * (x + width) + pose.m10() * y + pose.m20();
        float y2 = pose.m01() * (x + width) + pose.m11() * y + pose.m21();
        float x3 = pose.m00() * x + pose.m10() * (y + height) + pose.m20();
        float y3 = pose.m01() * x + pose.m11() * (y + height) + pose.m21();
        float x4 = pose.m00() * (x + width) + pose.m10() * (y + height) + pose.m20();
        float y4 = pose.m01() * (x + width) + pose.m11() * (y + height) + pose.m21();
        float scaleX = (float) LiquidGlassAssets.deviceScaleX();
        float scaleY = (float) LiquidGlassAssets.deviceScaleY();
        int left = (int) Math.floor(Math.min(Math.min(x1, x2), Math.min(x3, x4)) * scaleX);
        int top = (int) Math.floor(Math.min(Math.min(y1, y2), Math.min(y3, y4)) * scaleY);
        int right = (int) Math.ceil(Math.max(Math.max(x1, x2), Math.max(x3, x4)) * scaleX);
        int bottom = (int) Math.ceil(Math.max(Math.max(y1, y2), Math.max(y3, y4)) * scaleY);
        if (right <= left || bottom <= top) return null;

        float radiusX = style.radius() * (float) Math.hypot(pose.m00(), pose.m01()) * scaleX;
        float radiusY = style.radius() * (float) Math.hypot(pose.m10(), pose.m11()) * scaleY;
        float radius = Math.min(Math.min(radiusX, radiusY),
                Math.max(0f, Math.min(right - left, bottom - top) * 0.5f));
        if (radius <= 0f) return null;
        return new Region(left, top, right - left, bottom - top, radius,
                style, material, opacity, hoverProgress, pressProgress);
    }

    public static void beginFrame() {
        PENDING.clear();
        activeRoot = null;
        STAGING_LIST.clear();
    }

    public static void beginUiRoot(UiRoot root, int widthPx, int heightPx) {
        activeRoot = root;
        viewportWidthPx = widthPx;
        viewportHeightPx = heightPx;
    }

    public static void endUiRoot() {
        activeRoot = null;
        STAGING_LIST.clear();
    }

    public static void onResize() {
        PENDING.clear();
        TidalClient.GRAPHINE_BACKEND.release();
        TidalClient.GRAPHINE_BACKEND.invalidateBackdropResources();
    }

    public static void invalidateGpuResources() {
        PENDING.clear();
        TidalClient.GRAPHINE_BACKEND.release();
        TidalClient.GRAPHINE_BACKEND.invalidateBackdropResources();
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private record Region(int x, int y, int width, int height, float radius,
                         TidalGlassFrostConfig.Style style,
                         GraphineComposer.Material material, float opacity,
                         float hoverProgress, float pressProgress) {}

    private record RegionKey(int x, int y, int width, int height, String componentId) {}
}
