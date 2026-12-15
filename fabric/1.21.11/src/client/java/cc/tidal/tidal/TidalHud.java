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

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.List;

public final class TidalHud {
    private static final List<TidalModule> MODULES = TidalModules.all();
    private static final String[] CACHED_VALUES = new String[MODULES.size()];
    private static final String[] CURRENT_VALUES = new String[MODULES.size()];
    private static final int[] CACHED_WIDTHS = new int[MODULES.size()];
    private static final int[] CACHED_NAME_WIDTHS = new int[MODULES.size()];
    private static final int[] CACHED_VALUE_WIDTHS = new int[MODULES.size()];
    private static final int HORIZONTAL_PADDING = 8;
    private static final int LABEL_GAP = 6;
    private static final int PANEL_HEIGHT = 22;
    private static final int SCREEN_MARGIN = 12;
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final String[] ARMOR_SLOT_NAMES = {
            "Helmet", "Chestplate", "Leggings", "Boots"
    };
    private static final int KEYSTROKES_WIDTH = 80;
    private static final int KEYSTROKES_HEIGHT = 124;
    private static final int[] SEEN_SURFACE_GROUPS = new int[MODULES.size()];
    private static final String[] LAST_VALUES = new String[MODULES.size()];
    private static final TidalMotion.Spring[] MODULE_TRANSITIONS = createTransitions();
    private static final boolean[] MODULE_VISIBLE = new boolean[MODULES.size()];
    private static final long[] MODULE_TRANSITION_STARTED = new long[MODULES.size()];
    private static final float[] MODULE_PROGRESS = new float[MODULES.size()];
    private static TidalModule previousPreview;
    private static Object previousPlayer;
    private static boolean forceFrameRefresh = true;
    private TidalHud() {}

    public static void render(GuiGraphics graphics) {
        Minecraft client = Minecraft.getInstance();
        if (!TidalConfig.hudEnabled || client.player == null || client.options.hideGui) return;
        if (client.screen instanceof TidalHudEditorScreen
                || client.screen instanceof TidalScreen) return;
        TidalMotion.beginFrame();
        TidalData.recordFrame();
        int width = client.getWindow().getGuiScaledWidth();
        int height = client.getWindow().getGuiScaledHeight();
        updateFrameValues(null, client);
        updateModuleTransitions(client);
        drawMergedSurfaces(graphics, client, width, height, null, CURRENT_VALUES);
        for (int i = 0; i < MODULES.size(); i++) {
            TidalModule module = MODULES.get(i);
            if (!module.implemented || module.blockedByServerSafeMode()
                    || module.group != TidalModule.Group.HUD) {
                continue;
            }
            float progress = MODULE_PROGRESS[i];
            if (progress < 0.01f) continue;
            float previousAlpha = TidalUi.frameAlpha();
            TidalUi.setFrameAlpha(previousAlpha * progress);
            graphics.pose().pushMatrix();
            graphics.pose().translate(0.0f, Math.round((1.0f - progress) * 5.0f));
            if (module.id.equals("now_playing")) {
                TidalNowPlayingHud.render(graphics, client, module, !module.enabled);
                graphics.pose().popMatrix();
                TidalUi.setFrameAlpha(previousAlpha);
                continue;
            }
            if (module.id.equals("lyrics")) {
                TidalLyricsHud.render(graphics, client, module, !module.enabled);
                graphics.pose().popMatrix();
                TidalUi.setFrameAlpha(previousAlpha);
                continue;
            }
            String value = CURRENT_VALUES[i].isEmpty() ? LAST_VALUES[i] : CURRENT_VALUES[i];
            if (value.isEmpty() && !module.id.equals("keystrokes")) {
                graphics.pose().popMatrix();
                TidalUi.setFrameAlpha(previousAlpha);
                continue;
            }
            renderModule(graphics, client, module, value, i, width, height,
                    module.surfaceGroupId == 0);
            graphics.pose().popMatrix();
            TidalUi.setFrameAlpha(previousAlpha);
        }
    }

