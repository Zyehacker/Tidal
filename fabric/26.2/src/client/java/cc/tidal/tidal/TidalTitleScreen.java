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
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.SharedConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.lwjgl.glfw.GLFW;

import net.fabricmc.loader.api.FabricLoader;

import java.util.Set;

final class TidalTitleScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Title Screen");
    private static final Identifier BRAND_LOGO = Identifier.fromNamespaceAndPath(
            "tidal", "textures/gui/liquid-glass/tidal/brand/logo.png");
    private static final long FADE_DURATION_NANOS =
            TidalTheme.Motion.PANEL_OPEN_DURATION_MILLIS * 1_000_000L;
    private static final long EXIT_DURATION_NANOS = 180_000_000L;

    private static boolean capturingVanillaActions;
    private long openedAt;
    private long navigationStartedAt;
    private Runnable pendingNavigation;
    private TitleButton profileButton;
    private TitleButton quitButton;
    private TitleButton featuresButton;
    private TitleButton cosmeticsButton;
    private TitleButton optionsButton;
    private TitleButton languageButton;
    private TitleButton singleplayerButton;
    private TitleButton multiplayerButton;

    TidalTitleScreen() {
        super(Component.literal("Tidal"));
    }

    @Override
    protected void init() {
        openedAt = System.nanoTime();
        TitleScreen vanilla = new TitleScreen();
        capturingVanillaActions = true;
        try {
            vanilla.init(width, height);
        } finally {
            capturingVanillaActions = false;
        }

        Button singleplayer = findButton(vanilla, "menu.singleplayer", "menu.playdemo");
        Button multiplayer = findButton(vanilla, "menu.multiplayer", "menu.online");
        Button options = findButton(vanilla, "menu.options");
        Button language = findButton(vanilla, "options.language");
        Button quit = findButton(vanilla, "menu.quit");

        if (singleplayer == null || multiplayer == null || options == null
                || language == null || quit == null) {
            LOGGER.error("Unable to capture all required vanilla title-screen actions "
                    + "(singleplayer={}, multiplayer={}, options={}, language={}, quit={})",
                    singleplayer != null, multiplayer != null, options != null,
                    language != null, quit != null);
        }

        Layout layout = calculateLayout();
        profileButton = addRenderableWidget(new TitleButton(layout.edge, layout.edge,
                layout.iconButtonSize, layout.iconButtonSize, "Profile", "icon_profile",
                TidalUi.ActionButton.Style.ICON,
                () -> navigate(() -> Minecraft.getInstance().gui
                        .setScreen(new TidalProfileScreen(this)))));
        profileButton.setTidalTooltip("Profile");
        quitButton = addRenderableWidget(new TitleButton(
                width - layout.edge - layout.iconButtonSize, layout.edge,
                layout.iconButtonSize, layout.iconButtonSize, "Quit game", "icon_close",
                TidalUi.ActionButton.Style.ICON,
                () -> navigate(() -> pressVanilla(quit, "quit"))));
        quitButton.setTidalTooltip("Quit game");

        singleplayerButton = addRenderableWidget(new TitleButton(layout.primaryX,
                layout.primaryY, layout.primaryWidth, layout.primaryHeight, "SINGLEPLAYER", null,
                TidalUi.ActionButton.Style.PRIMARY,
                () -> navigate(() -> pressVanilla(singleplayer, "singleplayer"))));
        singleplayerButton.active = singleplayer != null && singleplayer.isActive();
        singleplayerButton.visible = singleplayerButton.active;
        multiplayerButton = addRenderableWidget(new TitleButton(layout.primaryX,
                layout.secondaryY, layout.primaryWidth, layout.primaryHeight, "MULTIPLAYER", null,
                TidalUi.ActionButton.Style.PRIMARY,
                () -> navigate(() -> pressVanilla(multiplayer, "multiplayer"))));
        multiplayerButton.active = multiplayer != null && multiplayer.isActive();
        multiplayerButton.visible = multiplayerButton.active;

        featuresButton = addRenderableWidget(new TitleButton(layout.navStart, layout.bottomY,
                layout.navWidth, layout.iconButtonSize, "Features", "icon_features",
                TidalUi.ActionButton.Style.ICON,
                () -> navigate(() -> Minecraft.getInstance().gui
                        .setScreen(new TidalScreen(this)))));
        cosmeticsButton = addRenderableWidget(new TitleButton(
                layout.navStart + layout.navStep, layout.bottomY, layout.navWidth,
                layout.iconButtonSize, "Cosmetics", "icon_cosmetics",
                TidalUi.ActionButton.Style.ICON,
                () -> navigate(() -> Minecraft.getInstance().gui
                        .setScreen(TidalScreen.cosmeticsScreen(this)))));
        optionsButton = addRenderableWidget(new TitleButton(
                layout.navStart + layout.navStep * 2, layout.bottomY, layout.navWidth,
                layout.iconButtonSize, "Options", "icon_options",
                TidalUi.ActionButton.Style.ICON,
                () -> navigate(() -> pressVanilla(options, "options"))));
        languageButton = addRenderableWidget(new TitleButton(
                layout.navStart + layout.navStep * 3, layout.bottomY, layout.navWidth,
                layout.iconButtonSize, "Language", "icon_language",
                TidalUi.ActionButton.Style.ICON,
                () -> navigate(() -> pressVanilla(language, "language"))));
        featuresButton.visible = layout.showNav;
        cosmeticsButton.visible = layout.showNav;
        optionsButton.visible = layout.showNav;
        languageButton.visible = layout.showNav;
        featuresButton.setPosition(layout.navStart, layout.bottomY);
        cosmeticsButton.setPosition(layout.navStart + layout.navStep, layout.bottomY);
        optionsButton.setPosition(layout.navStart + layout.navStep * 2, layout.bottomY);
        languageButton.setPosition(layout.navStart + layout.navStep * 3, layout.bottomY);
        featuresButton.setTidalTooltip("Features");
        cosmeticsButton.setTidalTooltip("Cosmetics");
        optionsButton.setTidalTooltip("Options");
        languageButton.setTidalTooltip("Language");
        setInitialFocus(singleplayerButton);
    }

    static boolean isCapturingVanillaActions() {
        return capturingVanillaActions;
    }

    private static Button findButton(TitleScreen screen, String... translationKeys) {
        Set<String> keys = Set.of(translationKeys);
        for (var child : screen.children()) {
            if (child instanceof Button button
                    && button.getMessage().getContents() instanceof TranslatableContents text
                    && keys.contains(text.getKey())) {
                return button;
            }
        }
        return null;
    }

    private static void pressVanilla(Button button, String action) {
        if (button == null) {
            LOGGER.error("Vanilla title-screen action '{}' is unavailable", action);
            return;
        }
        if (!button.isActive()) return;
        button.onPress(new KeyEvent(GLFW.GLFW_KEY_ENTER, 0, 0));
    }

    private void navigate(Runnable action) {
        if (pendingNavigation != null) return;
        if (!TidalConfig.uiAnimations || TidalUiTestRunner.isActive()) {
            action.run();
            return;
        }
        pendingNavigation = action;
        navigationStartedAt = System.nanoTime();
        for (var child : children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget) {
                widget.active = false;
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (pendingNavigation == null
                || System.nanoTime() - navigationStartedAt < EXIT_DURATION_NANOS) return;
        Runnable action = pendingNavigation;
        pendingNavigation = null;
        action.run();
    }

    @Override
    public void removed() {
        pendingNavigation = null;
        super.removed();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        float enter = TidalConfig.uiAnimations && !TidalUiTestRunner.isActive()
                ? Math.min(1.0f,
                (System.nanoTime() - openedAt) / (float) FADE_DURATION_NANOS)
                : 1.0f;
        float exit = pendingNavigation == null || !TidalConfig.uiAnimations
                || TidalUiTestRunner.isActive() ? 0.0f
                : Math.min(1.0f, (System.nanoTime() - navigationStartedAt)
                        / (float) EXIT_DURATION_NANOS);
        float fade = enter * (1.0f - TidalMotion.easeStandard(exit));
        TidalUi.setFrameAlpha(fade);
        if (!GlassRenderer.nativeMaterialsAvailable()) {
            TidalUi.drawMainWallpaperFallback(graphics, width, height);
        }
        Layout layout = calculateLayout();
        int centerX = layout.cardX + layout.cardWidth / 2;
        profileButton.setPosition(layout.edge, layout.edge);
        quitButton.setPosition(width - layout.edge - layout.iconButtonSize, layout.edge);
        singleplayerButton.setPosition(layout.primaryX, layout.primaryY);
        multiplayerButton.setPosition(layout.primaryX, layout.secondaryY);
        featuresButton.setPosition(layout.navStart, layout.bottomY);
        cosmeticsButton.setPosition(layout.navStart + layout.navStep, layout.bottomY);
        optionsButton.setPosition(layout.navStart + layout.navStep * 2, layout.bottomY);
        languageButton.setPosition(layout.navStart + layout.navStep * 3, layout.bottomY);
        featuresButton.visible = layout.showNav;
        cosmeticsButton.visible = layout.showNav;
        optionsButton.visible = layout.showNav;
        languageButton.visible = layout.showNav;
        TidalUi.drawAsset(graphics, "components/menu_card", layout.cardX, layout.cardY,
                layout.cardWidth, layout.cardHeight,
                TidalUi.withAlpha(0xFFFFFFFF, Math.round(fade * 255)));
        graphics.blit(RenderPipelines.GUI_TEXTURED, BRAND_LOGO,
                centerX - layout.logoSize / 2, layout.logoY, 0, 0,
                layout.logoSize, layout.logoSize, 1920, 1920, 1920, 1920,
                TidalUi.withAlpha(0xFFFFFFFF, Math.round(fade * 255)));
        int titleWidth = TidalTextRenderer.width("TIDAL", TidalTheme.TypeScale.TITLE);
        TidalUi.titleLabel(graphics, Minecraft.getInstance().font, "TIDAL",
                centerX - titleWidth / 2, layout.titleY,
                TidalUi.withAlpha(0xFFFFFFFF, Math.round(fade * 255)));
        if (height >= 280) {
            TidalUi.centeredLabel(graphics, Minecraft.getInstance().font,
                    "A calmer way to play.", centerX, layout.taglineY,
                    TidalUi.withAlpha(TidalTheme.SECONDARY, Math.round(fade * 220)));
        }

        String tidalVersion = FabricLoader.getInstance().getModContainer("tidal")
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");
        if (tidalVersion.equals("1.0.0")) tidalVersion = "1.0 Stable";
        String version = width < 560
                ? "Tidal " + tidalVersion
                : "Tidal " + tidalVersion + " \u00b7 Minecraft "
                        + SharedConstants.getCurrentVersion().name();
        String copyright = "Copyright Mojang AB. Do not distribute!";
        int copyrightWidth = TidalUi.textWidth(Minecraft.getInstance().font, copyright);
        int copyrightX = Math.max(layout.edge, width - layout.edge - copyrightWidth);
        int versionMax = Math.max(0, copyrightX - layout.edge - 10);
        drawFitText(graphics, Minecraft.getInstance().font, version,
                layout.edge, layout.copyrightY, versionMax,
                TidalUi.withAlpha(0xFFA8B0BD, Math.round(fade * 180)), false);
        drawFitText(graphics, Minecraft.getInstance().font, copyright, copyrightX,
                layout.copyrightY, width - layout.edge - copyrightX,
                TidalUi.withAlpha(0xFFA8B0BD, Math.round(fade * 180)), false);

        try {
            super.extractRenderState(graphics, mouseX, mouseY, delta);
            if (layout.showNav && height >= 420) {
                drawNavLabels(graphics, layout, fade);
            }
            if (layout.cardX + layout.cardWidth + 18 <= width - 318) {
                TidalNowPlayingHud.renderTitleCard(graphics, Minecraft.getInstance(),
                        width, height);
            }
            TidalLyricsHud.renderTitleOverlay(graphics, Minecraft.getInstance());
            if (fade >= 1.0f) drawTidalTooltips(graphics, mouseX, mouseY);
        } finally {
            TidalUi.setFrameAlpha(1.0f);
        }
    }

    private void drawTidalTooltips(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        for (var child : children()) {
            if (child instanceof TitleButton button && button.isMouseOver(mouseX, mouseY)
                    && button.tidalTooltip != null) {
                TidalUi.drawTooltip(graphics, Minecraft.getInstance().font,
                        button.tidalTooltip, button.getX(), button.getY(),
                        button.getWidth(), button.getHeight());
                return;
            }
        }
    }

    private void drawNavLabels(GuiGraphicsExtractor graphics, Layout layout, float alpha) {
        String[] labels = {"FEATURES", "CLOSET", "OPTIONS", "LANG"};
        int y = layout.bottomY + layout.iconButtonSize;
        for (int i = 0; i < labels.length; i++) {
            TidalUi.centeredLabel(graphics, Minecraft.getInstance().font, labels[i],
                    layout.navStart + layout.navStep * i + layout.navWidth / 2, y,
                    TidalUi.withAlpha(TidalTheme.SECONDARY, Math.round(alpha * 200)));
        }
    }

    private Layout calculateLayout() {
        Font font = Minecraft.getInstance().font;
        int lineHeight = font.lineHeight;
        int titleHeight = Math.max(lineHeight,
                Math.round(lineHeight * TidalTheme.TypeScale.TITLE));
        int edge = Math.max(12, Math.round(Math.min(width, height) * 0.03f));
        boolean ultraCompact = height < 300;
        boolean compact = height < 900;
        int iconButtonSize = ultraCompact ? 24 : compact ? 28 : 36;
        int buttonHeight = ultraCompact ? 24 : compact ? 34 : 42;
        int buttonGap = ultraCompact ? 4 : compact ? 8 : 11;
        int headingGap = ultraCompact ? 2 : compact ? 8 : 18;
        int titleGap = ultraCompact ? 3 : compact ? 4 : 6;
        int copyrightY = height - edge - lineHeight;
        int navGap = height < 360 ? 10 : 14;
        TidalModule nowPlayingModule = TidalModules.byId("now_playing");
        boolean hasNowPlaying = nowPlayingModule != null && nowPlayingModule.enabled
                && TidalNowPlayingHud.currentTrack().isVisibleAt(System.currentTimeMillis());
        boolean showNowPlaying = hasNowPlaying && width >= edge + 318 + 320;
        float cardWidthRatio = showNowPlaying ? 0.56f : 0.72f;
        int cardWidth = Math.min(620, Math.max(320, Math.round(width * cardWidthRatio)));
        cardWidth = Math.min(cardWidth, Math.max(1, width - edge * 2));
        if (showNowPlaying) {
            cardWidth = Math.min(cardWidth, Math.max(1, width - edge - 318));
        }
        int cardHeight = Math.min(390, Math.max(280, height - edge * 2 - lineHeight - 22));
        cardHeight = Math.min(cardHeight, Math.max(1, height - edge * 2 - lineHeight - 22));
        int cardX = showNowPlaying ? edge : (width - cardWidth) / 2;
        int cardY = Math.max(edge, (height - cardHeight) / 2 - 5);
        int navWidth = Math.max(1, Math.min(iconButtonSize,
                Math.max(1, cardWidth - 24 - navGap * 3) / 4));
        int navStep = navWidth + navGap;
        int navStart = cardX + (cardWidth - (navWidth * 4 + navGap * 3)) / 2;
        int logoSize = ultraCompact ? 28
                : compact ? 48 : Math.max(32, Math.min(76, cardHeight / 5));
        int logoY = cardY + (ultraCompact ? 6
                : compact ? 20 : Math.max(12, (cardHeight - 290) / 2));
        int titleY = logoY + logoSize + titleGap;
        int taglineY = titleY + titleHeight + 4;
        int primaryY = taglineY + (height >= 280 ? lineHeight + headingGap : 4);
        int buttonWidth = Math.max(1, Math.min(440,
                Math.min(cardWidth - 32, Math.max(220, cardWidth - 96))));
        int navTop = cardY + cardHeight - iconButtonSize
                - (ultraCompact ? 10 : compact ? 18 : 22);
        int navClearance = ultraCompact ? 12 : 24;
        boolean showNav = navTop >= primaryY + 2 * buttonHeight + buttonGap + navClearance
                && navTop + iconButtonSize <= copyrightY - 2;
        return new Layout(edge, iconButtonSize, logoSize, logoY, titleY, taglineY,
                cardX + (cardWidth - buttonWidth) / 2, primaryY,
                primaryY + buttonHeight + buttonGap, buttonWidth, buttonHeight,
                navStart, navStep, navWidth, navTop, copyrightY, showNav,
                cardX, cardY, cardWidth, cardHeight);
    }

    private record Layout(int edge, int iconButtonSize, int logoSize, int logoY, int titleY,
                          int taglineY,
                          int primaryX, int primaryY, int secondaryY, int primaryWidth,
                          int primaryHeight, int navStart, int navStep, int navWidth,
                          int bottomY, int copyrightY, boolean showNav, int cardX, int cardY,
                          int cardWidth, int cardHeight) {}

    private static void drawFitText(GuiGraphicsExtractor graphics, Font font, String text,
                                    int x, int y, int width, int color, boolean bold) {
        int textWidth = TidalUi.textWidth(font, text);
        if (textWidth <= width || textWidth <= 0) {
            TidalTextRenderer.draw(graphics, font, text, x, y, color, bold);
            return;
        }
        float scale = Math.max(0.1f, width / (float) textWidth);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x * (1.0f - scale), 0);
        pose.scale(scale, 1.0f);
        TidalTextRenderer.draw(graphics, font, text, x, y, color, bold);
        pose.popMatrix();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void onClose() {}

    private static final class TitleButton extends TidalUi.ActionButton {
        private String tidalTooltip;

        private TitleButton(int x, int y, int width, int height, String message,
                            String icon, TidalUi.ActionButton.Style style, Runnable action) {
            super(x, y, width, height, message, style, action,
                    icon == null ? null : "icons/ui/" + icon,
                    TidalTheme.TypeScale.SECTION);
            if (icon != null && TidalIcon.byLegacyName(icon) == null) {
                LOGGER.error("Missing Tidal title-screen icon: {}", icon);
            }
            this.tidalTooltip = icon == null ? null : message;
        }

        private void setTidalTooltip(String text) {
            this.tidalTooltip = text;
        }
    }
}
