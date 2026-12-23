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

import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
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
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class TidalScreen extends Screen implements TidalScreenMarker {
    private enum Tab { HUD, MODULES, MODS, FRAMEGEN, SOCIALS, COSMETICS, SETTINGS }

    private enum CosmeticsSection {
        SKIN("Equipped Skin"), CONTROLS("In-game Controls"), PRESENCE("Presence");

        private final String label;

        CosmeticsSection(String label) {
            this.label = label;
        }
    }

    private enum SettingsSection {
        GENERAL("General"), INPUT("Input"), AUDIO("Audio");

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
        ALL("All", null),
        HUD("HUD", TidalModule.Category.HUD),
        PVP("PvP", TidalModule.Category.PVP),
        MOVEMENT("Movement", TidalModule.Category.MOVEMENT),
        VISUALS("Visuals", TidalModule.Category.VISUALS),
        INVENTORY("Inventory", TidalModule.Category.INVENTORY),
        UTILITY("Utility", TidalModule.Category.UTILITY);

        private final String label;
        private final TidalModule.Category category;

        ModuleFilter(String label, TidalModule.Category category) {
            this.label = label;
            this.category = category;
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
            SettingsSection.GENERAL, SettingsSection.INPUT, SettingsSection.AUDIO
    };
    private static final int[] SOUND_VOLUMES = {0, 30, 50, 70, 100};
    private static final int HEADER_TOP = 12;
    private static final int HEADER_HEIGHT = 40;
    private static final int CLOSE_BUTTON_SIZE = 36;
    private static final int HEADER_DIVIDER_Y = 60;
    private static final int HEADER_RIGHT_INSET = 10;
    private static final int HEADER_GAP = 8;
    private static final int SEARCH_MIN_WIDTH = 72;
    private static final int GRID_INSET = 10;
    private static final int GRID_GAP = 10;
    private static final int CARD_HEIGHT = 58;
    private static final int ROW_PITCH = 70;
    private static final int MOD_ROW_HEIGHT = 88;
    private static final int MOD_ROW_PITCH = 96;
    private static final int MOD_COLUMNS = 1;
    private static final int MODS_HERO_HEIGHT = 88;
    private static final int FOOTER_HEIGHT = 30;
    private static final int FOOTER_CONTROL_HEIGHT = 36;
    private static final int FOOTER_CONTROL_GAP = 6;
    private static final int FOOTER_INSET = 10;
    private static final int PAGER_BUTTON_WIDTH = 36;
    private static final int INSPECTOR_INSET = 12;
    private static final long OPEN_TRANSITION_MILLIS =
            TidalTheme.Motion.PANEL_OPEN_DURATION_MILLIS;
    private static final long CLOSE_TRANSITION_MILLIS =
            TidalTheme.Motion.PANEL_CLOSE_DURATION_MILLIS;
    private static final float TRANSITION_SCALE = 0.985f;
    private static final float TRANSITION_OFFSET_Y = 3.0f;
    private static final Deque<Tab> NAVIGATION_BACK_STACK = new ArrayDeque<>();
    private static final Identifier BRAND_LOGO = Identifier.fromNamespaceAndPath(
            "tidal", "textures/gui/liquid-glass/tidal/brand/logo.png");
    private static TidalModule selectedForRender;
    private static HudSection lastHudSection = HudSection.ELEMENTS;
    private static CosmeticsSection lastCosmeticsSection = CosmeticsSection.SKIN;
    private static SettingsSection lastSettingsSection = SettingsSection.GENERAL;
    private static ModuleFilter lastModuleFilter = ModuleFilter.ALL;
    private static ModFilter lastModFilter = ModFilter.ALL;

    private Tab tab = Tab.MODULES;
    private final List<TidalModule> implementedModules = new ArrayList<>();
    private final List<TidalModManager.ModEntry> installedMods = new ArrayList<>();
    private final List<GridEntry> entries = new ArrayList<>();
    private final List<TidalUi.ModuleRow> moduleCards = new ArrayList<>();
    private final List<TidalUi.InstalledModRow> modCards = new ArrayList<>();
    private final List<TidalUi.ActionButton> sidebarButtons = new ArrayList<>();
    private final List<TidalUi.ActionButton> contextButtons = new ArrayList<>();
    private final List<AbstractWidget> settingsControls = new ArrayList<>();
    private final List<AbstractWidget> frameGenControls = new ArrayList<>();
    private final List<AbstractWidget> modulePreferenceControls = new ArrayList<>();
    private final List<AbstractWidget> hudControls = new ArrayList<>();
    private final List<TidalUi.ActionButton> mainNavigationButtons = new ArrayList<>();
    private final List<AbstractWidget> cosmeticsControls = new ArrayList<>();
    private TidalUi.SearchField search;
    private TidalUi.ActionButton closeButton;
    private TidalUi.ActionButton dropBeamSettingsButton;
    private TidalUi.CheckOption frameGenerationEnableControl;
    private TidalUi.CheckOption fsrEnableControl;
    private TidalUi.Segmented armorDisplayControl;
    private TidalUi.Segmented armorLayoutControl;
    private TidalUi.CheckOption armorBarControl;
    private TidalUi.CheckOption armorEmptySlotsControl;
    private TidalUi.ValueSlider armorWarningThresholdControl;
    private TidalUi.CheckOption nowPlayingCoverControl;
    private TidalUi.CheckOption nowPlayingProgressControl;
    private TidalUi.CheckOption nowPlayingControlsControl;
    private TidalUi.CheckOption nowPlayingCompactControl;
    private TidalUi.CheckOption lyricsTitleScreenControl;
    private TidalUi.Segmented frameGenModeControl;
    private TidalUi.Segmented frameGenScaleControl;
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
    private TidalUi.CheckOption showOwnNametagControl;
    private TidalUi.CheckOption shareTidalPresenceControl;
    private TidalUi.CheckOption discordRichPresenceControl;
    private TidalUi.ActionButton previousButton;
    private TidalUi.ActionButton nextButton;
    private TidalUi.ActionButton restoreDefaultsButton;
    private TidalSocialsScreen socialsPage;
    private TidalCosmeticsScreen cosmeticsPage;
    private Inspector inspector;
    private TidalModule selected;
    private SettingsSection settingsSection = lastSettingsSection;
    private HudSection hudSection = lastHudSection;
    private CosmeticsSection cosmeticsSection = lastCosmeticsSection;
    private ModuleFilter moduleFilter = lastModuleFilter;
    private ModFilter modFilter = lastModFilter;
    private String searchValue = "";
    private String footerPageLabel = "";
    private boolean capturingKey;
    private boolean inspectorOpen;
    private boolean inspectorSettingsOpen;
    private int inspectorSettingsScroll;
    private Screen returnScreen;
    private int page;
    private int pageCount = 1;
    private TidalModule bindingTarget;
    private TidalSetting bindingSetting;
    private int menuX;
    private int menuY;
    private int menuWidth;
    private int menuHeight;
    private int sidebarWidth;
    private int sidebarScrollOffset;
    private int settingsScrollOffset;
    private int frameGenScrollOffset;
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
    private TidalMotion.Spring tabTransition = new TidalMotion.Spring(1.0f);
    private UUID profileSkinOwner;
    private Identifier profileSkinTexture;
    private AccountChip accountChip;
    private float previewRotation;
    private int previewZoom = 82;
    private UUID offlineSkinProfileId;
    private PlayerSkin offlinePlayerSkin;
    private boolean draggingSkinPreview;
    private int skinPreviewX;
    private int skinPreviewY;
    private int skinPreviewWidth;
    private int skinPreviewHeight;

    private record GridEntry(TidalModule module, int row, int column) {}

    public TidalScreen() {
        this(Tab.MODULES, "", null, null);
    }

    TidalScreen(Screen returnScreen) {
        this(Tab.MODULES, "", null, returnScreen);
    }

    static TidalScreen settingsScreen() {
        return new TidalScreen(Tab.SETTINGS, "", null, true);
    }

    static Screen cosmeticsScreen(Screen returnScreen) {
        return new TidalScreen(Tab.MODULES, "", null, returnScreen);
    }

    static TidalScreen sectionScreen(String section, Screen returnScreen) {
        Tab target = switch (section) {
            case TidalRadialScreen.SETTINGS -> Tab.SETTINGS;
            default -> Tab.MODULES;
        };
        return new TidalScreen(target, "", null, returnScreen);
    }

    static TidalScreen createForUiTest(String tabName, String subSection) {
        Tab targetTab = Tab.valueOf(tabName);
        TidalScreen screen = new TidalScreen(targetTab, "", null, true);
        if (targetTab == Tab.MODULES && subSection != null && !subSection.isEmpty()) {
            screen.moduleFilter = ModuleFilter.valueOf(subSection);
        } else if (targetTab == Tab.SETTINGS && subSection != null && !subSection.isEmpty()) {
            screen.settingsSection = SettingsSection.valueOf(subSection);
        } else if (targetTab == Tab.HUD && subSection != null && !subSection.isEmpty()) {
            screen.hudSection = HudSection.valueOf(subSection);
        }
        return screen;
    }

    void selectFirstModuleForUiTest() {
        if (!TidalModules.all().isEmpty()) {
            selectModule(TidalModules.all().get(0));
        }
    }

    TidalSocialsScreen socialsPageForUiTest() {
        return socialsPage;
    }

    private TidalScreen(Tab initialTab, String initialSearch, TidalModule initialSelection) {
        this(initialTab, initialSearch, initialSelection, false);
    }

    private TidalScreen(Tab initialTab, String initialSearch, TidalModule initialSelection,
                        Screen returnScreen) {
        this(initialTab, initialSearch, initialSelection, true);
        this.returnScreen = returnScreen;
    }

    private TidalScreen(Tab initialTab, String initialSearch, TidalModule initialSelection,
                        boolean resetNavigation) {
        super(Component.literal("Tidal"));
        if (resetNavigation) NAVIGATION_BACK_STACK.clear();
        tab = initialTab == Tab.COSMETICS ? Tab.MODULES : initialTab;
        searchValue = initialSearch;
        selected = initialSelection;
        TidalSounds.playOpen();
    }

    static TidalModule selectedModule() {
        return selectedForRender;
    }

    static boolean inspectorOverlaps(int x, int y, int width, int height) {
        TidalScreen screen = net.minecraft.client.Minecraft.getInstance().gui.screen() instanceof TidalScreen s ? s : null;
        if (screen == null || !screen.inspectorOpen || screen.inspector == null) return false;
        int ix = screen.inspector.getX();
        int iy = screen.inspector.getY();
        int ir = ix + screen.inspector.getWidth();
        int ib = iy + screen.inspector.getHeight();
        return x < ir && x + width > ix && y < ib && y + height > iy;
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
        frameGenControls.clear();
        settingsControlSections.clear();
        calculateLayout();
        createHeaderWidgets();
        createContextNavigation();
        createSidebarWidgets();
        createGridWidgets();
        createFooterWidgets();
        inspector = addRenderableWidget(new Inspector());
        createModulePreferenceControls();
        refreshContent();
        initializeHubPage();
    }

    private void initializeHubPage() {
        if (tab == Tab.SOCIALS) {
            if (socialsPage == null) socialsPage = new TidalSocialsScreen(this);
            socialsPage.initEmbedded(this);
            socialsPage.setHubSearch(searchValue);
        } else if (tab == Tab.COSMETICS) {
            if (cosmeticsPage == null) cosmeticsPage = new TidalCosmeticsScreen(this);
            cosmeticsPage.initEmbedded(this);
            cosmeticsPage.setHubSearch(searchValue);
        }
    }

    int hubPageX() { return gridX + 4; }
    int hubPageY() { return gridY + 4; }
    int hubPageWidth() { return Math.max(1, gridWidth - 8); }
    int hubPageHeight() { return Math.max(1, footerY - gridY - 14); }
    int hubScreenWidth() { return width; }
    int hubScreenHeight() { return height; }
    boolean isHubPageActive() { return minecraft.gui.screen() == this; }
    void closeHubScreen() { startClosing(); }

    private void calculateLayout() {
        int marginX = width < 560 ? 16 : 48;
        int marginY = height < 320 ? 12 : 48;
        menuWidth = Math.min(TidalUi.windowWidth(width), Math.max(1, width - marginX));
        menuHeight = Math.min(TidalUi.windowHeight(height), Math.max(1, height - marginY));
        menuX = Math.max(0, (width - menuWidth) / 2);
        menuY = Math.max(0, (height - menuHeight) / 2);

        boolean fullWidth = false;
        sidebarWidth = menuWidth >= 700 ? Math.round(menuWidth * 0.2f)
                : Math.max(122, menuWidth / 4);
        gridX = menuX + (fullWidth ? GRID_INSET : sidebarWidth + GRID_INSET);
        gridY = menuY + 82;
        gridWidth = Math.max(1, menuX + menuWidth - GRID_INSET - gridX);
        footerY = menuY + menuHeight - FOOTER_HEIGHT - 7;
        footerControlY = footerY + (FOOTER_HEIGHT - FOOTER_CONTROL_HEIGHT) / 2;
        gridHeight = Math.max(1, footerY - gridY - 5);
        columns = gridWidth >= 700 ? 3 : gridWidth >= 400 ? 2 : 1;
        rowsPerPage = Math.max(1, (gridHeight + 8) / ROW_PITCH);
        int modRowsHeight = gridHeight - MODS_HERO_HEIGHT - 12
                - FOOTER_CONTROL_HEIGHT - 8;
        modRowsPerPage = Math.max(1, (modRowsHeight - MOD_ROW_HEIGHT)
                / MOD_ROW_PITCH + 1);
    }

    private String searchHint() {
        return switch (tab) {
            case HUD, MODULES -> "Search modules";
            case MODS -> "Search mods";
            case FRAMEGEN -> "Search FrameGen";
            case SOCIALS -> "Search Socials";
            case COSMETICS -> "Search cosmetics";
            case SETTINGS -> "Search settings";
        };
    }

    private void createHeaderWidgets() {
        int headerY = menuY + HEADER_TOP;
        int closeX = menuX + menuWidth - HEADER_RIGHT_INSET - CLOSE_BUTTON_SIZE;
        int brandWidth = 126;
        int searchWidth = Math.min(248, closeX - menuX - brandWidth
                - HEADER_GAP * 2 - GRID_INSET);
        if (searchWidth >= SEARCH_MIN_WIDTH) {
            int searchX = closeX - searchWidth - HEADER_GAP;
            int searchHeight = 28;
            search = addRenderableWidget(new TidalUi.SearchField(font, searchX,
                    headerY + (HEADER_HEIGHT - searchHeight) / 2, searchWidth, searchHeight,
                    Component.literal(searchHint()),
                    searchWidth >= 112));
            search.setValue(searchValue);
            search.setHint(Component.literal(searchHint()));
            search.setResponder(value -> {
                searchValue = value;
                if (tab == Tab.SETTINGS && !value.isBlank()) {
                    SettingsSection matchingSection = matchingSettingsSection(
                            value.trim().toLowerCase(Locale.ROOT));
                    if (matchingSection != null) settingsSection = matchingSection;
                }
                if (tab == Tab.SOCIALS && socialsPage != null) {
                    socialsPage.setHubSearch(value);
                } else if (tab == Tab.COSMETICS && cosmeticsPage != null) {
                    cosmeticsPage.setHubSearch(value);
                }
                page = 0;
                closeInspector();
                refreshContent();
            });
        } else {
            search = null;
        }

        closeButton = addRenderableWidget(new TidalUi.ActionButton(closeX,
                headerY + (HEADER_HEIGHT - CLOSE_BUTTON_SIZE) / 2,
                CLOSE_BUTTON_SIZE, CLOSE_BUTTON_SIZE, "×", TidalUi.ActionButton.Style.ICON,
                this::startClosing));
    }

    private void createSidebarWidgets() {
        boolean compact = menuHeight < 260;
        int startY = menuY + (compact ? 40 : menuHeight < 280 ? 46 : 66);
        int navCount = 6;
        int chipHeight = compact ? 16 : 33;
        int chipY = footerY - chipHeight - 3;
        int available = Math.max(0, chipY - 4 - startY);
        int minPitch = compact ? 10 : 18;
        int pitch = Math.max(minPitch, Math.min(44, available / navCount));
        int itemHeight = compact ? pitch : Math.max(18, pitch - 2);
        int y = startY;
        addMainNavigationButton("Edit HUD", () ->
                minecraft.gui.setScreen(new TidalHudEditorScreen(this)), false, y, itemHeight);
        y += pitch;
        addMainNavigationButton("Modules", () -> switchTab(Tab.MODULES),
                tab == Tab.MODULES, y, itemHeight);
        y += pitch;
        addMainNavigationButton("Mods", () -> switchTab(Tab.MODS), tab == Tab.MODS, y, itemHeight);
        y += pitch;
        addMainNavigationButton("FrameGen", () -> switchTab(Tab.FRAMEGEN),
                tab == Tab.FRAMEGEN, y, itemHeight);
        y += pitch;
        addMainNavigationButton("Socials", () ->
                switchTab(Tab.SOCIALS), tab == Tab.SOCIALS, y, itemHeight);
        y += pitch;
        addMainNavigationButton("Settings", () -> switchTab(Tab.SETTINGS),
                tab == Tab.SETTINGS, y, itemHeight);
        accountChip = addRenderableWidget(new AccountChip(menuX + 10, chipY,
                Math.max(1, sidebarWidth - 20), chipHeight));
    }

    private void createContextNavigation() {
        int x = gridX + 8;
        // Below the header band (search ends at +52) and above the grid (+82).
        int y = menuY + 56;
        if (tab == Tab.MODULES) {
            List<ModuleFilter> filters = new java.util.ArrayList<>();
            for (ModuleFilter filter : ModuleFilter.values()) {
                if (filter != ModuleFilter.ALL && TidalModules.all().stream()
                        .noneMatch(module -> module.implemented
                                && matchesFilter(module, filter))) continue;
                filters.add(filter);
            }
            // Shrink to fit so the category chips never run past the grid edge.
            int limit = Math.max(30, (gridWidth - 16 - (filters.size() - 1) * 4)
                    / Math.max(1, filters.size()));
            for (ModuleFilter filter : filters) {
                x = addContextButton(filter.label, x, y, moduleFilter == filter, () -> {
                    moduleFilter = filter;
                    lastModuleFilter = filter;
                    page = 0;
                    closeInspector();
                    refreshContent();
                }, limit);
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
        return addContextButton(label, x, y, selected, action, Integer.MAX_VALUE);
    }

    private int addContextButton(String label, int x, int y, boolean selected,
                                 Runnable action, int maxWidth) {
        int width = Math.max(44, TidalUi.textWidth(font, label)
                + (tab == Tab.SETTINGS ? 40 : 18));
        width = Math.min(width, Math.max(30, maxWidth));
        TidalUi.ActionButton button = new TidalUi.ActionButton(x, y, width, 24, label,
                TidalUi.ActionButton.Style.TAB, action);
        button.highlighted = selected;
        contextButtons.add(addRenderableWidget(button));
        return x + width + 4;
    }

    private void layoutSettingsSidebar() {
        int startY = menuY + 216;
        int bottomY = menuY + menuHeight - 58;
        int pitch = 44;
        int contentHeight = sidebarButtons.size() * pitch - (pitch - 27);
        int viewportHeight = Math.max(0, bottomY - startY);
        int maxScroll = Math.max(0, contentHeight - viewportHeight);
        sidebarScrollOffset = Math.max(0, Math.min(sidebarScrollOffset, maxScroll));
        for (int i = 0; i < sidebarButtons.size(); i++) {
            TidalUi.ActionButton button = sidebarButtons.get(i);
            int y = startY + i * pitch - sidebarScrollOffset;
            button.setPosition(menuX + 10, y);
            TidalWidgetCompat.setVisible(button, y >= startY && y + 40 <= bottomY);
        }
    }

    private TidalUi.ActionButton addMainNavigationButton(String label, Runnable action,
                                                          boolean highlighted, int y,
                                                          int itemHeight) {
        TidalUi.ActionButton button = TidalUi.navItem(menuX + 10, y,
                Math.max(1, sidebarWidth - 20), itemHeight, label, highlighted, action);
        mainNavigationButtons.add(addRenderableWidget(button));
        return button;
    }

    private void addSidebarButton(String label, int y, Runnable action,
                                  java.util.function.BooleanSupplier selected) {
        TidalUi.ActionButton button = TidalUi.navItem(menuX + 10, y,
                Math.max(1, sidebarWidth - 20), 40, label, selected.getAsBoolean(), action);
        sidebarButtons.add(addRenderableWidget(button));
    }

    private void switchTab(Tab target) {
        if (tab == target) return;
        NAVIGATION_BACK_STACK.push(tab);
        searchValue = search == null ? searchValue : search.getValue();
        tab = target;
        tabTransition = new TidalMotion.Spring(0.0f);
        page = 0;
        if (target == Tab.FRAMEGEN) frameGenScrollOffset = 0;
        selected = null;
        inspectorOpen = false;
        init();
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
            for (int i = 0; i < MOD_COLUMNS * modRowsPerPage; i++) {
                TidalUi.InstalledModRow card = new TidalUi.InstalledModRow(
                        gridX + GRID_GAP / 2, gridY,
                        Math.max(1, gridWidth - GRID_GAP), MOD_ROW_HEIGHT, firstMod,
                        TidalModManager::requestToggle,
                        entry -> TidalModManager.openSettings(entry, this),
                        entry -> minecraft.gui.setScreen(new TidalModDetailsScreen(this, entry)));
                modCards.add(addRenderableWidget(card));
            }

        }
        fpsBoostControl = addRenderableWidget(new TidalUi.CheckOption(
                gridX + 8, gridY + 30, Math.max(1, gridWidth - 16), 26,
                "Enabled", null, TidalConfig.fpsBoostEnabled, () -> {
            TidalConfig.fpsBoostEnabled = !TidalConfig.fpsBoostEnabled;
            TidalConfig.save();
        }));
        fpsBoostControl.setTooltip(Tooltip.create(Component.literal(
                "Balanced profile: render/simulation distance up to 8/6, clouds off, "
                        + "reduced particles, biome blend up to 2, and entity shadows off. "
                        + "Your original settings are restored when disabled.")));
        galleryButton = addRenderableWidget(new TidalUi.ActionButton(
                gridX + TidalUi.CARD_CONTENT_INSET, gridY + 145, 208,
                FOOTER_CONTROL_HEIGHT, "Liquid Glass gallery",
                TidalUi.ActionButton.Style.SECONDARY,
                () -> minecraft.gui.setScreen(new LiquidGlassGalleryScreen(this))));
        createSettingsControls();
        createFrameGenControls();
        createHudControls();
    }

    private int gridColumnX(int column) {
        int cellStart = gridX + column * gridWidth / columns;
        return cellStart + GRID_GAP / 2;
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
                "Reset HUD positions", TidalUi.ActionButton.Style.SECONDARY, () -> {
            TidalHud.initializePositions(this.width, this.height);
            TidalConfig.save();
            refreshContent();
        }), HudSection.LAYOUTS);
        addHudControl(new TidalUi.Segmented(x, gridY + 109, width, 54,
                "HUD surface style", "pref_appearance",
                List.of("Minimal", "Subtle", "Rounded", "Bordered", "Transparent"),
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
            previewZoom = Math.min(130, previewZoom + 8);
        }));
        enableAquaCosmeticsControl = new TidalUi.CheckOption(0, 0, 280, 28,
                "Enable Tidal Cosmetics", "settings", TidalConfig.enableAquaCosmetics, () -> {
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
        showOwnNametagControl = new TidalUi.CheckOption(0, 0, 280, 28,
                "Show Tidal nametag in third person", "visibility",
                TidalConfig.showOwnNametag, () -> {
            TidalConfig.showOwnNametag = !TidalConfig.showOwnNametag;
            TidalConfig.save();
            refreshContent();
        });
        shareTidalPresenceControl = new TidalUi.CheckOption(0, 0, 280, 28,
                "Share Tidal Presence (verified Minecraft account)", "settings",
                TidalConfig.shareTidalPresence, () -> {
            TidalConfig.shareTidalPresence = !TidalConfig.shareTidalPresence;
            TidalConfig.save();
            TidalClient.setPresenceSharingEnabled(TidalConfig.shareTidalPresence);
            refreshContent();
        });
        discordRichPresenceControl = new TidalUi.CheckOption(0, 0, 280, 28,
                "Discord Rich Presence", "settings",
                TidalConfig.discordRichPresence, () -> {
            TidalConfig.discordRichPresence = !TidalConfig.discordRichPresence;
            TidalConfig.save();
            TidalClient.setDiscordRichPresenceEnabled(TidalConfig.discordRichPresence);
            refreshContent();
        });
        cosmeticsControls.add(addRenderableWidget(enableAquaCosmeticsControl));
        cosmeticsControls.add(addRenderableWidget(equippedSkinIntegrationControl));
        cosmeticsControls.add(addRenderableWidget(showOwnNametagControl));
        cosmeticsControls.add(addRenderableWidget(shareTidalPresenceControl));
        cosmeticsControls.add(addRenderableWidget(discordRichPresenceControl));
        for (AbstractWidget control : cosmeticsControls) TidalWidgetCompat.setVisible(control, false);
        TidalWidgetCompat.setVisible(zoomOutButton, false);
        TidalWidgetCompat.setVisible(zoomInButton, false);
    }

    private void addHudControl(AbstractWidget widget, HudSection section) {
        addRenderableWidget(widget);
        hudControls.add(widget);
        hudControlSections.put(widget, section);
        TidalWidgetCompat.setVisible(widget, false);
    }

    private void createSettingsControls() {
        int width = Math.max(1, gridWidth - 16);
        int x = gridX + 8;
        addSettingsControl(new TidalUi.CheckOption(x, gridY + 62, width, 28,
                "Server Safe Mode", null, TidalConfig.serverSafeMode, () -> {
            TidalConfig.serverSafeMode = !TidalConfig.serverSafeMode;
            TidalConfig.save();
            updateVisibleWidgets();
        }), SettingsSection.GENERAL);
        addSettingsControl(new TidalUi.ActionButton(x, gridY + 109, width, 30,
                "Back up configuration", TidalUi.ActionButton.Style.SECONDARY,
                () -> minecraft.keyboardHandler.setClipboard(
                        TidalConfig.backupConfig().toString())), SettingsSection.GENERAL);
        addSettingsControl(new TidalUi.ActionButton(x, gridY + 145, width, 30,
                "Copy configuration JSON", TidalUi.ActionButton.Style.SECONDARY,
                () -> minecraft.keyboardHandler.setClipboard(TidalConfig.exportConfig())),
                SettingsSection.GENERAL);
        restoreDefaultsButton = TidalUi.Confirm.button(x, gridY + 181, width, 30,
                "Restore default settings", TidalUi.ActionButton.Style.DESTRUCTIVE, () -> {
                    TidalConfig.restoreDefaults();
                    init();
                });
        restoreDefaultsButton.setWidth(width);
        addSettingsControl(restoreDefaultsButton, SettingsSection.GENERAL);
        addSettingsControl(new TidalUi.Segmented(x, gridY + 217, width, 54,
                "UI edge antialiasing", "antialiasing",
                List.of("Native", "2×", "4×"),
                () -> TidalConfig.uiAntialiasing == 4 ? 2
                        : TidalConfig.uiAntialiasing == 2 ? 1 : 0,
                index -> {
                    TidalConfig.uiAntialiasing = switch (index) {
                        case 1 -> 2;
                        case 2 -> 4;
                        default -> 1;
                    };
                    TidalConfig.save();
                }), SettingsSection.GENERAL);
        TidalUi.CheckOption betterGlassControl = new TidalUi.CheckOption(
                x, gridY + 283, width, 28, "Better Glass", null,
                TidalConfig.betterGlassEnabled, () -> {
            TidalConfig.betterGlassEnabled = !TidalConfig.betterGlassEnabled;
            TidalConfig.save();
        });
        betterGlassControl.setTooltip(Tooltip.create(Component.literal(
                "Adds stronger lens bending and prism refraction to glass, independent "
                        + "of UI edge antialiasing.")));
        addSettingsControl(betterGlassControl, SettingsSection.GENERAL);
        addSettingsControl(new TidalUi.ActionButton(x, gridY + 319, width, 30,
                "Open Minecraft video and FOV settings", TidalUi.ActionButton.Style.SECONDARY,
                () -> minecraft.gui.setScreen(
                        new OptionsScreen(this, minecraft.options, false))),
                SettingsSection.GENERAL);
        addSettingsControl(new TidalUi.ActionButton(x, gridY + 109, width, 30,
                "Open Minecraft keybinds", TidalUi.ActionButton.Style.SECONDARY,
                () -> minecraft.gui.setScreen(
                        new net.minecraft.client.gui.screens.options.controls.ControlsScreen(
                                this, minecraft.options))), SettingsSection.INPUT);
        addSettingsControl(new TidalUi.ActionButton(x, gridY + 145, width, 30,
                "Open Tidal keybinds", TidalUi.ActionButton.Style.PRIMARY,
                () -> minecraft.gui.setScreen(new TidalKeybindScreen(this))),
                SettingsSection.INPUT);
        addSettingsControl(new TidalUi.CheckOption(x, gridY + 62, width, 28,
                "Interface sounds", null, TidalConfig.uiSoundsEnabled, () -> {
                    TidalConfig.uiSoundsEnabled = !TidalConfig.uiSoundsEnabled;
                    TidalConfig.save();
                }), SettingsSection.AUDIO);
        addSettingsControl(new TidalUi.Segmented(x, gridY + 98, width, 54,
                "UI sound volume", null, List.of("Off", "30", "50", "70", "100"),
                () -> soundVolumeIndex(TidalConfig.uiSoundVolume),
                index -> {
                    TidalConfig.uiSoundVolume = SOUND_VOLUMES[index];
                    TidalConfig.save();
                }), SettingsSection.AUDIO);
        addSettingsControl(new TidalUi.CheckOption(x, gridY + 160, width, 28,
                "Notification sounds", null, TidalConfig.notificationSoundsEnabled, () -> {
                    TidalConfig.notificationSoundsEnabled = !TidalConfig.notificationSoundsEnabled;
                    TidalConfig.save();
                    if (!TidalConfig.notificationSoundsEnabled) TidalSounds.stopNotification();
                }), SettingsSection.AUDIO);
        addSettingsControl(new TidalUi.Segmented(x, gridY + 196, width, 54,
                "Notification volume", null, List.of("Off", "30", "50", "70", "100"),
                () -> soundVolumeIndex(TidalConfig.notificationSoundVolume),
                index -> {
                    TidalConfig.notificationSoundVolume = SOUND_VOLUMES[index];
                    TidalConfig.save();
                    if (TidalConfig.notificationSoundVolume == 0) {
                        TidalSounds.stopNotification();
                    }
                }), SettingsSection.AUDIO);
    }

    private static int soundVolumeIndex(int volume) {
        int best = 0;
        for (int i = 1; i < SOUND_VOLUMES.length; i++) {
            if (Math.abs(SOUND_VOLUMES[i] - volume)
                    < Math.abs(SOUND_VOLUMES[best] - volume)) best = i;
        }
        return best;
    }

    private void createFrameGenControls() {
        int width = Math.max(1, gridWidth - 16);
        int x = gridX + 8;
        frameGenerationEnableControl = new TidalUi.CheckOption(x, gridY + 205,
                width, 28, "Enable Frame Generation", null,
                TidalConfig.frameGenerationEnabled, () -> {
            TidalConfig.frameGenerationEnabled = !TidalConfig.frameGenerationEnabled;
            TidalConfig.save();
        });
        addFrameGenSettingsControl(frameGenerationEnableControl);
        fsrEnableControl = new TidalUi.CheckOption(x, gridY + 241,
                width, 28, "FSR upscaling", null, TidalConfig.fsrEnabled, () -> {
            TidalConfig.fsrEnabled = !TidalConfig.fsrEnabled;
            fsrEnableControl.setChecked(TidalConfig.fsrEnabled);
            TidalConfig.save();
            updateVisibleWidgets();
        });
        addFrameGenSettingsControl(fsrEnableControl);
        frameGenModeControl = new TidalUi.Segmented(x, gridY + 277, width, 54,
                "Generation mode", null, List.of("Depth Reprojection", "Motion Vectors"),
                () -> "MOTION_VECTORS".equals(TidalConfig.frameGenMode) ? 1 : 0,
                index -> {
                    TidalConfig.frameGenMode = index == 1
                            ? "MOTION_VECTORS" : "DEPTH_REPROJECT";
                    TidalConfig.save();
                    refreshContent();
                });
        addFrameGenSettingsControl(frameGenModeControl);
        frameGenScaleControl = new TidalUi.Segmented(x, gridY + 339, width, 54,
                "FSR render scale", null,
                List.of("50%", "60%", "67%", "75%", "85%", "100%"),
                () -> frameGenScaleIndex(TidalConfig.frameGenScalePercent),
                index -> {
                    TidalConfig.frameGenScalePercent = frameGenScale(index);
                    TidalConfig.save();
                });
        addFrameGenSettingsControl(frameGenScaleControl);
    }

    private void createModulePreferenceControls() {
        int width = Math.max(1, Math.min(224, menuWidth - GRID_INSET * 2) - 24);
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ValueSlider(
                0, 0, width, 38, "Fullbright intensity", "modules/fullbright",
                () -> moduleIntensity("fullbright"), value -> {
            TidalModule module = TidalModules.byId("fullbright");
            if (module != null) module.intensity = value;
            TidalConfig.save();
        }, 0, 100)));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ValueSlider(
                0, 0, width, 38, "Zoom amount", "modules/zoom",
                () -> moduleIntensity("zoom"), value -> {
            TidalModule module = TidalModules.byId("zoom");
            if (module != null) module.intensity = value;
            TidalConfig.save();
        }, 10, 100)));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.ValueSlider(
                0, 0, width, 38, "Smoothness", null,
                () -> TidalConfig.zoomSmoothness, value -> {
            TidalConfig.zoomSmoothness = value;
            TidalConfig.save();
        }, 0, 100)));
        modulePreferenceControls.add(addRenderableWidget(new TidalUi.CheckOption(
                0, 0, width, 28, "Scroll to adjust zoom", null,
                TidalConfig.zoomScrollEnabled, () -> {
            TidalConfig.zoomScrollEnabled = !TidalConfig.zoomScrollEnabled;
            TidalConfig.save();
        })));
        armorDisplayControl = new TidalUi.Segmented(0, 0, width, 54,
                "Durability display", null, List.of("Number", "Percent"),
                () -> TidalConfig.armorDurabilityPercent ? 1 : 0, index -> {
            TidalConfig.armorDurabilityPercent = index == 1;
            TidalConfig.save();
        });
        modulePreferenceControls.add(addRenderableWidget(armorDisplayControl));
        armorLayoutControl = new TidalUi.Segmented(0, 0, width, 54,
                "Armor layout", null, List.of("Vertical", "Horizontal"),
                () -> TidalConfig.armorHorizontalLayout ? 1 : 0, index -> {
            TidalConfig.armorHorizontalLayout = index == 1;
            TidalConfig.save();
        });
        modulePreferenceControls.add(addRenderableWidget(armorLayoutControl));
        armorBarControl = new TidalUi.CheckOption(0, 0, width, 28,
                "Durability bar", null, TidalConfig.armorShowBar, () -> {
            TidalConfig.armorShowBar = !TidalConfig.armorShowBar;
            TidalConfig.save();
        });
        modulePreferenceControls.add(addRenderableWidget(armorBarControl));
        armorEmptySlotsControl = new TidalUi.CheckOption(0, 0, width, 28,
                "Show empty slots", "eye", TidalConfig.armorShowEmptySlots, () -> {
            TidalConfig.armorShowEmptySlots = !TidalConfig.armorShowEmptySlots;
            TidalConfig.save();
        });
        modulePreferenceControls.add(addRenderableWidget(armorEmptySlotsControl));
        armorWarningThresholdControl = new TidalUi.ValueSlider(0, 0, width, 38,
                "Warning threshold", null,
                () -> moduleIntensity("armor_durability_warning"), value -> {
            TidalModule module = TidalModules.byId("armor_durability_warning");
            if (module != null) module.intensity = value;
            TidalConfig.save();
        }, 5, 50);
        modulePreferenceControls.add(addRenderableWidget(armorWarningThresholdControl));
        dropBeamSettingsButton = new TidalUi.ActionButton(0, 0, width, 28,
                "Beam settings", TidalUi.ActionButton.Style.SECONDARY,
                () -> minecraft.gui.setScreen(new TidalDropBeamSettingsScreen(this)));
        modulePreferenceControls.add(addRenderableWidget(dropBeamSettingsButton));
        nowPlayingCoverControl = new TidalUi.CheckOption(0, 0, width, 28,
                "Show cover art", null, TidalConfig.nowPlayingShowCover, () -> {
            TidalConfig.nowPlayingShowCover = !TidalConfig.nowPlayingShowCover;
            nowPlayingCoverControl.setChecked(TidalConfig.nowPlayingShowCover);
            TidalConfig.save();
        });
        nowPlayingProgressControl = new TidalUi.CheckOption(0, 0, width, 28,
                "Show progress", null, TidalConfig.nowPlayingShowProgress, () -> {
            TidalConfig.nowPlayingShowProgress = !TidalConfig.nowPlayingShowProgress;
            nowPlayingProgressControl.setChecked(TidalConfig.nowPlayingShowProgress);
            TidalConfig.save();
        });
        nowPlayingControlsControl = new TidalUi.CheckOption(0, 0, width, 28,
                "Show controls", null, TidalConfig.nowPlayingShowControls, () -> {
            TidalConfig.nowPlayingShowControls = !TidalConfig.nowPlayingShowControls;
            nowPlayingControlsControl.setChecked(TidalConfig.nowPlayingShowControls);
            TidalConfig.save();
        });
        nowPlayingCompactControl = new TidalUi.CheckOption(0, 0, width, 28,
                "Compact layout", null, TidalConfig.nowPlayingCompact, () -> {
            TidalConfig.nowPlayingCompact = !TidalConfig.nowPlayingCompact;
            nowPlayingCompactControl.setChecked(TidalConfig.nowPlayingCompact);
            TidalConfig.save();
            updateInspectorLayout();
        });
        lyricsTitleScreenControl = new TidalUi.CheckOption(0, 0, width, 28,
                "Show lyrics on title screen", null, TidalConfig.lyricsOnTitleScreen, () -> {
            TidalConfig.lyricsOnTitleScreen = !TidalConfig.lyricsOnTitleScreen;
            lyricsTitleScreenControl.setChecked(TidalConfig.lyricsOnTitleScreen);
            TidalConfig.save();
        });
        modulePreferenceControls.add(addRenderableWidget(nowPlayingCoverControl));
        modulePreferenceControls.add(addRenderableWidget(nowPlayingProgressControl));
        modulePreferenceControls.add(addRenderableWidget(nowPlayingControlsControl));
        modulePreferenceControls.add(addRenderableWidget(nowPlayingCompactControl));
        modulePreferenceControls.add(addRenderableWidget(lyricsTitleScreenControl));
        for (AbstractWidget control : modulePreferenceControls) {
            TidalWidgetCompat.setVisible(control, false);
        }
    }


    private void addSettingsControl(AbstractWidget widget, SettingsSection section) {
        addRenderableWidget(widget);
        settingsControls.add(widget);
        settingsControlSections.put(widget, section);
        TidalWidgetCompat.setVisible(widget, false);
    }

    private void addFrameGenSettingsControl(AbstractWidget widget) {
        addRenderableWidget(widget);
        frameGenControls.add(widget);
        TidalWidgetCompat.setVisible(widget, false);
        widget.active = false;
    }


    private final java.util.Map<AbstractWidget, SettingsSection> settingsControlSections =
            new java.util.IdentityHashMap<>();
    private final java.util.Map<AbstractWidget, HudSection> hudControlSections =
            new java.util.IdentityHashMap<>();

    private static int moduleIntensity(String id) {
        TidalModule module = TidalModules.byId(id);
        return module == null ? 100 : module.intensity;
    }

    private static int frameGenScaleIndex(int scale) {
        int[] scales = {50, 60, 67, 75, 85, 100};
        int selected = 0;
        for (int i = 1; i < scales.length; i++) {
            if (Math.abs(scales[i] - scale) < Math.abs(scales[selected] - scale)) {
                selected = i;
            }
        }
        return selected;
    }

    private static int frameGenScale(int index) {
        return switch (index) {
            case 1 -> 60;
            case 2 -> 67;
            case 3 -> 75;
            case 4 -> 85;
            case 5 -> 100;
            default -> 50;
        };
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
                TidalUi.ActionButton.Style.SECONDARY,
                this::resetModules));
        modsExportButton = addRenderableWidget(new TidalUi.ActionButton(gridX,
                footerControlY, 120, FOOTER_CONTROL_HEIGHT, "Export mod list",
                TidalUi.ActionButton.Style.SECONDARY, () -> minecraft.keyboardHandler
                        .setClipboard(TidalModManager.exportableMods().stream()
                                .map(entry -> entry.name + " (" + entry.id + ") "
                                        + entry.version)
                                .collect(java.util.stream.Collectors.joining("\n")))));
        previousButton = addRenderableWidget(new TidalUi.ActionButton(menuX, footerControlY,
                PAGER_BUTTON_WIDTH, FOOTER_CONTROL_HEIGHT, "‹",
                TidalUi.ActionButton.Style.ICON, () -> {
            page = Math.max(0, page - 1);
            closeInspector();
            refreshContent();
        }));
        nextButton = addRenderableWidget(new TidalUi.ActionButton(menuX, footerControlY,
                PAGER_BUTTON_WIDTH, FOOTER_CONTROL_HEIGHT, "›",
                TidalUi.ActionButton.Style.ICON, () -> {
            page = Math.min(pageCount - 1, page + 1);
            closeInspector();
            refreshContent();
        }));
    }

    private void resetModules() {
        TidalConfig.uiAnimations = true;
        TidalConfig.advancedDeveloperMode = false;
        TidalConfig.uiAntialiasing = 2;
        TidalConfig.defaultHudStyle = TidalModule.HudStyle.ROUNDED;
        TidalConfig.defaultHudAccent = TidalTheme.DEFAULT_ACCENT;
        TidalConfig.lightTheme = false;
        TidalConfig.themeAccent = TidalTheme.DEFAULT_ACCENT;
        TidalTheme.apply(false, TidalConfig.themeAccent);
        TidalConfig.hudEnabled = true;
        TidalConfig.armorDurabilityPercent = true;
        TidalConfig.armorShowBar = true;
        TidalConfig.armorHorizontalLayout = false;
        TidalConfig.armorShowEmptySlots = false;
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
            module.backgroundEnabled = true;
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
            int perPage = Math.max(1, MOD_COLUMNS * modRowsPerPage);
            pageCount = Math.max(1, (installedMods.size() + perPage - 1) / perPage);
            page = Math.max(0, Math.min(page, pageCount - 1));
            updateVisibleWidgets();
            updateInspectorLayout();
            return;
        }
        if (tab == Tab.COSMETICS || tab == Tab.FRAMEGEN || tab == Tab.SOCIALS) {
            entries.clear();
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
                if (!module.implemented) continue;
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
                .thenComparing((TidalModule module) -> module.category.ordinal())
                .thenComparing(byName));

        if (selected == null || !implementedModules.contains(selected)) {
            selected = implementedModules.isEmpty() ? null : implementedModules.get(0);
            selectedForRender = selected;
        }
        rebuildEntries();
        pageCount = tab == Tab.MODULES
                ? Math.max(1, entryRowCount() - rowsPerPage + 1)
                : Math.max(1, (entryRowCount() + rowsPerPage - 1) / rowsPerPage);
        page = Math.max(0, Math.min(page, pageCount - 1));
        updateVisibleWidgets();
        updateInspectorLayout();
    }

    private void syncControlState() {
        if (frameGenerationEnableControl != null) {
            frameGenerationEnableControl.setChecked(TidalConfig.frameGenerationEnabled);
        }
        if (fsrEnableControl != null) fsrEnableControl.setChecked(TidalConfig.fsrEnabled);
        if (armorBarControl != null) armorBarControl.setChecked(TidalConfig.armorShowBar);
        if (armorEmptySlotsControl != null) {
            armorEmptySlotsControl.setChecked(TidalConfig.armorShowEmptySlots);
        }
    }

    private static boolean matchesFilter(TidalModule module, ModuleFilter filter) {
        return filter.category == null || module.category == filter.category;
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
        String searchable = (module.name + " " + module.description + " "
                + module.id.replace('_', ' ') + " " + TidalUi.displayName(module.group)
                + " " + aliases + " " + module.settings.stream()
                .map(setting -> setting.label + " " + setting.id.replace('_', ' '))
                .collect(java.util.stream.Collectors.joining(" "))).toLowerCase(Locale.ROOT);
        for (String token : query.split("\\s+")) {
            if (!searchable.contains(token)) return false;
        }
        return true;
    }

    private boolean isGlobalModuleSearch(String query) {
        return !query.isEmpty() && (tab == Tab.HUD || tab == Tab.MODULES);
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
        int startY = gridY + 62;
        int bottom = footerY - 10;
        int contentHeight = 0;
        for (AbstractWidget control : settingsControls) {
            if (settingsControlSections.get(control) != settingsSection) continue;
            contentHeight += control.getHeight() + 12;
        }
        int viewportHeight = Math.max(0, bottom - (gridY + 58));
        settingsScrollOffset = Math.max(0,
                Math.min(settingsScrollOffset, Math.max(0,
                        contentHeight - 12 - viewportHeight)));
        int y = startY - settingsScrollOffset;
        for (AbstractWidget control : settingsControls) {
            if (settingsControlSections.get(control) != settingsSection) continue;
            control.setPosition(x, y);
            y += control.getHeight() + 12;
        }
    }

    private void layoutFrameGenControls() {
        int x = gridX + 8;
        int startY = gridY + 114;
        int bottom = footerY - 10;
        int contentHeight = 0;
        for (AbstractWidget control : frameGenControls) {
            if (control == frameGenScaleControl && !TidalConfig.fsrEnabled) continue;
            contentHeight += control.getHeight() + 12;
        }
        int viewportHeight = Math.max(0, bottom - startY);
        frameGenScrollOffset = Math.max(0,
                Math.min(frameGenScrollOffset,
                        Math.max(0, contentHeight - 12 - viewportHeight)));
        int y = startY - frameGenScrollOffset;
        for (AbstractWidget control : frameGenControls) {
            if (control == frameGenScaleControl && !TidalConfig.fsrEnabled) continue;
            control.setPosition(x, y);
            y += control.getHeight() + 12;
        }
    }

    private void updateVisibleWidgets() {
        String query = search == null ? searchValue.trim().toLowerCase(Locale.ROOT)
                : search.getValue().trim().toLowerCase(Locale.ROOT);
        boolean moduleSearch = isGlobalModuleSearch(query);
        if (tab == Tab.SETTINGS) layoutSettingsControls();
        if (tab == Tab.FRAMEGEN) layoutFrameGenControls();
        for (TidalUi.ModuleRow card : moduleCards) TidalWidgetCompat.setVisible(card, false);
        for (TidalUi.InstalledModRow card : modCards) TidalWidgetCompat.setVisible(card, false);

        int sidebarIndex = 0;
        if (tab == Tab.HUD) {
            for (HudSection section : HudSection.values()) {
                if (sidebarIndex >= sidebarButtons.size()) break;
                sidebarButtons.get(sidebarIndex++).highlighted = hudSection == section;
            }
        } else if (tab == Tab.MODULES) {
            for (ModuleFilter filter : ModuleFilter.values()) {
                if (sidebarIndex >= sidebarButtons.size()) break;
                sidebarButtons.get(sidebarIndex++).highlighted = moduleFilter == filter;
            }
        } else if (tab == Tab.MODS) {
            for (ModFilter filter : ModFilter.values()) {
                if (sidebarIndex >= sidebarButtons.size()) break;
                sidebarButtons.get(sidebarIndex++).highlighted = modFilter == filter;
            }
        } else if (tab == Tab.COSMETICS) {
            sidebarIndex = sidebarButtons.size();
        } else if (tab == Tab.SETTINGS) {
            for (SettingsSection section : SETTINGS_SECTIONS) {
                if (sidebarIndex >= sidebarButtons.size()) break;
                sidebarButtons.get(sidebarIndex++).highlighted = settingsSection == section;
            }
        }
        for (TidalUi.ActionButton button : sidebarButtons) {
            TidalWidgetCompat.setVisible(button, !moduleSearch);
        }
        if (tab == Tab.SETTINGS && !moduleSearch) layoutSettingsSidebar();
        for (TidalUi.ActionButton button : mainNavigationButtons) {
            TidalWidgetCompat.setVisible(button, true);
        }
        for (TidalUi.ActionButton button : mainNavigationButtons) {
            button.highlighted = button.getMessage().getString().equals(switch (tab) {
                case MODULES -> "Modules";
                case MODS -> "Mods";
                case FRAMEGEN -> "FrameGen";
                case SOCIALS -> "Socials";
                case COSMETICS -> "Closet";
                case SETTINGS -> "Settings";
                default -> "";
            });
        }
        fpsBoostControl.setPosition(gridX + 8, gridY + 30);
        fpsBoostControl.setWidth(Math.max(1, gridWidth - 16));
        fpsBoostControl.setChecked(TidalConfig.fpsBoostEnabled);
        TidalWidgetCompat.setVisible(fpsBoostControl, tab == Tab.MODS);
        for (TidalUi.ActionButton button : contextButtons) {
            String label = button.getMessage().getString();
            button.highlighted = switch (tab) {
                case MODULES -> java.util.Arrays.stream(ModuleFilter.values())
                        .anyMatch(filter -> filter.label.equals(label)
                                && filter == moduleFilter);
                case MODS -> java.util.Arrays.stream(ModFilter.values())
                        .anyMatch(filter -> filter.label.equals(label) && filter == modFilter);
                case SETTINGS -> java.util.Arrays.stream(SETTINGS_SECTIONS)
                        .anyMatch(section -> section.label.equals(label)
                                && section == settingsSection);
                default -> false;
            };
        }

        TidalWidgetCompat.setVisible(galleryButton, false);
        galleryButton.setPosition(gridX + TidalUi.CARD_CONTENT_INSET, gridY + 245);
        for (AbstractWidget control : settingsControls) {
            boolean inCategory = !moduleSearch && tab == Tab.SETTINGS
                    && settingsControlSections.get(control) == settingsSection;
            TidalWidgetCompat.setVisible(control, inCategory && (query.isEmpty()
                    || matchesSearchText(control.getMessage().getString(), query)
                    || matchesSearchText(settingsSection.label, query))
                    && control.getY() >= gridY + 58
                    && control.getBottom() <= footerY - 10);
        }
        for (AbstractWidget control : frameGenControls) {
            boolean visible = !moduleSearch && tab == Tab.FRAMEGEN
                    && (control != frameGenScaleControl || TidalConfig.fsrEnabled)
                    && (query.isEmpty()
                    || matchesSearchText(control.getMessage().getString(), query))
                    && control.getY() >= gridY + 58
                    && control.getBottom() <= footerY - 10;
            TidalWidgetCompat.setVisible(control, visible);
            control.active = visible;
        }
        layoutCosmeticsControls();
        for (AbstractWidget control : hudControls) {
            TidalWidgetCompat.setVisible(control, !moduleSearch && tab == Tab.HUD
                    && hudControlSections.get(control) == hudSection);
        }

        int firstRow = tab == Tab.MODULES ? page : page * rowsPerPage;
        int cardIndex = 0;
        for (GridEntry entry : entries) {
            int localRow = entry.row - firstRow;
            if (localRow < 0 || localRow >= rowsPerPage) continue;
            if (cardIndex < moduleCards.size()) {
                TidalModule module = entry.module;
                TidalUi.ModuleRow card = moduleCards.get(cardIndex++);
                int x = gridColumnX(entry.column);
                int y = gridY + localRow * ROW_PITCH;
                card.setRectangle(gridColumnWidth(entry.column), CARD_HEIGHT, x, y);
                card.setModule(module, () -> selectModule(module), () -> toggleModule(module));
                TidalWidgetCompat.setVisible(card, true);
                card.active = !inspectorOpen;
            }
        }
        int firstMod = page * MOD_COLUMNS * modRowsPerPage;
        for (int i = 0; i < MOD_COLUMNS * modRowsPerPage; i++) {
            int entryIndex = firstMod + i;
            if (entryIndex >= installedMods.size() || i >= modCards.size()) break;
            TidalModManager.ModEntry entry = installedMods.get(entryIndex);
            TidalUi.InstalledModRow card = modCards.get(i);
            int row = i / MOD_COLUMNS;
            card.setRectangle(Math.max(1, gridWidth - GRID_GAP), MOD_ROW_HEIGHT,
                    gridX + GRID_GAP / 2,
                    gridY + MODS_HERO_HEIGHT + 12 + row * MOD_ROW_PITCH);
            card.setEntry(entry);
            TidalWidgetCompat.setVisible(card, tab == Tab.MODS);
        }

        boolean showFpsBoost = tab == Tab.MODS && !moduleSearch
                && (query.isEmpty() || matchesSearchText("FPS Boost", query))
                && (modFilter == ModFilter.ALL || modFilter == ModFilter.RUNTIME_TOGGLE);
        TidalWidgetCompat.setVisible(fpsBoostControl, showFpsBoost);
        if (showFpsBoost) {
            int heroWidth = Math.max(1, gridWidth - 8);
            int toggleWidth = Math.max(90, Math.min(170, heroWidth / 3));
            fpsBoostControl.setPosition(gridX + 4 + heroWidth - 14 - toggleWidth,
                    gridY + 4 + (MODS_HERO_HEIGHT - 28) / 2);
            fpsBoostControl.setWidth(toggleWidth);
        }

        boolean gridTab = moduleSearch || tab == Tab.MODULES || tab == Tab.MODS
                || (tab == Tab.HUD && hudSection == HudSection.ELEMENTS);
        TidalWidgetCompat.setVisible(hudToggleButton,
                tab == Tab.HUD && hudSection == HudSection.ELEMENTS);
        TidalWidgetCompat.setVisible(editHudButton, !moduleSearch && tab == Tab.HUD
                && hudSection == HudSection.ELEMENTS);
        TidalWidgetCompat.setVisible(resetButton, false);
        modsExportButton.setPosition(gridX + 8,
                footerY - FOOTER_CONTROL_HEIGHT - 8);
        TidalWidgetCompat.setVisible(modsExportButton, tab == Tab.MODS);
        TidalWidgetCompat.setVisible(previousButton,
                gridTab && tab != Tab.MODULES && pageCount > 1);
        TidalWidgetCompat.setVisible(nextButton,
                gridTab && tab != Tab.MODULES && pageCount > 1);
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
                || equippedSkinIntegrationControl == null
                || showOwnNametagControl == null
                || shareTidalPresenceControl == null
                || discordRichPresenceControl == null) return;
        boolean cosmeticsVisible = false;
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
        TidalWidgetCompat.setVisible(zoomOutButton, skinPage && TidalConfig.enableAquaCosmetics
                && TidalConfig.showEquippedSkinIntegration);
        TidalWidgetCompat.setVisible(zoomInButton,
                TidalWidgetCompat.isVisible(zoomOutButton));
        boolean controlsPage = cosmeticsVisible
                && cosmeticsSection == CosmeticsSection.CONTROLS;
        boolean presencePage = cosmeticsVisible
                && cosmeticsSection == CosmeticsSection.PRESENCE;
        boolean compactControls = gridHeight < 160;
        int optionHeight = compactControls ? 22 : 28;
        int controlStart = compactControls ? 40 : 60;
        int controlPitch = compactControls ? 26 : 40;
        int presenceStart = compactControls ? 48 : 72;
        enableAquaCosmeticsControl.setHeight(optionHeight);
        equippedSkinIntegrationControl.setHeight(optionHeight);
        showOwnNametagControl.setHeight(optionHeight);
        shareTidalPresenceControl.setHeight(optionHeight);
        enableAquaCosmeticsControl.setPosition(contentX, gridY + controlStart);
        enableAquaCosmeticsControl.setWidth(contentWidth);
        enableAquaCosmeticsControl.setChecked(TidalConfig.enableAquaCosmetics);
        equippedSkinIntegrationControl.setPosition(contentX, gridY + controlStart + controlPitch);
        equippedSkinIntegrationControl.setWidth(contentWidth);
        equippedSkinIntegrationControl.setChecked(TidalConfig.showEquippedSkinIntegration);
        showOwnNametagControl.setPosition(contentX, gridY + controlStart + controlPitch * 2);
        showOwnNametagControl.setWidth(contentWidth);
        showOwnNametagControl.setChecked(TidalConfig.showOwnNametag);
        shareTidalPresenceControl.setPosition(contentX, gridY + presenceStart);
        shareTidalPresenceControl.setWidth(contentWidth);
        shareTidalPresenceControl.setChecked(TidalConfig.shareTidalPresence);
        discordRichPresenceControl.setHeight(optionHeight);
        discordRichPresenceControl.setPosition(contentX, gridY + presenceStart + controlPitch);
        discordRichPresenceControl.setWidth(contentWidth);
        discordRichPresenceControl.setChecked(TidalConfig.discordRichPresence);
        TidalWidgetCompat.setVisible(enableAquaCosmeticsControl, controlsPage);
        TidalWidgetCompat.setVisible(equippedSkinIntegrationControl, controlsPage);
        TidalWidgetCompat.setVisible(showOwnNametagControl, controlsPage);
        TidalWidgetCompat.setVisible(shareTidalPresenceControl, presencePage);
        TidalWidgetCompat.setVisible(discordRichPresenceControl, presencePage);
    }

    private void selectModule(TidalModule module) {
        selected = module;
        selectedForRender = module;
        inspectorOpen = true;
        inspectorSettingsOpen = false;
        inspectorSettingsScroll = 0;
        capturingKey = false;
        updateInspectorLayout();
        updateVisibleWidgets();
    }

    private void toggleModule(TidalModule module) {
        if (!module.enabled && module.blockedByServerSafeMode()) return;
        module.enabled = !module.enabled;
        if (module.enabled) TidalHud.placeInAvailableSpace(module);
        TidalConfig.save();
        updateVisibleWidgets();
    }

    private void updateModuleSetting(TidalModule module, TidalSetting setting, Object value) {
        if (!setting.set(value)) return;
        if (setting.type == TidalSetting.Type.KEYBIND) {
            TidalKeybinds.setKeyCode(module, (Integer) setting.value());
        } else {
            TidalHud.settingsChanged(module);
            TidalConfig.save();
        }
        updateInspectorLayout();
    }

    private void resetModuleSettings(TidalModule module) {
        for (TidalSetting setting : module.settings) {
            if (setting.type != TidalSetting.Type.KEYBIND) setting.reset();
        }
        TidalKeybinds.setKeyCode(module, TidalKeybinds.defaultKeyCode(module));
        TidalHud.settingsChanged(module);
        TidalConfig.save();
        updateInspectorLayout();
    }

    private void updateInspectorLayout() {
        if (inspector == null) return;
        TidalUi.ModuleRow anchor = null;
        for (TidalUi.ModuleRow card : moduleCards) {
            if (TidalWidgetCompat.isVisible(card) && card.getMessage().getString().equals(
                    selected == null ? "" : selected.name)) {
                anchor = card;
                break;
            }
        }
        int inspectorWidth = Math.min(224, Math.max(180,
                menuWidth - GRID_INSET * 2));
        int descriptionLines = selected == null ? 1 : TidalUi.wrapText(font,
                selected.description, inspectorWidth - INSPECTOR_INSET * 2).size();
        int desiredHeight = inspectorSettingsOpen && selected != null
                ? 78 + selected.settings.size() * 25
                : selected != null && selected.implemented
                ? selected.id.equals("armor_status") || selected.id.equals("armor_durability")
                ? 330
                : selected.id.equals("armor_durability_warning") ? 168
                : selected.id.equals("ddrop_beam") ? 250
                : selected.id.equals("now_playing") ? 290
                : selected.id.equals("fullbright") ? 204
                : selected.id.equals("zoom") ? 260
                : Math.max(144, 108 + descriptionLines * font.lineHeight)
                : Math.max(106, 80 + descriptionLines * font.lineHeight);
        int inspectorHeight = Math.min(desiredHeight,
                Math.max(1, footerY - gridY - 8));
        int x = menuX + menuWidth - inspectorWidth - 10;
        int y = gridY + 8;
        if (anchor != null) {
            int rightX = anchor.getRight() + GRID_GAP;
            int leftX = anchor.getX() - inspectorWidth - GRID_GAP;
            if (rightX + inspectorWidth <= menuX + menuWidth - INSPECTOR_INSET) x = rightX;
            else if (leftX >= menuX + INSPECTOR_INSET) x = leftX;
            else x = Math.max(menuX + INSPECTOR_INSET,
                    menuX + menuWidth - inspectorWidth - INSPECTOR_INSET);
            y = anchor.getY() - 4;
        }
        x = Math.max(menuX + INSPECTOR_INSET,
                Math.min(x, menuX + menuWidth - inspectorWidth - INSPECTOR_INSET));
        y = Math.max(gridY, Math.min(y, footerY - inspectorHeight - 4));
        inspector.setContext(selected, inspectorOpen, x, y, inspectorWidth, inspectorHeight);
        layoutModulePreferenceControls(selected, inspectorOpen && !inspectorSettingsOpen,
                x, y, inspectorWidth);
    }

    private void layoutModulePreferenceControls(TidalModule module, boolean open,
                                                int x, int y, int width) {
        int contentX = x + INSPECTOR_INSET;
        int contentWidth = Math.max(1, width - INSPECTOR_INSET * 2);
        int rowY = y + 80;
        for (int i = 0; i < modulePreferenceControls.size(); i++) {
            AbstractWidget control = modulePreferenceControls.get(i);
            if (control == dropBeamSettingsButton) {
                control.setPosition(contentX, rowY);
                control.setWidth(contentWidth);
                TidalWidgetCompat.setVisible(control, open && module != null
                        && module.id.equals("ddrop_beam"));
            } else if (control == armorWarningThresholdControl) {
                control.setPosition(contentX, rowY);
                control.setWidth(contentWidth);
                TidalWidgetCompat.setVisible(control, open && module != null
                        && module.id.equals("armor_durability_warning"));
            } else if (control == nowPlayingCoverControl
                    || control == nowPlayingProgressControl
                    || control == nowPlayingControlsControl
                    || control == nowPlayingCompactControl) {
                int row = control == nowPlayingCoverControl ? 0
                        : control == nowPlayingProgressControl ? 1
                        : control == nowPlayingControlsControl ? 2 : 3;
                control.setPosition(contentX, rowY + row * 32);
                control.setWidth(contentWidth);
                TidalWidgetCompat.setVisible(control, open && module != null
                        && module.id.equals("now_playing"));
                if (control == nowPlayingCoverControl) {
                    nowPlayingCoverControl.setChecked(TidalConfig.nowPlayingShowCover);
                } else if (control == nowPlayingProgressControl) {
                    nowPlayingProgressControl.setChecked(TidalConfig.nowPlayingShowProgress);
                } else if (control == nowPlayingControlsControl) {
                    nowPlayingControlsControl.setChecked(TidalConfig.nowPlayingShowControls);
                } else {
                    nowPlayingCompactControl.setChecked(TidalConfig.nowPlayingCompact);
                }
            } else if (control == lyricsTitleScreenControl) {
                control.setPosition(contentX, rowY);
                control.setWidth(contentWidth);
                TidalWidgetCompat.setVisible(
                        control, open && module != null && module.id.equals("lyrics"));
                lyricsTitleScreenControl.setChecked(TidalConfig.lyricsOnTitleScreen);
            } else if (i == 0) {
                control.setPosition(contentX, rowY);
                TidalWidgetCompat.setVisible(
                        control, open && module != null && module.id.equals("fullbright"));
            } else if (control == armorDisplayControl || control == armorLayoutControl
                    || control == armorBarControl || control == armorEmptySlotsControl) {
                int armorY = control == armorDisplayControl ? 0
                        : control == armorLayoutControl ? 56
                        : control == armorBarControl ? 112 : 146;
                control.setPosition(contentX, rowY + armorY);
                control.setWidth(contentWidth);
                TidalWidgetCompat.setVisible(control, open && module != null
                        && (module.id.equals("armor_status")
                        || module.id.equals("armor_durability")));
            } else {
                control.setPosition(contentX, rowY + (i - 1) * 44);
                TidalWidgetCompat.setVisible(
                        control, open && module != null && module.id.equals("zoom"));
            }
        }
    }

    private void closeInspector() {
        inspectorOpen = false;
        capturingKey = false;
        if (inspector != null) {
            inspector.setContext(selected, false, inspector.getX(), inspector.getY(),
                    inspector.getWidth(), inspector.getHeight());
            inspectorSettingsOpen = false;
            bindingSetting = null;
            layoutModulePreferenceControls(selected, false, inspector.getX(), inspector.getY(),
                    inspector.getWidth());
        }
        updateVisibleWidgets();
    }

    private static String keyName(int keyCode) {
        if (keyCode == 0) return "Unbound";
        if (keyCode < 0) return "Mouse " + (-keyCode);
        return InputConstants.Type.KEYSYM.getOrCreate(keyCode).getDisplayName().getString();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        TidalMotion.beginFrame();
        float progress = transitionProgress();
        float tabProgress = tabTransition.step(1.0f,
                TidalTheme.Motion.PANEL_STIFFNESS, TidalTheme.Motion.SPRING_DAMPING);
        float frameProgress = progress * tabProgress;
        TidalUi.setFrameAlpha(frameProgress);
        TidalUi.setHoverSuppressed(inspectorOpen);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(width / 2.0f, height / 2.0f
                + TRANSITION_OFFSET_Y * (1.0f - progress)
                + 4.0f * (1.0f - tabProgress));
        float scale = TRANSITION_SCALE + (1.0f - TRANSITION_SCALE) * progress;
        pose.scale(scale, scale);
        pose.translate(-width / 2.0f, -height / 2.0f);
        TidalUi.windowSurface(graphics, menuX, menuY, menuWidth, menuHeight);
        int logoSize = 30;
        int logoX = menuX + 14;
        int logoY = menuY + 14;
        graphics.blit(RenderPipelines.GUI_TEXTURED, BRAND_LOGO, logoX, logoY, 0, 0,
                logoSize, logoSize, 1920, 1920, 1920, 1920, 0xFFFFFFFF);
        int brandTextX = logoX + logoSize + 7;
        int brandTextWidth = Math.max(1, menuX + sidebarWidth - brandTextX - 10);
        TidalUi.titleLabel(graphics, font, TidalUi.fitText(font, "TIDAL",
                Math.round(brandTextWidth / TidalTheme.TypeScale.TITLE)),
                brandTextX, menuY + 14,
                TidalUi.PRIMARY);
        TidalUi.label(graphics, font,
                TidalUi.fitText(font, "by Graphine Studios", brandTextWidth),
                brandTextX, menuY + 34,
                TidalUi.SECONDARY);
        String query = search == null ? searchValue.trim().toLowerCase(Locale.ROOT)
                : search.getValue().trim().toLowerCase(Locale.ROOT);
        boolean globalModuleSearch = isGlobalModuleSearch(query);
        if (!globalModuleSearch && tab == Tab.SOCIALS && socialsPage != null) {
            socialsPage.extractEmbeddedRenderState(graphics, mouseX, mouseY, delta);
        } else if (!globalModuleSearch && tab == Tab.COSMETICS
                && cosmeticsPage != null) {
            cosmeticsPage.extractEmbeddedRenderState(graphics, mouseX, mouseY, delta);
        } else if (!globalModuleSearch && tab == Tab.FRAMEGEN) {
            drawFrameGenPage(graphics);
        } else if (!globalModuleSearch && tab == Tab.SETTINGS) {
            drawStaticCategory(graphics);
        } else if (!globalModuleSearch && tab == Tab.MODS) {
            drawModsHero(graphics);
            boolean searching = search == null ? !searchValue.isBlank()
                    : !search.getValue().isBlank();
            if (installedMods.isEmpty()) {
                drawModsEmptyState(graphics, searching
                        ? "No mods match this search."
                        : switch (modFilter) {
                            case FAVORITES -> "No favorite mods yet.";
                            case CONFIGURABLE -> "No configurable mods installed.";
                            case RUNTIME_TOGGLE -> "No runtime-toggleable mods installed.";
                            default -> "No mods installed.";
                        },
                        searching ? "Try a different name or clear the search."
                                : "Installed Fabric mods appear here with their real state.");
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
                && tab != Tab.COSMETICS && tab != Tab.FRAMEGEN && tab != Tab.SOCIALS) {
            boolean searching = search == null ? !searchValue.isBlank()
                    : !search.getValue().isBlank();
            String title = searching ? "No modules match this search."
                    : tab == Tab.MODULES ? "No available modules in this category."
                    : "No HUD modules are available.";
            String detail = searching ? "Try a different name or clear the search."
                    : "Change the category or search for another feature.";
            int emptyY = gridY + 8;
            TidalUi.emptyState(graphics, font, title, detail, gridX + 4, emptyY,
                    Math.max(1, gridWidth - 8), Math.max(72, footerY - emptyY - 10));
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        if (tab == Tab.MODULES && !inspectorOpen && !TidalUiTestRunner.isActive()) {
            for (TidalUi.ModuleRow card : moduleCards) {
                if (TidalWidgetCompat.isVisible(card) && card.isMouseOver(mouseX, mouseY)) {
                    TidalUi.drawTooltip(graphics, font, card.getModule().description,
                            card.getX(), card.getY(), card.getWidth(), card.getHeight(),
                            true);
                    break;
                }
            }
        }
        if ((tab == Tab.HUD && hudSection == HudSection.ELEMENTS
                || tab == Tab.MODS) && pageCount > 1) {
            TidalUi.centeredLabel(graphics, font, footerPageLabel,
                    pagerLabelX + pagerLabelWidth / 2,
                    footerControlY + (FOOTER_CONTROL_HEIGHT - font.lineHeight) / 2,
                    TidalUi.SECONDARY);
        }

        pose.popMatrix();
        TidalUi.setFrameAlpha(1.0f);
        TidalUi.setHoverSuppressed(false);
    }

    private static void drawRoundedSkinHead(GuiGraphicsExtractor graphics, Identifier texture,
                                            int x, int y, int size) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 8, 8,
                size, size, 8, 8, 64, 64, 0xFFFFFFFF);
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 40, 8,
                size, size, 8, 8, 64, 64, 0xFFFFFFFF);
        int[] cornerInsets = {3, 2, 1, 0};
        for (int row = 0; row < cornerInsets.length; row++) {
            int inset = cornerInsets[row];
            int mask = TidalTheme.ELEVATED;
            graphics.fill(x, y + row, x + inset, y + row + 1, mask);
            graphics.fill(x + size - inset, y + row, x + size, y + row + 1, mask);
            graphics.fill(x, y + size - row - 1,
                    x + inset, y + size - row, mask);
            graphics.fill(x + size - inset, y + size - row - 1,
                    x + size, y + size - row, mask);
        }
    }

    private void drawCosmeticsPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        String title = cosmeticsSection.label;
        String subtitle = switch (cosmeticsSection) {
            case SKIN -> "Preview the Minecraft skin currently equipped by this player.";
            case CONTROLS -> "Control which equipped-skin previews Tidal displays.";
            case PRESENCE ->
                    "Presence uses your verified Minecraft link; rank lookups send relevant UUIDs. Aqua sign-in is required.";
        };
        TidalUi.strongLabel(graphics, font, title, gridX + 8, gridY + 4, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, TidalUi.fitText(font, subtitle,
                Math.max(1, gridWidth - 16)), gridX + 8, gridY + 20, TidalUi.SECONDARY);

        if (cosmeticsSection == CosmeticsSection.SKIN) {
            TidalUi.cleanCard(graphics, skinPreviewX, skinPreviewY,
                    skinPreviewWidth, skinPreviewHeight);
            if (!TidalConfig.enableAquaCosmetics) {
                TidalUi.centeredLabel(graphics, font, "Tidal Cosmetics are disabled",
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
            PlayerSkin playerSkin;
            EntityRenderState renderState;
            if (minecraft.player != null) {
                playerSkin = minecraft.player.getSkin();
                renderState = minecraft.getEntityRenderDispatcher()
                        .extractEntity(minecraft.player, delta);
            } else {
                playerSkin = offlinePlayerSkin();
                AvatarRenderState avatar = new AvatarRenderState();
                avatar.skin = playerSkin;
                avatar.showHat = true;
                avatar.showJacket = true;
                avatar.showLeftPants = true;
                avatar.showRightPants = true;
                avatar.showLeftSleeve = true;
                avatar.showRightSleeve = true;
                avatar.showCape = playerSkin.cape() != null;
                avatar.pose = Pose.STANDING;
                avatar.scale = 1.0f;
                avatar.ageScale = 1.0f;
                avatar.boundingBoxWidth = 0.6f;
                avatar.boundingBoxHeight = 1.8f;
                avatar.eyeHeight = 1.62f;
                avatar.shadowRadius = 0.0f;
                renderState = avatar;
            }
            renderState.shadowPieces.clear();
            renderState.outlineColor = EntityRenderState.NO_OUTLINE;
            if (renderState instanceof LivingEntityRenderState living) {
                living.bodyRot = 180.0f + previewRotation;
                living.yRot = previewRotation;
                living.xRot = 0.0f;
            }
            int viewportTop = skinPreviewY + 22;
            int viewportBottom = skinPreviewY + skinPreviewHeight - 34;
            float fitZoom = Math.min(previewZoom,
                    Math.max(24.0f, (viewportBottom - viewportTop) * 0.42f));
            graphics.entity(renderState, fitZoom, new Vector3f(0.0f, 0.0f, 0.0f),
                    new Quaternionf().rotateZ((float) Math.PI), new Quaternionf(),
                    skinPreviewX + 8, viewportTop,
                    skinPreviewX + skinPreviewWidth - 8,
                    viewportBottom);
            String model = TidalUi.displayWords(playerSkin.model().toString());
            TidalUi.label(graphics, font, "Equipped Minecraft skin · " + model,
                    skinPreviewX + 12, skinPreviewY + 8, TidalUi.SECONDARY);
        } else if (cosmeticsSection == CosmeticsSection.PRESENCE) {
            TidalUi.label(graphics, font, TidalUi.fitText(font,
                    TidalClient.socialStatusMessage(), Math.max(1, gridWidth - 16)),
                    gridX + 8, gridY + (gridHeight < 160 ? 35 : 52),
                    TidalUi.SECONDARY);
        }
    }

    private PlayerSkin offlinePlayerSkin() {
        PlayerSkin fallback = DefaultPlayerSkin.getDefaultSkin();
        var profile = minecraft.getGameProfile();
        if (profile == null) return fallback;
        UUID profileId = profile.id();
        if (!profileId.equals(offlineSkinProfileId)) {
            offlineSkinProfileId = profileId;
            offlinePlayerSkin = fallback;
            minecraft.getSkinManager().get(profile).whenComplete((skin, failure) ->
                    minecraft.execute(() -> {
                        if (!profileId.equals(offlineSkinProfileId)) return;
                        if (failure != null) {
                            System.getLogger(TidalScreen.class.getName()).log(
                                    System.Logger.Level.WARNING,
                                    "Could not load the title-screen player skin", failure);
                            return;
                        }
                        offlinePlayerSkin = skin.orElse(fallback);
                    }));
        }
        PlayerSkin skin = offlinePlayerSkin == null ? fallback : offlinePlayerSkin;
        Identifier cape = CapeBackendBridge.textureForPlayer(profileId);
        if (cape == null || skin.cape() != null
                && cape.equals(skin.cape().texturePath())) return skin;
        return new PlayerSkin(skin.body(), new ClientAsset.ResourceTexture(cape, cape),
                skin.elytra(), skin.model(), skin.secure());
    }

    private void drawSectionIntro(GuiGraphicsExtractor graphics, String title, String detail) {
        TidalUi.titleLabel(graphics, font, title, gridX + 4, gridY + 8, TidalUi.PRIMARY);
        TidalUi.captionLabel(graphics, font, TidalUi.fitText(font, detail,
                Math.max(0, gridWidth - 8)), gridX + 4, gridY + 26, TidalUi.SECONDARY);
    }

    private void drawStatusPanel(GuiGraphicsExtractor graphics, String title, String status,
                                 String reason, String detail) {
        int x = gridX + 4;
        int y = gridY + 8;
        int width = Math.max(1, gridWidth - 8);
        TidalUi.cleanCard(graphics, x, y, width, 104);
        TidalUi.sectionLabel(graphics, font, title, x + 14, y + 12, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, status, x + 14, y + 32, TidalUi.SECONDARY);
        TidalUi.label(graphics, font, TidalUi.fitText(font, reason, width - 28),
                x + 14, y + 52, TidalUi.SECONDARY);
        TidalUi.label(graphics, font, TidalUi.fitText(font, detail, width - 28),
                x + 14, y + 70, TidalUi.MUTED);
    }

    private void drawFrameGenPage(GuiGraphicsExtractor graphics) {
        boolean enabled = TidalConfig.frameGenerationEnabled;
        String status = enabled
                ? TidalFrameGenRenderer.INSTANCE.statusLine() : "Disabled";
        TidalUi.titleLabel(graphics, font, "Frame generation", gridX + 4,
                gridY + 4, TidalUi.PRIMARY);
        int dotColor = enabled ? TidalUi.SUCCESS : TidalUi.MUTED;
        TidalUi.roundedRectLocal(graphics, gridX + 4, gridY + 24, 7, 7, 0,
                dotColor, 3);
        TidalUi.label(graphics, font,
                TidalUi.fitText(font, status, Math.max(0, gridWidth - 40)),
                gridX + 16, gridY + 20,
                enabled ? TidalUi.PRIMARY : TidalUi.MUTED);
        TidalUi.label(graphics, font,
                TidalUi.fitText(font, "Adaptive to display refresh; FSR "
                        + (enabled && TidalConfig.fsrEnabled
                                ? "on at " + TidalConfig.frameGenScalePercent + "%"
                                : "off"),
                        Math.max(0, gridWidth - 8)),
                gridX + 4, gridY + 36, TidalUi.MUTED);
        TidalUi.sectionLabel(graphics, font, "Generation modes", gridX + 4,
                gridY + 58, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, TidalUi.fitText(font,
                "Depth Reprojection: estimates motion from scene depth.",
                Math.max(1, gridWidth - 8)), gridX + 4, gridY + 76, TidalUi.SECONDARY);
        TidalUi.label(graphics, font, TidalUi.fitText(font,
                "Motion Vectors: uses vector data to preserve moving detail.",
                Math.max(1, gridWidth - 8)), gridX + 4, gridY + 92, TidalUi.SECONDARY);
    }

    private void drawModsHero(GuiGraphicsExtractor graphics) {
        if (!TidalWidgetCompat.isVisible(fpsBoostControl)) return;
        int x = gridX + 4;
        int y = gridY + 4;
        int width = Math.max(1, gridWidth - 8);
        TidalUi.card(graphics, x, y, width, MODS_HERO_HEIGHT, false);
        TidalUi.drawIcon(graphics, "fps_boost", x + 14, y + 18, TidalUi.ACCENT);
        int textX = x + 40;
        int toggleWidth = Math.max(90, Math.min(170, width / 3));
        int textWidth = Math.max(1, width - (textX - x) - toggleWidth - 30);
        TidalUi.strongLabel(graphics, font, "FPS Boost", textX, y + 14, TidalUi.PRIMARY);
        int wrappedBottom = TidalUi.wrappedLabel(graphics, font,
                "Balanced performance settings; restores your original options when disabled.",
                textX, y + 32, textWidth, TidalUi.SECONDARY);
        TidalUi.label(graphics, font, "Also refreshes Tidal HUD values at 10 Hz",
                textX, Math.max(y + 66, wrappedBottom + 2), TidalUi.MUTED);
    }

    private void drawModsEmptyState(GuiGraphicsExtractor graphics, String title, String detail) {
        int top = gridY + (TidalWidgetCompat.isVisible(fpsBoostControl)
                ? MODS_HERO_HEIGHT + 12 : 8);
        int width = Math.max(1, gridWidth - 8);
        int height = Math.max(96, Math.min(152, footerY - top - 10));
        TidalUi.emptyState(graphics, font, title, detail, gridX + 4, top, width, height);
    }

    private static String accountStatusText(TidalAquaIntegration.AccountStatus status) {
        return switch (status) {
            case CONNECTED -> "Signed in";
            case NOT_SIGNED_IN -> "Aqua account";
            case SESSION_EXPIRED -> "Session expired";
            case CONNECTION_UNAVAILABLE -> "Connection error";
            case OFFLINE_ACCOUNT -> "Offline account";
        };
    }

    private static int accountStatusColor(TidalAquaIntegration.AccountStatus status) {
        return switch (status) {
            case CONNECTED -> TidalUi.SUCCESS;
            case SESSION_EXPIRED -> TidalUi.WARNING;
            case CONNECTION_UNAVAILABLE -> TidalUi.ERROR;
            case OFFLINE_ACCOUNT -> TidalUi.MUTED;
            case NOT_SIGNED_IN -> TidalUi.SECONDARY;
        };
    }

    private final class AccountChip extends TidalClickableWidget {
        private float hover;

        private AccountChip(int x, int y, int width, int height) {
            super(x, y, width, height, Component.literal("Account"));
            setTooltip(Tooltip.create(Component.literal(
                    accountStatusText(TidalClient.aquaAccountStatus()))));
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                                int mouseY, float delta) {
            hover = TidalMotion.approach(hover,
                    active && isHoveredOrFocused() ? 1.0f : 0.0f, 14.0f);
            TidalUi.roundedRect(graphics, getX(), getY(), getWidth(), getHeight(), 0,
                    TidalUi.withAlpha(TidalUi.ELEVATED,
                            Math.round(16 + hover * 30)), 9);
            int headSize = 22;
            int headX = getX() + 6;
            int headY = getY() + (getHeight() - headSize) / 2;
            Identifier texture = minecraft.player != null && minecraft.player.getSkin() != null
                    ? minecraft.player.getSkin().body().texturePath()
                    : DefaultPlayerSkin.getDefaultSkin().body().texturePath();
            drawRoundedSkinHead(graphics, texture, headX, headY, headSize);

            TidalAquaIntegration.AccountStatus status = TidalClient.aquaAccountStatus();
            String aquaName = TidalClient.authenticatedAquaUsername();
            String name = aquaName == null ? "Sign in" : aquaName;
            int dotColor = accountStatusColor(status);
            int textX = headX + headSize + 7;
            int dotSize = 6;
            int dotX = getRight() - dotSize - 6;
            int textWidth = Math.max(1, dotX - textX - 6);
            if (getHeight() < 24) {
                int compactHeadSize = Math.min(12, getHeight() - 4);
                int compactHeadX = getX() + 4;
                int compactHeadY = getY() + (getHeight() - compactHeadSize) / 2;
                drawRoundedSkinHead(graphics, texture, compactHeadX, compactHeadY,
                        compactHeadSize);
                TidalUi.roundedRect(graphics, getRight() - 10,
                        getY() + (getHeight() - dotSize) / 2, dotSize, dotSize, 0,
                        dotColor, dotSize / 2);
                return;
            }
            TidalUi.label(graphics, font, TidalUi.fitText(font, name, textWidth),
                    textX, getY() + 4, TidalUi.PRIMARY);
            TidalUi.label(graphics, font,
                    TidalUi.fitText(font, accountStatusText(status), textWidth),
                    textX, getY() + (getHeight() <= 29 ? 15 : 18), dotColor == TidalUi.MUTED
                            ? TidalUi.SECONDARY : dotColor);
            TidalUi.roundedRect(graphics, dotX, getY() + (getHeight() - dotSize) / 2,
                    dotSize, dotSize, 0, dotColor, dotSize / 2);
        }

        @Override
        protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
            minecraft.gui.setScreen(new TidalProfileScreen(TidalScreen.this));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    private float transitionProgress() {
        if (!TidalConfig.uiAnimations || TidalUiTestRunner.isActive()) return closingAt == 0 ? 1.0f : 0.0f;
        long start = closingAt == 0 ? openedAt : closingAt;
        long duration = closingAt == 0
                ? OPEN_TRANSITION_MILLIS : CLOSE_TRANSITION_MILLIS;
        float raw = Math.max(0.0f, Math.min(1.0f,
                (TidalUi.nowMillis() - start) / (float) duration));
        float eased = TidalMotion.easeStandard(raw);
        return closingAt == 0 ? eased : 1.0f - eased;
    }

    private void drawStaticCategory(GuiGraphicsExtractor graphics) {
        int contentX = gridX + 8;
        String title = settingsSection.label;
        String description = switch (settingsSection) {
            case GENERAL -> "Back up, copy, or restore your Tidal configuration.";
            case INPUT -> "Open Minecraft Controls or Tidal keybinds to change shortcuts.";
            case AUDIO -> "Interface and notification sound levels. Minecraft master volume still applies.";
        };
        TidalUi.strongLabel(graphics, font, title, contentX, gridY + 12, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, description, contentX, gridY + 30,
                TidalUi.SECONDARY);
        String query = search == null ? searchValue.trim().toLowerCase(Locale.ROOT)
                : search.getValue().trim().toLowerCase(Locale.ROOT);
        if (!query.isEmpty()) {
            boolean anyVisible = false;
            for (AbstractWidget control : settingsControls) {
                if (TidalWidgetCompat.isVisible(control)) {
                    anyVisible = true;
                    break;
                }
            }
            if (!anyVisible) {
                TidalUi.strongLabel(graphics, font, "No matching settings.",
                        contentX, gridY + 60, TidalUi.SECONDARY);
                TidalUi.label(graphics, font, "Clear search to see all settings.",
                        contentX, gridY + 78, TidalUi.MUTED);
            }
        }
    }

    private void startClosing() {
        NAVIGATION_BACK_STACK.clear();
        closingAt = TidalUi.nowMillis();
        TidalSounds.playClose();
        closeInspector();
    }

    @Override
    public void tick() {
        super.tick();
        if (tab == Tab.SOCIALS && socialsPage != null) socialsPage.tick();
        if (tab == Tab.COSMETICS && cosmeticsPage != null) cosmeticsPage.tick();
        if (closingAt != 0
                && TidalUi.nowMillis() - closingAt >= CLOSE_TRANSITION_MILLIS) {
            minecraft.gui.setScreen(returnScreen);
        }
    }

    @Override
    public void removed() {
        if (socialsPage != null) socialsPage.disposeEmbedded();
        if (cosmeticsPage != null) cosmeticsPage.disposeEmbedded();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (closingAt != 0) return true;
        if (event.key() == 256) {
            if (capturingKey) {
                if (bindingSetting != null && selected != null) {
                    updateModuleSetting(selected, bindingSetting, 0);
                    bindingSetting = null;
                } else {
                    TidalKeybinds.setKeyCode(bindingTarget == null ? selected : bindingTarget, 0);
                }
                capturingKey = false;
                bindingTarget = null;
                refreshContent();
                return true;
            }
            startClosing();
            return true;
        }
        if (tab == Tab.SOCIALS && socialsPage != null
                && socialsPage.keyPressed(event)) return true;
        if (tab == Tab.COSMETICS && cosmeticsPage != null
                && cosmeticsPage.keyPressed(event)) return true;
        if (event.key() == InputConstants.KEY_RSHIFT && !capturingKey
                && !(getFocused() instanceof EditBox)) {
            startClosing();
            return true;
        }
        if (capturingKey && (bindingTarget != null || selected != null)) {
            TidalModule target = bindingTarget != null ? bindingTarget : selected;
            if (bindingSetting != null) {
                updateModuleSetting(target, bindingSetting, event.key());
                bindingSetting = null;
            } else {
                TidalKeybinds.setKeyCode(target, event.key());
            }
            capturingKey = false;
            bindingTarget = null;
            refreshContent();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (tab == Tab.SOCIALS && socialsPage != null
                && socialsPage.charTyped(event)) return true;
        if (tab == Tab.COSMETICS && cosmeticsPage != null
                && cosmeticsPage.charTyped(event)) return true;
        return super.charTyped(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount,
                                 double verticalAmount) {
        if (tab == Tab.SOCIALS && socialsPage != null
                && socialsPage.mouseScrolled(mouseX, mouseY, horizontalAmount,
                verticalAmount)) return true;
        if (tab == Tab.COSMETICS && cosmeticsPage != null
                && cosmeticsPage.mouseScrolled(mouseX, mouseY, horizontalAmount,
                verticalAmount)) return true;
        if (closingAt == 0 && inspectorOpen && inspector.isMouseOver(mouseX, mouseY)) {
            if (inspectorSettingsOpen && selected != null) {
                int visibleHeight = Math.max(0, inspector.getHeight() - 78);
                inspectorSettingsScroll = Math.max(0, Math.min(
                        inspectorSettingsScroll + (verticalAmount < 0 ? 50 : -50),
                        Math.max(0, selected.settings.size() * 25 - visibleHeight)));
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
        if (closingAt == 0 && tab == Tab.FRAMEGEN
                && mouseX >= gridX && mouseX <= gridX + gridWidth
                && mouseY >= gridY + 58 && mouseY < footerY - 5) {
            frameGenScrollOffset = Math.max(0,
                    frameGenScrollOffset + (verticalAmount < 0 ? 32 : -32));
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
        if (closingAt != 0) return true;
        if (tab == Tab.SOCIALS && socialsPage != null
                && socialsPage.mouseClicked(event, doubleClick)) return true;
        if (tab == Tab.COSMETICS && cosmeticsPage != null
                && cosmeticsPage.mouseClicked(event, doubleClick)) return true;
        if (capturingKey) {
            TidalModule target = bindingTarget != null ? bindingTarget : selected;
            if (target != null && bindingSetting != null) {
                updateModuleSetting(target, bindingSetting, -(event.button() + 1));
                bindingSetting = null;
            } else if (target != null) {
                TidalKeybinds.setKeyCode(target, -(event.button() + 1));
            }
            capturingKey = false;
            bindingTarget = null;
            refreshContent();
            return true;
        }
        if (inspectorOpen) {
            for (int i = modulePreferenceControls.size() - 1; i >= 0; i--) {
                AbstractWidget control = modulePreferenceControls.get(i);
                if (TidalWidgetCompat.isVisible(control)
                        && control.isMouseOver(event.x(), event.y())) {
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
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (tab == Tab.SOCIALS && socialsPage != null
                && socialsPage.mouseDragged(event, deltaX, deltaY)) return true;
        if (tab == Tab.COSMETICS && cosmeticsPage != null
                && cosmeticsPage.mouseDragged(event, deltaX, deltaY)) return true;
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (tab == Tab.SOCIALS && socialsPage != null
                && socialsPage.mouseReleased(event)) return true;
        if (tab == Tab.COSMETICS && cosmeticsPage != null
                && cosmeticsPage.mouseReleased(event)) return true;
        return super.mouseReleased(event);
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
                if (TidalWidgetCompat.isVisible(control)
                        && control.isMouseOver(mouseX, mouseY)) return false;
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
            graphics.nextStratum();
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
            int dimColor = TidalUi.withAlpha(0xFF000000, Math.round(0x78 * progress));
            int ix = Math.max(menuX, Math.min(menuX + menuWidth, renderX));
            int iy = Math.max(menuY, Math.min(menuY + menuHeight, getY()));
            int ir = Math.max(ix, Math.min(menuX + menuWidth, renderX + getWidth()));
            int ib = Math.max(iy, Math.min(menuY + menuHeight, getY() + getHeight()));
            // Dim around the inspector without muddying its luminous glass surface.
            if (iy > menuY) graphics.fill(menuX, menuY, menuX + menuWidth, iy, dimColor);
            if (ib < menuY + menuHeight) {
                graphics.fill(menuX, ib, menuX + menuWidth, menuY + menuHeight, dimColor);
            }
            if (ix > menuX) graphics.fill(menuX, iy, ix, ib, dimColor);
            if (ir < menuX + menuWidth) graphics.fill(ir, iy, menuX + menuWidth, ib, dimColor);
            TidalUi.drawAsset(graphics, "tidal/ui/polyglass_module_card",
                    renderX, getY(), getWidth(), getHeight());
            if (isFocused()) {
                TidalUi.drawAsset(graphics, "borders/focus-ring-r12", renderX - 2,
                        getY() - 2, getWidth() + 4, getHeight() + 4);
            }
            if (module != null) {
                TidalUiValidator.recordClip(renderX + 2, getY() + 2,
                        renderX + getWidth() - 2, getBottom() - 2);
                graphics.enableScissor(renderX + 2, getY() + 2,
                        renderX + getWidth() - 2, getBottom() - 2);
                drawDetails(graphics, renderX, mouseX, mouseY);
                graphics.disableScissor();
            }
        }

        private void drawDetails(GuiGraphicsExtractor graphics, int renderX,
                                 int mouseX, int mouseY) {
            int x = renderX + INSPECTOR_INSET;
            int y = getY() + 9;
            String title = TidalUi.fitText(font, module.name,
                    getWidth() - INSPECTOR_INSET * 2 - 112);
            TidalUi.strongLabel(graphics, font, title, x, y, TidalUi.PRIMARY);
            int closeX = renderX + getWidth() - 30;
            int closeY = getY() + 4;
            int settingsX = closeX - 26;
            int favoriteX = settingsX - 26;
            if (!module.settings.isEmpty()) {
                drawInspectorAction(graphics, settingsX, closeY,
                        inspectorSettingsOpen ? "back" : "settings",
                        inspectorSettingsOpen, mouseX, mouseY);
            }
            drawInspectorAction(graphics, favoriteX, closeY,
                    module.favorite ? "success" : "select", module.favorite,
                    mouseX, mouseY);
            boolean closeHovered = mouseX >= closeX && mouseX < closeX + 24
                    && mouseY >= closeY && mouseY < closeY + 24;
            TidalUi.drawAsset(graphics, closeHovered ? "buttons/button-secondary-hover"
                            : "buttons/button-secondary-normal",
                    closeX, closeY, 24, 24);
            TidalUi.drawIcon(graphics, "close", closeX + 4, closeY + 4,
                    closeHovered ? TidalUi.PRIMARY : TidalUi.SECONDARY);
            if (inspectorSettingsOpen) {
                drawSettings(graphics, x, mouseX, mouseY);
                return;
            }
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
                case PLANNED -> "";
            };
            int statusColor = module.status == TidalModule.Status.IMPLEMENTED
                    ? TidalUi.PRIMARY : module.status == TidalModule.Status.PARTIAL
                    ? TidalUi.SECONDARY : TidalUi.MUTED;
            String statusIcon = module.status == TidalModule.Status.IMPLEMENTED
                    ? module.enabled ? "success" : null
                    : module.status == TidalModule.Status.PARTIAL ? "warning" : null;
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
        }

        private void drawSettings(GuiGraphicsExtractor graphics, int x, int mouseX, int mouseY) {
            TidalUi.label(graphics, font, "Configure " + module.name, x, getY() + 28,
                    TidalUi.SECONDARY);
            if (module.serverRestricted) {
                TidalUi.label(graphics, font, TidalConfig.serverSafeMode
                        ? "Restricted · Server Safe Mode applies"
                        : "Server-restricted feature", x, getY() + 39, TidalUi.WARNING);
            }
            int rowsTop = getY() + 52;
            int rowsBottom = getBottom() - 34;
            for (int i = 0; i < module.settings.size(); i++) {
                TidalSetting setting = module.settings.get(i);
                int rowY = rowsTop + i * 25 - inspectorSettingsScroll;
                if (rowY < rowsTop - 25 || rowY + 22 > rowsBottom) continue;
                boolean hovered = mouseX >= x && mouseX < getRight() - INSPECTOR_INSET
                        && mouseY >= rowY && mouseY < rowY + 22;
                TidalUi.drawAsset(graphics, hovered ? "buttons/button-secondary-hover"
                                : "buttons/button-secondary-normal",
                        x, rowY, getWidth() - INSPECTOR_INSET * 2, 22);
                String label = TidalUi.fitText(font, setting.label,
                        getWidth() / 2 - INSPECTOR_INSET - 12);
                TidalUi.label(graphics, font, label, x + 7, rowY + 7, TidalUi.SECONDARY);
                String value = capturingKey && bindingSetting == setting
                        ? "Press key · Esc clears" : setting.displayValue();
                TidalUi.label(graphics, font,
                        TidalUi.fitText(font, value, getWidth() / 2 - INSPECTOR_INSET - 12),
                        x + getWidth() / 2, rowY + 7,
                        capturingKey && bindingSetting == setting
                                ? TidalUi.ACCENT : TidalUi.PRIMARY);
            }
            int resetY = getBottom() - 28;
            boolean resetHovered = mouseX >= x && mouseX < getRight() - INSPECTOR_INSET
                    && mouseY >= resetY && mouseY < resetY + 22;
            TidalUi.drawAsset(graphics, resetHovered ? "buttons/button-secondary-hover"
                            : "buttons/button-secondary-normal",
                    x, resetY, getWidth() - INSPECTOR_INSET * 2, 22);
            TidalUi.centeredLabel(graphics, font, "Reset module settings",
                    x + (getWidth() - INSPECTOR_INSET * 2) / 2, resetY + 6,
                    TidalUi.SECONDARY);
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
            if (!module.settings.isEmpty() && event.y() >= getY() + 4
                    && event.y() < getY() + 26
                    && event.x() >= getRight() - 56 && event.x() < getRight() - 34) {
                inspectorSettingsOpen = !inspectorSettingsOpen;
                inspectorSettingsScroll = 0;
                capturingKey = false;
                bindingSetting = null;
                updateInspectorLayout();
                return;
            }
            if (inspectorSettingsOpen) {
                int resetY = getBottom() - 28;
                if (event.y() >= resetY && event.y() < resetY + 22
                        && event.x() >= getX() + INSPECTOR_INSET
                        && event.x() < getRight() - INSPECTOR_INSET) {
                    resetModuleSettings(module);
                    return;
                }
                int rowsTop = getY() + 52;
                int rowsBottom = getBottom() - 34;
                if (event.y() >= rowsTop && event.y() < rowsBottom) {
                    int index = ((int) event.y() - rowsTop + inspectorSettingsScroll) / 25;
                    if (index >= 0 && index < module.settings.size()) {
                        TidalSetting setting = module.settings.get(index);
                        if (setting.type == TidalSetting.Type.KEYBIND) {
                            bindingSetting = setting;
                            bindingTarget = module;
                            capturingKey = true;
                        } else {
                            Object value = setting.type == TidalSetting.Type.COLOR
                                    && event.button() == 1
                                    ? setting.adjustedAlpha(-1)
                                    : setting.type == TidalSetting.Type.COLOR
                                    && event.button() == 2 ? setting.adjustedAlpha(1)
                                    : setting.adjusted(event.button() == 1 ? -1 : 1);
                            updateModuleSetting(module, setting, value);
                        }
                    }
                }
                return;
            }
            if (event.y() >= getY() + 4 && event.y() < getY() + 26
                    && event.x() >= getRight() - 82 && event.x() < getRight() - 60) {
                module.favorite = !module.favorite;
                TidalConfig.save();
                refreshContent();
                return;
            }
            if (!module.implemented) return;
            int relativeY = (int) event.y() - getY();
            if (relativeY >= getBottom() - 53 && relativeY < getBottom() - 25) {
                bindingTarget = module;
                capturingKey = true;
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
