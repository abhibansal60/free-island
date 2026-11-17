package dev.abhibansal.freeisland

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.widget.FrameLayout

/** Real renderer and animator checks, run both with system animations on and off by the smoke workflow. */
internal fun runBorderChecks(instrumentation: Instrumentation, host: Activity) {
    fun main(block: () -> Unit) {
        var failure: Throwable? = null
        instrumentation.runOnMainSync { failure = runCatching(block).exceptionOrNull() }
        failure?.let { throw it }
    }
    val prefs = Prefs(host)
    val oldBorder = prefs.sp.getString("border", null)
    val oldOutline = prefs.sp.getBoolean("outline", false)
    lateinit var view: IslandView
    lateinit var decoration: IslandDecoration
    val live = Live("border-check", Kind.NOTIF, "test", null, "Border check")
    val state = IslandState(Mode.COMPACT, live, arrival = 1)
    fun animator() = IslandDecoration::class.java.getDeclaredField("trace").apply { isAccessible = true }.get(decoration) as ValueAnimator?
    try {
        main {
            prefs.sp.edit().remove("border").putBoolean("outline", true).commit()
            check(prefs.border == "outline") { "legacy outline preference lost" }
            prefs.sp.edit().putBoolean("outline", false).commit()
            check(prefs.border == "off") { "legacy Off preference changed" }
            prefs.sp.edit().putString("border", "trace").commit()
            view = IslandView(host) {}
            host.setContentView(FrameLayout(host).apply { addView(view, FrameLayout.LayoutParams(188, 38)) })
            decoration = IslandView::class.java.getDeclaredField("decoration").apply { isAccessible = true }.get(view) as IslandDecoration
            view.render(state.copy(mode = Mode.HIDDEN, live = null, arrival = 0))
            view.measure(android.view.View.MeasureSpec.makeMeasureSpec(view.layoutParams.width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(view.layoutParams.height, android.view.View.MeasureSpec.EXACTLY))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            view.render(state)
            check((animator()?.isRunning == true) == decorativeMotionAllowed(host)) { "arrival motion gate failed" }
            val bitmap = Bitmap.createBitmap(188, 38, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val border = IslandBorder(1f)
            border.phase = 0.5f
            border.draw(canvas, 188, 38, 19f, 94f)
            check((0 until bitmap.width).any { bitmap.getPixel(it, 1) != Color.TRANSPARENT }) { "native trace drew no top edge" }
            check((0 until bitmap.width).any { bitmap.getPixel(it, 36) != Color.TRANSPARENT }) { "native trace drew no bottom edge" }
            for ((width, height) in listOf(28 to 34, 28 to 60, 4 to 60)) {
                border.draw(canvas, width, height, height / 2f, width / 2f)
            }
            bitmap.eraseColor(Color.TRANSPARENT)
            border.phase = -1f; border.draw(canvas, 188, 38, 19f, 50f)
            check((0 until bitmap.width).all { bitmap.getPixel(it, 1) == Color.TRANSPARENT }) { "stopped trace still draws" }
            bitmap.recycle()
        }
        android.os.SystemClock.sleep(900)
        main {
            check(animator()?.isRunning != true) { "border animation outlived its 600ms budget" }
            view.render(state)
            check(animator()?.isRunning != true) { "refresh replayed arrival" }
            view.render(state.copy(locked = true, arrival = 2))
            check(animator()?.isRunning != true) { "locked arrival animated" }
            view.render(state.copy(arrival = 2))
            check(animator()?.isRunning != true) { "unlock replayed a consumed arrival" }
            host.setContentView(FrameLayout(host))
            check(animator()?.isRunning != true) { "detached border retained animator" }
        }
    } finally {
        main {
            host.setContentView(FrameLayout(host))
            prefs.sp.edit().putBoolean("outline", oldOutline).apply {
                if (oldBorder == null) remove("border") else putString("border", oldBorder)
            }.commit()
        }
    }
}
