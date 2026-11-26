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

import cc.tidal.tidal.graphine.GraphineComposer;
import cc.tidal.tidal.graphine.GraphineIconProvider;
import cc.tidal.tidal.graphine.GraphineIconRegistry;
import cc.tidal.tidal.graphine.GraphineNavigationHistory;

import dev.tidal.graphine.core.Graphine;
import dev.tidal.graphine.draw.DrawContext;
import dev.tidal.graphine.draw.DrawList;
import dev.tidal.graphine.ui.Constraints;
import dev.tidal.graphine.ui.GraphineNode;
import dev.tidal.graphine.ui.GraphineWindowMetrics;
import dev.tidal.graphine.ui.UiRoot;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

public final class TidalScreen extends Screen {
    private enum Tab {
        HUD, MODULES, MODULE_DETAIL, MODS, COSMETICS, SETTINGS,
        PROFILES, KEYBINDS, THEMES, PREFERENCES
    }

    private enum CosmeticsSection {
        SKIN("Equipped Skin"), CONTROLS("In-game Controls");

        private final String label;

        CosmeticsSection(String label) {
            this.label = label;
        }
    }

    private enum SettingsSection {
        GENERAL("General"), GRAPHICS("Graphics"), INPUT("Input");

        private final String label;

        SettingsSection(String label) {
            this.label = label;
        }

    }

    private enum HudSection {
        ELEMENTS("Elements"), LAYOUTS("Layouts"), APPEARANCE("Appearance");

        private final String label;

        HudSection(String label) {
            this.label = label;
        }
    }

    private enum ModuleFilter {
        ALL("All"), FAVORITES("Favorites"), HUD_INFO("HUD & Information"), COMBAT("Combat"), PLAYER("Player"),
        WORLD("World"), VISUALS("Visuals"), MOVEMENT("Movement"),
        PERFORMANCE("Performance");

        private final String label;

        ModuleFilter(String label) {
            this.label = label;
        }
    }

    private enum ModFilter {
        ALL("All Mods"), FAVORITES("Favorites"), CONFIGURABLE("Configurable"),
        RUNTIME_TOGGLE("Runtime Toggle");

        private final String label;

        ModFilter(String label) {
            this.label = label;
        }
    }

    private static final SettingsSection[] SETTINGS_SECTIONS = {
            SettingsSection.GENERAL, SettingsSection.GRAPHICS, SettingsSection.INPUT
    };
    private static final int HEADER_TOP = 12;
    private static final int HEADER_HEIGHT = 24;
    private static final int HEADER_RIGHT_INSET = 10;
    private static final int HEADER_GAP = 8;
    private static final int SEARCH_MIN_WIDTH = 72;
    private static final int GRID_INSET = 10;
    private static final int GRID_GAP = 8;
    private static final int CARD_HEIGHT = 56;
    private static final int ROW_PITCH = 64;
    private static final int FOOTER_HEIGHT = 30;
    private static final int FOOTER_CONTROL_HEIGHT = 24;
    private static final int FOOTER_CONTROL_GAP = 6;
    private static final int FOOTER_INSET = 10;
    private static final int PAGER_BUTTON_WIDTH = 24;
    private static final int INSPECTOR_INSET = 12;
    private static final int CROSSHAIR_SETTINGS_TOP = 80;
    private static final int CROSSHAIR_SETTINGS_CONTENT_HEIGHT = 218;
    private static final int INSPECTOR_SETTINGS_FOOTER = 60;
    private static final long TRANSITION_MILLIS = TidalTheme.Motion.MENU_DURATION_MILLIS;
    private static final float TRANSITION_SCALE = 0.985f;
    private static final float TRANSITION_OFFSET_Y = 3.0f;
    private static TidalModule selectedForRender;
    private static Tab lastTab = Tab.MODULES;
    private static HudSection lastHudSection = HudSection.ELEMENTS;
    private static CosmeticsSection lastCosmeticsSection = CosmeticsSection.SKIN;
    private static SettingsSection lastSettingsSection = SettingsSection.GENERAL;
    private static ModuleFilter lastModuleFilter = ModuleFilter.ALL;
    private static ModFilter lastModFilter = ModFilter.ALL;

    private Tab tab = lastTab;
    private final GraphineNavigationHistory<Tab> graphineNavigation =
            new GraphineNavigationHistory<>(tab);
    private final String pageMotionId =
            "tidal-page-" + Integer.toHexString(System.identityHashCode(this));
    private final List<TidalModule> implementedModules = new ArrayList<>();
    private final List<TidalModManager.ModEntry> installedMods = new ArrayList<>();
    private final List<GridEntry> entries = new ArrayList<>();
    private final List<TidalUi.ModuleRow> moduleCards = new ArrayList<>();
    private final List<TidalUi.InstalledModRow> modCards = new ArrayList<>();
    private final List<TidalUi.ActionButton> sidebarButtons = new ArrayList<>();
    private final List<TidalUi.ActionButton> contextButtons = new ArrayList<>();
    private final List<AbstractWidget> settingsControls = new ArrayList<>();
    private final List<AbstractWidget> modulePreferenceControls = new ArrayList<>();
    private final List<AbstractWidget> hudControls = new ArrayList<>();
    private final List<TidalUi.ActionButton> mainNavigationButtons = new ArrayList<>();
    private final List<AbstractWidget> cosmeticsControls = new ArrayList<>();
    private TidalUi.SearchField search;
    private TidalUi.ActionButton closeButton;
    private TidalUi.ActionButton pageBackButton;
    private TidalUi.ActionButton pageForwardButton;
    private TidalUi.CheckOption crosshairOutlineControl;
    private TidalUi.CheckOption dynamicGapControl;
    private TidalUi.ActionButton galleryButton;
    private TidalUi.ActionButton hudToggleButton;
    private TidalUi.ActionButton editHudButton;
    private TidalUi.ActionButton resetButton;
    private TidalUi.ActionButton modsExportButton;
    private TidalUi.CheckOption fpsBoostControl;
    private TidalUi.ActionButton zoomOutButton;
    private TidalUi.ActionButton zoomInButton;
    private TidalUi.CheckOption enableAquaCosmeticsControl;
    private TidalUi.CheckOption equippedSkinIntegrationControl;
    private TidalUi.ActionButton previousButton;
    private TidalUi.ActionButton nextButton;
    private Inspector inspector;
    private TidalModule selected;
    private TidalModule detailModule;
    private SettingsSection settingsSection = lastSettingsSection;
    private HudSection hudSection = lastHudSection;
    private CosmeticsSection cosmeticsSection = lastCosmeticsSection;
    private ModuleFilter moduleFilter = lastModuleFilter;
    private ModFilter modFilter = lastModFilter;
    private String searchValue = "";
    private TidalModule keybindCapturing;
    private String keybindFilter = "";
    private String footerPageLabel = "";
    private boolean capturingKey;
    private boolean inspectorOpen;
    private int modulePreferenceScrollOffset;
    private Screen returnScreen;
    private int page;
    private int pageCount = 1;
    private TidalModule bindingTarget;
    private int menuX;
    private int menuY;
    private int menuWidth;
    private int menuHeight;
    private int sidebarWidth;
    private int sidebarScrollOffset;
    private int settingsScrollOffset;
    private int gridX;
    private int gridY;
    private int gridWidth;
    private int gridHeight;
    private int columns;
    private int rowsPerPage;
    private int modRowsPerPage;
    private int footerY;
    private int footerControlY;
    private int pagerLabelX;
    private int pagerLabelWidth;
    private long openedAt = TidalUi.nowMillis();
    private long closingAt;
    private int pageDirection = 1;
    private UUID profileSkinOwner;
    private Identifier profileSkinTexture;
    private float previewRotation;
    private int previewZoom = 60;
    private boolean draggingSkinPreview;
    private int skinPreviewX;
    private int skinPreviewY;
    private int skinPreviewWidth;
    private int skinPreviewHeight;
    private UiRoot graphineUiRoot;
    private GraphineWindowNode graphineWindowNode;
    private int graphineViewportWidthPx;
    private int graphineViewportHeightPx;
    private float graphineDensity = -1f;
    private float renderUiScale = 1f;
    private float renderTransitionScale = 1f;
    private float renderTransitionOffsetY;
    private float renderPageSlide;
    private ComposerPointerAction composerPointerAction = ComposerPointerAction.NONE;
    private MouseButtonEvent composerMouseEvent;
    private boolean composerDoubleClick;
    private double composerDeltaX;
    private double composerDeltaY;
    private double composerMouseX;
    private double composerMouseY;
    private double composerScrollX;
    private double composerScrollY;
    private KeyEvent composerKeyEvent;
    private CharacterEvent composerCharacterEvent;
    private boolean composerInputHandled;
    private boolean composerInputDispatched;

    private enum ComposerPointerAction { NONE, DOWN, DRAG, UP, SCROLL }

    private record GridEntry(TidalModule module, int row, int column) {}

    public TidalScreen() {
        this((Screen) null);
    }

    TidalScreen(Screen returnScreen) {
        this(lastTab, "", null, true);
        this.returnScreen = returnScreen;
    }

    static TidalScreen settingsScreen() {
        return new TidalScreen(Tab.SETTINGS, "", null, true);
    }

    private TidalScreen(Tab initialTab, String initialSearch, TidalModule initialSelection) {
        this(initialTab, initialSearch, initialSelection, false);
    }

    private TidalScreen(Tab initialTab, String initialSearch, TidalModule initialSelection,
                        Screen returnScreen) {
        this(initialTab, initialSearch, initialSelection, false);
        this.returnScreen = returnScreen;
    }

    private TidalScreen(Tab initialTab, String initialSearch, TidalModule initialSelection,
                        boolean resetNavigation) {
        super(Component.literal("Tidal"));
        if (resetNavigation) graphineNavigation.clear();
        tab = initialTab;
        searchValue = initialSearch;
        selected = initialSelection;
    }

    static TidalModule selectedModule() {
        return selectedForRender;
    }

    @Override
    protected void init() {
        searchValue = search == null ? searchValue : search.getValue();
        TidalModManager.initialize();
        clearWidgets();
        moduleCards.clear();
        modCards.clear();
        modulePreferenceControls.clear();
        sidebarButtons.clear();
        contextButtons.clear();
        mainNavigationButtons.clear();
        settingsControls.clear();
        hudControls.clear();
        settingsControlSections.clear();
        calculateLayout();
        configureGraphineUiRoot();
        createHeaderWidgets();
        createContextNavigation();
        createSidebarWidgets();
        createGridWidgets();
        createFooterWidgets();
        inspector = addRenderableWidget(new Inspector());
        createModulePreferenceControls();
        refreshContent();
    }

    private void configureGraphineUiRoot() {
        GraphineWindowMetrics metrics = new GraphineWindowMetrics(
                menuWidth, menuHeight, menuWidth, menuHeight, menuWidth, menuHeight,
                Math.min(sidebarWidth, menuWidth), 48f);
        if (graphineUiRoot == null) {
            graphineWindowNode = new GraphineWindowNode();
            graphineUiRoot = new UiRoot(graphineWindowNode, metrics);
            graphineUiRoot.setVisible(true);
        } else {
            graphineUiRoot.setMetrics(metrics);
            graphineUiRoot.requestLayout();
        }
    }

    private void prepareGraphineUiRoot(GuiGraphicsExtractor graphics, float uiScale,
                                       float progress, float pageSlide) {
        float scaleX = (float) LiquidGlassAssets.deviceScaleX();
        float scaleY = (float) LiquidGlassAssets.deviceScaleY();
        int viewportWidthPx = Math.max(1, Math.round(graphics.guiWidth() * scaleX));
        int viewportHeightPx = Math.max(1, Math.round(graphics.guiHeight() * scaleY));
        float screenScale = Math.max(scaleX, scaleY);
        float configuredScale = Math.max(0.001f,
                Graphine.INSTANCE.configuration().getUiScale());
        float density = screenScale * uiScale;
        if (viewportWidthPx != graphineViewportWidthPx
                || viewportHeightPx != graphineViewportHeightPx
                || Math.abs(density - graphineDensity) > 0.0001f) {
            graphineUiRoot.setViewport(viewportWidthPx, viewportHeightPx,
                    density / Graphine.INSTANCE.configuration().getUiScale());
            graphineViewportWidthPx = viewportWidthPx;
            graphineViewportHeightPx = viewportHeightPx;
            graphineDensity = density;
        }

        graphineWindowNode.setFrameTransform(
                TRANSITION_SCALE + (1f - TRANSITION_SCALE) * progress,
                TRANSITION_OFFSET_Y * (1f - progress), pageSlide);
        GraphineGlassRenderer.beginUiRoot(
                graphineUiRoot, viewportWidthPx, viewportHeightPx);
        DrawList rootList = graphineUiRoot.frame(System.nanoTime());
    }

    private final class GraphineWindowNode extends GraphineNode {
        private float transitionScale = 1f;
        private float transitionOffsetY;
        private float pageSlide;
        private boolean hovered;
        private boolean pressed;

        private GraphineWindowNode() {
            setWidthSpec(menuWidth);
            setHeightSpec(menuHeight);
        }

        private void setFrameTransform(float scale, float offsetY, float pageOffset) {
            transitionScale = scale;
            transitionOffsetY = offsetY;
            pageSlide = pageOffset;
        }

        @Override
        public boolean getHitTestable() {
            return true;
        }

        @Override
        public void onHoverChanged(boolean hovered) {
            this.hovered = hovered;
        }

        @Override
        public void onPressChanged(boolean pressed) {
            this.pressed = pressed;
            if (!pressed && composerPointerAction == ComposerPointerAction.UP) {
                composerInputDispatched = true;
                composerInputHandled = dispatchComposerMouseReleased(composerMouseEvent);
            }
        }

        @Override
        public void onDrag(float localX, float localY) {
            if (composerPointerAction == ComposerPointerAction.DOWN) {
                composerInputDispatched = true;
                composerInputHandled = dispatchComposerMouseClicked(
                        composerMouseEvent, composerDoubleClick);
            } else if (composerPointerAction == ComposerPointerAction.DRAG) {
                composerInputDispatched = true;
                composerInputHandled = dispatchComposerMouseDragged(
                        composerMouseEvent, composerDeltaX, composerDeltaY);
            }
        }

        @Override
        public boolean onScroll(float dx, float dy) {
            if (composerPointerAction == ComposerPointerAction.SCROLL) {
                composerInputDispatched = true;
                composerInputHandled = dispatchComposerMouseScrolled(
                        composerMouseX, composerMouseY, composerScrollX, composerScrollY);
                return true;
            }
            return false;
        }

        @Override
        public boolean onKeyDown(int key, int modifiers) {
            return composerKeyEvent != null
                    && dispatchComposerKeyDown(composerKeyEvent);
        }

        @Override
        public boolean onCharTyped(int codePoint) {
            return composerCharacterEvent != null
                    && dispatchComposerCharTyped(composerCharacterEvent);
        }

        @Override
        public void measure(Constraints constraints) {
            setWidth(constraints.getMaxW());
            setHeight(constraints.getMaxH());
        }

        @Override
        public void draw(DrawContext context) {
            GraphineComposer.attach(context, renderUiScale);
            TidalGlassFrostConfig.Settings settings = TidalGlassFrostConfig.settings();
            TidalGlassFrostConfig.Style style = settings.styleFor(
                    "main-window", "tidal/ui/polyglass_window_frame",
                    Math.round(getWidth()), Math.round(getHeight()),
                    false, hovered, pressed);
            if (style == null || style.fills().isEmpty()) return;

            TidalGlassFrostConfig.Tier tier = style.tier();
            TidalGlassFrostConfig.Stop first = style.fills().get(0);
            TidalGlassFrostConfig.Stop last =
                    style.fills().get(style.fills().size() - 1);
            context.push();
            context.translate(0f, transitionOffsetY);
            context.scaleAbout(getWidth() * 0.5f, getHeight() * 0.5f, transitionScale);
            context.translate(pageSlide, 0f);
            context.multiplyAlpha(TidalConfig.pageOpacity * TidalUi.frameAlpha());
            context.getPaint().reset();
            context.getPaint().radius(style.radius());
            context.getPaint().fillA = windowFill(first, tier.backing().opacity());
            context.getPaint().fillB = windowFill(last, tier.backing().opacity());
            context.getPaint().rim = tier.rim() == null ? 0f : tier.rim().intensity();
            context.getPaint().backdropBlur = TidalConfig.reduceTransparency
                    ? 0f : style.frostPx();
            context.getPaint().saturation = settings.grade().saturation();
            context.rect(0f, 0f, getWidth(), getHeight());
            context.pop();
        }

