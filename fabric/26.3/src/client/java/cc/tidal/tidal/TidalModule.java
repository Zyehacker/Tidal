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

import java.util.Set;
import java.util.List;
import net.minecraft.client.Minecraft;

public final class TidalModule {
    public enum Status {
        IMPLEMENTED, PARTIAL, PLANNED
    }

    public enum Anchor {
        TOP_LEFT(0, 0), TOP_CENTER(1, 0), TOP_RIGHT(2, 0),
        CENTER_LEFT(0, 1), CENTER(1, 1), CENTER_RIGHT(2, 1),
        BOTTOM_LEFT(0, 2), BOTTOM_CENTER(1, 2), BOTTOM_RIGHT(2, 2);

        final int horizontal;
        final int vertical;

        Anchor(int horizontal, int vertical) {
            this.horizontal = horizontal;
            this.vertical = vertical;
        }
    }

    public enum HudStyle {
        MINIMAL, SUBTLE, ROUNDED, BORDERED, TRANSPARENT, SQUARE
    }

    public enum Group {
        HUD, COMBAT, PLAYER, WORLD, PERFORMANCE, MOVEMENT, VISUAL, INVENTORY, CONVENIENCE
    }

    public enum Category {
        HUD("HUD"), PVP("PvP"), MOVEMENT("Movement"),
        VISUALS("Visuals"), INVENTORY("Inventory"), UTILITY("Utility");

        public final String label;

        Category(String label) {
            this.label = label;
        }
    }

    public final String id;
    public final String name;
    public final String description;
    public final Group group;
    public final Category category;
    public final boolean implemented;
    public final boolean serverRestricted;
    public final Status status;
    public boolean enabled;
    public boolean favorite;
    public boolean hidden;
    public int keyCode;
    public int x = 12;
    public int y = 12;
    public float normalizedX;
    public float normalizedY;
    public boolean normalizedPosition;
    public float scale = 1.0f;
    public Anchor anchor = Anchor.TOP_LEFT;
    public boolean locked;
    public HudStyle hudStyle = HudStyle.ROUNDED;
    public int textColor = TidalTheme.PRIMARY;
    public int accentColor = TidalTheme.ACCENT;
    public int backgroundColor = TidalTheme.SURFACE;
    public int backgroundOpacity = 86;
    public boolean backgroundEnabled = true;
    public int opacity = 100;
    public boolean textShadow = true;
    public int backgroundRadius = 8;
    public int padding = 8;
    public String textAlignment = "left";
    public boolean hideInF1 = true;
    public boolean hideWhenChatOpen = true;
    public boolean hideWhenGuiOpen = false;
    public String fpsMode = "current";
    public int fpsUpdateInterval = 500;
    public boolean fpsShowLabel = true;
    public String fpsColorThresholds = "30,60";
    public int fpsDecimals;
    public String cpsButtons = "both";
    public int cpsWindowMs = 1000;
    public boolean cpsShowLabels = true;
    public int coordinateDecimals = 1;
    public boolean coordinatesNetherConversion;
    public String coordinateLayout = "xyz";
    public String keystrokesLayout = "classic";
    public boolean keystrokesMouseButtons = true;
    public boolean keystrokesShowCps = true;
    public int keystrokesPressedColor = TidalTheme.ACCENT;
    public boolean keystrokesNoContainerBackground;
    public int pingUpdateInterval = 1000;
    public int pingWarnMs = 150;
    public int pingCriticalMs = 250;
    public String clockFormat = "24h";
    public boolean clockShowSeconds;
    public boolean clockShowDay = true;
    public int dayCounterOffset = 1;
    public boolean dayCounterShowLabel = true;
    public boolean dayCounterZeroBased;
    public String compassFormat = "cardinal";
    public int compassPoints = 16;
    public boolean compassShowMarker = true;
    public String directionFormat = "cardinal";
    public int directionPoints = 16;
    public boolean directionShowDegrees;
    public boolean biomeShowNamespace;
    public boolean biomeCompactName = true;
    public boolean biomeShowDimension;
    public int frameTimeDecimals = 1;
    public int frameTimeSmoothingMs = 250;
    public String frameTimeUnit = "ms";
    public String dimensionFormat = "name";
    public boolean dimensionShowNamespace;
    public boolean dimensionShortName;
    public final List<TidalSetting> settings;
    long nextFpsHudUpdateNanos;
    String cachedFpsHudValue = "";
    public int surfaceGroupId;
    public int intensity = 100;
    public double motionBlurStrength = 45.0;
    public String motionBlurSampleQuality = "medium";
    public double motionBlurSensitivity = 100.0;
    boolean wasDown;
    private static final Set<String> PARTIAL_FEATURES = Set.of(
            "hunger", "saturation",
            "potion_effects");
    private static final Set<String> SERVER_RESTRICTED_FEATURES = Set.of(
            "combo_counter", "last_hit_reach", "hitbox_display", "trajectory_preview",
            "freelook", "totem_pop_counter", "cooldown_timers",
            "armor_durability_warning");

