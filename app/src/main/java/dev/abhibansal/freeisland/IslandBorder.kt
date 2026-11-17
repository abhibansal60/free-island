package dev.abhibansal.freeisland

import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.PowerManager

/** Also gates custom draw loops, which do not obey the platform animator scale automatically. */
fun decorativeMotionAllowed(context: Context): Boolean =
    ValueAnimator.areAnimatorsEnabled() &&
        context.getSystemService(PowerManager::class.java).let { it.isInteractive && !it.isPowerSaveMode } &&
        !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

/** Consume every arrival once, including suppressed arrivals. Never queue a delayed animation. */
class BorderArrival {
    private var consumed = 0L
    private var lastStart: Long? = null

    fun consume(arrival: Long, eligible: Boolean, now: Long): Boolean {
        if (arrival == consumed) return false
        consumed = arrival
        if (!eligible || arrival == 0L || lastStart?.let { now - it < 5_000 } == true) return false
        lastStart = now
        return true
    }
}

/** Two broad, neutral strokes split from the camera. Cached geometry; no extra window or layout work. */
class IslandBorder(density: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val right = Path()
    private val left = Path()
    private val segment = Path()
    private val rightMeasure = PathMeasure()
    private val leftMeasure = PathMeasure()
    private var lastWidth = -1
    private var lastHeight = -1
    private var lastRadius = -1f
    private var lastCamera = Float.NaN
    var phase = -1f

    fun draw(canvas: Canvas, width: Int, height: Int, radius: Float, cameraX: Float) {
        if (phase < 0f || width <= paint.strokeWidth * 2 || height <= paint.strokeWidth * 2) return
        if (width != lastWidth || height != lastHeight || radius != lastRadius || cameraX != lastCamera) {
            lastWidth = width; lastHeight = height; lastRadius = radius; lastCamera = cameraX
            val inset = paint.strokeWidth
            val endX = width - inset
            val endY = height - inset
            val r = (radius - inset).coerceIn(0f, (minOf(width, height) - inset * 2) / 2)
            val cam = cameraX.coerceIn(inset + r, endX - r)
            right.rewind(); left.rewind()
            right.moveTo(cam, inset)
            right.lineTo(endX - r, inset)
            right.quadTo(endX, inset, endX, inset + r)
            right.lineTo(endX, endY - r)
            right.quadTo(endX, endY, endX - r, endY)
            right.lineTo(cam, endY)
            left.moveTo(cam, inset)
            left.lineTo(inset + r, inset)
            left.quadTo(inset, inset, inset, inset + r)
            left.lineTo(inset, endY - r)
            left.quadTo(inset, endY, inset + r, endY)
            left.lineTo(cam, endY)
            rightMeasure.setPath(right, false); leftMeasure.setPath(left, false)
        }
        paint.alpha = (255 * minOf(1f, phase * 5, (1 - phase) * 5).coerceAtLeast(0f)).toInt()
        drawHalf(canvas, rightMeasure)
        drawHalf(canvas, leftMeasure)
    }

    private fun drawHalf(canvas: Canvas, measure: PathMeasure) {
        val length = measure.length
        val start = (phase * 1.5f - 0.5f) * length
        segment.rewind()
        measure.getSegment(start.coerceAtLeast(0f), (start + length * 0.55f).coerceAtMost(length), segment, true)
        canvas.drawPath(segment, paint)
    }
}