        private int windowFill(TidalGlassFrostConfig.Stop stop, float backingOpacity) {
            float opacity = Math.max(0f, Math.min(1f,
                    stop.opacity() + backingOpacity + 0.06f));
            int alpha = Math.round(opacity * 255f);
            return (alpha << 24) | (stop.color() & 0x00FFFFFF);
        }
    }

    private void calculateLayout() {
        float uiScale = TidalUiScale.forViewport(width, height, TidalConfig.uiScale);
        menuWidth = Math.max(640, Math.min(780, Math.round((width - 32) / uiScale)));
        menuHeight = Math.max(400, Math.min(500, Math.round((height - 32) / uiScale)));
        menuWidth = Math.min(menuWidth, width - 32);
        menuHeight = Math.min(menuHeight, height - 32);
        menuX = (width - menuWidth) / 2;
        menuY = (height - menuHeight) / 2;

        boolean fullWidth = false;
        sidebarWidth = Math.min(154, Math.max(104, menuWidth >= 700
                ? Math.round(menuWidth * 154.0f / 780.0f)
                : menuWidth / 5));
        gridX = menuX + (fullWidth ? GRID_INSET : sidebarWidth + GRID_INSET);
        gridY = menuY + 58;
        gridWidth = Math.max(1, menuX + menuWidth - GRID_INSET - gridX);
        footerY = menuY + menuHeight - FOOTER_HEIGHT - 7;
        footerControlY = footerY + (FOOTER_HEIGHT - FOOTER_CONTROL_HEIGHT) / 2;
        gridHeight = Math.max(1, footerY - gridY - 5);
        columns = gridWidth >= 800 ? 3 : gridWidth >= 400 ? 2 : 1;
        int performanceToolsHeight = tab == Tab.MODULES
                && moduleFilter == ModuleFilter.PERFORMANCE && searchValue.isBlank() ? 38 : 0;
        rowsPerPage = Math.max(1,
                (gridHeight - performanceToolsHeight + ROW_PITCH - CARD_HEIGHT) / ROW_PITCH);
        modRowsPerPage = Math.max(1, (gridHeight - 58 + 8) / 84);
    }

    private void createHeaderWidgets() {
        int headerY = menuY + HEADER_TOP;
        int closeX = menuX + menuWidth - HEADER_RIGHT_INSET - HEADER_HEIGHT;
        int searchStart = gridX + 6 + contextHeaderWidth() + HEADER_GAP;
        int searchWidth = Math.min(248,
                Math.max(0, closeX - searchStart - HEADER_GAP));
        if (searchWidth >= SEARCH_MIN_WIDTH) {
            int searchX = closeX - searchWidth - HEADER_GAP;
            search = addRenderableWidget(new TidalUi.SearchField(font, searchX, headerY,
                    searchWidth, HEADER_HEIGHT, Component.literal("Search everything"),
                    searchWidth >= 112));
            search.setValue(searchValue);
            search.setHint(Component.literal("Search anything..."));
            search.setResponder(value -> {
                searchValue = value;
                if (tab == Tab.SETTINGS && !value.isBlank()) {
                    SettingsSection matchingSection = matchingSettingsSection(
                            value.trim().toLowerCase(Locale.ROOT));
                    if (matchingSection != null) settingsSection = matchingSection;
                }
                page = 0;
                closeInspector();
                refreshContent();
            });
        } else {
            search = null;
        }

        closeButton = addRenderableWidget(new TidalUi.ActionButton(closeX, headerY,
                HEADER_HEIGHT, HEADER_HEIGHT, "×", TidalUi.ActionButton.Style.CLOSE,
                this::startClosing));
        pageBackButton = addRenderableWidget(new TidalUi.ActionButton(
                gridX + 6, headerY, 24, HEADER_HEIGHT, "‹",
                TidalUi.ActionButton.Style.PAGER, this::navigateBack));
        pageForwardButton = addRenderableWidget(new TidalUi.ActionButton(
                gridX + 34, headerY, 24, HEADER_HEIGHT, "›",
                TidalUi.ActionButton.Style.PAGER, this::navigateForward));
    }

    private void createSidebarWidgets() {
        int y = menuY + 94;
        addMainNavigationButton("Edit HUD", () ->
                minecraft.gui.setScreen(new TidalHudEditorScreen(this)), false, y);
        y += 26;
        addMainNavigationButton("Modules", () -> switchTab(Tab.MODULES),
                tab == Tab.MODULES, y);
        y += 26;
        addMainNavigationButton("Mods", () -> switchTab(Tab.MODS), tab == Tab.MODS, y);
        addMainNavigationButton("Settings", () -> switchTab(Tab.SETTINGS),
                tab == Tab.SETTINGS, menuY + 204);
        addSidebarButton("Profiles", menuY + 233, () -> switchTab(Tab.PROFILES),
                () -> tab == Tab.PROFILES);
        addSidebarButton("Keybinds", menuY + 262, () -> switchTab(Tab.KEYBINDS),
                () -> tab == Tab.KEYBINDS);
        addSidebarButton("Themes", menuY + 291, () -> switchTab(Tab.THEMES),
                () -> tab == Tab.THEMES);
        addSidebarButton("Preferences", menuY + 320, () -> switchTab(Tab.PREFERENCES),
                () -> tab == Tab.PREFERENCES);
    }

    private void createContextNavigation() {
        int x = gridX + 6;
        int y = menuY + HEADER_TOP;
        if (tab == Tab.MODULES) {
            for (ModuleFilter filter : ModuleFilter.values()) {
                if (filter != ModuleFilter.ALL && TidalModules.all().stream()
                        .noneMatch(module -> module.implemented && !module.hidden
                                && matchesFilter(module, filter))) continue;
                x = addContextButton(filter.label, x, y, moduleFilter == filter, () -> {
                    moduleFilter = filter;
                    lastModuleFilter = filter;
                    page = 0;
                    closeInspector();
                    refreshContent();
                });
            }
        } else if (tab == Tab.MODS) {
            for (ModFilter filter : ModFilter.values()) {
                x = addContextButton(filter.label, x, y, modFilter == filter, () -> {
                    modFilter = filter;
                    lastModFilter = filter;
                    page = 0;
                    refreshContent();
                });
            }
        } else if (tab == Tab.COSMETICS) {
            for (CosmeticsSection section : CosmeticsSection.values()) {
                x = addContextButton(section.label, x, y,
                        cosmeticsSection == section, () -> {
                    cosmeticsSection = section;
                    lastCosmeticsSection = section;
                    page = 0;
                    refreshContent();
                });
            }
        } else if (tab == Tab.SETTINGS) {
            for (SettingsSection section : SETTINGS_SECTIONS) {
                x = addContextButton(section.label, x, y, settingsSection == section, () -> {
                    settingsSection = section;
                    lastSettingsSection = section;
                    settingsScrollOffset = 0;
                    page = 0;
                    refreshContent();
                });
            }
        }
    }

    private int addContextButton(String label, int x, int y, boolean selected,
                                 Runnable action) {
        int width = contextButtonWidth(label);
        TidalUi.ActionButton button = new TidalUi.ActionButton(x, y, width, 26, label,
                TidalUi.ActionButton.Style.MENU_ITEM, action);
        button.setGlassComponent(tab == Tab.SETTINGS ? "settings-tab"
                : tab == Tab.MODULES || tab == Tab.MODS ? "category-tab" : "pill-control");
        button.highlighted = selected;
        contextButtons.add(addRenderableWidget(button));
        return x + width + 4;
    }

    private int contextHeaderWidth() {
        int width = 0;
        if (tab == Tab.MODULES) {
            for (ModuleFilter filter : ModuleFilter.values()) {
                if (filter != ModuleFilter.ALL && TidalModules.all().stream()
                        .noneMatch(module -> module.implemented && !module.hidden
                                && matchesFilter(module, filter))) continue;
                width += contextButtonWidth(filter.label) + 4;
            }
        } else if (tab == Tab.MODS) {
            for (ModFilter filter : ModFilter.values()) {
                width += contextButtonWidth(filter.label) + 4;
            }
        } else if (tab == Tab.COSMETICS) {
            for (CosmeticsSection section : CosmeticsSection.values()) {
                width += contextButtonWidth(section.label) + 4;
            }
        } else if (tab == Tab.SETTINGS) {
            for (SettingsSection section : SETTINGS_SECTIONS) {
                width += contextButtonWidth(section.label) + 4;
            }
        }
        return Math.max(0, width - 4);
    }

    private int contextButtonWidth(String label) {
        int iconAndGap = tab == Tab.SETTINGS ? 46 : 18;
        return Math.max(44, TidalUi.textWidth(font, label) + iconAndGap);
    }

    private void layoutSettingsSidebar() {
        int startY = menuY + 216;
        int bottomY = menuY + menuHeight - 58;
        int pitch = 29;
        int contentHeight = sidebarButtons.size() * pitch - (pitch - 27);
        int viewportHeight = Math.max(0, bottomY - startY);
        int maxScroll = Math.max(0, contentHeight - viewportHeight);
        sidebarScrollOffset = Math.max(0, Math.min(sidebarScrollOffset, maxScroll));
        for (int i = 0; i < sidebarButtons.size(); i++) {
            TidalUi.ActionButton button = sidebarButtons.get(i);
            int y = startY + i * pitch - sidebarScrollOffset;
            button.setPosition(menuX + 10, y);
            button.visible = y >= startY && y + 27 <= bottomY;
        }
    }

    private TidalUi.ActionButton addMainNavigationButton(String label, Runnable action,
                                                          boolean highlighted, int y) {
        TidalUi.ActionButton button = new TidalUi.ActionButton(menuX + 10, y,
                Math.max(1, sidebarWidth - 20), 27, label,
                TidalUi.ActionButton.Style.MENU_ITEM, action);
        button.setGlassComponent("sidebar-item");
        button.highlighted = highlighted;
        mainNavigationButtons.add(addRenderableWidget(button));
        return button;
    }

    private void addSidebarButton(String label, int y, Runnable action,
                                  java.util.function.BooleanSupplier selected) {
        TidalUi.ActionButton button = new TidalUi.ActionButton(menuX + 10, y,
                Math.max(1, sidebarWidth - 20), 27, label,
                TidalUi.ActionButton.Style.MENU_ITEM, action);
        button.setGlassComponent("sidebar-item");
        button.highlighted = selected.getAsBoolean();
        sidebarButtons.add(addRenderableWidget(button));
    }

    private void switchTab(Tab target) {
        if (target == Tab.COSMETICS) return;
        if (tab == target) return;
        startPageTransition(1);
        graphineNavigation.navigate(target);
        searchValue = search == null ? searchValue : search.getValue();
        tab = target;
        lastTab = target;
        page = 0;
        selected = null;
        inspectorOpen = false;
        init();
    }

    private void navigateBack() {
        if (!graphineNavigation.back()) return;
        startPageTransition(-1);
        Tab target = graphineNavigation.current();
        tab = target;
        lastTab = target;
        page = 0;
        init();
    }

    private void navigateForward() {
        if (!graphineNavigation.forward()) return;
        startPageTransition(1);
        Tab target = graphineNavigation.current();
        tab = target;
        lastTab = target;
        page = 0;
        init();
    }

    private void startPageTransition(int direction) {
        pageDirection = direction;
        if (!TidalConfig.pageTransitions || TidalConfig.reduceMotion
                || !TidalConfig.uiAnimations) {
            GraphineComposer.motion().forget(pageMotionId);
            return;
        }
        float durationScale = Math.max(0.25f,
                Math.min(3.0f, TidalConfig.motionDurationScale));
        GraphineComposer.motion().animateTo(pageMotionId, 0.0f, 1.0f,
                420.0f / (durationScale * durationScale), 1.0f);
    }

    private void createGridWidgets() {
        int capacity = columns * rowsPerPage;
        for (int i = 0; i < capacity; i++) {
            TidalUi.ModuleRow card = new TidalUi.ModuleRow(gridColumnX(0), gridY,
                    gridColumnWidth(0),
                    CARD_HEIGHT, TidalModules.all().get(0), () -> {}, () -> {});
            moduleCards.add(addRenderableWidget(card));
        }
        TidalModManager.ModEntry firstMod = TidalModManager.all().isEmpty()
                ? null : TidalModManager.all().get(0);
        if (firstMod != null) {
            for (int i = 0; i < columns * modRowsPerPage; i++) {
                TidalUi.InstalledModRow card = new TidalUi.InstalledModRow(
                        gridColumnX(0), gridY,
                        gridColumnWidth(0), 76, firstMod, TidalModManager::requestToggle,
                        entry -> TidalModManager.openSettings(entry, this),
                        entry -> minecraft.gui.setScreen(new TidalModDetailsScreen(this, entry)));
                modCards.add(addRenderableWidget(card));
            }

        }
        fpsBoostControl = addRenderableWidget(new TidalUi.CheckOption(
                gridX + 8, gridY + 2, Math.max(1, gridWidth - 16), 30,
                "FPS Boost", "fps_boost", TidalConfig.fpsBoostEnabled,
                this::toggleFpsBoost));
        fpsBoostControl.setTooltip(Tooltip.create(Component.literal(
                "Lowers selected graphics settings, including render distance, particles, "
                        + "clouds, biome blending, mipmaps, and entity shadows. Tidal restores "
                        + "the values it changed when disabled.")));
        galleryButton = addRenderableWidget(new TidalUi.ActionButton(
                gridX + TidalUi.CARD_CONTENT_INSET, gridY + 145, 208,
                FOOTER_CONTROL_HEIGHT, "Liquid Glass gallery",
                TidalUi.ActionButton.Style.CONTROL,
                () -> minecraft.gui.setScreen(new LiquidGlassGalleryScreen(this))));
        createSettingsControls();
        createHudControls();
    }

    private int gridColumnX(int column) {
        int cellStart = gridX + column * gridWidth / columns;
        return cellStart + GRID_GAP / 2;
    }

    private void toggleFpsBoost() {
        TidalPerformanceEngine.toggle(minecraft);
        fpsBoostControl.setChecked(TidalConfig.fpsBoostEnabled);
    }

    private int gridColumnWidth(int column) {
        int cellStart = column * gridWidth / columns;
        int cellEnd = (column + 1) * gridWidth / columns;
        return Math.max(1, cellEnd - cellStart - GRID_GAP);
    }

