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
import net.minecraft.client.gui.GuiGraphicsExtractor;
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
    private static final int[] CACHED_PADDING = new int[MODULES.size()];
    private static final boolean[] CACHED_LABELS = new boolean[MODULES.size()];
    private static final int LABEL_GAP = 6;
    private static final int PANEL_HEIGHT = 22;
    private static final int SCREEN_MARGIN = 12;
    private static final int ARMOR_ROW_HEIGHT = 28;
    private static final int ARMOR_CELL_WIDTH = 66;
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final String[] ARMOR_SLOT_NAMES = {
            "Helmet", "Chestplate", "Leggings", "Boots"
    };
    private static final String[] ARMOR_SHORT_NAMES = {"Helm", "Chest", "Legs", "Boots"};
    private static final int KEYSTROKES_WIDTH = 80;
    private static final int KEYSTROKES_HEIGHT = 102;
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

    public static void render(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() == null) GlassRenderer.beginFrame();
        if (TidalLyricsHud.testMode()) TidalLyricsHud.renderTest(graphics, client);
        if (!TidalConfig.hudEnabled || client.player == null) return;
        if (client.gui.screen() instanceof TidalHudEditorScreen
                || client.gui.screen() instanceof TidalScreen) return;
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
                    || module.group != TidalModule.Group.HUD || shouldHideModule(client, module)) {
                continue;
            }

            float progress = MODULE_PROGRESS[i];
            if (progress < 0.01f) continue;
            float previousAlpha = TidalUi.frameAlpha();
            TidalUi.setFrameAlpha(previousAlpha * progress);
            graphics.pose().pushMatrix();
            graphics.pose().translate(0.0f, Math.round((1.0f - progress) * 5.0f));
            if (module.id.equals("now_playing")) {
                renderStyled(module,
                        () -> TidalNowPlayingHud.render(graphics, client, module, !module.enabled));
                TidalSettings.debugCheckReads(module);
                graphics.pose().popMatrix();
                TidalUi.setFrameAlpha(previousAlpha);
                continue;
            }
            if (module.id.equals("lyrics")) {
                renderStyled(module,
                        () -> TidalLyricsHud.render(graphics, client, module, !module.enabled));
                TidalSettings.debugCheckReads(module);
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
            TidalSettings.debugCheckReads(module);
            graphics.pose().popMatrix();
            TidalUi.setFrameAlpha(previousAlpha);
        }
    }

    static void settingsChanged(TidalModule module) {
        forceFrameRefresh = true;
        module.cachedFpsHudValue = "";
        module.nextFpsHudUpdateNanos = 0;
    }

    static float moduleScale(TidalModule module) {
        return (float) (TidalSettings.numberValue(
                module, "scale", module.scale * 100.0) / 100.0);
    }

    static int modulePadding(TidalModule module) {
        return TidalSettings.integerValue(module, "padding", module.padding);
    }

    static String moduleTextAlignment(TidalModule module) {
        return TidalSettings.stringValue(module, "textAlignment", module.textAlignment);
    }

    static int moduleTextColor(TidalModule module) {
        return TidalSettings.integerValue(module, "textColor", module.textColor);
    }

    static boolean moduleTextShadow(TidalModule module) {
        return TidalSettings.booleanValue(module, "textShadow", module.textShadow);
    }

    static int moduleOpacity(TidalModule module) {
        return TidalSettings.integerValue(module, "opacity", module.opacity);
    }

    static boolean moduleBackgroundEnabled(TidalModule module) {
        return TidalSettings.booleanValue(
                module, "backgroundEnabled", module.backgroundEnabled);
    }

    static int moduleBackgroundColor(TidalModule module) {
        return TidalSettings.integerValue(module, "backgroundColor", module.backgroundColor);
    }

    static int moduleBackgroundOpacity(TidalModule module) {
        return TidalSettings.integerValue(
                module, "backgroundOpacity", module.backgroundOpacity);
    }

    static int moduleBackgroundRadius(TidalModule module) {
        return TidalSettings.integerValue(module, "backgroundRadius", module.backgroundRadius);
    }

    static boolean moduleHideInF1(TidalModule module) {
        return TidalSettings.booleanValue(module, "hideInF1", module.hideInF1);
    }

    static boolean moduleHideInChat(TidalModule module) {
        return TidalSettings.booleanValue(
                module, "hideWhenChatOpen", module.hideWhenChatOpen);
    }

    static boolean moduleHideWithGui(TidalModule module) {
        return TidalSettings.booleanValue(
                module, "hideWhenGuiOpen", module.hideWhenGuiOpen);
    }

    static boolean fpsShowLabel(TidalModule module) {
        return TidalSettings.booleanValue(module, "showLabel", module.fpsShowLabel);
    }

    static String fpsColorThresholds(TidalModule module) {
        return TidalSettings.stringValue(
                module, "colorThresholds", module.fpsColorThresholds);
    }

    static int alignedTextX(TidalModule module, int left, int right, String text) {
        int width = TidalUi.textWidth(Minecraft.getInstance().font, text);
        return switch (moduleTextAlignment(module)) {
            case "center" -> left + Math.max(0, (right - left - width) / 2);
            case "right" -> Math.max(left, right - width);
            default -> left;
        };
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
                    && !shouldHideModule(client, module)
                    && module.group == TidalModule.Group.HUD
                    && shouldRenderArmorModule(module, null);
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

    static void renderEditorPreview(GuiGraphicsExtractor graphics, TidalModule module) {
        Minecraft client = Minecraft.getInstance();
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
            if (!shouldRenderArmorModule(enabledModule, module)) continue;
            if (enabledModule.id.equals("now_playing")) {
                renderStyled(enabledModule,
                        () -> TidalNowPlayingHud.render(graphics, client, enabledModule, false));
                continue;
            }
            if (enabledModule.id.equals("lyrics")) {
                renderStyled(enabledModule,
                        () -> TidalLyricsHud.render(graphics, client, enabledModule, false));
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
            renderStyled(module, () -> TidalNowPlayingHud.render(graphics, client, module, true));
            return;
        }
        if (module.id.equals("lyrics")) {
            renderStyled(module, () -> TidalLyricsHud.render(graphics, client, module, true));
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
                    ? armorWarningValue(client, module.intensity)
                    : isArmorModule(module) ? armorHudValue(client)
                    : module.id.equals("fps")
                    ? TidalData.fpsHudValue(module, client.getFps()) : TidalData.value(module.id);
            if (value.isEmpty() && module == preview && module.id.equals("cps")) {
                value = "L 0  ·  R 0";
            }
            CURRENT_VALUES[i] = value;
            if (!value.isEmpty() && !module.id.equals("keystrokes")) {
                measure(client, module, value, i);
            }
        }
    }

    private static void renderModule(GuiGraphicsExtractor graphics, Minecraft client,
                                     TidalModule module, String value, int index,
                                     int viewportWidth, int viewportHeight,
                                     boolean drawSurface) {
        renderStyled(module, () -> renderModuleContent(graphics, client, module, value,
                index, viewportWidth, viewportHeight, drawSurface));
    }

    private static void renderModuleContent(GuiGraphicsExtractor graphics, Minecraft client,
                                     TidalModule module, String value, int index,
                                     int viewportWidth, int viewportHeight,
                                     boolean drawSurface) {
        if (module.id.equals("keystrokes")) {
            renderKeystrokes(graphics, client, module, viewportWidth, viewportHeight,
                    drawSurface);
            return;
        }
        if (isArmorModule(module)) {
            renderArmor(graphics, client, module, viewportWidth, viewportHeight, drawSurface);
            return;
        }
        measure(client, module, value, index);
        int rawWidth = CACHED_WIDTHS[index];
        int rawHeight = PANEL_HEIGHT;
        float scale = moduleScale(module);
        int scaledWidth = (int) Math.ceil(rawWidth * scale);
        int scaledHeight = height(module);
        int x = x(module, viewportWidth);
        int y = y(module, viewportHeight);
        if (drawSurface) drawBackground(graphics, module, x, y, scaledWidth, scaledHeight);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        int textY = (rawHeight - client.font.lineHeight) / 2;
        boolean showLabel = !module.id.equals("fps") || fpsShowLabel(module);
        int padding = modulePadding(module);
        int textColor = moduleTextColor(module);
        boolean textShadow = moduleTextShadow(module);
        int contentWidth = Math.max(0, rawWidth - padding * 2);
        int textWidth = CACHED_NAME_WIDTHS[index] + CACHED_VALUE_WIDTHS[index]
                + (showLabel && CACHED_NAME_WIDTHS[index] > 0 ? LABEL_GAP : 0);
        int textOffset = switch (moduleTextAlignment(module)) {
            case "center" -> Math.max(0, (contentWidth - textWidth) / 2);
            case "right" -> Math.max(0, contentWidth - textWidth);
            default -> 0;
        };
        int textX = padding + textOffset;
        int labelWidth = showLabel ? CACHED_NAME_WIDTHS[index] : 0;
        if (labelWidth > 0) {
            TidalTextRenderer.draw(graphics, client.font, module.name, textX, textY,
                    textColor, true, textShadow);
        }
        int valueColor = module.id.equals("armor_durability_warning")
                ? TidalTheme.WARNING : textColor == TidalTheme.PRIMARY
                ? TidalTheme.SECONDARY : textColor;
        if (module.id.equals("fps")) valueColor = fpsColor(module, value);
        TidalTextRenderer.draw(graphics, client.font, value,
                textX + labelWidth + (labelWidth > 0 ? LABEL_GAP : 0), textY,
                valueColor, false, textShadow);
        pose.popMatrix();
    }

    private static void renderStyled(TidalModule module, Runnable render) {
        float previousAlpha = TidalUi.frameAlpha();
        Boolean previousShadow = TidalTextRenderer.setShadowOverride(moduleTextShadow(module));
        TidalUi.setFrameAlpha(previousAlpha * moduleOpacity(module) / 100.0f);
        try {
            render.run();
        } finally {
            TidalUi.setFrameAlpha(previousAlpha);
            TidalTextRenderer.restoreShadowOverride(previousShadow);
        }
    }

    private static boolean shouldHideModule(Minecraft client, TidalModule module) {
        return client.gui.hud.isHidden() && moduleHideInF1(module)
                || client.gui.screen() != null && moduleHideWithGui(module)
                || client.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen
                && moduleHideInChat(module);
    }

    private static int fpsColor(TidalModule module, String value) {
        String thresholdsValue = fpsColorThresholds(module);
        int textColor = moduleTextColor(module);
        if (thresholdsValue == null || !TidalSettings.validThresholds(thresholdsValue)) {
            return textColor;
        }
        try {
            double fps = Double.parseDouble(value);
            String[] thresholds = thresholdsValue.split(",");
            int low = Integer.parseInt(thresholds[0].trim());
            int high = Integer.parseInt(thresholds[1].trim());
            return fps < low ? 0xFFFF5555 : fps < high ? 0xFFFFAA00 : 0xFF55FF55;
        } catch (NumberFormatException exception) {
            return textColor;
        }
    }

    private static void renderKeystrokes(GuiGraphicsExtractor graphics, Minecraft client,
                                         TidalModule module, int viewportWidth,
                                         int viewportHeight, boolean drawSurface) {
        int x = x(module, viewportWidth);
        int y = y(module, viewportHeight);
        int padding = modulePadding(module);
        float scale = moduleScale(module);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        pose.translate(padding, padding);
        drawKey(graphics, client, module, "W", 28, 0, 24, 24, TidalData.KEY_W, x, y);
        drawKey(graphics, client, module, "A", 0, 28, 24, 24, TidalData.KEY_A, x, y);
        drawKey(graphics, client, module, "S", 28, 28, 24, 24, TidalData.KEY_S, x, y);
        drawKey(graphics, client, module, "D", 56, 28, 24, 24, TidalData.KEY_D, x, y);
        drawMouseKey(graphics, client, module, "LMB", 0, 56, 38, 26, 0, x, y);
        drawMouseKey(graphics, client, module, "RMB", 42, 56, 38, 26, 1, x, y);
        drawKey(graphics, client, module, "SPACE", 0, 86, 80, 16,
                TidalData.KEY_SPACE, x, y);
        pose.popMatrix();
    }

    private static void drawKey(GuiGraphicsExtractor graphics, Minecraft client,
                                TidalModule module, String label, int x, int y,
                                int width, int height, int key, int originX, int originY) {
        boolean pressed = TidalData.inputDown(key);
        drawKeyCap(graphics, module, x, y, width, height, pressed,
                pressed ? module.accentColor : moduleBackgroundColor(module));
        int labelWidth = TidalUi.textWidth(client.font, label);
        int labelX = alignedTextX(module, x, x + width, label);
        TidalUi.centeredLabel(graphics, client.font, label, labelX + labelWidth / 2,
                y + (height - client.font.lineHeight) / 2,
                pressed ? TidalTheme.PRIMARY : moduleTextColor(module));
    }

    private static void drawMouseKey(GuiGraphicsExtractor graphics, Minecraft client,
                                     TidalModule module, String label, int x, int y,
                                     int width, int height, int button,
                                     int originX, int originY) {
        int key = button == 0 ? TidalData.KEY_LMB : TidalData.KEY_RMB;
        boolean pressed = TidalData.inputDown(key);
        drawKeyCap(graphics, module, x, y, width, height, pressed,
                pressed ? module.accentColor : moduleBackgroundColor(module));
        int textColor = pressed ? TidalTheme.PRIMARY : moduleTextColor(module);
        int labelWidth = TidalUi.textWidth(client.font, label);
        TidalUi.centeredLabel(graphics, client.font, label,
                alignedTextX(module, x, x + width, label) + labelWidth / 2, y + 2, textColor);
        String cps = TidalData.clicksPerSecond(button) + " CPS";
        int cpsWidth = TidalUi.textWidth(client.font, cps);
        TidalUi.centeredLabel(graphics, client.font, cps,
                alignedTextX(module, x, x + width, cps) + cpsWidth / 2, y + 13, textColor);
    }

    private static void drawKeyCap(GuiGraphicsExtractor graphics, TidalModule module,
                                   int x, int y, int width, int height,
                                   boolean pressed, int color) {
        if (!moduleBackgroundEnabled(module)) return;
        float opacity = moduleBackgroundOpacity(module) / 100.0f;
        int radius = cornerRadius(module, width, height);
        if (!pressed && TidalUi.hudGlass(graphics, x, y, width, height,
                radius, opacity, Math.min(1.0f, opacity * 0.95f))) {
            return;
        }
        TidalUi.roundedSdfFill(graphics, x, y, width, height,
                TidalUi.withOpacity(color, opacity), radius);
    }

    private static void drawMergedSurfaces(GuiGraphicsExtractor graphics, Minecraft client,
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
                        || !isSurfaceVisible(member, memberIndex, preview)
                        || !shouldRenderArmorModule(member, preview)) {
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
            TidalUi.setFrameAlpha(previousAlpha * progress * moduleOpacity(first) / 100.0f);
            graphics.pose().pushMatrix();
            graphics.pose().translate(0.0f, Math.round((1.0f - progress) * 5.0f));
            drawBackground(graphics, first, left, top, right - left, bottom - top);
            graphics.pose().popMatrix();
            TidalUi.setFrameAlpha(previousAlpha);
        }
    }

    private static boolean isSurfaceVisible(TidalModule module, int index,
                                            TidalModule preview) {
        return !module.id.equals("keystrokes")
                && module.implemented && module.group == TidalModule.Group.HUD
                && (module.enabled || MODULE_PROGRESS[index] > 0.01f || module == preview)
                && !module.blockedByServerSafeMode()
                && !shouldHideModule(Minecraft.getInstance(), module);
    }

    static void drawModuleBackground(GuiGraphicsExtractor graphics, TidalModule module,
                                     int x, int y, int width, int height) {
        drawStyledBackground(graphics, module, x, y, width, height,
                moduleBackgroundColor(module), cornerRadius(module, width, height));
    }

    private static void drawBackground(GuiGraphicsExtractor graphics, TidalModule module,
                                       int x, int y, int width, int height) {
        drawModuleBackground(graphics, module, x, y, width, height);
    }

    /** Whether this module draws its own background surface (style + toggle). */
    public static boolean hasBackground(TidalModule module) {
        return moduleBackgroundEnabled(module)
                && module.hudStyle != TidalModule.HudStyle.MINIMAL
                && module.hudStyle != TidalModule.HudStyle.TRANSPARENT;
    }

    /** Single radius source for every module surface: 0 for Square, capped rounded square otherwise. */
    public static int cornerRadius(TidalModule module, int width, int height) {
        return Math.max(0, Math.min(
                moduleBackgroundRadius(module), Math.min(width, height) / 2));
    }

    private static boolean ownContainer(TidalModule module) {
        return !module.id.equals("keystrokes")
                && hasBackground(module) && module.surfaceGroupId == 0;
    }

    private static void drawStyledBackground(GuiGraphicsExtractor graphics, TidalModule module,
                                             int x, int y, int width, int height,
                                             int color, int radius) {
        if (!moduleBackgroundEnabled(module)) return;
        float opacity = moduleBackgroundOpacity(module) / 100.0f;
        int background = TidalUi.withOpacity(color, opacity);
        switch (module.hudStyle) {
            case MINIMAL, TRANSPARENT -> {
            }
            case SUBTLE -> {
                if (!TidalUi.hudGlass(graphics, x, y, width, height,
                        radius, opacity * 0.72f, opacity * 0.65f)) {
                    TidalUi.roundedSdfFill(graphics, x, y, width, height,
                            TidalUi.withOpacity(color, opacity * 0.55f), radius);
                }
            }
            case ROUNDED -> {
                if (!TidalUi.hudGlass(graphics, x, y, width, height,
                        radius, opacity, Math.min(1.0f, opacity * 0.95f))) {
                    TidalUi.roundedSdfFill(graphics, x, y, width, height,
                            background, radius);
                }
            }
            case SQUARE -> {
                if (!TidalUi.hudGlass(graphics, x, y, width, height,
                        0, opacity, opacity * 0.85f)) {
                    graphics.fill(x, y, x + width, y + height, background);
                }
            }
            case BORDERED -> {
                if (!TidalUi.hudGlass(graphics, x, y, width, height,
                        radius, opacity, Math.min(1.0f, opacity * 1.15f))) {
                    TidalUi.roundedSdfShape(graphics, x, y, width, height,
                            TidalUi.withOpacity(TidalTheme.BORDER_ELEVATED, opacity),
                            background, radius);
                }
            }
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
        if (isArmorModule(module)) {
            return (int) Math.ceil((armorWidth(Minecraft.getInstance())
                    + modulePadding(module) * 2) * moduleScale(module));
        }
        if (module.id.equals("keystrokes")) {
            return (int) Math.ceil((KEYSTROKES_WIDTH + modulePadding(module) * 2)
                    * moduleScale(module));
        }
        int index = MODULES.indexOf(module);
        if (index < 0) return 0;
        String value = CACHED_VALUES[index];
        if (value == null) {
            value = TidalData.value(module.id);
            measure(Minecraft.getInstance(), module, value.isEmpty() ? "Preview" : value, index);
        }
        return (int) Math.ceil(CACHED_WIDTHS[index] * moduleScale(module));
    }

    public static int height(TidalModule module) {
        if (module.id.equals("now_playing")) return TidalNowPlayingHud.height(module);
        if (module.id.equals("lyrics")) return TidalLyricsHud.height(module);
        if (isArmorModule(module)) {
            int height = TidalConfig.armorHorizontalLayout ? 50
                    : ARMOR_ROW_HEIGHT * ARMOR_SLOTS.length;
            return (int) Math.ceil((height + modulePadding(module) * 2)
                    * moduleScale(module));
        }
        if (module.id.equals("keystrokes")) {
            return (int) Math.ceil((KEYSTROKES_HEIGHT + modulePadding(module) * 2)
                    * moduleScale(module));
        }
        return Math.max(18, (int) Math.ceil(PANEL_HEIGHT * moduleScale(module)));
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
        boolean showLabel = !module.id.equals("fps") || fpsShowLabel(module);
        int padding = modulePadding(module);
        if (value.equals(CACHED_VALUES[index]) && CACHED_PADDING[index] == padding
                && CACHED_LABELS[index] == showLabel) return;
        CACHED_VALUES[index] = value;
        CACHED_NAME_WIDTHS[index] = showLabel
                ? TidalUi.strongWidth(client.font, module.name) : 0;
        CACHED_VALUE_WIDTHS[index] = TidalUi.textWidth(client.font, value);
        CACHED_PADDING[index] = padding;
        CACHED_LABELS[index] = showLabel;
        CACHED_WIDTHS[index] = Math.max(74, padding + CACHED_NAME_WIDTHS[index]
                + (CACHED_NAME_WIDTHS[index] > 0 ? LABEL_GAP : 0)
                + CACHED_VALUE_WIDTHS[index] + padding);
    }

    private static boolean isArmorModule(TidalModule module) {
        return module.id.equals("armor_status") || module.id.equals("armor_durability");
    }

    private static boolean shouldRenderArmorModule(TidalModule module, TidalModule preview) {
        if (!isArmorModule(module)) return true;
        if (preview != null && isArmorModule(preview)) return module == preview;
        TidalModule status = TidalModules.byId("armor_status");
        return module.id.equals("armor_status")
                ? status != null && status.enabled
                : status == null || !status.enabled;
    }

    private static String armorHudValue(Minecraft client) {
        if (client.player == null) return "";
        if (TidalConfig.armorShowEmptySlots) return "Armor";
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (!client.player.getItemBySlot(slot).isEmpty()) return "Armor";
        }
        return "";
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

    private static int armorWidth(Minecraft client) {
        if (TidalConfig.armorHorizontalLayout) return ARMOR_CELL_WIDTH * ARMOR_SLOTS.length;
        String example = TidalConfig.armorDurabilityPercent
                ? "Chestplate 100%" : "Chestplate 9999";
        int width = Math.max(72, 34 + TidalUi.textWidth(client.font, example));
        if (client.player == null) return width;
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack stack = client.player.getItemBySlot(ARMOR_SLOTS[i]);
            if (stack.isEmpty() && !TidalConfig.armorShowEmptySlots) continue;
            width = Math.max(width, 34 + TidalUi.textWidth(client.font,
                    armorRowText(i, stack)));
        }
        return width;
    }

    private static void renderArmor(GuiGraphicsExtractor graphics, Minecraft client,
                                    TidalModule module, int viewportWidth, int viewportHeight,
                                    boolean drawSurface) {
        int baseWidth = armorWidth(client);
        int baseHeight = TidalConfig.armorHorizontalLayout ? 50
                : ARMOR_ROW_HEIGHT * ARMOR_SLOTS.length;
        float scale = moduleScale(module);
        int scaledWidth = (int) Math.ceil((baseWidth + modulePadding(module) * 2) * scale);
        int scaledHeight = (int) Math.ceil((baseHeight + modulePadding(module) * 2) * scale);
        int x = x(module, viewportWidth);
        int y = y(module, viewportHeight);
        if (drawSurface) drawBackground(graphics, module, x, y, scaledWidth, scaledHeight);
        var pose = graphics.pose();
        pose.pushMatrix();
        int padding = modulePadding(module);
        pose.translate(x + Math.round(padding * scale), y + Math.round(padding * scale));
        pose.scale(scale, scale);
        if (client.player == null) {
            pose.popMatrix();
            return;
        }
        if (TidalConfig.armorHorizontalLayout) {
            renderArmorHorizontal(graphics, client, module);
        } else {
            renderArmorVertical(graphics, client, module);
        }
        pose.popMatrix();
    }

    private static void renderArmorVertical(GuiGraphicsExtractor graphics, Minecraft client,
                                            TidalModule module) {
        int padding = modulePadding(module);
        int row = 0;
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack stack = client.player.getItemBySlot(ARMOR_SLOTS[i]);
            if (stack.isEmpty() && !TidalConfig.armorShowEmptySlots) continue;
            int y = row++ * ARMOR_ROW_HEIGHT;
            if (!stack.isEmpty()) graphics.item(stack, 6, y + 3);
            String text = armorRowText(i, stack);
            TidalUi.label(graphics, client.font, text,
                    alignedTextX(module, 29, armorWidth(client) - padding, text),
                    y + 7, stack.isEmpty() ? TidalTheme.MUTED : moduleTextColor(module));
            if (TidalConfig.armorShowBar && !stack.isEmpty() && stack.getMaxDamage() > 0) {
                drawDurabilityBar(graphics, stack, 6, y + 22, 16);
            }
        }
    }

    private static void renderArmorHorizontal(GuiGraphicsExtractor graphics, Minecraft client,
                                              TidalModule module) {
        int padding = modulePadding(module);
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack stack = client.player.getItemBySlot(ARMOR_SLOTS[i]);
            if (stack.isEmpty() && !TidalConfig.armorShowEmptySlots) continue;
            int x = i * ARMOR_CELL_WIDTH;
            if (!stack.isEmpty()) graphics.item(stack, x + 5, 3);
            String durability = durabilityText(stack);
            TidalUi.label(graphics, client.font, durability,
                    alignedTextX(module, x + 24, x + ARMOR_CELL_WIDTH - padding,
                            durability), 8,
                    stack.isEmpty() ? TidalTheme.MUTED : moduleTextColor(module));
            if (TidalConfig.armorShowBar && !stack.isEmpty() && stack.getMaxDamage() > 0) {
                drawDurabilityBar(graphics, stack, x + 5, 22, 16);
            }
            TidalUi.label(graphics, client.font, ARMOR_SHORT_NAMES[i],
                    alignedTextX(module, x + 4, x + ARMOR_CELL_WIDTH - padding,
                            ARMOR_SHORT_NAMES[i]), 34,
                    stack.isEmpty() ? TidalTheme.MUTED : moduleTextColor(module));
        }
    }

    private static String armorRowText(int index, ItemStack stack) {
        return ARMOR_SLOT_NAMES[index] + "  " + durabilityText(stack);
    }

    private static String durabilityText(ItemStack stack) {
        if (stack.isEmpty() || stack.getMaxDamage() <= 0) return "—";
        int remaining = Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
        return TidalConfig.armorDurabilityPercent
                ? Math.round(100.0f * remaining / stack.getMaxDamage()) + "%"
                : Integer.toString(remaining);
    }

    private static void drawDurabilityBar(GuiGraphicsExtractor graphics, ItemStack stack,
                                          int x, int y, int width) {
        int maxDamage = stack.getMaxDamage();
        if (maxDamage <= 0) return;
        float remaining = Math.max(0.0f,
                Math.min(1.0f, (maxDamage - stack.getDamageValue()) / (float) maxDamage));
        graphics.fill(x, y, x + width, y + 2, TidalUi.withAlpha(TidalTheme.MUTED, 110));
        int filled = Math.round(width * remaining);
        if (filled > 0) {
            graphics.fill(x, y, x + filled, y + 2, durabilityColor(remaining));
        }
    }

    private static int durabilityColor(float remaining) {
        int full = 0xFF42D17A;
        int half = 0xFFFFC857;
        int empty = 0xFFF05B64;
        return remaining >= 0.5f
                ? TidalUi.mix(half, full, (remaining - 0.5f) * 2.0f)
                : TidalUi.mix(empty, half, remaining * 2.0f);
    }
}
