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

    public final String id;
    public final String name;
    public final String description;
    public final Group group;
    public final boolean implemented;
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
    public int surfaceGroupId;
    public int intensity = 100;
    boolean wasDown;
    private static final Set<String> PARTIAL_FEATURES = Set.of(
            "armor_status", "armor_durability", "hunger", "saturation",
            "potion_effects");

    TidalModule(String id, String name, Group group, boolean implemented) {
        this.id = id;
        this.name = name;
        this.description = switch (id) {
            case "fps" -> "Shows current FPS.";
            case "frame_time" -> "Shows frame time.";
            case "ping" -> "Shows server ping.";
            case "memory_usage" -> "Shows used and maximum Java heap memory.";
            case "fullbright" -> "Brightens the world.";
            case "ddrop_beam" -> "Shows rarity-colored beams above dropped items.";
            case "custom_crosshair" -> "Replaces the vanilla crosshair.";
            case "view_bobbing" -> "Disables view bobbing.";
            case "server_address" -> "Shows the connected multiplayer server address.";
            case "resource_pack_display" -> "Shows the names of currently selected resource packs.";
            case "player_count" -> "Shows the number of online players reported by the server.";
            case "session_timer" -> "Shows elapsed time in the current world session.";
            case "playtime_tracker" -> "Planned.";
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
            case "armor_status" -> "Shows the player's total equipped armor points.";
            case "armor_durability" -> "Shows the lowest remaining durability among worn armor pieces.";
            case "potion_effects" -> "Shows the number of active status effects.";
            case "potion_timers" -> "Shows active effects and remaining time.";
            case "held_item" -> "Shows the selected hotbar item and stack count.";
            case "item_durability" -> "Shows remaining durability for the held damageable item.";
            case "totem_counter" -> "Counts totems in the main inventory and offhand.";
            case "arrow_counter" -> "Counts arrows, spectral arrows, and tipped arrows in inventory.";
            case "ender_pearl_counter" -> "Counts ender pearls in the player's inventory.";
            case "golden_apple_counter" -> "Counts regular and enchanted golden apples in inventory.";
            case "inventory_preview" -> "Planned.";
            case "item_counter" -> "Planned.";
            case "entity_counter" -> "Planned.";
            case "fps_graph" -> "Planned.";
            case "cps" -> "Shows left and right clicks per second.";
            case "keystrokes" -> "Shows movement keys and mouse buttons.";
            case "mouse_buttons" -> "Planned.";
            case "mouse_trail" -> "Planned.";
            case "combo_counter" -> "Planned.";
            case "last_hit_reach" -> "Planned.";
            case "block_placement_counter" -> "Planned.";
            case "jump_reset_indicator" -> "Planned.";
            case "toggle_sprint" -> "Holds sprint while enabled.";
            case "toggle_sneak" -> "Holds the sneak input while enabled.";
            case "zoom" -> "Narrows the camera view while enabled.";
            case "custom_zoom" -> "Planned.";
            case "fov_adjustment" -> "Planned.";
            case "freelook" -> "Planned.";
            case "perspective_toggle" -> "Planned.";
            case "auto_jump_toggle" -> "Planned.";
            case "sprint_key_customization" -> "Planned.";
            case "input_display_settings" -> "Planned.";
            case "crosshair_color" -> "Planned.";
            case "crosshair_size" -> "Planned.";
            case "crosshair_gap_thickness" -> "Planned.";
            case "camera_shake" -> "Planned.";
            case "hand_animations" -> "Planned.";
            case "weather_visibility" -> "Planned.";
            case "particle_density" -> "Planned.";
            case "inventory_sorting" -> "Planned.";
            case "item_reference" -> "Planned.";
            case "recipe_lookup" -> "Planned.";
            case "item_usage_lookup" -> "Planned.";
            case "shulker_preview" -> "Planned.";
            case "container_search" -> "Planned.";
            case "durability_warnings" -> "Planned.";
            case "potion_reminder" -> "Planned.";
            case "copy_coordinates" -> "Planned.";
            case "server_information" -> "Planned.";
            case "screenshot_manager" -> "Planned.";
            case "screenshot_folder" -> "Planned.";
            case "session_statistics" -> "Planned.";
            case "mod_list_search" -> "Planned.";
            case "keybind_manager" -> "Planned.";
            case "configuration_profiles" -> "Planned.";
            case "hud_layout_profiles" -> "Manage layout presets in the HUD editor.";
            case "reset_settings" -> "Planned.";
            case "crash_log_viewer" -> "Planned.";
            default -> "Planned.";
        };
        this.group = group;
        this.implemented = implemented;
        this.status = !implemented ? Status.PLANNED
                : PARTIAL_FEATURES.contains(id) ? Status.PARTIAL : Status.IMPLEMENTED;
    }
}
