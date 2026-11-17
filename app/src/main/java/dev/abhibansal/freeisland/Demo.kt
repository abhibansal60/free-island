package dev.abhibansal.freeisland

import android.content.Context
import androidx.appcompat.content.res.AppCompatResources

/** Sample ongoing items, so every capsule type can be tried without a real call or timer. */
fun demoItems(context: Context): List<Live> {
    val now = System.currentTimeMillis()
    val pkg = context.packageName
    return listOf(
        Live("demo_timer", Kind.TIMER, pkg, AppCompatResources.getDrawable(context, R.drawable.ic_timer), "Pasta timer", "Timer",
            chronoBase = now + 5 * 60_000, countDown = true),
        Live("demo_call", Kind.CALL, pkg, AppCompatResources.getDrawable(context, R.mipmap.ic_launcher), "Mum", "Mobile",
            chronoBase = now - 42_000),
        Live("demo_dl", Kind.PROGRESS, pkg, AppCompatResources.getDrawable(context, R.drawable.ic_bolt), "movie.mp4", "Downloading",
            badge = "42%", progress = 42, progressMax = 100),
        Live("demo_nav", Kind.NAV, pkg, AppCompatResources.getDrawable(context, R.drawable.ic_nav), "250 m", "Turn right onto MG Road",
            badge = "250 m", accent = 0xFF0A84FF.toInt()),
    )
}
