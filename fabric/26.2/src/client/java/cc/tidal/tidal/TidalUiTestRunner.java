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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class TidalUiTestRunner {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal/UITest");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final boolean ENABLED = Boolean.getBoolean("tidal.uitest");

    private static final int[][] DEFAULT_WINDOW_SIZES = {
            {1600, 900},
            {1280, 720},
            {1920, 1080},
            {2560, 1440}
    };
    private static final int[][] WINDOW_SIZES = selectWindowSizes();
    private static final int[] DEFAULT_GUI_SCALES = {0, 1, 2, 3, 4};
    private static final int[] GUI_SCALES = selectGuiScales();

    private static final List<ScreenSpec> ALL_SCREENS = List.of(
            new ScreenSpec("title", Mode.TITLE, null, null),
            new ScreenSpec("hub_hud", Mode.HUB, "HUD", "ELEMENTS"),
            new ScreenSpec("hub_modules_all", Mode.HUB, "MODULES", "ALL"),
            new ScreenSpec("hub_modules_hud", Mode.HUB, "MODULES", "HUD"),
            new ScreenSpec("hub_modules_pvp", Mode.HUB, "MODULES", "PVP"),
            new ScreenSpec("hub_modules_movement", Mode.HUB, "MODULES", "MOVEMENT"),
            new ScreenSpec("hub_modules_visuals", Mode.HUB, "MODULES", "VISUALS"),
            new ScreenSpec("hub_modules_inventory", Mode.HUB, "MODULES", "INVENTORY"),
            new ScreenSpec("hub_modules_utility", Mode.HUB, "MODULES", "UTILITY"),
            new ScreenSpec("hub_mods", Mode.HUB, "MODS", null),
            new ScreenSpec("hub_framegen", Mode.HUB, "FRAMEGEN", null),
            new ScreenSpec("hub_socials_friends", Mode.SOCIALS, "FRIENDS", null),
            new ScreenSpec("hub_socials_requests", Mode.SOCIALS, "REQUESTS", null),
            new ScreenSpec("hub_socials_messages", Mode.SOCIALS, "MESSAGES", null),
            new ScreenSpec("hub_cosmetics", Mode.HUB, "COSMETICS", null),
            new ScreenSpec("hub_settings_general", Mode.HUB, "SETTINGS", "GENERAL"),
            new ScreenSpec("hub_settings_input", Mode.HUB, "SETTINGS", "INPUT"),
            new ScreenSpec("hub_settings_audio", Mode.HUB, "SETTINGS", "AUDIO"),
            new ScreenSpec("module_gear_popover", Mode.GEAR_POPOVER, "MODULES", "ALL"),
            new ScreenSpec("hud_edit", Mode.HUD_EDIT, null, null),
            new ScreenSpec("loading", Mode.LOADING, null, null),
            new ScreenSpec("select_world", Mode.SELECT_WORLD, null, null),
            new ScreenSpec("multiplayer", Mode.MULTIPLAYER, null, null),
            new ScreenSpec("radial_menu", Mode.RADIAL, null, null),
            new ScreenSpec("emote_wheel", Mode.EMOTES, null, null),
            new ScreenSpec("profile_account", Mode.PROFILE, null, null),
            new ScreenSpec("keybinds", Mode.KEYBINDS, null, null)
    );
    private static final List<ScreenSpec> SCREENS = selectScreens();

    private enum Mode {
        TITLE, HUB, SOCIALS, GEAR_POPOVER, HUD_EDIT, LOADING, SELECT_WORLD, MULTIPLAYER,
        RADIAL, EMOTES, PROFILE, KEYBINDS
    }

    private record ScreenSpec(String name, Mode mode, String arg1, String arg2) {}

    private static int[][] selectWindowSizes() {
        String selection = System.getProperty("tidal.uitest.windowSize");
        if (selection == null || selection.isBlank()) return DEFAULT_WINDOW_SIZES;
        String requested = selection.strip();
        for (int[] size : DEFAULT_WINDOW_SIZES) {
            if (requested.equalsIgnoreCase(size[0] + "x" + size[1])) {
                return new int[][]{size};
            }
        }
        throw new IllegalArgumentException("Unsupported UI test window size: " + requested);
    }

    private static int[] selectGuiScales() {
        String selection = System.getProperty("tidal.uitest.guiScale");
        if (selection == null || selection.isBlank()) return DEFAULT_GUI_SCALES;
        final int requested;
        try {
            requested = Integer.parseInt(selection.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid UI test GUI scale: " + selection, e);
        }
        for (int scale : DEFAULT_GUI_SCALES) {
            if (requested == scale) return new int[]{scale};
        }
        throw new IllegalArgumentException("Unsupported UI test GUI scale: " + requested);
    }

    private static List<ScreenSpec> selectScreens() {
        String selection = System.getProperty("tidal.uitest.screens");
        if (selection == null || selection.isBlank()) return ALL_SCREENS;
        Map<String, ScreenSpec> available = new LinkedHashMap<>();
        for (ScreenSpec screen : ALL_SCREENS) available.put(screen.name(), screen);
        Map<String, ScreenSpec> selected = new LinkedHashMap<>();
        for (String requested : selection.split(",")) {
            String name = requested.strip();
            if (name.isEmpty()) continue;
            ScreenSpec screen = available.get(name);
            if (screen == null) {
                throw new IllegalArgumentException("Unknown UI test screen: " + name);
            }
            selected.put(name, screen);
        }
        if (selected.isEmpty()) {
            throw new IllegalArgumentException("UI test screen selection is empty");
        }
        return List.copyOf(selected.values());
    }

    private enum Phase {
        WAIT_RESOURCES,
        APPLY_DISPLAY,
        WAIT_RESIZE,
        OPEN_SCREEN,
        WAIT_FRAMES,
        CAPTURE,
        DONE
    }

    private static boolean running;
    private static Phase phase = Phase.WAIT_RESOURCES;
    private static int sizeIndex;
    private static int scaleIndex;
    private static int screenIndex;
    private static int ticksInPhase;
    private static int renderedFrames;
    private static int lastWidth = -1;
    private static int lastHeight = -1;
    private static int stableTicks;
    private static boolean capturePending;
    private static Path reportDir;
    private static final List<Map<String, Object>> summaryCases = new ArrayList<>();
    private static int totalViolations;
    private static int casesWithViolations;

    private TidalUiTestRunner() {}

    static boolean isActive() {
        return ENABLED && running;
    }

    static void register() {
        if (!ENABLED) return;
        running = true;
        String requestedReportDir = System.getProperty("tidal.uitest.reportDir");
        Path selectedReportDir = requestedReportDir == null || requestedReportDir.isBlank()
                ? FabricLoader.getInstance().getGameDir().resolve("ui-report")
                : Path.of(requestedReportDir);
        reportDir = selectedReportDir.isAbsolute() ? selectedReportDir
                : FabricLoader.getInstance().getGameDir().resolve(selectedReportDir);
        try {
            Files.createDirectories(reportDir);
        } catch (IOException e) {
            LOGGER.error("Failed to create ui-report directory", e);
        }

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) ->
                ScreenEvents.afterExtract(screen).register((currentScreen, graphics, mouseX,
                                                            mouseY, tickProgress) -> {
                    if (phase == Phase.WAIT_FRAMES) {
                        renderedFrames++;
                    }
                }));

        ClientTickEvents.END_CLIENT_TICK.register(TidalUiTestRunner::tick);
        LOGGER.info("Tidal automated UI test runner armed ({} sizes x {} gui scales x {} screens)",
                WINDOW_SIZES.length, GUI_SCALES.length, SCREENS.size());
    }

    private static void tick(Minecraft client) {
        if (!running) return;
        switch (phase) {
            case WAIT_RESOURCES -> {
                if (client.gui.overlay() == null && client.getWindow() != null) {
                    TidalUiValidator.setEnabled(true);
                    TidalUiValidator.setSuppressOverlay(true);
                    TidalUiValidator.clearCases();
                    phase = Phase.APPLY_DISPLAY;
                    ticksInPhase = 0;
                }
            }
            case APPLY_DISPLAY -> {
                int targetW = WINDOW_SIZES[sizeIndex][0];
                int targetH = WINDOW_SIZES[sizeIndex][1];
                int guiScale = GUI_SCALES[scaleIndex];
                GLFW.glfwSetWindowSize(client.getWindow().handle(), targetW, targetH);
                client.options.guiScale().set(guiScale);
                client.resizeGui();
                lastWidth = -1;
                lastHeight = -1;
                stableTicks = 0;
                ticksInPhase = 0;
                phase = Phase.WAIT_RESIZE;
            }
            case WAIT_RESIZE -> {
                ticksInPhase++;
                int curW = client.getWindow().getScreenWidth();
                int curH = client.getWindow().getScreenHeight();
                if (curW == lastWidth && curH == lastHeight) {
                    stableTicks++;
                } else {
                    lastWidth = curW;
                    lastHeight = curH;
                    stableTicks = 0;
                }
                int targetW = WINDOW_SIZES[sizeIndex][0];
                int targetH = WINDOW_SIZES[sizeIndex][1];
                boolean matched = curW == targetW && curH == targetH;
                if ((matched && ticksInPhase >= 2) || (stableTicks >= 4 && ticksInPhase >= 6) || ticksInPhase >= 15) {
                    client.resizeGui();
                    phase = Phase.OPEN_SCREEN;
                    ticksInPhase = 0;
                }
            }
            case OPEN_SCREEN -> {
                ScreenSpec spec = SCREENS.get(screenIndex);
                Screen screen = createScreen(spec);
                client.gui.setScreen(screen);
                if (spec.mode == Mode.SOCIALS && screen instanceof TidalScreen tidal) {
                    TidalSocialsScreen socials = tidal.socialsPageForUiTest();
                    if (socials != null) socials.configureForUiTest(spec.arg1);
                } else if (spec.mode == Mode.GEAR_POPOVER && screen instanceof TidalScreen tidal) {
                    tidal.selectFirstModuleForUiTest();
                }
                renderedFrames = 0;
                ticksInPhase = 0;
                phase = Phase.WAIT_FRAMES;
            }
            case WAIT_FRAMES -> {
                ticksInPhase++;
                if (renderedFrames >= 3 || ticksInPhase >= 20) {
                    phase = Phase.CAPTURE;
                    capturePending = true;
                    captureCurrentCase(client);
                }
            }
            case CAPTURE -> {
                if (!capturePending) {
                    advance();
                }
            }
            case DONE -> {}
        }
    }

    private static Screen createScreen(ScreenSpec spec) {
        return switch (spec.mode) {
            case TITLE -> new TidalTitleScreen();
            case HUB, GEAR_POPOVER -> TidalScreen.createForUiTest(spec.arg1, spec.arg2);
            case SOCIALS -> TidalScreen.createForUiTest("SOCIALS", null);
            case HUD_EDIT -> new TidalHudEditorScreen(null);
            case LOADING -> new LevelLoadingScreen(new LevelLoadTracker(),
                    LevelLoadingScreen.Reason.OTHER);
            case SELECT_WORLD -> new SelectWorldScreen(new TidalTitleScreen());
            case MULTIPLAYER -> new JoinMultiplayerScreen(new TidalTitleScreen());
            case RADIAL -> new TidalRadialScreen(new TidalTitleScreen());
            case EMOTES -> new TidalEmoteWheelScreen(new TidalTitleScreen());
            case PROFILE -> new TidalProfileScreen(new TidalTitleScreen());
            case KEYBINDS -> new TidalKeybindScreen(new TidalTitleScreen());
        };
    }

    private static void captureCurrentCase(Minecraft client) {
        ScreenSpec spec = SCREENS.get(screenIndex);
        int targetW = WINDOW_SIZES[sizeIndex][0];
        int targetH = WINDOW_SIZES[sizeIndex][1];
        int guiScale = GUI_SCALES[scaleIndex];
        String baseName = spec.name + "_" + targetW + "x" + targetH + "_gui" + guiScale;
        Path pngPath = reportDir.resolve(baseName + ".png");
        Path jsonPath = reportDir.resolve(baseName + ".json");

        TidalUiValidator.CaseReport report = TidalUiValidator.lastCase();
        try {
            if (report != null) {
                TidalUiValidator.writeLastCaseJson(jsonPath);
            }
        } catch (IOException e) {
            LOGGER.error("Failed to write validator JSON {}", jsonPath, e);
        }

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("case", baseName);
        entry.put("screen", spec.name);
        entry.put("targetSize", targetW + "x" + targetH);
        entry.put("guiScaleOption", guiScale);
        if (report != null) {
            entry.put("actualWindowSize", report.windowWidth() + "x" + report.windowHeight());
            entry.put("guiSize", report.guiWidth() + "x" + report.guiHeight());
            entry.put("violationCount", report.violationCount());
            entry.put("violationsByRule", report.violationsByRule());
            totalViolations += report.violationCount();
            if (report.violationCount() > 0) casesWithViolations++;
        } else {
            entry.put("violationCount", 0);
            entry.put("violationsByRule", Map.of());
        }
        entry.put("png", pngPath.getFileName().toString());
        entry.put("json", jsonPath.getFileName().toString());
        summaryCases.add(entry);

        Screenshot.takeScreenshot(
                dev.tidal.framegen.client.render.FrameGenTargetAccess.getMainTarget(client),
                image -> {
            try {
                image.writeToFile(pngPath);
            } catch (IOException e) {
                LOGGER.error("Failed to write screenshot {}", pngPath, e);
            } finally {
                image.close();
                capturePending = false;
            }
        });
    }

    private static void advance() {
        screenIndex++;
        if (screenIndex >= SCREENS.size()) {
            screenIndex = 0;
            scaleIndex++;
            if (scaleIndex >= GUI_SCALES.length) {
                scaleIndex = 0;
                sizeIndex++;
                if (sizeIndex >= WINDOW_SIZES.length) {
                    finishAndExit();
                    return;
                }
            }
            phase = Phase.APPLY_DISPLAY;
            return;
        }
        phase = Phase.OPEN_SCREEN;
    }

    private static void finishAndExit() {
        phase = Phase.DONE;
        running = false;
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCases", summaryCases.size());
        summary.put("casesWithViolations", casesWithViolations);
        summary.put("totalViolations", totalViolations);
        summary.put("cases", summaryCases);
        Path summaryPath = reportDir.resolve("summary.json");
        try {
            Files.writeString(summaryPath, GSON.toJson(summary));
            LOGGER.info("Wrote UI test summary to {} (cases={}, violations={})",
                    summaryPath.toAbsolutePath(), summaryCases.size(), totalViolations);
        } catch (IOException e) {
            LOGGER.error("Failed to write UI test summary", e);
        }
        System.exit(totalViolations > 0 ? 1 : 0);
    }
}
