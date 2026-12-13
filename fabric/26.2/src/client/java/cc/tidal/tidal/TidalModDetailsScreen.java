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

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

final class TidalModDetailsScreen extends Screen {
    private final Screen parent;
    private final TidalModManager.ModEntry entry;
    private final ModMetadata metadata;
    private final List<String> details;
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private final String homepage;
    private final String issues;

    TidalModDetailsScreen(Screen parent, TidalModManager.ModEntry entry) {
        super(Component.literal(entry.name));
        this.parent = parent;
        this.entry = entry;
        metadata = entry.container.getMetadata();
        homepage = webLink("homepage").orElseGet(() -> webLink("sources").orElse(null));
        issues = webLink("issues").orElse(null);
        details = buildDetails();
    }

    private java.util.Optional<String> webLink(String key) {
        return metadata.getContact().get(key).filter(value -> {
            try {
                URI uri = URI.create(value);
                return "https".equalsIgnoreCase(uri.getScheme())
                        || "http".equalsIgnoreCase(uri.getScheme());
            } catch (IllegalArgumentException ignored) {
                return false;
            }
        });
    }

    private List<String> buildDetails() {
        List<String> result = new ArrayList<>();
        result.add("Mod ID: " + metadata.getId());
        result.add("Version: " + metadata.getVersion().getFriendlyString());
        result.add("Authors: " + metadata.getAuthors().stream()
                .map(person -> person.getName()).collect(Collectors.joining(", ")));
        result.add("License: " + String.join(", ", metadata.getLicense()));
        result.add("Environment: " + metadata.getEnvironment());
        result.add("Dependencies: " + metadata.getDepends().stream()
                .map(ModDependency::getModId).collect(Collectors.joining(", ")));
        String dependents = FabricLoader.getInstance().getAllMods().stream()
                .filter(container -> container.getMetadata().getDepends().stream()
                        .anyMatch(dependency -> dependency.getModId().equals(entry.id)))
                .map(container -> container.getMetadata().getName())
                .collect(Collectors.joining(", "));
        result.add("Required by: " + dependents);
        result.add("Runtime status: " + entry.status());
        return result;
    }

    @Override
    protected void init() {
        clearWidgets();
        panelWidth = Math.min(TidalUi.windowWidth(width), Math.max(1, width - 48));
        panelHeight = Math.min(TidalUi.windowHeight(height), Math.max(1, height - 48));
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        int x = panelX + 24;
        int gap = 8;
        int buttonWidth = Math.max(1, (panelWidth - 48 - gap * 2) / 3);
        int y = panelY + panelHeight - 78;
        addRenderableWidget(new TidalUi.ActionButton(x, y, buttonWidth, 30,
                "Copy ID", TidalUi.ActionButton.Style.SECONDARY,
                () -> copy(metadata.getId())));
        addRenderableWidget(new TidalUi.ActionButton(x + buttonWidth + gap, y,
                buttonWidth, 30, "Copy version", TidalUi.ActionButton.Style.SECONDARY,
                () -> copy(metadata.getVersion().getFriendlyString())));
        addRenderableWidget(new TidalUi.ActionButton(x + (buttonWidth + gap) * 2, y,
                buttonWidth, 30, "Copy info", TidalUi.ActionButton.Style.SECONDARY,
                () -> copy(exportInfo())));

        y += 38;
        int actionCount = 2 + (entry.canOpenSettings() ? 1 : 0)
                + (homepage != null ? 1 : 0);
        int actionWidth = Math.max(1, (panelWidth - 48 - gap * (actionCount - 1)) / actionCount);
        int actionIndex = 0;
        addRenderableWidget(new TidalUi.ActionButton(x + actionIndex++ * (actionWidth + gap), y,
                actionWidth, 30,
                entry.favorite ? "Remove favorite" : "Add favorite",
                TidalUi.ActionButton.Style.SECONDARY, () -> {
            TidalModManager.setFavorite(entry, !entry.favorite);
            Minecraft.getInstance().gui.setScreen(parent);
        }));
        if (entry.canOpenSettings()) {
            addRenderableWidget(new TidalUi.ActionButton(
                    x + actionIndex++ * (actionWidth + gap), y, actionWidth, 30,
                    "Configure", TidalUi.ActionButton.Style.PRIMARY,
                    () -> TidalModManager.openSettings(entry, this)));
        }
        if (homepage != null) {
            addRenderableWidget(new TidalUi.ActionButton(
                    x + actionIndex++ * (actionWidth + gap), y, actionWidth, 30,
                    "Project page", TidalUi.ActionButton.Style.SECONDARY,
                    () -> Util.getPlatform().openUri(URI.create(homepage))));
        }
        addRenderableWidget(new TidalUi.ActionButton(x + actionIndex * (actionWidth + gap), y,
                actionWidth, 30,
                "Open mods folder", TidalUi.ActionButton.Style.SECONDARY,
                () -> Util.getPlatform().openFile(
                        FabricLoader.getInstance().getGameDir().resolve("mods").toFile())));
        addRenderableWidget(new TidalUi.ActionButton(panelX + panelWidth - 48, panelY + 12,
                36, 36, "×", TidalUi.ActionButton.Style.ICON,
                () -> Minecraft.getInstance().gui.setScreen(parent)));
    }

