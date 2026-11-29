package dev.abhibansal.freeisland

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.widget.LinearLayout
import android.widget.SeekBar

/** The flashlight strength slider on the flashlight card; lives only as long as that card. */
internal class FlashSlider(private val context: Context, private val send: (UserIntent) -> Unit) {
    /** A finger is on the slider, so a sideways drag must not switch Lives. */
    var dragging = false
        private set

    fun build(parent: LinearLayout, level: Int, max: Int, accent: Int) {
        val px = Widgets(context)::px
        fun percent(step: Int) = context.getString(R.string.flash_strength_state, step * 100 / max)
        val bar = SeekBar(context).apply {
            this.max = max - 1
            progress = level - 1
            progressTintList = ColorStateList.valueOf(accent)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(0x55FFFFFF)
            contentDescription = context.getString(R.string.flash_strength)
            stateDescription = percent(level)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    sb.stateDescription = percent(p + 1)
                    send(UserIntent.FlashLevel(p + 1))
                }
                override fun onStartTrackingTouch(sb: SeekBar) { dragging = true }
                override fun onStopTrackingTouch(sb: SeekBar) { dragging = false }
            })
        }
        parent.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(48)).apply { topMargin = px(10) })
    }

    fun clear() { dragging = false }
}
