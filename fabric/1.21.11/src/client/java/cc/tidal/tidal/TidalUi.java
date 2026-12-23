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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.FormattedCharSequence;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

final class TidalUi {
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

    private TidalUi() {}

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

    static void drawToggle(GuiGraphics graphics, int x, int y, int maxWidth,
                           int maxHeight, float progress, float hover, boolean enabled) {
        LiquidGlassAssets.Asset off = LiquidGlassAssets.require("tidal/ui/toggle_off");
        LiquidGlassAssets.Asset on = LiquidGlassAssets.require("tidal/ui/toggle_on");
        if (off.width() != on.width() || off.height() != on.height()) {
            throw new IllegalStateException("Toggle state assets must have matching dimensions");
        }
        float scale = Math.min(maxWidth / (float) off.width(),
                maxHeight / (float) off.height());
        int width = Math.max(1, Math.round(off.width() * scale));
        int height = Math.max(1, Math.round(off.height() * scale));
        int drawX = x + (maxWidth - width) / 2;
        int drawY = y + (maxHeight - height) / 2;
        progress = Math.max(0.0f, Math.min(1.0f, progress));
        hover = enabled ? Math.max(0.0f, Math.min(1.0f, hover)) : 0.0f;
        drawAsset(graphics, off.path(), drawX, drawY, width, height,
                withAlpha(0xFFFFFFFF, Math.round((1.0f - progress) * 255)));
        drawAsset(graphics, on.path(), drawX, drawY, width, height,
                withAlpha(0xFFFFFFFF, Math.round(progress * 255)));
        if (hover > 0.01f) {
            int color = withAlpha(ACCENT_HOVER, Math.round(hover * frameAlpha * 180));
            graphics.fill(drawX - 1, drawY - 1, drawX + width + 1, drawY, color);
            graphics.fill(drawX - 1, drawY + height, drawX + width + 1,
                    drawY + height + 1, color);
            graphics.fill(drawX - 1, drawY, drawX, drawY + height, color);
            graphics.fill(drawX + width, drawY, drawX + width + 1, drawY + height, color);
        }
    }

    static void drawTooltip(GuiGraphics graphics, Font font, String text,
                            int anchorX, int anchorY, int anchorWidth, int anchorHeight) {
        if (text == null || text.isBlank()) return;
        Minecraft client = Minecraft.getInstance();
        int screenWidth = client.getWindow().getGuiScaledWidth();
        int screenHeight = client.getWindow().getGuiScaledHeight();
        int maxTextWidth = Math.min(220, Math.max(112, screenWidth - 32));
        List<String> lines = wrapTooltipText(font, text, maxTextWidth - 16);
        int tooltipWidth = 16;
        for (String line : lines) {
            tooltipWidth = Math.max(tooltipWidth, font.width(line) + 16);
        }
        tooltipWidth = Math.min(maxTextWidth, tooltipWidth);
        int tooltipHeight = 8 + lines.size() * font.lineHeight;
        int x = anchorX + (anchorWidth - tooltipWidth) / 2;
        int y = anchorY - tooltipHeight - 8;
        if (y < 6) y = anchorY + anchorHeight + 8;
        x = Math.max(6, Math.min(x, screenWidth - tooltipWidth - 6));
        y = Math.max(6, Math.min(y, screenHeight - tooltipHeight - 6));

        panel(graphics, x, y, tooltipWidth, tooltipHeight,
                withAlpha(TidalTheme.ELEVATED, 0xF2), 6);
        int textY = y + 4;
        for (String line : lines) {
            label(graphics, font, line, x + 8, textY, PRIMARY);
            textY += font.lineHeight;
        }
    }

