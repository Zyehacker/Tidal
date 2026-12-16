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
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

final class TidalProfileScreen extends Screen {
    private static final int HEAD_SIZE = 44;
    private final Screen returnScreen;

    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private TidalUi.SearchField emailField;
    private TidalUi.SearchField passwordField;
    private TidalUi.ActionButton signInButton;
    private TidalUi.ActionButton visibilityButton;
    private TidalUi.ActionButton launcherButton;
    private TidalUi.ActionButton backButton;
    private String inlineMessage = "";
    private boolean emailConfirmationRequired;
    private long retryUntilMillis;
    private boolean loading;
    private boolean passwordVisible;
    private int inlineMessageY;
    private int signInY;
    private int signupLabelY;
    private int formFieldsBottom;
    private int signInHeight;
    private int launcherButtonHeight;
    private boolean compact;

    TidalProfileScreen(Screen returnScreen) {
        super(Component.literal("Tidal Profile"));
        this.returnScreen = returnScreen;
    }

    @Override
    protected void init() {
        panelWidth = Math.max(1, Math.min(400, width - 32));
        boolean connected = TidalClient.aquaAuthenticated();
        compact = height < 322;
        panelHeight = Math.min(height - 16, connected ? 190 : compact ? height - 16 : 306);
        panelY = Math.max(8, (height - panelHeight) / 2);
        panelX = (width - panelWidth) / 2;
        int contentX = panelX + 18;
        int contentWidth = Math.max(1, panelWidth - 36);
        if (connected) {
            int buttonY = panelY + panelHeight - 44;
            addRenderableWidget(new TidalUi.ActionButton(contentX, buttonY,
                    (contentWidth - 8) / 2, 28, "Sign out",
                    TidalUi.ActionButton.Style.DESTRUCTIVE, this::signOutAndReturn));
            addRenderableWidget(new TidalUi.ActionButton(contentX + (contentWidth + 8) / 2,
                    buttonY, (contentWidth - 8) / 2, 28, "Back",
                    TidalUi.ActionButton.Style.SECONDARY, this::close));
        } else {
            int fieldHeight = compact ? 26 : 34;
            int emailY = panelY + (compact ? 72 : 78);
            emailField = addRenderableWidget(new TidalUi.SearchField(font, contentX, emailY,
                    contentWidth, fieldHeight, Component.literal("Aqua email")));
            emailField.setHint(Component.literal("Email"));
            emailField.setMaxLength(320);
            int passwordY = emailY + fieldHeight + 8;
            int toggleWidth = 54;
            passwordField = addRenderableWidget(new TidalUi.SearchField(font, contentX,
                    passwordY, contentWidth - toggleWidth - 8, fieldHeight,
                    Component.literal("Aqua password")));
            passwordField.setHint(Component.literal("Password"));
            passwordField.setMaxLength(256);
            passwordField.setPasswordMask("", true);
            visibilityButton = addRenderableWidget(new TidalUi.ActionButton(
                    contentX + contentWidth - toggleWidth, passwordY, toggleWidth, fieldHeight,
                    "Show", TidalUi.ActionButton.Style.SECONDARY, this::togglePassword));
            emailField.setResponder(value -> credentialsEdited());
            passwordField.setResponder(value -> {
                passwordField.setPasswordMask(value, !passwordVisible);
                credentialsEdited();
            });
            formFieldsBottom = passwordY + fieldHeight;
            signInHeight = fieldHeight;
            launcherButtonHeight = compact ? 20 : 24;
            signInButton = addRenderableWidget(new TidalUi.ActionButton(contentX,
                    0, contentWidth, signInHeight, "Sign in",
                    TidalUi.ActionButton.Style.PRIMARY, this::submitSignIn));
            launcherButton = addRenderableWidget(new TidalUi.ActionButton(contentX, 0,
                    contentWidth, launcherButtonHeight, "Open Aqua launcher",
                    TidalUi.ActionButton.Style.SECONDARY, this::openAquaLauncher));
            backButton = addRenderableWidget(new TidalUi.ActionButton(contentX, 0,
                    contentWidth, 24, "Back", TidalUi.ActionButton.Style.SECONDARY,
                    this::close));
            setInitialFocus(emailField);
            layoutForm();
            updateFormState();
        }
    }

