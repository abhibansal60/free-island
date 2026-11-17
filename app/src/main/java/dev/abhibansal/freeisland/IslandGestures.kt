package dev.abhibansal.freeisland

import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** The island's touch gestures (tap, double tap, long press, swipe), turned into [UserIntent]s. */
internal class IslandGestures(
    private val view: View,
    private val card: View,
    private val mode: () -> Mode,
    private val seeking: () -> Boolean,
    private val buzz: () -> Unit,
    private val send: (UserIntent) -> Unit,
) : GestureDetector.SimpleOnGestureListener() {
    private val detector = GestureDetector(view.context, this)
    private var downMode = Mode.HIDDEN
    private var scrollDownAtTouch = false
    private var scrollUpAtTouch = false

    fun onTouchEvent(ev: MotionEvent) = detector.onTouchEvent(ev)

    override fun onDown(e: MotionEvent): Boolean {
        downMode = mode()
        scrollDownAtTouch = card.canScrollVertically(1)
        scrollUpAtTouch = card.canScrollVertically(-1)
        return true
    }
    // Taps are confirmed ~300 ms late; a button that closed the card must not count as a tap on the pill.
    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
        if (downMode == Mode.EXPANDED) return false
        buzz(); send(UserIntent.Tap); return true
    }
    override fun onDoubleTap(e: MotionEvent): Boolean {
        if (downMode == Mode.EXPANDED) return false
        buzz(); send(UserIntent.DoubleTap); return true
    }
    override fun onLongPress(e: MotionEvent) {
        if (mode() == Mode.EXPANDED) return
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); send(UserIntent.LongPress)
    }
    override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
        if (seeking()) return false
        if (abs(vy) >= abs(vx) && mode() == Mode.EXPANDED &&
            (if (vy < 0) scrollDownAtTouch else scrollUpAtTouch)) return false
        send(if (abs(vx) > abs(vy)) UserIntent.Swipe(if (vx > 0) 1 else -1, 0) else UserIntent.Swipe(0, if (vy > 0) 1 else -1))
        return true
    }
}