    private static TidalMotion.Spring[] createTransitions() {
        TidalMotion.Spring[] transitions = new TidalMotion.Spring[MODULES.size()];
        Arrays.fill(LAST_VALUES, "");
        for (int i = 0; i < transitions.length; i++) {
            transitions[i] = new TidalMotion.Spring(0.0f);
        }
        return transitions;
    }

    private static void updateModuleTransitions(Minecraft client) {
        long now = System.currentTimeMillis();
        if (client.player != previousPlayer) {
            previousPlayer = client.player;
            Arrays.fill(CURRENT_VALUES, "");
            Arrays.fill(MODULE_VISIBLE, false);
            Arrays.fill(MODULE_TRANSITION_STARTED, now);
            Arrays.fill(MODULE_PROGRESS, 0.0f);
            Arrays.fill(LAST_VALUES, "");
            forceFrameRefresh = true;
            for (int i = 0; i < MODULES.size(); i++) {
                MODULE_TRANSITIONS[i] = new TidalMotion.Spring(0.0f);
            }
        }

        for (int i = 0; i < MODULES.size(); i++) {
            TidalModule module = MODULES.get(i);
            if (!CURRENT_VALUES[i].isEmpty()) LAST_VALUES[i] = CURRENT_VALUES[i];
            boolean eligible = module.enabled && module.implemented
                    && !module.blockedByServerSafeMode()
                    && module.group == TidalModule.Group.HUD;
            boolean hasContent = module.id.equals("keystrokes")
                    || module.id.equals("now_playing")
                    && TidalNowPlayingHud.currentTrack().isVisibleAt(now)
                    || module.id.equals("lyrics") && TidalLyricsHud.hasRenderableLine(now)
                    || !CURRENT_VALUES[i].isEmpty();
            boolean visible = eligible && hasContent;
            if (visible != MODULE_VISIBLE[i]) {
                MODULE_VISIBLE[i] = visible;
                MODULE_TRANSITION_STARTED[i] = now;
            }
            long stagger = Math.min(i * 30L, 300L);
            boolean delayElapsed = !visible || !TidalConfig.uiAnimations
                    || now - MODULE_TRANSITION_STARTED[i] >= stagger;
            MODULE_PROGRESS[i] = MODULE_TRANSITIONS[i].step(
                    visible && delayElapsed ? 1.0f : 0.0f, 190.0f, 0.92f);
        }
    }