    TidalModule(String id, String name, Group group, boolean implemented) {
        this.id = id;
        this.name = name;
        this.description = switch (id) {
            case "fps" -> "Shows current FPS.";
            case "frame_time" -> "Shows frame time.";
            case "ping" -> "Shows server ping.";
            case "memory_usage" -> "Shows used and maximum Java heap memory.";
            case "now_playing" -> "Shows media playing on this device.";
            case "lyrics" -> "Shows synchronized lyrics for the current media session.";
            case "fullbright" -> "Brightens the world.";
            case "damage_indicators" -> "Shows floating damage numbers above entities that take damage.";
            case "projectile_trail" -> "Draws a smooth trail behind moving projectiles.";
            case "tnt_countdown" -> "Shows the remaining fuse time above primed TNT.";
            case "last_death" -> "Shows the coordinates where you last died.";
            case "ddrop_beam" -> "Shows rarity-colored beams above dropped items.";
            case "view_bobbing" -> "Disables view bobbing.";
            case "motion_blur" -> "Blurs the 3D world using camera motion; HUD and GUI stay sharp.";
            case "server_address" -> "Shows the connected multiplayer server address.";
            case "resource_pack_display" -> "Shows the names of currently selected resource packs.";
            case "player_count" -> "Shows the number of online players reported by the server.";
            case "session_timer" -> "Shows elapsed time in the current world session.";
            case "coordinates" -> "Shows the player's current X, Y, and Z position.";
            case "direction" -> "Shows the cardinal direction the player is facing.";
            case "yaw_pitch" -> "Shows the player's camera yaw and pitch.";
            case "compass" -> "Shows the player's current compass heading.";
            case "dimension" -> "Shows the current dimension identifier.";
            case "movement_speed" -> "Shows horizontal movement speed.";
            case "biome" -> "Shows the biome at the player's current position.";
            case "in_game_clock" -> "Shows the current Minecraft world time.";
            case "real_world_clock" -> "Shows the local system time.";
            case "day_counter" -> "Shows the current Minecraft world day.";
            case "health" -> "Shows current and maximum player health.";
            case "absorption" -> "Shows the player's current absorption health.";
            case "hunger" -> "Shows the player's current hunger level.";
            case "saturation" -> "Shows the player's current saturation level.";
            case "combined_hunger" -> "Shows hunger and saturation together.";
            case "xp_level" -> "Shows XP level and progress.";
            case "armor_status" ->
                    "Lists each equipped armor piece and its remaining durability.";
            case "armor_durability" ->
                    "Shows durability bars for every equipped armor piece.";
            case "armor_durability_warning" ->
                    "Warns when an equipped armor piece reaches the configured durability threshold.";
            case "potion_effects" -> "Shows the number of active status effects.";
            case "potion_timers" -> "Shows active effects and remaining time.";
            case "held_item" -> "Shows the selected hotbar item and stack count.";
            case "item_durability" -> "Shows remaining durability for the held damageable item.";
            case "totem_counter" -> "Counts totems in the main inventory and offhand.";
            case "arrow_counter" -> "Counts arrows, spectral arrows, and tipped arrows in inventory.";
            case "ender_pearl_counter" -> "Counts ender pearls in the player's inventory.";
            case "golden_apple_counter" -> "Counts regular and enchanted golden apples in inventory.";
            case "cps" -> "Shows left and right clicks per second.";
            case "keystrokes" -> "Shows movement keys and mouse buttons.";
            case "toggle_sprint" -> "Holds sprint while enabled.";
            case "toggle_sneak" -> "Holds the sneak input while enabled.";
            case "zoom" -> "Narrows the camera view while enabled.";
            case "hud_layout_profiles" -> "Manage layout presets in the HUD editor.";
            default -> "";
        };
        this.group = group;
        this.category = switch (id) {
            case "combo_counter", "last_hit_reach", "hitbox_display", "trajectory_preview",
                    "totem_pop_counter", "cooldown_timers", "armor_durability_warning",
                    "damage_indicators", "projectile_trail", "tnt_countdown" ->
                    Category.PVP;
            default -> switch (group) {
                case HUD -> Category.HUD;
                case COMBAT -> Category.PVP;
                case MOVEMENT -> Category.MOVEMENT;
                case VISUAL -> Category.VISUALS;
                case INVENTORY -> Category.INVENTORY;
                default -> Category.UTILITY;
            };
        };
        this.implemented = implemented;
        this.serverRestricted = SERVER_RESTRICTED_FEATURES.contains(id);
        this.status = !implemented ? Status.PLANNED
                : PARTIAL_FEATURES.contains(id) ? Status.PARTIAL : Status.IMPLEMENTED;
        this.settings = TidalSettings.forModule(this);
    }

    TidalSetting setting(String id) {
        for (TidalSetting setting : settings) {
            if (setting.id.equals(id)) return setting;
        }
        return null;
    }

    public boolean blockedByServerSafeMode() {
        if (!serverRestricted || !TidalConfig.serverSafeMode) return false;
        Minecraft client = Minecraft.getInstance();
        return client.level != null && !client.hasSingleplayerServer();
    }
}
