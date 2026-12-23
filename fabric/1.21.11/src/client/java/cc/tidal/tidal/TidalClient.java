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

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;
import cc.tidal.tidal.mixin.KeyMappingAccessor;

public final class TidalClient implements ClientModInitializer {
    private static final boolean CEF_ENABLED = false;
    private static KeyMapping openDrawer;
    private static boolean drawerWasDown;
    private static KeyMapping openHudEditor;
    private static TidalAquaIntegration aquaIntegration;
    private static TidalSupabaseClient socialClient;
    private static TidalSocialsClient onlineFeatures;
    private static CapeBackendBridge capeBridge;
    private static boolean socialWorldActive;
    private static long nextRankRosterRefreshNanos;
    private static boolean viewBobbingWasEnabled;
    private static boolean originalViewBobbing;

    @Override
    public void onInitializeClient() {
        BetterGlassRenderer.registerScreenHooks();
        ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register((client, world) -> {
            if (world == null) {
                dev.tidal.framegen.client.render.TidalFrameGenRenderer.INSTANCE.close();
            }
        });
        TidalSoundEvents.register();
        TidalConfig.load();
        TidalGlassConfig.load();
        TidalDiscordPresence.start(TidalConfig.discordRichPresence);
        TidalKeybinds.register();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("tidal")
                        .then(ClientCommandManager.literal("lyricstest").executes(context -> {
                            TidalLyricsHud.toggleTest();
                            return 1;
                        }))));
        if (!CEF_ENABLED) TidalConfig.useCefUi = false;
        Minecraft minecraft = Minecraft.getInstance();
        TidalData.refresh(minecraft);
        aquaIntegration = TidalAquaIntegration.start();
        socialClient = new TidalSupabaseClient(aquaIntegration,
                TidalConfig.shareTidalPresence,
                true);
        onlineFeatures = new TidalSocialsClient(aquaIntegration);
        capeBridge = CapeBackendBridge.start(aquaIntegration, socialClient);
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
                TidalDiscordPresence.clientStarted(client);
                TidalNametagIconRenderer.preload();
                TidalConfig.initializeHudLayouts(client.getWindow().getGuiScaledWidth(),
                        client.getWindow().getGuiScaledHeight());
                LiquidGlassAssets.preload(LiquidGlassAssets.all().stream()
                        .map(LiquidGlassAssets.Asset::path).toList());
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            BetterGlassRenderer.close();
            TidalDiscordPresence.close();
            TidalNowPlayingHud.close(client);
            TidalLyricsHud.close();
            TidalMotionBlur.INSTANCE.close();
            restoreVisualOverrides(client);
            if (capeBridge != null) capeBridge.close();
            if (onlineFeatures != null) onlineFeatures.close();
            if (socialClient != null) socialClient.close();
            if (aquaIntegration != null) aquaIntegration.close();
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                TidalDiscordPresence.update(client));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                TidalDiscordPresence.disconnected());
        openDrawer = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.tidal.open_drawer", InputConstants.Type.KEYSYM,
                InputConstants.KEY_RSHIFT, TidalKeybinds.CATEGORY));
        openHudEditor = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.tidal.open_hud_editor", InputConstants.Type.KEYSYM,
                InputConstants.KEY_H, TidalKeybinds.CATEGORY));

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (TidalTitleScreen.isCapturingVanillaActions()) return;
            if (screen instanceof TitleScreen) {
                client.setScreen(new TidalTitleScreen());
                return;
            }
            String screenName = screen.getClass().getSimpleName();
            if (screenName.equals("ConnectScreen") || screenName.equals("ReceivingLevelScreen")
                    || screenName.equals("LevelLoadingScreen")) {
                TidalLoadingOverlay overlay =
                        TidalLoadingOverlay.forScreen(screen, scaledWidth, scaledHeight);
                if (overlay.markRegistered()) {
                    ScreenEvents.afterRender(screen).register((currentScreen, graphics,
                            mouseX, mouseY, tickProgress) ->
                            overlay.render(graphics, mouseX, mouseY, tickProgress));
                }
            }
            if (TidalWatermark.supports(screenName)) {
                ScreenEvents.afterRender(screen).register((currentScreen, graphics, mouseX,
                                                            mouseY, tickProgress) ->
                        TidalWatermark.render(graphics));
            }
            if (screen instanceof PauseScreen) {
                AbstractWidget anchor = findPauseExitButton(screen);
                int buttonWidth = anchor == null ? 200 : anchor.getWidth();
                int buttonHeight = anchor == null ? 20 : anchor.getHeight();
                int buttonX = anchor == null ? (scaledWidth - buttonWidth) / 2
                        : anchor.getX();
                int buttonY = anchor == null ? scaledHeight - buttonHeight - 12
                        : anchor.getY() + anchor.getHeight() + 4;
                Screens.getButtons(screen).add(new TidalPauseButton(
                        buttonX, buttonY, buttonWidth, buttonHeight,
                        () -> openTidal(client, screen)));
            }
            ScreenKeyboardEvents.allowKeyPress(screen).register((currentScreen, event) -> {
                if (!openDrawer.matches(event)
                        || currentScreen.getFocused() instanceof EditBox) return true;
                if (currentScreen instanceof TidalRadialScreen radial) {
                    radial.cancelFromToggle();
                    return false;
                }
                if (currentScreen instanceof TidalScreen) return true;
                openTidal(client, currentScreen);
                return false;
            });
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            TidalPerformanceEngine.tick(client);
            TidalMainThreadProfiler.tick();
            TidalHeapGuard.tick();
            TidalDiscordPresence.update(client);
            TidalNowPlayingHud.tick(client);
            TidalLyricsHud.tick();
            TidalKeybinds.tick(client);
            TidalModManager.tick();
            TidalDropBeamRenderer.tick(client);
            if (capeBridge != null) capeBridge.tick(client);
            updateSocialPlayers(client);
            if (aquaIntegration != null && client.player != null) {
                for (TidalAquaIntegration.NotificationEvent event
                        : aquaIntegration.drainNotifications(client.player.getUUID())) {
                    TidalSounds.playNotification();
                    net.minecraft.client.gui.components.toasts.SystemToast.add(
                            client.getToastManager(),
                            new net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId(),
                            net.minecraft.network.chat.Component.literal(event.title()),
                            net.minecraft.network.chat.Component.literal(event.message()));
                }
            }
            while (openHudEditor.consumeClick()) {
                if (client.screen == null) {
                    client.setScreen(new TidalHudEditorScreen(null));
                }
            }
            while (openDrawer.consumeClick()) {
                // Right Shift opens the radial on press; drain the queued click so the
                // old hub shortcut cannot fire a second time on release.
            }
            boolean drawerDown = openDrawer.isDown();
            if (drawerDown && !drawerWasDown && client.screen == null) {
                client.setScreen(new TidalRadialScreen(null));
            }
            drawerWasDown = drawerDown;
            if (client.level != null && client.level.getGameTime() % 10 == 0) {
                TidalData.refresh(client);
            }
            TidalData.refreshInput(client);
            updateVisualOverrides(client);
        });

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("tidal", "modules"),
                (graphics, deltaTracker) -> TidalHud.render(graphics));
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, vanilla ->
                (graphics, deltaTracker) -> {
                    TidalModule crosshair = TidalModules.byId("custom_crosshair");
                    if (crosshair != null && crosshair.enabled) {
                        TidalCrosshair.render(graphics);
                    } else {
                        vanilla.render(graphics, deltaTracker);
                    }
                });
    }

    private static void openTidal(Minecraft client, Screen previousScreen) {
        client.setScreen(new TidalScreen(previousScreen));
    }

    private static AbstractWidget findPauseExitButton(Screen screen) {
        return Screens.getButtons(screen).stream()
                .filter(widget -> widget.getMessage().getContents()
                        instanceof TranslatableContents text
                        && (text.getKey().equals("menu.returnToMenu")
                        || text.getKey().equals("menu.disconnect")))
                .findFirst()
                .orElseGet(() -> Screens.getButtons(screen).stream()
                        .max(java.util.Comparator.comparingInt(
                                widget -> widget.getY() + widget.getHeight()))
                        .orElse(null));
    }

    static TidalAquaIntegration.AccountStatus aquaAccountStatus() {
        if (aquaIntegration == null) {
            return TidalAquaIntegration.AccountStatus.CONNECTION_UNAVAILABLE;
        }
        if (isMinecraftOffline()) {
            return TidalAquaIntegration.AccountStatus.OFFLINE_ACCOUNT;
        }
        TidalAquaIntegration.AccountStatus integrationStatus =
                aquaIntegration.accountStatus(false);
        if (integrationStatus == TidalAquaIntegration.AccountStatus.CONNECTED
                && backendUnavailable()) {
            return TidalAquaIntegration.AccountStatus.CONNECTION_UNAVAILABLE;
        }
        return integrationStatus;
    }

    static String authenticatedAquaUsername() {
        return aquaIntegration == null ? null : aquaIntegration.authenticatedUsername();
    }

    static boolean aquaAuthenticated() {
        return aquaIntegration != null && aquaIntegration.supabaseSession() != null;
    }

    static TidalSocialsClient onlineFeatures() {
        return onlineFeatures;
    }

    static boolean isMinecraftOffline() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.getUser() == null) return true;
        String token = client.getUser().getAccessToken();
        return token == null || token.isBlank() || token.equals("0");
    }

    static void signInAqua(String email, char[] password,
                           java.util.function.Consumer<TidalAquaIntegration.SignInResult> result) {
        if (aquaIntegration == null) {
            java.util.Arrays.fill(password, '\0');
            result.accept(new TidalAquaIntegration.SignInResult(
                    "Aqua sign-in is unavailable right now.", 0, null));
            return;
        }
        aquaIntegration.authenticate(email, password, result);
    }

    static void signOutAquaLocal() {
        if (aquaIntegration != null) aquaIntegration.signOutLocally();
    }

    static boolean backendUnavailable() {
        return socialClient != null && socialClient.isUnavailable();
    }

    static void refreshAquaIntegration() {
        if (aquaIntegration != null) aquaIntegration.refresh();
    }

    static void setPresenceSharingEnabled(boolean enabled) {
        if (socialClient != null) socialClient.setPresenceEnabled(enabled);
    }

    static void setDiscordRichPresenceEnabled(boolean enabled) {
        TidalDiscordPresence.setEnabled(enabled);
    }

    static void rankSettingsChanged() {
        if (socialClient != null) socialClient.setRankDisplayEnabled(true);
        nextRankRosterRefreshNanos = 0;
    }

    static String socialStatusMessage() {
        return socialClient == null
                ? "Aqua session is unavailable; gameplay continues normally."
                : socialClient.statusMessage();
    }

    static TidalSupabaseClient.RankBadge rankBadge(java.util.UUID playerId) {
        return socialClient == null ? null : socialClient.rank(playerId);
    }

    public static boolean isTidalPlayer(java.util.UUID playerId) {
        if (playerId == null) return false;
        Minecraft client = Minecraft.getInstance();
        return (client.player != null && client.player.getUUID().equals(playerId))
                || (socialClient != null && socialClient.isTidalPlayer(playerId));
    }

    private static void updateSocialPlayers(Minecraft client) {
        if (socialClient == null) return;
        socialClient.setRankDisplayEnabled(true);
        if (client.player == null || client.getConnection() == null) {
            if (socialWorldActive) socialClient.clearRankCache();
            socialWorldActive = false;
            nextRankRosterRefreshNanos = 0;
            return;
        }
        socialWorldActive = true;
        long now = System.nanoTime();
        if (now < nextRankRosterRefreshNanos) return;
        nextRankRosterRefreshNanos = now + java.util.concurrent.TimeUnit.SECONDS.toNanos(35);
        java.util.List<java.util.UUID> playerIds = new java.util.ArrayList<>();
        client.getConnection().getOnlinePlayers().stream()
                .map(info -> info.getProfile().id())
                .forEach(playerIds::add);
        playerIds.add(client.player.getUUID());
        socialClient.refreshRanks(playerIds);
    }

    private static void updateVisualOverrides(Minecraft client) {
        TidalModule viewBobbing = TidalModules.byId("view_bobbing");
        if (viewBobbing == null) return;

        if (viewBobbing.enabled) {
            if (!viewBobbingWasEnabled) originalViewBobbing = client.options.bobView().get();
            client.options.bobView().set(false);
        } else if (viewBobbingWasEnabled) {
            client.options.bobView().set(originalViewBobbing);
        }
        viewBobbingWasEnabled = viewBobbing.enabled;

        TidalModule sprint = TidalModules.byId("toggle_sprint");
        TidalModule sneak = TidalModules.byId("toggle_sneak");
        client.options.keySprint.setDown(sprint != null && sprint.enabled
                || InputConstants.isKeyDown(client.getWindow(),
                ((KeyMappingAccessor) (Object) client.options.keySprint)
                        .tidal$getKey().getValue()));
        client.options.keyShift.setDown(sneak != null && sneak.enabled
                || InputConstants.isKeyDown(client.getWindow(),
                ((KeyMappingAccessor) (Object) client.options.keyShift)
                        .tidal$getKey().getValue()));
    }

    private static void restoreVisualOverrides(Minecraft client) {
        if (viewBobbingWasEnabled) client.options.bobView().set(originalViewBobbing);
        client.options.keySprint.setDown(false);
        client.options.keyShift.setDown(false);
        viewBobbingWasEnabled = false;
    }
}
