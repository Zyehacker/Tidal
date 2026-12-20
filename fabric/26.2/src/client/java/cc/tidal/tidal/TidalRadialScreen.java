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

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class TidalRadialScreen extends Screen {
    private static final Identifier BRAND_LOGO = Identifier.fromNamespaceAndPath(
            "tidal", "textures/gui/liquid-glass/tidal/brand/logo.png");
    static final String MODULES = "modules";
    static final String SETTINGS = "settings";
    static final String CLOSET = "closet";

    private static final String[] SECTIONS = {MODULES, SETTINGS, CLOSET};
    private static final String[] LABELS = {"Modules", "Settings", "Closet"};
    private static final String[] ICONS = {
            "icons/ui/nav_modules", "icons/ui/nav_settings", "icons/ui/icon_cosmetics"};
    /** Sector centre angles in degrees; 0 = right, 90 = down. */
    private static final float[] CENTERS = {270.0f, 30.0f, 150.0f};
    private static final float SECTOR_HALF = 60.0f;
    private static final float GAP_DEGREES = 1.4f;
    private static final int BASE_COLOR = 0xE51A1F28;
    private static final int HOVER_COLOR = 0xF02B3847;
    private static final int DIVIDER_COLOR = 0xB01A2029;
    private static final int RING_EDGE = 0x805E6B7B;
    private static final int HUB_COLOR = 0xE6171B24;
    private static final int HUB_BORDER = 0xFF2E3440;
    private static final int HINT_BAR = 0xD90E1116;
    private static final long HOLD_THRESHOLD_NANOS = 200_000_000L;
    private static final long OPEN_TRANSITION_NANOS = 220_000_000L;
    private static final long CLOSE_TRANSITION_NANOS = 150_000_000L;

    private final Screen returnScreen;
    private final long pressedAtNanos = System.nanoTime();
    private int hoveredSector = -1;
    private int centerX;
    private int centerY;
    private int ringOuter;
    private int hubRadius;
    private byte[] mask;
    private long closingAtNanos;

    TidalRadialScreen(Screen returnScreen) {
        super(Component.literal("Tidal Radial"));
        this.returnScreen = returnScreen;
    }

    @Override
    protected void init() {
        centerX = width / 2;
        centerY = height / 2;
        ringOuter = Math.max(44, Math.min(190, Math.min(width, height) / 3));
        hubRadius = Math.round(ringOuter * 0.56f);
        rebuildMask();
    }

    /** Sector index per pixel of the ring bounding box; -1 outside, -2 divider gap. */
    private void rebuildMask() {
        int size = ringOuter * 2;
        mask = new byte[size * size];
        for (int dy = -ringOuter; dy < ringOuter; dy++) {
            int row = (dy + ringOuter) * size;
            for (int dx = -ringOuter; dx < ringOuter; dx++) {
                double distance = Math.sqrt((double) dx * dx + (double) dy * dy);
                int index = row + dx + ringOuter;
                if (distance < hubRadius || distance >= ringOuter) {
                    mask[index] = -1;
                    continue;
                }
                float angle = (float) ((Math.toDegrees(Math.atan2(dy, dx)) + 360.0) % 360.0);
                byte sector = -2;
                for (int i = 0; i < CENTERS.length; i++) {
                    float delta = Math.abs(angle - CENTERS[i]);
                    delta = Math.min(delta, 360.0f - delta);
                    if (delta <= SECTOR_HALF - GAP_DEGREES) {
                        sector = (byte) i;
                        break;
                    }
                }
                mask[index] = sector;
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        TidalMotion.beginFrame();
        int sector = sectorAt(mouseX, mouseY);
        if (sector != hoveredSector) {
            hoveredSector = sector;
            if (sector >= 0) TidalSounds.playHover();
        }
        long now = System.nanoTime();
        float progress = closingAtNanos == 0
                ? Math.min(1.0f, (now - pressedAtNanos) / (float) OPEN_TRANSITION_NANOS)
                : 1.0f - Math.min(1.0f,
                        (now - closingAtNanos) / (float) CLOSE_TRANSITION_NANOS);
        float eased = progress * progress * (3.0f - 2.0f * progress);
        float scale = 0.76f + eased * 0.24f;

        if (!GlassRenderer.requestBackdropDim(0.20f * eased)) {
            graphics.fill(0, 0, width, height, Math.round(0x33 * eased) << 24);
        }
        drawRing(graphics, scale);
        drawHub(graphics, scale);
        drawHintBar(graphics);
    }

    @Override
    public void tick() {
        if (closingAtNanos != 0
                && System.nanoTime() - closingAtNanos >= CLOSE_TRANSITION_NANOS) {
            minecraft.gui.setScreen(returnScreen);
        }
    }

    private void drawRing(GuiGraphicsExtractor graphics, float scale) {
        if (GlassRenderer.nativeMaterialsAvailable()) {
            float inner = hubRadius * scale + 3.0f;
            float outer = ringOuter * scale;
            float halfDeg = SECTOR_HALF - GAP_DEGREES;
            for (int i = 0; i < CENTERS.length; i++) {
                boolean hovered = i == hoveredSector;
                int tint = hovered ? 0xFF34455E : 0xFF1A1E2A;
                float tintAlpha = hovered ? 0.56f : 0.44f;
                GlassRenderer.radialSector(centerX, centerY, inner, outer,
                        CENTERS[i], halfDeg, tint, tintAlpha, hovered ? 1.0f : 0.0f,
                        hovered ? 0.92f : 0.68f, scale, 0.90f, hovered ? 2.4f : 1.7f);
            }
        } else {
            int size = ringOuter * 2;
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(centerX, centerY);
            pose.scale(scale, scale);
            pose.translate(-centerX, -centerY);
            for (int dy = 0; dy < size; dy++) {
                int rowBase = dy * size;
                int y = centerY - ringOuter + dy;
                int dx = 0;
                while (dx < size) {
                    byte sector = mask[rowBase + dx];
                    if (sector == -1) {
                        dx++;
                        continue;
                    }
                    int start = dx;
                    while (dx < size && mask[rowBase + dx] == sector) dx++;
                    int x0 = centerX - ringOuter + start;
                    int x1 = centerX - ringOuter + dx;
                    if (sector == -2) {
                        graphics.fill(x0, y, x1, y + 1, DIVIDER_COLOR);
                    } else {
                        graphics.fill(x0, y, x1, y + 1,
                                sector == hoveredSector ? HOVER_COLOR : BASE_COLOR);
                    }
                }
            }
            pose.popMatrix();
            drawCircle(graphics, centerX, centerY, Math.round(ringOuter * scale), RING_EDGE);
            drawCircle(graphics, centerX, centerY, Math.round(hubRadius * scale), DIVIDER_COLOR);
        }

        Font font = Minecraft.getInstance().font;
        int midRadius = Math.round((ringOuter + hubRadius) * 0.5f * scale);
        for (int i = 0; i < SECTIONS.length; i++) {
            double radians = Math.toRadians(CENTERS[i]);
            int iconX = centerX + (int) Math.round(Math.cos(radians) * midRadius);
            int iconY = centerY + (int) Math.round(Math.sin(radians) * midRadius);
            boolean hovered = hoveredSector == i;
            int iconSize = hovered ? 26 : 24;
            int lift = hovered ? -2 : 0;
            TidalUi.drawAsset(graphics, ICONS[i], iconX - iconSize / 2,
                    iconY - iconSize / 2 - 6 + lift, iconSize, iconSize,
                    hovered ? TidalUi.PRIMARY : TidalUi.SECONDARY);
            String label = LABELS[i];
            TidalUi.captionLabel(graphics, font, label,
                    Math.round(iconX - TidalTextRenderer.exactWidth(
                            label, TidalTheme.TypeScale.CAPTION) * 0.5f),
                    iconY + 14 + lift,
                    hovered ? TidalUi.PRIMARY : TidalUi.MUTED);
        }
    }

    private static void drawCircle(GuiGraphicsExtractor graphics, int cx, int cy, int radius, int color) {
        int x = radius;
        int y = 0;
        int error = 1 - radius;
        while (x >= y) {
            graphics.fill(cx - x, cy + y, cx - x + 1, cy + y + 1, color);
            graphics.fill(cx + x, cy + y, cx + x + 1, cy + y + 1, color);
            graphics.fill(cx - x, cy - y, cx - x + 1, cy - y + 1, color);
            graphics.fill(cx + x, cy - y, cx + x + 1, cy - y + 1, color);
            graphics.fill(cx - y, cy + x, cx - y + 1, cy + x + 1, color);
            graphics.fill(cx + y, cy + x, cx + y + 1, cy + x + 1, color);
            graphics.fill(cx - y, cy - x, cx - y + 1, cy - x + 1, color);
            graphics.fill(cx + y, cy - x, cx + y + 1, cy - x + 1, color);
            y++;
            if (error < 0) error += 2 * y + 1;
            else { x--; error += 2 * (y - x) + 1; }
        }
    }

    private void drawHub(GuiGraphicsExtractor graphics, float scale) {
        int radius = Math.round(hubRadius * scale);
        if (!TidalUi.hudGlass(graphics, centerX - radius, centerY - radius,
                radius * 2, radius * 2, radius, scale, scale)) {
            TidalUi.roundedPanel(graphics, centerX - radius, centerY - radius,
                    radius * 2, radius * 2, HUB_BORDER, radius);
            TidalUi.roundedPanel(graphics, centerX - radius + 1, centerY - radius + 1,
                    radius * 2 - 2, radius * 2 - 2, HUB_COLOR, radius);
        }
        int logoSize = Math.max(18, Math.round(30 * scale));
        int logoY = centerY - Math.round(36 * scale);
        graphics.blit(RenderPipelines.GUI_TEXTURED, BRAND_LOGO,
                centerX - logoSize / 2, logoY, 0, 0,
                logoSize, logoSize, 1920, 1920, 1920, 1920,
                TidalUi.withAlpha(0xFFFFFFFF, Math.round(Math.max(0.0f, Math.min(1.0f, scale)) * 255)));
        Font font = Minecraft.getInstance().font;
        String title = "Tidal Radial";
        float titleScale = TidalTheme.TypeScale.SECTION;
        float titleWidth = TidalTextRenderer.exactWidth(title, titleScale);
        TidalTextRenderer.draw(graphics, font, title,
                centerX - titleWidth * 0.5f,
                centerY - Math.round(1 * scale), TidalUi.PRIMARY, true, titleScale);
        String hint = hoveredSector >= 0 ? LABELS[hoveredSector] : "Hover a slice";
        TidalUi.centeredLabel(graphics, font, hint,
                centerX, centerY + Math.round(16 * scale), TidalUi.ACCENT);
    }

    private void drawHintBar(GuiGraphicsExtractor graphics) {
        Font font = Minecraft.getInstance().font;
        String text = "Left-click Run · Release Shift Select · Esc Close";
        int textWidth = TidalTextRenderer.width(text, TidalTheme.TypeScale.CAPTION);
        int barWidth = textWidth + 24;
        int barHeight = 18;
        int x = centerX - barWidth / 2;
        int y = Math.min(height - 24, centerY + ringOuter + 26);
        if (!TidalUi.hudGlass(graphics, x, y, barWidth, barHeight, barHeight / 2, 1.0f, 1.0f)) {
            TidalUi.roundedPanel(graphics, x, y, barWidth, barHeight, HINT_BAR, barHeight / 2);
        }
        TidalUi.centeredLabel(graphics, font, text, centerX,
                y + Math.max(0, (barHeight - font.lineHeight) / 2), TidalUi.SECONDARY);
    }

    private int sectorAt(double mouseX, double mouseY) {
        if (mask == null) return -1;
        int dx = (int) Math.round(mouseX) - centerX + ringOuter;
        int dy = (int) Math.round(mouseY) - centerY + ringOuter;
        if (dx < 0 || dy < 0 || dx >= ringOuter * 2 || dy >= ringOuter * 2) return -1;
        byte sector = mask[dy * ringOuter * 2 + dx];
        return sector >= 0 ? sector : -1;
    }

    private void select(int sector) {
        TidalSounds.playClick("TidalRadial/" + LABELS[sector]);
        minecraft.gui.setScreen(TidalScreen.sectionScreen(SECTIONS[sector], returnScreen));
    }

    void cancelFromToggle() {
        cancel();
    }

    private void cancel() {
        if (closingAtNanos != 0) return;
        closingAtNanos = System.nanoTime();
        TidalSounds.playClose();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (closingAtNanos != 0) return true;
        if (event.key() == InputConstants.KEY_ESCAPE
                || event.key() == InputConstants.KEY_RSHIFT) {
            cancel();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (closingAtNanos != 0) return true;
        if (event.key() == InputConstants.KEY_RSHIFT) {
            boolean held = System.nanoTime() - pressedAtNanos >= HOLD_THRESHOLD_NANOS;
            if (held && hoveredSector >= 0) {
                select(hoveredSector);
            } else if (held) {
                cancel();
            }
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int sector = sectorAt(event.x(), event.y());
        if (sector >= 0) {
            select(sector);
        } else {
            cancel();
        }
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