    private void layoutForm() {
        if (signInButton == null || launcherButton == null || backButton == null
                || emailField == null) return;
        int contentX = panelX + 18;
        int messageLines = inlineMessage.isBlank() ? 0
                : TidalUi.wrapText(font, inlineMessage, Math.max(1, panelWidth - 36)).size();
        inlineMessageY = formFieldsBottom + 4;
        signInY = messageLines == 0 ? formFieldsBottom + 8
                : inlineMessageY + messageLines * font.lineHeight + 4;
        signInButton.setPosition(contentX, signInY);
        signupLabelY = signInY + signInHeight + 8;
        int launcherY = signupLabelY + font.lineHeight + 4;
        launcherButton.setPosition(contentX, launcherY);
        backButton.setPosition(contentX, launcherY + launcherButtonHeight + 6);
    }

    private void updateFormState() {
        if (emailField == null || passwordField == null || signInButton == null) return;
        signInButton.active = !loading && System.currentTimeMillis() >= retryUntilMillis
                && !emailField.getValue().isBlank() && !passwordField.getValue().isEmpty();
    }

    private void credentialsEdited() {
        if (emailConfirmationRequired) {
            inlineMessage = "";
            emailConfirmationRequired = false;
        }
        layoutForm();
        updateFormState();
    }

    private void togglePassword() {
        passwordVisible = !passwordVisible;
        if (passwordField != null) {
            passwordField.setPasswordMask(passwordField.getValue(), !passwordVisible);
        }
        if (visibilityButton != null) {
            visibilityButton.setMessage(Component.literal(passwordVisible ? "Hide" : "Show"));
        }
    }

    private void submitSignIn() {
        if (loading || signInButton == null || !signInButton.active) return;
        String email = emailField.getValue().trim();
        char[] password = passwordField.getValue().toCharArray();
        passwordField.setValue("");
        passwordField.setPasswordMask("", !passwordVisible);
        loading = true;
        inlineMessage = "";
        emailConfirmationRequired = false;
        layoutForm();
        signInButton.setMessage(Component.literal("Signing in..."));
        updateFormState();
        Minecraft client = Minecraft.getInstance();
        TidalClient.signInAqua(email, password, result -> client.execute(() -> {
            if (client.gui.screen() != this) return;
            if (result.succeeded()) {
                client.gui.setScreen(returnScreen);
                return;
            }
            loading = false;
            inlineMessage = result.message();
            emailConfirmationRequired = TidalAquaIntegration.EMAIL_NOT_CONFIRMED_MESSAGE
                    .equals(inlineMessage);
            retryUntilMillis = result.retryAfterSeconds() > 0
                    ? System.currentTimeMillis() + result.retryAfterSeconds() * 1000L : 0L;
            if (signInButton != null) signInButton.setMessage(Component.literal("Sign in"));
            layoutForm();
            updateFormState();
        }));
    }

