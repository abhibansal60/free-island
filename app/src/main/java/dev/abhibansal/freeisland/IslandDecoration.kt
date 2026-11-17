package dev.abhibansal.freeisland

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View

/** Owns finite border motion and its lifecycle; it never changes layout or touch bounds. */
class IslandDecoration(private val view: View, private val refresh: () -> Unit) {
    private val context = view.context
    private val arrival = BorderArrival()
    private val border = IslandBorder(context.resources.displayMetrics.density)
    private var trace: ValueAnimator? = null
    private var state = IslandState(Mode.HIDDEN, null)
    private var style = "off"
    var cameraOffset = 0
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { cancel(); refresh() }
    }

    fun update(next: IslandState, style: String, accent: Int, eligible: Boolean, motion: Boolean): Boolean {
        if (!eligible || next.live?.key != state.live?.key || this.style != style) cancel()
        state = next; this.style = style
        val start = arrival.consume(next.arrival, eligible, SystemClock.uptimeMillis())
        stroke(accent, motion)
        return start
    }

    private fun stroke(accent: Int, motion: Boolean) {
        val show = state.live != null && state.mode != Mode.IDLE && state.mode != Mode.HIDDEN
        val static = style == "outline" || style == "trace" && !motion
        val color = if (state.locked || style == "trace") Color.WHITE else accent
        (view.background as GradientDrawable).setStroke(
            if (show && static) (1.5f * context.resources.displayMetrics.density).toInt() else 0, color,
        )
    }

    fun start() {
        trace?.cancel()
        trace = ValueAnimator.ofFloat(0f, 1f).apply {
            // Keep the decorative budget finite even when the system slows other animations down.
            duration = (600 / ValueAnimator.getDurationScale()).toLong().coerceAtLeast(1)
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                if (!decorativeMotionAllowed(context) || state.locked || state.mode != Mode.COMPACT) {
                    cancel(); stroke(Color.WHITE, false)
                } else { border.phase = it.animatedValue as Float; view.invalidate() }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { border.phase = -1f; view.invalidate() }
            })
            start()
        }
    }

    fun cancel() { trace?.cancel(); trace = null; border.phase = -1f; view.invalidate() }
    fun draw(canvas: Canvas, radius: Float) = border.draw(canvas, view.width, view.height, radius, view.width / 2f + cameraOffset)
    fun attached() = context.contentResolver.registerContentObserver(
        Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer,
    )
    fun detached() { cancel(); context.contentResolver.unregisterContentObserver(observer) }
}
