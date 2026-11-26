package dev.tidal.graphine.draw

/** Shared semantic icon paths used by the Minecraft adapters. */
object SvgIconRegistry {
    private val paths = mapOf(
        "nav_modules" to "icons/ui/nav_modules",
        "cat_all" to "icons/ui/nav_modules",
        "nav_hud" to "tidal/ui/nav_edit_hud",
        "nav_hud_editor" to "tidal/ui/nav_edit_hud",
        "nav_edit_hud" to "tidal/ui/nav_edit_hud",
        "hud_edit" to "tidal/ui/nav_edit_hud",
        "cat_hud" to "tidal/ui/nav_edit_hud",
        "nav_mods" to "tidal/ui/nav_mods",
        "nav_settings" to "tidal/ui/nav_preferences",
        "nav_preferences" to "tidal/ui/nav_preferences",
        "nav_profiles" to "tidal/ui/nav_profiles",
        "profile" to "tidal/ui/nav_profiles",
        "friend" to "tidal/ui/nav_profiles",
        "friends" to "tidal/ui/nav_profiles",
        "social" to "tidal/actions/project_page",
        "socials" to "tidal/actions/project_page",
        "nav_keybinds" to "tidal/ui/nav_keybinds",
        "keybind" to "tidal/ui/nav_keybinds",
        "nav_themes" to "tidal/ui/nav_themes",
        "appearance" to "tidal/ui/nav_themes",
        "cat_visuals" to "tidal/ui/nav_themes",
        "hud_lock" to "tidal/ui/hud_lock",
        "lock" to "tidal/ui/hud_lock",
        "unlock" to "tidal/ui/hud_lock",
        "hud_reset" to "tidal/ui/hud_reset",
        "reset" to "tidal/ui/hud_reset",
        "hud_group_merge" to "tidal/ui/hud_group_merge",
        "merge" to "tidal/ui/hud_group_merge",
        "search" to "tidal/ui/search",
        "settings" to "tidal/ui/settings_gear",
        "settings_gear" to "tidal/ui/settings_gear",
        "general" to "tidal/ui/settings_gear",
        "edit" to "tidal/ui/settings_gear",
        "close" to "tidal/ui/close",
        "delete" to "tidal/ui/close",
        "arrow_back" to "tidal/ui/arrow_back",
        "back" to "tidal/ui/arrow_back",
        "left" to "tidal/ui/arrow_back",
        "arrow_forward" to "tidal/ui/arrow_forward",
        "forward" to "tidal/ui/arrow_forward",
        "right" to "tidal/ui/arrow_forward",
        "chevron_down" to "tidal/ui/chevron_down",
        "chevron_left" to "icons/ui/chevron_left",
        "chevron_right" to "icons/ui/chevron_right",
        "chevron_up" to "icons/ui/chevron_up",
        "down" to "tidal/ui/chevron_down",
        "up" to "icons/ui/chevron_up",
        "success" to "icons/ui/check",
        "check" to "icons/ui/check",
        "select" to "icons/ui/check",
        "warning" to "icons/ui/info",
        "info" to "icons/ui/info",
        "hidden" to "icons/ui/eye_off",
        "eye_off" to "icons/ui/eye_off",
        "visibility" to "icons/ui/eye",
        "eye" to "icons/ui/eye",
        "grid_snap" to "icons/ui/grid_snap",
        "resize" to "icons/ui/resize",
        "color" to "icons/ui/color",
        "group" to "icons/ui/group",
        "star" to "icons/ui/star",
        "plus" to "icons/ui/plus",
        "expand" to "icons/ui/plus",
        "add" to "icons/ui/plus",
        "collapse" to "icons/ui/minus",
        "minus" to "icons/ui/minus",
        "hud-position" to "tidal/ui/nav_edit_hud",
        "notification_bell" to "icons/ui/notification_bell",
        "fps_boost" to "tidal/modules/gameplay/fps_boost",
        "cat_combat" to "tidal/modules/gameplay/custom_crosshair",
        "cat_player" to "tidal/modules/hud/health",
        "cat_world" to "tidal/modules/hud/coordinates",
        "cat_movement" to "tidal/modules/gameplay/toggle_sprint",
        "cat_performance" to "tidal/modules/hud/fps",
        "pref_appearance" to "tidal/ui/pref_appearance",
        "pref_graphics" to "tidal/ui/pref_graphics",
        "pref_typography" to "tidal/ui/pref_typography",
        "pref_input" to "tidal/ui/pref_input",
        "pref_advanced" to "tidal/ui/pref_advanced",
        "pref_controls" to "tidal/ui/nav_keybinds",
        "controls" to "tidal/ui/nav_keybinds",
        "pref_general" to "tidal/ui/settings_gear"
    )

    @JvmStatic
    fun resolve(iconId: String?): String? {
        if (iconId.isNullOrBlank()) return null
        val key = iconId.trim()
        if ('/' in key) return key.removeSuffix(".svg")

        val normalized = key.lowercase()
        return paths[normalized]
            ?: if (normalized.startsWith("action_")) {
                "tidal/actions/${normalized.removePrefix("action_")}"
            } else if (normalized.startsWith("pref_")) {
                "tidal/ui/$normalized"
            } else {
                null
            }
    }
}
