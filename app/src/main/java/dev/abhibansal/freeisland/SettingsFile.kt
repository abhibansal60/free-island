package dev.abhibansal.freeisland

import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

/** The settings file a user saves and loads: a plain properties file, one `key=type:value` line each. */
fun writeSettings(prefs: Map<String, *>): String {
    val p = Properties()
    prefs.forEach { (k, v) ->
        when (v) {
            is Boolean -> p["$k"] = "b:$v"
            is Int -> p["$k"] = "i:$v"
            is String -> p["$k"] = "s:$v"
            is Set<*> -> p["$k"] = "set:" + v.joinToString(",")
        }
    }
    return StringWriter().also { p.store(it, "Free Island settings") }.toString()
}

/**
 * Settings from a file the user picked. Only a known setting with its own type, and a number inside its slider,
 * is taken: a wrong type stored under a real key would crash the island and this screen on every start.
 */
fun readSettings(text: String): Map<String, Any> {
    val p = Properties().apply { runCatching { load(StringReader(text)) } }
    return p.stringPropertyNames().mapNotNull { k ->
        val (type, value) = p.getProperty(k).split(":", limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        when {
            k in SWITCHES -> value.takeIf { type == "b" }?.toBooleanStrictOrNull()
            k in SLIDERS -> value.takeIf { type == "i" }?.toIntOrNull()?.takeIf { it in SLIDERS.getValue(k) }
            k in CHOICES -> value.takeIf { type == "s" }
            k in APP_LISTS -> value.takeIf { type == "set" }?.split(",")?.filter { it.isNotBlank() }?.toSet()
            else -> null
        }?.let { k to it }
    }.toMap()
}

// Mirrors res/xml/prefs.xml; SettingsFileTest fails when a setting there is missing here.
private val SWITCHES = setOf(
    "accent_art", "visualizer", "show_idle", "side_bubble", "led", "haptics", "lockscreen", "hide_landscape",
    "hide_fullscreen", "quiet_driving", "hide_sensitive", "f_notifs", "f_media", "f_paused", "f_media_lock",
    "f_calls", "f_alarms", "f_timers", "f_nav", "f_progress", "f_charging", "f_ringer", "f_bt", "f_flash",
    "outline", // replaced by "border"; older installs still carry it
)
private val SLIDERS = mapOf(
    "height" to 20..60, "side" to 30..160, "gap" to 0..80, "offset_x" to 0..200, "offset_y" to 0..150,
    "max_width" to 50..100, "max_lines" to 1..12, "card_radius" to 12..40, "popup_secs" to 2..15,
)
private val CHOICES = setOf("bg", "morph", "border", "popup_style", "double_tap", "long_press")
private val APP_LISTS = setOf(Prefs.APPS_BLOCK, Prefs.APPS_ONGOING, Prefs.APPS_HIDE, Prefs.APPS_SHORTCUTS)
