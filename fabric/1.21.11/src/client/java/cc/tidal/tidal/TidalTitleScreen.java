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
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;

final class TidalTitleScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Title Screen");
    private static final Identifier BRAND_LOGO = Identifier.fromNamespaceAndPath(
            "tidal", "textures/gui/liquid-glass/tidal/brand/logo.png");
    private static final long FADE_DURATION_NANOS = 650_000_000L;
    private static final long EXIT_DURATION_NANOS = 180_000_000L;

    private static boolean capturingVanillaActions;
    private long openedAt;
    private long navigationStartedAt;
    private Runnable pendingNavigation;
    private TitleButton singleplayerButton;
    private TitleButton multiplayerButton;
    private TitleButton profileButton;
    private TitleButton quitButton;
    private TitleButton featuresButton;
    private TitleButton cosmeticsButton;
    private TitleButton optionsButton;
    private TitleButton languageButton;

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
        profileButton = addRenderableWidget(new TitleButton(layout.edge,
                layout.edge, layout.iconButtonSize, layout.iconButtonSize, "Profile",
                "icon_profile",
                () -> navigate(() -> Minecraft.getInstance()
                        .setScreen(new TidalProfileScreen(this)))));
        profileButton.setTooltip(Tooltip.create(Component.literal("Profile")));
        quitButton = addRenderableWidget(new TitleButton(
                width - layout.edge - layout.iconButtonSize, layout.edge,
                layout.iconButtonSize, layout.iconButtonSize, "Quit game", "icon_close",
                () -> navigate(() -> pressVanilla(quit, "quit"))));
        quitButton.setTooltip(Tooltip.create(Component.literal("Quit game")));

        singleplayerButton = addRenderableWidget(new TitleButton(layout.primaryX,
                layout.primaryY, layout.primaryWidth, layout.primaryHeight, "SINGLEPLAYER",
                null, () -> navigate(() -> pressVanilla(singleplayer, "singleplayer"))));
        singleplayerButton.active = singleplayer != null && singleplayer.isActive();
        singleplayerButton.visible = singleplayerButton.active;
        multiplayerButton = addRenderableWidget(new TitleButton(layout.primaryX,
                layout.secondaryY, layout.primaryWidth, layout.primaryHeight, "MULTIPLAYER",
                null, () -> navigate(() -> pressVanilla(multiplayer, "multiplayer"))));
        multiplayerButton.active = multiplayer != null && multiplayer.isActive();
        multiplayerButton.visible = multiplayerButton.active;

        featuresButton = addRenderableWidget(new TitleButton(
                layout.navStart, layout.bottomY, layout.navWidth, layout.iconButtonSize,
                "Features", "icon_features",
                () -> navigate(() -> Minecraft.getInstance()
                        .setScreen(new TidalScreen(this)))));
        cosmeticsButton = addRenderableWidget(new TitleButton(
                layout.navStart + layout.navStep, layout.bottomY, layout.navWidth,
                layout.iconButtonSize, "Cosmetics", "icon_cosmetics",
                () -> navigate(() -> Minecraft.getInstance()
                        .setScreen(TidalScreen.cosmeticsScreen(this)))));
        optionsButton = addRenderableWidget(new TitleButton(
                layout.navStart + layout.navStep * 2, layout.bottomY, layout.navWidth,
                layout.iconButtonSize, "Options", "icon_options",
                () -> navigate(() -> pressVanilla(options, "options"))));
        languageButton = addRenderableWidget(new TitleButton(
                layout.navStart + layout.navStep * 3, layout.bottomY, layout.navWidth,
                layout.iconButtonSize, "Language", "icon_language",
                () -> navigate(() -> pressVanilla(language, "language"))));
        featuresButton.visible = layout.showNav;
        cosmeticsButton.visible = layout.showNav;
        optionsButton.visible = layout.showNav;
        languageButton.visible = layout.showNav;
        featuresButton.setPosition(layout.navStart, layout.bottomY);
        cosmeticsButton.setPosition(layout.navStart + layout.navStep, layout.bottomY);
        optionsButton.setPosition(layout.navStart + layout.navStep * 2, layout.bottomY);
        languageButton.setPosition(layout.navStart + layout.navStep * 3, layout.bottomY);
        featuresButton.setTooltip(Tooltip.create(Component.literal("Features")));
        optionsButton.setTooltip(Tooltip.create(Component.translatable("menu.options")));
        languageButton.setTooltip(Tooltip.create(Component.translatable("options.language")));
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
        if (!TidalConfig.uiAnimations) {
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
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        float enter = TidalConfig.uiAnimations
                ? Math.min(1.0f,
                (System.nanoTime() - openedAt) / (float) FADE_DURATION_NANOS)
                : 1.0f;
        float exit = pendingNavigation == null || !TidalConfig.uiAnimations
                ? 0.0f
                : Math.min(1.0f, (System.nanoTime() - navigationStartedAt)
                        / (float) EXIT_DURATION_NANOS);
        float fade = enter * (1.0f - TidalMotion.easeStandard(exit));
        TidalUi.setFrameAlpha(fade);
        TidalUi.drawMainWallpaperFallback(graphics, width, height);

        Layout layout = calculateLayout();
        profileButton.setPosition(layout.edge, layout.edge);
        quitButton.setPosition(width - layout.edge - layout.iconButtonSize, layout.edge);
        singleplayerButton.setPosition(layout.primaryX, layout.primaryY);
        multiplayerButton.setPosition(layout.primaryX, layout.secondaryY);
        featuresButton.visible = layout.showNav;
        cosmeticsButton.visible = layout.showNav;
        optionsButton.visible = layout.showNav;
        languageButton.visible = layout.showNav;
        int centerX = layout.cardX + layout.cardWidth / 2;
        TidalUi.drawAsset(graphics, "components/menu_card", layout.cardX, layout.cardY,
                layout.cardWidth, layout.cardHeight,
                TidalUi.withAlpha(0xFFFFFFFF, Math.round(fade * 255)));
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, BRAND_LOGO,
                centerX - layout.logoSize / 2, layout.logoY, 0, 0,
                layout.logoSize, layout.logoSize, 1920, 1920, 1920, 1920,
                TidalUi.withAlpha(0xFFFFFFFF, Math.round(fade * 255)));
        drawSpacedText(graphics, Minecraft.getInstance().font, "TIDAL",
                centerX, layout.titleY,
                TidalUi.withAlpha(0xFFFFFFFF, Math.round(fade * 255)), 1.6f, true);
        if (height >= 230) {
            TidalUi.centeredLabel(graphics, Minecraft.getInstance().font,
                    "A calmer way to play.", centerX, layout.taglineY,
                    TidalUi.withAlpha(0xFFEAF4FF, Math.round(fade * 220)));
        }

        String tidalVersion = FabricLoader.getInstance().getModContainer("tidal")
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");
        if (tidalVersion.equals("1.0.0")) tidalVersion = "1.0 Stable";
        String version = "Tidal " + tidalVersion + " · Minecraft "
                + SharedConstants.getCurrentVersion().name();
        TidalTextRenderer.draw(graphics, Minecraft.getInstance().font, version,
                layout.edge, layout.copyrightY,
                TidalUi.withAlpha(0xFFA8B0BD, Math.round(fade * 180)));
        String copyright = "Copyright Mojang AB. Do not distribute!";
        int copyrightWidth = TidalUi.textWidth(Minecraft.getInstance().font, copyright);
        int copyrightX = Math.max(layout.edge, width - layout.edge - copyrightWidth);
        drawFitText(graphics, Minecraft.getInstance().font, copyright, copyrightX,
                layout.copyrightY, width - layout.edge - copyrightX,
                TidalUi.withAlpha(0xFFA8B0BD, Math.round(fade * 180)), false);

        try {
            super.render(graphics, mouseX, mouseY, delta);
            if (layout.showNav && height >= 420) drawNavLabels(graphics, layout, fade);
            if (layout.cardX + layout.cardWidth + physicalPixels(18)
                    <= width - physicalPixels(318)) {
                TidalNowPlayingHud.renderTitleCard(graphics, Minecraft.getInstance(),
                        width, height);
            }
            TidalLyricsHud.renderTitleOverlay(graphics, Minecraft.getInstance());
        } finally {
            TidalUi.setFrameAlpha(1.0f);
        }
    }

    private void drawNavLabels(GuiGraphics graphics, Layout layout, float alpha) {
        String[] labels = {"FEATURES", "CLOSET", "OPTIONS", "LANG"};
        int y = layout.bottomY + layout.iconButtonSize + physicalPixels(2);
        for (int i = 0; i < labels.length; i++) {
            TidalUi.centeredLabel(graphics, Minecraft.getInstance().font, labels[i],
                    layout.navStart + layout.navStep * i + layout.navWidth / 2, y,
                    TidalUi.withAlpha(0xFFF2F4F7, Math.round(alpha * 200)));
        }
    }

    private Layout calculateLayout() {
        Font font = Minecraft.getInstance().font;
        int edge = Math.max(physicalPixels(12), Math.round(Math.min(width, height) * 0.025f));
        boolean compact = height < 900;
        int iconButtonSize = physicalPixels(compact ? 28 : 32);
        int titleHeight = Math.max(font.lineHeight,
                Math.round(font.lineHeight * 1.6f));
        int buttonGap = physicalPixels(compact ? 8 : 11);
        int buttonHeight = physicalPixels(compact ? 34 : 42);
        int headingButtonsGap = physicalPixels(compact ? 8 : 18);
        int copyrightY = height - edge - font.lineHeight;
        TidalModule nowPlayingModule = TidalModules.byId("now_playing");
        boolean hasNowPlaying = nowPlayingModule != null && nowPlayingModule.enabled
                && TidalNowPlayingHud.currentTrack().isVisibleAt(System.currentTimeMillis());
        boolean showNowPlaying = hasNowPlaying
                && width >= edge + physicalPixels(318 + 320);
        float cardWidthRatio = showNowPlaying ? 0.56f : 0.72f;
        int cardWidth = Math.min(physicalPixels(620),
                Math.max(physicalPixels(320), Math.round(width * cardWidthRatio)));
        cardWidth = Math.min(cardWidth, Math.max(1, width - edge * 2));
        if (showNowPlaying) {
            cardWidth = Math.min(cardWidth, Math.max(1,
                    width - edge - physicalPixels(318)));
        }
        int cardHeight = Math.min(physicalPixels(390),
                Math.max(physicalPixels(280),
                        height - edge * 2 - font.lineHeight - physicalPixels(22)));
        cardHeight = Math.min(cardHeight,
                Math.max(1, height - edge * 2 - font.lineHeight - physicalPixels(22)));
        int cardX = showNowPlaying ? edge : (width - cardWidth) / 2;
        int cardY = Math.max(edge, (height - cardHeight) / 2 - physicalPixels(5));
        int logoSize = compact ? physicalPixels(48)
                : Math.max(physicalPixels(32),
                        Math.min(physicalPixels(76), cardHeight / 5));
        int logoY = cardY + (compact ? physicalPixels(20)
                : Math.max(physicalPixels(12),
                        (cardHeight - physicalPixels(290)) / 2));
        int titleGap = physicalPixels(compact ? 4 : 6);
        int titleY = logoY + logoSize + titleGap;
        int taglineY = titleY + titleHeight + physicalPixels(4);
        int primaryY = taglineY + (height >= 230
                ? font.lineHeight + headingButtonsGap : 0);
        int navGap = physicalPixels(14);
        int navWidth = Math.max(1, Math.min(iconButtonSize,
                Math.max(1, cardWidth - physicalPixels(24) - navGap * 3) / 4));
        int navStep = navWidth + navGap;
        int navStart = cardX + (cardWidth - (navWidth * 4 + navGap * 3)) / 2;
        int bottomY = cardY + cardHeight - iconButtonSize - physicalPixels(18);
        boolean showNav = bottomY >= primaryY + 2 * buttonHeight + buttonGap
                + physicalPixels(24)
                && bottomY + iconButtonSize <= copyrightY - physicalPixels(3);
        int buttonWidth = Math.max(1, Math.min(physicalPixels(440),
                Math.min(cardWidth - physicalPixels(32),
                        Math.max(physicalPixels(220),
                                cardWidth - physicalPixels(96)))));
        return new Layout(edge, iconButtonSize, logoSize, logoY, titleY, taglineY,
                cardX + (cardWidth - buttonWidth) / 2, primaryY,
                primaryY + buttonHeight + buttonGap, buttonWidth, buttonHeight,
                navStart, navStep, navWidth, bottomY, copyrightY, showNav,
                cardX, cardY, cardWidth, cardHeight);
    }

    private static int physicalPixels(int pixels) {
        var window = Minecraft.getInstance().getWindow();
        int framebufferHeight = window.getHeight();
        if (framebufferHeight <= 0) return pixels;
        return Math.max(1, Math.round(pixels * window.getGuiScaledHeight()
                / (float) framebufferHeight));
    }

    private record Layout(int edge, int iconButtonSize, int logoSize, int logoY, int titleY,
                          int taglineY,
                          int primaryX, int primaryY, int secondaryY, int primaryWidth,
                          int primaryHeight, int navStart, int navStep, int navWidth,
                          int bottomY, int copyrightY, boolean showNav, int cardX, int cardY,
                          int cardWidth, int cardHeight) {}

    private static void drawSpacedText(GuiGraphics graphics, Font font, String text,
                                       int centerX, int y, int color, float spacing,
                                       boolean bold) {
        int[] codePoints = text.codePoints().toArray();
        float totalWidth = spacing * Math.max(0, codePoints.length - 1);
        for (int codePoint : codePoints) {
            totalWidth += TidalUi.textWidth(font, new String(Character.toChars(codePoint)));
        }
        float x = centerX - totalWidth / 2.0f;
        for (int codePoint : codePoints) {
            String glyph = new String(Character.toChars(codePoint));
            TidalTextRenderer.draw(graphics, font, glyph, x, y, color, bold);
            x += TidalUi.textWidth(font, glyph) + spacing;
        }
    }

    private static void drawFitText(GuiGraphics graphics, Font font, String text,
                                    int x, int y, int maxWidth, int color, boolean bold) {
        int textWidth = TidalUi.textWidth(font, text);
        if (textWidth <= maxWidth || textWidth <= 0) {
            TidalTextRenderer.draw(graphics, font, text, x, y, color, bold);
            return;
        }
        float scale = Math.max(0.1f, maxWidth / (float) textWidth);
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
        private final String icon;
        private final boolean iconAvailable;
        private final Runnable action;
        private float hover;

        private TitleButton(int x, int y, int width, int height, String message,
                            String icon, Runnable action) {
            super(x, y, width, height, message,
                    icon == null ? Style.PRIMARY : Style.ICON, action);
            this.icon = icon;
            this.action = action;
            this.iconAvailable = icon == null
                    || TidalIcon.byLegacyName(icon) != null;
            if (icon != null && !iconAvailable) {
                LOGGER.error("Missing Tidal title-screen icon: {}", icon);
            }
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX,
                                   int mouseY, float delta) {
            hover = TidalMotion.approach(hover,
                    active && isHoveredOrFocused() ? 1.0f : 0.0f, 14.0f);
            String surface = icon == null
                    ? "components/menu_button" : "components/menu_icon_button";
            String hoveredSurface = icon == null
                    ? "components/menu_button_hover" : "components/menu_icon_button_hover";
            int surfaceAlpha = active ? 255 : 128;
            TidalUi.drawAsset(graphics, surface, getX(), getY(), getWidth(), getHeight(),
                    TidalUi.withAlpha(0xFFFFFFFF, surfaceAlpha));
            if (active && hover > 0.01f) {
                TidalUi.drawAsset(graphics, hoveredSurface, getX(), getY(),
                        getWidth(), getHeight(), TidalUi.withAlpha(0xFFFFFFFF,
                                Math.round(hover * 255)));
            }

            if (icon != null) {
                if (iconAvailable) {
                    int iconSize = Math.min(physicalPixels(18),
                            Math.min(getWidth() - 4, getHeight() - 4));
                    if (iconSize > 0) {
                        int color = TidalUi.withAlpha(active ? 0xFFE6EDF8 : 0xFF828892,
                                Math.round(TidalUi.frameAlpha() * 255));
                        TidalUi.drawAsset(graphics, "icons/ui/" + icon,
                                getX() + (getWidth() - iconSize) / 2,
                                getY() + (getHeight() - iconSize) / 2,
                                iconSize, iconSize, color);
                    }
                }
                return;
            }

            Font font = Minecraft.getInstance().font;
            String label = getMessage().getString();
            float textWidth = 0.45f * Math.max(0, label.length() - 1);
            for (int i = 0; i < label.length(); i++) {
                textWidth += TidalUi.textWidth(font, String.valueOf(label.charAt(i)));
            }
            float scale = Math.min(1.0f, Math.max(0.1f,
                    (getHeight() - 1.0f) / font.lineHeight));
            if (textWidth > getWidth() - 6) {
                scale = Math.min(scale, Math.max(0.1f, (getWidth() - 6) / textWidth));
            }
            var pose = graphics.pose();
            pose.pushMatrix();
            float centerX = getX() + getWidth() / 2.0f;
            float centerY = getY() + getHeight() / 2.0f;
            pose.translate(centerX * (1.0f - scale), centerY * (1.0f - scale));
            pose.scale(scale, scale);
            drawSpacedText(graphics, font, label, getX() + getWidth() / 2,
                    getY() + (getHeight() - font.lineHeight) / 2,
                    TidalUi.withAlpha(active ? 0xFFF0F4FA : 0xFF898D94,
                            Math.round(TidalUi.frameAlpha() * 255)),
                    0.45f, false);
            pose.popMatrix();
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (active && (event.key() == GLFW.GLFW_KEY_ENTER
                    || event.key() == GLFW.GLFW_KEY_KP_ENTER
                    || event.key() == GLFW.GLFW_KEY_SPACE)) {
                TidalSounds.playClick(this);
                action.run();
                return true;
            }
            return false;
        }
    }
}
