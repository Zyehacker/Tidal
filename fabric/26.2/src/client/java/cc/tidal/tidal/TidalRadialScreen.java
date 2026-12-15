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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2fStack;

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
    private static final long HOLD_THRESHOLD_NANOS = 200_000_000L;
    private static final int DEAD_ZONE = 40;

    private final Screen returnScreen;
    private final long pressedAtNanos = System.nanoTime();
    private final TidalMotion.Spring ringScale = new TidalMotion.Spring(0.85f);
    private final TidalMotion.Spring[] podScale = {
            new TidalMotion.Spring(1.0f), new TidalMotion.Spring(1.0f),
            new TidalMotion.Spring(1.0f)};
    private int hoveredSector = -1;
    private int centerX;
    private int centerY;
    private int ringRadius;

    TidalRadialScreen(Screen returnScreen) {
        super(Component.literal("Tidal Radial"));
        this.returnScreen = returnScreen;
    }

    @Override
    protected void init() {
        centerX = width / 2;
        centerY = height / 2;
        ringRadius = Math.max(96, Math.min(150, Math.min(width, height) / 3));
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
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(centerX, centerY);
        pose.scale(scale, scale);
        pose.translate(-centerX, -centerY);

        graphics.fill(0, 0, width, height, 0x33000000);
        drawRing(graphics);

        net.minecraft.client.gui.Font font =
                net.minecraft.client.Minecraft.getInstance().font;
        for (int i = 0; i < SECTIONS.length; i++) {
            double radians = Math.toRadians(CENTERS[i]);
            int podCenterX = centerX + (int) Math.round(Math.cos(radians) * ringRadius);
            int podCenterY = centerY + (int) Math.round(Math.sin(radians) * ringRadius);
            float target = hoveredSector == i ? 1.06f : 1.0f;
            float pod = podScale[i].step(target, 380.0f, 0.7f);
            int size = Math.round(88 * pod);
            int x = podCenterX - size / 2;
            int y = podCenterY - size / 2;
            boolean hovered = hoveredSector == i;
            TidalUi.roundedPanel(graphics, x, y, size, size,
                    hovered ? 0xFF1C2230 : 0xFF12151C, 16);
            TidalUi.outline(graphics, x, y, size, size,
                    hovered ? 0xFF8A93A3 : 0xFF2C313B, 16);
            int iconLift = hovered ? -2 : 0;
            TidalUi.drawAsset(graphics, ICONS[i], x + (size - 24) / 2,
                    y + 17 + iconLift, 24, 24,
                    hovered ? TidalUi.PRIMARY : TidalUi.SECONDARY);
            String label = LABELS[i];
            TidalUi.label(graphics, font, label,
                    x + (size - font.width(label)) / 2, y + size - 26,
                    hovered ? TidalUi.PRIMARY : TidalUi.SECONDARY);
        }

        TidalUi.roundedPanel(graphics, centerX - 28, centerY - 28, 56, 56,
                0xFF10131A, 28);
        TidalUi.outline(graphics, centerX - 28, centerY - 28, 56, 56, 0xFF343B48, 28);
        TidalUi.strongLabel(graphics, font, "TIDAL", centerX - 20, centerY - 4,
                TidalUi.PRIMARY);
        pose.popMatrix();
    }

    private void drawRing(GuiGraphicsExtractor graphics) {
        int outer = ringRadius + 46;
        int inner = Math.max(DEAD_ZONE, ringRadius - 46);
        for (int dy = -outer; dy <= outer; dy++) {
            int outerSpan = (int) Math.sqrt((double) outer * outer - (double) dy * dy);
            int y = centerY + dy;
            if (y < 0 || y >= height) continue;
            if (Math.abs(dy) < inner) {
                int innerSpan = (int) Math.sqrt((double) inner * inner - (double) dy * dy);
                graphics.fill(centerX - outerSpan, y, centerX - innerSpan, y + 1, 0x221E2430);
                graphics.fill(centerX + innerSpan, y, centerX + outerSpan, y + 1, 0x221E2430);
            } else {
                graphics.fill(centerX - outerSpan, y, centerX + outerSpan, y + 1, 0x221E2430);
            }
        }
    }

    private int sectorAt(double mouseX, double mouseY) {
        double dx = mouseX - centerX;
        double dy = mouseY - centerY;
        double distance = Math.sqrt(dx * dx + dy * dy);
        if (distance < DEAD_ZONE || distance > ringRadius + 52) return -1;
        float angle = (float) ((Math.toDegrees(Math.atan2(dy, dx)) + 360.0) % 360.0);
        for (int i = 0; i < CENTERS.length; i++) {
            float delta = Math.abs(angle - CENTERS[i]);
            if (Math.min(delta, 360.0f - delta) <= 60.0f) return i;
        }
        return -1;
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
        if (event.key() == InputConstants.KEY_ESCAPE) {
            cancel();
            return true;
        }
        if (event.key() == InputConstants.KEY_RSHIFT) {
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
            } else if (held && hoveredSector < 0) {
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
