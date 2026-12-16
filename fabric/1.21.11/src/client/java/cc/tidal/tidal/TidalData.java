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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayDeque;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class TidalData {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final Runtime RUNTIME = Runtime.getRuntime();
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final String[] COMPASS_HEADINGS = {
            "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
            "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"
    };
    private static String coordinates = "";
    private static String direction = "";
    private static String armor = "";
    private static String armorDurability = "";
    private static String potions = "";
    private static String inGameClock = "";
    private static String realWorldClock = "";
    private static String fps = "0";
    private static String frameTime = "0.0 ms";
    private static String ping = "";
    private static String memory = "";
    private static String serverAddress = "";
    private static String playerCount = "";
    private static String health = "";
    private static String hunger = "";
    private static String saturation = "";
    private static String combinedHunger = "";
    private static String absorption = "";
    private static String yawPitch = "";
    private static String compass = "";
    private static String biome = "";
    private static String dimension = "";
    private static String resourcePacks = "";
    private static String xpLevel = "";
    private static String heldItem = "";
    private static String itemDurability = "";
    private static String totems = "";
    private static String arrows = "";
    private static String pearls = "";
    private static String goldenApples = "";
    private static String dayCounter = "";
    private static String movementSpeed = "";
    private static String sessionElapsed = "";
    private static Object previousLevel;
    private static long sessionStartedNanos;
    private static long previousPositionNanos;
    private static double previousX;
    private static double previousZ;
    private static double horizontalSpeed;
    private static final ArrayDeque<Long> LEFT_CLICKS = new ArrayDeque<>();
    private static final ArrayDeque<Long> RIGHT_CLICKS = new ArrayDeque<>();
    private static int cachedLeftCps = -1;
    private static int cachedRightCps = -1;
    private static String cachedCps = "L 0  ·  R 0";
    static final int KEY_W = 1;
    static final int KEY_A = 1 << 1;
    static final int KEY_S = 1 << 2;
    static final int KEY_D = 1 << 3;
    static final int KEY_SPACE = 1 << 4;
    static final int KEY_SNEAK = 1 << 5;
    static final int KEY_SPRINT = 1 << 6;
    static final int KEY_LMB = 1 << 7;
    static final int KEY_RMB = 1 << 8;
    private static int inputState;
    private static String potionTimers = "";
    private static long lastFrameSampleNanos;
    private static long lastFrameTimeFormatNanos;
    private static double smoothedFrameTimeNanos;
    private static long nextPingRefreshNanos;
    private static String cachedPing = "Offline";
    private record FpsSample(long sampledAt, double framesPerSecond) {}
    private static final ArrayDeque<FpsSample> FPS_SAMPLES = new ArrayDeque<>();

    private TidalData() {}

    public static void refresh(Minecraft client) {
        fps = Integer.toString(client.getFps());
        realWorldClock = LocalTime.now().format(CLOCK);
        long now = System.nanoTime();
        long usedMemory = RUNTIME.totalMemory() - RUNTIME.freeMemory();
        memory = String.format(Locale.ROOT, "%d / %d MB",
                usedMemory / 1_048_576L, RUNTIME.maxMemory() / 1_048_576L);
        if (client.level != null) {
            long dayTime = client.level.getDayTime() % 24000L;
            int hour = (int) ((dayTime / 1000L + 6L) % 24L);
            int minute = (int) (dayTime % 1000L * 60L / 1000L);
            TidalModule clockModule = TidalModules.byId("in_game_clock");
            boolean clock24 = clockModule == null || TidalSettings.stringValue(
                    clockModule, "format", clockModule.clockFormat).equals("24h");
            int displayHour = clock24 ? hour : (hour % 12 == 0 ? 12 : hour % 12);
            int second = (int) ((dayTime % 1000L) * 3600L / 1000L % 60L);
            inGameClock = String.format(Locale.ROOT, clockModule != null
                            && TidalSettings.booleanValue(clockModule, "showSeconds",
                            clockModule.clockShowSeconds) ? "%02d:%02d:%02d" : "%02d:%02d",
                    displayHour, minute, second);
            if (!clock24) inGameClock += hour < 12 ? " AM" : " PM";
            long worldDay = client.level.getDayTime() / 24000L;
            TidalModule dayModule = TidalModules.byId("day_counter");
            int offset = dayModule == null ? 1 : TidalSettings.integerValue(
                    dayModule, "dayOffset", dayModule.dayCounterOffset);
            boolean zeroBased = dayModule != null && TidalSettings.booleanValue(
                    dayModule, "zeroBased", dayModule.dayCounterZeroBased);
            dayCounter = Long.toString(Math.max(zeroBased ? 0 : 1, worldDay + offset));
        } else {
            inGameClock = dayCounter = "";
        }
        resourcePacks = client.getResourcePackRepository().getSelectedPacks().stream()
                .map(pack -> pack.getTitle().getString())
                .filter(name -> !name.isBlank())
                .collect(java.util.stream.Collectors.joining(", "));
        LocalPlayer player = client.player;
        if (player == null) {
            LEFT_CLICKS.clear();
            RIGHT_CLICKS.clear();
            coordinates = direction = armor = armorDurability = potions = "";
            ping = serverAddress = playerCount = health = hunger = saturation = "";
            xpLevel = heldItem = itemDurability = totems = arrows = pearls = "";
            goldenApples = movementSpeed = "";
            combinedHunger = absorption = yawPitch = compass = biome = dimension = "";
            sessionElapsed = "";
            previousLevel = null;
            sessionStartedNanos = 0;
            previousPositionNanos = 0;
            horizontalSpeed = 0;
            inputState = 0;
            potionTimers = "";
            return;
        }
        if (sessionStartedNanos == 0 || previousLevel != client.level) {
            previousLevel = client.level;
            sessionStartedNanos = now;
            previousPositionNanos = now;
            previousX = player.getX();
            previousZ = player.getZ();
            horizontalSpeed = 0;
        } else if (previousPositionNanos != 0) {
            double elapsed = (now - previousPositionNanos) / 1_000_000_000.0;
            if (elapsed > 0) {
                horizontalSpeed = Math.hypot(player.getX() - previousX,
                        player.getZ() - previousZ) / elapsed;
            }
            previousPositionNanos = now;
            previousX = player.getX();
            previousZ = player.getZ();
        }
        TidalModule coordinateModule = TidalModules.byId("coordinates");
        int coordinateDecimals = coordinateModule == null ? 1 : TidalSettings.integerValue(
                coordinateModule, "decimals", coordinateModule.coordinateDecimals);
        double coordinateX = player.getX(), coordinateY = player.getY(), coordinateZ = player.getZ();
        String converted = "";
        if (coordinateModule != null && TidalSettings.booleanValue(coordinateModule,
                "netherConversion", coordinateModule.coordinatesNetherConversion)) {
            boolean nether = client.level != null
                    && client.level.dimension().identifier().getPath().equals("the_nether");
            double factor = nether ? 8.0 : 0.125;
            converted = String.format(Locale.ROOT, " (%s %." + coordinateDecimals + "f, %."
                    + coordinateDecimals + "f)", nether ? "Overworld:" : "Nether:",
                    coordinateX * factor, coordinateZ * factor);
        }
        String numberFormat = "%." + coordinateDecimals + "f";
        String coords = String.format(Locale.ROOT, numberFormat + ", " + numberFormat + ", "
                + numberFormat, coordinateX, coordinateY, coordinateZ).trim();
        String coordinateLayout = coordinateModule == null ? "xyz" : TidalSettings.stringValue(
                coordinateModule, "layout", coordinateModule.coordinateLayout);
        coordinates = coordinateLayout.equals("labeled")
                ? String.format(Locale.ROOT, "X %s  Y %s  Z %s", formatCoordinate(coordinateX,
                        coordinateDecimals), formatCoordinate(coordinateY, coordinateDecimals),
                        formatCoordinate(coordinateZ, coordinateDecimals)) + converted
                : coordinateLayout.equals("separated")
                ? String.format(Locale.ROOT, "X %s · Y %s · Z %s", formatCoordinate(coordinateX,
                        coordinateDecimals), formatCoordinate(coordinateY, coordinateDecimals),
                        formatCoordinate(coordinateZ, coordinateDecimals)) + converted
                : coords + converted;
        TidalModule directionModule = TidalModules.byId("direction");
        int directionPoints = directionModule == null ? 16 : Integer.parseInt(TidalSettings.stringValue(
                directionModule, "points", Integer.toString(directionModule.directionPoints)));
        direction = directionHeading(player.getYRot(), directionPoints);
        String directionFormat = directionModule == null ? "cardinal" : TidalSettings.stringValue(
                directionModule, "format", directionModule.directionFormat);
        boolean directionShowDegrees = directionModule != null && TidalSettings.booleanValue(
                directionModule, "showDegrees", directionModule.directionShowDegrees);
        if (directionFormat.equals("degrees") || directionShowDegrees) {
            direction += String.format(Locale.ROOT, " %.0f°", (player.getYRot() % 360 + 360) % 360);
        }
        armor = Integer.toString(player.getArmorValue());
        potions = Integer.toString(player.getActiveEffects().size());
        potionTimers = player.getActiveEffects().stream()
                .limit(4)
                .map(effect -> {
                    String name = effect.getEffect().unwrapKey()
                            .map(key -> TidalUi.displayWords(key.identifier().getPath()))
                            .orElse("Effect");
                    int seconds = effect.getDuration() / 20;
                    String duration = effect.isInfiniteDuration() ? "∞"
                            : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
                    return name + " " + duration;
                })
                .collect(java.util.stream.Collectors.joining(" · "));
        armorDurability = armorDurability(player);
        health = String.format(Locale.ROOT, "%.1f / %.1f",
                player.getHealth(), player.getMaxHealth());
        hunger = Integer.toString(player.getFoodData().getFoodLevel());
        saturation = String.format(Locale.ROOT, "%.1f", player.getFoodData().getSaturationLevel());
        combinedHunger = String.format(Locale.ROOT, "%d hunger, %.1f saturation",
                player.getFoodData().getFoodLevel(), player.getFoodData().getSaturationLevel());
        absorption = String.format(Locale.ROOT, "%.1f", player.getAbsorptionAmount());
        yawPitch = String.format(Locale.ROOT, "%.1f°, %.1f°", player.getYRot(), player.getXRot());
        TidalModule compassModule = TidalModules.byId("compass");
        int compassPoints = compassModule == null ? 16 : Integer.parseInt(TidalSettings.stringValue(
                compassModule, "points", Integer.toString(compassModule.compassPoints)));
        String compassCardinal = directionHeading(player.getYRot(), compassPoints);
        String degrees = String.format(Locale.ROOT, "%.0f°", (player.getYRot() % 360 + 360) % 360);
        String compassFormat = compassModule == null ? "cardinal" : TidalSettings.stringValue(
                compassModule, "format", compassModule.compassFormat);
        compass = compassModule == null || compassFormat.equals("cardinal")
                ? compassCardinal : compassFormat.equals("degrees")
                ? degrees : compassCardinal + " " + degrees;
        if (compassModule != null && TidalSettings.booleanValue(compassModule, "showMarker",
                compassModule.compassShowMarker)) {
            compass = compassMarker(player.getYRot()) + " " + compass;
        }
        if (client.level == null) {
            biome = dimension = "";
        } else {
            TidalModule biomeModule = TidalModules.byId("biome");
            boolean biomeNamespace = biomeModule != null && TidalSettings.booleanValue(
                    biomeModule, "showNamespace", biomeModule.biomeShowNamespace);
            String biomeId = client.level.getBiome(player.blockPosition()).unwrapKey()
                    .map(key -> (biomeNamespace
                            ? key.identifier().toString() : key.identifier().getPath()))
                    .orElse("Unknown");
            if (biomeModule == null || TidalSettings.booleanValue(
                    biomeModule, "compactName", biomeModule.biomeCompactName)) {
                biomeId = TidalUi.displayWords(biomeId.replace('_', ' '));
            }
            biome = biomeId;
            String dimensionId = client.level.dimension().identifier().getPath();
            String readableDimension = switch (dimensionId) {
                case "overworld" -> "Overworld";
                case "the_nether" -> "The Nether";
                case "the_end" -> "The End";
                default -> TidalUi.displayWords(dimensionId);
            };
            TidalModule dimensionModule = TidalModules.byId("dimension");
            String dimensionFormat = dimensionModule == null ? "name" : TidalSettings.stringValue(
                    dimensionModule, "format", dimensionModule.dimensionFormat);
            boolean dimensionNamespace = dimensionModule != null && TidalSettings.booleanValue(
                    dimensionModule, "showNamespace", dimensionModule.dimensionShowNamespace);
            boolean dimensionShort = dimensionModule != null && TidalSettings.booleanValue(
                    dimensionModule, "shortName", dimensionModule.dimensionShortName);
            dimension = dimensionFormat.equals("id")
                    ? (dimensionNamespace ? "minecraft:" : "") + dimensionId
                    : dimensionFormat.equals("short") || dimensionShort
                    ? dimensionId.replace("the_", "") : readableDimension;
            if (biomeModule != null && TidalSettings.booleanValue(biomeModule,
                    "showDimension", biomeModule.biomeShowDimension)) biome += " · " + dimension;
        }
        xpLevel = String.format(Locale.ROOT, "%d · %d%%",
                player.experienceLevel, Math.round(player.experienceProgress * 100));
        ItemStack held = player.getMainHandItem();
        heldItem = held.isEmpty() ? "Empty"
                : held.getHoverName().getString() + " ×" + held.getCount();
        itemDurability = held.isEmpty() || held.getMaxDamage() <= 0 ? ""
                : String.format(Locale.ROOT, "%d%%",
                Math.round(100.0f * (held.getMaxDamage() - held.getDamageValue())
                        / held.getMaxDamage()));
        totems = Integer.toString(countItem(player, Items.TOTEM_OF_UNDYING));
        arrows = Integer.toString(countItem(player, Items.ARROW)
                + countItem(player, Items.SPECTRAL_ARROW)
                + countItem(player, Items.TIPPED_ARROW));
        pearls = Integer.toString(countItem(player, Items.ENDER_PEARL));
        goldenApples = String.format(Locale.ROOT, "%d + %d",
                countItem(player, Items.GOLDEN_APPLE),
                countItem(player, Items.ENCHANTED_GOLDEN_APPLE));
        movementSpeed = String.format(Locale.ROOT, "%.2f b/s", horizontalSpeed);
        sessionElapsed = formatSessionTime(now);

        var server = client.getCurrentServer();
        serverAddress = server == null ? "" : server.ip;
        var connection = client.getConnection();
        var playerInfo = connection == null || server == null
                ? null : connection.getPlayerInfo(player.getUUID());
        TidalModule pingModule = TidalModules.byId("ping");
        int pingInterval = pingModule == null ? 1000 : TidalSettings.integerValue(
                pingModule, "updateInterval", pingModule.pingUpdateInterval);
        if (now >= nextPingRefreshNanos) {
            cachedPing = playerInfo == null ? "Offline" : playerInfo.getLatency() + " ms";
            ping = cachedPing;
            nextPingRefreshNanos = now + pingInterval * 1_000_000L;
        }
        playerCount = connection == null ? "1" : Integer.toString(
                Math.max(1, connection.getOnlinePlayers().size()));
    }

    static void recordFrame() {
        long now = System.nanoTime();
        if (lastFrameSampleNanos != 0) {
            long elapsed = now - lastFrameSampleNanos;
            if (elapsed > 0 && elapsed < 1_000_000_000L) {
                FPS_SAMPLES.addLast(new FpsSample(now, 1_000_000_000.0 / elapsed));
                TidalModule frameModule = TidalModules.byId("frame_time");
                int smoothingMs = frameModule == null ? 250 : TidalSettings.integerValue(
                        frameModule, "smoothing", frameModule.frameTimeSmoothingMs);
                double alpha = smoothingMs <= 0 ? 0.0
                        : Math.exp(-elapsed / (smoothingMs * 1_000_000.0));
                smoothedFrameTimeNanos = smoothedFrameTimeNanos == 0
                        ? elapsed : smoothedFrameTimeNanos * alpha + elapsed * (1.0 - alpha);
                if (lastFrameTimeFormatNanos == 0
                        || now - lastFrameTimeFormatNanos >= 100_000_000L) {
                    frameTime = String.format(Locale.ROOT, "%." +
                                    (frameModule == null ? 1 : TidalSettings.integerValue(
                                            frameModule, "decimals", frameModule.frameTimeDecimals))
                                    + "f ms",
                            smoothedFrameTimeNanos / 1_000_000.0);
                    lastFrameTimeFormatNanos = now;
                }
            }
        }
        while (!FPS_SAMPLES.isEmpty()
                && now - FPS_SAMPLES.peekFirst().sampledAt() > 1_000_000_000L) {
            FPS_SAMPLES.removeFirst();
        }
        lastFrameSampleNanos = now;
    }

    static String fpsHudValue(TidalModule module, int currentFps) {
        long now = System.nanoTime();
        if (!module.cachedFpsHudValue.isEmpty() && now < module.nextFpsHudUpdateNanos) {
            return module.cachedFpsHudValue;
        }
        int updateInterval = TidalSettings.integerValue(
                module, "updateInterval", module.fpsUpdateInterval);
        String mode = TidalSettings.stringValue(module, "mode", module.fpsMode);
        int decimals = TidalSettings.integerValue(module, "decimals", module.fpsDecimals);
        long windowNanos = updateInterval * 1_000_000L;
        double value = currentFps;
        if (!mode.equals("current")) {
            double[] samples = FPS_SAMPLES.stream()
                    .filter(sample -> now - sample.sampledAt() <= windowNanos)
                    .mapToDouble(FpsSample::framesPerSecond).sorted().toArray();
            if (samples.length > 0) {
                value = mode.equals("average")
                        ? java.util.Arrays.stream(samples).average().orElse(currentFps)
                        : lowestOnePercentAverage(samples);
            }
        }
        module.cachedFpsHudValue = String.format(Locale.ROOT,
                "%." + decimals + "f", value);
        module.nextFpsHudUpdateNanos = now + windowNanos;
        return module.cachedFpsHudValue;
    }

    private static double lowestOnePercentAverage(double[] sortedSamples) {
        int sampleCount = Math.max(1, (int) Math.ceil(sortedSamples.length * 0.01));
        return java.util.Arrays.stream(sortedSamples, 0, sampleCount).average().orElse(0.0);
    }

    public static String value(String id) {
        if (id.equals("cps")) {
            long now = System.nanoTime();
            trimClicks(LEFT_CLICKS, now);
            trimClicks(RIGHT_CLICKS, now);
            TidalModule module = TidalModules.byId("cps");
            String buttons = module == null ? "both" : TidalSettings.stringValue(
                    module, "buttons", module.cpsButtons);
            int rollingWindow = module == null ? 1000 : TidalSettings.integerValue(
                    module, "rollingWindow", module.cpsWindowMs);
            boolean leftEnabled = module == null || !buttons.equals("right");
            boolean rightEnabled = module == null || !buttons.equals("left");
            double cpsMultiplier = 1000.0 / rollingWindow;
            int left = leftEnabled ? (int) Math.round(LEFT_CLICKS.size() * cpsMultiplier) : 0;
            int right = rightEnabled ? (int) Math.round(RIGHT_CLICKS.size() * cpsMultiplier) : 0;
            boolean showLabels = module == null || TidalSettings.booleanValue(
                    module, "showLabels", module.cpsShowLabels);
            if (module != null && !buttons.equals("both")) {
                return buttons.equals("left") ? (showLabels ? "L " : "") + left
                        : (showLabels ? "R " : "") + right;
            }
            if (!showLabels) return left + " · " + right;
            if (left != cachedLeftCps || right != cachedRightCps) {
                cachedLeftCps = left;
                cachedRightCps = right;
                cachedCps = "L " + left + "  ·  R " + right;
            }
            return cachedCps;
        }
        return switch (id) {
            case "keystrokes" -> "Keystrokes";
            case "fps" -> fps;
            case "frame_time" -> frameTimeValue();
            case "ping" -> ping;
            case "memory_usage" -> memory;
            case "server_address" -> serverAddress;
            case "player_count" -> playerCount;
            case "coordinates" -> coordinates;
            case "direction" -> directionValue();
            case "armor_status" -> armor;
            case "armor_durability" -> armorDurability;
            case "potion_effects" -> potions + " active";
            case "potion_timers" -> potionTimers;
            case "health" -> health;
            case "hunger" -> hunger;
            case "saturation" -> saturation;
            case "combined_hunger" -> combinedHunger;
            case "absorption" -> absorption;
            case "yaw_pitch" -> yawPitch;
            case "compass" -> compass;
            case "biome" -> biome;
            case "dimension" -> dimension;
            case "resource_pack_display" -> resourcePacks;
            case "xp_level" -> xpLevel;
            case "held_item" -> heldItem;
            case "item_durability" -> itemDurability;
            case "totem_counter" -> totems;
            case "arrow_counter" -> arrows;
            case "ender_pearl_counter" -> pearls;
            case "golden_apple_counter" -> goldenApples;
            case "movement_speed" -> movementSpeed;
            case "day_counter" -> {
                TidalModule module = TidalModules.byId("day_counter");
                yield module != null && TidalSettings.booleanValue(
                        module, "showLabel", module.dayCounterShowLabel)
                        ? "Day " + dayCounter : dayCounter;
            }
            case "session_timer" -> sessionElapsed;
            case "in_game_clock" -> {
                TidalModule module = TidalModules.byId("in_game_clock");
                yield module != null && TidalSettings.booleanValue(
                        module, "showDay", module.clockShowDay) && !dayCounter.isEmpty()
                        ? inGameClock + " · Day " + dayCounter : inGameClock;
            }
            case "real_world_clock" -> realWorldClock;
            default -> "";
        };
    }

    public static void refreshInput(Minecraft client) {
        if (client.player == null || client.screen != null) {
            inputState = 0;
            return;
        }
        var options = client.options;
        inputState = (options.keyUp.isDown() ? KEY_W : 0)
                | (options.keyLeft.isDown() ? KEY_A : 0)
                | (options.keyDown.isDown() ? KEY_S : 0)
                | (options.keyRight.isDown() ? KEY_D : 0)
                | (options.keyJump.isDown() ? KEY_SPACE : 0)
                | (options.keyShift.isDown() ? KEY_SNEAK : 0)
                | (options.keySprint.isDown() ? KEY_SPRINT : 0)
                | (client.mouseHandler.isLeftPressed() ? KEY_LMB : 0)
                | (client.mouseHandler.isRightPressed() ? KEY_RMB : 0);
    }

    static boolean inputDown(int key) {
        return (inputState & key) != 0;
    }

    static int clicksPerSecond(int button) {
        long now = System.nanoTime();
        trimClicks(button == 0 ? LEFT_CLICKS : RIGHT_CLICKS, now);
        return button == 0 ? LEFT_CLICKS.size() : RIGHT_CLICKS.size();
    }

    public static void recordMouseClick(int button) {
        long now = System.nanoTime();
        if (button == 0) LEFT_CLICKS.addLast(now);
        else if (button == 1) RIGHT_CLICKS.addLast(now);
        trimClicks(LEFT_CLICKS, now);
        trimClicks(RIGHT_CLICKS, now);
    }

    private static void trimClicks(ArrayDeque<Long> clicks, long now) {
        TidalModule module = TidalModules.byId("cps");
        long window = module == null ? 1000L : TidalSettings.integerValue(
                module, "rollingWindow", module.cpsWindowMs);
        while (!clicks.isEmpty()
                && now - clicks.peekFirst() >= window * 1_000_000L) clicks.removeFirst();
    }

    private static String armorDurability(LocalPlayer player) {
        int lowestPercent = 100;
        boolean found = false;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty() || stack.getMaxDamage() <= 0) continue;
            found = true;
            int remaining = Math.round(100.0f
                    * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
            lowestPercent = Math.min(lowestPercent, remaining);
        }
        return found ? lowestPercent + "%" : "";
    }

    private static int countItem(LocalPlayer player,
                                 net.minecraft.world.item.Item item) {
        int count = 0;
        for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
            if (stack.is(item)) count += stack.getCount();
        }
        if (player.getOffhandItem().is(item)) count += player.getOffhandItem().getCount();
        return count;
    }

    private static String formatSessionTime(long now) {
        if (sessionStartedNanos == 0) return "";
        long seconds = (now - sessionStartedNanos) / 1_000_000_000L;
        long hours = seconds / 3600;
        long minutes = seconds / 60 % 60;
        return hours > 0 ? String.format(Locale.ROOT, "%d:%02d h", hours, minutes)
                : String.format(Locale.ROOT, "%d min", minutes);
    }

    private static String compassHeading(float yaw) {
        float degrees = (yaw + 180.0f) % 360.0f;
        if (degrees < 0) degrees += 360.0f;
        int index = Math.round(degrees / 22.5f) & 15;
        return String.format(Locale.ROOT, "%s %.0f°", COMPASS_HEADINGS[index], degrees);
    }

    private static String formatCoordinate(double value, int decimals) {
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    private static String directionHeading(float yaw, int points) {
        int count = Math.max(4, Math.min(16, points));
        float degrees = (yaw + 180.0f) % 360.0f;
        if (degrees < 0) degrees += 360.0f;
        int index = Math.round(degrees / 360.0f * count) % count;
        return COMPASS_HEADINGS[index * 16 / count];
    }

    private static String compassMarker(float yaw) {
        String[] markers = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        float degrees = (yaw + 180.0f) % 360.0f;
        if (degrees < 0) degrees += 360.0f;
        return markers[Math.round(degrees / 45.0f) & 7];
    }

    private static String directionValue() {
        TidalModule module = TidalModules.byId("direction");
        Minecraft client = Minecraft.getInstance();
        if (module == null || client.player == null) return direction;
        String format = TidalSettings.stringValue(module, "format", module.directionFormat);
        if (format.equals("degrees")) {
            return String.format(Locale.ROOT, "%.0f°",
                    (client.player.getYRot() % 360 + 360) % 360);
        }
        int points = format.equals("cardinal") ? 4 : Integer.parseInt(TidalSettings.stringValue(
                module, "points", Integer.toString(module.directionPoints)));
        String heading = directionHeading(client.player.getYRot(), points);
        return TidalSettings.booleanValue(module, "showDegrees", module.directionShowDegrees)
                ? heading + String.format(Locale.ROOT, " %.0f°",
                        (client.player.getYRot() % 360 + 360) % 360)
                : heading;
    }

    private static String frameTimeValue() {
        TidalModule module = TidalModules.byId("frame_time");
        if (module == null) return frameTime;
        try {
            double milliseconds = Double.parseDouble(frameTime.replace(" ms", ""));
            int decimals = TidalSettings.integerValue(module, "decimals", module.frameTimeDecimals);
            if (TidalSettings.stringValue(module, "unit", module.frameTimeUnit).equals("frames")) {
                return String.format(Locale.ROOT, "%." + decimals + "f FPS",
                        milliseconds > 0 ? 1000.0 / milliseconds : 0.0);
            }
            return String.format(Locale.ROOT, "%." + decimals + "f ms", milliseconds);
        } catch (NumberFormatException ignored) {
            return frameTime;
        }
    }
}
