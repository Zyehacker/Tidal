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
import net.minecraft.network.chat.Component;

final class TidalRadialScreen extends Screen {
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
    private static final int BASE_COLOR = 0xE614171E;
    private static final int HOVER_COLOR = 0xE62B3340;
    private static final int DIVIDER_COLOR = 0x99101419;
    private static final int HUB_COLOR = 0xE6171B24;
    private static final int HUB_BORDER = 0xFF2E3440;
    private static final int HINT_BAR = 0xD90E1116;
    private static final long HOLD_THRESHOLD_NANOS = 200_000_000L;

    private final Screen returnScreen;
    private final long pressedAtNanos = System.nanoTime();
    private final TidalMotion.Spring ringScale = new TidalMotion.Spring(0.85f);
    private final TidalMotion.Spring hubScale = new TidalMotion.Spring(0.92f);
    private int hoveredSector = -1;
    private int centerX;
    private int centerY;
    private int ringOuter;
    private int hubRadius;
    private byte[] mask;

    TidalRadialScreen(Screen returnScreen) {
        super(Component.literal("Tidal Radial"));
        this.returnScreen = returnScreen;
    }

    @Override
    protected void init() {
        centerX = width / 2;
        centerY = height / 2;
        ringOuter = Math.max(110, Math.min(190, Math.min(width, height) / 3));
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
        float scale = ringScale.step(1.0f, 260.0f, 0.9f);
        float hub = hubScale.step(1.0f, 380.0f, 0.7f);

        graphics.fill(0, 0, width, height, 0x33000000);
        drawRing(graphics, scale);
        drawHub(graphics, hub);
        drawHintBar(graphics);
    }

    private void drawRing(GuiGraphicsExtractor graphics, float scale) {
        int radius = Math.round(ringOuter * scale);
        int size = ringOuter * 2;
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

        Font font = Minecraft.getInstance().font;
        int midRadius = (radius + hubRadius) / 2;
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
                    iconX - TidalTextRenderer.width(label, TidalTheme.TypeScale.CAPTION) / 2,
                    iconY + 14 + lift,
                    hovered ? TidalUi.PRIMARY : TidalUi.MUTED);
        }
    }

    private void drawHub(GuiGraphicsExtractor graphics, float scale) {
        int radius = Math.round(hubRadius * scale);
        TidalUi.roundedPanel(graphics, centerX - radius, centerY - radius,
                radius * 2, radius * 2, HUB_BORDER, radius);
        TidalUi.roundedPanel(graphics, centerX - radius + 1, centerY - radius + 1,
                radius * 2 - 2, radius * 2 - 2, HUB_COLOR, radius);
        TidalUi.drawAsset(graphics, "tidal/brand/logo", centerX - 14, centerY - 34,
                28, 28, TidalUi.PRIMARY);
        Font font = Minecraft.getInstance().font;
        String title = "Tidal Radial";
        TidalUi.strongLabel(graphics, font, title,
                centerX - font.width(title) / 2, centerY - 2, TidalUi.PRIMARY);
        String hint = hoveredSector >= 0 ? LABELS[hoveredSector] : "Hover a slice";
        TidalUi.captionLabel(graphics, font, hint,
                centerX - font.width(hint) / 2, centerY + 12, TidalUi.ACCENT);
    }

    private void drawHintBar(GuiGraphicsExtractor graphics) {
        Font font = Minecraft.getInstance().font;
        String text = "Left-click Run · Release Shift Select · Esc Close";
        int textWidth = TidalTextRenderer.width(text, TidalTheme.TypeScale.CAPTION);
        int barWidth = textWidth + 24;
        int barHeight = 18;
        int x = centerX - barWidth / 2;
        int y = Math.min(height - 24, centerY + ringOuter + 26);
        TidalUi.roundedPanel(graphics, x, y, barWidth, barHeight, HINT_BAR, barHeight / 2);
        TidalUi.captionLabel(graphics, font, text, x + 12, y + 5, TidalUi.SECONDARY);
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

    private void cancel() {
        TidalSounds.playClose();
        minecraft.gui.setScreen(returnScreen);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE
                || event.key() == InputConstants.KEY_RSHIFT) {
            cancel();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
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
