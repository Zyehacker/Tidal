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
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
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
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import dev.tidal.graphine.core.Graphine;
import dev.tidal.graphine.core.GraphineConfiguration;
import dev.tidal.graphine.core.BlurQuality;
import dev.tidal.graphine.theme.GraphineTheme;
import org.lwjgl.glfw.GLFW;

public final class TidalClient implements ClientModInitializer {
    private static final boolean CEF_ENABLED = false;
    private static KeyMapping openDrawer;
    private static KeyMapping openHudEditor;
    private static TidalAquaIntegration aquaIntegration;
    private static boolean viewBobbingWasEnabled;
    private static boolean originalViewBobbing;
    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("tidal", "main"));
    public static final GraphineRenderBackend1211 GRAPHINE_BACKEND =
            new GraphineRenderBackend1211();

    @Override
    public void onInitializeClient() {
        TidalConfig.load();
        Graphine.INSTANCE.updateConfiguration(configuration -> new GraphineConfiguration(
                1f, false, false, 1f, true, true, 210, BlurQuality.Balanced));
        Graphine.INSTANCE.setTheme(TidalConfig.lightTheme
                ? GraphineTheme.Companion.frost(TidalTheme.DEFAULT_ACCENT)
                : GraphineTheme.Companion.obsidian(TidalTheme.DEFAULT_ACCENT));
        Graphine.INSTANCE.installRenderBackend(GRAPHINE_BACKEND);
        TidalPerformanceEngine.resume(Minecraft.getInstance());
        if (!CEF_ENABLED) TidalConfig.useCefUi = false;
        Minecraft minecraft = Minecraft.getInstance();
        TidalData.refresh(minecraft);
        aquaIntegration = TidalAquaIntegration.start();
        ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES)
                .registerReloadListener(
                        new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
                            @Override
                            public Identifier getFabricId() {
                                return Identifier.fromNamespaceAndPath("tidal", "svg_reload");
                            }

                            @Override
                            public void onResourceManagerReload(
                                    net.minecraft.server.packs.resources.ResourceManager manager) {
                                LiquidGlassAssets.clearCache();
                                GraphineAtlasSource1211.release();
                                GraphineAtlasSource1211.initialize();
                            }
                        });
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
                TidalConfig.initializeHudLayouts(client.getWindow().getGuiScaledWidth(),
                        client.getWindow().getGuiScaledHeight());
                GraphineAtlasSource1211.initialize();
                if (Boolean.getBoolean("tidal.graphineSmokeTest")) {
                    client.setScreen(new TidalScreen());
                }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            restoreVisualOverrides(client);
            LiquidGlassAssets.clearCache();
            GraphineAtlasSource1211.release();
            Graphine.INSTANCE.shutdown();
            if (aquaIntegration != null) aquaIntegration.close();
        });
        openDrawer = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.tidal.open_drawer", InputConstants.Type.KEYSYM,
                InputConstants.KEY_RSHIFT, CATEGORY));
        openHudEditor = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.tidal.open_hud_editor", InputConstants.Type.KEYSYM,
                InputConstants.KEY_H, CATEGORY));

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            String screenName = screen.getClass().getSimpleName();
            if (screenName.equals("ConnectScreen") || screenName.equals("ReceivingLevelScreen")
                    || screenName.equals("LevelLoadingScreen")) {
                TidalLoadingOverlay overlay =
                        new TidalLoadingOverlay(scaledWidth, scaledHeight, screen);
                ScreenEvents.afterRender(screen).register((currentScreen, graphics, mouseX,
                                                            mouseY, tickProgress) ->
                        overlay.render(graphics, mouseX, mouseY, tickProgress));
            }
            if (TidalWatermark.supports(screenName)) {
                ScreenEvents.afterRender(screen).register((currentScreen, graphics, mouseX,
                                                            mouseY, tickProgress) ->
                        TidalWatermark.render(graphics));
            }
            if (screen instanceof TitleScreen || screen instanceof PauseScreen) {
                int buttonWidth = 92;
                Screens.getButtons(screen).add(new TidalUi.ActionButton(
                        Math.max(8, scaledWidth - buttonWidth - 12), 8,
                        buttonWidth, 24, "TIDAL",
                        TidalUi.ActionButton.Style.CONTROL,
                        () -> openTidal(client, screen)));
            }
            ScreenKeyboardEvents.allowKeyPress(screen).register((currentScreen, event) -> {
                if (!openDrawer.matches(event)
                        || currentScreen.getFocused() instanceof EditBox) return true;
                openTidal(client, currentScreen);
                return false;
            });
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            TidalModManager.tick();
            if (aquaIntegration != null && client.player != null) {
                for (TidalAquaIntegration.NotificationEvent event
                        : aquaIntegration.drainNotifications(client.player.getUUID())) {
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
                if (client.screen == null) {
                    openTidal(client, null);
                }
            }
            if (client.level != null && client.level.getGameTime() % 10 == 0) {
                TidalData.refresh(client);
            }
            TidalData.refreshInput(client);
            updateVisualOverrides(client);
            if (client.screen == null) {
                for (TidalModule module : TidalModules.all()) {
                    if (!module.implemented || module.keyCode == 0) continue;
                    boolean down = module.keyCode < 0
                            ? GLFW.glfwGetMouseButton(client.getWindow().handle(),
                            -module.keyCode - 1) == GLFW.GLFW_PRESS
                            : InputConstants.isKeyDown(client.getWindow(), module.keyCode);
                    if (down && !module.wasDown) {
                        module.enabled = !module.enabled;
                        if (module.enabled) TidalHud.placeInAvailableSpace(module);
                        TidalConfig.save();
                    }
                    module.wasDown = down;
                }
            } else {
                for (TidalModule module : TidalModules.all()) module.wasDown = false;
            }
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
