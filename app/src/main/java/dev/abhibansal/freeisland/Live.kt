package dev.abhibansal.freeisland

import android.app.Notification
import android.app.PendingIntent
import android.graphics.Bitmap
import android.graphics.drawable.Drawable

/** What the island can show, highest priority wins the capsule. */
enum class Kind(val priority: Int, val popup: Boolean = false) {
    CALL(100),
    /** A ringing alarm or timer: opens expanded with its Snooze / Stop buttons. */
    ALARM(95),
    NOTIF(90, popup = true),
    /** One-off system event (charging, ringer, Bluetooth): shows for a few seconds. */
    EVENT(85, popup = true),
    /** System state that lasts until it changes, like the flashlight being on. */
    STATUS(85),
    NAV(80),
    /** Ongoing Live Update, requested or promoted: rides, deliveries, flights. */
    LIVE(75),
    TIMER(70), MEDIA(60), PROGRESS(50),
    /** An ongoing notification from an app the user listed under "Also show ongoing from". */
    ONGOING(40)
}

/** How a notification may appear on a locked phone, following Android's lock screen rules. */
enum class Lockscreen { SHOW, REDACT, HIDE }

/** One thing happening right now: a call, a song, a timer, a new message. */
data class Live(
    val key: String,
    val kind: Kind,
    val pkg: String,
    val icon: Drawable?,
    val title: CharSequence,
    val text: CharSequence? = null,
    /** Short text for the right side of the capsule. */
    val badge: CharSequence? = null,
    val art: Bitmap? = null,
    val chronoBase: Long = 0L,
    val countDown: Boolean = false,
    val progress: Int = -1,
    val progressMax: Int = 0,
    val indeterminate: Boolean = false,
    val actions: List<Notification.Action> = emptyList(),
    val contentIntent: PendingIntent? = null,
    val accent: Int? = null,
    /** Notification key, so the island can dismiss it. */
    val sbnKey: String? = null,
    val lockscreen: Lockscreen = Lockscreen.SHOW,
    /** Shown instead of title, text and icon when [lockscreen] is REDACT. */
    val publicTitle: CharSequence? = null,
    val publicText: CharSequence? = null,
    /** The app's own icon, not a contact photo or picture from the notification. */
    val publicIcon: Drawable? = null,
    /** Android already shows this item as a status bar chip, left of the camera. */
    val promoted: Boolean = false,
    /** Android shows its own heads-up banner for this, with its own buttons. */
    val banner: Boolean = false,
    // Music only
    val playing: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    /** SystemClock.elapsedRealtime() when positionMs was true. */
    val positionAt: Long = 0L,
    val speed: Float = 1f,
) {
    /** What a locked phone may show: no private text, and no buttons except a call's or alarm's. */
    fun onLockscreen(): Live {
        val urgent = kind == Kind.CALL || kind == Kind.ALARM
        // Redaction applies to urgent Lives too; only their permitted buttons survive.
        if (lockscreen == Lockscreen.REDACT) return copy(
            title = publicTitle ?: pkg, text = null, badge = null, icon = publicIcon, art = null,
            accent = null, chronoBase = 0L, progress = -1, progressMax = 0, indeterminate = false,
            actions = if (urgent) actions else emptyList(), sbnKey = null,
        )
        return if (urgent) this else copy(actions = emptyList(), sbnKey = null)
    }

    /**
     * Whether the icon is a one-colour glyph to draw in the Accent. Redacted, the icon is the app's own, and a tint
     * would flatten it to a disc.
     */
    val glyph get() = (kind == Kind.EVENT || kind == Kind.TIMER) && (icon == null || icon !== publicIcon)

    /** What TalkBack reads for the capsule: the title, then what its right side shows. [now] is wall-clock ms. */
    fun spoken(now: Long): String {
        val detail = when {
            kind == Kind.MEDIA -> if (playing) "playing" else "paused"
            chronoBase > 0 -> if (countDown) "${fmt((chronoBase - now).coerceAtLeast(0))} left" else fmt((now - chronoBase).coerceAtLeast(0))
            kind == Kind.PROGRESS && (indeterminate || progressMax <= 0) -> "in progress"
            else -> badge?.toString()?.takeIf { it.isNotBlank() && it != title.toString() }
        }
        return listOfNotNull(title.toString(), detail).joinToString(", ")
    }

    fun positionNow(): Long {
        if (!playing) return positionMs
        val p = positionMs + ((android.os.SystemClock.elapsedRealtime() - positionAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p
    }
}

/** The capsule's percent badge, or null without a max. */
fun percent(progress: Int, max: Int): String? =
    if (max > 0) "${(progress.toLong() * 100 / max).coerceIn(0, 100)}%" else null
