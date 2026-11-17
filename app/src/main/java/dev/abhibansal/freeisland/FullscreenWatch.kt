package dev.abhibansal.freeisland

import android.os.Handler
import android.view.WindowInsets
import android.view.WindowManager

/**
 * Whether the app in front hid the status bar (videos, games). Read from the window metrics, not window content
 * (ADR 0004); nothing announces the change, so the service asks for a [check] after app switches and touches.
 */
class FullscreenWatch(private val wm: WindowManager, private val handler: Handler, private val onChange: () -> Unit) {
    var on = false
        private set

    private val again = Runnable { read() }

    fun check(delayMs: Long) = handler.postDelayed(::read, delayMs)

    /** Apps hide the status bar some time after their window appears: up to 2 s on a slow phone. */
    fun afterAppSwitch() = listOf(300L, 1000, 2000, 3500, 5000).forEach(::check)

    private fun read() {
        val now = !wm.currentWindowMetrics.windowInsets.isVisible(WindowInsets.Type.statusBars())
        if (now != on) { on = now; onChange() }
        // A hidden island gets no touches, so leaving fullscreen in the same app is only seen by checking again.
        handler.removeCallbacks(again)
        if (on) handler.postDelayed(again, 1000)
    }
}
