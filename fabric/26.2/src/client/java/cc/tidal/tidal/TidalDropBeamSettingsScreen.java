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
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

final class TidalDropBeamSettingsScreen extends Screen {
    private static final String[] SCHEMES = {"RARITY", "TIDAL", "MONOCHROME", "CUSTOM"};
    private static final String[] FILTER_MODES = {"ALL", "WHITELIST", "BLACKLIST"};
    private static final String[] PRIORITIES = {"NEAREST", "RARITY"};
    private final Screen parent;
    private TidalUi.CheckOption enabled;
    private TidalUi.CheckOption skyMode;
    private TidalUi.CheckOption groundRing;
    private TidalUi.CheckOption showName;
    private TidalUi.CheckOption showCount;
    private TidalUi.ValueSlider beamHeightSlider;
    private TidalUi.ActionButton schemeButton;
    private TidalUi.ActionButton filterModeButton;
    private TidalUi.ActionButton priorityButton;
    private TidalUi.SearchField itemFilter;
    private TidalUi.SearchField[] colorFields;
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int filterLabelY;
    private int colorsLabelY;

    TidalDropBeamSettingsScreen(Screen parent) {
        super(Component.literal("Drop Beam Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        clearWidgets();
        panelWidth = Math.max(1, Math.min(500, width - 24));
        panelHeight = Math.max(1, Math.min(520, height - 16));
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        int contentX = panelX + 16;
        int contentWidth = panelWidth - 32;
        int halfWidth = Math.max(1, (contentWidth - 8) / 2);
        int rightX = contentX + halfWidth + 8;
        int y = panelY + 48;

        enabled = addRenderableWidget(new TidalUi.CheckOption(contentX, y, halfWidth, 28,
                "Enable Drop Beam", "select", beamModuleEnabled(), () -> {
            TidalModule module = TidalModules.byId("ddrop_beam");
            if (module != null) module.enabled = !module.enabled;
            enabled.setChecked(beamModuleEnabled());
            TidalConfig.save();
        }));
        skyMode = addRenderableWidget(new TidalUi.CheckOption(rightX, y, halfWidth, 28,
                "Reach world height", "settings", TidalDropBeamSettings.skyMode, () -> {
            TidalDropBeamSettings.skyMode = !TidalDropBeamSettings.skyMode;
            skyMode.setChecked(TidalDropBeamSettings.skyMode);
            beamHeightSlider.active = !TidalDropBeamSettings.skyMode;
            TidalConfig.save();
        }));
        y += 34;

        beamHeightSlider = addSlider(contentX, y, halfWidth, "Beam height",
                () -> TidalDropBeamSettings.beamHeight,
                value -> TidalDropBeamSettings.beamHeight = value, 16, 512, " blocks");
        beamHeightSlider.active = !TidalDropBeamSettings.skyMode;
        addSlider(rightX, y, halfWidth, "Beam size", () -> TidalDropBeamSettings.beamSize,
                value -> TidalDropBeamSettings.beamSize = value, 10, 120, "%");
        y += 42;
        addSlider(contentX, y, halfWidth, "Glow intensity",
                () -> TidalDropBeamSettings.glowIntensity,
                value -> TidalDropBeamSettings.glowIntensity = value, 0, 100, "%");
        addSlider(rightX, y, halfWidth, "Glow size", () -> TidalDropBeamSettings.glowSize,
                value -> TidalDropBeamSettings.glowSize = value, 100, 400, "%");
        y += 42;
        addSlider(contentX, y, halfWidth, "Fade start", () -> TidalDropBeamSettings.fadeStart,
                value -> TidalDropBeamSettings.fadeStart = value, 0, 95, "%");
        addSlider(rightX, y, halfWidth, "Maximum distance",
                () -> TidalDropBeamSettings.maxDistance,
                value -> TidalDropBeamSettings.maxDistance = value, 16, 256, " blocks");
        y += 42;
        addSlider(contentX, y, halfWidth, "Maximum beams", () -> TidalDropBeamSettings.maxBeams,
                value -> TidalDropBeamSettings.maxBeams = value, 8, 32, "");
        addSlider(rightX, y, halfWidth, "Label distance",
                () -> TidalDropBeamSettings.maxLabelDistance,
                value -> TidalDropBeamSettings.maxLabelDistance = value, 8, 96, " blocks");
        y += 42;

        groundRing = addRenderableWidget(new TidalUi.CheckOption(contentX, y, halfWidth, 28,
                "Ground ring", "select", TidalDropBeamSettings.groundRing, () -> {
            TidalDropBeamSettings.groundRing = !TidalDropBeamSettings.groundRing;
            groundRing.setChecked(TidalDropBeamSettings.groundRing);
            TidalConfig.save();
        }));
        showName = addRenderableWidget(new TidalUi.CheckOption(rightX, y, halfWidth, 28,
                "Show item name", "select", TidalDropBeamSettings.showName, () -> {
            TidalDropBeamSettings.showName = !TidalDropBeamSettings.showName;
            showName.setChecked(TidalDropBeamSettings.showName);
            TidalConfig.save();
        }));
        y += 34;
        showCount = addRenderableWidget(new TidalUi.CheckOption(contentX, y, halfWidth, 28,
                "Show stack count", "select", TidalDropBeamSettings.showCount, () -> {
            TidalDropBeamSettings.showCount = !TidalDropBeamSettings.showCount;
            showCount.setChecked(TidalDropBeamSettings.showCount);
            TidalConfig.save();
        }));
        priorityButton = addRenderableWidget(new TidalUi.ActionButton(rightX, y, halfWidth, 28,
                priorityLabel(), TidalUi.ActionButton.Style.SECONDARY, this::cyclePriority));
        y += 34;
        schemeButton = addRenderableWidget(new TidalUi.ActionButton(contentX, y, halfWidth, 28,
                schemeLabel(), TidalUi.ActionButton.Style.SECONDARY, this::cycleScheme));
        filterModeButton = addRenderableWidget(new TidalUi.ActionButton(rightX, y, halfWidth, 28,
                filterModeLabel(), TidalUi.ActionButton.Style.SECONDARY, this::cycleFilterMode));
        y += 34;

        filterLabelY = y;
        itemFilter = new TidalUi.SearchField(font, contentX, y + 14, contentWidth, 28,
                Component.literal("Item filter"));
        itemFilter.setHint(Component.literal("minecraft:diamond, minecraft:netherite_ingot"));
        itemFilter.setMaxLength(2048);
        itemFilter.setValue(TidalDropBeamSettings.itemFilter);
        itemFilter.setResponder(value -> {
            TidalDropBeamSettings.itemFilter = value;
            TidalConfig.save();
        });
        addRenderableWidget(itemFilter);
        y += 48;

        colorsLabelY = y;
        colorFields = new TidalUi.SearchField[4];
        int colorWidth = Math.max(1, (contentWidth - 18) / 4);
        String[] colorNames = {"Common", "Uncommon", "Rare", "Epic"};
        int[] colors = currentColors();
        for (int i = 0; i < colorFields.length; i++) {
            int colorIndex = i;
            TidalUi.SearchField field = new TidalUi.SearchField(font,
                    contentX + i * (colorWidth + 6), y + 14, colorWidth, 28,
                    Component.literal(colorNames[i]));
            field.setHint(Component.literal("hex"));
            field.setMaxLength(7);
            field.setValue(String.format(Locale.ROOT, "%06X", colors[i]));
            field.setResponder(value -> updateColor(colorIndex, value));
            colorFields[i] = addRenderableWidget(field);
        }

        addRenderableWidget(new TidalUi.ActionButton(panelX + 16, panelY + panelHeight - 36,
                contentWidth, 26, "Done", TidalUi.ActionButton.Style.SECONDARY,
                () -> Minecraft.getInstance().gui.setScreen(parent)));
        setInitialFocus(enabled);
    }

    private TidalUi.ValueSlider addSlider(int x, int y, int width, String label,
                                          java.util.function.IntSupplier value,
                                          java.util.function.IntConsumer onChange,
                                          int minimum, int maximum, String suffix) {
        TidalUi.ValueSlider slider = addRenderableWidget(new TidalUi.ValueSlider(
                x, y, width, 38, label, value, updated -> {
            onChange.accept(updated);
            TidalConfig.save();
        }, minimum, maximum));
        slider.setValueSuffix(suffix);
        return slider;
    }

    private void updateColor(int index, String value) {
        String hex = value.startsWith("#") ? value.substring(1) : value;
        if (index < 0 || index >= colorFields.length) return;
        if (hex.length() != 6) {
            colorFields[index].setError(true);
            return;
        }
        try {
            int color = Integer.parseInt(hex, 16);
            switch (index) {
                case 0 -> TidalDropBeamSettings.commonColor = color;
                case 1 -> TidalDropBeamSettings.uncommonColor = color;
                case 2 -> TidalDropBeamSettings.rareColor = color;
                case 3 -> TidalDropBeamSettings.epicColor = color;
                default -> {
                    return;
                }
            }
            colorFields[index].setError(false);
            TidalConfig.save();
        } catch (NumberFormatException ignored) {
            colorFields[index].setError(true);
        }
    }

    private int[] currentColors() {
        return new int[] {TidalDropBeamSettings.commonColor, TidalDropBeamSettings.uncommonColor,
                TidalDropBeamSettings.rareColor, TidalDropBeamSettings.epicColor};
    }

    private boolean beamModuleEnabled() {
        TidalModule module = TidalModules.byId("ddrop_beam");
        return module != null && module.enabled;
    }

    private String schemeLabel() {
        return "Color scheme: " + TidalUi.displayWords(TidalDropBeamSettings.colorScheme);
    }

    private String filterModeLabel() {
        return "Filter: " + TidalUi.displayWords(TidalDropBeamSettings.filterMode);
    }

    private String priorityLabel() {
        return "Priority: " + TidalUi.displayWords(TidalDropBeamSettings.priorityMode);
    }

    private void cycleScheme() {
        TidalDropBeamSettings.colorScheme = nextChoice(
                TidalDropBeamSettings.colorScheme, SCHEMES);
        schemeButton.setMessage(Component.literal(schemeLabel()));
        TidalConfig.save();
    }

    private void cycleFilterMode() {
        TidalDropBeamSettings.filterMode = nextChoice(
                TidalDropBeamSettings.filterMode, FILTER_MODES);
        filterModeButton.setMessage(Component.literal(filterModeLabel()));
        TidalConfig.save();
    }

    private void cyclePriority() {
        TidalDropBeamSettings.priorityMode = nextChoice(
                TidalDropBeamSettings.priorityMode, PRIORITIES);
        priorityButton.setMessage(Component.literal(priorityLabel()));
        TidalConfig.save();
    }

    private static String nextChoice(String current, String[] choices) {
        for (int i = 0; i < choices.length; i++) {
            if (choices[i].equals(current)) return choices[(i + 1) % choices.length];
        }
        return choices[0];
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        extractPanorama(graphics, delta);
        TidalUi.drawBackdropDim(graphics, width, height);
        TidalUi.panel(graphics, panelX, panelY, panelWidth, panelHeight,
                TidalTheme.SURFACE, TidalTheme.Radius.WINDOW);
        TidalUi.label(graphics, font, "DROP BEAM",
                panelX + 16, panelY + 14, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, "Minecraft rarity tiers: common, uncommon, rare, epic",
                panelX + 16, panelY + 30, TidalUi.SECONDARY);
        TidalUi.label(graphics, font, "Item IDs (comma-separated)",
                panelX + 16, filterLabelY, TidalUi.SECONDARY);
        TidalUi.label(graphics, font, "Rarity colors (six-digit hex)",
                panelX + 16, colorsLabelY, TidalUi.SECONDARY);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(parent);
    }
}