    static void renderEditorPreview(GuiGraphics graphics, TidalModule module) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.options.hideGui) return;
        int width = client.getWindow().getGuiScaledWidth();
        int height = client.getWindow().getGuiScaledHeight();
        updateFrameValues(module, client);
        drawMergedSurfaces(graphics, client, width, height, module, CURRENT_VALUES);
        for (int i = 0; i < MODULES.size(); i++) {
            TidalModule enabledModule = MODULES.get(i);
            if (!enabledModule.enabled || !enabledModule.implemented
                    || enabledModule.blockedByServerSafeMode()
                    || enabledModule.group != TidalModule.Group.HUD || enabledModule == module) {
                continue;
            }
            if (enabledModule.id.equals("now_playing")) {
                TidalNowPlayingHud.render(graphics, client, enabledModule, false);
                continue;
            }
            if (enabledModule.id.equals("lyrics")) {
                TidalLyricsHud.render(graphics, client, enabledModule, false);
                continue;
            }
            String value = CURRENT_VALUES[i];
            if (!value.isEmpty()) renderModule(graphics, client, enabledModule, value, i,
                    width, height, enabledModule.surfaceGroupId == 0);
        }
        int index = MODULES.indexOf(module);
        if (index < 0 || !module.implemented || module.blockedByServerSafeMode()
                || module.group != TidalModule.Group.HUD) return;
        if (module.id.equals("now_playing")) {
            TidalNowPlayingHud.render(graphics, client, module, true);
            return;
        }
        if (module.id.equals("lyrics")) {
            TidalLyricsHud.render(graphics, client, module, true);
            return;
        }
        String value = CURRENT_VALUES[index];
        renderModule(graphics, client, module, value, index,
                width, height, module.surfaceGroupId == 0);
    }

    private static void updateFrameValues(TidalModule preview, Minecraft client) {
        boolean refresh = forceFrameRefresh || preview != null || preview != previousPreview
                || TidalPerformanceEngine.shouldRefreshHudValues();
        previousPreview = preview;
        if (!refresh) return;
        forceFrameRefresh = false;
        Arrays.fill(CURRENT_VALUES, "");
        for (int i = 0; i < MODULES.size(); i++) {
            TidalModule module = MODULES.get(i);
            if (!module.implemented || module.group != TidalModule.Group.HUD
                    || !module.enabled && module != preview
                    || module.blockedByServerSafeMode()) continue;
            String value = module.id.equals("armor_durability_warning")
                    ? armorWarningValue(client, module.intensity) : TidalData.value(module.id);
            CURRENT_VALUES[i] = value;
            if (!value.isEmpty() && !module.id.equals("keystrokes")) {
                measure(client, module, value, i);
            }
        }
    }

    private static void renderModule(GuiGraphics graphics, Minecraft client,
                                     TidalModule module, String value, int index,
                                     int viewportWidth, int viewportHeight,
                                     boolean drawSurface) {
        if (module.id.equals("keystrokes")) {
            renderKeystrokes(graphics, client, module, viewportWidth, viewportHeight,
                    drawSurface);
            return;
        }
        measure(client, module, value, index);
        int rawWidth = CACHED_WIDTHS[index];
        int rawHeight = PANEL_HEIGHT;
        int scaledWidth = (int) Math.ceil(rawWidth * module.scale);
        int scaledHeight = height(module);
        int x = x(module, viewportWidth);
        int y = y(module, viewportHeight);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(module.scale, module.scale);
        if (drawSurface) drawBackground(graphics, module, rawWidth, rawHeight);
        int textY = (rawHeight - client.font.lineHeight) / 2;
        TidalUi.strongLabel(graphics, client.font, module.name, HORIZONTAL_PADDING,
                textY, module.textColor);
        int valueColor = module.id.equals("armor_durability_warning")
                ? TidalTheme.WARNING : module.textColor == TidalTheme.PRIMARY
                ? TidalTheme.SECONDARY : module.textColor;
        TidalUi.label(graphics, client.font, value,
                HORIZONTAL_PADDING + CACHED_NAME_WIDTHS[index] + LABEL_GAP,
                textY, valueColor);
        pose.popMatrix();
    }

    private static void renderKeystrokes(GuiGraphics graphics, Minecraft client,
                                         TidalModule module, int viewportWidth,
                                         int viewportHeight, boolean drawSurface) {
        int x = x(module, viewportWidth);
        int y = y(module, viewportHeight);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(module.scale, module.scale);
        drawKey(graphics, client, module, "W", 28, 0, 24, 24, TidalData.KEY_W);
        drawKey(graphics, client, module, "A", 0, 28, 24, 24, TidalData.KEY_A);
        drawKey(graphics, client, module, "S", 28, 28, 24, 24, TidalData.KEY_S);
        drawKey(graphics, client, module, "D", 56, 28, 24, 24, TidalData.KEY_D);
        drawKey(graphics, client, module, "SNK", 0, 56, 38, 18, TidalData.KEY_SNEAK);
        drawKey(graphics, client, module, "SPR", 42, 56, 38, 18, TidalData.KEY_SPRINT);
        drawMouseKey(graphics, client, module, "LMB", 0, 78, 38, 26, 0);
        drawMouseKey(graphics, client, module, "RMB", 42, 78, 38, 26, 1);
        drawKey(graphics, client, module, "SPACE", 0, 108, 80, 16, TidalData.KEY_SPACE);
        pose.popMatrix();
    }

    private static void drawKey(GuiGraphics graphics, Minecraft client,
                                TidalModule module, String label, int x, int y,
                                int width, int height, int key) {
        boolean pressed = TidalData.inputDown(key);
        int color = TidalUi.withOpacity(pressed ? module.accentColor : module.backgroundColor,
                module.backgroundOpacity / 100.0f);
        drawTileBackground(graphics, module, x, y, width, height, color,
                cornerRadius(module, width, height));
        TidalUi.centeredLabel(graphics, client.font, label, x + width / 2,
                y + (height - client.font.lineHeight) / 2,
                pressed ? TidalTheme.PRIMARY : module.textColor);
    }

    private static void drawMouseKey(GuiGraphics graphics, Minecraft client,
                                     TidalModule module, String label, int x, int y,
                                     int width, int height, int button) {
        int key = button == 0 ? TidalData.KEY_LMB : TidalData.KEY_RMB;
        boolean pressed = TidalData.inputDown(key);
        int color = TidalUi.withOpacity(pressed ? module.accentColor : module.backgroundColor,
                module.backgroundOpacity / 100.0f);
        drawTileBackground(graphics, module, x, y, width, height, color,
                cornerRadius(module, width, height));
        int textColor = pressed ? TidalTheme.PRIMARY : module.textColor;
        TidalUi.centeredLabel(graphics, client.font, label, x + width / 2, y + 2, textColor);
        TidalUi.centeredLabel(graphics, client.font,
                TidalData.clicksPerSecond(button) + " CPS",
                x + width / 2, y + 13, textColor);
    }

    private static void drawMergedSurfaces(GuiGraphics graphics, Minecraft client,
                                           int viewportWidth, int viewportHeight,
                                           TidalModule preview, String[] values) {
        int seenCount = 0;
        for (int i = 0; i < MODULES.size(); i++) {
            TidalModule first = MODULES.get(i);
            int groupId = first.surfaceGroupId;
            if (groupId == 0 || !isSurfaceVisible(first, i, preview)) continue;
            boolean alreadyDrawn = false;
            for (int seen = 0; seen < seenCount; seen++) {
                if (SEEN_SURFACE_GROUPS[seen] == groupId) {
                    alreadyDrawn = true;
                    break;
                }
            }
            if (alreadyDrawn) continue;
            SEEN_SURFACE_GROUPS[seenCount++] = groupId;

            int left = Integer.MAX_VALUE;
            int top = Integer.MAX_VALUE;
            int right = Integer.MIN_VALUE;
            int bottom = Integer.MIN_VALUE;
            float progress = preview == null ? 0.0f : 1.0f;
            for (int memberIndex = 0; memberIndex < MODULES.size(); memberIndex++) {
                TidalModule member = MODULES.get(memberIndex);
                if (member.surfaceGroupId != groupId
                        || !isSurfaceVisible(member, memberIndex, preview)) {
                    continue;
                }
                String value = values[memberIndex].isEmpty()
                        ? LAST_VALUES[memberIndex] : values[memberIndex];
                if (value.isEmpty()) continue;
                progress = Math.max(progress,
                        preview == null ? MODULE_PROGRESS[memberIndex] : 1.0f);
                // Clamp exactly like renderModule() so the surface hugs the content.
                int memberWidth = width(member);
                int memberHeight = height(member);
                if (member.id.equals("keystrokes")) continue;
                int x = x(member, viewportWidth);
                int y = y(member, viewportHeight);
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x + memberWidth);
                bottom = Math.max(bottom, y + memberHeight);
            }
            if (left == Integer.MAX_VALUE) continue;
            float previousAlpha = TidalUi.frameAlpha();
            TidalUi.setFrameAlpha(previousAlpha * progress);
            graphics.pose().pushMatrix();
            graphics.pose().translate(left, top + Math.round((1.0f - progress) * 5.0f));
            drawBackground(graphics, first, right - left, bottom - top);
            graphics.pose().popMatrix();
            TidalUi.setFrameAlpha(previousAlpha);
        }
    }

    private static boolean isSurfaceVisible(TidalModule module, int index,
                                            TidalModule preview) {
        return !module.id.equals("keystrokes")
                && module.implemented && module.group == TidalModule.Group.HUD
                && (module.enabled || MODULE_PROGRESS[index] > 0.01f || module == preview)
                && !module.blockedByServerSafeMode();
    }

    private static String armorWarningValue(Minecraft client, int configuredThreshold) {
        if (client.player == null) return "";
        int threshold = Math.max(1, Math.min(100, configuredThreshold));
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack stack = client.player.getItemBySlot(ARMOR_SLOTS[i]);
            if (!stack.isDamageableItem()) continue;
            int maximum = stack.getMaxDamage();
            int remaining = maximum - stack.getDamageValue();
            int percent = remaining * 100 / maximum;
            if (percent <= threshold) {
                return "Low durability: " + ARMOR_SLOT_NAMES[i] + " " + percent + "%";
            }
        }
        return "";
    }

    static void drawModuleBackground(GuiGraphics graphics, TidalModule module,
                                     int x, int y, int width, int height) {
        drawStyledBackground(graphics, module, x, y, width, height,
                module.backgroundColor, cornerRadius(module, width, height));
    }

    private static void drawBackground(GuiGraphics graphics, TidalModule module,
                                       int width, int height) {
        drawStyledBackground(graphics, module, 0, 0, width, height,
                module.backgroundColor, cornerRadius(module, width, height));
    }

    /** Whether this module draws its own background surface (style + opacity). */
    public static boolean hasBackground(TidalModule module) {
        return module.backgroundOpacity > 0
                && module.hudStyle != TidalModule.HudStyle.MINIMAL
                && module.hudStyle != TidalModule.HudStyle.TRANSPARENT;
    }

    /** Single radius source for every module surface: 0 for Square, capped rounded square otherwise. */
    public static int cornerRadius(TidalModule module, int width, int height) {
        return switch (module.hudStyle) {
            case SQUARE, MINIMAL, TRANSPARENT -> 0;
            default -> Math.max(0, Math.min(8, Math.min(width, height) / 2));
        };
    }

    private static boolean ownContainer(TidalModule module) {
        return !module.id.equals("keystrokes")
                && hasBackground(module) && module.surfaceGroupId == 0;
    }

    private static void drawStyledBackground(GuiGraphics graphics, TidalModule module,
                                             int x, int y, int width, int height,
                                             int color, int radius) {
        float opacity = module.backgroundOpacity / 100.0f;
        int background = TidalUi.withOpacity(color, opacity);
        switch (module.hudStyle) {
            case MINIMAL, TRANSPARENT -> {
            }
            case SUBTLE -> TidalUi.roundedFillSmooth(graphics, x, y, width, height,
                    TidalUi.withOpacity(color, opacity * 0.55f), radius);
            case ROUNDED -> TidalUi.roundedFillSmooth(graphics, x, y, width, height,
                    background, radius);
            case SQUARE -> graphics.fill(x, y, x + width, y + height, background);
            case BORDERED -> TidalUi.roundedRectLocal(graphics, x, y, width, height,
                    TidalUi.withOpacity(TidalTheme.BORDER_ELEVATED, opacity),
                    background, radius);
        }
    }

    private static void drawTileBackground(GuiGraphics graphics, TidalModule module,
                                           int x, int y, int width, int height,
                                           int color, int radius) {
        if (module.hudStyle == TidalModule.HudStyle.BORDERED && width > 2 && height > 2) {
            TidalUi.roundedRectLocal(graphics, x, y, width, height,
                    TidalUi.withOpacity(TidalTheme.BORDER_ELEVATED,
                            module.backgroundOpacity / 100.0f), color, radius);
        } else {
            TidalUi.roundedFillSmooth(graphics, x, y, width, height, color, radius);
        }
    }

    public static int x(TidalModule module, int viewportWidth) {
        initializeNormalizedPosition(module, viewportWidth,
                Minecraft.getInstance().getWindow().getGuiScaledHeight());
        int min = minimumPosition(viewportWidth, width(module));
        int max = maximumPosition(viewportWidth, width(module));
        return min + Math.round(module.normalizedX * Math.max(0, max - min));
    }

    public static int y(TidalModule module, int viewportHeight) {
        initializeNormalizedPosition(module,
                Minecraft.getInstance().getWindow().getGuiScaledWidth(), viewportHeight);
        int min = minimumPosition(viewportHeight, height(module));
        int max = maximumPosition(viewportHeight, height(module));
        return min + Math.round(module.normalizedY * Math.max(0, max - min));
    }

    public static int minimumX(TidalModule module, int viewportWidth) {
        return minimumPosition(viewportWidth, width(module));
    }

    public static int maximumX(TidalModule module, int viewportWidth) {
        return maximumPosition(viewportWidth, width(module));
    }

    public static int minimumY(TidalModule module, int viewportHeight) {
        return minimumPosition(viewportHeight, height(module));
    }

    public static int maximumY(TidalModule module, int viewportHeight) {
        return maximumPosition(viewportHeight, height(module));
    }

    public static void setPosition(TidalModule module, int x, int y,
                                   int viewportWidth, int viewportHeight) {
        int minX = minimumPosition(viewportWidth, width(module));
        int maxX = maximumPosition(viewportWidth, width(module));
        int minY = minimumPosition(viewportHeight, height(module));
        int maxY = maximumPosition(viewportHeight, height(module));
        module.x = Math.max(minX, Math.min(maxX, x));
        module.y = Math.max(minY, Math.min(maxY, y));
        module.normalizedX = maxX == minX ? 0
                : (module.x - minX) / (float) (maxX - minX);
        module.normalizedY = maxY == minY ? 0
                : (module.y - minY) / (float) (maxY - minY);
        module.normalizedPosition = true;
    }

    public static void setAnchor(TidalModule module, TidalModule.Anchor anchor,
                                 int viewportWidth, int viewportHeight) {
        module.anchor = anchor;
        int minX = minimumPosition(viewportWidth, width(module));
        int maxX = maximumPosition(viewportWidth, width(module));
        int minY = minimumPosition(viewportHeight, height(module));
        int maxY = maximumPosition(viewportHeight, height(module));
        setPosition(module,
                Math.round(minX + (maxX - minX) * anchor.horizontal / 2.0f),
                Math.round(minY + (maxY - minY) * anchor.vertical / 2.0f),
                viewportWidth, viewportHeight);
    }

    public static void initializePositions(int viewportWidth, int viewportHeight) {
        for (TidalModule module : MODULES) {
            initializeNormalizedPosition(module, viewportWidth, viewportHeight);
        }
    }

    private static void initializeNormalizedPosition(TidalModule module,
                                                     int viewportWidth, int viewportHeight) {
        if (module.normalizedPosition) return;
        int minX = minimumPosition(viewportWidth, width(module));
        int maxX = maximumPosition(viewportWidth, width(module));
        int minY = minimumPosition(viewportHeight, height(module));
        int maxY = maximumPosition(viewportHeight, height(module));
        module.normalizedX = maxX == minX ? 0
                : Math.max(0, Math.min(1, (module.x - minX) / (float) (maxX - minX)));
        module.normalizedY = maxY == minY ? 0
                : Math.max(0, Math.min(1, (module.y - minY) / (float) (maxY - minY)));
        module.normalizedPosition = true;
    }

    private static int minimumPosition(int viewportSize, int elementSize) {
        int free = Math.max(0, viewportSize - elementSize);
        return Math.min(SCREEN_MARGIN, free / 2);
    }

    private static int maximumPosition(int viewportSize, int elementSize) {
        int minimum = minimumPosition(viewportSize, elementSize);
        return Math.max(minimum, viewportSize - elementSize - minimum);
    }

    public static void cycleColor(TidalModule module, boolean text) {
        int current = text ? module.textColor : module.accentColor;
        int[] colors = text ? textColors() : accentColors();
        int index = 0;
        while (index < colors.length && colors[index] != current) index++;
        int next = colors[(index + 1) % colors.length];
        if (text) module.textColor = next;
        else module.accentColor = next;
    }

    public static void cycleBackground(TidalModule module) {
        int[] colors = backgroundColors();
        int index = 0;
        while (index < colors.length && colors[index] != module.backgroundColor) index++;
        module.backgroundColor = colors[(index + 1) % colors.length];
    }

    private static int[] textColors() {
        return new int[]{TidalTheme.PRIMARY, TidalTheme.SECONDARY, TidalTheme.ACCENT,
                TidalTheme.SUCCESS, TidalTheme.WARNING, TidalTheme.ERROR};
    }

    private static int[] accentColors() {
        return new int[]{TidalTheme.ACCENT, TidalTheme.SUCCESS, TidalTheme.WARNING,
                TidalTheme.ERROR, TidalTheme.PRIMARY};
    }

    private static int[] backgroundColors() {
        return new int[]{TidalTheme.SURFACE, TidalTheme.BACKGROUND,
                TidalTheme.INTERACTIVE, TidalTheme.ELEVATED};
    }

    public static int width(TidalModule module) {
        if (module.id.equals("now_playing")) return TidalNowPlayingHud.width(module);
        if (module.id.equals("lyrics")) return TidalLyricsHud.width(module);
        if (module.id.equals("keystrokes")) {
            return (int) Math.ceil(KEYSTROKES_WIDTH * module.scale);
        }
        int index = MODULES.indexOf(module);
        if (index < 0) return 0;
        String value = CACHED_VALUES[index];
        if (value == null) {
            value = TidalData.value(module.id);
            measure(Minecraft.getInstance(), module, value.isEmpty() ? "Preview" : value, index);
        }
        return (int) Math.ceil(CACHED_WIDTHS[index] * module.scale);
    }

    public static int height(TidalModule module) {
        if (module.id.equals("now_playing")) return TidalNowPlayingHud.height(module);
        if (module.id.equals("lyrics")) return TidalLyricsHud.height(module);
        if (module.id.equals("keystrokes")) {
            return (int) Math.ceil(KEYSTROKES_HEIGHT * module.scale);
        }
        return Math.max(18, (int) Math.ceil(PANEL_HEIGHT * module.scale));
    }

    static void placeInAvailableSpace(TidalModule module) {
        if (module.group != TidalModule.Group.HUD) return;
        Minecraft client = Minecraft.getInstance();
        int viewportWidth = client.getWindow().getGuiScaledWidth();
        int viewportHeight = client.getWindow().getGuiScaledHeight();
        int minX = minimumPosition(viewportWidth, width(module));
        int maxX = maximumPosition(viewportWidth, width(module));
        int minY = minimumPosition(viewportHeight, height(module));
        int maxY = maximumPosition(viewportHeight, height(module));
        int preferredX = Math.max(minX, Math.min(x(module, viewportWidth), maxX));
        int preferredY = Math.max(minY, Math.min(y(module, viewportHeight), maxY));
        if (fits(module, preferredX, preferredY, viewportWidth, viewportHeight)) {
            setPosition(module, preferredX, preferredY, viewportWidth, viewportHeight);
            return;
        }

        for (int y = minY; y <= maxY; y += 8) {
            for (int x = minX; x <= maxX; x += 8) {
                if (!fits(module, x, y, viewportWidth, viewportHeight)) continue;
                setPosition(module, x, y, viewportWidth, viewportHeight);
                return;
            }
        }
        setPosition(module, preferredX, preferredY, viewportWidth, viewportHeight);
    }

    private static boolean fits(TidalModule module, int x, int y, int viewportWidth,
                                int viewportHeight) {
        int right = x + width(module);
        int bottom = y + height(module);
        for (TidalModule other : MODULES) {
            if (other == module || !other.enabled || !other.implemented) continue;
            int otherX = x(other, viewportWidth);
            int otherY = y(other, viewportHeight);
            int otherRight = otherX + width(other);
            int otherBottom = otherY + height(other);
            if (x < otherRight && right > otherX && y < otherBottom && bottom > otherY) {
                return false;
            }
        }
        return x >= minimumPosition(viewportWidth, width(module))
                && y >= minimumPosition(viewportHeight, height(module))
                && right <= viewportWidth - minimumPosition(viewportWidth, width(module))
                && bottom <= viewportHeight - minimumPosition(viewportHeight, height(module));
    }

    private static void measure(Minecraft client, TidalModule module, String value, int index) {
        if (value.equals(CACHED_VALUES[index])) return;
        CACHED_VALUES[index] = value;
        CACHED_NAME_WIDTHS[index] = TidalUi.strongWidth(client.font, module.name);
        CACHED_VALUE_WIDTHS[index] = TidalUi.textWidth(client.font, value);
        CACHED_WIDTHS[index] = Math.max(74, HORIZONTAL_PADDING + CACHED_NAME_WIDTHS[index]
                + LABEL_GAP + CACHED_VALUE_WIDTHS[index] + HORIZONTAL_PADDING);
    }
}