    @Override
    public void tick() {
        super.tick();
        if (retryUntilMillis > System.currentTimeMillis()) {
            inlineMessage = "Try again in "
                    + Math.max(1, (retryUntilMillis - System.currentTimeMillis() + 999) / 1000)
                    + " seconds.";
        } else if (retryUntilMillis != 0) {
            retryUntilMillis = 0;
            inlineMessage = "";
        }
        layoutForm();
        updateFormState();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == 257 || event.key() == 335) {
            if (signInButton != null && signInButton.active) submitSignIn();
            return true;
        }
        return super.keyPressed(event);
    }

    private void close() {
        Minecraft.getInstance().gui.setScreen(returnScreen);
    }

    private void openAquaLauncher() {
        try {
            Util.getPlatform().openUri(java.net.URI.create("aqua://open"));
        } catch (RuntimeException exception) {
            inlineMessage = "Could not open Aqua launcher. Start it manually and try again.";
            layoutForm();
        }
    }

    private void signOutAndReturn() {
        TidalClient.signOutAquaLocal();
        Minecraft.getInstance().gui.setScreen(new TidalProfileScreen(returnScreen));
    }

    private String aquaName() {
        String name = TidalClient.authenticatedAquaUsername();
        return name == null || name.isBlank() ? null : name;
    }

    private static String detail(TidalAquaIntegration.AccountStatus status) {
        return switch (status) {
            case OFFLINE_ACCOUNT -> "Minecraft is running in offline mode. "
                    + "You can sign in, but linking and rank require a verified online session.";
            case NOT_SIGNED_IN -> "Use your Aqua account email and password.";
            case SESSION_EXPIRED -> "Your Aqua session expired. "
                    + "Sign in again to restore the link.";
            case CONNECTION_UNAVAILABLE -> "Aqua services cannot be reached right now. "
                    + "Check your connection and try again.";
            case CONNECTED -> "Aqua account signed in.";
        };
    }

    private static int statusColor(TidalAquaIntegration.AccountStatus status) {
        return switch (status) {
            case CONNECTED -> TidalUi.SUCCESS;
            case SESSION_EXPIRED -> TidalUi.WARNING;
            case CONNECTION_UNAVAILABLE -> TidalUi.ERROR;
            case OFFLINE_ACCOUNT -> TidalUi.MUTED;
            case NOT_SIGNED_IN -> TidalUi.SECONDARY;
        };
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        if (!GlassRenderer.nativeMaterialsAvailable()) {
            TidalUi.drawMainWallpaperFallback(graphics, width, height);
        }
        TidalUi.drawBackdropDim(graphics, width, height);
        TidalUi.panel(graphics, panelX, panelY, panelWidth, panelHeight,
                TidalTheme.SURFACE, TidalTheme.Radius.WINDOW);
        TidalUi.strongLabel(graphics, font, "AQUA ACCOUNT", panelX + 16, panelY + 14,
                TidalUi.PRIMARY);

        TidalAquaIntegration.AccountStatus status = TidalClient.aquaAccountStatus();
        String aquaName = aquaName();
        boolean connected = TidalClient.aquaAuthenticated();

        int headX = panelX + 16;
        int headY = panelY + 36;
        int detailY = panelY + 38;
        if (connected) {
            drawSkinHead(graphics, headX, headY, HEAD_SIZE);
            int textX = headX + HEAD_SIZE + 12;
            int textWidth = panelX + panelWidth - 16 - textX;
            TidalUi.strongLabel(graphics, font,
                    TidalUi.fitText(font, aquaName == null ? "Aqua account" : aquaName,
                            textWidth), textX, headY + 5, TidalUi.PRIMARY);
            TidalUi.label(graphics, font,
                    TidalUi.fitText(font, status == TidalAquaIntegration.AccountStatus.OFFLINE_ACCOUNT
                            ? "Offline account" : "Signed in", textWidth),
                    textX, headY + 23, statusColor(status));
            detailY = panelY + 36 + HEAD_SIZE + 12;
            TidalUi.label(graphics, font,
                    TidalUi.fitText(font, "Minecraft link: not verified",
                            panelWidth - 32), panelX + 16, detailY, TidalUi.SECONDARY);
            TidalUi.label(graphics, font,
                    TidalUi.fitText(font,
                            "Link this Minecraft account in the Aqua launcher.",
                            panelWidth - 32), panelX + 16, detailY + font.lineHeight + 4,
                    TidalUi.MUTED);
        } else {
            TidalUi.strongLabel(graphics, font, "Sign in with your Aqua account",
                    panelX + 18, detailY, TidalUi.PRIMARY);
            TidalUi.label(graphics, font, detail(status), panelX + 18, panelY + 38
                    + font.lineHeight + 5, TidalUi.MUTED);
            if (!inlineMessage.isBlank()) {
                if (emailConfirmationRequired) {
                    TidalUi.wrappedLabel(graphics, font, inlineMessage, panelX + 18,
                            inlineMessageY, panelWidth - 36, TidalUi.ERROR);
                } else {
                    TidalUi.label(graphics, font, TidalUi.fitText(font, inlineMessage,
                            panelWidth - 36), panelX + 18, inlineMessageY,
                            inlineMessage.startsWith("Incorrect")
                                    ? TidalUi.ERROR : TidalUi.SECONDARY);
                }
            }
            TidalUi.label(graphics, font, TidalUi.fitText(font,
                            "No account yet? Create one in the Aqua launcher.",
                            panelWidth - 36),
                    panelX + 18, signupLabelY, TidalUi.SECONDARY);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void drawSkinHead(GuiGraphicsExtractor graphics, int x, int y, int size) {
        Identifier texture = Minecraft.getInstance().player != null
                && Minecraft.getInstance().player.getSkin() != null
                ? Minecraft.getInstance().player.getSkin().body().texturePath()
                : DefaultPlayerSkin.getDefaultSkin().body().texturePath();
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 8, 8,
                size, size, 8, 8, 64, 64, 0xFFFFFFFF);
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 40, 8,
                size, size, 8, 8, 64, 64, 0xFFFFFFFF);
        int[] cornerInsets = {3, 2, 1, 0};
        for (int row = 0; row < cornerInsets.length; row++) {
            int inset = cornerInsets[row];
            int mask = TidalTheme.SURFACE;
            graphics.fill(x, y + row, x + inset, y + row + 1, mask);
            graphics.fill(x + size - inset, y + row, x + size, y + row + 1, mask);
            graphics.fill(x, y + size - row - 1, x + inset, y + size - row, mask);
            graphics.fill(x + size - inset, y + size - row - 1,
                    x + size, y + size - row, mask);
        }
    }

    @Override
    public void onClose() {
        close();
    }
}