    private void createHudControls() {
        int x = gridX + 8;
        int width = Math.max(1, Math.min(400, gridWidth - 16));
        addHudControl(new TidalUi.ActionButton(x, gridY + 109, width, 30,
                "Open HUD editor", TidalUi.ActionButton.Style.PRIMARY,
                () -> minecraft.gui.setScreen(new TidalHudEditorScreen(this))), HudSection.LAYOUTS);
        addHudControl(new TidalUi.CheckOption(x, gridY + 151, width, 28,
                "Snap to grid", "select", TidalConfig.snapToGrid, () -> {
            TidalConfig.snapToGrid = !TidalConfig.snapToGrid;
            TidalConfig.save();
        }), HudSection.LAYOUTS);
        addHudControl(new TidalUi.CheckOption(x, gridY + 185, width, 28,
                "Snap to screen edges", "expand", TidalConfig.snapToEdges, () -> {
            TidalConfig.snapToEdges = !TidalConfig.snapToEdges;
            TidalConfig.save();
        }), HudSection.LAYOUTS);
        addHudControl(new TidalUi.ActionButton(x, gridY + 227, width, 28,
                "Reset HUD positions", TidalUi.ActionButton.Style.CONTROL, () -> {
            TidalHud.initializePositions(this.width, this.height);
            TidalConfig.save();
            refreshContent();
        }), HudSection.LAYOUTS);
        addHudControl(new TidalUi.ChoiceStrip(x, gridY + 109, width, 54,
                "HUD surface style", List.of("Minimal", "Subtle", "Rounded", "Bordered",
                        "Transparent"),
                () -> TidalConfig.defaultHudStyle.ordinal(), index -> {
            TidalModule.HudStyle style = TidalModule.HudStyle.values()[index];
            TidalConfig.defaultHudStyle = style;
            for (TidalModule module : TidalModules.all()) {
                if (module.group == TidalModule.Group.HUD && module.implemented) {
                    module.hudStyle = style;
                }
            }
            TidalConfig.save();
        }), HudSection.APPEARANCE);
        addHudControl(new TidalUi.ColorPicker(x, gridY + 175, width, 44,
                () -> TidalConfig.defaultHudAccent, color -> {
            TidalConfig.defaultHudAccent = color;
            for (TidalModule module : TidalModules.all()) {
                if (module.group == TidalModule.Group.HUD && module.implemented) {
                    module.accentColor = color;
                }
            }
            TidalConfig.save();
        }), HudSection.APPEARANCE);
        addHudControl(new TidalUi.CheckOption(x, gridY + 231, width, 28,
                "Show Tidal HUD", "visibility", TidalConfig.hudEnabled, () -> {
            TidalConfig.hudEnabled = !TidalConfig.hudEnabled;
            TidalConfig.save();
            refreshContent();
        }), HudSection.APPEARANCE);
    }

    private void createCosmeticsControls() {
        zoomOutButton = addRenderableWidget(new TidalUi.ActionButton(0, 0, 30, 26, "−",
                TidalUi.ActionButton.Style.QUIET, () -> {
            previewZoom = Math.max(50, previewZoom - 8);
        }));
        zoomInButton = addRenderableWidget(new TidalUi.ActionButton(0, 0, 30, 26, "+",
                TidalUi.ActionButton.Style.QUIET, () -> {
            previewZoom = Math.min(110, previewZoom + 8);
        }));
        enableAquaCosmeticsControl = new TidalUi.CheckOption(0, 0, 280, 28,
                "Enable Aqua Cosmetics", "settings", TidalConfig.enableAquaCosmetics, () -> {
            TidalConfig.enableAquaCosmetics = !TidalConfig.enableAquaCosmetics;
            TidalConfig.save();
            refreshContent();
        });
        equippedSkinIntegrationControl = new TidalUi.CheckOption(0, 0, 280, 28,
                "Show equipped skin integration", "visibility",
                TidalConfig.showEquippedSkinIntegration, () -> {
            TidalConfig.showEquippedSkinIntegration =
                    !TidalConfig.showEquippedSkinIntegration;
            TidalConfig.save();
            refreshContent();
        });
        cosmeticsControls.add(addRenderableWidget(enableAquaCosmeticsControl));
        cosmeticsControls.add(addRenderableWidget(equippedSkinIntegrationControl));
        for (AbstractWidget control : cosmeticsControls) control.visible = false;
        zoomOutButton.visible = zoomInButton.visible = false;
    }

    private void addHudControl(AbstractWidget widget, HudSection section) {
        addRenderableWidget(widget);
        hudControls.add(widget);
        hudControlSections.put(widget, section);
        widget.visible = false;
    }

    private void createSettingsControls() {
        int x = gridX + 8;
        int width = Math.max(1, gridWidth - 16);
        int columnWidth = Math.max(1, (width - 8) / 2);
        int secondColumnX = x + columnWidth + 8;
        addSettingsControl(new TidalUi.CheckOption(x, gridY + 109, columnWidth, 28,
                "Reduced transparency", "eye",
                TidalConfig.reduceTransparency, () -> {
            TidalConfig.reduceTransparency = !TidalConfig.reduceTransparency;
            TidalConfig.save();
        }), SettingsSection.GRAPHICS);
        addSettingsControl(new TidalUi.CheckOption(secondColumnX, gridY + 109,
                columnWidth, 28, "Reduced motion", "settings",
                TidalConfig.reduceMotion, () -> {
            TidalConfig.reduceMotion = !TidalConfig.reduceMotion;
            TidalConfig.save();
        }), SettingsSection.GRAPHICS);
        addSettingsControl(new TidalUi.ValueSlider(x, gridY + 145, width, 36,
                "Animation duration", () -> Math.round(TidalConfig.motionDurationScale * 100),
                value -> {
            TidalConfig.motionDurationScale = value / 100.0f;
            TidalConfig.save();
        }, 50, 200), SettingsSection.GRAPHICS);
        addSettingsControl(new TidalUi.ActionButton(x, gridY + 109, columnWidth, 30,
                "Back up configuration", TidalUi.ActionButton.Style.CONTROL,
                () -> minecraft.keyboardHandler.setClipboard(
                        TidalConfig.backupConfig().toString())), SettingsSection.GENERAL);
        addSettingsControl(new TidalUi.ActionButton(secondColumnX, gridY + 109,
                columnWidth, 30,
                "Copy configuration JSON", TidalUi.ActionButton.Style.CONTROL,
                () -> minecraft.keyboardHandler.setClipboard(TidalConfig.exportConfig())),
                SettingsSection.GENERAL);
        addSettingsControl(new TidalUi.ActionButton(x, gridY + 145, columnWidth, 30,
                "Restore default settings", TidalUi.ActionButton.Style.DESTRUCTIVE, () -> {
            TidalConfig.restoreDefaults();
            init();
        }), SettingsSection.GENERAL);
        addSettingsControl(new TidalUi.ChoiceStrip(x, gridY + 109, width, 54,
                "UI edge antialiasing", List.of("Native", "2×", "4×"),
                () -> TidalConfig.uiAntialiasing == 4 ? 2
                        : TidalConfig.uiAntialiasing == 2 ? 1 : 0,
                index -> {
                    TidalConfig.uiAntialiasing = switch (index) {
                        case 1 -> 2;
                        case 2 -> 4;
                        default -> 1;
                    };
                    TidalConfig.save();
                }), SettingsSection.GRAPHICS);
        addSettingsControl(new TidalUi.ActionButton(x, gridY + 169, width, 30,
                "Open Minecraft video and FOV settings", TidalUi.ActionButton.Style.CONTROL,
                () -> minecraft.gui.setScreen(
                        new OptionsScreen(this, minecraft.options, false))),
                SettingsSection.GRAPHICS);
        addSettingsControl(new TidalUi.ActionButton(x, gridY + 109, columnWidth, 30,
                "Open Minecraft keybinds", TidalUi.ActionButton.Style.CONTROL,
                () -> minecraft.gui.setScreen(
                        new net.minecraft.client.gui.screens.options.controls.ControlsScreen(
                                this, minecraft.options))), SettingsSection.INPUT);
        addSettingsControl(new TidalUi.ActionButton(secondColumnX, gridY + 109,
                columnWidth, 30,
                "Search and rebind Tidal modules", TidalUi.ActionButton.Style.PRIMARY,
                () -> minecraft.gui.setScreen(new TidalKeybindScreen(this))),
                SettingsSection.INPUT);
    }

