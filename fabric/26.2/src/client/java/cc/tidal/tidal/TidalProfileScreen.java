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

import cc.tidal.tidal.graphine.GraphineGlassButton;
import cc.tidal.tidal.graphine.GraphineSurface;
import cc.tidal.tidal.graphine.GraphineTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class TidalProfileScreen extends Screen {
    private final Screen returnScreen;
    private String aquaStatus;
    private String aquaStatusDetail;
    private String supabaseStatusDetail;

    TidalProfileScreen(Screen returnScreen) {
        super(Component.literal("Tidal Profile"));
        this.returnScreen = returnScreen;
    }

    @Override
    protected void init() {
        int panelWidth = Math.max(1, Math.min(440, width - 32));
        int panelHeight = Math.max(48, Math.min(190, height - 52));
        int panelX = (width - panelWidth) / 2;
        int panelY = Math.max(8, Math.min(20, (height - panelHeight) / 2 - 4));

        TidalAquaIntegration.AccountStatus status = TidalClient.aquaAccountStatus();
        aquaStatus = switch (status) {
            case CONNECTED -> {
                String username = TidalClient.authenticatedAquaUsername();
                yield username == null || username.isBlank()
                        ? "Connected" : "Connected: " + username;
            }
            case NOT_SIGNED_IN -> "Not signed in";
            case SESSION_EXPIRED -> "Session expired";
            case CONNECTION_UNAVAILABLE -> "Connection unavailable";
        };
        aquaStatusDetail = "Status: " + status.name().toLowerCase().replace('_', ' ');
        supabaseStatusDetail = TidalSupabaseConfig.load().message();

        int buttonWidth = Math.max(1, Math.min(110, width - 32));
        addRenderableWidget(new GraphineGlassButton(
                (width - buttonWidth) / 2, height - 32, buttonWidth, 26,
                "Back", GraphineGlassButton.Style.CONTROL,
                () -> Minecraft.getInstance().gui.setScreen(returnScreen)));
        setInitialFocus(children().get(children().size() - 1));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        extractPanorama(graphics, delta);
        int panelWidth = Math.max(1, Math.min(440, width - 32));
        int panelHeight = Math.max(48, Math.min(190, height - 52));
        int panelX = (width - panelWidth) / 2;
        int panelY = Math.max(8, Math.min(20, (height - panelHeight) / 2 - 4));
        GraphineSurface.glassCard(graphics, panelX, panelY, panelWidth, panelHeight);
        TidalUi.label(graphics, font, "TIDAL PROFILE", panelX + 12, panelY + 12,
                GraphineTheme.primary());
        TidalUi.label(graphics, font, "User: " + Minecraft.getInstance().getUser().getName(),
                panelX + 12, panelY + 28, GraphineTheme.primary());
        int cardX = panelX + 12;
        int cardY = panelY + 68;
        int cardWidth = panelWidth - 24;
        int cardHeight = 70;
        GraphineSurface.glassCard(graphics, cardX, cardY, cardWidth, cardHeight,
                mouseX >= cardX && mouseX < cardX + cardWidth
                        && mouseY >= cardY && mouseY < cardY + cardHeight);
        TidalUi.label(graphics, font, "Aqua Account: " + aquaStatus,
                cardX + 10, cardY + 10, GraphineTheme.primary());
        TidalUi.label(graphics, font, aquaStatusDetail,
                cardX + 10, cardY + 30, GraphineTheme.secondary());
        TidalUi.label(graphics, font,
                TidalUi.fitText(font, supabaseStatusDetail, Math.max(1, cardWidth - 20)),
                cardX + 10, cardY + 50, GraphineTheme.secondary());
        TidalUi.label(graphics, font, "Powered by Graphine Composer",
                panelX + 12, panelY + 44,
                GraphineTheme.secondary());
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(returnScreen);
    }
}
