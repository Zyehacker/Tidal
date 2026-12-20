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

import net.minecraft.ChatFormatting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

final class TidalUi {
    private static final Identifier MAIN_WALLPAPER = Identifier.fromNamespaceAndPath(
            "tidal", "textures/gui/background/main.png");
    static int BACKGROUND = TidalTheme.BACKGROUND;
    static int SURFACE = TidalTheme.SURFACE;
    static int ELEVATED = TidalTheme.ELEVATED;
    static int INTERACTIVE = TidalTheme.INTERACTIVE;
    static int HOVER = TidalTheme.HOVER;
    static int PRIMARY = TidalTheme.PRIMARY;
    static int SECONDARY = TidalTheme.SECONDARY;
    static int MUTED = TidalTheme.MUTED;
    static int DISABLED = TidalTheme.DISABLED;
    static int ACCENT = TidalTheme.ACCENT;
    static int ACCENT_HOVER = TidalTheme.ACCENT_HOVER;
    static int ACCENT_PRESSED = TidalTheme.ACCENT_PRESSED;
    static int ACCENT_SURFACE = TidalTheme.ACCENT_SURFACE;
    static final int SUCCESS = TidalTheme.SUCCESS;
    static final int WARNING = TidalTheme.WARNING;
    static final int ERROR = TidalTheme.ERROR;
    static final int CARD_CONTENT_INSET =
            LiquidGlassAssets.require("tidal/ui/polyglass_module_card").safeArea().left();
    private static int BORDER = TidalTheme.BORDER;
    private static int BORDER_ELEVATED = TidalTheme.BORDER_ELEVATED;
    private static int BORDER_FOCUS = TidalTheme.ACCENT_FOCUS;
    private static final int MAX_STRONG_TEXT_LENGTH = 512;
    private static final int STRONG_TEXT_CACHE_SIZE = 256;
    private static final Map<String, Component> STRONG_TEXT =
            new LinkedHashMap<>(STRONG_TEXT_CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Component> eldest) {
                    return size() > STRONG_TEXT_CACHE_SIZE;
                }
            };
    private static String wrappedText;
    private static int wrappedWidth;
    private static List<String> wrappedLines = List.of();
    private static float frameAlpha = 1.0f;
    private static boolean hoverSuppressed;

    private TidalUi() {}

    static void setHoverSuppressed(boolean value) {
        hoverSuppressed = value;
    }

    static boolean hoverSuppressed() {
        return hoverSuppressed;
    }

    static void applyThemePalette() {
        BACKGROUND = TidalTheme.BACKGROUND;
        SURFACE = TidalTheme.SURFACE;
        ELEVATED = TidalTheme.ELEVATED;
        INTERACTIVE = TidalTheme.INTERACTIVE;
        HOVER = TidalTheme.HOVER;
        PRIMARY = TidalTheme.PRIMARY;
        SECONDARY = TidalTheme.SECONDARY;
        MUTED = TidalTheme.MUTED;
        DISABLED = TidalTheme.DISABLED;
        ACCENT = TidalTheme.ACCENT;
        ACCENT_HOVER = TidalTheme.ACCENT_HOVER;
        ACCENT_PRESSED = TidalTheme.ACCENT_PRESSED;
        ACCENT_SURFACE = TidalTheme.ACCENT_SURFACE;
        BORDER = TidalTheme.BORDER;
        BORDER_ELEVATED = TidalTheme.BORDER_ELEVATED;
        BORDER_FOCUS = TidalTheme.ACCENT_FOCUS;
    }

    static long nowMillis() {
        return System.nanoTime() / 1_000_000L;
    }

    static void setFrameAlpha(float alpha) {
        frameAlpha = Math.max(0.0f, Math.min(1.0f, alpha));
    }

    static float frameAlpha() { return frameAlpha; }

    static void drawBackdropDim(GuiGraphicsExtractor graphics, int width, int height) {
        drawBackdropDim(graphics, width, height, TidalTheme.Glass.BACKDROP_DIM_ALPHA);
    }

    static void drawBackdropDim(GuiGraphicsExtractor graphics, int width, int height,
                                int alpha) {
        int boundedAlpha = Math.max(0,
                Math.min(TidalTheme.Glass.BACKDROP_DIM_ALPHA, alpha));
        if (boundedAlpha > 0) {
            if (GlassRenderer.requestBackdropDim(boundedAlpha / 255.0f)) return;
            graphics.fill(0, 0, width, height, boundedAlpha << 24);
        }
    }

    /** Flat low-cost wallpaper fallback used when native glass is unavailable. */
    static void drawMainWallpaperFallback(GuiGraphicsExtractor graphics,
                                          int width, int height) {
        if (width <= 0 || height <= 0) return;
        float screenAspect = width / (float) height;
        int sourceX = 0;
        int sourceY = 0;
        int sourceWidth = 1920;
        int sourceHeight = 1080;
        if (screenAspect < 1920.0f / 1080.0f) {
            sourceWidth = Math.max(1, Math.round(1080 * screenAspect));
            sourceX = Math.round((1920 - sourceWidth) * 0.44f);
        } else {
            sourceHeight = Math.max(1, Math.round(1920 / screenAspect));
            sourceY = Math.round((1080 - sourceHeight) * 0.53f);
        }
        graphics.blit(RenderPipelines.GUI_TEXTURED, MAIN_WALLPAPER, 0, 0,
                sourceX, sourceY, width, height, sourceWidth, sourceHeight,
                1920, 1080, 0xFFFFFFFF);
        graphics.fill(0, 0, width, height, withAlpha(0xFF090D18, 74));
    }

    static void drawAsset(GuiGraphicsExtractor graphics, String path, int x, int y,
                          int width, int height) {
        drawAsset(graphics, path, x, y, width, height, 0xFFFFFFFF);
    }

    static void drawIcon(GuiGraphicsExtractor graphics, String name, int x, int y, int tint) {
        String polyGlassIcon = polyGlassUiIcon(name);
        String path = polyGlassIcon == null ? "icons/" + name : polyGlassIcon;
        TidalIcon icon = TidalIcon.byLegacyName(path);
        if (icon == null) {
            warnUnmappedIcon(path);
            return;
        }
        drawIcon(graphics, icon, x, y, 16, tint);
    }

    static void drawIcon(GuiGraphicsExtractor graphics, TidalIcon icon, int x, int y,
                         int logicalSize, int tint) {
        if (icon == null || logicalSize <= 0 || MISSING_ICONS.contains(icon)) return;
        TidalUiValidator.recordIcon(x, y, logicalSize, logicalSize);
        int guiScale = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
        int size = icon.bestSize(logicalSize * guiScale);
        Identifier texture = iconTexture(icon, size);
        if (texture == null) return;
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0,
                logicalSize, logicalSize, size, size, size, size,
                withOpacity(tint, frameAlpha));
    }

    private static Identifier iconTexture(TidalIcon icon, int size) {
        Map<Integer, Identifier> sizes = ICON_TEXTURES.computeIfAbsent(icon,
                ignored -> new LinkedHashMap<>());
        Identifier cached = sizes.get(size);
        if (cached != null) return cached;
        String fileName = icon.name().toLowerCase(Locale.ROOT) + "_" + size;
        Identifier id = Identifier.fromNamespaceAndPath("tidal", "icons/lucide/" + fileName);
        try (var input = TidalUi.class.getResourceAsStream(
                "/assets/tidal/textures/gui/icons/lucide/" + fileName + ".png")) {
            if (input == null) {
                MISSING_ICONS.add(icon);
                return null;
            }
            com.mojang.blaze3d.platform.NativeImage image =
                    com.mojang.blaze3d.platform.NativeImage.read(input);
            LinearTexture texture = new LinearTexture("Tidal icon " + fileName, image);
            Minecraft.getInstance().getTextureManager().register(id, texture);
            sizes.put(size, id);
            return id;
        } catch (java.io.IOException | RuntimeException exception) {
            MISSING_ICONS.add(icon);
            return null;
        }
    }

    static void outline(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                        int color) {
        roundedOutline(graphics, x, y, width, height, color, 8);
    }

    static void outline(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                        int color, int radius) {
        roundedOutline(graphics, x, y, width, height, color, radius);
    }

    private static void roundedOutline(GuiGraphicsExtractor graphics, int x, int y,
                                       int width, int height, int color, int radius) {
        roundedControl(graphics, x, y, width, height, color, 0, radius);
    }

    static void roundedRect(GuiGraphicsExtractor graphics, int x, int y, int width,
                            int height, int borderColor, int fillColor, int radius) {
        roundedControl(graphics, x, y, width, height, borderColor, fillColor, radius);
    }

    /**
     * Pose-local rounded rect (plain fills). The glass outline path ignores the
     * caller's pose transform, so scaled/translated callers (HUD modules) must
     * use this instead of {@link #roundedRect}.
     */
    static void roundedRectLocal(GuiGraphicsExtractor graphics, int x, int y, int width,
                                 int height, int borderColor, int fillColor, int radius) {
        if (width <= 0 || height <= 0) return;
        int boundedRadius = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
        if (((borderColor >>> 24) & 255) == 0) {
            roundedFillSmooth(graphics, x, y, width, height, fillColor, boundedRadius);
            return;
        }
        drawRoundedOutline(graphics, x, y, width, height, borderColor, boundedRadius);
        if (width > 2 && height > 2 && ((fillColor >>> 24) & 255) > 0) {
            roundedFillSmooth(graphics, x + 1, y + 1, width - 2, height - 2,
                    fillColor, Math.max(0, boundedRadius - 1));
        }
    }

    private static void drawRoundedOutline(GuiGraphicsExtractor graphics, int x, int y,
                                           int width, int height, int color, int radius) {
        int innerWidth = width - 2;
        int innerHeight = height - 2;
        int innerRadius = Math.max(0, radius - 1);
        for (int row = 0; row < height; row++) {
            double outerInset = roundedInset(width, height, radius, row);
            double outerLeft = x + outerInset;
            double outerRight = x + width - outerInset;
            if (row == 0 || row == height - 1 || innerWidth <= 0 || innerHeight <= 0) {
                fillRoundedSpan(graphics, outerLeft, outerRight, y + row, color);
                continue;
            }
            double innerInset = roundedInset(innerWidth, innerHeight, innerRadius, row - 1);
            double innerLeft = x + 1 + innerInset;
            double innerRight = x + width - 1 - innerInset;
            fillRoundedSpan(graphics, outerLeft, Math.min(outerRight, innerLeft),
                    y + row, color);
            fillRoundedSpan(graphics, Math.max(outerLeft, innerRight), outerRight,
                    y + row, color);
        }
    }

    private static double roundedInset(int width, int height, int radius, int row) {
        int cornerRow = row < radius ? row : row >= height - radius ? height - 1 - row : -1;
        if (cornerRow < 0 || radius <= 0) return 0.0;
        double dy = radius - cornerRow - 0.5;
        return radius - Math.sqrt(Math.max(0.0, radius * (double) radius - dy * dy));
    }

    private static void fillRoundedSpan(GuiGraphicsExtractor graphics, double left,
                                        double right, int y, int color) {
        if (right <= left) return;
        int alpha = (color >>> 24) & 255;
        int leftPixel = (int) Math.floor(left);
        int rightPixel = (int) Math.floor(right);
        if (leftPixel == rightPixel) {
            int coverage = Math.round(alpha * (float) (right - left));
            if (coverage > 0) {
                graphics.fill(leftPixel, y, leftPixel + 1, y + 1,
                        withAlpha(color, coverage));
            }
            return;
        }
        if (left != leftPixel) {
            int coverage = Math.round(alpha * (float)
                    (Math.min(right, leftPixel + 1.0) - left));
            if (coverage > 0) {
                graphics.fill(leftPixel, y, leftPixel + 1, y + 1,
                        withAlpha(color, coverage));
            }
        }
        int fullLeft = (int) Math.ceil(left);
        int fullRight = rightPixel;
        if (fullRight > fullLeft) {
            graphics.fill(fullLeft, y, fullRight, y + 1, color);
        }
        if (right != rightPixel) {
            int coverage = Math.round(alpha * (float) (right - rightPixel));
            if (coverage > 0) {
                graphics.fill(rightPixel, y, rightPixel + 1, y + 1,
                        withAlpha(color, coverage));
            }
        }
    }

    private static float poseScaleX(GuiGraphicsExtractor graphics) {
        return Math.abs(graphics.pose().m00());
    }

    private static float poseScaleY(GuiGraphicsExtractor graphics) {
        return Math.abs(graphics.pose().m11());
    }

    private static float poseTransformX(GuiGraphicsExtractor graphics, float x) {
        var pose = graphics.pose();
        return pose.m00() * x + pose.m20();
    }

    private static float poseTransformY(GuiGraphicsExtractor graphics, float y) {
        var pose = graphics.pose();
        return pose.m11() * y + pose.m21();
    }

    private static void roundedControl(GuiGraphicsExtractor graphics, int x, int y,
                                       int width, int height, int borderColor,
                                       int fillColor, int radius) {
        if (width <= 0 || height <= 0) return;
        float sx = poseScaleX(graphics);
        float sy = poseScaleY(graphics);
        float tx = poseTransformX(graphics, x);
        float ty = poseTransformY(graphics, y);
        if (GlassRenderer.roundedShape(tx, ty, width * sx, height * sy,
                radius * Math.min(sx, sy), borderColor, fillColor)) return;
        roundedRectLocal(graphics, x, y, width, height, borderColor, fillColor, radius);
    }

    static void roundedSdfFill(GuiGraphicsExtractor graphics, int x, int y, int width,
                               int height, int color, int radius) {
        if (width <= 0 || height <= 0 || ((color >>> 24) & 255) == 0) return;
        float sx = poseScaleX(graphics);
        float sy = poseScaleY(graphics);
        float tx = poseTransformX(graphics, x);
        float ty = poseTransformY(graphics, y);
        if (GlassRenderer.roundedShape(tx, ty, width * sx, height * sy,
                radius * Math.min(sx, sy), 0, color)) return;
        roundedFillSmooth(graphics, x, y, width, height, color, radius);
    }

    static void roundedSdfShape(GuiGraphicsExtractor graphics, int x, int y, int width,
                                int height, int borderColor, int fillColor, int radius) {
        if (width <= 0 || height <= 0) return;
        float sx = poseScaleX(graphics);
        float sy = poseScaleY(graphics);
        float tx = poseTransformX(graphics, x);
        float ty = poseTransformY(graphics, y);
        if (GlassRenderer.roundedShape(tx, ty, width * sx, height * sy,
                radius * Math.min(sx, sy), borderColor, fillColor)) return;
        roundedRectLocal(graphics, x, y, width, height, borderColor, fillColor, radius);
    }

    /** Anti-aliased rounded fill: corner rows get coverage-blended edge pixels. */
    static void roundedFillSmooth(GuiGraphicsExtractor graphics, int x, int y, int width,
                                  int height, int color, int radius) {
        if (width <= 0 || height <= 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
        if (r == 0) {
            graphics.fill(x, y, x + width, y + height, color);
            return;
        }
        int alpha = (color >>> 24) & 255;
        if (alpha == 0) return;
        for (int row = 0; row < height; row++) {
            double leftEdge = 0;
            double rightEdge = width;
            int cornerRow = row < r ? row : row >= height - r ? height - 1 - row : -1;
            if (cornerRow >= 0) {
                double dy = r - cornerRow - 0.5;
                double inset = r - Math.sqrt(Math.max(0.0, r * (double) r - dy * dy));
                leftEdge = inset;
                rightEdge = width - inset;
            }
            int opaqueLeft = (int) Math.ceil(leftEdge);
            int opaqueRight = (int) Math.floor(rightEdge);
            if (opaqueRight > opaqueLeft) {
                graphics.fill(x + opaqueLeft, y + row, x + opaqueRight, y + row + 1, color);
            }
            if (leftEdge > 0 && leftEdge < width) {
                int px = (int) Math.floor(leftEdge);
                double coverage = px + 1 - leftEdge;
                if (coverage > 0.01 && coverage < 0.99) {
                    graphics.fill(x + px, y + row, x + px + 1, y + row + 1,
                            withAlpha(color, Math.round(alpha * (float) coverage)));
                }
            }
            if (rightEdge > 0 && rightEdge < width) {
                int px = (int) Math.floor(rightEdge);
                double coverage = rightEdge - px;
                if (coverage > 0.01 && coverage < 0.99 && px != (int) Math.floor(leftEdge)) {
                    graphics.fill(x + px, y + row, x + px + 1, y + row + 1,
                            withAlpha(color, Math.round(alpha * (float) coverage)));
                }
            }
        }
    }

    private static void circle(GuiGraphicsExtractor graphics, int centerX, int centerY,
                              int radius, int color) {
        for (int row = -radius; row <= radius; row++) {
            int half = (int) Math.floor(Math.sqrt(Math.max(0.0,
                    radius * (double) radius - row * (double) row)));
            graphics.fill(centerX - half, centerY + row, centerX + half + 1,
                    centerY + row + 1, color);
        }
    }

    static void drawTooltip(GuiGraphicsExtractor graphics, Font font, String text,
                            int anchorX, int anchorY, int anchorWidth, int anchorHeight) {
        drawTooltip(graphics, font, text, anchorX, anchorY, anchorWidth, anchorHeight, false);
    }

    static void drawTooltip(GuiGraphicsExtractor graphics, Font font, String text,
                            int anchorX, int anchorY, int anchorWidth, int anchorHeight,
                            boolean preferBelow) {
        if (text == null || text.isBlank()) return;
        Minecraft client = Minecraft.getInstance();
        int screenWidth = client.getWindow().getGuiScaledWidth();
        int screenHeight = client.getWindow().getGuiScaledHeight();
        int maxTextWidth = Math.max(1, Math.min(220, screenWidth - 28));
        java.util.List<String> lines = wrapTooltipText(font, text, maxTextWidth - 16);
        int tooltipWidth = 16;
        for (String line : lines) tooltipWidth = Math.max(tooltipWidth,
                textWidth(font, line) + 16);
        tooltipWidth = Math.min(maxTextWidth, tooltipWidth);
        int maxHeight = Math.max(1, screenHeight - 12);
        int maxLines = Math.max(1, (maxHeight - 8) / font.lineHeight);
        if (lines.size() > maxLines) {
            lines = new java.util.ArrayList<>(lines.subList(0, maxLines));
            int last = lines.size() - 1;
            lines.set(last, fitText(font, lines.get(last), maxTextWidth - 24) + "…");
        }
        int tooltipHeight = Math.min(maxHeight, 8 + lines.size() * font.lineHeight);

        int x = anchorX + (anchorWidth - tooltipWidth) / 2;
        x = Math.max(6, Math.min(x, screenWidth - tooltipWidth - 6));
        int aboveY = anchorY - tooltipHeight - 8;
        int belowY = anchorY + anchorHeight + 8;
        int y;
        if (preferBelow && belowY + tooltipHeight <= screenHeight - 6) {
            y = belowY;
        } else if (aboveY >= 6) {
            y = aboveY;
        } else if (belowY + tooltipHeight <= screenHeight - 6) {
            y = belowY;
        } else {
            int aboveSpace = Math.max(0, anchorY - 14);
            int belowSpace = Math.max(0, screenHeight - anchorY - anchorHeight - 14);
            boolean placeAbove = aboveSpace >= belowSpace;
            int availableHeight = Math.max(aboveSpace, belowSpace);
            int availableLines = (availableHeight - 8) / font.lineHeight;
            if (availableLines < 1) return;
            if (lines.size() > availableLines) {
                lines = new java.util.ArrayList<>(lines.subList(0, availableLines));
                int last = lines.size() - 1;
                lines.set(last, fitText(font, lines.get(last), maxTextWidth - 24) + "…");
            }
            tooltipHeight = Math.min(availableHeight,
                    8 + lines.size() * font.lineHeight);
            y = placeAbove ? anchorY - tooltipHeight - 8
                    : anchorY + anchorHeight + 8;
        }
        y = Math.max(6, Math.min(y, screenHeight - tooltipHeight - 6));
        if (y < anchorY + anchorHeight && y + tooltipHeight > anchorY) return;

        panel(graphics, x, y, tooltipWidth, tooltipHeight,
                withAlpha(TidalTheme.ELEVATED, 0xF2), 6);
        int textY = y + 4;
        for (String line : lines) {
            label(graphics, font, line, x + 8, textY, PRIMARY);
            textY += font.lineHeight;
        }
    }

    private static java.util.List<String> wrapTooltipText(Font font, String text,
                                                           int maxWidth) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        java.util.List<String> words = java.util.Arrays.asList(text.trim().split("\\s+"));
        StringBuilder line = new StringBuilder();
        for (String word : words) {
            if (line.length() == 0) {
                line.append(fitText(font, word, maxWidth));
            } else if (textWidth(font, line + " " + word) <= maxWidth) {
                line.append(' ').append(word);
            } else {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            }
        }
        if (line.length() > 0) lines.add(line.toString());
        if (lines.size() > 1) {
            String last = lines.get(lines.size() - 1);
            if (!last.contains(" ")) {
                int previous = lines.size() - 2;
                String[] previousWords = lines.get(previous).split("\\s+");
                if (previousWords.length >= 2) {
                    lines.set(previous, lines.get(previous).substring(
                            0, lines.get(previous).lastIndexOf(' ')));
                    lines.set(lines.size() - 1,
                            previousWords[previousWords.length - 1] + " " + last);
                }
            }
        }
        return lines;
    }

    static void drawToggle(GuiGraphicsExtractor graphics, int x, int y, int maxWidth,
                           int maxHeight, float progress, float hover, boolean enabled) {
        progress = Math.max(0.0f, Math.min(1.0f, progress));
        hover = enabled ? Math.max(0.0f, Math.min(1.0f, hover)) : 0.0f;
        int width = Math.min(maxWidth, 40);
        int height = Math.min(maxHeight, 22);
        int drawX = x + (maxWidth - width) / 2, drawY = y + (maxHeight - height) / 2;
        drawAsset(graphics, "components/toggle_off", drawX, drawY, width, height,
                withAlpha(0xFFFFFFFF, Math.round((1.0f - progress) * 255)));
        drawAsset(graphics, "components/toggle_on", drawX, drawY, width, height,
                withAlpha(0xFFFFFFFF, Math.round(progress * 255)));
        int knobX = drawX + 3 + Math.round(progress * 18.0f);
        int knobAlpha = Math.round(frameAlpha
                * (enabled ? 0.75f + progress * 0.25f : 0.55f) * 255);
        drawAsset(graphics, "components/toggle_knob", knobX, drawY + 3, 16, 16,
                withAlpha(0xFFFFFFFF, knobAlpha));
    }

    static String moduleIconPath(TidalModule module) {
        if (TidalIcon.byModuleId(module.id) == null) {
            throw new IllegalStateException("Missing module icon for " + module.id);
        }
        return "icons/modules/" + module.id;
    }

    private static final Map<TidalIcon, Map<Integer, Identifier>> ICON_TEXTURES =
            new java.util.EnumMap<>(TidalIcon.class);
    private static final java.util.Set<TidalIcon> MISSING_ICONS =
            java.util.EnumSet.noneOf(TidalIcon.class);
    private static final java.util.Set<String> UNMAPPED_ICONS = new java.util.HashSet<>();

    private static void warnUnmappedIcon(String path) {
        if (UNMAPPED_ICONS.add(path)) {
            org.slf4j.LoggerFactory.getLogger("Tidal Icons")
                    .warn("Unmapped icon {}", path);
        }
    }

    private static final class LinearTexture extends DynamicTexture {
        LinearTexture(String label, NativeImage image) {
            super(() -> label, image);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }

    static void drawAsset(GuiGraphicsExtractor graphics, String path, int x, int y,
                          int width, int height, int tint) {
        if (width <= 0 || height <= 0) return;
        if (isMonochromeIcon(path)) TidalUiValidator.recordIcon(x, y, width, height);
        tint = withOpacity(tint, frameAlpha);
        TidalTheme.Surface material = TidalTheme.Surface.forAsset(path);
        if (material != null) {
            boolean overlay = isMaterialOverlay(path);
            if (overlay && !GlassRenderer.nativeMaterialsAvailable()) return;
            float alpha = ((tint >>> 24) & 255) / 255.0f;
            float borderOpacity = overlay ? frameAlpha : alpha;
            drawSurface(graphics, x, y, width, height, material, alpha, borderOpacity, overlay);
            return;
        }
        if (GlassRenderer.surfaceForAsset(path, x, y, width, height, tint)) return;
        if (isMonochromeIcon(path)) tint = (tint & 0xFF000000) | 0x00FFFFFF;
        if (path.startsWith("icons/") || path.startsWith("tidal/modules/")) {
            TidalIcon icon = path.startsWith("icons/")
                    ? TidalIcon.byLegacyName(path) : TidalIcon.byModuleId(
                    path.substring(path.lastIndexOf('/') + 1));
            if (icon == null) {
                warnUnmappedIcon(path);
                return;
            }
            drawIcon(graphics, icon, x, y, Math.min(width, height), tint);
            return;
        }
        if (path.startsWith("tidal/ui/")) {
            TidalIcon icon = TidalIcon.byLegacyName(path);
            if (icon != null) {
                drawIcon(graphics, icon, x, y, Math.min(width, height), tint);
                return;
            }
        }
        if (path.startsWith("tidal/ui/polyglass_module_card")) {
            boolean hover = path.endsWith("_hover") || path.endsWith("card_hover");
            roundedControl(graphics, x, y, width, height,
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * (hover ? 96 : 41))),
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * (hover ? 20 : 0))), 16);
            return;
        }
        if (path.startsWith("tidal/ui/polyglass_card")) {
            boolean hover = path.endsWith("_hover") || path.endsWith("card_hover");
            roundedControl(graphics, x, y, width, height,
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * (hover ? 96 : 41))),
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * (hover ? 20 : 0))), 16);
            return;
        }
        if (path.startsWith("borders/selected-outline")) {
            roundedControl(graphics, x, y, width, height,
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 102)),
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 26)), 16);
            return;
        }
        if (path.startsWith("borders/focus-ring")) {
            roundedOutline(graphics, x, y, width, height,
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 128)), 14);
            return;
        }
        if (path.startsWith("controls/slider-track")
                || path.startsWith("controls/slider-fill")
                || path.startsWith("components/slider_track")
                || path.startsWith("components/slider_fill")) {
            boolean fill = path.startsWith("controls/slider-fill")
                    || path.startsWith("components/slider_fill");
            int alpha = fill ? 255 : path.endsWith("disabled") ? 38 : 64;
            roundedPanel(graphics, x, y, width, height,
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * alpha)), height / 2);
            return;
        }
        if (path.startsWith("controls/knob-") || path.startsWith("components/slider_thumb")) {
            int fill = withAlpha(tint, Math.round(frameAlpha
                    * (path.endsWith("disabled") ? 166 : 255)));
            roundedSdfFill(graphics, x, y, width, height, fill,
                    Math.max(1, Math.min(width, height) / 2));
            return;
        }
        if (!LiquidGlassAssets.contains(path)) return;
        LiquidGlassAssets.Asset asset = LiquidGlassAssets.require(path);
        if (asset.scaling() == LiquidGlassAssets.Scaling.FIXED
                && (width != asset.width() || height != asset.height())) {
            throw new IllegalArgumentException("Fixed texture " + path + " must be drawn at "
                    + asset.width() + "x" + asset.height());
        }
        if (asset.scaling() == LiquidGlassAssets.Scaling.STRETCH_X && height != asset.height()) {
            throw new IllegalArgumentException("Stretch-X texture " + path
                    + " must preserve its manifest height");
        }
        if (asset.scaling() == LiquidGlassAssets.Scaling.STRETCH_Y && width != asset.width()) {
            throw new IllegalArgumentException("Stretch-Y texture " + path
                    + " must preserve its manifest width");
        }
        net.minecraft.resources.Identifier texture = asset.currentColorTint()
                ? LiquidGlassAssets.texture(asset, tint) : LiquidGlassAssets.texture(asset);
        if (texture == null) return;
        if (asset.path().startsWith("tidal/")) {
            tint = (tint & 0xFF000000) | 0x00FFFFFF;
        }
        double scaleX = LiquidGlassAssets.deviceScaleX();
        double scaleY = LiquidGlassAssets.deviceScaleY();
        int deviceX = snapDevicePixel(x, scaleX);
        int deviceY = snapDevicePixel(y, scaleY);
        int deviceRight = snapDevicePixel(x + width, scaleX);
        int deviceBottom = snapDevicePixel(y + height, scaleY);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.scale((float) (1.0 / scaleX), (float) (1.0 / scaleY));
        try {
            drawAssetDevice(graphics, asset, texture, deviceX, deviceY,
                    deviceRight - deviceX, deviceBottom - deviceY, tint);
        } finally {
            pose.popMatrix();
        }
    }

    private static boolean isMaterialOverlay(String path) {
        return path.endsWith("_hover") || path.endsWith("_pressed")
                || path.endsWith("-hover") || path.endsWith("-pressed")
                || path.equals("components/button_hover")
                || path.equals("components/button_pressed");
    }

    static void surface(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                        TidalTheme.Surface material) {
        drawSurface(graphics, x, y, width, height, material, frameAlpha, frameAlpha, false);
    }

    static boolean hudGlass(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                            int radius, float alpha, float borderOpacity) {
        if (width <= 0 || height <= 0 || !GlassRenderer.nativeMaterialsAvailable()) return false;
        float sx = poseScaleX(graphics);
        float sy = poseScaleY(graphics);
        float tx = poseTransformX(graphics, x);
        float ty = poseTransformY(graphics, y);
        float scale = Math.min(sx, sy);
        return GlassRenderer.surface(tx, ty, width * sx, height * sy,
                radius * scale, TidalTheme.Surface.HUD_GLASS,
                alpha * frameAlpha, borderOpacity * frameAlpha, false);
    }

    private static void drawSurface(GuiGraphicsExtractor graphics, int x, int y,
                                    int width, int height, TidalTheme.Surface material,
                                    float alpha) {
        drawSurface(graphics, x, y, width, height, material, alpha, alpha, false);
    }

    private static void drawSurface(GuiGraphicsExtractor graphics, int x, int y,
                                    int width, int height, TidalTheme.Surface material,
                                    float alpha, float borderOpacity, boolean blendOverlay) {
        if (width <= 0 || height <= 0) return;
        TidalUiValidator.recordSurface(x, y, width, height, material, alpha);
        float sx = poseScaleX(graphics);
        float sy = poseScaleY(graphics);
        float tx = poseTransformX(graphics, x);
        float ty = poseTransformY(graphics, y);
        if (GlassRenderer.surface(tx, ty, width * sx, height * sy,
                material, alpha, borderOpacity, blendOverlay)) return;
        int fill = TidalTheme.light
                ? withAlpha(0xFFFFFFFF, Math.round(242 * alpha))
                : withAlpha(material.tintColor, Math.round(166 * alpha));
        roundedPanel(graphics, x, y, width, height, fill, material.radius);
        roundedOutline(graphics, x, y, width, height,
                withAlpha(TidalTheme.BORDER_ELEVATED,
                        Math.round(material.borderAlpha * borderOpacity * 255.0f)),
                material.radius);
        int highlight = Math.round(material.topHighlight * alpha * 255.0f);
        if (highlight > 0 && width > material.radius * 2) {
            graphics.fill(x + material.radius, y + 1,
                    x + width - material.radius, y + 2,
                    withAlpha(0xFFFFFFFF, highlight));
        }
    }

    private static boolean isMonochromeIcon(String path) {
        return path.startsWith("icons/") || path.startsWith("tidal/modules/")
                || path.startsWith("tidal/actions/") || path.startsWith("tidal/ui/nav_")
                || path.startsWith("tidal/ui/pref_") || path.startsWith("tidal/ui/hud_")
                || path.equals("tidal/ui/settings_gear") || path.equals("tidal/ui/search")
                || path.equals("tidal/ui/close") || path.equals("tidal/ui/arrow_back")
                || path.equals("tidal/ui/arrow_forward") || path.equals("tidal/ui/chevron_down");
    }

    static int snapDevicePixel(double logicalCoordinate, double deviceScale) {
        if (!Double.isFinite(logicalCoordinate) || !Double.isFinite(deviceScale)
                || deviceScale <= 0) {
            throw new IllegalArgumentException("Invalid device coordinate or scale");
        }
        return (int) Math.round(logicalCoordinate * deviceScale);
    }

    private static void drawAssetDevice(GuiGraphicsExtractor graphics,
                                        LiquidGlassAssets.Asset asset,
                                        net.minecraft.resources.Identifier texture,
                                        int x, int y, int width, int height, int tint) {
        int deviceWidth = LiquidGlassAssets.deviceWidth(asset);
        int deviceHeight = LiquidGlassAssets.deviceHeight(asset);
        int sourceLeft = asset.scaledInsetX(asset.nineSlice().left(), deviceWidth);
        int sourceRight = asset.scaledInsetX(asset.nineSlice().right(), deviceWidth);
        int sourceTop = asset.scaledInsetY(asset.nineSlice().top(), deviceHeight);
        int sourceBottom = asset.scaledInsetY(asset.nineSlice().bottom(), deviceHeight);
        // Source insets are device pixels; destinations are GUI logical pixels.
        // Keep the manifest radii on the destination grid to avoid doubling the
        // corner size (and overflowing short controls on HiDPI displays).
        int left = asset.scaling() == LiquidGlassAssets.Scaling.NINE_SLICE_Y
                ? 0 : asset.nineSlice().left();
        int right = asset.scaling() == LiquidGlassAssets.Scaling.NINE_SLICE_Y
                ? 0 : asset.nineSlice().right();
        int top = asset.scaling() == LiquidGlassAssets.Scaling.NINE_SLICE_X
                ? 0 : asset.nineSlice().top();
        int bottom = asset.scaling() == LiquidGlassAssets.Scaling.NINE_SLICE_X
                ? 0 : asset.nineSlice().bottom();
        if (asset.scaling() == LiquidGlassAssets.Scaling.FIXED
                || asset.scaling() == LiquidGlassAssets.Scaling.STRETCH_X
                || asset.scaling() == LiquidGlassAssets.Scaling.STRETCH_Y) {
            blitAssetSlice(graphics, texture, deviceWidth, deviceHeight, 0, 0,
                    deviceWidth, deviceHeight, x, y, width, height, tint);
            return;
        }
        if (width < left + right || height < top + bottom) {
            throw new IllegalArgumentException("Texture " + asset.path() + " is smaller than its "
                    + "nine-slice insets at " + width + "x" + height);
        }
        for (int row = 0; row < 3; row++) {
            int sourceY = row == 0 ? 0 : row == 1 ? sourceTop : deviceHeight - sourceBottom;
            int sourceHeight = row == 0 ? sourceTop
                    : row == 1 ? deviceHeight - sourceTop - sourceBottom : sourceBottom;
            int destY = row == 0 ? y : row == 1 ? y + top : y + height - bottom;
            int destHeight = row == 0 ? top : row == 1 ? height - top - bottom : bottom;
            for (int column = 0; column < 3; column++) {
                int sourceX = column == 0 ? 0 : column == 1 ? sourceLeft
                        : deviceWidth - sourceRight;
                int sourceWidth = column == 0 ? sourceLeft
                        : column == 1 ? deviceWidth - sourceLeft - sourceRight : sourceRight;
                int destX = column == 0 ? x : column == 1 ? x + left : x + width - right;
                int destWidth = column == 0 ? left : column == 1 ? width - left - right : right;
                if (sourceWidth > 0 && sourceHeight > 0 && destWidth > 0 && destHeight > 0) {
                    blitAssetSlice(graphics, texture, deviceWidth, deviceHeight,
                            sourceX, sourceY, sourceWidth, sourceHeight,
                            destX, destY, destWidth, destHeight, tint);
                }
            }
        }
    }

    private static void blitAssetSlice(GuiGraphicsExtractor graphics,
                                       net.minecraft.resources.Identifier texture,
                                       int textureWidth, int textureHeight,
                                       int u, int v, int sourceWidth, int sourceHeight,
                                       int x, int y, int width, int height, int tint) {
        if (width <= 0 || height <= 0) return;
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, width, height,
                sourceWidth, sourceHeight, textureWidth, textureHeight, tint);
    }

    static void panel(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                      int color, int radius) {
        if (width <= 0 || height <= 0) return;
        drawSurface(graphics, x, y, width, height, TidalTheme.Surface.PANEL, frameAlpha);
    }

    /** Common window surface and header used by independent Tidal screens. */
    static void windowShell(GuiGraphicsExtractor graphics, Font font, int x, int y,
                            int width, int height, String title, String subtitle) {
        windowSurface(graphics, x, y, width, height);
        header(graphics, font, x, y, width, title, subtitle);
    }

    static void header(GuiGraphicsExtractor graphics, Font font, int x, int y, int width,
                       String title, String subtitle) {
        int titleWidth = Math.max(0, width - 48);
        String fittedTitle = fitText(font, title,
                Math.round(titleWidth / TidalTheme.TypeScale.TITLE));
        TidalTextRenderer.draw(graphics, font, fittedTitle, x + 24, y + 14, PRIMARY, true,
                TidalTheme.TypeScale.TITLE);
        if (subtitle != null && !subtitle.isBlank()) {
            captionLabel(graphics, font,
                    fitText(font, subtitle, Math.max(0, width - 48)),
                    x + 24, y + 36, SECONDARY);
        }
        graphics.fill(x + 16, y + 60, x + width - 16, y + 61, BORDER);
    }

    static void windowSurface(GuiGraphicsExtractor graphics, int x, int y,
                              int width, int height) {
        drawSurface(graphics, x, y, width, height, TidalTheme.Surface.WINDOW, frameAlpha);
    }

    static int windowWidth(int screenWidth) {
        return Math.max(520, Math.min(900, screenWidth - 48));
    }

    static int windowHeight(int screenHeight) {
        return Math.max(320, Math.min(560, screenHeight - 48));
    }

    static void roundedPanel(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                             int color, int radius) {
        if (width <= 0 || height <= 0) return;
        int boundedRadius = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
        if (boundedRadius == 0) {
            graphics.fill(x, y, x + width, y + height, color);
            return;
        }
        for (int row = 0; row < height; row++) {
            int cornerRow = row < boundedRadius ? row
                    : row >= height - boundedRadius ? height - 1 - row : -1;
            double verticalDistance = cornerRow < 0
                    ? 0.0 : boundedRadius - cornerRow - 0.5;
            int inset = cornerRow < 0 ? 0 : (int) Math.ceil(boundedRadius
                    - Math.sqrt((double) boundedRadius * boundedRadius
                    - verticalDistance * verticalDistance));
            graphics.fill(x + inset, y + row, x + width - inset, y + row + 1, color);
        }
    }

    static void cleanCard(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        cleanCard(graphics, x, y, width, height, false);
    }

    static void cleanCard(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                          boolean hovered) {
        card(graphics, x, y, width, height, hovered);
    }

    static void card(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                     boolean hovered) {
        drawSurface(graphics, x, y, width, height, TidalTheme.Surface.PANEL,
                frameAlpha * (hovered ? 1.0f : 0.94f));
    }

    static void emptyState(GuiGraphicsExtractor graphics, Font font, String title,
                           String detail, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        card(graphics, x, y, width, height, false);
        int contentWidth = Math.max(1, width - 24);
        String fittedTitle = fitText(font, title, Math.max(1,
                Math.round(contentWidth / TidalTheme.TypeScale.SECTION)));
        int titleWidth = strongWidth(font, fittedTitle);
        List<String> details = wrapText(font, detail, contentWidth);
        int maxDetailLines = Math.max(1,
                (height - font.lineHeight - 20) / font.lineHeight);
        if (details.size() > maxDetailLines) {
            details = details.subList(0, maxDetailLines);
        }
        int contentHeight = font.lineHeight + 8 + details.size() * font.lineHeight;
        int textY = y + Math.max(8, (height - contentHeight) / 2);
        strongLabel(graphics, font, fittedTitle, x + (width - titleWidth) / 2, textY, PRIMARY);
        textY += font.lineHeight + 8;
        for (String line : details) {
            centeredLabel(graphics, font, fitText(font, line, contentWidth),
                    x + width / 2, textY, SECONDARY);
            textY += font.lineHeight;
        }
    }

    static void skeleton(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                         int radius) {
        if (width <= 0 || height <= 0) return;
        TidalUiValidator.recordVisual(x, y, width, height);
        roundedPanel(graphics, x, y, width, height,
                withAlpha(SECONDARY, Math.round(frameAlpha * 34)), radius);
        if (!TidalConfig.uiAnimations || width < 8) return;
        int shineWidth = Math.max(4, width / 5);
        float progress = (nowMillis() % 1000L) / 1000.0f;
        int shineX = x - shineWidth + Math.round((width + shineWidth) * progress);
        TidalUiValidator.recordClip(x, y, x + width, y + height);
        graphics.enableScissor(x, y, x + width, y + height);
        roundedPanel(graphics, shineX, y, shineWidth, height,
                withAlpha(PRIMARY, Math.round(frameAlpha * 34)), radius);
        graphics.disableScissor();
    }

    static ActionButton navItem(int x, int y, int width, int height, String label,
                                boolean selected, Runnable action) {
        ActionButton button = new ActionButton(x, y, width, height, label,
                ActionButton.Style.TAB, action);
        button.setNavigationItem(true);
        button.highlighted = selected;
        return button;
    }

    private static String polyGlassUiIcon(String name) {
        return switch (name) {
            case "search" -> "tidal/ui/search";
            case "close" -> "tidal/ui/close";
            case "eye" -> "icons/ui/eye";
            case "grid_snap" -> "icons/ui/grid_snap";
            case "resize" -> "icons/ui/resize";
            case "left", "back", "arrow_back" -> "tidal/ui/arrow_back";
            case "right", "forward", "arrow_forward" -> "tidal/ui/arrow_forward";
            case "down", "chevron_down" -> "tidal/ui/chevron_down";
            case "up", "chevron_up" -> "icons/ui/chevron_up";
            case "settings", "settings_gear" -> "tidal/ui/settings_gear";
            case "lock", "unlock", "hud_lock" -> "tidal/ui/hud_lock";
            case "merge", "hud_group_merge" -> "tidal/ui/hud_group_merge";
            case "reset", "hud_reset" -> "tidal/ui/hud_reset";
            case "hud-position", "nav_hud_editor" -> "tidal/ui/nav_edit_hud";
            case "keybind" -> "tidal/ui/nav_keybinds";
            case "fps_boost" -> "tidal/modules/gameplay/fps_boost";
            case "pref_appearance", "pref_graphics", "pref_typography",
                    "pref_input", "pref_advanced" -> "tidal/ui/" + name;
            case "nav_edit_hud", "nav_mods", "nav_profiles", "nav_keybinds",
                    "nav_themes", "nav_preferences" -> "tidal/ui/" + name;
            case "action_back", "action_configure", "action_copy", "action_favorite_add",
                    "action_favorite_remove", "action_folder_open",
                    "action_liquid_glass_gallery", "action_project_page",
                    "action_restore_defaults" ->
                    "tidal/actions/" + name.substring("action_".length());
            default -> null;
        };
    }

    static void borderedPanel(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                              int color, int radius, boolean focused) {
        panel(graphics, x, y, width, height, color, radius);
        roundedOutline(graphics, x, y, width, height,
                withAlpha(focused ? BORDER_FOCUS : BORDER_ELEVATED, 230), radius);
    }

    static void label(GuiGraphicsExtractor graphics, Font font, String text, int x, int y,
                      int color) {
        TidalTextRenderer.draw(graphics, font, text, x, y, color);
    }

    static void titleLabel(GuiGraphicsExtractor graphics, Font font, String text, int x, int y,
                           int color) {
        TidalTextRenderer.draw(graphics, font, text, x, y, color, true,
                TidalTheme.TypeScale.TITLE);
    }

    static void sectionLabel(GuiGraphicsExtractor graphics, Font font, String text, int x, int y,
                             int color) {
        TidalTextRenderer.draw(graphics, font, text, x, y, color, false,
                TidalTheme.TypeScale.SECTION);
    }

    static void captionLabel(GuiGraphicsExtractor graphics, Font font, String text, int x, int y,
                             int color) {
        TidalTextRenderer.draw(graphics, font, text, x, y, color, false,
                TidalTheme.TypeScale.CAPTION);
    }

    static Component uiText(String text) {
        return Component.literal(text).withStyle(
                Style.EMPTY.withFont(TidalTheme.FONT_DESCRIPTION));
    }

    static Component uiText(Component text) {
        return text.copy().withStyle(style -> style.withFont(TidalTheme.FONT_DESCRIPTION));
    }

    static int textWidth(Font font, String text) {
        return TidalTextRenderer.width(text);
    }

    static int buttonWidth(Font font, String text, int horizontalPadding, int minimumWidth) {
        return Math.max(minimumWidth, textWidth(font, text) + horizontalPadding * 2);
    }

    static String fitText(Font font, String text, int maxWidth) {
        return TidalTextRenderer.fit(font, text, maxWidth);
    }

    static String displayName(Enum<?> value) {
        return displayWords(value.name());
    }

    static String displayWords(String value) {
        String[] words = value.toLowerCase(Locale.ROOT).replace('_', ' ')
                .replace('-', ' ').split("\\s+");
        StringBuilder displayName = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!displayName.isEmpty()) displayName.append(' ');
            displayName.append(Character.toUpperCase(word.charAt(0)))
                    .append(word, 1, word.length());
        }
        return displayName.toString();
    }

    static void centeredLabel(GuiGraphicsExtractor graphics, Font font, String text,
                              int centerX, int y, int color) {
        TidalTextRenderer.draw(graphics, font, text,
                centerX - TidalTextRenderer.exactWidth(text) / 2.0f, y, color);
    }

    static int wrappedLabel(GuiGraphicsExtractor graphics, Font font, String text,
                            int x, int y, int width, int color) {
        int boundedWidth = Math.max(1, width);
        if (!text.equals(wrappedText) || boundedWidth != wrappedWidth) {
            wrappedText = text;
            wrappedWidth = boundedWidth;
            wrappedLines = wrapText(font, text, boundedWidth);
        }
        int step = Math.max(font.lineHeight + 2, TidalTextRenderer.lineHeight() + 2);
        for (int i = 0; i < wrappedLines.size(); i++) {
            TidalTextRenderer.draw(graphics, font, wrappedLines.get(i),
                    x, y + i * step, color);
        }
        return wrappedLines.size();
    }

    static List<String> wrapText(Font font, String text, int width) {
        List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && textWidth(font, candidate) > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.isEmpty() && textWidth(font, word) > width) {
                StringBuilder fragment = new StringBuilder();
                for (int offset = 0; offset < word.length();) {
                    int cp = word.codePointAt(offset);
                    String part = new String(Character.toChars(cp));
                    if (!fragment.isEmpty() && textWidth(font, fragment + part) > width) {
                        lines.add(fragment.toString());
                        fragment.setLength(0);
                    }
                    fragment.append(part);
                    offset += Character.charCount(cp);
                }
                line.append(fragment);
            } else if (line.isEmpty()) line.append(word);
            else line.append(' ').append(word);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return List.copyOf(lines);
    }

    static void strongLabel(GuiGraphicsExtractor graphics, Font font, String text, int x, int y,
                            int color) {
        TidalTextRenderer.draw(graphics, font, text, x, y, color, true,
                TidalTheme.TypeScale.SECTION);
    }

    static int strongWidth(Font font, String text) {
        return TidalTextRenderer.width(text, TidalTheme.TypeScale.SECTION);
    }

    private static Component strongText(String text) {
        if (text.length() > MAX_STRONG_TEXT_LENGTH) {
            return Component.literal(text).withStyle(ChatFormatting.BOLD);
        }
        return STRONG_TEXT.computeIfAbsent(text,
                value -> Component.literal(value).withStyle(ChatFormatting.BOLD));
    }

    static void sectionHeader(GuiGraphicsExtractor graphics, Font font, String title,
                              String detail, int x, int y, int width) {
        int textY = y + Math.max(0, (18 - font.lineHeight) / 2);
        sectionLabel(graphics, font, title, x + 4, textY, PRIMARY);
        if (!detail.isEmpty()) {
            int detailX = x + width - 4 - TidalTextRenderer.width(
                    detail, TidalTheme.TypeScale.CAPTION);
            captionLabel(graphics, font, detail, detailX, textY, SECONDARY);
        }
        graphics.fill(x, y + 18, x + width, y + 19,
                withOpacity(BORDER, frameAlpha));
    }

    static int withAlpha(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }

    static int withOpacity(int color, float opacity) {
        float boundedOpacity = Math.max(0.0f, Math.min(1.0f, opacity));
        int sourceAlpha = (color >>> 24) & 255;
        return withAlpha(color, Math.round(sourceAlpha * boundedOpacity));
    }

    static int mix(int from, int to, float amount) {
        amount = Math.max(0.0f, Math.min(1.0f, amount));
        int a = (from >>> 24) & 255;
        int r = (from >>> 16) & 255;
        int g = (from >>> 8) & 255;
        int b = from & 255;
        int ta = (to >>> 24) & 255;
        int tr = (to >>> 16) & 255;
        int tg = (to >>> 8) & 255;
        int tb = to & 255;
        return (lerp(a, ta, amount) << 24) | (lerp(r, tr, amount) << 16)
                | (lerp(g, tg, amount) << 8) | lerp(b, tb, amount);
    }

    private static int lerp(int from, int to, float t) {
        return Math.max(0, Math.min(255, Math.round(from + (to - from) * t)));
    }

    static final class SearchField extends EditBox {
        private final int outerX;
        private final int outerY;
        private final int outerWidth;
        private final int outerHeight;
        private final boolean searchIcon;
        private boolean error;
        private boolean masked;
        private String maskedValue = "";
        private Font uiFont;
        private String hintText = "";

        SearchField(Font font, int x, int y, int width, int height, Component label) {
            this(font, x, y, width, height, label, false);
        }

        SearchField(Font font, int x, int y, int width, int height, Component label,
                    boolean searchIcon) {
            this(font, x, y, width, height, label, searchIcon, 0);
        }

        SearchField(Font font, int x, int y, int width, int height, Component label,
                    boolean searchIcon, int extraTextInset) {
            super(font, x + textInsetLeft(searchIcon) + extraTextInset,
                    y + (height - Math.min(height, font.lineHeight + 2)) / 2,
                    Math.max(1, width - textInsetLeft(searchIcon) - extraTextInset
                            - textInsetRight()),
                    Math.min(height, font.lineHeight + 2), label);
            outerX = x;
            outerY = y;
            outerWidth = width;
            outerHeight = height;
            this.searchIcon = searchIcon;
            uiFont = font;
            setBordered(false);
            setTextColor(PRIMARY);
            setTextColorUneditable(SECONDARY);
            addFormatter((text, cursor) -> FormattedCharSequence.forward(
                    masked ? maskedValue : text,
                    Style.EMPTY.withColor(PRIMARY).withFont(TidalTheme.FONT_DESCRIPTION)));
        }

        private static int textInsetLeft(boolean searchIcon) {
            int safe = Math.max(10, LiquidGlassAssets.require("inputs/field-normal").safeArea().left());
            return safe + (searchIcon ? 18 : 0);
        }

        private static int textInsetRight() {
            return Math.max(10, LiquidGlassAssets.require("inputs/field-normal").safeArea().right());
        }

        int outerX() { return outerX; }
        int outerY() { return outerY; }
        int outerWidth() { return outerWidth; }
        int outerHeight() { return outerHeight; }

        void setError(boolean error) {
            this.error = error;
        }

        void setPasswordMask(String value, boolean masked) {
            this.maskedValue = "*".repeat(value.length());
            this.masked = masked;
        }

        @Override
        public void playDownSound(SoundManager soundManager) {
            TidalSounds.playClick(this);
        }

        @Override
        public void setHint(Component hint) {
            hintText = hint.getString();
            super.setHint(uiText(hint));
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return mouseX >= outerX && mouseX < outerX + outerWidth
                    && mouseY >= outerY && mouseY < outerY + outerHeight;
        }

        @Override
        public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                             float delta) {
            String owner = TidalUiValidator.widgetOwner(getClass().getSimpleName(),
                    getMessage().getString(), outerX, outerY, outerWidth, outerHeight);
            TidalUiValidator.pushOwner(owner);
            try {
                extractSearchFieldContent(graphics, mouseX, mouseY, delta);
            } finally {
                TidalUiValidator.popOwner();
            }
        }

        private void extractSearchFieldContent(GuiGraphicsExtractor graphics, int mouseX,
                                               int mouseY, float delta) {
            String state = !active ? "disabled" : error ? "error" : isFocused() ? "focused"
                    : isMouseOver(mouseX, mouseY) ? "hover" : "normal";
            String texture = switch (state) {
                case "disabled" -> "inputs/field-disabled";
                case "error" -> "inputs/field-error";
                case "focused" -> "inputs/field-focused";
                case "hover" -> "inputs/field-hover";
                default -> "inputs/field-normal";
            };
            drawAsset(graphics, texture, outerX, outerY, outerWidth, outerHeight);
            if (searchIcon) {
                int iconInset = LiquidGlassAssets.require("inputs/field-normal")
                        .safeArea().left();
                drawIcon(graphics, "search", outerX + iconInset,
                        outerY + (outerHeight - 16) / 2, SECONDARY);
            }
            if (isFocused()) {
                roundedOutline(graphics, outerX, outerY, outerWidth, outerHeight,
                        withAlpha(ACCENT, Math.round(frameAlpha * 160)),
                        TidalTheme.Radius.CONTROL);
            }
            int textY = outerY + Math.max(2, (outerHeight - TidalTextRenderer.lineHeight()) / 2);
            int left = getX();
            int right = getX() + getWidth();
            TidalUiValidator.recordClip(left, outerY + 2, right, outerY + outerHeight - 2);
            graphics.enableScissor(left, outerY + 2, right, outerY + outerHeight - 2);
            String value = getValue();
            if (value.isEmpty()) {
                TidalTextRenderer.draw(graphics, uiFont, hintText, left, textY, SECONDARY);
            } else {
                String highlighted = getHighlighted();
                if (!highlighted.isEmpty()) {
                    int start = value.indexOf(highlighted);
                    if (start >= 0) {
                        int selectionX = left + textWidth(uiFont, value.substring(0, start));
                        int selectionWidth = textWidth(uiFont, highlighted);
                        graphics.fill(selectionX, textY - 1, selectionX + selectionWidth,
                                textY + uiFont.lineHeight, withOpacity(ACCENT, 0.55f));
                    }
                }
                TidalTextRenderer.draw(graphics, uiFont, value, left, textY,
                        active ? PRIMARY : SECONDARY);
            }
            if (isFocused() && (nowMillis() / 500) % 2 == 0) {
                int cursor = Math.max(0, Math.min(getCursorPosition(), value.length()));
                String prefix = value.substring(0, cursor);
                int cursorX = left + textWidth(uiFont, prefix);
                graphics.fill(cursorX, textY - 1, cursorX + 1,
                        textY + uiFont.lineHeight, PRIMARY);
            }
            graphics.disableScissor();
        }
    }

    static class ActionButton extends TidalClickableWidget {
        enum Style {
            PRIMARY, SECONDARY, DESTRUCTIVE, QUIET, ICON, TAB
        }

        private final Runnable action;
        private final Style style;
        private final String iconOverride;
        private final float textScale;
        private float hover;
        private float highlightProgress;
        private float clickProgress;
        private boolean hoverSoundArmed;
        private String cachedSourceLabel;
        private String cachedLabel;
        private String cachedIcon;
        private int cachedLabelWidth = -1;
        private int cachedLabelTextWidth;
        private boolean navigationItem;
        private boolean confirmationRequired;
        private String confirmationLabel;
        private long confirmationExpiresAt;
        boolean highlighted;

        ActionButton(int x, int y, int width, int height, String label, Style style,
                     Runnable action) {
            this(x, y, width, height, label, style, action, SoundMode.TIDAL,
                    null, TidalTheme.TypeScale.BODY);
        }

        ActionButton(int x, int y, int width, int height, String label, Style style,
                     Runnable action, SoundMode soundMode) {
            this(x, y, width, height, label, style, action, soundMode,
                    null, TidalTheme.TypeScale.BODY);
        }

        ActionButton(int x, int y, int width, int height, String label, Style style,
                     Runnable action, String iconOverride, float textScale) {
            this(x, y, width, height, label, style, action, SoundMode.TIDAL,
                    iconOverride, textScale);
        }

        private ActionButton(int x, int y, int width, int height, String label, Style style,
                             Runnable action, SoundMode soundMode, String iconOverride,
                             float textScale) {
            super(x, y, width, height, Component.literal(label), soundMode);
            this.style = style;
            this.action = action;
            this.iconOverride = iconOverride;
            this.textScale = Math.max(TidalTheme.TypeScale.BODY, textScale);
        }

        void setNavigationItem(boolean navigationItem) {
            this.navigationItem = navigationItem;
        }

        private void requireConfirmation() {
            confirmationRequired = true;
            confirmationLabel = getMessage().getString();
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            String owner = TidalUiValidator.widgetOwner(getClass().getSimpleName(),
                    getMessage().getString(), getX(), getY(), getWidth(), getHeight());
            TidalUiValidator.pushOwner(owner);
            try {
                extractButtonContent(graphics, mouseX, mouseY, delta);
            } finally {
                TidalUiValidator.popOwner();
            }
        }

        private void extractButtonContent(GuiGraphicsExtractor graphics, int mouseX,
                                          int mouseY, float delta) {
            if (confirmationExpiresAt != 0
                    && nowMillis() >= confirmationExpiresAt) {
                confirmationExpiresAt = 0;
                setMessage(Component.literal(confirmationLabel));
            }
            hover = TidalMotion.approach(hover,
                    active && isHoveredOrFocused() ? 1.0f : 0.0f, 14.0f);
            if (hover > 0.5f && !hoverSoundArmed) {
                hoverSoundArmed = true;
                TidalSounds.playHover();
            } else if (hover < 0.1f) {
                hoverSoundArmed = false;
            }
            highlightProgress = TidalMotion.approach(highlightProgress,
                    highlighted ? 1.0f : 0.0f, 11.0f);
            clickProgress = TidalMotion.approach(clickProgress, 0.0f, 22.0f);

            drawButtonSurface(graphics);
            // Focus outline is keyboard-only: a mouse click focuses the tab but must not
            // leave a ring behind while the pointer still rests on it.
            if (isFocused() && hover <= 0.01f) {
                roundedOutline(graphics, getX(), getY(), getWidth(), getHeight(),
                        withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 160)),
                        TidalTheme.Radius.CONTROL);
            }
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int textY = getY() + Math.max(0, (getHeight() - TidalTextRenderer.lineHeight(textScale)) / 2);
            String sourceLabel = getMessage().getString();
            if (!sourceLabel.equals(cachedSourceLabel)) {
                cachedSourceLabel = sourceLabel;
                cachedIcon = iconOverride == null ? iconForLabel(sourceLabel) : iconOverride;
                cachedLabel = null;
            }
            String icon = cachedIcon;
            boolean iconOnly = style == Style.ICON;
            int iconSize = 16;
            String normalTexture = style == Style.TAB
                    ? "buttons/button-secondary-normal" : buttonTexture("normal");
            LiquidGlassAssets.Insets safeArea = LiquidGlassAssets.require(normalTexture).safeArea();
            int iconGap = navigationItem ? 10 : 8;
            int horizontalInset = navigationItem ? 10
                    : icon == null ? 0 : 8;
            int availableTextWidth = icon == null ? getWidth() - safeArea.left()
                    - safeArea.right() : getWidth() - horizontalInset * 2 - iconSize - iconGap;
            if (cachedLabel == null || availableTextWidth != cachedLabelWidth) {
                cachedLabelWidth = availableTextWidth;
                cachedLabel = fitText(font, sourceLabel, Math.max(0,
                        Math.round(availableTextWidth / textScale)));
                cachedLabelTextWidth = TidalTextRenderer.width(cachedLabel, textScale);
            }
            if (icon != null) {
                int iconX = iconOnly ? getX() + (getWidth() - iconSize) / 2
                        : navigationItem ? getX() + horizontalInset
                        : getX() + Math.max(0,
                        (getWidth() - iconSize - iconGap - cachedLabelTextWidth) / 2);
                int iconColor = !active ? DISABLED
                        : style == Style.DESTRUCTIVE ? ERROR
                        : "pref_input".equals(icon) ? PRIMARY
                        : style == Style.TAB && highlightProgress > 0.01f
                        ? PRIMARY : SECONDARY;
                if (icon.startsWith("icons/")) {
                    drawAsset(graphics, icon, iconX,
                            getY() + (getHeight() - iconSize) / 2,
                            iconSize, iconSize, iconColor);
                } else {
                    drawIcon(graphics, icon, iconX,
                            getY() + (getHeight() - iconSize) / 2, iconColor);
                }
            }
            if (iconOnly) return;
            String label = cachedLabel;
            int color = !active ? DISABLED : style == Style.DESTRUCTIVE ? ERROR
                    : style == Style.QUIET || style == Style.TAB ? SECONDARY : PRIMARY;
            if (style == Style.TAB) {
                color = mix(SECONDARY, PRIMARY, Math.max(highlightProgress, hover * 0.35f));
            }
            float textX = icon == null
                    ? getX() + (getWidth() - TidalTextRenderer.exactWidth(label, textScale)) / 2.0f
                    : navigationItem
                    ? getX() + horizontalInset + iconSize + iconGap
                    : getX() + Math.max(0, (getWidth()
                    - iconSize - iconGap - cachedLabelTextWidth) / 2) + iconSize + iconGap;
            TidalTextRenderer.draw(graphics, font, label, textX, textY,
                    !active ? DISABLED : mix(color, PRIMARY, hover), false, textScale);
        }

        private void drawButtonSurface(GuiGraphicsExtractor graphics) {
            if (style == Style.TAB) {
                if (highlightProgress > 0.01f) {
                    int indicator = withAlpha(ACCENT,
                            Math.round(highlightProgress * 255));
                    if (navigationItem) {
                        roundedPanel(graphics, getX() + 1, getY() + 6, 2,
                                Math.max(1, getHeight() - 12), indicator, 1);
                    } else {
                        roundedPanel(graphics, getX() + 8, getBottom() - 2,
                                Math.max(1, getWidth() - 16), 2, indicator, 1);
                    }
                }
                return;
            }
            if (style == Style.ICON && highlighted) {
                drawAsset(graphics, "buttons/icon-button-selected",
                        getX(), getY(), getWidth(), getHeight());
                if (hover > 0.01f) {
                    drawAsset(graphics, "buttons/button-secondary-hover",
                            getX(), getY(), getWidth(), getHeight(),
                            withAlpha(0xFFFFFFFF, Math.round(hover * 170)));
                }
                return;
            }
            if (!active) {
                drawAsset(graphics, buttonTexture("disabled"), getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF, 178));
                return;
            }
            drawAsset(graphics, buttonTexture("normal"), getX(), getY(),
                    getWidth(), getHeight());
            if (hover > 0.01f) {
                drawAsset(graphics, buttonTexture("hover"), getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                Math.round(hover * 170)));
            }
            if (clickProgress > 0.01f) {
                drawAsset(graphics, buttonTexture("pressed"), getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                Math.round(clickProgress * 210)));
            }
        }

        private String buttonTexture(String state) {
            if (style == Style.ICON) {
                return switch (state) {
                    case "hover" -> "components/icon_button_hover";
                    case "pressed" -> "components/icon_button_pressed";
                    default -> "components/icon_button";
                };
            }
            return switch (style) {
                case PRIMARY -> switch (state) {
                    case "hover" -> "tidal/ui/button_primary_hover";
                    case "pressed" -> "tidal/ui/button_primary_pressed";
                    default -> "tidal/ui/button_primary";
                };
                case SECONDARY -> switch (state) {
                    case "disabled" -> "buttons/button-secondary-disabled";
                    case "hover" -> "buttons/button-secondary-hover";
                    case "pressed" -> "buttons/button-secondary-pressed";
                    default -> "buttons/button-secondary-normal";
                };
                case QUIET -> switch (state) {
                    case "disabled" -> "buttons/button-ghost-disabled";
                    case "hover" -> "buttons/button-ghost-hover";
                    case "pressed" -> "buttons/button-ghost-pressed";
                    default -> "buttons/button-ghost-normal";
                };
                case DESTRUCTIVE -> switch (state) {
                    case "disabled" -> "buttons/button-destructive-disabled";
                    case "hover" -> "buttons/button-destructive-hover";
                    case "pressed" -> "buttons/button-destructive-pressed";
                    default -> "buttons/button-destructive-normal";
                };
                default -> switch (state) {
                    case "disabled" -> "buttons/button-secondary-disabled";
                    case "hover" -> "buttons/button-secondary-hover";
                    case "pressed" -> "buttons/button-secondary-pressed";
                    default -> "buttons/button-secondary-normal";
                };
            };
        }

        private String iconForLabel(String label) {
            if (style == Style.ICON) {
                if (label.equals("×") || label.equalsIgnoreCase("x")) return "close";
                if (label.equals("‹")) return "left";
                if (label.equals("›")) return "right";
            }
            String normalized = label.toLowerCase(Locale.ROOT);
            if (normalized.startsWith("copy ")
                    || normalized.startsWith("back up configuration")) {
                return "action_copy";
            }
            if (normalized.startsWith("add favorite")) return "action_favorite_add";
            if (normalized.startsWith("remove favorite")) return "action_favorite_remove";
            if (normalized.equals("configure")) return "action_configure";
            if (normalized.equals("project page")) return "action_project_page";
            if (normalized.startsWith("open mods folder")) return "action_folder_open";
            if (normalized.equals("liquid glass gallery")) {
                return "action_liquid_glass_gallery";
            }
            if (normalized.startsWith("restore")) return "action_restore_defaults";
            if (normalized.equals("back")) return "action_back";
            if (navigationItem) {
                String preferenceIcon = switch (normalized) {
                    case "appearance" -> "pref_appearance";
                    case "graphics" -> "pref_graphics";
                    case "text & fonts" -> "pref_typography";
                    case "input" -> "pref_input";
                    case "advanced" -> "pref_advanced";
                    default -> null;
                };
                if (preferenceIcon != null) return preferenceIcon;
                String navigationIcon = switch (normalized) {
                    case "edit hud" -> "nav_edit_hud";
                    case "modules" -> "nav_modules";
                    case "mods" -> "nav_mods";
                    case "framegen" -> "resize";
                    case "socials" -> "group";
                    case "closet", "cosmetics" -> "icon_cosmetics";
                    case "settings" -> "nav_preferences";
                    default -> null;
                };
                if (navigationIcon != null) return navigationIcon;
            }
            if (normalized.equals("elements") || normalized.equals("hud studio")) {
                return "nav_edit_hud";
            }
            if (normalized.equals("layouts") || normalized.equals("profiles")) {
                return "nav_profiles";
            }
            if (normalized.equals("input") || normalized.equals("keybinds")) {
                return "nav_keybinds";
            }
            if (normalized.equals("appearance") || normalized.equals("themes")) {
                return "nav_themes";
            }
            if (normalized.equals("general") || normalized.equals("settings")
                    || normalized.equals("preferences")) {
                return "nav_preferences";
            }
            if (normalized.equals("profiles")) return "nav_profiles";
            if (normalized.equals("keybinds")) return "nav_keybinds";
            if (normalized.equals("themes")) return "nav_themes";
            if (normalized.startsWith("merge")) return "hud_group_merge";
            if (normalized.equals("collapse")) return "chevron_up";
            if (normalized.equals("expand")) return "chevron_down";
            if (normalized.equals("left")) return "left";
            if (normalized.equals("right")) return "right";
            if (normalized.equals("up")) return "up";
            if (normalized.equals("down")) return "down";
            if (normalized.startsWith("selected")) return "select";
            if (normalized.startsWith("anchor")) return "hud-position";
            if (normalized.startsWith("locked")) return "lock";
            if (normalized.startsWith("unlocked")) return "unlock";
            if (normalized.startsWith("visible  on")) return "visibility";
            if (normalized.startsWith("visible  off")) return "hidden";
            if (normalized.startsWith("hud:")) {
                return normalized.endsWith("off") ? "hidden" : "visibility";
            }
            if (normalized.startsWith("reset")) return "reset";
            if (normalized.startsWith("save")) return "check";
            if (normalized.startsWith("rename")) return "edit";
            if (normalized.startsWith("delete")) return "delete";
            if (normalized.equals("done")) return "back";
            if (normalized.startsWith("edit hud")) return "hud-position";
            if (normalized.startsWith("unreleased / roadmap")
                    || normalized.startsWith("roadmap")) {
                return highlighted ? "collapse" : "add";
            }
            if (normalized.startsWith("scale")) return "expand";
            if (normalized.startsWith("opacity") && normalized.endsWith("100%")) {
                return "minus";
            }
            if (normalized.startsWith("snap") || normalized.startsWith("grid")
                    || normalized.startsWith("edges") || normalized.startsWith("style")
                    || normalized.startsWith("text") || normalized.startsWith("accent")
                    || normalized.startsWith("surface") || normalized.startsWith("opacity")) {
                if (normalized.startsWith("snap")) {
                    return normalized.endsWith("off") ? "minus" : "check";
                }
                if (normalized.startsWith("grid")) return "select";
                if (normalized.startsWith("edges")) return "expand";
                if (normalized.startsWith("style")) return "settings";
                if (normalized.startsWith("text")) return "edit";
                if (normalized.startsWith("accent")) return "info";
                if (normalized.startsWith("surface")) return "visibility";
                return "hidden";
            }
            if (normalized.startsWith("load")) return "expand";
            return null;
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            if (!active) return;
            clickProgress = 1.0f;
            if (confirmationRequired) {
                long now = nowMillis();
                if (confirmationExpiresAt == 0 || now >= confirmationExpiresAt) {
                    confirmationExpiresAt = now + TidalTheme.Motion.CONFIRM_DURATION_MILLIS;
                    setMessage(Component.literal("Confirm?"));
                    return;
                }
                confirmationExpiresAt = 0;
                setMessage(Component.literal(confirmationLabel));
            }
            action.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    static final class Confirm {
        private Confirm() {}

        static ActionButton button(int x, int y, int width, int height, String label,
                                   ActionButton.Style style, Runnable action) {
            ActionButton button = new ActionButton(x, y, width, height, label, style, action);
            button.requireConfirmation();
            return button;
        }
    }

    static final class HitTarget extends TidalClickableWidget {
        private final Runnable action;

        HitTarget(int x, int y, int width, int height, String accessibleLabel,
                  Runnable action) {
            super(x, y, width, height, Component.literal(accessibleLabel));
            this.action = action;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {}

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            action.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    static final class CheckOption extends TidalClickableWidget {
        private final String icon;
        private final Runnable action;
        private boolean checked;
        private float hover;
        private float progress;

        CheckOption(int x, int y, int width, int height, String label, String icon,
                    boolean checked, Runnable action) {
            super(x, y, width, height, Component.literal(label));
            this.icon = icon;
            this.checked = checked;
            this.action = action;
        }

        void setChecked(boolean checked) {
            this.checked = checked;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            hover = TidalMotion.approach(hover,
                    active && isHoveredOrFocused() ? 1.0f : 0.0f, 14.0f);
            progress = TidalMotion.approach(progress, checked ? 1.0f : 0.0f, 16.0f);
            if (isFocused()) {
                roundedOutline(graphics, getX(), getY(), getWidth(), getHeight(),
                        withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 170)), 8);
            }
            if (icon != null) {
                drawIcon(graphics, icon, getX() + 4,
                        getY() + (getHeight() - 16) / 2,
                        !active ? DISABLED : SECONDARY);
            }
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int labelX = getX() + (icon == null ? 4 : 26);
            String text = fitText(font, getMessage().getString(),
                    Math.max(0, getRight() - 48 - labelX));
            label(graphics, font, text, labelX,
                    getY() + (getHeight() - font.lineHeight) / 2,
                    !active ? DISABLED : PRIMARY);
            int toggleWidth = Math.min(40, Math.max(1, getWidth() - 4));
            int toggleHeight = Math.min(22, Math.max(1, getHeight() - 4));
            drawToggle(graphics, getRight() - toggleWidth - 2,
                    getY() + (getHeight() - toggleHeight) / 2,
                    toggleWidth, toggleHeight, progress, hover, active);
        }

        @Override
        protected void playActivationSound() {
            TidalSounds.playToggle(!checked);
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            if (!active) return;
            checked = !checked;
            action.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    static final class PreferenceToggle extends TidalClickableWidget {
        private final String description;
        private final Runnable action;
        private boolean checked;
        private float hover;
        private float progress;

        PreferenceToggle(int x, int y, int width, int height, String label,
                         String description, boolean checked, Runnable action) {
            super(x, y, width, height, Component.literal(label));
            this.description = description;
            this.checked = checked;
            this.action = action;
        }

        void setChecked(boolean checked) {
            this.checked = checked;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            hover = TidalMotion.approach(hover,
                    active && isHoveredOrFocused() ? 1.0f : 0.0f, 14.0f);
            progress = TidalMotion.approach(progress, checked ? 1.0f : 0.0f, 16.0f);
            roundedControl(graphics, getX(), getY(), getWidth(), getHeight(),
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha
                            * Math.max(41, Math.round(72 * hover)))),
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * hover * 20)), 12);
            if (isFocused()) {
                roundedOutline(graphics, getX(), getY(), getWidth(), getHeight(),
                        withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 170)), 12);
            }

            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int textWidth = Math.max(0, getWidth() - 84);
            int contentHeight = font.lineHeight * 2 + 3;
            int titleY = getY() + Math.max(0, (getHeight() - contentHeight) / 2);
            TidalTextRenderer.draw(graphics, font,
                    fitText(font, getMessage().getString(), textWidth),
                    getX() + 14, titleY, active ? PRIMARY : DISABLED, true);
            TidalTextRenderer.draw(graphics, font, fitText(font, description, textWidth),
                    getX() + 14, titleY + font.lineHeight + 3, SECONDARY);
            int toggleX = getRight() - 14 - 40;
            int toggleY = getY() + (getHeight() - 22) / 2;
            drawToggle(graphics, toggleX, toggleY, 40, 22, progress, hover, active);
        }

        @Override
        protected void playActivationSound() {
            TidalSounds.playToggle(!checked);
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            if (!active) return;
            checked = !checked;
            action.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    static final class Segmented extends TidalClickableWidget {
        private final String label;
        private final List<String> options;
        private final IntSupplier selectedIndex;
        private final IntConsumer onSelect;
        private final String icon;
        private int leadingInset;
        private int pressedIndex = -1;
        private float pressedProgress;

        Segmented(int x, int y, int width, int height, String label, List<String> options,
                    IntSupplier selectedIndex, IntConsumer onSelect) {
            this(x, y, width, height, label, null, options, selectedIndex, onSelect);
        }

        Segmented(int x, int y, int width, int height, String label, String icon,
                    List<String> options, IntSupplier selectedIndex, IntConsumer onSelect) {
            super(x, y, width, height, Component.literal(label));
            this.label = label;
            this.icon = icon;
            leadingInset = icon == null ? 0 : 24;
            this.options = List.copyOf(options);
            this.selectedIndex = selectedIndex;
            this.onSelect = onSelect;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            pressedProgress = TidalMotion.approach(pressedProgress, 0.0f, 22.0f);
            if (icon != null) {
                drawIcon(graphics, icon, getX(), getY() + 1, SECONDARY);
            }
            label(graphics, font, label, getX() + leadingInset,
                    getY() + Math.max(0, (18 - font.lineHeight) / 2), SECONDARY);
            int controlHeight = Math.min(24, Math.max(1, getHeight() - 30));
            int controlY = getY() + getHeight() - controlHeight - 4;
            int controlX = getX();
            int controlWidth = Math.max(1, getWidth());
            if (options.isEmpty()) return;
            int selected = Math.max(0, Math.min(options.size() - 1, selectedIndex.getAsInt()));
            int outerRadius = Math.min(TidalTheme.Radius.CONTROL,
                    Math.min(controlWidth, controlHeight) / 2);
            // One continuous bar: per-segment button assets scalloped at the seams
            // because every segment carried its own rounded corners and border.
            roundedControl(graphics, controlX, controlY, controlWidth, controlHeight,
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 41)),
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 10)), outerRadius);
            for (int i = 0; i < options.size(); i++) {
                int x = controlX + i * controlWidth / options.size();
                int right = controlX + (i + 1) * controlWidth / options.size();
                int width = right - x;
                boolean activeSegment = i == selected;
                int innerX = x + 2;
                int innerW = Math.max(1, width - 4);
                int innerH = Math.max(1, controlHeight - 4);
                int innerRadius = Math.max(0,
                        Math.min(outerRadius - 2, Math.min(innerW, innerH) / 2));
                boolean segmentHovered = isHoveredOrFocused()
                        && mouseX >= x && mouseX < right
                        && mouseY >= controlY && mouseY < controlY + controlHeight;
                if (activeSegment) {
                    roundedControl(graphics, innerX, controlY + 2, innerW, innerH,
                            0, withAlpha(0xFFFFFFFF,
                                    Math.round(frameAlpha * 56)), innerRadius);
                } else if (segmentHovered) {
                    roundedControl(graphics, innerX, controlY + 2, innerW, innerH,
                            withAlpha(0xFFFFFFFF, 0),
                            withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 18)), innerRadius);
                }
                if (pressedIndex == i && pressedProgress > 0.01f) {
                    roundedControl(graphics, innerX, controlY + 2, innerW, innerH,
                            withAlpha(0xFFFFFFFF, 0),
                            withAlpha(0xFFFFFFFF, Math.round(frameAlpha
                                    * pressedProgress * 28)), innerRadius);
                }
                if (i > 0 && i != selected && i - 1 != selected
                        && !(segmentHovered || (isHoveredOrFocused()
                        && mouseX >= x && mouseX < right
                        && mouseY >= controlY && mouseY < controlY + controlHeight))) {
                    graphics.fill(x, controlY + 7, x + 1, controlY + controlHeight - 7,
                            withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 28)));
                }
                String segmentLabel = fitText(font, options.get(i), Math.max(0, width - 8));
                centeredLabel(graphics, font, segmentLabel, x + width / 2,
                        controlY + (controlHeight - font.lineHeight) / 2,
                        activeSegment ? PRIMARY : SECONDARY);
            }
        }

        void setLeadingInset(int leadingInset) {
            this.leadingInset = Math.max(0, leadingInset);
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            if (options.isEmpty()) return;
            int controlHeight = Math.min(24, Math.max(1, getHeight() - 30));
            int controlY = getY() + getHeight() - controlHeight - 4;
            int controlX = getX();
            int controlWidth = Math.max(1, getWidth());
            if (event.x() < controlX || event.x() >= controlX + controlWidth
                    || event.y() < controlY || event.y() >= controlY + controlHeight) return;
            int index = Math.min(options.size() - 1,
                    (int) ((event.x() - controlX) * options.size() / controlWidth));
            pressedIndex = index;
            pressedProgress = 1.0f;
            onSelect.accept(index);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    static final class ColorPicker extends TidalClickableWidget {
        private final IntSupplier selectedColor;
        private final IntConsumer onSelect;

        ColorPicker(int x, int y, int width, int height, IntSupplier selectedColor,
                    IntConsumer onSelect) {
            super(x, y, width, height, Component.literal("Accent color"));
            this.selectedColor = selectedColor;
            this.onSelect = onSelect;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int[] colors = colors();
            drawIcon(graphics, "info", getX(), getY(), SECONDARY);
            label(graphics, font, "Accent", getX() + 18,
                    getY() + (16 - font.lineHeight) / 2, SECONDARY);
            int swatchSize = Math.min(16, Math.max(1, getHeight() - 15));
            int rowY = getY() + 14;
            int cellWidth = getWidth() / colors.length;
            for (int i = 0; i < colors.length; i++) {
                int centerX = getX() + cellWidth * i + cellWidth / 2;
                int swatchX = centerX - swatchSize / 2;
                int swatchY = rowY + (getHeight() - 14 - swatchSize) / 2;
                graphics.fill(swatchX, swatchY, swatchX + swatchSize,
                        swatchY + swatchSize, colors[i]);
                boolean selected = colors[i] == selectedColor.getAsInt();
                boolean hovered = mouseX >= getX() + cellWidth * i
                        && mouseX < getX() + cellWidth * (i + 1);
                int markerColor = selected ? ACCENT : hovered ? PRIMARY : SECONDARY;
                drawAsset(graphics, "components/slider_thumb", centerX - 7,
                        swatchY + (swatchSize - 13) / 2, 13, 13, markerColor);
            }
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            int[] colors = colors();
            int index = Math.min(colors.length - 1,
                    Math.max(0, ((int) event.x() - getX()) * colors.length
                            / Math.max(1, getWidth())));
            onSelect.accept(colors[index]);
        }

        private static int[] colors() {
            return new int[]{ACCENT, ACCENT_HOVER, SUCCESS, WARNING, ERROR,
                    PRIMARY, SECONDARY, 0xFF9B8CFF};
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    static final class ValueSlider extends TidalClickableWidget {
        private final IntSupplier value;
        private final IntConsumer onChange;
        private final int minimum;
        private final int maximum;
        private final String label;
        private final String icon;
        private int leadingInset;
        private String valueSuffix = "%";
        private boolean dragging;

        ValueSlider(int x, int y, int width, int height, String label, IntSupplier value,
                    IntConsumer onChange, int minimum, int maximum) {
            this(x, y, width, height, label, "hidden", value, onChange, minimum, maximum);
        }

        ValueSlider(int x, int y, int width, int height, String label, String icon,
                    IntSupplier value, IntConsumer onChange, int minimum, int maximum) {
            super(x, y, width, height, Component.literal(label));
            this.label = label;
            this.icon = icon;
            leadingInset = icon == null ? 0 : 18;
            this.value = value;
            this.onChange = onChange;
            this.minimum = minimum;
            this.maximum = maximum;
        }

        void setValueFromX(double mouseX) {
            int trackX = getX() + leadingInset + 8;
            int trackWidth = Math.max(1, getWidth() - leadingInset - 16);
            float ratio = (float) Math.max(0.0, Math.min(1.0,
                    (mouseX - trackX - 7) / Math.max(1, trackWidth - 14)));
            onChange.accept(Math.round(minimum + ratio * (maximum - minimum)));
        }

        void setLeadingInset(int leadingInset) {
            this.leadingInset = Math.max(0, leadingInset);
        }

        void setDragging(boolean dragging) {
            this.dragging = dragging;
        }

        void setValueSuffix(String valueSuffix) {
            this.valueSuffix = valueSuffix;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int current = Math.max(minimum, Math.min(maximum, value.getAsInt()));
            boolean enabled = active;
            if (icon != null) drawIcon(graphics, icon, getX(), getY(), SECONDARY);
            int labelX = getX() + leadingInset;
            String valueText = current + valueSuffix;
            int valueWidth = Math.min(getWidth() - leadingInset,
                    font.width(valueText) + 16);
            int valueX = getRight() - valueWidth;
            label(graphics, font, fitText(font, label, Math.max(0, valueX - labelX - 8)),
                    labelX, getY() + (18 - font.lineHeight) / 2, PRIMARY);
            roundedRect(graphics, valueX, getY(), valueWidth, 18,
                    withAlpha(ACCENT, enabled ? 112 : 64),
                    withAlpha(ACCENT_SURFACE, enabled ? 255 : 118), 9);
            centeredLabel(graphics, font, valueText, valueX + valueWidth / 2,
                    getY() + (18 - font.lineHeight) / 2,
                    enabled ? ACCENT : DISABLED);

            int trackX = getX() + leadingInset + 8;
            int trackY = getY() + getHeight() - 11;
            int trackWidth = Math.max(1, getWidth() - leadingInset - 16);
            float progress = (current - minimum) / (float) Math.max(1, maximum - minimum);
            int knobCenterX = trackX + 7 + Math.round(progress
                    * Math.max(0, trackWidth - 14));
            roundedRect(graphics, trackX, trackY, trackWidth, 6,
                    withAlpha(PRIMARY, enabled ? 28 : 16),
                    enabled ? INTERACTIVE : withAlpha(INTERACTIVE, 128), 3);
            int fillWidth = knobCenterX - trackX;
            if (fillWidth > 0) {
                roundedRect(graphics, trackX, trackY, fillWidth, 6,
                        withAlpha(ACCENT, enabled ? 210 : 90),
                        withAlpha(ACCENT, enabled ? 230 : 100), 3);
            }

            int knobSize = dragging ? 18 : isHoveredOrFocused() ? 16 : 14;
            int knobX = knobCenterX - knobSize / 2;
            int knobY = trackY + 3 - knobSize / 2;
            if (dragging || isHoveredOrFocused()) {
                roundedRect(graphics, knobCenterX - 11, knobY - 3, 22, 22,
                        withAlpha(ACCENT, 40), withAlpha(ACCENT, 18), 11);
            }
            roundedRect(graphics, knobX, knobY, knobSize, knobSize,
                    withAlpha(enabled ? ACCENT : DISABLED, enabled ? 255 : 140),
                    TidalTheme.light ? 0xFFFFFFFF : ELEVATED, knobSize / 2);
            roundedRect(graphics, knobCenterX - 3, trackY, 6, 6,
                    withAlpha(ACCENT, enabled ? 230 : 110),
                    withAlpha(ACCENT, enabled ? 245 : 125), 3);
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            setValueFromX(event.x());
        }

        @Override
        protected boolean clickOnPress() {
            return true;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    static final class ModuleRow extends TidalClickableWidget {
        private TidalModule module;
        private Runnable select;
        private Runnable toggle;
        private float hover;
        private float switchProgress;
        private float selectedProgress;
        private float clickProgress;
        private TidalMotion.Spring appearance = new TidalMotion.Spring(0.0f);
        private long appearanceDelayUntil;
        private boolean togglePressed;
        private TidalModule cachedNameModule;
        private int cachedNameWidth = -1;
        private String cachedFittedName;
        private TidalModule cachedDescriptionModule;
        private int cachedDescriptionWidth = -1;
        private String cachedFittedDescription;

        ModuleRow(int x, int y, int width, int height, TidalModule module,
                  Runnable select, Runnable toggle) {
            super(x, y, width, height, Component.literal(module.name));
            setModule(module, select, toggle);
        }

        void setModule(TidalModule module, Runnable select, Runnable toggle) {
            if (this.module != module) {
                appearanceDelayUntil = TidalUi.nowMillis()
                        + Math.min(Math.max(0, TidalModules.all().indexOf(module)) * 8L,
                        TidalTheme.Motion.STAGGER_TOTAL_MILLIS);
                appearance = new TidalMotion.Spring(0.0f);
            }
            this.module = module;
            this.select = select;
            this.toggle = toggle;
            active = module.implemented;
            setMessage(Component.literal(module.name));
        }

        TidalModule getModule() {
            return module;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            long now = TidalUi.nowMillis();
            float appear = appearance.step(TidalConfig.uiAnimations
                    && !TidalUiTestRunner.isActive()
                    && now < appearanceDelayUntil ? 0.0f : 1.0f, 190.0f, 0.92f);
            float previousAlpha = frameAlpha;
            boolean behindInspector = hoverSuppressed;
            setFrameAlpha(previousAlpha * appear * (behindInspector ? 0.14f : 1.0f));
            boolean occludedByInspector = behindInspector
                    && TidalScreen.inspectorOverlaps(getX(), getY(), getWidth(), getHeight());
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(0.0f, Math.round((1.0f - appear) * 5.0f));
            hover = TidalMotion.approach(hover,
                    active && !hoverSuppressed && isHoveredOrFocused() ? 1.0f : 0.0f, 14.0f);
            selectedProgress = TidalMotion.approach(selectedProgress,
                    module == TidalScreen.selectedModule() ? 1.0f : 0.0f, 11.0f);
            switchProgress = TidalMotion.approach(switchProgress,
                    module.enabled ? 1.0f : 0.0f, 16.0f);
            clickProgress = TidalMotion.approach(clickProgress, 0.0f, 22.0f);

            int cardBorder = Math.max(41, Math.max(Math.round(72 * hover),
                    Math.max(Math.round(102 * selectedProgress), Math.round(80 * clickProgress))));
            int cardFill = Math.max(Math.round(20 * hover),
                    Math.max(Math.round(26 * selectedProgress), Math.round(24 * clickProgress)));
            if (!occludedByInspector) {
                roundedControl(graphics, getX(), getY(), getWidth(), getHeight(),
                        withAlpha(0xFFFFFFFF, Math.round(cardBorder * frameAlpha)),
                        withAlpha(0xFFFFFFFF, Math.round(cardFill * frameAlpha)), 12);
                if (isFocused()) {
                    roundedOutline(graphics, getX(), getY(), getWidth(), getHeight(),
                            withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 170)), 12);
                }
            }
            if (occludedByInspector) {
                // Keep covered module cards from bleeding text/icons/toggles through the popover.
                pose.popMatrix();
                setFrameAlpha(previousAlpha);
                return;
            }

            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int iconInset = 30;
            int nameColor = PRIMARY;
            int textX = getX() + CARD_CONTENT_INSET + iconInset;
            int controlsRightInset = CARD_CONTENT_INSET + 40 + 8 + 36 + 8;
            int textRight = getRight() - controlsRightInset;
            int nameWidth = Math.max(0, textRight - textX);
            if (module != cachedNameModule || nameWidth != cachedNameWidth) {
                cachedNameModule = module;
                cachedNameWidth = nameWidth;
                cachedFittedName = fitText(font, module.name, nameWidth);
            }
            if (module != cachedDescriptionModule || nameWidth != cachedDescriptionWidth) {
                cachedDescriptionModule = module;
                cachedDescriptionWidth = nameWidth;
                cachedFittedDescription = fitText(font, module.description, nameWidth);
            }
            int contentHeight = font.lineHeight * (module.serverRestricted ? 3 : 2)
                    + (module.serverRestricted ? 8 : 4);
            int titleY = getY() + (getHeight() - contentHeight) / 2;
            int linePitch = font.lineHeight + 4;
            TidalTextRenderer.draw(graphics, font, cachedFittedName,
                    textX, titleY, nameColor, true);
            TidalTextRenderer.draw(graphics, font, cachedFittedDescription,
                    textX, titleY + linePitch,
                    SECONDARY);
            if (module.serverRestricted) {
                String badgeText = "Safe Mode";
                int badgeWidth = Math.min(nameWidth,
                        TidalUi.textWidth(font, badgeText) + 10);
                int badgeHeight = font.lineHeight + 2;
                int badgeY = titleY + linePitch * 2 - 1;
                roundedPanel(graphics, textX, badgeY, badgeWidth, badgeHeight,
                        withAlpha(TidalTheme.WARNING, Math.round(frameAlpha * 34)),
                        TidalTheme.Radius.CONTROL / 2);
                roundedOutline(graphics, textX, badgeY, badgeWidth, badgeHeight,
                        withAlpha(TidalTheme.WARNING, Math.round(frameAlpha * 120)),
                        TidalTheme.Radius.CONTROL / 2);
                TidalUi.label(graphics, font,
                        TidalTextRenderer.fit(font, badgeText, Math.max(0, badgeWidth - 10)),
                        textX + 5, badgeY + 1, TidalTheme.WARNING);
            }
            drawAsset(graphics, moduleIconPath(module),
                    getX() + CARD_CONTENT_INSET,
                    getY() + (getHeight() - 16) / 2, 16, 16,
                    module.enabled ? ACCENT : PRIMARY);

            if (module.implemented) {
                int trackX = getRight() - CARD_CONTENT_INSET - 40;
                int settingsX = trackX - 8 - 36;
                int settingsY = getY() + (getHeight() - 36) / 2;
                boolean settingsHover = !hoverSuppressed
                        && mouseX >= settingsX && mouseX < settingsX + 36
                        && mouseY >= settingsY && mouseY < settingsY + 36;
                if (!module.settings.isEmpty()) {
                    drawAsset(graphics, "components/icon_button",
                            settingsX, settingsY, 36, 36, withAlpha(0xFFFFFFFF, 210));
                    if (settingsHover) {
                        drawAsset(graphics, "components/icon_button_hover",
                                settingsX, settingsY, 36, 36, withAlpha(0xFFFFFFFF, 150));
                    }
                    drawIcon(graphics, "settings", settingsX + 10, settingsY + 10,
                            settingsHover ? PRIMARY : SECONDARY);
                }
                int trackY = getY() + (getHeight() - 22) / 2;
                boolean toggleHover = !hoverSuppressed
                        && mouseX >= trackX && mouseX < trackX + 40
                        && mouseY >= trackY && mouseY < trackY + 22;
                drawToggle(graphics, trackX, trackY, 40, 22, switchProgress,
                        toggleHover ? 1.0f : 0.0f, module.implemented);
            }
            pose.popMatrix();
            setFrameAlpha(previousAlpha);
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            if (!module.implemented) return;
            clickProgress = 1.0f;
            int toggleX = getRight() - CARD_CONTENT_INSET - 40;
            int settingsX = toggleX - 8 - 36;
            boolean settingsPressed = module.implemented
                    && event.x() >= settingsX && event.x() < settingsX + 36;
            togglePressed = module.implemented && !settingsPressed
                    && event.x() >= toggleX && event.x() < toggleX + 40;
            if (togglePressed) toggle.run();
            else if (!module.settings.isEmpty()) select.run();
            else toggle.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

    }

    static final class InstalledModRow extends TidalClickableWidget {
        private TidalModManager.ModEntry entry;
        private final Consumer<TidalModManager.ModEntry> toggle;
        private final Consumer<TidalModManager.ModEntry> openSettings;
        private final Consumer<TidalModManager.ModEntry> openDetails;
        private float hover;
        private float switchProgress;

        InstalledModRow(int x, int y, int width, int height,
                        TidalModManager.ModEntry entry,
                        Consumer<TidalModManager.ModEntry> toggle,
                        Consumer<TidalModManager.ModEntry> openSettings,
                        Consumer<TidalModManager.ModEntry> openDetails) {
            super(x, y, width, height, Component.literal(entry.name));
            this.entry = entry;
            this.toggle = toggle;
            this.openSettings = openSettings;
            this.openDetails = openDetails;
            updateActions();
        }

        void setEntry(TidalModManager.ModEntry entry) {
            this.entry = entry;
            setMessage(Component.literal(entry.name));
            updateActions();
        }

        private void updateActions() {
            active = true;
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            if (!active || mouseY < getY() || mouseY >= getBottom()) return false;
            if (mouseX >= getX() && mouseX < getRight()) return true;
            int toggleX = getRight() - CARD_CONTENT_INSET - 40;
            int settingsLeft = entry.canToggle() ? toggleX - 8 - 36
                    : getRight() - CARD_CONTENT_INSET - 36;
            int settingsRight = settingsLeft + 36;
            boolean settings = entry.canOpenSettings() && mouseX >= settingsLeft
                    && mouseX < settingsRight;
            boolean toggle = entry.canToggle() && mouseX >= toggleX
                    && mouseX < toggleX + 40;
            return settings || toggle;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            boolean cardHovered = mouseX >= getX() && mouseX < getRight()
                    && mouseY >= getY() && mouseY < getBottom();
            hover = TidalMotion.approach(hover, cardHovered ? 1.0f : 0.0f, 14.0f);
            switchProgress = TidalMotion.approach(switchProgress,
                    (entry.pending ? entry.pendingEnabled : entry.enabled) ? 1.0f : 0.0f,
                    16.0f);
            roundedControl(graphics, getX(), getY(), getWidth(), getHeight(),
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha
                            * Math.max(41, Math.round(72 * hover)))),
                    withAlpha(0xFFFFFFFF, Math.round(frameAlpha * hover * 20)), 12);

            int iconX = getX() + CARD_CONTENT_INSET;
            int iconY = getY() + (getHeight() - 32) / 2;
            drawAsset(graphics, "tidal/ui/polyglass_module_card", iconX, iconY, 32, 32);
            if (entry.icon != null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, entry.icon, iconX + 2, iconY + 2,
                        0, 0, 28, 28, 32, 32, 32, 32);
                TidalUiValidator.recordIcon(iconX + 2, iconY + 2, 28, 28);
            } else {
                Font font = net.minecraft.client.Minecraft.getInstance().font;
                String initial = entry.name.isBlank() ? "?" : entry.name.substring(0, 1)
                        .toUpperCase(Locale.ROOT);
                centeredLabel(graphics, font, initial, iconX + 16,
                        iconY + (32 - font.lineHeight) / 2, SECONDARY);
            }

            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int toggleX = getRight() - CARD_CONTENT_INSET - 40;
            int settingsX = entry.canToggle() ? toggleX - 8 - 36
                    : getRight() - CARD_CONTENT_INSET - 36;
            int controlsLeft = entry.canToggle() ? toggleX
                    : entry.canOpenSettings() ? settingsX
                    : getRight() - CARD_CONTENT_INSET;
            int textX = iconX + 40;
            int textWidth = Math.max(0, controlsLeft - 8 - textX);
            int titleY = getY() + 8;
            strongLabel(graphics, font, fitText(font, entry.name, textWidth),
                    textX, titleY, PRIMARY);
            label(graphics, font, fitText(font, entry.id + " · " + entry.version, textWidth),
                    textX, titleY + font.lineHeight + 2, SECONDARY);
            label(graphics, font, fitText(font,
                            entry.authors.isEmpty() ? entry.environment
                                    : entry.authors + " · " + entry.environment,
                            textWidth),
                    textX, titleY + (font.lineHeight + 2) * 2, MUTED);
            label(graphics, font, fitText(font, entry.description, textWidth),
                    textX, titleY + (font.lineHeight + 2) * 3, SECONDARY);

            String status = entry.status();
            int statusColor = entry.pending || entry.failure != null
                    || entry.settingsFailure != null || entry.toggle == null
                    ? SECONDARY : entry.enabled ? PRIMARY : SECONDARY;
            label(graphics, font, fitText(font, status, textWidth),
                    textX, titleY + (font.lineHeight + 2) * 4, statusColor);

            int actionY = getY() + (getHeight() - 36) / 2;
            if (entry.canOpenSettings()) {
                boolean settingsHover = mouseX >= settingsX && mouseX < settingsX + 36
                        && mouseY >= actionY && mouseY < actionY + 36;
                drawAsset(graphics, "components/icon_button", settingsX, actionY, 36, 36);
                if (settingsHover) {
                    drawAsset(graphics, "components/icon_button_hover",
                            settingsX, actionY, 36, 36, withAlpha(0xFFFFFFFF, 150));
                }
                drawIcon(graphics, "settings", settingsX + 10, actionY + 10,
                        settingsHover ? PRIMARY : SECONDARY);
            }
            if (entry.canToggle()) {
                int trackY = getY() + (getHeight() - 22) / 2;
                boolean toggleHover = mouseX >= toggleX && mouseX < toggleX + 40
                        && mouseY >= trackY && mouseY < trackY + 22;
                drawToggle(graphics, toggleX, trackY, 40, 22, switchProgress,
                        toggleHover ? 1.0f : 0.0f, true);
            }
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            int toggleX = getRight() - CARD_CONTENT_INSET - 40;
            int settingsX = entry.canToggle() ? toggleX - 8 - 36
                    : getRight() - CARD_CONTENT_INSET - 36;
            if (entry.canOpenSettings() && event.x() >= settingsX
                    && event.x() < settingsX + 36) {
                openSettings.accept(entry);
            } else if (entry.canToggle() && event.x() >= toggleX
                    && event.x() < toggleX + 40) {
                toggle.accept(entry);
            } else {
                openDetails.accept(entry);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