    private void createModulePreferenceControls() {
        int width = Math.max(1, Math.min(224, menuWidth - GRID_INSET * 2) - 24);
        int halfWidth = Math.max(1, (width - 8) / 2);
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ChoiceStrip(
                0, 0, width, 44, "Crosshair shape", List.of("Cross", "Dot", "Square"),
                () -> TidalConfig.crosshairShape, index -> {
            TidalConfig.crosshairShape = index;
            TidalConfig.save();
        })));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ValueSlider(
                0, 0, halfWidth, 34, "Size", () -> TidalConfig.crosshairSize, value -> {
            TidalConfig.crosshairSize = value;
            TidalConfig.save();
        }, 2, 16)));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ValueSlider(
                0, 0, halfWidth, 34, "Gap", () -> TidalConfig.crosshairGap, value -> {
            TidalConfig.crosshairGap = value;
            TidalConfig.save();
        }, 0, 16)));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ValueSlider(
                0, 0, width, 34, "Thickness", () -> TidalConfig.crosshairThickness, value -> {
            TidalConfig.crosshairThickness = value;
            TidalConfig.save();
        }, 1, 8)));
        crosshairOutlineControl = new TidalUi.CheckOption(
                0, 0, width, 24, "Outline", "select",
                TidalConfig.crosshairOutline, () -> {
            TidalConfig.crosshairOutline = !TidalConfig.crosshairOutline;
            TidalConfig.save();
        });
        modulePreferenceControls.add(addRenderableWidget(crosshairOutlineControl));
        dynamicGapControl = new TidalUi.CheckOption(
                0, 0, width, 24, "Dynamic gap", "settings",
                TidalConfig.dynamicCrosshair, () -> {
            TidalConfig.dynamicCrosshair = !TidalConfig.dynamicCrosshair;
            TidalConfig.save();
        });
        modulePreferenceControls.add(addRenderableWidget(dynamicGapControl));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ColorPicker(
                0, 0, width, 36, () -> TidalConfig.crosshairColor, color -> {
            TidalConfig.crosshairColor = color;
            TidalConfig.save();
        })));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ValueSlider(
                0, 0, width, 38, "Fullbright intensity",
                () -> moduleIntensity("fullbright"), value -> {
            TidalModule module = TidalModules.byId("fullbright");
            if (module != null) module.intensity = value;
            TidalConfig.save();
        }, 0, 100)));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ValueSlider(
                0, 0, width, 38, "Zoom level", "resize",
                () -> moduleIntensity("zoom"), value -> {
            TidalModule module = TidalModules.byId("zoom");
            if (module != null) module.intensity = value;
            TidalConfig.save();
        }, 10, 100)));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ValueSlider(
                0, 0, width, 38, "Smoothness", "settings",
                () -> TidalConfig.zoomSmoothness, value -> {
            TidalConfig.zoomSmoothness = value;
            TidalConfig.save();
        }, 0, 100)));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.CheckOption(
                0, 0, width, 28, "Scroll to adjust zoom", "grid_snap",
                TidalConfig.zoomScrollEnabled, () -> {
            TidalConfig.zoomScrollEnabled = !TidalConfig.zoomScrollEnabled;
            TidalConfig.save();
        })));
        for (AbstractWidget control : modulePreferenceControls) control.visible = false;
    }


    private void addSettingsControl(AbstractWidget widget, SettingsSection section) {
        addRenderableWidget(widget);
        settingsControls.add(widget);
        settingsControlSections.put(widget, section);
        widget.visible = false;
    }


    private final java.util.Map<AbstractWidget, SettingsSection> settingsControlSections =
            new java.util.IdentityHashMap<>();
    private final java.util.Map<AbstractWidget, HudSection> hudControlSections =
            new java.util.IdentityHashMap<>();

    private static int moduleIntensity(String id) {
        TidalModule module = TidalModules.byId(id);
        return module == null ? 100 : module.intensity;
    }

    private void createFooterWidgets() {
        hudToggleButton = addRenderableWidget(new TidalUi.ActionButton(gridX,
                footerControlY, 90, FOOTER_CONTROL_HEIGHT, "HUD: On",
                TidalUi.ActionButton.Style.QUIET, () -> {
            TidalConfig.hudEnabled = !TidalConfig.hudEnabled;
            TidalConfig.save();
            refreshContent();
        }));
        editHudButton = addRenderableWidget(new TidalUi.ActionButton(gridX + 98,
                footerControlY, 82, FOOTER_CONTROL_HEIGHT, "Edit HUD",
                TidalUi.ActionButton.Style.PRIMARY,
                () -> minecraft.gui.setScreen(new TidalHudEditorScreen(this))));
        resetButton = addRenderableWidget(new TidalUi.ActionButton(gridX,
                footerControlY, 120, FOOTER_CONTROL_HEIGHT, "Reset modules",
                TidalUi.ActionButton.Style.CENTERED,
                this::resetModules));
        modsExportButton = addRenderableWidget(new TidalUi.ActionButton(gridX,
                footerControlY, 120, FOOTER_CONTROL_HEIGHT, "Export mod list",
                TidalUi.ActionButton.Style.CONTROL, () -> minecraft.keyboardHandler
                        .setClipboard(TidalModManager.exportableMods().stream()
                                .map(entry -> entry.name + " (" + entry.id + ") "
                                        + entry.version)
                                .collect(java.util.stream.Collectors.joining("\n")))));
        previousButton = addRenderableWidget(new TidalUi.ActionButton(menuX, footerControlY,
                PAGER_BUTTON_WIDTH, FOOTER_CONTROL_HEIGHT, "‹",
                TidalUi.ActionButton.Style.PAGER, () -> {
            page = Math.max(0, page - 1);
            closeInspector();
            refreshContent();
        }));
        nextButton = addRenderableWidget(new TidalUi.ActionButton(menuX, footerControlY,
                PAGER_BUTTON_WIDTH, FOOTER_CONTROL_HEIGHT, "›",
                TidalUi.ActionButton.Style.PAGER, () -> {
            page = Math.min(pageCount - 1, page + 1);
            closeInspector();
            refreshContent();
        }));
    }

    private void resetModules() {
        TidalConfig.uiAnimations = true;
        TidalConfig.reduceTransparency = false;
        TidalConfig.reduceMotion = false;
        TidalConfig.uiScale = 1.0f;
        TidalConfig.motionDurationScale = 1.0f;
        TidalConfig.pageTransitions = true;
        TidalConfig.windowAnimations = true;
        TidalConfig.windowAnimationDurationMillis = 210;
        TidalConfig.rememberLastPage = true;
        TidalConfig.menuKeyBehaviour = 0;
        TidalConfig.pageOpacity = 0.82f;
        TidalConfig.sidebarOpacity = 0.88f;
        TidalConfig.advancedDeveloperMode = false;
        TidalConfig.uiAntialiasing = 1;
        TidalConfig.defaultHudStyle = TidalModule.HudStyle.ROUNDED;
        TidalConfig.defaultHudAccent = TidalTheme.DEFAULT_ACCENT;
        TidalConfig.lightTheme = false;
        TidalConfig.themeAccent = TidalTheme.DEFAULT_ACCENT;
        TidalTheme.apply(false, TidalConfig.themeAccent);
        TidalConfig.hudEnabled = true;
        TidalConfig.crosshairSize = 5;
        TidalConfig.crosshairGap = 3;
        TidalConfig.crosshairThickness = 1;
        TidalConfig.crosshairColor = 0xFFFFFFFF;
        TidalConfig.crosshairShape = 0;
        TidalConfig.crosshairOutline = true;
        TidalConfig.dynamicCrosshair = false;
        TidalConfig.zoomSmoothness = 75;
        TidalConfig.zoomScrollEnabled = true;
        TidalKeybinds.resetDefaults();
        for (TidalModule module : TidalModules.all()) {
            module.enabled = module.id.equals("zoom");
            module.x = 12;
            module.y = 12;
            module.scale = 1.0f;
            module.anchor = TidalModule.Anchor.TOP_LEFT;
            module.locked = false;
            module.hudStyle = TidalModule.HudStyle.ROUNDED;
            module.textColor = TidalTheme.PRIMARY;
            module.accentColor = TidalTheme.ACCENT;
            module.backgroundColor = TidalTheme.SURFACE;
            module.backgroundOpacity = 86;
            module.surfaceGroupId = 0;
            module.intensity = 100;
            if (module.group == TidalModule.Group.HUD) {
                module.hudStyle = TidalConfig.defaultHudStyle;
                module.accentColor = TidalConfig.defaultHudAccent;
            }
            module.normalizedPosition = false;
        }
        TidalConfig.snapToGrid = true;
        TidalConfig.snapToEdges = true;
        TidalHud.initializePositions(width, height);
        TidalConfig.save();
        refreshContent();
    }

    private void refreshContent() {
        syncControlState();
        implementedModules.clear();
        String query = search == null ? searchValue.toLowerCase(Locale.ROOT).trim()
                : search.getValue().toLowerCase(Locale.ROOT).trim();
        installedMods.clear();
        if (tab == Tab.MODS) {
            for (TidalModManager.ModEntry entry : TidalModManager.search(query)) {
                if (modFilter == ModFilter.FAVORITES && !entry.favorite) continue;
                if (modFilter == ModFilter.CONFIGURABLE && !entry.canOpenSettings()) continue;
                if (modFilter == ModFilter.RUNTIME_TOGGLE && !entry.canToggle()) continue;
                installedMods.add(entry);
            }
            entries.clear();
            int perPage = Math.max(1, columns * modRowsPerPage);
            pageCount = Math.max(1, (installedMods.size() + perPage - 1) / perPage);
            page = Math.max(0, Math.min(page, pageCount - 1));
            updateVisibleWidgets();
            updateInspectorLayout();
            return;
        }
        if (tab == Tab.COSMETICS) {
            entries.clear();
            selected = null;
            selectedForRender = null;
            page = 0;
            pageCount = 1;
            updateVisibleWidgets();
            updateInspectorLayout();
            return;
        }
        if (tab == Tab.MODULE_DETAIL) {
            entries.clear();
            page = 0;
            pageCount = 1;
            for (AbstractWidget control : modulePreferenceControls) control.visible = false;
            updateVisibleWidgets();
            updateInspectorLayout();
            return;
        }
        if (tab == Tab.PROFILES || tab == Tab.KEYBINDS
                || tab == Tab.THEMES || tab == Tab.PREFERENCES) {
            entries.clear();
            implementedModules.clear();
            selected = null;
            selectedForRender = null;
            page = 0;
            pageCount = 1;
            updateVisibleWidgets();
            updateInspectorLayout();
            return;
        }
        boolean moduleSearch = !query.isEmpty() && tab != Tab.SETTINGS;
        boolean gridTab = moduleSearch || tab == Tab.MODULES
                || (tab == Tab.HUD && hudSection == HudSection.ELEMENTS);
        if (gridTab) {
            for (TidalModule module : TidalModules.all()) {
                if (!module.implemented || module.hidden) continue;
                if (!moduleSearch) {
                    if (tab == Tab.HUD) {
                        if (module.group != TidalModule.Group.HUD) continue;
                    } else if (!matchesFilter(module, moduleFilter)) {
                        continue;
                    }
                }
                if (moduleSearch && !matchesModuleSearch(module, query)) continue;
                implementedModules.add(module);
            }
        }
        Comparator<TidalModule> byName =
                Comparator.comparing((TidalModule module) -> module.name);
        implementedModules.sort(Comparator.comparing((TidalModule module) -> !module.favorite)
                .thenComparing(byName));

        if (selected == null || !implementedModules.contains(selected)) {
            selected = implementedModules.isEmpty() ? null : implementedModules.get(0);
            selectedForRender = selected;
        }
        rebuildEntries();
        pageCount = Math.max(1, (entryRowCount() + rowsPerPage - 1) / rowsPerPage);
        page = Math.max(0, Math.min(page, pageCount - 1));
        updateVisibleWidgets();
        updateInspectorLayout();
    }

    private void syncControlState() {
        if (crosshairOutlineControl != null) {
            crosshairOutlineControl.setChecked(TidalConfig.crosshairOutline);
        }
        if (dynamicGapControl != null) {
            dynamicGapControl.setChecked(TidalConfig.dynamicCrosshair);
        }
    }

    private static boolean matchesFilter(TidalModule module, ModuleFilter filter) {
        return switch (filter) {
            case ALL -> true;
            case FAVORITES -> module.favorite;
            case HUD_INFO -> module.group == TidalModule.Group.HUD;
            case COMBAT -> module.group == TidalModule.Group.COMBAT;
            case PLAYER -> module.group == TidalModule.Group.PLAYER;
            case WORLD -> module.group == TidalModule.Group.WORLD;
            case VISUALS -> module.group == TidalModule.Group.VISUAL;
            case MOVEMENT -> module.group == TidalModule.Group.MOVEMENT;
            case PERFORMANCE -> switch (module.id) {
                case "fps", "frame_time", "ping", "memory_usage", "session_timer" -> true;
                default -> false;
            };
        };
    }

    private static boolean matchesModuleSearch(TidalModule module, String query) {
        String aliases = switch (module.id) {
            case "fps" -> "frame rate frames per second performance";
            case "frame_time" -> "frame time frametime render duration milliseconds";
            case "ping" -> "latency ms server connection";
            case "memory_usage" -> "memory ram heap java";
            case "left_cps", "right_cps", "combined_cps" ->
                    "clicks click speed cps mouse";
            case "coordinates" -> "coords position location xyz";
            case "direction", "compass" -> "heading orientation cardinal";
            case "yaw_pitch" -> "rotation camera angles";
            case "health", "absorption" -> "hearts hp life";
            case "hunger", "saturation", "combined_hunger" -> "food nutrition";
            case "potion_effects", "potion_timers" -> "effects buffs status";
            case "held_item", "item_durability" -> "item equipment tool";
            case "ender_pearl_counter" -> "pearls teleport";
            case "toggle_sprint" -> "run sprint movement";
            case "toggle_sneak" -> "crouch sneak movement";
            case "zoom" -> "magnify fov camera";
            case "fullbright" -> "brightness gamma lighting";
            case "view_bobbing" -> "camera shake movement";
            default -> "";
        };
        String settingNames = switch (module.id) {
            case "custom_crosshair" -> "crosshair shape size gap thickness outline dynamic gap color";
            case "fullbright" -> "fullbright intensity brightness";
            case "zoom" -> "zoom level smoothness scroll adjust";
            default -> "";
        };
        String searchable = (module.name + " " + module.description + " "
                + module.id.replace('_', ' ') + " " + TidalUi.displayName(module.group)
                + " " + aliases + " " + settingNames).toLowerCase(Locale.ROOT);
        for (String token : query.split("\\s+")) {
            if (!searchable.contains(token)) return false;
        }
        return true;
    }

    private boolean isGlobalModuleSearch(String query) {
        return !query.isEmpty() && tab != Tab.MODS
                && tab != Tab.COSMETICS && tab != Tab.SETTINGS;
    }

    private SettingsSection matchingSettingsSection(String query) {
        for (var entry : settingsControlSections.entrySet()) {
            if (matchesSearchText(entry.getKey().getMessage().getString(), query)) {
                return entry.getValue();
            }
        }
        for (SettingsSection section : SETTINGS_SECTIONS) {
            if (matchesSearchText(section.label, query)) return section;
        }
        return null;
    }

    private static boolean matchesSearchText(String text, String query) {
        String normalized = text.toLowerCase(Locale.ROOT);
        for (String token : query.split("\\s+")) {
            if (!normalized.contains(token)) return false;
        }
        return true;
    }

    private void rebuildEntries() {
        entries.clear();
        int row = 0;
        int column = 0;
        for (TidalModule module : implementedModules) {
            entries.add(new GridEntry(module, row, column));
            if (++column == columns) {
                column = 0;
                row++;
            }
        }
        if (column != 0) row++;
        if (entries.isEmpty()) row = 0;
        totalEntryRows = row;
    }

    private int totalEntryRows;

    private int entryRowCount() {
        return totalEntryRows;
    }

    private void layoutSettingsControls() {
        int x = gridX + 8;
        int y = gridY + 62 - settingsScrollOffset;
        int bottom = footerY - 10;
        int contentHeight = 0;
        for (AbstractWidget control : settingsControls) {
            if (settingsControlSections.get(control) != settingsSection) continue;
            control.setPosition(x, y);
            contentHeight += control.getHeight() + 12;
            y += control.getHeight() + 12;
        }
        int viewportHeight = Math.max(0, bottom - (gridY + 58));
        settingsScrollOffset = Math.max(0,
                Math.min(settingsScrollOffset, Math.max(0,
                        contentHeight - 12 - viewportHeight)));
        if (settingsScrollOffset > 0) {
            y = gridY + 62 - settingsScrollOffset;
            for (AbstractWidget control : settingsControls) {
                if (settingsControlSections.get(control) != settingsSection) continue;
                control.setPosition(x, y);
                y += control.getHeight() + 12;
            }
        }
    }

    private void updateVisibleWidgets() {
        String query = search == null ? searchValue.trim().toLowerCase(Locale.ROOT)
                : search.getValue().trim().toLowerCase(Locale.ROOT);
        if (pageBackButton != null) {
            pageBackButton.visible = graphineNavigation.canBack();
            pageForwardButton.visible = graphineNavigation.canForward();
        }
        boolean moduleSearch = isGlobalModuleSearch(query);
        if (tab == Tab.SETTINGS) layoutSettingsControls();
        for (TidalUi.ModuleRow card : moduleCards) card.visible = false;
        for (TidalUi.InstalledModRow card : modCards) card.visible = false;

        for (TidalUi.ActionButton button : sidebarButtons) {
            button.visible = !moduleSearch;
            button.highlighted = switch (button.getMessage().getString()) {
                case "Profiles" -> tab == Tab.PROFILES;
                case "Keybinds" -> tab == Tab.KEYBINDS;
                case "Themes" -> tab == Tab.THEMES;
                case "Preferences" -> tab == Tab.PREFERENCES;
                default -> false;
            };
        }
        if (tab == Tab.SETTINGS && !moduleSearch) layoutSettingsSidebar();
        for (TidalUi.ActionButton button : mainNavigationButtons) button.visible = true;
        for (TidalUi.ActionButton button : mainNavigationButtons) {
            button.highlighted = button.getMessage().getString().equals(switch (tab) {
                case MODULES -> "Modules";
                case MODS -> "Mods";
                case COSMETICS -> "Cosmetics";
                case SETTINGS -> "Settings";
                case PROFILES -> "Profiles";
                case KEYBINDS -> "Keybinds";
                case THEMES -> "Themes";
                case PREFERENCES -> "Preferences";
                default -> "";
            });
        }
        fpsBoostControl.setPosition(gridX + 8, gridY + 2);
        fpsBoostControl.setWidth(Math.max(1, gridWidth - 16));
        fpsBoostControl.visible = tab == Tab.MODULES
                && moduleFilter == ModuleFilter.PERFORMANCE && !moduleSearch;
        if (fpsBoostControl.visible) {
            fpsBoostControl.setChecked(TidalConfig.fpsBoostEnabled);
        }
        for (TidalUi.ActionButton button : contextButtons) {
            String label = button.getMessage().getString();
            button.highlighted = switch (tab) {
                case MODULES -> java.util.Arrays.stream(ModuleFilter.values())
                        .anyMatch(filter -> filter.label.equals(label)
                                && filter == moduleFilter);
                case MODS -> java.util.Arrays.stream(ModFilter.values())
                        .anyMatch(filter -> filter.label.equals(label) && filter == modFilter);
                case COSMETICS -> java.util.Arrays.stream(CosmeticsSection.values())
                        .anyMatch(section -> section.label.equals(label)
                                && section == cosmeticsSection);
                case SETTINGS -> java.util.Arrays.stream(SETTINGS_SECTIONS)
                        .anyMatch(section -> section.label.equals(label)
                                && section == settingsSection);
                default -> false;
            };
        }

        galleryButton.visible = false;
        galleryButton.setPosition(gridX + TidalUi.CARD_CONTENT_INSET, gridY + 245);
        for (AbstractWidget control : settingsControls) {
            boolean inCategory = !moduleSearch && tab == Tab.SETTINGS
                    && settingsControlSections.get(control) == settingsSection;
            control.visible = inCategory && (query.isEmpty()
                    || matchesSearchText(control.getMessage().getString(), query)
                    || matchesSearchText(settingsSection.label, query))
                    && control.getY() >= gridY + 58
                    && control.getBottom() <= footerY - 10;
        }
        layoutCosmeticsControls();
        for (AbstractWidget control : hudControls) {
            control.visible = !moduleSearch && tab == Tab.HUD
                    && hudControlSections.get(control) == hudSection;
        }

        int firstRow = page * rowsPerPage;
        int cardIndex = 0;
        for (GridEntry entry : entries) {
            int localRow = entry.row - firstRow;
            if (localRow < 0 || localRow >= rowsPerPage) continue;
            if (cardIndex < moduleCards.size()) {
                TidalModule module = entry.module;
                TidalUi.ModuleRow card = moduleCards.get(cardIndex++);
                int x = gridColumnX(entry.column);
                int performanceToolsHeight = tab == Tab.MODULES
                        && moduleFilter == ModuleFilter.PERFORMANCE && query.isEmpty() ? 38 : 0;
                int y = gridY + performanceToolsHeight + localRow * ROW_PITCH;
                card.setRectangle(gridColumnWidth(entry.column), CARD_HEIGHT, x, y);
                card.setModule(module, () -> selectModule(module), () -> toggleModule(module));
                card.visible = true;
            }
        }
        int firstMod = page * columns * modRowsPerPage;
        for (int i = 0; i < columns * modRowsPerPage; i++) {
            int entryIndex = firstMod + i;
            if (entryIndex >= installedMods.size() || i >= modCards.size()) break;
            TidalModManager.ModEntry entry = installedMods.get(entryIndex);
            TidalUi.InstalledModRow card = modCards.get(i);
            int row = i / columns;
            int column = i % columns;
            card.setRectangle(gridColumnWidth(column), 76,
                    gridColumnX(column),
                    gridY + 58 + row * 84);
            card.setEntry(entry);
            card.visible = tab == Tab.MODS;
        }

        boolean gridTab = moduleSearch || tab == Tab.MODULES
                || (tab == Tab.HUD && hudSection == HudSection.ELEMENTS);
        hudToggleButton.visible = tab == Tab.HUD && hudSection == HudSection.ELEMENTS;
        editHudButton.visible = !moduleSearch && tab == Tab.HUD
                && hudSection == HudSection.ELEMENTS;
        resetButton.visible = false;
        modsExportButton.visible = tab == Tab.MODS;
        previousButton.visible = gridTab && pageCount > 1;
        nextButton.visible = gridTab && pageCount > 1;
        previousButton.active = page > 0;
        nextButton.active = page + 1 < pageCount;
        footerPageLabel = "Page " + (page + 1) + " of " + pageCount;
        pagerLabelWidth = TidalUi.textWidth(font, footerPageLabel);
        int nextX = menuX + menuWidth - FOOTER_INSET - PAGER_BUTTON_WIDTH;
        int previousX = nextX - FOOTER_CONTROL_GAP - pagerLabelWidth
                - FOOTER_CONTROL_GAP - PAGER_BUTTON_WIDTH;
        previousButton.setPosition(previousX, footerControlY);
        nextButton.setPosition(nextX, footerControlY);
        pagerLabelX = previousX + PAGER_BUTTON_WIDTH + FOOTER_CONTROL_GAP;
        hudToggleButton.setMessage(Component.literal(
                TidalConfig.hudEnabled ? "HUD: On" : "HUD: Off"));
    }

    private void layoutCosmeticsControls() {
        if (zoomOutButton == null || zoomInButton == null
                || enableAquaCosmeticsControl == null
                || equippedSkinIntegrationControl == null) return;
        boolean cosmeticsVisible = tab == Tab.COSMETICS && !isGlobalModuleSearch(
                search == null ? searchValue.trim() : search.getValue().trim());
        int contentX = gridX + 8;
        int contentWidth = Math.max(1, gridWidth - 16);
        skinPreviewX = gridX + 10;
        skinPreviewY = gridY + 50;
        skinPreviewWidth = Math.max(1, gridWidth - 20);
        skinPreviewHeight = Math.max(1, gridHeight - 56);

        boolean skinPage = cosmeticsVisible && cosmeticsSection == CosmeticsSection.SKIN;
        zoomOutButton.setPosition(skinPreviewX + skinPreviewWidth - 72,
                skinPreviewY + skinPreviewHeight - 32);
        zoomInButton.setPosition(skinPreviewX + skinPreviewWidth - 36,
                skinPreviewY + skinPreviewHeight - 32);
        zoomOutButton.visible = skinPage && TidalConfig.enableAquaCosmetics
                && TidalConfig.showEquippedSkinIntegration && minecraft.player != null;
        zoomInButton.visible = zoomOutButton.visible;
        boolean controlsPage = cosmeticsVisible
                && cosmeticsSection == CosmeticsSection.CONTROLS;
        enableAquaCosmeticsControl.setPosition(contentX, gridY + 72);
        enableAquaCosmeticsControl.setWidth(contentWidth);
        enableAquaCosmeticsControl.setChecked(TidalConfig.enableAquaCosmetics);
        equippedSkinIntegrationControl.setPosition(contentX, gridY + 124);
        equippedSkinIntegrationControl.setWidth(contentWidth);
        equippedSkinIntegrationControl.setChecked(TidalConfig.showEquippedSkinIntegration);
        for (AbstractWidget control : cosmeticsControls) control.visible = controlsPage;
    }

    private void selectModule(TidalModule module) {
        if (selected != module) modulePreferenceScrollOffset = 0;
        selected = module;
        selectedForRender = module;
        detailModule = module;
        inspectorOpen = false;
        capturingKey = false;
        switchTab(Tab.MODULE_DETAIL);
    }

    private void drawModuleDetailPage(GuiGraphicsExtractor graphics) {
        if (detailModule == null) {
            TidalUi.strongLabel(graphics, font, "Module unavailable",
                    gridX + 8, gridY + 8, TidalUi.SECONDARY);
            return;
        }
        TidalUi.strongLabel(graphics, font, detailModule.name,
                gridX + 8, gridY + 8, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, TidalUi.fitText(font, detailModule.description,
                        Math.max(1, gridWidth - 16)),
                gridX + 8, gridY + 24, TidalUi.SECONDARY);
        int contentY = gridY + 58;
        int controlWidth = Math.max(1, gridWidth - 16);
        int halfWidth = Math.max(1, (controlWidth - 8) / 2);
        for (int i = 0; i < modulePreferenceControls.size(); i++) {
            AbstractWidget control = modulePreferenceControls.get(i);
            boolean relevant = false;
            int controlX = gridX + 8;
            int controlY = contentY;
            if (detailModule.id.equals("custom_crosshair") && i < 7) {
                relevant = true;
                controlX = i == 1 || i == 2
                        ? gridX + 8 + (i == 2 ? halfWidth + 8 : 0)
                        : gridX + 8;
                controlY = contentY + (i < 1 ? i * 44 : i * 44);
            } else if (detailModule.id.equals("fullbright") && i == 7) {
                relevant = true;
            } else if (detailModule.id.equals("zoom") && i >= 8) {
                relevant = true;
                controlY = contentY + (i - 8) * 44;
            }
            if (relevant) {
                control.setPosition(controlX, controlY);
                control.setWidth(i < 7 && (i == 1 || i == 2) ? halfWidth : controlWidth);
                control.visible = true;
            } else {
                control.visible = false;
            }
        }
    }

    private void toggleModule(TidalModule module) {
        module.enabled = !module.enabled;
        if (module.enabled) TidalHud.placeInAvailableSpace(module);
        TidalConfig.save();
        updateVisibleWidgets();
    }

    private void updateInspectorLayout() {
        if (inspector == null) return;
        int inspectorWidth = Math.min(224, Math.max(180,
                menuWidth - GRID_INSET * 2));
        int descriptionLines = selected == null ? 1 : TidalUi.wrapText(font,
                selected.description, inspectorWidth - INSPECTOR_INSET * 2).size();
        int desiredHeight = selected != null && selected.implemented
                ? selected.id.equals("custom_crosshair") ? 360
                : selected.id.equals("fullbright") ? 204
                : selected.id.equals("zoom") ? 260
                : Math.max(144, 108 + descriptionLines * font.lineHeight)
                : Math.max(106, 80 + descriptionLines * font.lineHeight);
        int inspectorHeight = Math.min(desiredHeight,
                Math.max(1, footerY - gridY - 8));
        int x = menuX + (menuWidth - inspectorWidth) / 2;
        int y = menuY + (menuHeight - inspectorHeight) / 2;
        x = Math.max(menuX + INSPECTOR_INSET,
                Math.min(x, menuX + menuWidth - inspectorWidth - INSPECTOR_INSET));
        y = Math.max(gridY, Math.min(y, footerY - inspectorHeight - 4));
        inspector.setContext(selected, inspectorOpen, x, y, inspectorWidth, inspectorHeight);
        layoutModulePreferenceControls(selected, inspectorOpen, x, y, inspectorWidth);
    }

    private void layoutModulePreferenceControls(TidalModule module, boolean open,
                                                int x, int y, int width) {
        int contentX = x + INSPECTOR_INSET;
        int contentWidth = Math.max(1, width - INSPECTOR_INSET * 2);
        int halfWidth = Math.max(1, (contentWidth - 8) / 2);
        boolean crosshair = module != null && module.id.equals("custom_crosshair");
        int inspectorHeight = inspector == null ? 0 : inspector.getHeight();
        int maxScroll = crosshair ? modulePreferenceMaxScroll(inspectorHeight) : 0;
        modulePreferenceScrollOffset = Math.max(0,
                Math.min(modulePreferenceScrollOffset, maxScroll));
        int rowY = y + CROSSHAIR_SETTINGS_TOP - modulePreferenceScrollOffset;
        int[] rowOffsets = {0, 48, 48, 88, 126, 154, 182};
        int[] xOffsets = {0, 0, halfWidth + 8, 0, 0, 0, 0};
        for (int i = 0; i < modulePreferenceControls.size(); i++) {
            AbstractWidget control = modulePreferenceControls.get(i);
            if (i < 7) {
                control.setPosition(contentX + xOffsets[i], rowY + rowOffsets[i]);
                boolean insideViewport = !crosshair
                        || control.getY() >= y + CROSSHAIR_SETTINGS_TOP
                        && control.getY() + control.getHeight()
                        <= y + inspectorHeight - INSPECTOR_SETTINGS_FOOTER;
                control.visible = open && crosshair && insideViewport;
            } else if (i == 7) {
                control.setPosition(contentX, rowY);
                control.visible = open && module != null && module.id.equals("fullbright");
            } else {
                control.setPosition(contentX, rowY + (i - 8) * 44);
                control.visible = open && module != null && module.id.equals("zoom");
            }
        }
    }

    private static int modulePreferenceMaxScroll(int inspectorHeight) {
        int viewportHeight = Math.max(0, inspectorHeight - CROSSHAIR_SETTINGS_TOP
                - INSPECTOR_SETTINGS_FOOTER);
        return Math.max(0, CROSSHAIR_SETTINGS_CONTENT_HEIGHT - viewportHeight);
    }

    private void closeInspector() {
        inspectorOpen = false;
        capturingKey = false;
        if (inspector != null) {
            inspector.setContext(selected, false, inspector.getX(), inspector.getY(),
                    inspector.getWidth(), inspector.getHeight());
            layoutModulePreferenceControls(selected, false, inspector.getX(), inspector.getY(),
                    inspector.getWidth());
        }
    }

    private static String keyName(int keyCode) {
        if (keyCode == 0) return "Unbound";
        if (keyCode < 0) return "Mouse " + (-keyCode);
        return InputConstants.Type.KEYSYM.getOrCreate(keyCode).getDisplayName().getString();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        TidalClient.GRAPHINE_BACKEND.prepare(graphics);
        float uiScale = TidalUiScale.forViewport(width, height, TidalConfig.uiScale);
        renderUiScale = uiScale;
        float progress = transitionProgress();
        TidalUi.setFrameAlpha(progress);
        float scale = TRANSITION_SCALE + (1.0f - TRANSITION_SCALE) * progress;
        float pageSlide = 0f;
        if (TidalConfig.pageTransitions && !TidalConfig.reduceMotion
                && TidalConfig.uiAnimations) {
            float pageProgress = GraphineComposer.motion().value(pageMotionId, 1.0f);
            pageSlide = (1.0f - pageProgress) * 10.0f * pageDirection;
        }
        renderTransitionScale = scale;
        renderTransitionOffsetY = TRANSITION_OFFSET_Y * (1f - progress);
        renderPageSlide = pageSlide;
        mouseX = (int) Math.round(mapPointerX(mouseX));
        mouseY = (int) Math.round(mapPointerY(mouseY));
        prepareGraphineUiRoot(graphics, uiScale, progress, pageSlide);
        DrawContext composerContext = GraphineComposer.context();
        if (composerContext == null) {
            TidalClient.GRAPHINE_BACKEND.release();
            return;
        }
        composerContext.push();
        composerContext.translate(0f, TRANSITION_OFFSET_Y * (1f - progress));
        composerContext.scaleAbout(width / 2f, height / 2f, scale);
        composerContext.translate(pageSlide, 0f);
        TidalUi.label(graphics, font, "WORKSPACE", menuX + 18, menuY + 78,
                TidalUi.LABEL);
        TidalUi.label(graphics, font, "PREFERENCES", menuX + 18, menuY + 188,
                TidalUi.LABEL);
        int logoSize = 30;
        int logoX = menuX + 14;
        int logoY = menuY + 14;
        GraphineComposer.fillRect(graphics, logoX, logoY, logoSize, logoSize,
                8f, TidalTheme.ACCENT);
        TidalUi.centeredLabel(graphics, font, "T", logoX + logoSize / 2,
                logoY + (logoSize - font.lineHeight) / 2, TidalUi.PRIMARY);
        int brandTextX = logoX + logoSize + 7;
        int brandTextWidth = Math.max(1, menuX + sidebarWidth - brandTextX - 10);
        TidalUi.strongLabel(graphics, font, TidalUi.fitText(font, "TIDAL", brandTextWidth),
                brandTextX, menuY + 14,
                TidalUi.PRIMARY);
        TidalUi.label(graphics, font,
                TidalUi.fitText(font, "by Graphine Studios", brandTextWidth),
                brandTextX, menuY + 30,
                TidalUi.SECONDARY);
        String accountName = minecraft.player == null
                ? minecraft.getUser().getName() : minecraft.player.getName().getString();
        TidalAquaIntegration.AccountStatus aquaStatus = TidalClient.aquaAccountStatus();
        if (aquaStatus == TidalAquaIntegration.AccountStatus.CONNECTED) {
            String aquaUsername = TidalClient.authenticatedAquaUsername();
            if (aquaUsername != null && !aquaUsername.isBlank()) accountName = aquaUsername;
        }
        String accountStatusLabel = "TIDAL NETWORK";
        int accountStatusColor = switch (aquaStatus) {
            case CONNECTED -> TidalTheme.SUCCESS;
            case NOT_SIGNED_IN -> TidalTheme.SECONDARY;
            case SESSION_EXPIRED -> TidalTheme.WARNING;
            case CONNECTION_UNAVAILABLE -> TidalTheme.ERROR;
        };
        int accountY = footerY - 13;
        int accountX = menuX + 8;
        int accountWidth = Math.max(1, sidebarWidth - 16);
        TidalUi.drawAsset(graphics, "tidal/ui/polyglass_card", accountX, accountY,
                accountWidth, 34,
                TidalUi.withAlpha(0xFFFFFFFF,
                        Math.round(TidalConfig.sidebarOpacity * 255)),
                "status-box", false, false, false);
        Identifier accountHead = DefaultPlayerSkin.getDefaultSkin().body().texturePath();
        if (minecraft.player != null && minecraft.player.getSkin() != null) {
            accountHead = minecraft.player.getSkin().body().texturePath();
        }
        drawRoundedSkinHead(graphics, accountHead, accountX + 5, accountY + 7, 20);
        int profileTextX = accountX + 30;
        int profileTextWidth = Math.max(1, accountWidth - 30 - 16);
        TidalUi.label(graphics, font,
                TidalUi.fitText(font, accountStatusLabel, profileTextWidth), profileTextX,
                accountY + 4, TidalTheme.SECONDARY);
        TidalUi.strongLabel(graphics, font,
                TidalUi.fitText(font, accountName, profileTextWidth),
                profileTextX, accountY + 18, TidalUi.PRIMARY);
        GraphineComposer.fillRect(graphics, accountX + accountWidth - 11, accountY + 6,
                6, 6, 3f, accountStatusColor);
        TidalUi.label(graphics, font, "Tidal 1.0 Beta",
                accountX + 8, accountY - 12, TidalTheme.SECONDARY);

        String query = search == null ? searchValue.trim().toLowerCase(Locale.ROOT)
                : search.getValue().trim().toLowerCase(Locale.ROOT);
        boolean globalModuleSearch = isGlobalModuleSearch(query);
        if (!globalModuleSearch && tab == Tab.COSMETICS) {
            TidalUi.strongLabel(graphics, font, "Coming soon",
                    gridX + 8, gridY + 8, TidalUi.MUTED);
        } else if (tab == Tab.MODULE_DETAIL) {
            drawModuleDetailPage(graphics);
        } else if (!globalModuleSearch && tab == Tab.SETTINGS) {
            drawStaticCategory(graphics);
        } else if (tab == Tab.PROFILES) {
            drawProfilesPage(graphics, mouseX, mouseY);
        } else if (tab == Tab.KEYBINDS) {
            drawKeybindsPage(graphics, mouseX, mouseY);
        } else if (tab == Tab.THEMES) {
            drawThemesPage(graphics, mouseX, mouseY);
        } else if (tab == Tab.PREFERENCES) {
            drawPreferencesPage(graphics, mouseX, mouseY);
        } else if (!globalModuleSearch && tab == Tab.MODS) {
            String modsTitle = "Features";
            String modsDetail = "Coming soon";
            TidalUi.strongLabel(graphics, font, modsTitle, gridX + 4,
                    gridY + 4, TidalUi.PRIMARY);
            TidalUi.label(graphics, font, TidalUi.fitText(font, modsDetail,
                            Math.max(0, gridWidth - 8)),
                    gridX + 4, gridY + 18, TidalUi.SECONDARY);
            if (installedMods.isEmpty()) {
                TidalUi.strongLabel(graphics, font,
                        searchValue.isBlank() ? "No mods in this view."
                                : "No mods match this search.",
                        gridX + 4, gridY + 64, TidalUi.SECONDARY);
            }

        } else if (!globalModuleSearch && tab == Tab.HUD
                && hudSection == HudSection.LAYOUTS) {
            drawSectionIntro(graphics, "HUD layouts",
                    "Position, snap, and reset the elements shown in game.");
        } else if (!globalModuleSearch && tab == Tab.HUD
                && hudSection == HudSection.APPEARANCE) {
            drawSectionIntro(graphics, "HUD appearance",
                    "Surface style and accent color for every HUD element.");
        } else if (implementedModules.isEmpty() && tab != Tab.MODS
                && tab != Tab.COSMETICS) {
            boolean searching = search == null ? !searchValue.isBlank()
                    : !search.getValue().isBlank();
            String title = searching ? "No modules match this search."
                    : tab == Tab.MODULES ? "No available modules in this category."
                    : "No HUD modules are available.";
            String detail = searching ? "Try a different name or clear the search."
                    : "Change the category or search for another feature.";
            TidalUi.strongLabel(graphics, font, title, gridX + 4, gridY + 8,
                    TidalUi.SECONDARY);
            TidalUi.label(graphics, font, detail, gridX + 4,
                    gridY + 8 + font.lineHeight + 3, TidalUi.MUTED);
        }
        if (pageCount > 1 && previousButton.visible && nextButton.visible) {
            int pillX = previousButton.getX() - 4;
            int pillY = footerControlY - 3;
            int pillRight = nextButton.getX() + nextButton.getWidth() + 4;
            TidalUi.drawAsset(graphics, "tidal/ui/polyglass_card", pillX, pillY,
                    pillRight - pillX, FOOTER_CONTROL_HEIGHT + 6);
        }
        for (var child : children()) {
            if (child instanceof AbstractWidget widget && widget.visible) {
                TidalUi.renderComposerWidget(widget, graphics, mouseX, mouseY, delta);
            }
        }
        if (!TidalConfig.firstLaunchMessageDismissed) {
            int boxWidth = Math.min(320, width - 32);
            int boxX = (width - boxWidth) / 2;
            int boxY = height - 92;
            TidalUi.drawAsset(graphics, "tidal/ui/polyglass_card",
                    boxX, boxY, boxWidth, 58, 0xFFFFFFFF,
                    "first-launch-message", false, false, false);
            TidalUi.strongLabel(graphics, font, "Navigate Tidal",
                    boxX + 12, boxY + 8, TidalTheme.PRIMARY);
            TidalUi.label(graphics, font,
                    "Use Modules, Profiles, Keybinds, Themes, and Preferences.",
                    boxX + 12, boxY + 24, TidalTheme.SECONDARY);
            TidalUi.label(graphics, font, "Click here to dismiss",
                    boxX + 12, boxY + 42, TidalTheme.MUTED);
        }
        if ((tab == Tab.HUD && hudSection == HudSection.ELEMENTS
                || tab == Tab.MODULES || tab == Tab.MODS) && pageCount > 1) {
            TidalUi.centeredLabel(graphics, font, footerPageLabel,
                    pagerLabelX + pagerLabelWidth / 2,
                    footerControlY + (FOOTER_CONTROL_HEIGHT - font.lineHeight) / 2,
                    TidalUi.PRIMARY);
        }

        composerContext.pop();
        Graphine.INSTANCE.submit(graphineUiRoot.getList(),
                graphineViewportWidthPx, graphineViewportHeightPx);
        GraphineComposer.detach();
        TidalUi.setFrameAlpha(1.0f);
        GraphineGlassRenderer.endUiRoot();
        TidalClient.GRAPHINE_BACKEND.release();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                  float delta) {
        if (minecraft.level == null) extractPanorama(graphics, delta);
        minecraft.gui.hud.extractDeferredSubtitles();
    }

    private static void drawRoundedSkinHead(GuiGraphicsExtractor graphics, Identifier texture,
                                            int x, int y, int size) {
        TidalUi.drawAsset(graphics, "tidal/ui/polyglass_card", x, y, size, size,
                0xFFFFFFFF, "profile-avatar", false, false, false);
        GraphineComposer.drawIcon(graphics, "profile", x + size / 4, y + size / 4,
                Math.max(1, size / 2), TidalTheme.ACCENT);
    }

    private void drawCosmeticsPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        String title = cosmeticsSection.label;
        String subtitle = switch (cosmeticsSection) {
            case SKIN -> "Preview the Minecraft skin currently equipped by this player.";
            case CONTROLS -> "Control which equipped-skin previews Tidal displays.";
        };
        TidalUi.strongLabel(graphics, font, title, gridX + 8, gridY + 4, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, TidalUi.fitText(font, subtitle,
                Math.max(1, gridWidth - 16)), gridX + 8, gridY + 20, TidalUi.SECONDARY);

        if (cosmeticsSection == CosmeticsSection.SKIN) {
            TidalUi.panel(graphics, skinPreviewX, skinPreviewY,
                    skinPreviewWidth, skinPreviewHeight, TidalTheme.ELEVATED, 8);
            if (!TidalConfig.enableAquaCosmetics) {
                TidalUi.centeredLabel(graphics, font, "Aqua Cosmetics are disabled",
                        skinPreviewX + skinPreviewWidth / 2,
                        skinPreviewY + skinPreviewHeight / 2 - font.lineHeight,
                        TidalUi.SECONDARY);
                return;
            }
            if (!TidalConfig.showEquippedSkinIntegration) {
                TidalUi.centeredLabel(graphics, font, "Equipped skin preview is hidden",
                        skinPreviewX + skinPreviewWidth / 2,
                        skinPreviewY + skinPreviewHeight / 2 - font.lineHeight,
                        TidalUi.SECONDARY);
                return;
            }
            if (minecraft.player == null) {
                Identifier fallback = DefaultPlayerSkin.getDefaultSkin().body().texturePath();
                drawRoundedSkinHead(graphics, fallback,
                        skinPreviewX + (skinPreviewWidth - 42) / 2,
                        skinPreviewY + (skinPreviewHeight - 42) / 2 - 12, 42);
                TidalUi.centeredLabel(graphics, font, "Join a world to preview your equipped skin",
                        skinPreviewX + skinPreviewWidth / 2,
                        skinPreviewY + skinPreviewHeight - 48, TidalUi.SECONDARY);
                return;
            }
            EntityRenderState renderState = minecraft.getEntityRenderDispatcher()
                    .extractEntity(minecraft.player, delta);
            renderState.shadowPieces.clear();
            renderState.outlineColor = EntityRenderState.NO_OUTLINE;
            if (renderState instanceof LivingEntityRenderState living) {
                living.bodyRot = 180.0f + previewRotation;
                living.yRot = previewRotation;
                living.xRot = 0.0f;
            }
            graphics.entity(renderState, previewZoom, new Vector3f(0.0f, 0.0f, 0.0f),
                    new Quaternionf().rotateZ((float) Math.PI), new Quaternionf(),
                    skinPreviewX + 8, skinPreviewY + 22,
                    skinPreviewX + skinPreviewWidth - 8,
                    skinPreviewY + skinPreviewHeight - 34);
            String model = minecraft.player.getSkin() == null ? "Default"
                    : TidalUi.displayWords(minecraft.player.getSkin().model().toString());
            TidalUi.label(graphics, font, "Equipped Minecraft skin · " + model,
                    skinPreviewX + 12, skinPreviewY + 8, TidalUi.SECONDARY);
        } else {
            TidalUi.label(graphics, font,
                    "Enable Aqua Cosmetics controls the preview; the skin option affects only this page.",
                    gridX + 8, gridY + 52, TidalUi.SECONDARY);
        }
    }

    private void drawSectionIntro(GuiGraphicsExtractor graphics, String title, String detail) {
        TidalUi.strongLabel(graphics, font, title, gridX + 4, gridY + 8, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, TidalUi.fitText(font, detail,
                Math.max(0, gridWidth - 8)), gridX + 4, gridY + 26, TidalUi.SECONDARY);
    }

    private void drawProfilesPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        TidalUi.strongLabel(graphics, font, "Profiles", gridX + 8, gridY + 8, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, "Save and switch complete Tidal configurations.",
                gridX + 8, gridY + 24, TidalUi.SECONDARY);

        int y = gridY + 50;
        for (String name : TidalConfig.configProfileNames()) {
            if (y + 44 > footerY - 8) break;
            boolean active = name.equals(TidalConfig.activeConfigProfile);
            boolean hovered = mouseX >= gridX + 8 && mouseX < gridX + gridWidth - 8
                    && mouseY >= y && mouseY < y + 40;
            TidalUi.drawAsset(graphics, active ? "tidal/ui/polyglass_module_card_hover"
                            : "tidal/ui/polyglass_module_card",
                    gridX + 8, y, gridWidth - 16, 40,
                    TidalUi.withAlpha(0xFFFFFFFF, hovered ? 255 : 220),
                    "profile-card", active, hovered, false);
            TidalUi.strongLabel(graphics, font, name, gridX + 20, y + 8, TidalUi.PRIMARY);
            String status = active ? "Active profile"
                    : name.equals("Default") ? "Default profile" : "Click to load";
            TidalUi.label(graphics, font, status,
                    gridX + 20, y + 24, TidalTheme.MUTED);
            y += 46;
        }

        int actionY = footerY - 34;
        int buttonWidth = Math.min(150, (gridWidth - 24) / 3);
        TidalUi.drawAsset(graphics, "tidal/ui/button_primary",
                gridX + 8, actionY, buttonWidth, 26);
        TidalUi.centeredLabel(graphics, font, "New profile",
                gridX + 8 + buttonWidth / 2, actionY + 8, TidalUi.PRIMARY);
        TidalUi.drawAsset(graphics, "tidal/ui/button_secondary",
                gridX + 12 + buttonWidth, actionY, buttonWidth, 26);
        TidalUi.centeredLabel(graphics, font, "Save active",
                gridX + 12 + buttonWidth + buttonWidth / 2, actionY + 8, TidalUi.PRIMARY);
        TidalUi.drawAsset(graphics, "tidal/ui/button_secondary",
                gridX + 16 + buttonWidth * 2, actionY, buttonWidth, 26);
        TidalUi.centeredLabel(graphics, font, "Open folder",
                gridX + 16 + buttonWidth * 2 + buttonWidth / 2, actionY + 8, TidalUi.PRIMARY);
    }

    private boolean handleProfilesClick(MouseButtonEvent event) {
        int y = gridY + 50;
        for (String name : TidalConfig.configProfileNames()) {
            if (y + 40 <= footerY - 8
                    && event.x() >= gridX + 8 && event.x() < gridX + gridWidth - 8
                    && event.y() >= y && event.y() < y + 40) {
                if (event.button() == 1) {
                    if (!name.equals("Default") && TidalConfig.deleteConfigProfile(name)) {
                        showProfileToast("Deleted profile", name);
                        refreshContent();
                    } else if (name.equals("Default")) {
                        showProfileToast("Cannot delete", "The Default profile is protected");
                    }
                    return true;
                }
                if (InputConstants.isKeyDown(minecraft.getWindow(),
                        GLFW.GLFW_KEY_LEFT_SHIFT)
                        || InputConstants.isKeyDown(minecraft.getWindow(),
                        GLFW.GLFW_KEY_RIGHT_SHIFT)) {
                    if (!name.equals("Default")) {
                        String renamed = name + " copy";
                        int suffix = 2;
                        while (TidalConfig.configProfileNames().contains(renamed)) {
                            renamed = name + " copy " + suffix++;
                        }
                        if (TidalConfig.renameConfigProfile(name, renamed)) {
                            showProfileToast("Renamed profile", renamed);
                            refreshContent();
                        }
                    } else {
                        showProfileToast("Cannot rename", "The Default profile is protected");
                    }
                    return true;
                }
                if (TidalConfig.loadConfigProfile(name)) {
                    showProfileToast("Loaded profile", name);
                    TidalTheme.apply(TidalConfig.lightTheme, TidalConfig.themeAccent);
                    refreshContent();
                } else {
                    showProfileToast("Could not load profile", name);
                }
                return true;
            }
            y += 46;
        }
        int actionY = footerY - 34;
        int buttonWidth = Math.min(150, (gridWidth - 24) / 3);
        if (event.y() >= actionY && event.y() < actionY + 26) {
            if (event.x() >= gridX + 8 && event.x() < gridX + 8 + buttonWidth) {
                int suffix = 2;
                String name = "Profile";
                while (TidalConfig.configProfileNames().contains(name)) {
                    name = "Profile " + suffix++;
                }
                if (TidalConfig.saveConfigProfile(name)) showProfileToast("Created profile", name);
                return true;
            }
            if (event.x() >= gridX + 12 + buttonWidth
                    && event.x() < gridX + 12 + buttonWidth * 2) {
                if (TidalConfig.saveConfigProfile(TidalConfig.activeConfigProfile)) {
                    showProfileToast("Saved profile", TidalConfig.activeConfigProfile);
                }
                return true;
            }
            if (event.x() >= gridX + 16 + buttonWidth * 2
                    && event.x() < gridX + 16 + buttonWidth * 3) {
                openConfigFolder();
                return true;
            }
        }
        return false;
    }

    private void showProfileToast(String title, String detail) {
        net.minecraft.client.gui.components.toasts.SystemToast.add(
                minecraft.gui.toastManager(),
                new net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId(),
                Component.literal(title), Component.literal(detail));
    }

    private void openConfigFolder() {
        try {
            java.nio.file.Path folder = TidalConfig.configFolder();
            java.nio.file.Files.createDirectories(folder);
            java.awt.Desktop.getDesktop().open(folder.toFile());
        } catch (Exception exception) {
            showProfileToast("Could not open profiles folder",
                    "Check the Tidal config directory");
        }
    }

    private void drawKeybindsPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        TidalUi.strongLabel(graphics, font, "Keybinds", gridX + 8, gridY + 8, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, "Click a binding to rebind. Right-click to clear.",
                gridX + 8, gridY + 24, TidalUi.SECONDARY);
        String query = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        int y = gridY + 50;
        int shown = 0;
        for (TidalModule module : TidalModules.all()) {
            if (!module.implemented) continue;
            String searchable = (module.name + " " + module.group.name() + " " + module.id)
                    .toLowerCase(Locale.ROOT);
            if (!query.isEmpty() && !searchable.contains(query)) continue;
            if (y + 34 > footerY - 8) break;
            String conflict = TidalKeybinds.conflict(module);
            boolean hovered = mouseX >= gridX + 8 && mouseX < gridX + gridWidth - 8
                    && mouseY >= y && mouseY < y + 30;
            TidalUi.drawAsset(graphics, hovered ? "tidal/ui/polyglass_module_card_hover"
                            : "tidal/ui/polyglass_module_card",
                    gridX + 8, y, gridWidth - 16, 30);
            TidalUi.label(graphics, font, TidalUi.fitText(font,
                            module.name + (keybindCapturing == module ? " · Press a key" : ""),
                            Math.max(80, gridWidth / 2)),
                    gridX + 18, y + 9, TidalUi.PRIMARY);
            int bindingX = gridX + gridWidth - 180;
            TidalUi.strongLabel(graphics, font,
                    TidalKeybinds.displayName(module.keyCode),
                    bindingX, y + 9,
                    conflict.isEmpty() ? TidalUi.SECONDARY : TidalTheme.ERROR);
            if (!conflict.isEmpty()) {
                TidalUi.label(graphics, font, TidalUi.fitText(font, conflict, 150),
                        bindingX + 74, y + 9, TidalTheme.ERROR);
            }
            y += 34;
            shown++;
        }
        if (shown == 0) {
            TidalUi.strongLabel(graphics, font, "No keybinds match this search.",
                    gridX + 8, gridY + 56, TidalUi.SECONDARY);
        }
    }

    private boolean handleKeybindsClick(MouseButtonEvent event) {
        String query = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        int y = gridY + 50;
        for (TidalModule module : TidalModules.all()) {
            if (!module.implemented) continue;
            String searchable = (module.name + " " + module.group.name() + " " + module.id)
                    .toLowerCase(Locale.ROOT);
            if (!query.isEmpty() && !searchable.contains(query)) continue;
            if (y + 30 > footerY - 8) break;
            if (event.x() >= gridX + 8 && event.x() < gridX + gridWidth - 8
                    && event.y() >= y && event.y() < y + 30) {
                if (event.button() == 1) {
                    TidalKeybinds.setKeyCode(module, 0);
                    TidalSounds.playClick("TidalKeybinds.clear");
                } else if (event.button() == 0) {
                    keybindCapturing = module;
                } else if (event.button() == 2) {
                    keybindCapturing = null;
                }
                return true;
            }
            y += 34;
        }
        if (event.button() == 0 && keybindCapturing != null) {
            keybindCapturing = null;
        }
        return false;
    }

    private void drawThemesPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        TidalUi.strongLabel(graphics, font, "Themes", gridX + 8, gridY + 8, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, "Light/dark mode and accent changes apply immediately.",
                gridX + 8, gridY + 24, TidalUi.SECONDARY);

        int y = gridY + 54;
        drawPreferenceRow(graphics, "Appearance",
                TidalConfig.lightTheme ? "Light" : "Dark",
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 42;
        TidalUi.label(graphics, font, "Accent", gridX + 12, y, TidalUi.PRIMARY);
        int[] accents = {0xFF2B52FB, 0xFF8B5CF6, 0xFF10B981, 0xFFF59E0B,
                0xFFEF4444, 0xFF06B6D4};
        int size = 24;
        int x = gridX + 82;
        for (int accent : accents) {
            boolean selected = TidalConfig.themeAccent == accent;
            GraphineComposer.fillRect(graphics, x - 2, y - 2, size + 4, size + 4,
                    3f, selected ? 0xFFFFFFFF : TidalTheme.BORDER);
            GraphineComposer.fillRect(graphics, x, y, size, size, 2f, accent);
            x += size + 10;
        }
        y += 42;
        drawPreferenceRow(graphics, "Live preview",
                TidalConfig.themeAccent == TidalTheme.DEFAULT_ACCENT ? "Tidal blue" : "Custom accent",
                gridX + 8, y, gridWidth - 16, 58, mouseX, mouseY);
        TidalUi.drawAsset(graphics, "tidal/ui/polyglass_module_card_hover",
                gridX + 18, y + 24, gridWidth - 36, 26,
                TidalUi.withAlpha(TidalConfig.themeAccent, 180),
                "theme-preview", true, false, false);
        y += 66;
        drawPreferenceRow(graphics, "Page opacity",
                String.format(Locale.ROOT, "%.0f%%", TidalConfig.pageOpacity * 100),
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 38;
        drawPreferenceRow(graphics, "Sidebar opacity",
                String.format(Locale.ROOT, "%.0f%%", TidalConfig.sidebarOpacity * 100),
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 38;
        TidalUi.label(graphics, font, "Backdrop blur is sampled by Graphine's GPU pass.",
                gridX + 10, y + 10, TidalUi.SECONDARY);
    }

    private boolean handleThemesClick(MouseButtonEvent event) {
        if (event.button() != 0) return false;
        int y = gridY + 54;
        if (event.x() >= gridX + 8 && event.x() < gridX + gridWidth - 8
                && event.y() >= y && event.y() < y + 34) {
            TidalConfig.lightTheme = !TidalConfig.lightTheme;
            TidalTheme.apply(TidalConfig.lightTheme, TidalConfig.themeAccent);
            TidalUi.applyThemePalette();
            TidalConfig.save();
            return true;
        }
        y += 42;
        int[] accents = {0xFF2B52FB, 0xFF8B5CF6, 0xFF10B981, 0xFFF59E0B,
                0xFFEF4444, 0xFF06B6D4};
        int size = 24;
        int x = gridX + 82;
        for (int accent : accents) {
            if (event.x() >= x - 2 && event.x() < x + size + 2
                    && event.y() >= y - 2 && event.y() < y + size + 2) {
                TidalConfig.themeAccent = accent;
                TidalTheme.apply(TidalConfig.lightTheme, accent);
                TidalUi.applyThemePalette();
                TidalConfig.save();
                return true;
            }
            x += size + 10;
        }
        y += 66;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.pageOpacity = TidalConfig.pageOpacity >= 1.0f
                    ? 0.35f : Math.min(1.0f, TidalConfig.pageOpacity + 0.05f);
            TidalConfig.save();
            return true;
        }
        y += 38;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.sidebarOpacity = TidalConfig.sidebarOpacity >= 1.0f
                    ? 0.35f : Math.min(1.0f, TidalConfig.sidebarOpacity + 0.05f);
            TidalConfig.save();
            return true;
        }
        return false;
    }

    private void drawPreferencesPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        TidalUi.strongLabel(graphics, font, "Preferences", gridX + 8, gridY + 8, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, "Interface behaviour and motion.",
                gridX + 8, gridY + 24, TidalUi.SECONDARY);
        int y = gridY + 50;
        drawPreferenceRow(graphics, "UI scale",
                String.format(Locale.ROOT, "Auto · %.0f%%",
                        TidalUiScale.forViewport(width, height, TidalConfig.uiScale) * 100),
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 38;
        drawPreferenceRow(graphics, "Reduce transparency",
                TidalConfig.reduceTransparency ? "On" : "Off",
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 38;
        drawPreferenceRow(graphics, "Reduced motion",
                TidalConfig.reduceMotion ? "On" : "Off",
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 38;
        drawPreferenceRow(graphics, "Window/page animation",
                TidalConfig.windowAnimations && TidalConfig.pageTransitions ? "On" : "Off",
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 38;
        drawPreferenceRow(graphics, "Animation duration",
                String.format(Locale.ROOT, "%.0f%%", TidalConfig.motionDurationScale * 100),
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 38;
        drawPreferenceRow(graphics, "Menu key",
                switch (TidalConfig.menuKeyBehaviour) {
                    case 1 -> "Pause game";
                    case 2 -> "Close menu";
                    default -> "Remember page";
                },
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 38;
        drawPreferenceRow(graphics, "Remember last page",
                TidalConfig.rememberLastPage ? "On" : "Off",
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
        y += 38;
        drawPreferenceRow(graphics, "HUD drag opacity",
                String.format(Locale.ROOT, "%.0f%%", TidalConfig.hudDragOpacity * 100),
                gridX + 8, y, gridWidth - 16, 34, mouseX, mouseY);
    }

    private boolean handlePreferencesClick(MouseButtonEvent event) {
        if (event.button() != 0) return false;
        int y = gridY + 50;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.uiScale = TidalConfig.uiScale >= 1.25f ? 0.75f
                    : TidalConfig.uiScale + 0.125f;
            TidalConfig.save();
            init();
            return true;
        }
        y += 38;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.reduceTransparency = !TidalConfig.reduceTransparency;
            TidalConfig.save();
            return true;
        }
        y += 38;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.reduceMotion = !TidalConfig.reduceMotion;
            TidalConfig.save();
            return true;
        }
        y += 38;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.windowAnimations = !TidalConfig.windowAnimations;
            TidalConfig.pageTransitions = TidalConfig.windowAnimations;
            TidalConfig.save();
            return true;
        }
        y += 38;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.motionDurationScale = TidalConfig.motionDurationScale >= 2.0f
                    ? 0.5f : TidalConfig.motionDurationScale + 0.25f;
            TidalConfig.save();
            return true;
        }
        y += 38;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.menuKeyBehaviour = (TidalConfig.menuKeyBehaviour + 1) % 3;
            TidalConfig.save();
            return true;
        }
        y += 38;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.rememberLastPage = !TidalConfig.rememberLastPage;
            TidalConfig.save();
            return true;
        }
        y += 38;
        if (contains(event.x(), event.y(), gridX + 8, y, gridWidth - 16, 34)) {
            TidalConfig.hudDragOpacity = TidalConfig.hudDragOpacity >= 1.0f
                    ? 0.2f : TidalConfig.hudDragOpacity + 0.1f;
            TidalConfig.save();
            return true;
        }
        return false;
    }

    private void drawPreferenceRow(GuiGraphicsExtractor graphics, String title,
                                   String value, int x, int y, int width, int height,
                                   int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + width
                && mouseY >= y && mouseY < y + height;
        TidalUi.drawAsset(graphics, hovered ? "tidal/ui/polyglass_module_card_hover"
                        : "tidal/ui/polyglass_module_card",
                x, y, width, height);
        TidalUi.label(graphics, font, title, x + 12, y + (height - font.lineHeight) / 2,
                TidalUi.PRIMARY);
        TidalUi.strongLabel(graphics, font, value,
                x + width - 12 - font.width(value), y + (height - font.lineHeight) / 2,
                TidalUi.SECONDARY);
    }

    private static boolean contains(double mouseX, double mouseY,
                                    int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width
                && mouseY >= y && mouseY < y + height;
    }

    private float transitionProgress() {
        if (!TidalConfig.uiAnimations) return closingAt == 0 ? 1.0f : 0.0f;
        if (!TidalConfig.windowAnimations) return closingAt == 0 ? 1.0f : 0.0f;
        long start = closingAt == 0 ? openedAt : closingAt;
        long durationMillis = TidalConfig.windowAnimationDurationMillis;
        durationMillis = Math.round(durationMillis * TidalConfig.motionDurationScale);
        if (TidalConfig.reduceMotion) durationMillis = Math.round(durationMillis * 0.55f);
        float raw = Math.max(0.0f, Math.min(1.0f,
                (TidalUi.nowMillis() - start) / (float) durationMillis));
        float eased = 1.0f - (float) Math.pow(1.0f - raw, 3.0);
        return closingAt == 0 ? eased : 1.0f - eased;
    }

    private void drawStaticCategory(GuiGraphicsExtractor graphics) {
        int contentX = gridX + TidalUi.CARD_CONTENT_INSET;
        String title = settingsSection.label;
        String description = switch (settingsSection) {
            case GENERAL -> "Save, back up, export, or restore your client configuration.";
            case GRAPHICS -> "Tidal texture quality and Minecraft video settings.";
            case INPUT -> "Search and rebind Tidal modules; manage core keys in Minecraft Controls.";
        };
        TidalUi.strongLabel(graphics, font, title, contentX, gridY + 8, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, description, contentX, gridY + 26,
                TidalUi.SECONDARY);
        String query = search == null ? searchValue.trim().toLowerCase(Locale.ROOT)
                : search.getValue().trim().toLowerCase(Locale.ROOT);
        if (!query.isEmpty()) {
            boolean anyVisible = false;
            for (AbstractWidget control : settingsControls) {
                if (control.visible) {
                    anyVisible = true;
                    break;
                }
            }
            if (!anyVisible) {
                TidalUi.strongLabel(graphics, font, "No settings match this search.",
                        contentX, gridY + 60, TidalUi.SECONDARY);
                TidalUi.label(graphics, font, "Clear the search to see every option.",
                        contentX, gridY + 78, TidalUi.MUTED);
            }
        }
    }

    private void startClosing() {
        graphineNavigation.clear();
        closingAt = TidalUi.nowMillis();
        closeInspector();
    }

    @Override
    public void tick() {
        super.tick();
        if (closingAt != 0 && TidalUi.nowMillis() - closingAt >= TRANSITION_MILLIS) {
            TidalSounds.stopAmbient();
            minecraft.gui.setScreen(returnScreen);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (closingAt != 0) return true;
        if (tab == Tab.KEYBINDS && keybindCapturing != null) {
            TidalKeybinds.setKeyCode(keybindCapturing,
                    event.key() == 256 ? 0 : event.key());
            keybindCapturing = null;
            TidalSounds.playClick("TidalKeybinds.rebind");
            return true;
        }
        if (event.key() == 256) {
            if (capturingKey) {
                TidalKeybinds.setKeyCode(bindingTarget == null ? selected : bindingTarget, 0);
                capturingKey = false;
                bindingTarget = null;
                refreshContent();
                return true;
            }
            startClosing();
            return true;
        }
        if (capturingKey && (bindingTarget != null || selected != null)) {
            TidalModule target = bindingTarget != null ? bindingTarget : selected;
            TidalKeybinds.setKeyCode(target, event.key());
            capturingKey = false;
            bindingTarget = null;
            refreshContent();
            return true;
        }
        if (graphineUiRoot != null) {
            composerKeyEvent = event;
            boolean handled = graphineUiRoot.keyDown(event.key(), event.modifiers());
            composerKeyEvent = null;
            if (handled) return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (graphineUiRoot != null) {
            composerCharacterEvent = event;
            boolean handled = graphineUiRoot.charTyped(event.codepoint());
            composerCharacterEvent = null;
            if (handled) return true;
        }
        return super.charTyped(event);
    }

    private boolean dispatchComposerKeyDown(KeyEvent event) {
        return super.keyPressed(event);
    }

    private boolean dispatchComposerCharTyped(CharacterEvent event) {
        return super.charTyped(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount,
                                 double verticalAmount) {
        if (graphineUiRoot != null) {
            composerMouseX = mouseX;
            composerMouseY = mouseY;
            composerScrollX = horizontalAmount;
            composerScrollY = verticalAmount;
            composerPointerAction = ComposerPointerAction.SCROLL;
            boolean consumed = graphineUiRoot.scroll(
                    (float) (mouseX * LiquidGlassAssets.deviceScaleX()),
                    (float) (mouseY * LiquidGlassAssets.deviceScaleY()),
                    (float) horizontalAmount, (float) verticalAmount);
            composerPointerAction = ComposerPointerAction.NONE;
            if (consumed) return true;
        }
        return dispatchComposerMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private boolean dispatchComposerMouseScrolled(double mouseX, double mouseY,
                                                  double horizontalAmount,
                                                  double verticalAmount) {
        mouseX = mapPointerX(mouseX);
        mouseY = mapPointerY(mouseY);
        if (closingAt == 0 && tab == Tab.COSMETICS
                && cosmeticsSection == CosmeticsSection.SKIN
                && isInsideSkinPreview(mouseX, mouseY)) {
            previewZoom = Math.max(50, Math.min(110,
                    previewZoom + (verticalAmount > 0 ? 8 : -8)));
            return true;
        }
        if (closingAt == 0 && inspectorOpen && inspector.contains(mouseX, mouseY)) {
            if (selected != null && selected.id.equals("custom_crosshair")) {
                int maxScroll = modulePreferenceMaxScroll(inspector.getHeight());
                modulePreferenceScrollOffset = Math.max(0,
                        Math.min(maxScroll, modulePreferenceScrollOffset
                                + (verticalAmount < 0 ? 24 : -24)));
                layoutModulePreferenceControls(selected, true, inspector.getX(),
                        inspector.getY(), inspector.getWidth());
            }
            return true;
        }
        if (closingAt == 0 && tab == Tab.SETTINGS
                && mouseX >= gridX && mouseX <= gridX + gridWidth
                && mouseY >= gridY + 58 && mouseY < footerY - 5) {
            settingsScrollOffset = Math.max(0,
                    settingsScrollOffset + (verticalAmount < 0 ? 32 : -32));
            updateVisibleWidgets();
            return true;
        }
        if (closingAt == 0 && mouseX >= gridX && mouseX <= gridX + gridWidth
                && mouseY >= gridY && mouseY <= footerY - 5
                && pageCount > 1) {
            page = Math.max(0, Math.min(pageCount - 1,
                    page + (verticalAmount < 0 ? 1 : -1)));
            closeInspector();
            refreshContent();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (graphineUiRoot != null && event.button() == 0) {
            composerMouseEvent = event;
            composerDoubleClick = doubleClick;
            composerPointerAction = ComposerPointerAction.DOWN;
            composerInputHandled = false;
            boolean consumed = graphineUiRoot.pointerDown(
                    (float) (event.x() * LiquidGlassAssets.deviceScaleX()),
                    (float) (event.y() * LiquidGlassAssets.deviceScaleY()), event.button());
            composerPointerAction = ComposerPointerAction.NONE;
            composerMouseEvent = null;
            if (consumed) return true;
        }
        return dispatchComposerMouseClicked(event, doubleClick);
    }

    private boolean dispatchComposerMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        event = mapPointer(event);
        if (closingAt != 0) return true;
        if (tab == Tab.PROFILES && handleProfilesClick(event)) return true;
        if (tab == Tab.KEYBINDS && handleKeybindsClick(event)) return true;
        if (tab == Tab.THEMES && handleThemesClick(event)) return true;
        if (tab == Tab.PREFERENCES && handlePreferencesClick(event)) return true;
        if (!TidalConfig.firstLaunchMessageDismissed && event.button() == 0) {
            int boxWidth = Math.min(320, width - 32);
            int boxX = (width - boxWidth) / 2;
            int boxY = height - 92;
            if (event.x() >= boxX && event.x() <= boxX + boxWidth
                    && event.y() >= boxY && event.y() <= boxY + 58) {
                TidalConfig.firstLaunchMessageDismissed = true;
                TidalConfig.save();
                return true;
            }
        }
        if (capturingKey) {
            TidalModule target = bindingTarget != null ? bindingTarget : selected;
            if (target != null) TidalKeybinds.setKeyCode(target, -(event.button() + 1));
            capturingKey = false;
            bindingTarget = null;
            refreshContent();
            return true;
        }
        if (tab == Tab.COSMETICS && cosmeticsSection == CosmeticsSection.SKIN
                && event.button() == 0 && isInsideSkinModel(event.x(), event.y())
                && !zoomOutButton.isMouseOver(event.x(), event.y())
                && !zoomInButton.isMouseOver(event.x(), event.y())) {
            draggingSkinPreview = true;
            return true;
        }
        if (inspectorOpen) {
            for (int i = modulePreferenceControls.size() - 1; i >= 0; i--) {
                AbstractWidget control = modulePreferenceControls.get(i);
                if (control.visible && control.isMouseOver(event.x(), event.y())) {
                    if (control.mouseClicked(event, doubleClick)) {
                        setFocused(control);
                        if (event.button() == 0) setDragging(true);
                    }
                    return true;
                }
            }
            if (inspector.contains(event.x(), event.y())) {
                if (inspector.mouseClicked(event, doubleClick)) {
                    setFocused(inspector);
                    if (event.button() == 0) setDragging(true);
                }
                return true;
            }
            closeInspector();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (graphineUiRoot != null) {
            composerMouseEvent = event;
            composerDeltaX = deltaX;
            composerDeltaY = deltaY;
            composerPointerAction = ComposerPointerAction.DRAG;
            composerInputDispatched = false;
            graphineUiRoot.pointerMove(
                    (float) (event.x() * LiquidGlassAssets.deviceScaleX()),
                    (float) (event.y() * LiquidGlassAssets.deviceScaleY()));
            composerPointerAction = ComposerPointerAction.NONE;
            composerMouseEvent = null;
            if (composerInputDispatched) return composerInputHandled;
        }
        return dispatchComposerMouseDragged(event, deltaX, deltaY);
    }

    private boolean dispatchComposerMouseDragged(MouseButtonEvent event,
                                                 double deltaX, double deltaY) {
        event = mapPointer(event);
        float interactionScale = renderUiScale * renderTransitionScale;
        deltaX /= interactionScale;
        deltaY /= interactionScale;
        if (draggingSkinPreview && event.button() == 0) {
            previewRotation = (previewRotation
                    + (float) deltaX * 0.8f) % 360.0f;
            if (previewRotation < 0.0f) previewRotation += 360.0f;
            return true;
        }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (graphineUiRoot != null && event.button() == 0) {
            composerMouseEvent = event;
            composerPointerAction = ComposerPointerAction.UP;
            composerInputDispatched = false;
            composerInputHandled = false;
            boolean consumed = graphineUiRoot.pointerUp(
                    (float) (event.x() * LiquidGlassAssets.deviceScaleX()),
                    (float) (event.y() * LiquidGlassAssets.deviceScaleY()), event.button());
            composerPointerAction = ComposerPointerAction.NONE;
            composerMouseEvent = null;
            if (composerInputDispatched) return composerInputHandled;
            if (consumed) return true;
        }
        return dispatchComposerMouseReleased(event);
    }

    private boolean dispatchComposerMouseReleased(MouseButtonEvent event) {
        event = mapPointer(event);
        if (draggingSkinPreview && event.button() == 0) {
            draggingSkinPreview = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        if (graphineUiRoot != null) {
            graphineUiRoot.pointerMove(
                    (float) (mouseX * LiquidGlassAssets.deviceScaleX()),
                    (float) (mouseY * LiquidGlassAssets.deviceScaleY()));
        }
        super.mouseMoved(mouseX, mouseY);
    }

    private MouseButtonEvent mapPointer(MouseButtonEvent event) {
        return new MouseButtonEvent(
                mapPointerX(event.x()),
                mapPointerY(event.y()),
                new net.minecraft.client.input.MouseButtonInfo(
                        event.button(), event.modifiers()));
    }

    private double mapPointerX(double coordinate) {
        double uiCoordinate = mapPointer(coordinate, width / 2.0f, renderUiScale);
        return mapPointer(uiCoordinate, width / 2.0f, renderTransitionScale)
                - renderPageSlide;
    }

    private double mapPointerY(double coordinate) {
        double uiCoordinate = mapPointer(coordinate, height / 2.0f, renderUiScale);
        return mapPointer(uiCoordinate - renderTransitionOffsetY,
                height / 2.0f, renderTransitionScale);
    }

    private static double mapPointer(double coordinate, float center, float scale) {
        return center + (coordinate - center) / scale;
    }

    private boolean isInsideSkinPreview(double mouseX, double mouseY) {
        return mouseX >= skinPreviewX && mouseX < skinPreviewX + skinPreviewWidth
                && mouseY >= skinPreviewY && mouseY < skinPreviewY + skinPreviewHeight;
    }

    private boolean isInsideSkinModel(double mouseX, double mouseY) {
        return isInsideSkinPreview(mouseX, mouseY)
                && mouseY >= skinPreviewY + 22
                && mouseY < skinPreviewY + skinPreviewHeight - 34;
    }

    @Override
    public void onClose() {
        TidalConfig.save();
        GraphineComposer.clearScreenAnimations();
        if (graphineUiRoot != null) {
            graphineUiRoot.setVisible(false);
            graphineUiRoot.release();
        }
        GraphineGlassRenderer.endUiRoot();
        TidalClient.GRAPHINE_BACKEND.release();
        TidalSounds.stopAmbient();
        minecraft.gui.setScreen(returnScreen);
    }

    private final class Inspector extends TidalClickableWidget {
        private TidalModule module;
        private boolean requestedOpen;
        private float progress;
        private final TidalMotion.Spring spring = new TidalMotion.Spring(0.0f);
        private Runnable closeAction;
        private long opened;

        private Inspector() {
            super(menuX, menuY, 1, 1, Component.literal("Module details"));
            visible = false;
            active = false;
            closeAction = TidalScreen.this::closeInspector;
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            for (AbstractWidget control : modulePreferenceControls) {
                if (control.visible && control.isMouseOver(mouseX, mouseY)) return false;
            }
            return super.isMouseOver(mouseX, mouseY);
        }

        private void setContext(TidalModule module, boolean open, int x, int y,
                                int width, int height) {
            this.module = module;
            requestedOpen = open && module != null;
            setRectangle(width, height, x, y);
            active = requestedOpen;
            visible = requestedOpen || progress > 0.02f;
            setMessage(Component.literal(module == null ? "Module details" : module.name));
        }

        private boolean contains(double mouseX, double mouseY) {
            return mouseX >= getX() && mouseX < getRight()
                    && mouseY >= getY() && mouseY < getBottom();
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            float target = requestedOpen ? 1.0f : 0.0f;
            progress = spring.step(target, TidalTheme.Motion.PANEL_STIFFNESS,
                    TidalTheme.Motion.SPRING_DAMPING);
            if (!requestedOpen && progress < 0.02f) {
                progress = 0.0f;
                visible = false;
                return;
            }
            int slide = Math.round((1.0f - progress) * 8.0f);
            int renderX = getX() + slide;
            TidalUi.drawAsset(graphics, "tidal/ui/polyglass_module_card",
                    renderX, getY(), getWidth(), getHeight());
            if (isFocused()) {
                TidalUi.drawAsset(graphics, "borders/focus-ring-r12", renderX - 2,
                        getY() - 2, getWidth() + 4, getHeight() + 4);
            }
            if (module != null) {
                GraphineComposer.pushClip(graphics, renderX + 2, getY() + 2,
                        getWidth() - 4, getHeight() - 4);
                drawDetails(graphics, renderX, mouseX, mouseY);
                drawPreferenceScrollIndicator(graphics, renderX);
                GraphineComposer.popClip(graphics);
            }
        }

        private void drawPreferenceScrollIndicator(GuiGraphicsExtractor graphics,
                                                   int renderX) {
            int maxScroll = module == null || !module.id.equals("custom_crosshair")
                    ? 0 : modulePreferenceMaxScroll(getHeight());
            if (maxScroll == 0) return;
            int trackTop = getY() + CROSSHAIR_SETTINGS_TOP;
            int trackHeight = getHeight() - CROSSHAIR_SETTINGS_TOP
                    - INSPECTOR_SETTINGS_FOOTER;
            int thumbHeight = Math.max(12, trackHeight * trackHeight
                    / (trackHeight + maxScroll));
            int thumbY = trackTop + (trackHeight - thumbHeight)
                    * modulePreferenceScrollOffset / maxScroll;
            int x = renderX + getWidth() - 5;
            GraphineComposer.fillRect(graphics, x, trackTop, 2, trackHeight, 1f,
                    TidalUi.withAlpha(TidalUi.SECONDARY, 70));
            GraphineComposer.fillRect(graphics, x, thumbY, 2, thumbHeight, 1f,
                    TidalUi.ACCENT);
        }

        private void drawDetails(GuiGraphicsExtractor graphics, int renderX,
                                 int mouseX, int mouseY) {
            int x = renderX + INSPECTOR_INSET;
            int y = getY() + 9;
            String title = TidalUi.fitText(font, module.name,
                    getWidth() - INSPECTOR_INSET * 2 - 86);
            TidalUi.strongLabel(graphics, font, title, x, y, TidalUi.PRIMARY);
            int closeX = renderX + getWidth() - 30;
            int closeY = getY() + 4;
            int favoriteX = closeX - 26;
            int hiddenX = favoriteX - 26;
            drawInspectorAction(graphics, favoriteX, closeY,
                    module.favorite ? "success" : "select", module.favorite,
                    mouseX, mouseY);
            drawInspectorAction(graphics, hiddenX, closeY,
                    module.hidden ? "hidden" : "visibility", module.hidden,
                    mouseX, mouseY);
            boolean closeHovered = mouseX >= closeX && mouseX < closeX + 24
                    && mouseY >= closeY && mouseY < closeY + 24;
            TidalUi.drawAsset(graphics, closeHovered ? "buttons/button-secondary-hover"
                            : "buttons/button-secondary-normal",
                    closeX, closeY, 24, 24);
            TidalUi.drawIcon(graphics, "close", closeX + 4, closeY + 4,
                    closeHovered ? TidalUi.PRIMARY : TidalUi.SECONDARY);
            TidalUi.label(graphics, font, TidalUi.displayName(module.group), x, y + 17,
                    TidalUi.SECONDARY);
            int descriptionLines = TidalUi.wrappedLabel(graphics, font, module.description,
                    x, y + 33, getWidth() - INSPECTOR_INSET * 2,
                    module.implemented ? TidalUi.SECONDARY : TidalUi.MUTED);
            int statusY = y + 33 + descriptionLines * font.lineHeight + 4;
            String status = switch (module.status) {
                case IMPLEMENTED -> module.enabled ? "Enabled" : "Disabled";
                case PARTIAL -> module.enabled
                        ? "Partially implemented · Enabled" : "Partially implemented";
                case PLANNED -> "Coming soon";
            };
            int statusColor = module.status == TidalModule.Status.IMPLEMENTED
                    ? TidalUi.ACCENT : module.status == TidalModule.Status.PARTIAL
                    ? TidalUi.WARNING : TidalUi.MUTED;
            String statusIcon = module.status == TidalModule.Status.IMPLEMENTED
                    ? module.enabled ? "success" : null
                    : module.status == TidalModule.Status.PARTIAL ? "warning" : "info";
            if (statusIcon != null) {
                TidalUi.drawIcon(graphics, statusIcon, x, statusY - 2, statusColor);
            }
            if (statusIcon != null) {
                TidalUi.label(graphics, font,
                        TidalUi.fitText(font, status, getWidth() - INSPECTOR_INSET * 2 - 19),
                        x + 19, statusY, statusColor);
            } else {
                TidalUi.label(graphics, font,
                        TidalUi.fitText(font, status, getWidth() - INSPECTOR_INSET * 2),
                        x, statusY, statusColor);
            }
            if (!module.implemented) return;
            int controlY = getBottom() - 52;
            int controlWidth = getWidth() - INSPECTOR_INSET * 2;
            boolean keyControlHovered = mouseX >= x && mouseX < x + controlWidth
                    && mouseY >= controlY && mouseY < controlY + 27;
            String keybindConflict = TidalKeybinds.conflict(module);
            String keybindLabel = capturingKey ? "Press key · Esc clears"
                    : "Keybind · " + TidalKeybinds.displayName(module.keyCode)
                    + (keybindConflict.isEmpty() ? "" : " · " + keybindConflict);
            drawControl(graphics, x, controlY, getWidth() - INSPECTOR_INSET * 2, 27,
                    TidalUi.fitText(font, keybindLabel, controlWidth - 34),
                    keyControlHovered, capturingKey);
            if (module.group == TidalModule.Group.HUD) {
                TidalUi.label(graphics, font, "HUD scale  ·  "
                        + Math.round(module.scale * 100) + "%", x, getBottom() - 20,
                        TidalUi.SECONDARY);
            }
        }

        private void drawControl(GuiGraphicsExtractor graphics, int x, int y, int width,
                                 int height, String label, boolean hovered, boolean focused) {
            TidalUi.drawAsset(graphics, focused ? "buttons/button-secondary-pressed"
                            : hovered ? "buttons/button-secondary-hover"
                            : "buttons/button-secondary-normal",
                    x, y, width, height);
            if (focused) {
                TidalUi.drawAsset(graphics, "borders/focus-ring-r7", x - 2, y - 2,
                        width + 4, height + 4);
            }
            TidalUi.drawAsset(graphics, "icons/keybind", x + 7,
                    y + (height - 16) / 2, 16, 16, TidalUi.SECONDARY);
            TidalUi.label(graphics, font, label, x + 27, y + (height - font.lineHeight) / 2,
                    TidalUi.PRIMARY);
        }

        private void drawInspectorAction(GuiGraphicsExtractor graphics, int x, int y,
                                         String icon, boolean active,
                                         int mouseX, int mouseY) {
            boolean hovered = mouseX >= x && mouseX < x + 22
                    && mouseY >= y && mouseY < y + 22;
            TidalUi.drawAsset(graphics, hovered || active
                            ? "buttons/button-secondary-hover" : "buttons/button-secondary-normal",
                    x, y, 22, 22);
            TidalUi.drawIcon(graphics, icon, x + 3, y + 3,
                    active ? TidalUi.ACCENT : hovered ? TidalUi.PRIMARY : TidalUi.SECONDARY);
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            if (module == null) return;
            if (event.x() >= getRight() - 30 && event.y() >= getY() + 4
                    && event.y() < getY() + 28) {
                closeAction.run();
                return;
            }
            if (event.y() >= getY() + 4 && event.y() < getY() + 26
                    && event.x() >= getRight() - 82 && event.x() < getRight() - 60) {
                module.favorite = !module.favorite;
                TidalConfig.save();
                refreshContent();
                return;
            }
            if (event.y() >= getY() + 4 && event.y() < getY() + 26
                    && event.x() >= getRight() - 108 && event.x() < getRight() - 86) {
                module.hidden = !module.hidden;
                TidalConfig.save();
                closeInspector();
                refreshContent();
                return;
            }
            if (!module.implemented) return;
            int relativeY = (int) event.y() - getY();
            if (relativeY >= getBottom() - 53 && relativeY < getBottom() - 25) {
                bindingTarget = module;
                capturingKey = true;
            } else if (relativeY >= getBottom() - 22 && relativeY < getBottom() - 8) {
                module.scale = module.scale >= 1.5f ? 0.75f : module.scale + 0.25f;
                TidalConfig.save();
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
