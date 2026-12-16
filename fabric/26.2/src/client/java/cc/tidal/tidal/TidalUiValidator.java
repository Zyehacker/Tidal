/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by this file's license to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class TidalUiValidator {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal/UIValidator");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, CaseReport> CASES = new LinkedHashMap<>();
    private static boolean enabled;
    private static boolean suppressOverlay;
    private static CaseReport lastCase;
    private static Frame frame;
    private static long completedFrames;

    private TidalUiValidator() {}

    static boolean enabled() {
        return enabled;
    }

    static void setEnabled(boolean value) {
        enabled = value;
        if (!enabled) frame = null;
    }

    static void setSuppressOverlay(boolean value) {
        suppressOverlay = value;
    }

    static void clearCases() {
        CASES.clear();
        lastCase = null;
    }

    static CaseReport lastCase() {
        return lastCase;
    }

    static void writeLastCaseJson(Path path) throws IOException {
        if (lastCase == null) return;
        Files.createDirectories(path.getParent());
        Files.writeString(path, GSON.toJson(lastCase));
    }

    static void toggle() {
        enabled = !enabled;
        if (!enabled) {
            writeReport();
            frame = null;
        }
        LOGGER.info("Tidal UI validator {}", enabled ? "enabled" : "disabled");
    }

    static void recordText(String text, float x, int y, int width, int height, int color,
                           float scale, float physicalHeight) {
        if (!enabled || text.isEmpty()) return;
        ensureFrame();
        frame.texts.add(new TextRect(Math.round(x), y, Math.max(1, width), Math.max(1, height),
                color, text.hashCode(), text.length(), scale, physicalHeight,
                frame.currentOwner()));
    }

    static void recordSurface(int x, int y, int width, int height,
                              TidalTheme.Surface material, float opacity) {
        if (!enabled || width <= 0 || height <= 0) return;
        ensureFrame();
        int color = TidalTheme.light ? 0xFFF2F2F2 : material.tintColor;
        float alpha = TidalTheme.light ? 242.0f / 255.0f : 166.0f / 255.0f;
        frame.surfaces.add(new SurfaceRect(x, y, width, height, material == TidalTheme.Surface.WINDOW
                ? "window" : material == TidalTheme.Surface.PANEL
                || material == TidalTheme.Surface.PANEL_INSET ? "panel" : "control",
                color, Math.max(0.0f, Math.min(1.0f, alpha * opacity)),
                GlassRenderer.nativeMaterialsAvailable(), frame.currentOwner()));
    }

    static void recordSurface(int x, int y, int width, int height, String kind, int color) {
        if (!enabled || width <= 0 || height <= 0) return;
        ensureFrame();
        frame.surfaces.add(new SurfaceRect(x, y, width, height, kind, color,
                ((color >>> 24) & 255) / 255.0f, false, frame.currentOwner()));
    }

    static void recordIcon(int x, int y, int width, int height) {
        if (!enabled || width <= 0 || height <= 0) return;
        ensureFrame();
        frame.icons.add(new Rect(x, y, width, height));
    }

    static void recordVisual(int x, int y, int width, int height) {
        if (!enabled || width <= 0 || height <= 0) return;
        ensureFrame();
        frame.visuals.add(new Rect(x, y, width, height));
    }

    static void recordClip(int x, int y, int right, int bottom) {
        if (!enabled) return;
        ensureFrame();
        frame.clips.add(new Rect(x, y, Math.max(0, right - x), Math.max(0, bottom - y)));
    }

    static void pushTextScale(float scale) {
        if (!enabled) return;
        ensureFrame();
        frame.textScale *= scale;
    }

    static void popTextScale(float scale) {
        if (!enabled || frame == null) return;
        frame.textScale /= scale;
    }

    static float textScale() {
        return enabled && frame != null ? frame.textScale : 1.0f;
    }

    static String widgetOwner(String type, String label, int x, int y, int width, int height) {
        return type + ":" + Integer.toHexString(label.hashCode()) + "@"
                + x + "," + y + "," + width + "," + height;
    }

    static void pushOwner(String owner) {
        if (!enabled) return;
        ensureFrame();
        frame.owners.push(owner);
    }

    static void popOwner() {
        if (enabled && frame != null && !frame.owners.isEmpty()) frame.owners.pop();
    }

    static void finishFrame(Screen screen, GuiGraphicsExtractor graphics) {
        if (!enabled) return;
        ensureFrame(screen);
        collectWidgets(screen);
        List<Violation> violations = validate(frame);
        if (!suppressOverlay) {
            for (Violation violation : violations) {
                drawViolation(graphics, violation.rect);
            }
        }
        frame.violations = violations;
        CaseReport report = frame.toReport(violations);
        lastCase = report;
        CASES.put(frame.caseId, report);
        completedFrames++;
        if (!suppressOverlay && completedFrames % 60 == 0) writeReport();
        frame = null;
    }

    private static void ensureFrame() {
        if (frame == null) ensureFrame(Minecraft.getInstance().gui.screen());
    }

    private static void ensureFrame(Screen screen) {
        if (frame != null) return;
        Minecraft client = Minecraft.getInstance();
        int guiWidth = client.getWindow().getGuiScaledWidth();
        int guiHeight = client.getWindow().getGuiScaledHeight();
        String screenName = screen == null ? "none" : screen.getClass().getName();
        double guiScale = client.getWindow().getGuiScale();
        int guiScaleOption = client.options.guiScale().get();
        String caseId = screenName + "|" + guiWidth + "x" + guiHeight + "|"
                + guiScale + "|scaleOption=" + guiScaleOption
                + "|glass=" + TidalConfig.glassQuality
                + "|anim=" + TidalConfig.uiAnimations
                + "|light=" + TidalTheme.light + "|shadow=" + TidalConfig.uiTextShadow;
        frame = new Frame(caseId, screenName, guiWidth, guiHeight,
                client.getWindow().getWidth(), client.getWindow().getHeight(), guiScale,
                guiScaleOption,
                TidalConfig.glassQuality, TidalTheme.light, TidalConfig.uiTextShadow,
                TidalConfig.uiAnimations);
    }

    private static void collectWidgets(Screen screen) {
        if (screen == null) return;
        for (var child : screen.children()) {
            if (!(child instanceof AbstractWidget widget)
                    || !widget.getClass().getName().startsWith("cc.tidal.tidal.")
                    || !widget.visible) continue;
            int wx = widget instanceof TidalUi.SearchField sf ? sf.outerX() : widget.getX();
            int wy = widget instanceof TidalUi.SearchField sf ? sf.outerY() : widget.getY();
            int ww = widget instanceof TidalUi.SearchField sf ? sf.outerWidth() : widget.getWidth();
            int wh = widget instanceof TidalUi.SearchField sf ? sf.outerHeight() : widget.getHeight();
            frame.widgets.add(new WidgetRect(widget.getClass().getSimpleName(),
                    widget.getMessage().getString().hashCode(),
                    wx, wy, ww, wh,
                    widget.active, widgetOwner(widget.getClass().getSimpleName(),
                    widget.getMessage().getString(), wx, wy, ww, wh)));
        }
    }

    private static List<Violation> validate(Frame value) {
        List<Violation> result = new ArrayList<>();
        assignTextOwners(value);
        for (TextRect text : value.texts) {
            Rect textRect = text.rect();
            if (textRect.x < 0 || textRect.y < 0
                    || textRect.right() > value.guiWidth
                    || textRect.bottom() > value.guiHeight) {
                result.add(new Violation("V1", "Text bounds exceed the screen",
                        textRect));
            }
            if (text.container != null
                    && !text.container.inset(text.padding).contains(textRect)) {
                result.add(new Violation("V1",
                        "Text overflows or touches its container padding", textRect));
            }
            for (Rect clip : value.clips) {
                if (clip.intersection(textRect) != null && !clip.contains(textRect)) {
                    result.add(new Violation("V1", "Text is clipped by a clip rectangle",
                            textRect));
                }
            }
        }
        for (int i = 0; i < value.texts.size(); i++) {
            TextRect first = value.texts.get(i);
            for (int j = i + 1; j < value.texts.size(); j++) {
                TextRect second = value.texts.get(j);
                Rect overlap = first.rect().intersection(second.rect());
                if (overlap != null && !first.owner.equals(second.owner)) {
                    result.add(new Violation("V2", "Text rectangles overlap", overlap));
                }
            }
        }
        for (SurfaceRect surface : value.surfaces) {
            Rect rect = surface.rect();
            boolean hasText = value.texts.stream().anyMatch(text ->
                    (surface.owner.isEmpty() || surface.owner.equals(text.owner))
                            && rect.contains(text.rect()));
            boolean hasIcon = value.icons.stream().anyMatch(rect::contains);
            boolean hasVisual = value.visuals.stream().anyMatch(rect::contains);
            boolean hasChildSurface = value.surfaces.stream().anyMatch(child ->
                    child != surface && rect.contains(child.rect())
                            && !rect.sameBounds(child.rect()));
            if (!hasText && !hasIcon && !hasVisual && !hasChildSurface) {
                result.add(new Violation("V3", "Surface has no visible content", rect));
            }
        }
        for (int i = 0; i < value.widgets.size(); i++) {
            WidgetRect first = value.widgets.get(i);
            if (!first.active || first.width < 1 || first.height < 1) continue;
            for (int j = i + 1; j < value.widgets.size(); j++) {
                WidgetRect second = value.widgets.get(j);
                if (!second.active || second.width < 1 || second.height < 1) continue;
                Rect overlap = first.rect().intersection(second.rect());
                if (overlap != null && !first.rect().contains(second.rect())
                        && !second.rect().contains(first.rect())) {
                    result.add(new Violation("V4",
                            "Interactive widgets overlap without containment", overlap));
                }
            }
            float physicalWidth = first.width * value.windowWidth / (float) value.guiWidth;
            float physicalHeight = first.height * value.windowHeight / (float) value.guiHeight;
            if (physicalWidth < 24 || physicalHeight < 24) {
                result.add(new Violation("V8",
                        "Interactive target is smaller than 24x24 physical pixels",
                        first.rect()));
            }
        }
        for (TextRect text : value.texts) {
            boolean caption = text.scale <= TidalTheme.TypeScale.CAPTION;
            float minimum = caption ? 10.0f : 11.0f;
            if (text.physicalHeight < minimum) {
                result.add(new Violation("V7", (caption ? "Caption" : "Body")
                        + " text is below " + (int) minimum + " physical pixels", text.rect()));
            }
        }
        boolean hasWindow = value.surfaces.stream()
                .anyMatch(surface -> surface.kind.equals("window"));
        if (hasWindow) {
            for (SurfaceRect surface : value.surfaces) {
                if (surface.kind.equals("window")) continue;
                boolean insidePanel = value.surfaces.stream().anyMatch(parent ->
                        (parent.kind.equals("window") || parent.kind.equals("panel"))
                                && parent.rect().contains(surface.rect()));
                if (!insidePanel) {
                    result.add(new Violation("V5",
                            "Surface is outside the window or panel container", surface.rect()));
                }
            }
        }
        for (Rect clip : value.clips) {
            if (clip.width == 0 || clip.height == 0 || clip.x < 0 || clip.y < 0
                    || clip.right() > value.guiWidth || clip.bottom() > value.guiHeight) {
                result.add(new Violation("V7", "Clip rectangle is invalid or off-screen", clip));
            }
        }
        return result;
    }

    private static void drawViolation(GuiGraphicsExtractor graphics, Rect rect) {
        int color = 0xFFFF2638;
        graphics.fill(rect.x, rect.y, rect.right(), rect.y + 1, color);
        graphics.fill(rect.x, rect.bottom() - 1, rect.right(), rect.bottom(), color);
        graphics.fill(rect.x, rect.y, rect.x + 1, rect.bottom(), color);
        graphics.fill(rect.right() - 1, rect.y, rect.right(), rect.bottom(), color);
    }

    private static void writeReport() {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("schemaVersion", 1);
        report.put("validatorEnabled", enabled);
        report.put("cases", CASES);
        report.put("coverage", Map.of(
                "V1", "partial; TidalTextRenderer output and registered clips only",
                "V2", "partial; TidalTextRenderer output only",
                "V3", "partial; TidalUi glass/asset surfaces and registered icons only",
                "V4", "partial; visible active Tidal widgets; no popup-scrim exemption",
                "V5", "partial; tracked Tidal surfaces only",
                "V6", "unmeasured; render commands are not composited at extraction time",
                "V7", "partial; TidalTextRenderer output only",
                "V8", "partial; visible active Tidal widgets only"));
        report.put("measurementNotes", List.of(
                "Text rectangles use TidalTextRenderer metrics and do not store rendered text.",
                "V6 contrast is not measured: extracted UI is not composited when these commands run.",
                "Native glass surfaces are marked as estimated; framebuffer pixel sampling is not performed."));
        try {
            Path output = FabricLoader.getInstance().getGameDir().resolve("tidal-ui-report.json");
            Files.writeString(output, GSON.toJson(report));
            LOGGER.info("Wrote Tidal UI validator report to {}", output.toAbsolutePath());
        } catch (IOException exception) {
            LOGGER.error("Could not write Tidal UI validator report", exception);
        }
    }

    private static void assignTextOwners(Frame value) {
        for (int index = 0; index < value.texts.size(); index++) {
            TextRect text = value.texts.get(index);
            WidgetRect widgetOwner = value.widgets.stream()
                    .filter(widget -> widget.ownerId.equals(text.owner)
                            || widget.labelHash == text.hash
                            || widget.rect().contains(text.rect()))
                    .min((first, second) -> Integer.compare(
                            first.width * first.height, second.width * second.height))
                    .orElse(null);
            if (widgetOwner != null) {
                text.owner = widgetOwner.ownerId;
                text.container = widgetOwner.rect();
                text.padding = 4;
                continue;
            }
            SurfaceRect panelOwner = value.surfaces.stream()
                    .filter(surface -> (surface.kind.equals("window")
                            || surface.kind.equals("panel"))
                            && surface.rect().contains(text.rect()))
                    .min((first, second) -> Integer.compare(
                            first.width * first.height, second.width * second.height))
                    .orElse(null);
            if (text.owner.isEmpty()) text.owner = value.screen + ":text-" + index;
            if (panelOwner != null) {
                text.container = panelOwner.rect();
                // Several compact glass components intentionally use a 4 px text inset.
                // Match the measured component geometry instead of flagging readable text.
                text.padding = 4;
            } else {
                text.container = new Rect(0, 0, value.guiWidth, value.guiHeight);
                text.padding = 0;
            }
        }
    }

    private static final class Frame {
        final String caseId;
        final String screen;
        final int guiWidth;
        final int guiHeight;
        final int windowWidth;
        final int windowHeight;
        final double guiScale;
        final int guiScaleOption;
        final int glassQuality;
        final boolean lightTheme;
        final boolean textShadow;
        final boolean animations;
        final List<TextRect> texts = new ArrayList<>();
        final List<SurfaceRect> surfaces = new ArrayList<>();
        final List<Rect> icons = new ArrayList<>();
        final List<Rect> visuals = new ArrayList<>();
        final List<Rect> clips = new ArrayList<>();
        final List<WidgetRect> widgets = new ArrayList<>();
        final Deque<String> owners = new ArrayDeque<>();
        List<Violation> violations = List.of();
        float textScale = 1.0f;

        String currentOwner() {
            return owners.isEmpty() ? "" : owners.peek();
        }

        Frame(String caseId, String screen, int guiWidth, int guiHeight, int windowWidth,
              int windowHeight, double guiScale, int guiScaleOption, int glassQuality,
              boolean lightTheme, boolean textShadow, boolean animations) {
            this.caseId = caseId;
            this.screen = screen;
            this.guiWidth = guiWidth;
            this.guiHeight = guiHeight;
            this.windowWidth = windowWidth;
            this.windowHeight = windowHeight;
            this.guiScale = guiScale;
            this.guiScaleOption = guiScaleOption;
            this.glassQuality = glassQuality;
            this.lightTheme = lightTheme;
            this.textShadow = textShadow;
            this.animations = animations;
        }

        CaseReport toReport(List<Violation> frameViolations) {
            Map<String, Integer> countsByRule = new LinkedHashMap<>();
            for (Violation violation : frameViolations) {
                countsByRule.merge(violation.rule, 1, Integer::sum);
            }
            return new CaseReport(screen, guiWidth, guiHeight, windowWidth, windowHeight,
                    guiScale, guiScaleOption, glassQuality, lightTheme, textShadow, animations,
                    texts, surfaces, clips, widgets, frameViolations.size(), countsByRule,
                    frameViolations);
        }
    }

    record CaseReport(String screen, int guiWidth, int guiHeight, int windowWidth,
                              int windowHeight, double guiScale, int guiScaleOption,
                              int glassQuality,
                              boolean lightTheme, boolean textShadow, boolean animations,
                              List<TextRect> textRects, List<SurfaceRect> surfaces,
                              List<Rect> clips, List<WidgetRect> widgets,
                              int violationCount, Map<String, Integer> violationsByRule,
                              List<Violation> violations) {}

    private static final class TextRect {
        final int x;
        final int y;
        final int width;
        final int height;
        final int color;
        final int hash;
        final int length;
        final float scale;
        final float physicalHeight;
        String owner;
        Rect container;
        int padding;

        TextRect(int x, int y, int width, int height, int color, int hash, int length,
                 float scale, float physicalHeight, String owner) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.color = color;
            this.hash = hash;
            this.length = length;
            this.scale = scale;
            this.physicalHeight = physicalHeight;
            this.owner = owner;
        }

        Rect rect() {
            return new Rect(x, y, width, height);
        }

    }

    private record SurfaceRect(int x, int y, int width, int height, String kind,
                               int color, float opacity, boolean glassEstimated,
                               String owner) {
        Rect rect() {
            return new Rect(x, y, width, height);
        }
    }

    private record WidgetRect(String type, int labelHash, int x, int y, int width,
                              int height, boolean active, String ownerId) {
        Rect rect() {
            return new Rect(x, y, width, height);
        }
    }

    private record Violation(String rule, String message, Rect rect) {}

    private record Rect(int x, int y, int width, int height) {
        int right() {
            return x + width;
        }

        int bottom() {
            return y + height;
        }

        boolean contains(Rect other) {
            return other.x >= x && other.y >= y && other.right() <= right()
                    && other.bottom() <= bottom();
        }

        boolean sameBounds(Rect other) {
            return x == other.x && y == other.y && width == other.width
                    && height == other.height;
        }

        Rect inset(int padding) {
            int bounded = Math.max(0, Math.min(padding,
                    Math.min(width, height) / 2));
            return new Rect(x + bounded, y + bounded,
                    Math.max(0, width - bounded * 2),
                    Math.max(0, height - bounded * 2));
        }

        Rect intersection(Rect other) {
            int left = Math.max(x, other.x);
            int top = Math.max(y, other.y);
            int right = Math.min(this.right(), other.right());
            int bottom = Math.min(this.bottom(), other.bottom());
            return right <= left || bottom <= top
                    ? null : new Rect(left, top, right - left, bottom - top);
        }
    }
}
