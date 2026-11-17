package dev.abhibansal.freeisland

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette

/** Accent colours from album art and app icons, readable on the black pill. */
class Accents {
    private val cache = LruCache<String, Int>(64)

    fun of(live: Live): Int? {
        // Album art for music, keyed by song: bitmaps arrive as new objects with every update. Everything else
        // takes the app's own icon, keyed by app, so a chat app's first contact photo doesn't colour it for good.
        val art = live.art?.takeIf { live.kind == Kind.MEDIA }
        val id = if (art != null) "${live.pkg}/${live.title}" else live.pkg
        cache.get(id)?.let { return it }
        val src: Bitmap = art ?: (live.publicIcon ?: live.icon)?.let { iconBitmap(it) } ?: return null
        // Palette reads pixels, which hardware bitmaps (Glide, Coil album art) don't allow.
        val bmp = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) ?: return null else src
        val p = runCatching { Palette.from(bmp).maximumColorCount(12).generate() }.getOrNull() ?: return null
        val c = p.getVibrantColor(p.getLightVibrantColor(p.getDominantColor(Color.WHITE)))
        // Keep the accent readable on a black pill: lighten until text contrast is at least 4.5:1.
        // Lightness alone isn't enough, since blue at 55% lightness is still dark.
        val hsl = FloatArray(3).also { ColorUtils.colorToHSL(c or 0xFF000000.toInt(), it) }
        var out = ColorUtils.HSLToColor(hsl)
        while (ColorUtils.calculateContrast(out, Color.BLACK) < 4.5 && hsl[2] < 1f) {
            hsl[2] = minOf(1f, hsl[2] + 0.05f)
            out = ColorUtils.HSLToColor(hsl)
        }
        return out.also { cache.put(id, it) }
    }

    private fun iconBitmap(d: Drawable) = runCatching { d.toBitmap(64, 64) }.getOrNull()
}

/** The colour [live] is drawn in on the island, raised until it reads on the background [bg]. */
fun accentColor(live: Live?, locked: Boolean, accentArt: Boolean, bg: Int): Int {
    var color = when {
    live == null || locked && live.lockscreen == Lockscreen.REDACT -> Color.WHITE
    live.kind == Kind.CALL -> IslandView.GREEN
    live.kind == Kind.TIMER || live.kind == Kind.ALARM -> IslandView.ORANGE
    accentArt && live.accent != null -> live.accent
    else -> Color.WHITE
    }
    // Album-art accents were normalized against black; settings also permit other dark backgrounds.
    val source = color
    for (step in 1..20) {
        if (ColorUtils.calculateContrast(color, bg) >= 4.5) break
        color = ColorUtils.blendARGB(source, Color.WHITE, step / 20f)
    }
    return color
}
