package dev.abhibansal.freeisland

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.util.TypedValue
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.EditText
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.toDrawable

/** View factories shared by the island's compact and expanded layouts. */
class Widgets(private val context: Context) {
    companion object { const val CARD_PADDING_DP = 16 }

    /** Space inside the card: every control layout uses the same padding and width calculation. */
    fun contentWidth() = context.resources.displayMetrics.widthPixels * Prefs(context).maxWidth / 100 - px(CARD_PADDING_DP) * 2

    /** Density is read each time, so a Display size change applies without restarting the service. */
    fun px(v: Number) = (v.toFloat() * context.resources.displayMetrics.density).toInt()

    /** Fills the compact capsule; returns how much wider than the side width the text needs (0 when it fits). */
    fun compact(compact: FrameLayout, live: Live, h: Int, accent: Int, prefs: Prefs, showIcon: Boolean = true, redacted: Boolean = false): Int {
        val iconSize = (h * 0.7f).toInt()
        val pad = (h - iconSize) / 2 + px(2)
        val left = capsuleIcon(live, iconSize, accent)
        if (showIcon) compact.addView(left, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = pad })

        // Android's chip left of the camera already shows the status (time, "Working"); the island names what it is.
        val right: View = if (!showIcon || redacted) label(live.title, Color.WHITE, 12f) else when (live.kind) {
            Kind.MEDIA -> if (prefs.visualizer) Equalizer(context).apply { color = accent; playing = live.playing }
                else ImageView(context).apply { setImageResource(if (live.playing) R.drawable.ic_pause else R.drawable.ic_play); imageTintList = ColorStateList.valueOf(accent) }
            // A ringing call has no timer yet: name the caller rather than leave the capsule blank.
            Kind.CALL -> if (live.chronoBase > 0) chrono(live, accent, 13f) else label(live.badge ?: live.title, accent, 13f)
            Kind.TIMER -> if (live.chronoBase > 0) chrono(live, accent, 13f) else label(live.badge ?: "", accent, 13f)
            Kind.PROGRESS -> if (live.indeterminate || live.progressMax <= 0)
                ProgressBar(context, null, android.R.attr.progressBarStyle).apply {
                    isIndeterminate = true
                    indeterminateTintList = ColorStateList.valueOf(accent)
                }
            else label(live.badge ?: "", accent, 13f)
            else -> label(live.badge ?: live.title, if (live.kind == Kind.NOTIF) Color.WHITE else accent, 12f)
        }
        val rw = if (!redacted && showIcon && live.kind == Kind.MEDIA && prefs.visualizer) (h * 0.6f).toInt() else FrameLayout.LayoutParams.WRAP_CONTENT
        val rh = if (right is ProgressBar || right is Equalizer || right is ImageView) (h * 0.5f).toInt() else FrameLayout.LayoutParams.WRAP_CONTENT
        val lp = FrameLayout.LayoutParams(if (right is ProgressBar) rh else rw, rh, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = pad + px(2) }
        // With no icon (Android shows its own chip), a short title may widen the capsule a little; longer ones ellipsize.
        val extra = if (!showIcon && right is TextView)
            (right.paint.measureText(right.text.toString()).toInt() + pad + px(6) - px(prefs.side)).coerceIn(0, px(24))
        else 0
        if (right is TextView) {
            // The capsule's size is fixed in dp, so its text may grow only a little with the font size; the card wraps.
            val sp = TypedValue.deriveDimension(TypedValue.COMPLEX_UNIT_SP, right.textSize, context.resources.displayMetrics)
            right.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp * context.resources.configuration.fontScale.coerceAtMost(CAPSULE_FONT_SCALE))
            right.maxWidth = px(prefs.side) + extra - pad - px(4)
        }
        compact.addView(right, lp)
        return extra
    }

    /** A Live's icon as the Capsule and the Side bubble draw it: album art, else its icon, glyphs in the Accent. */
    fun capsuleIcon(live: Live, size: Int, accent: Int) =
        roundImage(live.art?.toDrawable(context.resources) ?: iconFor(live), size, if (live.art != null) px(6) else size / 2).apply {
            if (live.glyph || live.kind == Kind.NAV && live.icon == null) imageTintList = ColorStateList.valueOf(accent)
        }

    fun iconFor(live: Live): Drawable? = live.icon ?: AppCompatResources.getDrawable(context,
        when (live.kind) {
            Kind.TIMER -> R.drawable.ic_timer
            Kind.NAV -> R.drawable.ic_nav
            else -> R.drawable.ic_bell
        }
    )

    /** Quick tiles plus the user's app shortcuts, shown in the Shortcuts panel. */
    fun shortcuts(s: IslandState, tap: (UserIntent) -> Unit): LinearLayout {
        val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val vibrating = context.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL
        val tiles = listOf(
            Triple(R.drawable.ic_shot, "Screenshot", "screenshot"),
            Triple(R.drawable.ic_flash, if (s.flashOn) "Light off" else "Flashlight", "flashlight"),
            Triple(R.drawable.ic_vib, "Vibrate", "ringer"),
            Triple(R.drawable.ic_play, "Music", "music"),
            Triple(R.drawable.ic_volume, context.getString(R.string.volume), "volume").takeUnless { s.locked },
            Triple(R.drawable.ic_scan, "Scan QR", "scan").takeIf { s.canScan },
            Triple(R.drawable.ic_upi_qr, context.getString(R.string.upi_qr_title), MY_UPI_QR)
                .takeIf { s.hasUpiQr && !s.locked },
        ).filterNotNull()
        val contentWidth = contentWidth()
        val fontScale = context.resources.configuration.fontScale.coerceAtLeast(1f)
        val labelPaint = label("", Color.WHITE, 11f).paint
        val longestWord = tiles.maxOf { (_, text, _) -> text.split(' ').maxOf { labelPaint.measureText(it) } }
        val minTile = maxOf(px(48 * fontScale), kotlin.math.ceil(longestWord).toInt() + px(8))
        val maxColumns = ((contentWidth + px(8)) / (minTile + px(8))).coerceIn(1, 3)
        val columns = if (tiles.size == 4 && maxColumns >= 2) 2 else maxColumns
        tiles.chunked(columns).forEachIndexed { row, chunk ->
            val quick = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEachIndexed { i, (icon, text, cmd) ->
                val on = (cmd == "flashlight" && s.flashOn) || (cmd == "ringer" && vibrating)
                val tile = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    minimumHeight = px(48)
                    contentDescription = text
                    setPadding(0, px(10), 0, px(10))
                    background = GradientDrawable().apply { cornerRadius = px(18).toFloat(); setColor(if (on) 0xFFFFFFFF.toInt() else 0x22FFFFFF) }
                    addView(ImageView(context).apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        setImageResource(icon); imageTintList = ColorStateList.valueOf(if (on) Color.BLACK else Color.WHITE)
                    }, LinearLayout.LayoutParams(px(24), px(24)))
                    addView(label(text, if (on) Color.BLACK else Color.WHITE, 11f).apply {
                        gravity = Gravity.CENTER; isSingleLine = false; maxLines = 2
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    })
                    setOnClickListener { tap(UserIntent.Quick(cmd)) }
                    announceAsButton(this)
                }
                quick.addView(tile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = px(8) })
            }
            repeat(columns - chunk.size) { quick.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = px(8) }) }
            panel.addView(quick, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (row > 0) topMargin = px(8)
            })
        }
        if (s.shortcuts.isEmpty()) {
            panel.addView(label("Add app shortcuts in Free Island settings", 0xFFB8B8BD.toInt(), 12f).apply {
                gravity = Gravity.CENTER; isSingleLine = false; setPadding(0, px(12), 0, 0)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            return panel
        }
        // App shortcuts keep their own density; the quick-tile 2×2 arrangement must not halve it.
        // External app names may wrap/ellipsize within two lines; one outlier must not resize every cell.
        val appColumns = ((contentWidth + px(8)) / (px(48 * fontScale) + px(8))).coerceIn(1, 5)
        s.shortcuts.chunked(appColumns).forEach { chunk ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEachIndexed { i, sc ->
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    minimumHeight = px(48)
                    contentDescription = sc.label
                    addView(ImageView(context).apply { setImageDrawable(sc.icon); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(px(44), px(44)))
                    addView(label(sc.label, Color.WHITE, 10f).apply {
                        gravity = Gravity.CENTER; isSingleLine = false; maxLines = 2
                        // Arbitrary app names may ellipsize; the cell announces the complete name.
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    })
                    setOnClickListener { tap(UserIntent.Launch(sc.pkg)) }
                    announceAsButton(this)
                }
                row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = px(8) })
            }
            repeat(appColumns - chunk.size) { row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = px(8) }) }
            panel.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(14) })
        }
        return panel
    }

    /** Reply box and send button. [onSend] gets the trimmed text, never empty. */
    fun replyRow(hint: CharSequence, accent: Int, onSend: (String) -> Unit): Pair<LinearLayout, EditText> {
        val input = EditText(context).apply {
            this.hint = hint
            setTextColor(Color.WHITE); setHintTextColor(0x88FFFFFF.toInt())
            background = GradientDrawable().apply { cornerRadius = px(20).toFloat(); setColor(0x22FFFFFF) }
            setPadding(px(14), px(10), px(14), px(10))
            imeOptions = EditorInfo.IME_ACTION_SEND
            isSingleLine = true
        }
        val send = ImageView(context).apply {
            setImageResource(R.drawable.ic_send); imageTintList = ColorStateList.valueOf(accent)
            contentDescription = "Send reply"
            setPadding(px(10), px(10), px(10), px(10))
        }
        val submit = { input.text.toString().trim().takeIf { it.isNotEmpty() }?.let(onSend) }
        send.setOnClickListener { submit() }
        announceAsButton(send)
        input.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { submit(); true } else false }
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(send, LinearLayout.LayoutParams(px(48), px(48)))
        return row to input
    }

    /** Card buttons in rows of up to three equal columns, as many as the longest word allows, added to [into]. */
    fun chipRows(chips: List<View>, into: LinearLayout) {
        val available = contentWidth()
        val labelPaint = label("", Color.WHITE, 13f).paint
        val longestWord = chips.filterIsInstance<TextView>().maxOf { chip ->
            chip.text.split(' ').maxOf { labelPaint.measureText(it) }
        }
        val minimum = maxOf(px(64 * context.resources.configuration.fontScale.coerceAtLeast(1f)),
            kotlin.math.ceil(longestWord).toInt() + px(20))
        val columns = ((available + px(8)) / (minimum + px(8))).coerceIn(1, 3)
        chips.chunked(columns).forEach { chunk ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEachIndexed { i, chip ->
                row.addView(chip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) marginStart = px(8)
                })
            }
            into.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(14) })
        }
    }

    fun dots(count: Int, index: Int) = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        setPadding(0, px(12), 0, 0)
        repeat(count) { i ->
            addView(View(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (i == index) Color.WHITE else 0x55FFFFFF) }
            }, LinearLayout.LayoutParams(px(6), px(6)).apply { marginStart = px(3); marginEnd = px(3) })
        }
    }

    fun roundImage(d: Drawable?, size: Int, radius: Int) = ImageView(context).apply {
        setImageDrawable(d)
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius.toFloat())
        }
        minimumWidth = size; minimumHeight = size
    }

    /** A card button: at least 48 dp tall, announced as a button. */
    fun chip(text: CharSequence, color: Int, onClick: () -> Unit) = label(text, Color.WHITE, 13f).apply {
        gravity = Gravity.CENTER
        isSingleLine = false; maxLines = 2
        minHeight = px(48)
        setPadding(px(10), px(10), px(10), px(10))
        background = GradientDrawable().apply { cornerRadius = px(24).toFloat(); setColor(color) }
        setOnClickListener { onClick() }
        announceAsButton(this)
    }

    /** TalkBack says "button" only for Button views; chips and tiles are TextViews and layouts. */
    fun announceAsButton(v: View) {
        v.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
    }

    fun label(text: CharSequence, color: Int, sp: Float) = TextView(context).apply {
        this.text = text
        setTextColor(color)
        textSize = sp
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }

    fun chrono(live: Live, color: Int, sp: Float) = Chronometer(context).apply {
        // Notification "when" is wall-clock; Chronometer counts on elapsedRealtime.
        base = SystemClock.elapsedRealtime() + (live.chronoBase - System.currentTimeMillis())
        isCountDown = live.countDown
        setTextColor(color)
        textSize = sp
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fontFeatureSettings = "tnum"
        start()
    }
}

/** Capsule text stops growing at this font scale (#27). */
private const val CAPSULE_FONT_SCALE = 1.15f

fun times(pos: Long, dur: Long) = "${fmt(pos)} / ${fmt(dur)}"
fun fmt(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
