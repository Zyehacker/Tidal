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
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TidalHudEditorScreen extends Screen {
    private static final int PANEL_WIDTH = 300;
    private static final int PANEL_HEIGHT = 300;
    private static final int MIN_PANEL_HEIGHT_WITH_FOOTER = 210;
    private static final int CONTENT_WIDTH = 276;
    private static final int CONTROL_HEIGHT = 24;
    private static final int HEADER_ACTION_WIDTH = 44;
    private static final int SECTION_TAB_Y = 82;
    private static final int SECTION_TAB_HEIGHT = 24;
    private static final int CONTENT_TOP = 110;
    private enum PanelSection { ELEMENT, POSITION, STYLE, LAYOUT }
    private record PanelControl(AbstractWidget widget, int x, int y, PanelSection section) {}
    private record ElementState(int x, int y, float scale, TidalModule.Anchor anchor,
                                boolean normalizedPosition, float normalizedX, float normalizedY,
                                boolean enabled, boolean locked,
                                int surfaceGroupId, int backgroundColor, int backgroundOpacity,
                                int accentColor, TidalModule.HudStyle hudStyle) {}
    private record Edit(Map<TidalModule, ElementState> before,
                        Map<TidalModule, ElementState> after) {}
    private final Screen parent;
    private final List<PanelControl> panelControls = new ArrayList<>();
    private final Deque<Edit> undoHistory = new ArrayDeque<>();
    private final Deque<Edit> redoHistory = new ArrayDeque<>();
    private final Set<TidalModule> selection = new LinkedHashSet<>();
    private TidalModule selected;
    private TidalUi.ActionButton moduleButton;
    private TidalUi.ValueSlider scaleSlider;
    private TidalUi.CheckOption snapButton;
    private TidalUi.ActionButton visibilityButton;
    private TidalUi.ActionButton anchorButton;
    private TidalUi.ActionButton lockButton;
    private TidalUi.CheckOption backgroundToggle;
    private TidalUi.ActionButton layoutButton;
    private TidalUi.ActionButton saveLayoutButton;
    private TidalUi.ActionButton renameLayoutButton;
    private TidalUi.ActionButton deleteLayoutButton;
    private TidalUi.ActionButton doneButton;
    private TidalUi.ActionButton collapseButton;
    private TidalUi.ActionButton undoButton;
    private TidalUi.ActionButton redoButton;
    private TidalUi.ChoiceStrip styleControl;
    private TidalUi.ValueSlider opacitySlider;
    private TidalUi.SearchField layoutName;
    private boolean dragging;
    private boolean resizing;
    private boolean panelDragging;
    private boolean panelCollapsed;
    private boolean opacityDragging;
    private Map<TidalModule, ElementState> opacityGestureStart;
    private boolean scaleDragging;
    private ElementState scaleGestureStart;
    private boolean panelPositionInitialized;
    private boolean compactLayout;
    private PanelSection activeSection = PanelSection.ELEMENT;
    private final float[] sectionHoverProgress = new float[PanelSection.values().length];
    private final float[] sectionActiveProgress = new float[PanelSection.values().length];
    private final float[] sectionPressProgress = new float[PanelSection.values().length];
    private int panelLayoutWidth = PANEL_WIDTH;
    private int contentWidth = CONTENT_WIDTH;
    private int contentX = (PANEL_WIDTH - CONTENT_WIDTH) / 2;
    private int panelX;
    private int panelY;
    private int panelScrollOffset;
    private double panelDragOffsetX;
    private double panelDragOffsetY;
    private double dragOffsetX;
    private double dragOffsetY;
    private double resizeStartX;
    private double resizeStartY;
    private float resizeStartScale;
    private int guideX = -1;
    private int guideY = -1;
    private int snapX;
    private int snapY;
    private int bestSnapX;
    private int bestSnapY;
    private ElementState gestureStart;
    private Map<TidalModule, ElementState> groupGestureStart;
    private String gapLabel = "";
    private int gapLabelX;
    private int gapLabelY;
    private boolean dragSelecting;
    private int dragSelectStartX;
    private int dragSelectStartY;
    private int dragSelectEndX;
    private int dragSelectEndY;
    private boolean contextMenuOpen;
    private int contextMenuX;
    private int contextMenuY;

    public TidalHudEditorScreen(Screen parent) {
        super(Component.literal("Tidal HUD Editor"));
        this.parent = parent;
        selected = TidalModules.all().stream()
                .filter(module -> module.implemented && module.group == TidalModule.Group.HUD)
                .filter(module -> module.enabled)
                .findFirst()
                .orElseGet(() -> TidalModules.byId("fps"));
        selection.add(selected);
    }

    @Override
    protected void init() {
        clearWidgets();
        panelControls.clear();
        if (!panelPositionInitialized) {
            panelX = width - panelWidth() - 18;
            panelY = Math.max(8, (height - expandedPanelHeight()) / 2);
            panelPositionInitialized = true;
        }
        clampPanelPosition();
        panelLayoutWidth = panelWidth();
        contentWidth = Math.max(1, panelLayoutWidth - 24);
        contentX = (panelLayoutWidth - contentWidth) / 2;
        compactLayout = contentWidth < 244;
        int halfWidth = Math.max(1, (contentWidth - 8) / 2);
        collapseButton = addRenderableWidget(new TidalUi.ActionButton(
                panelX + panelLayoutWidth - 34,
                panelY + 8, 24, 24, panelCollapsed ? "Expand" : "Collapse",
                TidalUi.ActionButton.Style.ICON, () -> {
                    panelCollapsed = !panelCollapsed;
                    if (panelCollapsed) panelScrollOffset = 0;
                    layoutPanelControls();
                }));
        collapseButton.setGlassComponent("hud-inspector-pill");
        undoButton = addRenderableWidget(new TidalUi.ActionButton(
                undoButtonX(),
                panelY + 6, HEADER_ACTION_WIDTH, 26, "Undo", TidalUi.ActionButton.Style.QUIET,
                this::undo));
        undoButton.setGlassComponent("hud-inspector-pill");
        redoButton = addRenderableWidget(new TidalUi.ActionButton(
                redoButtonX(),
                panelY + 6, HEADER_ACTION_WIDTH, 26, "Redo", TidalUi.ActionButton.Style.QUIET,
                this::redo));
        redoButton.setGlassComponent("hud-inspector-pill");
        moduleButton = addControl(contentX, 52, contentWidth, "Selected",
                TidalUi.ActionButton.Style.CENTERED, null, this::selectNext);

        lockButton = addControl(contentX, 114, compactLayout ? contentWidth : halfWidth, "Lock",
                TidalUi.ActionButton.Style.CENTERED, PanelSection.ELEMENT, () -> {
                    ElementState before = captureState(selected);
                    selected.locked = !selected.locked;
                    recordEdit(selected, before);
                    updateLabels();
                    TidalConfig.save();
                });
        visibilityButton = addControl(compactLayout ? contentX : contentX + halfWidth + 8,
                compactLayout ? 144 : 114, compactLayout ? contentWidth : halfWidth,
                "Visibility", TidalUi.ActionButton.Style.CENTERED, PanelSection.ELEMENT, () -> {
                    ElementState before = captureState(selected);
                    selected.enabled = !selected.enabled;
                    if (selected.enabled) TidalHud.placeInAvailableSpace(selected);
                    recordEdit(selected, before);
                    updateLabels();
                    TidalConfig.save();
                });
        addControl(contentX, compactLayout ? 174 : 144, contentWidth, "Reset position",
                TidalUi.ActionButton.Style.CENTERED, PanelSection.ELEMENT, this::resetSelected);
        anchorButton = addControl(contentX, compactLayout ? 204 : 174, contentWidth, "Anchor",
                TidalUi.ActionButton.Style.CENTERED, PanelSection.ELEMENT, this::nextAnchor);
        scaleSlider = addRenderableWidget(new TidalUi.ValueSlider(
                panelX + contentX, panelY + 114,
                contentWidth, CONTROL_HEIGHT, "Scale", "resize",
                () -> Math.round(selected.scale * 100), value -> {
                    selected.scale = value / 100.0f;
                    clampSelection();
                    updateLabels();
                }, 50, 200));
        panelControls.add(new PanelControl(scaleSlider, contentX, 114, PanelSection.POSITION));
        snapButton = addCheckControl(contentX, 144, contentWidth,
                "Grid", "grid_snap", TidalConfig.snapToGrid, PanelSection.POSITION, () -> {
                    TidalConfig.snapToGrid = !TidalConfig.snapToGrid;
                    updateLabels();
                    TidalConfig.save();
                });
        backgroundToggle = addCheckControl(contentX, 114, contentWidth,
                "Background", "eye", selected.backgroundOpacity > 0, PanelSection.STYLE, () -> {
                    Map<TidalModule, ElementState> before = captureSurfaceAppearanceStates();
                    selected.backgroundOpacity = selected.backgroundOpacity > 0 ? 0 : 86;
                    propagateSurfaceAppearance();
                    recordEdit(before);
                    TidalConfig.save();
                    updateLabels();
                });
        styleControl = addRenderableWidget(new TidalUi.ChoiceStrip(panelX + contentX,
                panelY + 144, contentWidth, 44, "Corner style", "settings",
                List.of("Square", "Rounded"),
                () -> selected.hudStyle == TidalModule.HudStyle.ROUNDED ? 1 : 0,
                index -> {
                    Map<TidalModule, ElementState> before = captureSurfaceAppearanceStates();
                    selected.hudStyle = index == 1
                            ? TidalModule.HudStyle.ROUNDED : TidalModule.HudStyle.SQUARE;
                    propagateSurfaceAppearance();
                    recordEdit(before);
                    TidalConfig.save();
                }));
        styleControl.setGlassComponent("hud-inspector-pill");
        panelControls.add(new PanelControl(styleControl, contentX, 144, PanelSection.STYLE));
        opacitySlider = addRenderableWidget(new TidalUi.ValueSlider(panelX + contentX,
                panelY + 192, contentWidth, 32,
                "Background opacity", "eye",
                () -> selected.backgroundOpacity,
                value -> {
                    selected.backgroundOpacity = value;
                    propagateSurfaceAppearance();
                }, 0, 100));
        panelControls.add(new PanelControl(opacitySlider, contentX, 192, PanelSection.STYLE));
        layoutName = addRenderableWidget(new TidalUi.SearchField(font, panelX + contentX,
                panelY + 132, contentWidth, CONTROL_HEIGHT,
                Component.literal("New layout name"), false, 4));
        panelControls.add(new PanelControl(layoutName, contentX, 132, PanelSection.LAYOUT));
        layoutName.setHint(Component.literal("New layout name"));
        layoutName.setMaxLength(32);
        layoutName.setResponder(value -> layoutName.setError(false));
        int layoutControlWidth = Math.max(1, (contentWidth - 8) / 2);
        layoutButton = addControl(contentX, 162, layoutControlWidth, "Next layout",
                TidalUi.ActionButton.Style.CENTERED, PanelSection.LAYOUT, this::cycleLayout);
        saveLayoutButton = addControl(contentX + layoutControlWidth + 8, 162,
                layoutControlWidth, "Save", TidalUi.ActionButton.Style.PRIMARY,
                PanelSection.LAYOUT, this::saveLayout);
        renameLayoutButton = addControl(contentX, 192,
                layoutControlWidth, "Rename", TidalUi.ActionButton.Style.CENTERED,
                PanelSection.LAYOUT,
                this::renameLayout);
        deleteLayoutButton = addControl(contentX + layoutControlWidth + 8, 192,
                layoutControlWidth, "Delete", TidalUi.ActionButton.Style.DESTRUCTIVE,
                PanelSection.LAYOUT,
                this::deleteLayout);
        doneButton = addRenderableWidget(new TidalUi.ActionButton(panelX + contentX,
                panelY + PANEL_HEIGHT - CONTROL_HEIGHT - 14, contentWidth, CONTROL_HEIGHT,
                "Done", TidalUi.ActionButton.Style.CENTERED, this::onClose));
        doneButton.setGlassComponent("hud-inspector-pill");
        layoutPanelControls();
        updateLabels();
    }

    private TidalUi.ActionButton addControl(int x, int y, int buttonWidth, String label,
                                            TidalUi.ActionButton.Style style, Runnable action) {
        return addControl(x, y, buttonWidth, label, style, null, action);
    }

    private TidalUi.ActionButton addControl(int x, int y, int buttonWidth, String label,
                                            TidalUi.ActionButton.Style style,
                                            PanelSection section, Runnable action) {
        TidalUi.ActionButton button = new TidalUi.ActionButton(panelX + x, panelY + y, buttonWidth,
                CONTROL_HEIGHT, label, style, action);
        button.setGlassComponent("hud-inspector-pill");
        panelControls.add(new PanelControl(button, x, y, section));
        return addRenderableWidget(button);
    }

    private TidalUi.CheckOption addCheckControl(int x, int y, int controlWidth, String label,
                                                String icon, boolean checked, PanelSection section,
                                                Runnable action) {
        TidalUi.CheckOption control = new TidalUi.CheckOption(panelX + x, panelY + y,
                controlWidth, CONTROL_HEIGHT, label, icon, checked, action);
        control.setGlassComponent("hud-inspector-pill");
        panelControls.add(new PanelControl(control, x, y, section));
        return addRenderableWidget(control);
    }

    private void layoutPanelControls() {
        int panelHeight = expandedPanelHeight();
        int bodyTop = CONTENT_TOP;
        int bodyBottom = panelBodyBottom(panelHeight);
        int maxScroll = maxPanelScroll(panelHeight);
        panelScrollOffset = clamp(panelScrollOffset, 0, maxScroll);
        for (PanelControl control : panelControls) {
            int offset = control.section == null ? 0 : panelScrollOffset;
            int y = panelY + control.y - offset;
            control.widget.setPosition(panelX + control.x, y);
            boolean inRegion = control.section == null
                    ? y >= panelY + 48
                    && y + control.widget.getHeight() <= panelY + CONTENT_TOP
                    : y >= panelY + bodyTop
                    && y + control.widget.getHeight() <= panelY + bodyBottom;
            control.widget.visible = !panelCollapsed
                    && (control.section == null || control.section == activeSection)
                    && inRegion;
        }
        panelLayoutWidth = panelWidth();
        collapseButton.setPosition(panelX + panelLayoutWidth - 34, panelY + 8);
        collapseButton.setMessage(Component.literal(panelCollapsed ? "Expand" : "Collapse"));
        collapseButton.highlighted = panelCollapsed;
        collapseButton.visible = true;
        undoButton.setPosition(undoButtonX(), panelY + 6);
        redoButton.setPosition(redoButtonX(), panelY + 6);
        undoButton.visible = !panelCollapsed;
        redoButton.visible = !panelCollapsed;
        doneButton.setPosition(panelX + contentX,
                panelY + panelHeight - CONTROL_HEIGHT - 14);
        doneButton.setWidth(contentWidth);
        doneButton.visible = !panelCollapsed
                && panelHeight >= MIN_PANEL_HEIGHT_WITH_FOOTER;
        undoButton.active = !undoHistory.isEmpty();
        redoButton.active = !redoHistory.isEmpty();
    }

    private int undoButtonX() {
        return panelX + panelLayoutWidth - 34 - 4 - HEADER_ACTION_WIDTH * 2 - 4;
    }

    private int redoButtonX() {
        return undoButtonX() + HEADER_ACTION_WIDTH + 4;
    }

    private int maxPanelScroll(int panelHeight) {
        int bodyBottom = panelBodyBottom(panelHeight);
        return Math.max(0, sectionContentBottom() - bodyBottom);
    }

    private int panelBodyBottom(int panelHeight) {
        return panelHeight < MIN_PANEL_HEIGHT_WITH_FOOTER
                ? panelHeight - 12 : panelHeight - CONTROL_HEIGHT - 22;
    }

    private int expandedPanelHeight() {
        return Math.min(PANEL_HEIGHT, Math.max(1, height - 16));
    }

    private int sectionContentBottom() {
        return switch (activeSection) {
            case ELEMENT -> compactLayout ? 228 : 198;
            case POSITION -> 168;
            case STYLE -> 224;
            case LAYOUT -> 216;
        };
    }

    private void clampPanelPosition() {
        int renderedWidth = panelWidth();
        int renderedHeight = expandedPanelHeight();
        panelX = clamp(panelX, 8, Math.max(8, width - renderedWidth - 8));
        panelY = clamp(panelY, 8, Math.max(8, height - renderedHeight - 8));
    }

    private int panelWidth() {
        return Math.min(PANEL_WIDTH, Math.max(1, width - 16));
    }

    private void resetSelected() {
        ElementState before = captureState(selected);
        selected.anchor = TidalModule.Anchor.TOP_LEFT;
        selected.x = 12;
        selected.y = 12;
        selected.normalizedPosition = false;
        selected.scale = 1.0f;
        selected.locked = false;
        clampSelection();
        recordEdit(selected, before);
        updateLabels();
        TidalConfig.save();
    }

    private void cycleLayout() {
        var names = TidalConfig.hudLayoutNames();
        int index = names.indexOf(TidalConfig.activeHudLayout);
        String next = names.get((index + 1 + names.size()) % names.size());
        TidalConfig.loadHudLayout(next);
        clampSelection();
        updateLabels();
    }

    private void saveLayout() {
        String name = layoutName.getValue().trim();
        if (name.isEmpty()) name = TidalConfig.activeHudLayout;
        if (TidalConfig.saveHudLayout(name)) {
            layoutName.setError(false);
            updateLabels();
        } else {
            layoutName.setError(true);
        }
    }

    private void renameLayout() {
        if (TidalConfig.renameHudLayout(TidalConfig.activeHudLayout, layoutName.getValue())) {
            layoutName.setError(false);
            updateLabels();
        } else {
            layoutName.setError(true);
        }
    }

    private void deleteLayout() {
        if (TidalConfig.deleteHudLayout(TidalConfig.activeHudLayout)) {
            TidalConfig.loadHudLayout(TidalConfig.activeHudLayout);
            clampSelection();
            updateLabels();
        }
    }

    private void selectNext() {
        var modules = TidalModules.all().stream()
                .filter(module -> module.implemented && module.group == TidalModule.Group.HUD)
                .toList();
        int index = modules.indexOf(selected);
        selected = modules.get((index + 1) % modules.size());
        selection.clear();
        selection.add(selected);
        clampSelection();
        updateLabels();
    }

    private void move(int dx, int dy) {
        Map<TidalModule, ElementState> before = captureStates(selection);
        int grid = TidalConfig.snapToGrid ? 8 : 1;
        for (Map.Entry<TidalModule, ElementState> entry : before.entrySet()) {
            TidalModule module = entry.getKey();
            if (module.locked) continue;
            ElementState state = entry.getValue();
            int x = state.x() + dx / 8 * grid;
            int y = state.y() + dy / 8 * grid;
            TidalHud.setPosition(module, x, y, width, height);
        }
        clampSelection();
        recordEdit(before);
        TidalConfig.save();
    }

    private void nextAnchor() {
        ElementState before = captureState(selected);
        TidalModule.Anchor[] anchors = TidalModule.Anchor.values();
        int next = (selected.anchor.ordinal() + 1) % anchors.length;
        TidalHud.setAnchor(selected, anchors[next], width, height);
        clampSelection();
        recordEdit(selected, before);
        updateLabels();
        TidalConfig.save();
    }

    private void updateLabels() {
        moduleButton.setMessage(Component.literal(selection.size() > 1
                ? "Selected: " + selection.size() + " elements"
                : "Selected: " + selected.name));
        snapButton.setMessage(Component.literal("Grid"));
        snapButton.setChecked(TidalConfig.snapToGrid);
        visibilityButton.setMessage(Component.literal(
                selected.enabled ? "Visible  On" : "Visible  Off"));
        anchorButton.setMessage(Component.literal(
                "Anchor  " + TidalUi.displayName(selected.anchor)));
        lockButton.setMessage(Component.literal(selected.locked ? "Locked" : "Unlocked"));
        backgroundToggle.setChecked(selected.backgroundOpacity > 0);
        layoutButton.setMessage(Component.literal("Next layout"));
        saveLayoutButton.setMessage(Component.literal("Save"));
        renameLayoutButton.setMessage(Component.literal("Rename"));
        deleteLayoutButton.setMessage(Component.literal("Delete"));
        boolean customLayout = !TidalConfig.isBuiltInHudLayout(TidalConfig.activeHudLayout);
        renameLayoutButton.active = customLayout;
        deleteLayoutButton.active = customLayout;
        if (undoButton != null) {
            undoButton.active = !undoHistory.isEmpty();
            redoButton.active = !redoHistory.isEmpty();
        }
        layoutPanelControls();
    }

    private ElementState captureState(TidalModule module) {
        return new ElementState(TidalHud.x(module, width), TidalHud.y(module, height),
                module.scale, module.anchor, module.normalizedPosition,
                module.normalizedX, module.normalizedY, module.enabled, module.locked,
                module.surfaceGroupId,
                module.backgroundColor, module.backgroundOpacity, module.accentColor,
                module.hudStyle);
    }

    private Map<TidalModule, ElementState> captureSurfaceAppearanceStates() {
        if (selected.surfaceGroupId == 0) return captureStates(List.of(selected));
        return captureStates(TidalModules.all().stream()
                .filter(module -> module.surfaceGroupId == selected.surfaceGroupId)
                .toList());
    }

    private void recordEdit(TidalModule module, ElementState before) {
        Map<TidalModule, ElementState> states = new LinkedHashMap<>();
        states.put(module, before);
        recordEdit(states);
    }

    private Map<TidalModule, ElementState> captureStates(Iterable<TidalModule> modules) {
        Map<TidalModule, ElementState> states = new LinkedHashMap<>();
        for (TidalModule module : modules) states.put(module, captureState(module));
        return states;
    }

    private void recordEdit(Map<TidalModule, ElementState> before) {
        Map<TidalModule, ElementState> after = captureStates(before.keySet());
        if (before.equals(after)) return;
        undoHistory.push(new Edit(new LinkedHashMap<>(before), after));
        while (undoHistory.size() > 64) undoHistory.removeLast();
        redoHistory.clear();
        updateLabels();
    }

    private void undo() {
        if (undoHistory.isEmpty()) return;
        Edit edit = undoHistory.pop();
        applyEdit(edit.before());
        redoHistory.push(edit);
        updateLabels();
    }

    private void redo() {
        if (redoHistory.isEmpty()) return;
        Edit edit = redoHistory.pop();
        applyEdit(edit.after());
        undoHistory.push(edit);
        updateLabels();
    }

    private void applyEdit(Map<TidalModule, ElementState> states) {
        for (Map.Entry<TidalModule, ElementState> entry : states.entrySet()) {
            TidalModule module = entry.getKey();
            ElementState state = entry.getValue();
            module.scale = state.scale();
            module.anchor = state.anchor();
            TidalHud.setPosition(module, state.x(), state.y(), width, height);
            module.normalizedPosition = state.normalizedPosition();
            module.normalizedX = state.normalizedX();
            module.normalizedY = state.normalizedY();
            module.enabled = state.enabled();
            module.locked = state.locked();
            module.surfaceGroupId = state.surfaceGroupId();
            module.backgroundColor = state.backgroundColor();
            module.backgroundOpacity = state.backgroundOpacity();
            module.accentColor = state.accentColor();
            module.hudStyle = state.hudStyle();
        }
        clampSelection();
        updateLabels();
        TidalConfig.save();
    }

    private void clampSelection() {
        for (TidalModule module : selection) {
            int x = clamp(TidalHud.x(module, width), 0,
                    Math.max(0, width - TidalHud.width(module)));
            int y = clamp(TidalHud.y(module, height), 0,
                    Math.max(0, height - TidalHud.height(module)));
            TidalHud.setPosition(module, x, y, width, height);
        }
    }

    private void mergeSelectedSurfaces() {
        if (selection.size() < 2) return;
        boolean oneMergedGroup = selection.stream()
                .map(module -> module.surfaceGroupId).distinct().count() == 1
                && selected.surfaceGroupId > 0;
        Set<Integer> mergedGroups = new LinkedHashSet<>();
        for (TidalModule module : selection) {
            if (module.surfaceGroupId > 0) mergedGroups.add(module.surfaceGroupId);
        }
        List<TidalModule> affected = new ArrayList<>();
        for (TidalModule module : TidalModules.all()) {
            if (selection.contains(module)
                    || (!oneMergedGroup && mergedGroups.contains(module.surfaceGroupId))) {
                affected.add(module);
            }
        }
        Map<TidalModule, ElementState> before = captureStates(affected);
        if (oneMergedGroup) {
            for (TidalModule module : selection) module.surfaceGroupId = 0;
        } else {
            int groupId = selected.surfaceGroupId;
            if (groupId == 0) {
                groupId = mergedGroups.stream().findFirst().orElseGet(this::nextSurfaceGroupId);
            }
            for (TidalModule module : TidalModules.all()) {
                if (!selection.contains(module) && !mergedGroups.contains(module.surfaceGroupId)) {
                    continue;
                }
                module.surfaceGroupId = groupId;
                module.backgroundColor = selected.backgroundColor;
                module.backgroundOpacity = selected.backgroundOpacity;
                module.accentColor = selected.accentColor;
                module.hudStyle = selected.hudStyle;
            }
        }
        recordEdit(before);
        TidalConfig.save();
    }

    private int clampGroupDelta(int delta, boolean horizontal) {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (Map.Entry<TidalModule, ElementState> entry : groupGestureStart.entrySet()) {
            if (entry.getKey().locked) continue;
            ElementState state = entry.getValue();
            int start = horizontal ? state.x() : state.y();
            int extent = horizontal ? TidalHud.width(entry.getKey())
                    : TidalHud.height(entry.getKey());
            min = Math.min(min, start);
            max = Math.max(max, start + extent);
        }
        int viewport = horizontal ? width : height;
        if (min == Integer.MAX_VALUE) return 0;
        return clamp(delta, -min, Math.max(-min, viewport - max));
    }

    private void updateGapLabel(int x, int y) {
        int elementWidth = TidalHud.width(selected);
        int elementHeight = TidalHud.height(selected);
        int right = x + elementWidth;
        int bottom = y + elementHeight;
        int horizontalGap = Integer.MAX_VALUE;
        int verticalGap = Integer.MAX_VALUE;
        for (TidalModule other : TidalModules.all()) {
            if (selection.contains(other) || !other.enabled || !other.implemented
                    || other.group != TidalModule.Group.HUD) continue;
            int otherX = TidalHud.x(other, width);
            int otherY = TidalHud.y(other, height);
            int otherRight = otherX + TidalHud.width(other);
            int otherBottom = otherY + TidalHud.height(other);
            if (y < otherBottom && bottom > otherY) {
                if (otherX >= right) horizontalGap = Math.min(horizontalGap, otherX - right);
                else if (otherRight <= x) horizontalGap = Math.min(horizontalGap, x - otherRight);
            }
            if (x < otherRight && right > otherX) {
                if (otherY >= bottom) verticalGap = Math.min(verticalGap, otherY - bottom);
                else if (otherBottom <= y) verticalGap = Math.min(verticalGap, y - otherBottom);
            }
        }
        if (horizontalGap == Integer.MAX_VALUE && verticalGap == Integer.MAX_VALUE) {
            gapLabel = "";
            return;
        }
        StringBuilder label = new StringBuilder("Gap");
        if (horizontalGap != Integer.MAX_VALUE) label.append("  ").append(horizontalGap).append(" px");
        if (verticalGap != Integer.MAX_VALUE) {
            if (horizontalGap != Integer.MAX_VALUE) label.append("  ·");
            label.append("  ").append(verticalGap).append(" px");
        }
        gapLabel = label.toString();
        gapLabelX = clamp(x, 8, Math.max(8, width - font.width(gapLabel) - 24));
        gapLabelY = clamp(y - 22, 8, Math.max(8, height - 24));
    }

    private int nextSurfaceGroupId() {
        return TidalModules.all().stream().mapToInt(module -> module.surfaceGroupId)
                .max().orElse(0) + 1;
    }

    private void propagateSurfaceAppearance() {
        if (selected.surfaceGroupId == 0) return;
        for (TidalModule module : TidalModules.all()) {
            if (module.surfaceGroupId != selected.surfaceGroupId) continue;
            module.backgroundColor = selected.backgroundColor;
            module.backgroundOpacity = selected.backgroundOpacity;
            module.accentColor = selected.accentColor;
            module.hudStyle = selected.hudStyle;
        }
    }

    private static String colorName(int color) {
        if (color == TidalTheme.PRIMARY) return "Primary";
        if (color == TidalTheme.SECONDARY) return "Secondary";
        if (color == TidalTheme.ACCENT) return "Accent";
        if (color == TidalTheme.SUCCESS) return "Green";
        if (color == TidalTheme.WARNING) return "Amber";
        if (color == TidalTheme.ERROR) return "Red";
        if (color == TidalTheme.SURFACE) return "Surface";
        if (color == TidalTheme.BACKGROUND) return "Background";
        if (color == TidalTheme.INTERACTIVE) return "Interactive";
        if (color == TidalTheme.ELEVATED) return "Elevated";
        return "Custom";
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (contextMenuOpen) {
            if (event.button() == 0) {
                int menuWidth = 136;
                int itemHeight = 26;
                int action = (int) ((event.y() - contextMenuY) / itemHeight);
                if (event.x() >= contextMenuX && event.x() < contextMenuX + menuWidth
                        && action >= 0 && action < 5) {
                    switch (action) {
                        case 0 -> selectAll();
                        case 1 -> clearSelection();
                        case 2 -> lockSelection();
                        case 3 -> hideSelection();
                        case 4 -> resetSelection();
                    }
                }
            }
            contextMenuOpen = false;
            if (event.button() == 0) return true;
        }
        if (event.button() == 1) {
            TidalModule hit = findEnabledElement(event.x(), event.y());
            boolean outsidePanel = event.x() < panelX || event.x() > panelX + panelWidth()
                    || event.y() < panelY || event.y() > panelY + expandedPanelHeight();
            if (hit == null && !contains(selected, event.x(), event.y()) && outsidePanel) {
                dragSelecting = true;
                dragSelectStartX = dragSelectEndX = (int) event.x();
                dragSelectStartY = dragSelectEndY = (int) event.y();
                selection.clear();
                updateLabels();
                return true;
            }
            if (hit != null) {
                if (!selection.contains(hit)) {
                    selection.clear();
                    selection.add(hit);
                    selected = hit;
                }
                contextMenuOpen = true;
                contextMenuX = (int) event.x();
                contextMenuY = (int) event.y();
                updateLabels();
                return true;
            }
        }
        if (event.button() == 0 && scaleSlider.visible
                && scaleSlider.isMouseOver(event.x(), event.y())) {
            TidalSounds.playClick(scaleSlider);
            scaleDragging = true;
            scaleGestureStart = captureState(selected);
            scaleSlider.setDragging(true);
            scaleSlider.setValueFromX(event.x());
            return true;
        }
        if (event.button() == 0) {
            clampSelection();
            clampPanelPosition();
            int panelHeight = panelCollapsed ? 42 : expandedPanelHeight();
            int panelWidth = panelWidth();
            boolean inPanel = event.x() >= panelX && event.x() <= panelX + panelWidth
                    && event.y() >= panelY && event.y() <= panelY + panelHeight;
            boolean inHeader = inPanel && event.y() <= panelY + 40;
            int clickedTab = panelCollapsed ? -1 : sectionTabAt(event.x(), event.y());
            if (clickedTab >= 0) {
                sectionPressProgress[clickedTab] = 1.0f;
                activeSection = PanelSection.values()[clickedTab];
                panelScrollOffset = 0;
                layoutPanelControls();
                return true;
            }
            if (inHeader && !collapseButton.isMouseOver(event.x(), event.y())
                    && !undoButton.isMouseOver(event.x(), event.y())
                    && !redoButton.isMouseOver(event.x(), event.y())) {
                panelDragging = true;
                panelDragOffsetX = event.x() - panelX;
                panelDragOffsetY = event.y() - panelY;
                return true;
            }
            if (!panelCollapsed && opacitySlider.visible
                    && opacitySlider.isMouseOver(event.x(), event.y())) {
                opacityDragging = true;
                opacitySlider.setDragging(true);
                opacityGestureStart = captureSurfaceAppearanceStates();
            }
            if (super.mouseClicked(event, doubleClick)) return true;

            if (inPanel) return true;
            if (!selected.locked && handleContains(event.x(), event.y())) {
                selection.clear();
                selection.add(selected);
                resizing = true;
                gestureStart = captureState(selected);
                groupGestureStart = null;
                gapLabel = "";
                resizeStartX = event.x();
                resizeStartY = event.y();
                resizeStartScale = selected.scale;
                return true;
            }
            TidalModule hit = findEnabledElement(event.x(), event.y());
            if (hit == null && contains(selected, event.x(), event.y())) hit = selected;
            if (hit != null) {
                if (InputConstants.isKeyDown(minecraft.getWindow(), GLFW.GLFW_KEY_LEFT_SHIFT)
                        || InputConstants.isKeyDown(minecraft.getWindow(),
                        GLFW.GLFW_KEY_RIGHT_SHIFT)) selection.add(hit);
                else if (!selection.contains(hit)) {
                    selection.clear();
                    selection.add(hit);
                }
                selected = hit;
                updateLabels();
                dragging = !selected.locked;
                gestureStart = captureState(selected);
                groupGestureStart = captureStates(selection);
                gapLabel = "";
                dragOffsetX = event.x() - TidalHud.x(selected, width);
                dragOffsetY = event.y() - TidalHud.y(selected, height);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (dragSelecting && event.button() == 0) {
            dragSelectEndX = (int) event.x();
            dragSelectEndY = (int) event.y();
            return true;
        }
        if (panelDragging && event.button() == 0) {
            panelX = (int) Math.round(event.x() - panelDragOffsetX);
            panelY = (int) Math.round(event.y() - panelDragOffsetY);
            clampPanelPosition();
            layoutPanelControls();
            return true;
        }
        if (opacityDragging && event.button() == 0) {
            opacitySlider.setValueFromX(event.x());
            return true;
        }
        if (scaleDragging && event.button() == 0) {
            scaleSlider.setValueFromX(event.x());
            return true;
        }
        if (resizing && event.button() == 0) {
            double change = ((event.x() - resizeStartX) + (event.y() - resizeStartY)) / 2.0;
            selected.scale = clamp(resizeStartScale + (float) (change / 100.0), 0.5f, 2.0f);
            clampSelection();
            updateLabels();
            return true;
        }
        if (dragging && event.button() == 0) {
            int grid = TidalConfig.snapToGrid ? 8 : 1;
            int x = snapAndClamp(event.x() - dragOffsetX, grid,
                    Math.max(0, width - TidalHud.width(selected)));
            int y = snapAndClamp(event.y() - dragOffsetY, grid,
                    Math.max(0, height - TidalHud.height(selected)));
            snapToEdges(selected, x, y);
            ElementState selectedOrigin = groupGestureStart.get(selected);
            int moveX = clampGroupDelta(snapX - selectedOrigin.x(), true);
            int moveY = clampGroupDelta(snapY - selectedOrigin.y(), false);
            for (Map.Entry<TidalModule, ElementState> entry : groupGestureStart.entrySet()) {
                TidalModule module = entry.getKey();
                if (module.locked) continue;
                ElementState origin = entry.getValue();
                TidalHud.setPosition(module, origin.x() + moveX, origin.y() + moveY,
                        width, height);
            }
            updateGapLabel(TidalHud.x(selected, width), TidalHud.y(selected, height));
            return true;
        }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragSelecting && event.button() == 0) {
            dragSelecting = false;
            dragSelectEndX = (int) event.x();
            dragSelectEndY = (int) event.y();
            int left = Math.min(dragSelectStartX, dragSelectEndX);
            int top = Math.min(dragSelectStartY, dragSelectEndY);
            int right = Math.max(dragSelectStartX, dragSelectEndX);
            int bottom = Math.max(dragSelectStartY, dragSelectEndY);
            selection.clear();
            for (TidalModule module : TidalModules.all()) {
                if (!module.enabled || !module.implemented
                        || module.group != TidalModule.Group.HUD) continue;
                int x = TidalHud.x(module, width);
                int y = TidalHud.y(module, height);
                int elementRight = x + TidalHud.width(module);
                int elementBottom = y + TidalHud.height(module);
                if (elementRight >= left && x <= right
                        && elementBottom >= top && y <= bottom) selection.add(module);
            }
            if (!selection.isEmpty()) selected = selection.iterator().next();
            updateLabels();
            TidalConfig.save();
            return true;
        }
        if (panelDragging && event.button() == 0) {
            panelDragging = false;
            return true;
        }
        if (opacityDragging && event.button() == 0) {
            opacityDragging = false;
            opacitySlider.setDragging(false);
            opacitySlider.resetPressSound();
            if (opacityGestureStart != null) recordEdit(opacityGestureStart);
            opacityGestureStart = null;
            TidalConfig.save();
            return true;
        }
        if (scaleDragging && event.button() == 0) {
            scaleDragging = false;
            scaleSlider.setDragging(false);
            scaleSlider.resetPressSound();
            if (scaleGestureStart != null) recordEdit(selected, scaleGestureStart);
            scaleGestureStart = null;
            TidalConfig.save();
            return true;
        }
        if ((dragging || resizing) && event.button() == 0) {
            dragging = false;
            resizing = false;
            guideX = guideY = -1;
            if (groupGestureStart != null) recordEdit(groupGestureStart);
            else if (gestureStart != null) recordEdit(selected, gestureStart);
            gestureStart = null;
            groupGestureStart = null;
            gapLabel = "";
            TidalConfig.save();
            return true;
        }
        return super.mouseReleased(event);
    }

    private void selectAll() {
        selection.clear();
        for (TidalModule module : TidalModules.all()) {
            if (module.implemented && module.group == TidalModule.Group.HUD
                    && module.enabled) selection.add(module);
        }
        if (!selection.isEmpty()) selected = selection.iterator().next();
        updateLabels();
    }

    private void clearSelection() {
        selection.clear();
        updateLabels();
    }

    private void lockSelection() {
        for (TidalModule module : selection) module.locked = !module.locked;
        TidalConfig.save();
        updateLabels();
    }

    private void hideSelection() {
        for (TidalModule module : selection) module.enabled = false;
        TidalConfig.save();
        updateLabels();
    }

    private void resetSelection() {
        for (TidalModule module : selection) {
            TidalHud.setPosition(module, 12, 12, width, height);
            module.scale = 1.0f;
        }
        TidalConfig.save();
        updateLabels();
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        boolean control = InputConstants.isKeyDown(minecraft.getWindow(),
                GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(minecraft.getWindow(),
                GLFW.GLFW_KEY_RIGHT_CONTROL);
        if (control && event.key() == GLFW.GLFW_KEY_A) {
            selectAll();
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (contextMenuOpen) {
                contextMenuOpen = false;
                return true;
            }
            clearSelection();
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_DELETE) {
            hideSelection();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount,
                                 double verticalAmount) {
        int panelHeight = panelCollapsed ? 42 : expandedPanelHeight();
        int panelWidth = panelWidth();
        if (!panelCollapsed && mouseX >= panelX && mouseX <= panelX + panelWidth
                && mouseY >= panelY && mouseY <= panelY + panelHeight) {
            int bodyTop = panelY + CONTENT_TOP;
            int bodyBottom = panelY + panelBodyBottom(panelHeight);
            if (mouseY >= bodyTop && mouseY <= bodyBottom) {
                int maxScroll = maxPanelScroll(panelHeight);
                panelScrollOffset = clamp(panelScrollOffset
                        + (verticalAmount < 0 ? 24 : -24), 0, maxScroll);
                layoutPanelControls();
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private static int snapAndClamp(double position, int grid, int max) {
        int rounded = (int) Math.round(position);
        if (grid > 1) rounded = Math.round((float) rounded / grid) * grid;
        return clamp(rounded, 0, max);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private TidalModule findEnabledElement(double mouseX, double mouseY) {
        var modules = TidalModules.all();
        for (int i = modules.size() - 1; i >= 0; i--) {
            TidalModule module = modules.get(i);
            if (!module.enabled || !module.implemented
                    || module.group != TidalModule.Group.HUD) {
                continue;
            }
            if (contains(module, mouseX, mouseY)) return module;
        }
        return null;
    }

    private boolean contains(TidalModule module, double mouseX, double mouseY) {
        int x = TidalHud.x(module, width);
        int y = TidalHud.y(module, height);
        return mouseX >= x && mouseX <= x + TidalHud.width(module)
                && mouseY >= y && mouseY <= y + TidalHud.height(module);
    }

    private boolean handleContains(double mouseX, double mouseY) {
        int right = TidalHud.x(selected, width) + TidalHud.width(selected);
        int bottom = TidalHud.y(selected, height) + TidalHud.height(selected);
        return mouseX >= right - 12 && mouseX <= right
                && mouseY >= bottom - 12 && mouseY <= bottom;
    }

    private void snapToEdges(TidalModule moving, int proposedX, int proposedY) {
        snapX = proposedX;
        snapY = proposedY;
        guideX = guideY = -1;
        if (!TidalConfig.snapToEdges) return;
        bestSnapX = bestSnapY = 7;
        considerXSnap(proposedX, 0, 0);
        considerXSnap(proposedX, Math.max(0, width - TidalHud.width(moving)), width);
        considerYSnap(proposedY, 0, 0);
        considerYSnap(proposedY, Math.max(0, height - TidalHud.height(moving)), height);
        for (TidalModule other : TidalModules.all()) {
            if (selection.contains(other) || !other.enabled || !other.implemented
                    || other.group != TidalModule.Group.HUD) continue;
            int x = TidalHud.x(other, width);
            int y = TidalHud.y(other, height);
            considerXSnap(proposedX, x, x);
            considerXSnap(proposedX, x + TidalHud.width(other),
                    x + TidalHud.width(other));
            considerXSnap(proposedX, x - TidalHud.width(moving), x);
            considerXSnap(proposedX,
                    x + TidalHud.width(other) - TidalHud.width(moving),
                    x + TidalHud.width(other));
            considerYSnap(proposedY, y, y);
            considerYSnap(proposedY, y + TidalHud.height(other),
                    y + TidalHud.height(other));
            considerYSnap(proposedY, y - TidalHud.height(moving), y);
            considerYSnap(proposedY,
                    y + TidalHud.height(other) - TidalHud.height(moving),
                    y + TidalHud.height(other));
        }
    }

    private void considerXSnap(int proposed, int target, int guide) {
        int distance = Math.abs(proposed - target);
        if (distance < bestSnapX) {
            bestSnapX = distance;
            snapX = target;
            guideX = guide;
        }
    }

    private void considerYSnap(int proposed, int target, int guide) {
        int distance = Math.abs(proposed - target);
        if (distance < bestSnapY) {
            bestSnapY = distance;
            snapY = target;
            guideY = guide;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        clampSelection();
        clampPanelPosition();
        TidalHud.renderEditorPreview(graphics, selected);

        int panelWidth = panelWidth();
        int panelHeight = panelCollapsed ? 42 : expandedPanelHeight();
        TidalUi.drawAsset(graphics, "tidal/ui/polyglass_hud_studio_drawer",
                panelX, panelY, panelWidth, panelHeight, 0xFFFFFFFF,
                "hud-inspector-drawer", false, false, false);
        drawPanelScrollbar(graphics, panelWidth, panelHeight);
        TidalUi.strongLabel(graphics, font, "HUD EDITOR", panelX + 12, panelY + 10,
                TidalUi.PRIMARY);
        if (!panelCollapsed) {
            TidalUi.label(graphics, font, panelDragging ? "Drag panel to reposition"
                            : dragging ? "Release to place"
                            : resizing ? "Release to finish resizing"
                            : "Shift-click to group · drag to move",
                    panelX + 12, panelY + 35, TidalUi.SECONDARY);
            drawSectionTabs(graphics, mouseX, mouseY);
            if (activeSection == PanelSection.LAYOUT) {
                int labelY = panelY + 114 - panelScrollOffset;
                int bodyBottom = panelY + panelBodyBottom(panelHeight);
                if (labelY >= panelY + CONTENT_TOP
                        && labelY + font.lineHeight <= bodyBottom) {
                    TidalUi.label(graphics, font,
                            TidalUi.fitText(font, "Active layout · " + TidalConfig.activeHudLayout,
                                    contentWidth),
                            panelX + contentX, labelY, TidalUi.SECONDARY);
                }
            }

        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        for (TidalModule module : selection) {
            int selectionX = TidalHud.x(module, width);
            int selectionY = TidalHud.y(module, height);
            TidalUi.drawAsset(graphics, "borders/focus-ring-r7",
                    selectionX - 2, selectionY - 2, TidalHud.width(module) + 4,
                    TidalHud.height(module) + 4,
                    TidalUi.withAlpha(TidalTheme.ACCENT,
                            dragging ? Math.round(TidalConfig.hudDragOpacity * 255) : 230),
                    "hud-selection", false, false, false);
        }
        boolean pointerOverPanel = mouseX >= panelX && mouseX <= panelX + panelWidth
                && mouseY >= panelY && mouseY <= panelY + panelHeight;
        TidalModule hovered = pointerOverPanel ? null : findEnabledElement(mouseX, mouseY);
        if (hovered != null && !selection.contains(hovered)) {
            int hoveredX = TidalHud.x(hovered, width);
            int hoveredY = TidalHud.y(hovered, height);
            TidalUi.drawAsset(graphics, "borders/focus-ring-r7",
                    hoveredX - 2, hoveredY - 2, TidalHud.width(hovered) + 4,
                    TidalHud.height(hovered) + 4);
        }

        int x = TidalHud.x(selected, width);
        int y = TidalHud.y(selected, height);
        int right = x + TidalHud.width(selected);
        int bottom = y + TidalHud.height(selected);
        if (resizing || handleContains(mouseX, mouseY)) {
            String resizeKnob = resizing ? "controls/knob-pressed" : "controls/knob-hover";
            TidalUi.drawAsset(graphics, resizeKnob, right - 10, bottom - 10, 8, 8);
        }
        if (!gapLabel.isEmpty()) {
            int labelWidth = font.width(gapLabel) + 16;
            TidalUi.panel(graphics, gapLabelX, gapLabelY, labelWidth, 20,
                    TidalUi.withAlpha(TidalTheme.ELEVATED, 0xF0), 6);
            TidalUi.label(graphics, font, gapLabel, gapLabelX + 8, gapLabelY + 6,
                    TidalTheme.PRIMARY);
        }
        if (dragSelecting) {
            int left = Math.min(dragSelectStartX, dragSelectEndX);
            int top = Math.min(dragSelectStartY, dragSelectEndY);
            int dragRight = Math.max(dragSelectStartX, dragSelectEndX);
            int dragBottom = Math.max(dragSelectStartY, dragSelectEndY);
            graphics.fill(left, top, dragRight, top + 1, TidalTheme.ACCENT);
            graphics.fill(left, dragBottom - 1, dragRight, dragBottom, TidalTheme.ACCENT);
            graphics.fill(left, top, left + 1, dragBottom, TidalTheme.ACCENT);
            graphics.fill(dragRight - 1, top, dragRight, dragBottom, TidalTheme.ACCENT);
            graphics.fill(left + 1, top + 1, dragRight - 1, dragBottom - 1,
                    TidalUi.withAlpha(TidalTheme.ACCENT, 24));
        }
        if (contextMenuOpen) {
            int menuWidth = 136;
            int itemHeight = 26;
            TidalUi.drawAsset(graphics, "tidal/ui/polyglass_card",
                    contextMenuX, contextMenuY, menuWidth, itemHeight * 5,
                    0xFFFFFFFF, "hud-context-menu", false, false, false);
            String[] items = {"Select all", "Clear selection", "Toggle lock",
                    "Hide selected", "Reset position"};
            for (int i = 0; i < items.length; i++) {
                int itemY = contextMenuY + i * itemHeight;
                boolean menuHovered = mouseX >= contextMenuX
                        && mouseX < contextMenuX + menuWidth
                        && mouseY >= itemY && mouseY < itemY + itemHeight;
                if (menuHovered) graphics.fill(contextMenuX + 4, itemY + 2,
                        contextMenuX + menuWidth - 4, itemY + itemHeight - 2,
                        TidalUi.withAlpha(TidalTheme.ACCENT, 48));
                TidalUi.label(graphics, font, items[i],
                        contextMenuX + 10, itemY + 8, TidalUi.PRIMARY);
            }
        }
        String selectionHint = "Ctrl+A select all · Esc clear · Del hide";
        int hintWidth = Math.min(Math.max(1, width - 16), font.width(selectionHint) + 16);
        int hintX = 8;
        int hintY = height - 28;
        TidalUi.panel(graphics, hintX, hintY, hintWidth, 20,
                TidalUi.withAlpha(TidalTheme.BACKGROUND, 224), 6);
        TidalUi.label(graphics, font, selectionHint,
                hintX + 8, hintY + 6, TidalTheme.SECONDARY);
        if (TidalModules.all().stream().noneMatch(module ->
                module.implemented && module.group == TidalModule.Group.HUD
                        && module.enabled)) {
            TidalUi.centeredLabel(graphics, font, "No HUD elements enabled",
                    width / 2, height / 2 - 18, TidalUi.SECONDARY);
            TidalUi.centeredLabel(graphics, font, "Enable an element in Modules",
                    width / 2, height / 2 + 4, TidalUi.MUTED);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                  float delta) {
        if (minecraft.level == null) {
            super.extractBackground(graphics, mouseX, mouseY, delta);
            return;
        }
        // The world remains visible; the HUD editor surface provides the only glass tint.
        minecraft.gui.hud.extractDeferredSubtitles();
    }

    private int sectionTabWidth() {
        return Math.max(1, (contentWidth - 12) / PanelSection.values().length);
    }

    private int sectionTabAt(double mouseX, double mouseY) {
        int tabY = panelY + SECTION_TAB_Y;
        if (mouseY < tabY || mouseY >= tabY + SECTION_TAB_HEIGHT) return -1;
        int offsetX = (int) mouseX - panelX - contentX;
        if (offsetX < 0 || offsetX >= contentWidth) return -1;
        int stride = sectionTabWidth() + 4;
        int index = offsetX / stride;
        return index < PanelSection.values().length && offsetX % stride < sectionTabWidth()
                ? index : -1;
    }

    private void drawSectionTabs(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        String[] labels = {"Element", "Position", "Style", "Layouts"};
        int tabWidth = sectionTabWidth();
        int tabY = panelY + SECTION_TAB_Y;
        int activeIndex = activeSection.ordinal();
        for (int i = 0; i < labels.length; i++) {
            int tabX = panelX + contentX + i * (tabWidth + 4);
            boolean active = i == activeIndex;
            boolean hovered = mouseX >= tabX && mouseX < tabX + tabWidth
                    && mouseY >= tabY && mouseY < tabY + SECTION_TAB_HEIGHT;
            int color = active ? TidalUi.PRIMARY
                    : hovered ? TidalUi.SECONDARY : TidalUi.LABEL;
            sectionHoverProgress[i] = TidalMotion.approach(sectionHoverProgress[i],
                    hovered ? 1.0f : 0.0f, 14.0f);
            sectionActiveProgress[i] = TidalMotion.approach(sectionActiveProgress[i],
                    active ? 1.0f : 0.0f, 12.0f);
            sectionPressProgress[i] = TidalMotion.approach(sectionPressProgress[i],
                    0.0f, 22.0f);
            if (sectionActiveProgress[i] > 0.01f) {
                TidalUi.drawAsset(graphics, "tidal/ui/nav_pill_active", tabX,
                        tabY + 1, tabWidth, SECTION_TAB_HEIGHT - 2,
                        TidalUi.withAlpha(0xFFFFFFFF,
                                Math.round(sectionActiveProgress[i] * 255)),
                        "hud-inspector-pill", active, hovered,
                        sectionPressProgress[i] > 0.01f);
            }
            if (!active && (sectionHoverProgress[i] > 0.01f
                    || sectionPressProgress[i] > 0.01f)) {
                String texture = sectionPressProgress[i] > 0.01f
                        ? "components/button_pressed" : "components/button_hover";
                TidalUi.drawAsset(graphics, texture, tabX, tabY + 1, tabWidth,
                        SECTION_TAB_HEIGHT - 2,
                        TidalUi.withAlpha(0xFFFFFFFF, Math.round(Math.max(
                                sectionHoverProgress[i], sectionPressProgress[i]) * 180)),
                        "hud-inspector-pill", active, true,
                        sectionPressProgress[i] > 0.01f);
            }
            TidalUi.centeredLabel(graphics, font, labels[i], tabX + tabWidth / 2,
                    tabY + 7, color);
        }
    }

    private void drawPanelScrollbar(GuiGraphicsExtractor graphics, int panelWidth,
                                    int panelHeight) {
        int maxScroll = maxPanelScroll(panelHeight);
        int trackTop = panelY + CONTENT_TOP;
        int trackHeight = panelBodyBottom(panelHeight) - CONTENT_TOP;
        if (maxScroll == 0 || trackHeight <= 0) return;
        int thumbHeight = Math.min(trackHeight,
                Math.max(14, trackHeight * trackHeight / (trackHeight + maxScroll)));
        int thumbY = trackTop + (trackHeight - thumbHeight)
                * panelScrollOffset / maxScroll;
        int x = panelX + panelWidth - 5;
        graphics.fill(x, trackTop, x + 2, trackTop + trackHeight,
                TidalUi.withAlpha(TidalUi.SECONDARY, 70));
        graphics.fill(x, thumbY, x + 2, thumbY + thumbHeight, TidalUi.ACCENT);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        dragging = false;
        resizing = false;
        TidalConfig.save();
        TidalSounds.stopAmbient();
        minecraft.gui.setScreen(parent);
    }
}
