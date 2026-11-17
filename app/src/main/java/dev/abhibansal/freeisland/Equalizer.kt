package dev.abhibansal.freeisland

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.random.Random

/** Bouncing bars that stand in for a music visualizer. */
class Equalizer(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bars = 4
    private val level = FloatArray(bars) { 0.3f }
    private val target = FloatArray(bars) { 0.3f }
    private val rect = RectF()
    var playing = false
        set(value) { field = value; invalidate() }
    var color: Int
        get() = paint.color
        set(value) { paint.color = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val animate = playing && isShown && windowVisibility == VISIBLE && decorativeMotionAllowed(context)
        val w = width.toFloat()
        val h = height.toFloat()
        val barW = w / (bars * 2 - 1)
        for (i in 0 until bars) {
            if (animate) {
                if (Math.abs(level[i] - target[i]) < 0.05f) target[i] = 0.2f + Random.nextFloat() * 0.8f
                level[i] += (target[i] - level[i]) * 0.25f
            } else {
                level[i] += (0.2f - level[i]) * 0.25f
            }
            val bh = h * level[i]
            val x = i * barW * 2
            rect.set(x, (h - bh) / 2, x + barW, (h + bh) / 2)
            canvas.drawRoundRect(rect, barW / 2, barW / 2, paint)
        }
        // ~16 fps is enough for bars and saves battery.
        if (animate && isAttachedToWindow) postInvalidateDelayed(60)
    }
}
