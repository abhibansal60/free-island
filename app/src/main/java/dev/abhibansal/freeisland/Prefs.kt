package dev.abhibansal.freeisland

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import androidx.preference.PreferenceManager

class Prefs(private val context: Context) {
    val sp: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    private fun b(key: String, def: Boolean) = sp.getBoolean(key, def)
    private fun i(key: String, def: Int) = sp.getInt(key, def)
    private fun s(key: String, def: String) = sp.getString(key, def) ?: def

    val height get() = i("height", 34)
    val side get() = i("side", 50)
    val gap get() = i("gap", 28)
    val offsetX get() = i("offset_x", 100) - 100
    val offsetY get() = i("offset_y", 50) - 50
    val maxWidth get() = i("max_width", 94)
    val maxLines get() = i("max_lines", 4)
    /** "wallpaper" is a dark tone of Android's wallpaper palette: opaque, so the Pill still hides the camera. */
    val bg get() = s("bg", "#FF000000").let { v ->
        if (v == BG_WALLPAPER) context.getColor(android.R.color.system_accent1_900)
        else runCatching { v.toColorInt() }.getOrDefault(Color.BLACK)
    }
    val accentArt get() = b("accent_art", true)
    val visualizer get() = b("visualizer", true)
    val cardRadius get() = i("card_radius", 30).coerceIn(12, 40)
    val smoothMorph get() = s("morph", "spring") == "smooth"
    val hideSensitive get() = b("hide_sensitive", false)
    val showIdle get() = b("show_idle", true)
    val led get() = b("led", true)
    val sideBubble get() = b("side_bubble", true)
    // Reading the old boolean preserves existing installs without silently opting anyone into motion.
    val border get() = s("border", if (b("outline", false)) "outline" else "off")
    val popupExpanded get() = s("popup_style", "compact") == "expanded"
    val popupMs get() = i("popup_secs", 5) * 1000L
    val doubleTap get() = s("double_tap", "playpause")
    val longPress get() = s("long_press", "open")
    val haptics get() = b("haptics", true)
    val lockscreen get() = b("lockscreen", true)
    val hideLandscape get() = b("hide_landscape", true)
    val hideFullscreen get() = b("hide_fullscreen", true)
    val quietDriving get() = b("quiet_driving", true)
    val notifs get() = b("f_notifs", true)
    val media get() = b("f_media", true)
    val keepPaused get() = b("f_paused", false)
    val musicOnLock get() = b("f_media_lock", true)
    val calls get() = b("f_calls", true)
    val timers get() = b("f_timers", true)
    val nav get() = b("f_nav", true)
    val progress get() = b("f_progress", true)
    val charging get() = b("f_charging", true)
    val ringer get() = b("f_ringer", true)
    val bluetooth get() = b("f_bt", true)
    val flash get() = b("f_flash", true)
    val alarms get() = b("f_alarms", true)

    fun islandSettings() = IslandSettings(popupExpanded, popupMs, showIdle, led, musicOnLock, sideBubble)

    fun classifySettings() = ClassifySettings(
        notifs = notifs, calls = calls, timers = timers, nav = nav, progress = progress,
        alarms = alarms, blocked = apps(APPS_BLOCK), ongoingApps = apps(APPS_ONGOING),
    )

    fun apps(key: String): Set<String> = sp.getStringSet(key, emptySet()) ?: emptySet()
    fun setApps(key: String, value: Set<String>) = sp.edit { putStringSet(key, value) }

    companion object {
        const val BG_WALLPAPER = "wallpaper"
        const val APPS_BLOCK = "apps_block"
        const val APPS_ONGOING = "apps_ongoing"
        const val APPS_HIDE = "apps_hide"
        const val APPS_SHORTCUTS = "apps_shortcuts"
    }
}