    private static List<String> wrapTooltipText(Font font, String text, int maxWidth) {
        List<String> lines = new java.util.ArrayList<>();
        List<String> words = java.util.Arrays.asList(text.trim().split("\\s+"));
        StringBuilder line = new StringBuilder();
        for (String word : words) {
            if (line.length() == 0) {
                line.append(word);
            } else if (font.width(line + " " + word) <= maxWidth) {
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

    static void drawAsset(GuiGraphics graphics, String path, int x, int y,
                          int width, int height) {
        drawAsset(graphics, path, x, y, width, height, 0xFFFFFFFF);
    }

    static void drawIcon(GuiGraphics graphics, String name, int x, int y, int tint) {
        String polyGlassIcon = polyGlassUiIcon(name);
        String path = polyGlassIcon == null ? "icons/" + name : polyGlassIcon;
        TidalIcon icon = TidalIcon.byLegacyName(path);
        if (icon == null) {
            warnUnmappedIcon(path);
            return;
        }
        drawIcon(graphics, icon, x, y, 16, tint);
    }

    static void drawIcon(GuiGraphics graphics, TidalIcon icon, int x, int y,
                         int logicalSize, int tint) {
        if (icon == null || logicalSize <= 0 || MISSING_ICONS.contains(icon)) return;
        int guiScale = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
        int size = icon.bestSize(logicalSize * guiScale);
        net.minecraft.resources.Identifier texture = iconTexture(icon, size);
        if (texture == null) return;
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0,
                logicalSize, logicalSize, size, size, size, size,
                withOpacity(tint, frameAlpha));
    }

    private static net.minecraft.resources.Identifier iconTexture(TidalIcon icon, int size) {
        Map<Integer, net.minecraft.resources.Identifier> sizes =
                ICON_TEXTURES.computeIfAbsent(icon, ignored -> new LinkedHashMap<>());
        net.minecraft.resources.Identifier cached = sizes.get(size);
        if (cached != null) return cached;
        String fileName = icon.name().toLowerCase(Locale.ROOT) + "_" + size;
        net.minecraft.resources.Identifier id =
                net.minecraft.resources.Identifier.fromNamespaceAndPath("tidal",
                        "icons/lucide/" + fileName);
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

    private static final Map<TidalIcon, Map<Integer, net.minecraft.resources.Identifier>>
            ICON_TEXTURES = new java.util.EnumMap<>(TidalIcon.class);
    private static final java.util.Set<TidalIcon> MISSING_ICONS =
            java.util.EnumSet.noneOf(TidalIcon.class);
    private static final java.util.Set<String> UNMAPPED_ICONS = new java.util.HashSet<>();

    private static void warnUnmappedIcon(String path) {
        if (UNMAPPED_ICONS.add(path)) {
            org.slf4j.LoggerFactory.getLogger("Tidal Icons")
                    .warn("Unmapped icon {}", path);
        }
    }

    private static final class LinearTexture
            extends net.minecraft.client.renderer.texture.DynamicTexture {
        LinearTexture(String label, com.mojang.blaze3d.platform.NativeImage image) {
            super(() -> label, image);
            sampler = com.mojang.blaze3d.systems.RenderSystem.getSamplerCache()
                    .getClampToEdge(com.mojang.blaze3d.textures.FilterMode.LINEAR);
        }
    }

    static String moduleIconPath(TidalModule module) {
        if (TidalIcon.byModuleId(module.id) == null) {
            throw new IllegalStateException("Missing module icon for " + module.id);
        }
        return "icons/modules/" + module.id;
    }

    static void drawAsset(GuiGraphics graphics, String path, int x, int y,
                          int width, int height, int tint) {
        if (width <= 0 || height <= 0) return;
        tint = withOpacity(tint, frameAlpha);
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
        if (path.startsWith("controls/knob-")
                || path.startsWith("components/slider_thumb")) {
            int fill = withAlpha(tint, Math.round(frameAlpha
                    * (path.endsWith("disabled") ? 166 : 255)));
            roundedFillSmooth(graphics, x, y, width, height, fill,
                    Math.max(1, Math.min(width, height) / 2));
            return;
        }
        if (path.startsWith("buttons/")
                || path.startsWith("components/button")
                || path.startsWith("components/icon_button")
                || path.startsWith("components/menu_card")
                || path.startsWith("components/menu_button")
                || path.startsWith("components/panel")
                || path.startsWith("components/card")
                || path.startsWith("tidal/ui/polyglass")
                || path.startsWith("tidal/ui/button")) {
            int radius = path.contains("card") || path.contains("panel") ? 14
                    : path.contains("menu") ? 12 : 10;
            BetterGlassRenderer.surface(x, y, width, height, radius, glassTier(path));
            if (width > 1 && height > 1) {
                drawRoundedOutline(graphics, x, y, width, height,
                        withAlpha(TidalTheme.BORDER_ELEVATED, 96), radius);
            }
            return;
        }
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

    static int snapDevicePixel(double logicalCoordinate, double deviceScale) {
        if (!Double.isFinite(logicalCoordinate) || !Double.isFinite(deviceScale)
                || deviceScale <= 0) {
            throw new IllegalArgumentException("Invalid device coordinate or scale");
        }
        return (int) Math.round(logicalCoordinate * deviceScale);
    }

    private static void drawAssetDevice(GuiGraphics graphics,
                                        LiquidGlassAssets.Asset asset,
                                        net.minecraft.resources.Identifier texture,
                                        int x, int y, int width, int height, int tint) {
        int deviceWidth = LiquidGlassAssets.deviceWidth(asset);
        int deviceHeight = LiquidGlassAssets.deviceHeight(asset);
        int sourceLeft = asset.scaledInsetX(asset.nineSlice().left(), deviceWidth);
        int sourceRight = asset.scaledInsetX(asset.nineSlice().right(), deviceWidth);
        int sourceTop = asset.scaledInsetY(asset.nineSlice().top(), deviceHeight);
        int sourceBottom = asset.scaledInsetY(asset.nineSlice().bottom(), deviceHeight);
        int left = asset.scaling() == LiquidGlassAssets.Scaling.NINE_SLICE_Y ? 0 : sourceLeft;
        int right = asset.scaling() == LiquidGlassAssets.Scaling.NINE_SLICE_Y ? 0 : sourceRight;
        int top = asset.scaling() == LiquidGlassAssets.Scaling.NINE_SLICE_X ? 0 : sourceTop;
        int bottom = asset.scaling() == LiquidGlassAssets.Scaling.NINE_SLICE_X ? 0 : sourceBottom;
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

    private static void blitAssetSlice(GuiGraphics graphics,
                                       net.minecraft.resources.Identifier texture,
                                       int textureWidth, int textureHeight,
                                       int u, int v, int sourceWidth, int sourceHeight,
                                       int x, int y, int width, int height, int tint) {
        if (width <= 0 || height <= 0) return;
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, width, height,
                sourceWidth, sourceHeight, textureWidth, textureHeight, tint);
    }

    static void panel(GuiGraphics graphics, int x, int y, int width, int height,
                      int color, int radius) {
        if (width <= 0 || height <= 0) return;
        BetterGlassRenderer.surface(x, y, width, height, radius, "window");
        drawRoundedOutline(graphics, x, y, width, height,
                withAlpha(TidalTheme.BORDER_ELEVATED, 96), radius);
    }

    private static String glassTier(String path) {
        if (path.contains("panel")) return "window";
        if (path.contains("card") || path.contains("polyglass")) return "card";
        return "control";
    }

    /** Anti-aliased rounded fill: corner rows get coverage-blended edge pixels. */
    static void roundedFillSmooth(GuiGraphics graphics, int x, int y, int width,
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

    /** Pose-local rounded rect: smooth fill plus a 1px border at the same radius. */
    static void roundedRectLocal(GuiGraphics graphics, int x, int y, int width,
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

    private static void drawRoundedOutline(GuiGraphics graphics, int x, int y,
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

    private static void fillRoundedSpan(GuiGraphics graphics, double left,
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

    static void cleanCard(GuiGraphics graphics, int x, int y, int width, int height) {
        cleanCard(graphics, x, y, width, height, false);
    }

    static void cleanCard(GuiGraphics graphics, int x, int y, int width, int height,
                          boolean hovered) {
        drawRoundedOutline(graphics, x, y, width, height,
                withAlpha(hovered ? TidalTheme.ACCENT : TidalTheme.BORDER_ELEVATED,
                        hovered ? 96 : 64),
                TidalTheme.Radius.PANEL);
    }

    private static String polyGlassUiIcon(String name) {
        return switch (name) {
            case "search" -> "tidal/ui/search";
            case "close" -> "tidal/ui/close";
            case "left", "back", "arrow_back" -> "tidal/ui/arrow_back";
            case "right", "forward", "arrow_forward" -> "tidal/ui/arrow_forward";
            case "down", "chevron_down" -> "tidal/ui/chevron_down";
            case "settings", "settings_gear" -> "tidal/ui/settings_gear";
            case "eye" -> "icons/ui/eye";
            case "grid_snap" -> "icons/ui/grid_snap";
            case "resize" -> "icons/ui/resize";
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

    static void borderedPanel(GuiGraphics graphics, int x, int y, int width, int height,
                              int color, int radius, boolean focused) {
        panel(graphics, x, y, width, height, color, radius);
        drawAsset(graphics, focused ? "borders/focus-ring-r8"
                        : "borders/selected-outline-r8",
                x - 2, y - 2, width + 4, height + 4,
                withAlpha(focused ? BORDER_FOCUS : BORDER_ELEVATED, 180));
    }

    static void label(GuiGraphics graphics, Font font, String text, int x, int y,
                      int color) {
        TidalTextRenderer.draw(graphics, font, text, x, y, color);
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

    static void centeredLabel(GuiGraphics graphics, Font font, String text,
                              int centerX, int y, int color) {
        TidalTextRenderer.draw(graphics, font, text,
                centerX - textWidth(font, text) / 2.0f, y, color);
    }

    static int wrappedLabel(GuiGraphics graphics, Font font, String text,
                            int x, int y, int width, int color) {
        int boundedWidth = Math.max(1, width);
        if (!text.equals(wrappedText) || boundedWidth != wrappedWidth) {
            wrappedText = text;
            wrappedWidth = boundedWidth;
            wrappedLines = wrapText(font, text, boundedWidth);
        }
        for (int i = 0; i < wrappedLines.size(); i++) {
            TidalTextRenderer.draw(graphics, font, wrappedLines.get(i),
                    x, y + i * font.lineHeight, color);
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

    static void strongLabel(GuiGraphics graphics, Font font, String text, int x, int y,
                            int color) {
        TidalTextRenderer.draw(graphics, font, text, x, y, color, true);
    }

    static int strongWidth(Font font, String text) {
        return TidalTextRenderer.width(text);
    }

    private static Component strongText(String text) {
        if (text.length() > MAX_STRONG_TEXT_LENGTH) {
            return Component.literal(text).withStyle(ChatFormatting.BOLD);
        }
        return STRONG_TEXT.computeIfAbsent(text,
                value -> Component.literal(value).withStyle(ChatFormatting.BOLD));
    }

    static void sectionHeader(GuiGraphics graphics, Font font, String title,
                              String detail, int x, int y, int width) {
        int textY = y + Math.max(0, (18 - font.lineHeight) / 2);
        label(graphics, font, title, x + 4, textY, PRIMARY);
        if (!detail.isEmpty()) {
            int detailX = x + width - 4 - textWidth(font, detail);
            label(graphics, font, detail, detailX, textY, SECONDARY);
        }

        panel(graphics, x, y + 18, width, 1, 0x20FFFFFF, 0);
    }

    static int windowWidth(int screenWidth) {
        return Math.max(320, Math.min(900, screenWidth - 48));
    }

    static int windowHeight(int screenHeight) {
        return Math.max(260, Math.min(560, screenHeight - 48));
    }

    static void windowShell(GuiGraphics graphics, Font font, int x, int y,
                            int width, int height, String title, String subtitle) {
        panel(graphics, x, y, width, height, TidalTheme.SURFACE, TidalTheme.Radius.WINDOW);
        sectionHeader(graphics, font, title, subtitle, x + 24, y + 12, width - 48);
    }

    static void surface(GuiGraphics graphics, int x, int y, int width, int height,
                        TidalTheme.Surface surface) {
        int color = switch (surface) {
            case PANEL -> TidalTheme.SURFACE;
            case PANEL_INSET -> TidalTheme.INTERACTIVE;
            case CONTROL -> TidalTheme.HOVER;
        };
        panel(graphics, x, y, width, height, color, TidalTheme.Radius.PANEL);
    }

    static void card(GuiGraphics graphics, int x, int y, int width, int height,
                     boolean hovered) {
        panel(graphics, x, y, width, height,
                hovered ? TidalTheme.HOVER : TidalTheme.SURFACE, TidalTheme.Radius.PANEL);
    }

    static void outline(GuiGraphics graphics, int x, int y, int width, int height,
                        int color, int radius) {
        roundedRectLocal(graphics, x, y, width, height, color, 0, radius);
    }

    static void roundedRect(GuiGraphics graphics, int x, int y, int width, int height,
                            int borderColor, int fillColor, int radius) {
        roundedRectLocal(graphics, x, y, width, height, borderColor, fillColor, radius);
    }

    static void skeleton(GuiGraphics graphics, int x, int y, int width, int height, int radius) {
        roundedFillSmooth(graphics, x, y, width, height,
                withOpacity(TidalTheme.INTERACTIVE, 0.72f), radius);
    }

    static void emptyState(GuiGraphics graphics, Font font, String title, String detail,
                           int x, int y, int width, int height) {
        panel(graphics, x, y, width, height, TidalTheme.SURFACE, TidalTheme.Radius.PANEL);
        int textY = y + Math.max(8, (height - font.lineHeight * 2) / 2);
        label(graphics, font, fitText(font, title, Math.max(1, width - 24)),
                x + 12, textY, PRIMARY);
        label(graphics, font, fitText(font, detail, Math.max(1, width - 24)),
                x + 12, textY + font.lineHeight + 4, SECONDARY);
    }

    static void captionLabel(GuiGraphics graphics, Font font, String text,
                             int x, int y, int color) {
        label(graphics, font, text, x, y, color);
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
                    Style.EMPTY.withColor(PRIMARY)
                            .withFont(TidalTheme.FONT_DESCRIPTION)));
        }

        private static int textInsetLeft(boolean searchIcon) {
            int safe = LiquidGlassAssets.require("inputs/field-normal").safeArea().left();
            return safe + (searchIcon ? 20 : 0);
        }

        private static int textInsetRight() {
            return LiquidGlassAssets.require("inputs/field-normal").safeArea().right();
        }

        void setError(boolean error) {
            this.error = error;
        }

        void setPasswordMask(String value, boolean masked) {
            this.maskedValue = "*".repeat(value.length());
            this.masked = masked;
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
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY,
                                             float delta) {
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
                drawAsset(graphics, "borders/focus-ring-r7", outerX - 2, outerY - 2,
                        outerWidth + 4, outerHeight + 4);
            }
            int textY = outerY + (outerHeight - uiFont.lineHeight) / 2;
            int left = getX();
            int right = getX() + getWidth();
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
            NAVIGATION, TAB, CONTROL, SECONDARY, PRIMARY, QUIET, CLOSE, PAGER, CENTERED,
            DESTRUCTIVE, ICON, MENU_ITEM
        }

        private final Runnable action;
        private final Style style;
        private float hover;
        private float highlightProgress;
        private boolean hoverSoundArmed;
        private float clickProgress;
        private boolean confirmationRequired;
        private long confirmationExpiresAt;
        private String confirmationLabel;
        private String cachedSourceLabel;
        private String cachedLabel;
        private String cachedIcon;
        private int cachedLabelWidth = -1;
        private int cachedLabelTextWidth;
        boolean highlighted;

        ActionButton(int x, int y, int width, int height, String label, Style style,
                     Runnable action) {
            this(x, y, width, height, label, style, action, SoundMode.TIDAL);
        }

        ActionButton(int x, int y, int width, int height, String label, Style style,
                     Runnable action, SoundMode soundMode) {
            super(x, y, width, height, Component.literal(label), soundMode);
            this.style = style;
            this.action = action;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX,
                                                int mouseY, float delta) {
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
            if (isFocused()) {
                drawAsset(graphics, "borders/focus-ring-r7", getX() - 2, getY() - 2,
                        getWidth() + 4, getHeight() + 4);
            }
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int textY = getY() + (getHeight() - font.lineHeight) / 2;
            String sourceLabel = getMessage().getString();
            if (!sourceLabel.equals(cachedSourceLabel)) {
                cachedSourceLabel = sourceLabel;
                cachedIcon = iconForLabel(sourceLabel);
                cachedLabel = null;
            }
            String icon = cachedIcon;
            boolean iconOnly = style == Style.CLOSE || style == Style.PAGER
                    || style == Style.ICON;
            int iconSize = 16;
            String normalTexture = style == Style.NAVIGATION || style == Style.MENU_ITEM
                    ? "tidal/ui/nav_pill_active" : buttonTexture("normal");
            LiquidGlassAssets.Insets safeArea = LiquidGlassAssets.require(normalTexture).safeArea();
            int iconGap = style == Style.MENU_ITEM ? 10 : 8;
            int horizontalInset = style == Style.MENU_ITEM ? 10
                    : icon == null ? 0 : 8;
            int availableTextWidth = icon == null ? getWidth() - safeArea.left()
                    - safeArea.right() : getWidth() - horizontalInset * 2 - iconSize - iconGap;
            if (cachedLabel == null || availableTextWidth != cachedLabelWidth) {
                cachedLabelWidth = availableTextWidth;
                cachedLabel = fitText(font, sourceLabel, Math.max(0, availableTextWidth));
                cachedLabelTextWidth = textWidth(font, cachedLabel);
            }
            if (icon != null) {
                int iconX = iconOnly ? getX() + (getWidth() - iconSize) / 2
                        : style == Style.MENU_ITEM ? getX() + horizontalInset
                        : getX() + Math.max(0,
                        (getWidth() - iconSize - iconGap - cachedLabelTextWidth) / 2);
                int iconColor = !active ? DISABLED
                        : style == Style.DESTRUCTIVE ? ERROR
                        : "pref_input".equals(icon) ? PRIMARY
                        : (style == Style.MENU_ITEM || style == Style.NAVIGATION)
                        && highlightProgress > 0.01f ? PRIMARY : SECONDARY;
                drawIcon(graphics, icon, iconX,
                        getY() + (getHeight() - iconSize) / 2, iconColor);
            }
            if (iconOnly) return;
            String label = cachedLabel;
            int color = !active ? DISABLED
                    : style == Style.QUIET || style == Style.MENU_ITEM ? SECONDARY
                    : style == Style.DESTRUCTIVE ? ERROR : PRIMARY;
            if (style == Style.MENU_ITEM || style == Style.NAVIGATION) {
                color = mix(SECONDARY, PRIMARY, Math.max(highlightProgress, hover * 0.35f));
            }
            int textX = icon == null
                    ? getX() + (getWidth() - cachedLabelTextWidth) / 2
                    : style == Style.MENU_ITEM
                    ? getX() + horizontalInset + iconSize + iconGap
                    : getX() + Math.max(0, (getWidth()
                    - iconSize - iconGap - cachedLabelTextWidth) / 2) + iconSize + iconGap;
            TidalTextRenderer.draw(graphics, font, label, textX, textY,
                    !active ? DISABLED : style == Style.DESTRUCTIVE
                            ? mix(ERROR, PRIMARY, hover * 0.35f) : mix(color, PRIMARY, hover));
        }

        private void drawButtonSurface(GuiGraphics graphics) {
            if (style == Style.NAVIGATION) {
                if (highlightProgress > 0.01f) {
                    drawAsset(graphics, "tidal/ui/nav_pill_active", getX() + 2, getY(),
                            Math.max(1, getWidth() - 4), getHeight(), withAlpha(0xFFFFFFFF,
                                    Math.round(highlightProgress * 144)));
                }
                return;
            }
            if (style == Style.MENU_ITEM) {
                if (highlightProgress > 0.01f) {
                    drawAsset(graphics, "tidal/ui/nav_pill_active", getX() + 2, getY(),
                            Math.max(1, getWidth() - 4), getHeight(), withAlpha(0xFFFFFFFF,
                                    Math.round(highlightProgress * 144)));
                }
                if (hover > 0.01f && highlightProgress < 0.99f) {
                    drawAsset(graphics, "tidal/ui/polyglass_card_hover", getX(), getY(),
                            getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                    Math.round(hover * (1.0f - highlightProgress) * 180)));
                }
                return;
            }
            if (style == Style.ICON && highlighted) {
                drawAsset(graphics, "buttons/icon-button-selected",
                        getX(), getY(), getWidth(), getHeight());
                if (hover > 0.01f) {
                    drawAsset(graphics, "buttons/button-secondary-hover",
                            getX(), getY(), getWidth(), getHeight(),
                            withAlpha(0xFFFFFFFF, Math.round(hover * 255)));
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
                                Math.round(hover * 255)));
            }
            if (clickProgress > 0.01f) {
                drawAsset(graphics, buttonTexture("pressed"), getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                Math.round(clickProgress * 255)));
            }
        }

        private String buttonTexture(String state) {
            return switch (style) {
                case PRIMARY -> switch (state) {
                    case "hover" -> "tidal/ui/button_primary_hover";
                    case "pressed" -> "tidal/ui/button_primary_pressed";
                    default -> "tidal/ui/button_primary";
                };
                case CONTROL -> state.equals("hover")
                        ? "tidal/ui/polyglass_card_hover"
                        : "tidal/ui/button_secondary";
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
            if (style == Style.CLOSE) return "close";
            if (style == Style.PAGER) return label.equals("‹") ? "left" : "right";
            String normalized = label.toLowerCase(Locale.ROOT);
            if (normalized.startsWith("back up configuration")) return "backup";
            if (normalized.startsWith("copy ")) return "copy";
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
            if (normalized.equals("audio")) return "audio";
            if (style == Style.MENU_ITEM) {
                String preferenceIcon = switch (normalized) {
                    case "appearance" -> "pref_appearance";
                    case "graphics" -> "pref_graphics";
                    case "text & fonts" -> "pref_typography";
                    case "input" -> "pref_input";
                    case "audio" -> "audio";
                    case "advanced" -> "pref_advanced";
                    default -> null;
                };
                if (preferenceIcon != null) return preferenceIcon;
                String navigationIcon = switch (normalized) {
                    case "edit hud" -> "nav_edit_hud";
                    case "modules" -> "nav_modules";
                    case "mods" -> "nav_mods";
                    case "framegen" -> "resize";
                    case "socials" -> "nav_socials";
                    case "cosmetics" -> "icon_cosmetics";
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
            if (style == Style.NAVIGATION) {
                if (normalized.equals("hud studio")) return "nav_edit_hud";
                if (normalized.equals("modules") || normalized.equals("mods")) {
                    return "nav_mods";
                }
                if (normalized.equals("settings")) return "nav_preferences";
            }
            if (normalized.equals("profiles")) return "nav_profiles";
            if (normalized.equals("keybinds")) return "nav_keybinds";
            if (normalized.equals("themes")) return "nav_themes";
            if (normalized.startsWith("merge")) return "hud_group_merge";
            if (normalized.equals("collapse")) return "collapse";
            if (normalized.equals("expand")) return "expand";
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
            if (active) {
                clickProgress = 1.0f;
                if (confirmationRequired) {
                    long now = nowMillis();
                    if (confirmationExpiresAt == 0 || now >= confirmationExpiresAt) {
                        confirmationExpiresAt = now + 3000;
                        confirmationLabel = getMessage().getString();
                        setMessage(Component.literal("Confirm?"));
                        return;
                    }
                    confirmationExpiresAt = 0;
                    setMessage(Component.literal(confirmationLabel));
                }
                action.run();
            }
        }

        private void requireConfirmation() {
            confirmationRequired = true;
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

        HitTarget(int x, int y, int width, int height, String label, Runnable action) {
            super(x, y, width, height, Component.literal(label));
            this.action = action;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {}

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
        protected void renderWidget(GuiGraphics graphics, int mouseX,
                                                int mouseY, float delta) {
            hover = TidalMotion.approach(hover,
                    active && isHoveredOrFocused() ? 1.0f : 0.0f, 14.0f);
            if (isFocused()) {
                drawAsset(graphics, "borders/focus-ring-r7",
                        getX() - 2, getY() - 2, getWidth() + 4, getHeight() + 4);
            }
            int boxX = getX();
            int boxY = getY() + (getHeight() - 13) / 2;
            int boxFill = !active ? 0xFF252A33 : checked ? ACCENT : 0xFF1C222C;
            int boxBorder = !active ? DISABLED
                    : hover > 0.01f ? ACCENT_HOVER : BORDER_ELEVATED;
            int boxOpacity = Math.round(frameAlpha * 255);
            graphics.fill(boxX, boxY, boxX + 13, boxY + 13,
                    withAlpha(boxFill, boxOpacity));
            graphics.fill(boxX, boxY, boxX + 13, boxY + 1,
                    withAlpha(boxBorder, boxOpacity));
            graphics.fill(boxX, boxY + 12, boxX + 13, boxY + 13,
                    withAlpha(boxBorder, boxOpacity));
            graphics.fill(boxX, boxY + 1, boxX + 1, boxY + 12,
                    withAlpha(boxBorder, boxOpacity));
            graphics.fill(boxX + 12, boxY + 1, boxX + 13, boxY + 12,
                    withAlpha(boxBorder, boxOpacity));
            if (checked) {
                drawAsset(graphics, "icons/ui/check", boxX + 1, boxY + 1, 11, 11,
                        withAlpha(active ? 0xFFFFFFFF : DISABLED, boxOpacity));
            }
            if (icon != null) {
                drawIcon(graphics, icon, getX() + 19,
                        getY() + (getHeight() - 16) / 2,
                        !active ? DISABLED : SECONDARY);
            }
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int labelX = getX() + (icon == null ? 22 : 41);
            String text = fitText(font, getMessage().getString(),
                    Math.max(0, getWidth() - (labelX - getX()) - 4));
            label(graphics, font, text, labelX,
                    getY() + (getHeight() - font.lineHeight) / 2,
                    !active ? DISABLED : PRIMARY);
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
        protected void renderWidget(GuiGraphics graphics, int mouseX,
                                                int mouseY, float delta) {
            hover = TidalMotion.approach(hover,
                    active && isHoveredOrFocused() ? 1.0f : 0.0f, 14.0f);
            progress = TidalMotion.approach(progress, checked ? 1.0f : 0.0f, 16.0f);
            drawAsset(graphics, "tidal/ui/polyglass_module_card", getX(), getY(),
                    getWidth(), getHeight(),
                    withAlpha(0xFFFFFFFF, TidalTheme.Glass.SURFACE_OPACITY));
            if (hover > 0.01f) {
                drawAsset(graphics, "tidal/ui/polyglass_module_card_hover", getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                Math.round(hover * 160)));
            }
            if (isFocused()) {
                drawAsset(graphics, "borders/focus-ring-r8", getX() - 2, getY() - 2,
                        getWidth() + 4, getHeight() + 4);
            }

            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int textWidth = Math.max(0, getWidth() - 84);
            int titleY = getY() + 10;
            TidalTextRenderer.draw(graphics, font,
                    fitText(font, getMessage().getString(), textWidth),
                    getX() + 14, titleY, active ? PRIMARY : DISABLED, true);
            TidalTextRenderer.draw(graphics, font, fitText(font, description, textWidth),
                    getX() + 14, titleY + font.lineHeight + 3, SECONDARY);
            int toggleX = getRight() - 14 - 42;
            int toggleY = getY() + (getHeight() - 22) / 2;
            drawToggle(graphics, toggleX, toggleY, 42, 22, progress, hover, active);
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

    static final class ChoiceStrip extends TidalClickableWidget {
        private final String label;
        private final String icon;
        private final List<String> options;
        private final IntSupplier selectedIndex;
        private final IntConsumer onSelect;
        private int pressedIndex = -1;
        private float pressedProgress;
        private int leadingInset = 18;

        ChoiceStrip(int x, int y, int width, int height, String label, List<String> options,
                    IntSupplier selectedIndex, IntConsumer onSelect) {
            this(x, y, width, height, label, null, options, selectedIndex, onSelect);
        }

        ChoiceStrip(int x, int y, int width, int height, String label, String icon,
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
        protected void renderWidget(GuiGraphics graphics, int mouseX,
                                                int mouseY, float delta) {
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            pressedProgress = TidalMotion.approach(pressedProgress, 0.0f, 22.0f);
            if (icon != null) drawIcon(graphics, icon, getX(), getY() + 1, SECONDARY);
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
            roundedRectLocal(graphics, controlX, controlY, controlWidth, controlHeight,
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
                    roundedRectLocal(graphics, innerX, controlY + 2, innerW, innerH,
                            0, withAlpha(0xFFFFFFFF,
                                    Math.round(frameAlpha * 56)), innerRadius);
                } else if (segmentHovered) {
                    roundedRectLocal(graphics, innerX, controlY + 2, innerW, innerH,
                            withAlpha(0xFFFFFFFF, 0),
                            withAlpha(0xFFFFFFFF, Math.round(frameAlpha * 18)), innerRadius);
                }
                if (pressedIndex == i && pressedProgress > 0.01f) {
                    roundedRectLocal(graphics, innerX, controlY + 2, innerW, innerH,
                            withAlpha(0xFFFFFFFF, 0),
                            withAlpha(0xFFFFFFFF, Math.round(frameAlpha
                                    * pressedProgress * 28)), innerRadius);
                }
                if (i > 0 && i != selected && i - 1 != selected && !segmentHovered) {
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
        protected void renderWidget(GuiGraphics graphics, int mouseX,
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
        protected void renderWidget(GuiGraphics graphics, int mouseX,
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
            roundedRectLocal(graphics, valueX, getY(), valueWidth, 18,
                    withAlpha(ACCENT, enabled ? 112 : 64),
                    withAlpha(ACCENT, enabled ? 30 : 14), 9);
            centeredLabel(graphics, font, valueText, valueX + valueWidth / 2,
                    getY() + (18 - font.lineHeight) / 2,
                    enabled ? ACCENT : DISABLED);

            int trackX = getX() + leadingInset + 8;
            int trackY = getY() + getHeight() - 11;
            int trackWidth = Math.max(1, getWidth() - leadingInset - 16);
            float progress = (current - minimum) / (float) Math.max(1, maximum - minimum);
            int knobCenterX = trackX + 7 + Math.round(progress
                    * Math.max(0, trackWidth - 14));
            roundedRectLocal(graphics, trackX, trackY, trackWidth, 6,
                    withAlpha(PRIMARY, enabled ? 28 : 16),
                    enabled ? INTERACTIVE : withAlpha(INTERACTIVE, 128), 3);
            int fillWidth = knobCenterX - trackX;
            if (fillWidth > 0) {
                roundedRectLocal(graphics, trackX, trackY, fillWidth, 6,
                        withAlpha(ACCENT, enabled ? 210 : 90),
                        withAlpha(ACCENT, enabled ? 230 : 100), 3);
            }

            int knobSize = dragging ? 18 : isHoveredOrFocused() ? 16 : 14;
            int knobX = knobCenterX - knobSize / 2;
            int knobY = trackY + 3 - knobSize / 2;
            if (dragging || isHoveredOrFocused()) {
                roundedRectLocal(graphics, knobCenterX - 11, knobY - 3, 22, 22,
                        withAlpha(ACCENT, 40), withAlpha(ACCENT, 18), 11);
            }
            roundedRectLocal(graphics, knobX, knobY, knobSize, knobSize,
                    withAlpha(enabled ? ACCENT : DISABLED, enabled ? 255 : 140),
                    TidalTheme.light ? 0xFFFFFFFF : ELEVATED, knobSize / 2);
            roundedRectLocal(graphics, knobCenterX - 3, trackY, 6, 6,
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
                        + Math.min(Math.max(0, TidalModules.all().indexOf(module)) * 30L, 300L);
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
        protected void renderWidget(GuiGraphics graphics, int mouseX,
                                                int mouseY, float delta) {
            long now = TidalUi.nowMillis();
            float appear = appearance.step(TidalConfig.uiAnimations
                    && now < appearanceDelayUntil ? 0.0f : 1.0f, 190.0f, 0.92f);
            float previousAlpha = frameAlpha;
            setFrameAlpha(previousAlpha * appear);
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(0.0f, Math.round((1.0f - appear) * 5.0f));
            hover = TidalMotion.approach(hover, isHoveredOrFocused() ? 1.0f : 0.0f, 14.0f);
            selectedProgress = TidalMotion.approach(selectedProgress,
                    module == TidalScreen.selectedModule() ? 1.0f : 0.0f, 11.0f);
            switchProgress = TidalMotion.approach(switchProgress,
                    module.enabled ? 1.0f : 0.0f, 16.0f);
            clickProgress = TidalMotion.approach(clickProgress, 0.0f, 22.0f);

            drawAsset(graphics, "tidal/ui/polyglass_module_card", getX(), getY(),
                    getWidth(), getHeight(),
                    withAlpha(0xFFFFFFFF, TidalTheme.Glass.SURFACE_OPACITY));
            if (hover > 0.01f && module.implemented) {
                drawAsset(graphics, "tidal/ui/polyglass_module_card_hover", getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                Math.round(hover * 255)));
            }
            if (selectedProgress > 0.01f) {
                drawAsset(graphics, "tidal/ui/polyglass_module_card_hover", getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                Math.round(selectedProgress * 255)));
                drawAsset(graphics, "borders/selected-outline-r8", getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                Math.round(selectedProgress * 255)));
            }
            if (clickProgress > 0.01f && isHoveredOrFocused()) {
                drawAsset(graphics, "tidal/ui/polyglass_module_card_hover", getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                Math.round(clickProgress * 255)));
            }
            if (isFocused()) {
                drawAsset(graphics, "borders/focus-ring-r8", getX() - 2, getY() - 2,
                        getWidth() + 4, getHeight() + 4);
            }

            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int iconInset = 30;
            int nameColor = PRIMARY;
            int textX = getX() + CARD_CONTENT_INSET + iconInset;
            int textRight = getRight() - 76;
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
            int contentHeight = font.lineHeight * 2 + 4;
            int titleY = getY() + (getHeight() - contentHeight) / 2;
            TidalTextRenderer.draw(graphics, font, cachedFittedName,
                    textX, titleY, nameColor, true);
            TidalTextRenderer.draw(graphics, font, cachedFittedDescription,
                    textX, titleY + font.lineHeight + 4,
                    SECONDARY);
            if (module.serverRestricted) {
                TidalUi.label(graphics, font, "Server Safe Mode restricted",
                        textX, titleY + font.lineHeight * 2 + 5, TidalTheme.WARNING);
            }
            drawAsset(graphics, moduleIconPath(module),
                    getX() + CARD_CONTENT_INSET,
                    getY() + (getHeight() - 16) / 2, 16, 16,
                    module.enabled ? ACCENT : PRIMARY);

            if (module.implemented) {
                int settingsX = getRight() - 63;
                int settingsY = getY() + (getHeight() - 24) / 2;
                boolean settingsHover = mouseX >= settingsX && mouseX < settingsX + 24
                        && mouseY >= settingsY && mouseY < settingsY + 24;
                if (!module.settings.isEmpty()) {
                    drawAsset(graphics, settingsHover ? "buttons/button-ghost-hover"
                                    : "buttons/button-ghost-normal",
                            settingsX, settingsY, 24, 24,
                            withAlpha(0xFFFFFFFF, settingsHover ? 255 : 150));
                    drawIcon(graphics, "settings", settingsX + 4, settingsY + 4,
                            settingsHover ? PRIMARY : SECONDARY);
                }
                int trackX = getRight() - 31;
                int trackY = getY() + (getHeight() - 13) / 2;
                boolean toggleHover = mouseX >= trackX && mouseX < trackX + 25
                        && mouseY >= trackY && mouseY < trackY + 13;
                drawToggle(graphics, trackX, trackY, 25, 13, switchProgress,
                        toggleHover ? 1.0f : 0.0f, module.implemented);
            }
            pose.popMatrix();
            setFrameAlpha(previousAlpha);
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            if (!module.implemented) return;
            clickProgress = 1.0f;
            boolean settingsPressed = module.implemented
                    && event.x() >= getRight() - 63 && event.x() < getRight() - 39;
            togglePressed = module.implemented && !settingsPressed
                    && event.x() >= getRight() - 38;
            if (togglePressed) toggle.run();
            else if (!module.settings.isEmpty()) select.run();
            else toggle.run();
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
            String authors = entry.authors.isEmpty() ? entry.environment
                    : entry.authors + " · " + entry.environment;
            setTooltip(Tooltip.create(Component.literal(entry.id + " · " + entry.version
                    + "\n" + authors + "\n" + entry.description)));
            updateActions();
        }

        private void updateActions() {
            active = true;
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            if (!active || mouseY < getY() || mouseY >= getBottom()) return false;
            if (mouseX >= getX() && mouseX < getRight()) return true;
            int settingsLeft = getRight() - (entry.canToggle() ? 62 : 32);
            int settingsRight = settingsLeft + 24;
            boolean settings = entry.canOpenSettings() && mouseX >= settingsLeft
                    && mouseX < settingsRight;
            boolean toggle = entry.canToggle() && mouseX >= getRight() - 34
                    && mouseX < getRight() - 6;
            return settings || toggle;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX,
                                                int mouseY, float delta) {
            boolean cardHovered = mouseX >= getX() && mouseX < getRight()
                    && mouseY >= getY() && mouseY < getBottom();
            hover = TidalMotion.approach(hover, cardHovered ? 1.0f : 0.0f, 14.0f);
            switchProgress = TidalMotion.approach(switchProgress,
                    (entry.pending ? entry.pendingEnabled : entry.enabled) ? 1.0f : 0.0f,
                    16.0f);
            drawAsset(graphics, "tidal/ui/polyglass_module_card", getX(), getY(),
                    getWidth(), getHeight(),
                    withAlpha(0xFFFFFFFF, TidalTheme.Glass.SURFACE_OPACITY));
            if (hover > 0.01f) {
                drawAsset(graphics, "tidal/ui/polyglass_module_card_hover", getX(), getY(),
                        getWidth(), getHeight(), withAlpha(0xFFFFFFFF,
                                Math.round(hover * 160)));
            }

            int iconX = getX() + CARD_CONTENT_INSET;
            int iconY = getY() + (getHeight() - 32) / 2;
            drawAsset(graphics, "tidal/ui/polyglass_module_card", iconX, iconY, 32, 32);
            if (entry.icon != null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, entry.icon, iconX + 2, iconY + 2,
                        0, 0, 28, 28, 32, 32, 32, 32);
            } else {
                Font font = net.minecraft.client.Minecraft.getInstance().font;
                String initial = entry.name.isBlank() ? "?" : entry.name.substring(0, 1)
                        .toUpperCase(Locale.ROOT);
                centeredLabel(graphics, font, initial, iconX + 16,
                        iconY + (32 - font.lineHeight) / 2, SECONDARY);
            }

            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int rightInset = entry.canToggle() ? 40 : 8;
            if (entry.canOpenSettings()) rightInset += 30;
            int textX = iconX + 40;
            int textWidth = Math.max(0, getRight() - rightInset - textX);
            int titleY = getY() + 5;
            int lineHeight = font.lineHeight + 1;
            strongLabel(graphics, font, fitText(font, entry.name, textWidth),
                    textX, titleY, PRIMARY);
            label(graphics, font, fitText(font, entry.id + " · " + entry.version, textWidth),
                    textX, titleY + lineHeight, SECONDARY);

            int authorsY = titleY + lineHeight * 2;
            String authors = entry.authors.isEmpty() ? entry.environment
                    : entry.authors + " · " + entry.environment;
            List<String> authorLines = wrapText(font, authors, Math.max(1, textWidth));
            int authorLineCount = Math.min(2, authorLines.size());
            for (int i = 0; i < authorLineCount; i++) {
                String line = authorLines.get(i);
                if (i == 1 && authorLines.size() > 2) {
                    line = fitText(font, line + "…", textWidth);
                }
                label(graphics, font, line, textX,
                        authorsY + i * lineHeight, MUTED);
            }

            int descriptionY = authorsY + authorLineCount * lineHeight;
            List<String> descriptionLines = wrapText(font, entry.description,
                    Math.max(1, textWidth));
            int descriptionLineCount = Math.min(2, descriptionLines.size());
            for (int i = 0; i < descriptionLineCount; i++) {
                String line = descriptionLines.get(i);
                if (i == 1 && descriptionLines.size() > 2) {
                    line = fitText(font, line + "…", textWidth);
                }
                label(graphics, font, line, textX,
                        descriptionY + i * lineHeight, SECONDARY);
            }

            String status = entry.status() + " · Loaded";
            int statusColor = entry.pending ? WARNING
                    : entry.failure != null || entry.settingsFailure != null ? ERROR
                    : entry.toggle == null ? WARNING
                    : entry.enabled ? SUCCESS : SECONDARY;
            label(graphics, font, fitText(font, status, textWidth),
                    textX, descriptionY + descriptionLineCount * lineHeight, statusColor);

            int actionY = getY() + (getHeight() - 24) / 2;
            if (entry.canOpenSettings()) {
                int settingsX = getRight() - (entry.canToggle() ? 62 : 32);
                boolean settingsHover = mouseX >= settingsX && mouseX < settingsX + 24
                        && mouseY >= actionY && mouseY < actionY + 24;
                drawAsset(graphics, settingsHover ? "buttons/button-ghost-hover"
                                : "buttons/button-ghost-normal",
                        settingsX, actionY, 24, 24);
                drawIcon(graphics, "settings", settingsX + 4, actionY + 4,
                        settingsHover ? PRIMARY : SECONDARY);
            }
            if (entry.canToggle()) {
                int trackX = getRight() - 32;
                int trackY = getY() + (getHeight() - 13) / 2;
                boolean toggleHover = mouseX >= trackX && mouseX < trackX + 25
                        && mouseY >= trackY && mouseY < trackY + 13;
                drawToggle(graphics, trackX, trackY, 25, 13, switchProgress,
                        toggleHover ? 1.0f : 0.0f, true);
            }
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            if (entry.canOpenSettings() && event.x() >= getRight()
                    - (entry.canToggle() ? 62 : 32)
                    && event.x() < getRight() - (entry.canToggle() ? 38 : 8)) {
                openSettings.accept(entry);
            } else if (entry.canToggle() && event.x() >= getRight() - 34) {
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
