package dev.abhibansal.freeisland

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Controls and callbacks live only as long as the expanded media card. */
internal class MediaControls(private val context: Context, private val send: (UserIntent) -> Unit,
    private val buzz: () -> Unit) {
    private val w = Widgets(context)
    private fun px(v: Number) = w.px(v)
    var seeking = false
        private set
    private var seekBar: SeekBar? = null
    private var timeLabel: TextView? = null
    private var tick: Runnable? = null
    private var host: LinearLayout? = null

    fun build(expanded: LinearLayout, live: Live, accent: Int, locked: Boolean) {
        if (live.durationMs > 0) {
            val sb = SeekBar(context).apply {
                max = (live.durationMs / 1000).toInt()
                progress = (live.positionNow() / 1000).toInt()
                progressTintList = ColorStateList.valueOf(accent)
                thumbTintList = ColorStateList.valueOf(Color.WHITE)
                progressBackgroundTintList = ColorStateList.valueOf(0x55FFFFFF)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        if (fromUser) timeLabel?.text = times(p * 1000L, live.durationMs)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) { seeking = true }
                    override fun onStopTrackingTouch(sb: SeekBar) { seeking = false; send(UserIntent.Seek(sb.progress * 1000L)) }
                })
            }
            seekBar = sb
            expanded.addView(sb, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(48)).apply { topMargin = px(10) })
            timeLabel = w.label(times(live.positionNow(), live.durationMs), 0xFFB8B8BD.toInt(), 11f).apply { gravity = Gravity.CENTER }
            expanded.addView(timeLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val narrow = w.contentWidth() < px(156)
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER; orientation = if (narrow) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }
        listOf(
            Triple(R.drawable.ic_prev, "prev", "Previous"),
            Triple(if (live.playing) R.drawable.ic_pause else R.drawable.ic_play, "playpause", if (live.playing) "Pause" else "Play"),
            Triple(R.drawable.ic_next, "next", "Next"),
        ).forEach { (icon, cmd, name) ->
            val button = ImageView(context).apply {
                setImageResource(icon)
                contentDescription = name
                val big = cmd == "playpause"
                setPadding(px(10), px(10), px(10), px(10))
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (big) 0x33FFFFFF else 0) }
                setOnClickListener { buzz(); send(UserIntent.Media(cmd)) }
                w.announceAsButton(this)
            }
            if (narrow) row.addView(button, LinearLayout.LayoutParams(px(52), px(52)))
            else row.addView(FrameLayout(context).apply {
                addView(button, FrameLayout.LayoutParams(px(52), px(52), Gravity.CENTER))
            }, LinearLayout.LayoutParams(0, px(52), 1f))
        }
        expanded.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = px(4) })
        if (!locked) {
            val volume = w.chip(context.getString(R.string.volume), 0x33FFFFFF) {
                buzz()
                send(UserIntent.Quick("volume"))
            }
            val shortcuts = w.chip(context.getString(R.string.shortcuts), 0x33FFFFFF) {
                buzz()
                send(UserIntent.Quick("shortcuts"))
            }
            w.chipRows(listOf(volume, shortcuts), expanded)
        }
        if (live.playing && seekBar != null) startTick(expanded, live)
    }

    private fun startTick(host: LinearLayout, live: Live) {
        this.host = host
        tick = object : Runnable {
            override fun run() {
                if (!seeking) {
                    seekBar?.progress = (live.positionNow() / 1000).toInt()
                    timeLabel?.text = times(live.positionNow(), live.durationMs)
                }
                host.postDelayed(this, 1000)
            }
        }.also { host.post(it) }
    }

    fun clear() {
        tick?.let { host?.removeCallbacks(it) }
        tick = null; host = null; seekBar = null; timeLabel = null; seeking = false
    }
}
