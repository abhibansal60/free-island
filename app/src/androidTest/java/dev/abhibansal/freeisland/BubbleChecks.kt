package dev.abhibansal.freeisland

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView

/** The Side bubble's real layout: a 48 dp target right of the Capsule, a window that grows right only, a spoken label. */
internal fun runBubbleChecks(host: Activity) {
    val dp = host.resources.displayMetrics.density
    val target = (48 * dp).toInt()
    var taps = 0
    val view = IslandView(host) {}
    val root = IslandRoot(host, view, isCard = { false }, onOutside = {}, onBack = {}, onAnyTouch = {}, onNext = { taps++ })
    // As IslandService.position does it.
    root.slop = (target - (Prefs(host).height * dp).toInt() + 1).coerceAtLeast(0) / 2
    host.setContentView(FrameLayout(host).apply {
        addView(root, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT))
    })
    fun layout() {
        val free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        root.measure(free, free)
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }
    val timer = Live("timer", Kind.TIMER, "test", null, "Pasta")
    val download = Live("dl", Kind.PROGRESS, "test", null, "movie.mp4", badge = "42%", progress = 42, progressMax = 100)
    val bubble = root.getChildAt(1)

    view.render(IslandState(Mode.COMPACT, timer, next = download, count = 2))
    root.showNext(download, locked = false)
    layout()
    check(bubble.visibility == View.VISIBLE) { "side bubble not shown" }
    check(bubble.width >= target && bubble.height >= target) { "side bubble target ${bubble.width}x${bubble.height} px is under 48 dp ($target px)" }
    check(view.left == 0 && bubble.left >= view.right) { "side bubble overlaps the Capsule or moved it" }
    check(root.measuredWidth == view.measuredWidth + root.bubbleWidth) { "window did not grow by the bubble's width" }
    check(bubble.top == 0 && bubble.bottom == root.measuredHeight) { "side bubble target misses the bands above and below the Pill" }
    check(bubble.contentDescription == "Next: movie.mp4, 42%") { "side bubble says '${bubble.contentDescription}'" }
    check(bubble.performClick() && taps == 1) { "side bubble tap not reported" }

    // What a locked phone may show arrives already redacted; the label must not add anything back.
    val redacted = download.copy(lockscreen = Lockscreen.REDACT, publicTitle = "Files").onLockscreen()
    root.showNext(redacted, locked = true)
    check(bubble.contentDescription == "Next: Files") { "locked side bubble says '${bubble.contentDescription}'" }

    // A timer's glyph is drawn in the Accent; redacted, the app's own icon keeps its colours.
    fun icon() = ((bubble as ViewGroup).getChildAt(0) as ViewGroup).getChildAt(0) as ImageView
    val appIcon = ColorDrawable(0xFF3366CC.toInt())
    val pasta = Live("timer", Kind.TIMER, "test", ColorDrawable(0), "Pasta", publicIcon = appIcon, lockscreen = Lockscreen.REDACT)
    root.showNext(pasta, locked = false)
    check(icon().imageTintList != null) { "timer glyph lost its Accent" }
    root.showNext(pasta.onLockscreen(), locked = true)
    check(icon().imageTintList == null && icon().drawable === appIcon) { "redacted timer's app icon is tinted" }

    root.showNext(null, locked = false)
    layout()
    check(bubble.visibility == View.GONE && root.bubbleWidth == 0) { "side bubble still shown" }
    check(root.measuredWidth == view.measuredWidth) { "window kept the bubble's width" }
    host.setContentView(FrameLayout(host))
}
