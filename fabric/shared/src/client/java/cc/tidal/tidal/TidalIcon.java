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

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Every Tidal icon. The Lucide name and the committed PNGs are declared in
 * tools/icons.json and tools/build_icons.mjs; verifyIcons keeps them in sync.
 */
public enum TidalIcon {
    ABSORPTION,
    ALERT,
    ANTIALIASING,
    AUDIO,
    BACKUP,
    ARMOR_DURABILITY,
    ARMOR_DURABILITY_WARNING,
    ARMOR_STATUS,
    ARROW_BACK,
    ARROW_COUNTER,
    ARROW_FORWARD,
    BIOME,
    BLOCK,
    CHECK,
    CHEVRON_DOWN,
    CHEVRON_LEFT,
    CHEVRON_RIGHT,
    CHEVRON_UP,
    CLOSE,
    CLOSET,
    COLOR,
    COMBINED_CPS,
    COMBINED_HUNGER,
    COMPASS,
    COPY,
    COORDINATES,
    DAMAGE_INDICATORS,
    DAY_COUNTER,
    DELETE,
    DIMENSION,
    DIRECTION,
    DRAG_HANDLE,
    DROP_BEAM,
    EFFECTS,
    EYE,
    EYE_OFF,
    FPS_BOOST,
    FRAME_TIME,
    FULLBRIGHT,
    GRID_SNAP,
    GROUP,
    EMOTE_HI,
    EMOTE_REST,
    EMOTE_RUN,
    EMOTE_SALUTE,
    EMOTE_WAVE,
    HEALTH,
    HELD_ITEM,
    HUNGER,
    ICON_CLOSE,
    ICON_COSMETICS,
    ICON_FEATURES,
    ICON_LANGUAGE,
    ICON_OPTIONS,
    ICON_PROFILE,
    INFO,
    INGAME_CLOCK,
    ITEM_DURABILITY,
    KEYSTROKES,
    LAST_DEATH,
    LEFT_CPS,
    LOCK,
    LYRICS,
    MEMORY_USAGE,
    MESSAGE,
    MINUS,
    MOTION_BLUR,
    CPS,
    FPS,
    MOVEMENT_SPEED,
    MULTIPLAYER,
    NAV_FRAMEGEN,
    NAV_HUD_EDITOR,
    NAV_KEYBINDS,
    NAV_MODS,
    NAV_MODULES,
    NAV_SETTINGS,
    NAV_SOCIALS,
    NAV_VISUALS,
    NOW_PLAYING,
    PING,
    PLAYER_COUNT,
    PLUS,
    POTION_EFFECTS,
    POTION_TIMERS,
    PROJECTILE_TRAIL,
    QUIT,
    REAL_WORLD_CLOCK,
    REFRESH,
    REMOVE_FRIEND,
    RESET,
    RESIZE,
    RESOURCE_PACK_DISPLAY,
    RIGHT_CPS,
    SATURATION,
    SEARCH,
    SERVER_ADDRESS,
    SESSION_TIMER,
    SINGLEPLAYER,
    STAR,
    TOGGLE_SNEAK,
    TOGGLE_SPRINT,
    TNT_COUNTDOWN,
    TOTEM_COUNTER,
    VIEW_BOBBING,
    XP_LEVEL,
    YAW_PITCH,
    ZOOM;

    public static final int[] SIZES = {32, 48, 64, 96};

    private static final TidalIcon[] VALUES = values();
    private static final Map<String, TidalIcon> BY_NORMALIZED_NAME = new HashMap<>();
    private static final Map<String, TidalIcon> ALIASES = aliasMap();

    private static Map<String, TidalIcon> aliasMap() {
        Map<String, TidalIcon> aliases = new HashMap<>();
        aliases.put("ddropbeam", DROP_BEAM);
        aliases.put("keybind", NAV_KEYBINDS);
        aliases.put("navkeybinds", NAV_KEYBINDS);
        aliases.put("expand", PLUS);
        aliases.put("add", PLUS);
        aliases.put("collapse", MINUS);
        aliases.put("delete", DELETE);
        aliases.put("restoredefaults", RESET);
        aliases.put("settings", NAV_SETTINGS);
        aliases.put("settingsgear", NAV_SETTINGS);
        aliases.put("navpreferences", NAV_SETTINGS);
        aliases.put("prefappearance", COLOR);
        aliases.put("prefgraphics", MOTION_BLUR);
        aliases.put("preftypography", MESSAGE);
        aliases.put("prefinput", NAV_KEYBINDS);
        aliases.put("prefadvanced", ICON_OPTIONS);
        aliases.put("hidden", EYE_OFF);
        aliases.put("visibility", EYE);
        aliases.put("lock", LOCK);
        aliases.put("unlock", LOCK);
        aliases.put("hudlock", LOCK);
        aliases.put("hudgroupmerge", GROUP);
        aliases.put("hudposition", NAV_HUD_EDITOR);
        aliases.put("navedithud", NAV_HUD_EDITOR);
        aliases.put("hudreset", RESET);
        aliases.put("up", CHEVRON_UP);
        aliases.put("chevronup", CHEVRON_UP);
        aliases.put("down", CHEVRON_DOWN);
        aliases.put("chevrondown", CHEVRON_DOWN);
        aliases.put("left", CHEVRON_LEFT);
        aliases.put("back", ARROW_BACK);
        aliases.put("arrowback", ARROW_BACK);
        aliases.put("right", CHEVRON_RIGHT);
        aliases.put("forward", ARROW_FORWARD);
        aliases.put("arrowforward", ARROW_FORWARD);
        aliases.put("warning", ALERT);
        aliases.put("success", CHECK);
        aliases.put("select", CHECK);
        aliases.put("navmods", NAV_MODS);
        aliases.put("navthemes", NAV_VISUALS);
        aliases.put("navprofiles", ICON_PROFILE);
        aliases.put("fpsboost", FPS_BOOST);
        return Map.copyOf(aliases);
    }

    static {
        for (TidalIcon icon : VALUES) {
            BY_NORMALIZED_NAME.put(normalize(icon.name()), icon);
        }
    }

    /** The largest committed PNG that is not larger than the physical target. */
    public int bestSize(int physicalTarget) {
        int chosen = SIZES[0];
        for (int size : SIZES) {
            if (size >= physicalTarget) return size;
            chosen = size;
        }
        return chosen;
    }

    public String texturePath(int size) {
        return "tidal:icons/lucide/" + name().toLowerCase(Locale.ROOT) + "_" + size;
    }

    /** Resolves legacy asset names such as {@code icons/ui/nav_modules}. */
    public static TidalIcon byLegacyName(String path) {
        if (path == null) return null;
        int slash = path.lastIndexOf('/');
        String key = normalize(slash >= 0 ? path.substring(slash + 1) : path);
        TidalIcon alias = ALIASES.get(key);
        return alias != null ? alias : BY_NORMALIZED_NAME.get(key);
    }

    /** Resolves a module id such as {@code armor_durability_warning}. */
    public static TidalIcon byModuleId(String moduleId) {
        if (moduleId == null) return null;
        String normalized = normalize(moduleId);
        TidalIcon alias = ALIASES.get(normalized);
        return alias != null ? alias : BY_NORMALIZED_NAME.get(normalized);
    }

    private static String normalize(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character >= 'A' && character <= 'Z') {
                result.append((char) (character + ('a' - 'A')));
            } else if (character >= 'a' && character <= 'z'
                    || character >= '0' && character <= '9') {
                result.append(character);
            }
        }
        return result.toString();
    }
}