    private void copy(String value) {
        Minecraft.getInstance().keyboardHandler.setClipboard(value);
    }

    private String exportInfo() {
        return details.stream().collect(Collectors.joining("\n", entry.name + "\n", ""));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        TidalUi.drawBackdropDim(graphics, width, height);
        TidalUi.windowShell(graphics, font, panelX, panelY, panelWidth, panelHeight,
                entry.name, entry.version + " · " + entry.status());
        TidalUi.label(graphics, font, TidalUi.fitText(font, entry.description,
                panelWidth - 48), panelX + 24, panelY + 64, TidalUi.SECONDARY);
        int contentX = panelX + 24;
        int contentY = panelY + 96;
        int gap = 16;
        int sectionWidth = (panelWidth - 48 - gap) / 2;
        int sectionHeight = panelHeight - 194;
        TidalUi.cleanCard(graphics, contentX, contentY, sectionWidth, sectionHeight);
        TidalUi.cleanCard(graphics, contentX + sectionWidth + gap, contentY,
                sectionWidth, sectionHeight);
        TidalUi.strongLabel(graphics, font, "IDENTITY", contentX + 16,
                contentY + 14, TidalUi.PRIMARY);
        TidalUi.strongLabel(graphics, font, "COMPATIBILITY", contentX + sectionWidth + gap + 16,
                contentY + 14, TidalUi.PRIMARY);
        int leftY = contentY + 40;
        leftY += TidalUi.wrappedLabel(graphics, font, "ID  " + metadata.getId(),
                contentX + 16, leftY, sectionWidth - 32, TidalUi.SECONDARY) * font.lineHeight + 10;
        leftY += TidalUi.wrappedLabel(graphics, font, "Version  "
                        + metadata.getVersion().getFriendlyString(), contentX + 16, leftY,
                sectionWidth - 32, TidalUi.SECONDARY) * font.lineHeight + 10;
        leftY += TidalUi.wrappedLabel(graphics, font, "Authors  "
                        + metadata.getAuthors().stream().map(person -> person.getName())
                        .collect(Collectors.joining(", ")), contentX + 16, leftY,
                sectionWidth - 32, TidalUi.SECONDARY) * font.lineHeight + 10;
        TidalUi.wrappedLabel(graphics, font, "License  "
                        + String.join(", ", metadata.getLicense()), contentX + 16, leftY,
                sectionWidth - 32, TidalUi.SECONDARY);

        int rightX = contentX + sectionWidth + gap + 16;
        int rightY = contentY + 40;
        rightY += TidalUi.wrappedLabel(graphics, font, "Environment  "
                        + metadata.getEnvironment(), rightX, rightY,
                sectionWidth - 32, TidalUi.SECONDARY) * font.lineHeight + 10;
        rightY += TidalUi.wrappedLabel(graphics, font, "Runtime status  "
                        + entry.status(), rightX, rightY,
                sectionWidth - 32, TidalUi.SECONDARY) * font.lineHeight + 10;
        rightY += TidalUi.wrappedLabel(graphics, font, "Dependencies  "
                        + metadata.getDepends().stream().map(ModDependency::getModId)
                        .collect(Collectors.joining(", ")), rightX, rightY,
                sectionWidth - 32, TidalUi.SECONDARY) * font.lineHeight + 10;
        String dependents = FabricLoader.getInstance().getAllMods().stream()
                .filter(container -> container.getMetadata().getDepends().stream()
                        .anyMatch(dependency -> dependency.getModId().equals(entry.id)))
                .map(container -> container.getMetadata().getName())
                .collect(Collectors.joining(", "));
        TidalUi.wrappedLabel(graphics, font, "Required by  " + dependents,
                rightX, rightY, sectionWidth - 32, TidalUi.SECONDARY);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
