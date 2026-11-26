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
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;
import cc.tidal.tidal.mixin.KeyMappingAccessor;
import dev.tidal.graphine.core.Graphine;
import dev.tidal.graphine.core.GraphineConfiguration;
import dev.tidal.graphine.theme.GraphineTheme;
import org.lwjgl.glfw.GLFW;

public final class TidalClient implements ClientModInitializer {
    private static final boolean CEF_ENABLED = false;
    private static final boolean DEBUG_OPEN_MODULES =
            Boolean.getBoolean("tidal.debug.openModules");
    private static KeyMapping openDrawer;
    private static KeyMapping openHudEditor;
    private static TidalAquaIntegration aquaIntegration;
    private static boolean viewBobbingWasEnabled;
    private static boolean originalViewBobbing;
    private static boolean debugModulesOpened;
    private static int debugModulesOpenDelay;
    private static boolean rightShiftWasDown;
    public static final GraphineRenderBackend262 GRAPHINE_BACKEND =
            new GraphineRenderBackend262();

    @Override
    public void onInitializeClient() {
        TidalSoundEvents.register();
        TidalConfig.load();
        Graphine.INSTANCE.updateConfiguration(configuration -> new GraphineConfiguration(
                TidalConfig.uiScale,
                TidalConfig.reduceMotion,
                TidalConfig.reduceTransparency,
                TidalConfig.motionDurationScale,
                TidalConfig.pageTransitions,
                TidalConfig.windowAnimations,
                TidalConfig.windowAnimationDurationMillis,
                TidalConfig.blurQuality));
        Graphine.INSTANCE.setTheme(TidalConfig.lightTheme
                ? GraphineTheme.Companion.frost(TidalTheme.DEFAULT_ACCENT)
                : GraphineTheme.Companion.obsidian(TidalTheme.DEFAULT_ACCENT));
        Graphine.INSTANCE.installRenderBackend(GRAPHINE_BACKEND);
        TidalPerformanceEngine.resume(Minecraft.getInstance());
        TidalKeybinds.register();
        if (!CEF_ENABLED) TidalConfig.useCefUi = false;
        Minecraft minecraft = Minecraft.getInstance();
        TidalData.refresh(minecraft);
        aquaIntegration = TidalAquaIntegration.start();
        ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES).registerReloadListener(
                new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
                    @Override
                    public Identifier getFabricId() {
                        return Identifier.fromNamespaceAndPath("tidal", "glass_reload");
                    }

                    @Override
                    public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager resourceManager) {
                        GraphineGlassRenderer.invalidateGpuResources();
                        LiquidGlassAssets.clearCache();
                        GraphineAtlasSource262.release();
                        GraphineAtlasSource262.initialize();
                        TidalGlassFrostConfig.reload();
                    }
                });
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
                TidalConfig.initializeHudLayouts(client.getWindow().getGuiScaledWidth(),
                        client.getWindow().getGuiScaledHeight());
                GraphineAtlasSource262.initialize();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            restoreVisualOverrides(client);
            TidalSounds.stopAmbient();
            GraphineGlassRenderer.invalidateGpuResources();
            LiquidGlassAssets.clearCache();
            GraphineAtlasSource262.release();
            Graphine.INSTANCE.shutdown();
            if (aquaIntegration != null) aquaIntegration.close();
        });
        openDrawer = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.tidal.open_drawer", InputConstants.Type.KEYSYM,
                InputConstants.KEY_RSHIFT, TidalKeybinds.CATEGORY));
        openHudEditor = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.tidal.open_hud_editor", InputConstants.Type.KEYSYM,
                InputConstants.KEY_H, TidalKeybinds.CATEGORY));

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (TidalTitleScreen.isCapturingVanillaActions()) return;
            if (screen instanceof TidalScreen || screen instanceof TidalHudEditorScreen
                    || screen instanceof LiquidGlassGalleryScreen
                    || screen instanceof TidalKeybindScreen
                    || screen instanceof TidalModDetailsScreen
                    || screen instanceof TidalTitleScreen
                    || screen instanceof TidalProfileScreen) {
                TidalSounds.startAmbient();
            } else {
                TidalSounds.stopAmbient();
            }
            if (screen instanceof TitleScreen) {
                client.gui.setScreen(new TidalTitleScreen());
                return;
            }
            String screenName = screen.getClass().getSimpleName();
            if (screenName.equals("ConnectScreen") || screenName.equals("ReceivingLevelScreen")
                    || screenName.equals("LevelLoadingScreen")) {
                TidalLoadingOverlay overlay =
                        new TidalLoadingOverlay(scaledWidth, scaledHeight, screen);
                ScreenEvents.afterExtract(screen).register((currentScreen, graphics, mouseX,
                                                            mouseY, tickProgress) ->
                        overlay.extractRenderState(graphics, mouseX, mouseY, tickProgress));
            }
            if (TidalWatermark.supports(screenName)) {
                ScreenEvents.afterExtract(screen).register((currentScreen, graphics, mouseX,
                                                            mouseY, tickProgress) ->
                        TidalWatermark.render(graphics));
            }
            if (screen instanceof PauseScreen) {
                int buttonWidth = 92;
                Screens.getWidgets(screen).add(new TidalUi.ActionButton(
                        Math.max(8, scaledWidth - buttonWidth - 12), 8,
                        buttonWidth, 24, "TIDAL",
                        TidalUi.ActionButton.Style.CONTROL,
                        () -> openTidal(client, screen),
                        TidalClickableWidget.SoundMode.VANILLA));
            }
            ScreenKeyboardEvents.allowKeyPress(screen).register((currentScreen, event) -> {
                if (!openDrawer.matches(event)
                        || currentScreen.getFocused() instanceof EditBox) return true;
                return false;
            });
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean rightShiftDown = isOpenDrawerKeyDown(client);
            if (rightShiftDown && !rightShiftWasDown) {
                Screen current = client.gui.screen();
                if (current == null
                        || (!(current instanceof TidalScreen)
                        && !(current.getFocused() instanceof EditBox))) {
                    toggleTidal(client, current);
                }
            }
            rightShiftWasDown = rightShiftDown;
            while (openDrawer.consumeClick()) {
            }

            if (DEBUG_OPEN_MODULES && !debugModulesOpened
                    && client.gui.screen() instanceof TidalTitleScreen) {
                if (++debugModulesOpenDelay >= 40) {
                    debugModulesOpened = true;
                    client.gui.setScreen(new TidalScreen(client.gui.screen()));
                }
            } else {
                debugModulesOpenDelay = 0;
            }
            TidalKeybinds.tick(client);
            TidalModManager.tick();
            if (aquaIntegration != null && client.player != null) {
                for (TidalAquaIntegration.NotificationEvent event
                        : aquaIntegration.drainNotifications(client.player.getUUID())) {
                    TidalSounds.playNotification();
                    net.minecraft.client.gui.components.toasts.SystemToast.add(
                            client.gui.toastManager(),
                            new net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId(),
                            net.minecraft.network.chat.Component.literal(event.title()),
                            net.minecraft.network.chat.Component.literal(event.message()));
                }
            }
            while (openHudEditor.consumeClick()) {
                if (client.gui.screen() == null) {
                    client.gui.setScreen(new TidalHudEditorScreen(null));
                }
            }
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
                    if (isTidalScreen(minecraft.gui.screen())) return;
                    TidalModule crosshair = TidalModules.byId("custom_crosshair");
                    if (crosshair != null && crosshair.enabled) {
                        TidalCrosshair.render(graphics);
                    } else {
                        vanilla.extractRenderState(graphics, deltaTracker);
                    }
                });
    }

    static boolean isTidalScreen(Screen screen) {
        return screen instanceof TidalScreen
                || screen instanceof TidalHudEditorScreen
                || screen instanceof LiquidGlassGalleryScreen
                || screen instanceof TidalKeybindScreen
                || screen instanceof TidalModDetailsScreen
                || screen instanceof TidalProfileScreen
                || screen instanceof TidalTitleScreen;
    }

    private static void openTidal(Minecraft client, Screen previousScreen) {
        if (client.gui.screen() instanceof TidalScreen) return;
        client.gui.setScreen(new TidalScreen(previousScreen));
    }

    private static void toggleTidal(Minecraft client, Screen currentScreen) {
        if (currentScreen instanceof TidalScreen screen) {
            screen.onClose();
        } else {
            openTidal(client, currentScreen);
        }
    }

    private static boolean isOpenDrawerKeyDown(Minecraft client) {
        InputConstants.Key key = ((KeyMappingAccessor) (Object) openDrawer).tidal$getKey();
        if (key == null || key.getValue() == GLFW.GLFW_KEY_UNKNOWN) return false;
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(client.getWindow().handle(), key.getValue())
                    == GLFW.GLFW_PRESS;
        }
        return InputConstants.isKeyDown(client.getWindow(), key.getValue());
    }

    static TidalAquaIntegration.AccountStatus aquaAccountStatus() {
        return aquaIntegration == null
                ? TidalAquaIntegration.AccountStatus.CONNECTION_UNAVAILABLE
                : aquaIntegration.accountStatus();
    }

    static String authenticatedAquaUsername() {
        return aquaIntegration == null ? null : aquaIntegration.authenticatedUsername();
    }

    static void refreshAquaIntegration() {
        if (aquaIntegration != null) aquaIntegration.refresh();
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
