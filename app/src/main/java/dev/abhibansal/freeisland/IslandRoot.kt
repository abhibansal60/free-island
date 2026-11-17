package dev.abhibansal.freeisland

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.TouchDelegate
import android.widget.FrameLayout

/**
 * The island window's root. Reports touches outside it and Back, and keeps a transparent band above and below
 * the pill that still counts as touching it, so the pill can hug the camera and still be a 48 dp touch target.
 * It also holds the Side bubble, right of the Capsule.
 */
@SuppressLint("ViewConstructor", "RtlHardcoded")
class IslandRoot(
    context: Context,
    private val island: IslandView,
    private val isCard: () -> Boolean,
    private val onOutside: () -> Unit,
    private val onBack: () -> Unit,
    private val onAnyTouch: () -> Unit,
    /** The Side bubble was tapped. */
    private val onNext: () -> Unit,
) : FrameLayout(context) {
    private val w = Widgets(context)
    private val bubble = FrameLayout(context).apply {
        visibility = GONE
        setOnClickListener {
            if (Prefs(context).haptics) performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            onNext()
        }
        w.announceAsButton(this)
    }
    /** How much wider than the island the window is, to hold the Side bubble; 0 without one. Grows right only. */
    var bubbleWidth = 0
        private set

    /** Height of each band, in px. The window grows by twice this; the pill is drawn [slop] below its top. */
    var slop = 0
        set(v) { field = v; setPadding(0, v, 0, v) }

    init {
        // Left and right, not start and end: the camera does not move in a right-to-left language.
        addView(island, LayoutParams(1, 1, Gravity.LEFT))
        addView(bubble, LayoutParams(0, 0, Gravity.RIGHT))
        island.addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ -> touchDelegate = TouchDelegate(Rect(l, t - slop, r, b + slop), v) }
    }

    /** The width a Side bubble would add to the window: the gap, the circle and the rest of a 48 dp target. */
    fun bubbleSpace() = maxOf(w.px(BUBBLE_GAP_DP) + w.px(Prefs(context).height), w.px(48))

    /**
     * Shows [next] as the Side bubble: its icon in a circle as tall as the Pill, a gap right of the Capsule, inside a
     * touch target at least 48 dp each way. [next] is already what the lock screen allows. Null hides it.
     */
    fun showNext(next: Live?, locked: Boolean) {
        val prefs = Prefs(context)
        val size = w.px(prefs.height)
        val gap = w.px(BUBBLE_GAP_DP)
        val width = if (next == null) 0 else bubbleSpace()
        bubble.removeAllViews()
        bubble.visibility = if (next == null) GONE else VISIBLE
        if (next != null) {
            val icon = (size * 0.7f).toInt()
            bubble.addView(FrameLayout(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(prefs.bg) }
                addView(w.capsuleIcon(next, icon, accentColor(next, locked, prefs.accentArt, prefs.bg)), LayoutParams(icon, icon, Gravity.CENTER))
            }, LayoutParams(size, size, Gravity.LEFT or Gravity.CENTER_VERTICAL).apply { leftMargin = gap })
            // As the Capsule does: a redacted Live is spoken by its public name alone, not its timer or progress.
            bubble.contentDescription = context.getString(R.string.next_live,
                if (locked && next.lockscreen == Lockscreen.REDACT) next.title else next.spoken(System.currentTimeMillis()))
        }
        // The target reaches into the bands above and below the Pill, like the Pill's own.
        bubble.layoutParams = (bubble.layoutParams as LayoutParams).apply {
            this.width = width; height = size + slop * 2; topMargin = -slop; bottomMargin = -slop
        }
        if (width != bubbleWidth) {
            bubbleWidth = width
            island.layoutParams = (island.layoutParams as LayoutParams).apply { rightMargin = width }
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); ReadinessWatch.changed() }
    // Still counts as attached until this returns, so tell the setup screen afterwards.
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); context.mainExecutor.execute(ReadinessWatch::changed) }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Every touch on the screen arrives here: an open card closes, and a tap may have entered or left fullscreen.
        if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) { onAnyTouch(); if (isCard()) onOutside(); return true }
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        // Around an open card the band is outside it, as before the band existed.
        if (isCard()) { if (ev.actionMasked == MotionEvent.ACTION_DOWN) onOutside(); return true }
        return super.onTouchEvent(ev)
    }

    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        if (ev.keyCode == KeyEvent.KEYCODE_BACK && ev.action == KeyEvent.ACTION_UP) { onBack(); return true }
        return super.dispatchKeyEvent(ev)
    }

    private companion object { const val BUBBLE_GAP_DP = 6 }
}

/**
 * Whether a Side bubble [bubble] px wide fits on a screen [screen] px wide, right of a Capsule [capsule] px wide
 * whose centre sits [centre] px right of the screen's centre.
 */
fun bubbleFits(screen: Int, capsule: Int, centre: Int, bubble: Int) = screen / 2 + centre + (capsule + 1) / 2 + bubble <= screen
