package dev.abhibansal.freeisland

import android.app.Notification
import android.app.Instrumentation
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Measure real, height-bounded cards. No accessibility automation service replaces the app's service. */
internal fun runUxChecks(instrumentation: Instrumentation, base: android.app.Activity) {
    val prefs = base.getSharedPreferences("ux-checks", Context.MODE_PRIVATE)
    val savedWidth = prefs.all["max_width"] as? Int
    try {
        // Let Android handle window focus and input between groups of layout checks.
        for (fontScale in listOf(1f, 1.8f, 2f)) for (screenDp in listOf(320, 360)) instrumentation.checkOnMain {
            val config = Configuration(base.resources.configuration).apply { this.fontScale = fontScale }
            val context = object : ContextThemeWrapper(base.createConfigurationContext(config), R.style.Theme_FreeIsland) {
                override fun getSharedPreferences(name: String, mode: Int) = prefs
            }
            val metrics = context.resources.displayMetrics
            val savedScreenWidth = metrics.widthPixels
            val savedScreenHeight = metrics.heightPixels
            try {
                metrics.widthPixels = (screenDp * metrics.density).toInt()
                metrics.heightPixels = (640 * metrics.density).toInt()
                val minTarget = (48 * metrics.density).toInt()
                for (widthPercent in listOf(50, 94)) for (locked in listOf(false, true)) for (scan in listOf(false, true)) {
                    prefs.edit().putInt("max_width", widthPercent).apply()
                    val shortcuts = List(12) { Shortcut("test.$it", "App $it", ColorDrawable()) }
                    val events = mutableListOf<UserIntent>()
                    fun checkCard(live: Live?, apps: List<Shortcut> = shortcuts, allowAppEllipsis: Boolean = false, upi: Boolean = false) {
                        val view = IslandView(context) { events.add(it) }.apply {
                            layoutParams = FrameLayout.LayoutParams(1, 1)
                            render(IslandState(Mode.EXPANDED, live, shortcuts = apps, canScan = scan, locked = locked, hasUpiQr = upi))
                        }
                        base.setContentView(FrameLayout(base).apply {
                            addView(view, FrameLayout.LayoutParams(view.layoutParams.width, view.layoutParams.height))
                        })
                        check(view.isAttachedToWindow)
                        view.measure(View.MeasureSpec.makeMeasureSpec(view.layoutParams.width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(view.layoutParams.height, View.MeasureSpec.EXACTLY))
                        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                        val card = view.getChildAt(1) as ScrollView
                        val content = card.getChildAt(0) as ViewGroup
                        check(card.height <= metrics.heightPixels * 2 / 3) { "card exceeds height limit" }
                        if (live == null && !upi && screenDp == 360 && widthPercent == 94 && fontScale == 1f) {
                            val appRows = descendants(content).filterIsInstance<LinearLayout>().map { row ->
                                (0 until row.childCount).count {
                                    val child = row.getChildAt(it)
                                    child.isClickable && apps.any { it.label == child.contentDescription }
                                }
                            }.filter { it > 0 }.toList()
                            check(appRows == listOf(5, 5, 2)) { "app density regressed: $appRows" }
                            check(!card.canScrollVertically(1) && !card.canScrollVertically(-1)) { "default shortcuts unnecessarily overflow" }
                        }
                        val controls = descendants(content).filter { it.isClickable }.toList()
                        check(controls.isNotEmpty())
                        for (control in controls) {
                            check(control.width >= minTarget && control.height >= minTarget) {
                                "small control ${control.javaClass.simpleName}: ${control.width}x${control.height} at $screenDp/$widthPercent/$fontScale"
                            }
                            val rect = Rect(0, 0, control.width, control.height)
                            content.offsetDescendantRectToMyCoords(control, rect)
                            card.requestChildRectangleOnScreen(content, Rect(rect), true)
                            check(rect.top >= card.scrollY && rect.bottom <= card.scrollY + card.height) {
                                "unreachable control at $rect in ${card.height}, scroll ${card.scrollY}"
                            }
                        }
                        // Fixed tile/action labels and the short fixture app labels must stay readable.
                        controls.forEach { control ->
                            val labels = when {
                                control is TextView -> listOf(control)
                                control is ViewGroup && control.childCount == 2 && control.getChildAt(1) is TextView -> listOf(control.getChildAt(1) as TextView)
                                else -> emptyList()
                            }
                            labels.forEach { label ->
                                val appName = control.contentDescription
                                if (appName != null) {
                                    val node = control.createAccessibilityNodeInfo()
                                    check(node.contentDescription.toString() == appName.toString() && node.isClickable)
                                    check(label.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO)
                                }
                                check((appName != null && allowAppEllipsis) || (0 until label.layout.lineCount).all { label.layout.getEllipsisCount(it) == 0 }) {
                                    "clipped control label ${label.text} at $screenDp/$widthPercent/$fontScale"
                                }
                                val available = label.width - label.compoundPaddingLeft - label.compoundPaddingRight
                                // App labels intentionally wrap within a stable grid. For action words wider
                                // than the whole card, wrapping is necessary; all supplied fixture text still fits.
                                val wholeCard = content.width - content.paddingLeft - content.paddingRight -
                                    label.compoundPaddingLeft - label.compoundPaddingRight
                                check(appName != null || label.text.split(' ').all {
                                    val word = label.paint.measureText(it)
                                    word > wholeCard || word <= available + 1
                                }) {
                                    "broken control word ${label.text} at $screenDp/$widthPercent/$fontScale"
                                }
                            }
                        }
                        val myQr = controls.singleOrNull { it.contentDescription == context.getString(R.string.upi_qr_title) }
                        check((myQr != null) == (upi && !locked && live == null)) { "My UPI QR visibility" }
                        myQr?.let {
                            events.clear()
                            it.performClick()
                            check(events.singleOrNull() == UserIntent.Quick(MY_UPI_QR)) { "My UPI QR action" }
                        }
                        val volume = descendants(content).filterIsInstance<TextView>()
                            .filter { it.text.toString() == context.getString(R.string.volume) }.toList()
                        check(volume.size == if (!locked && (live == null || live.kind == Kind.MEDIA)) 1 else 0) { "volume visibility" }
                        volume.forEach { label ->
                            check((0 until label.layout.lineCount).all { label.layout.getEllipsisCount(it) == 0 }) { "volume label clipped" }
                            val button = if (label.isClickable) label else label.parent as View
                            val node = button.createAccessibilityNodeInfo()
                            check(node.className.toString() == android.widget.Button::class.java.name && node.isClickable) { "button semantics: ${node.className}, clickable ${node.isClickable}" }
                        }
                        val shortcutsButton = controls.filterIsInstance<TextView>()
                            .singleOrNull { it.text.toString() == context.getString(R.string.shortcuts) }
                        check((shortcutsButton != null) == (!locked && live?.kind == Kind.MEDIA)) { "Shortcuts visibility" }
                        shortcutsButton?.let {
                            events.clear()
                            it.performClick()
                            check(events.singleOrNull() == UserIntent.Quick("shortcuts")) { "Shortcuts action" }
                        }
                        if (live == null && (card.canScrollVertically(-1) || card.canScrollVertically(1))) {
                            card.scrollTo(0, 0)
                            events.clear(); fling(view, 0, -1)
                            check(events.none { it is UserIntent.Swipe && it.dy != 0 }) { "scroll collapsed card" }
                            card.scrollTo(0, Int.MAX_VALUE)
                            events.clear(); fling(view, 0, -1)
                            check(events.any { it == UserIntent.Swipe(0, -1) }) { "upward edge dismiss lost" }
                            card.scrollTo(0, 0)
                            events.clear(); fling(view, 0, 1)
                            check(events.any { it == UserIntent.Swipe(0, 1) }) { "downward edge gesture lost" }
                            events.clear(); fling(view, -1, 0)
                            check(events.any { it == UserIntent.Swipe(-1, 0) }) { "horizontal switch lost" }
                        }
                        view.render(IslandState(Mode.HIDDEN, null))
                    }
                    checkCard(null)
                    checkCard(null, listOf("WhatsApp", "Messages", "Instagram", "PhonePe", "Calculator",
                        "Authenticator", "Google Calendar", "Google Maps", "Samsung Internet", "Signal", "Spotify", "YouTube")
                        .mapIndexed { i, label -> Shortcut("named.$i", label, ColorDrawable()) })
                    checkCard(null, upi = true)
                    checkCard(null, shortcuts.take(11) + Shortcut("outlier", "ロングアプリケーションタイトルサンプル", ColorDrawable()), allowAppEllipsis = true)
                    checkCard(Live("media", Kind.MEDIA, "test", null, "A song", durationMs = 180_000))
                    val actionIntent = PendingIntent.getBroadcast(context, 1, Intent("test.action").setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)
                    val actions = listOf("Mark read", "Unsubscribe").map { Notification.Action.Builder(null, it, actionIntent).build() }
                    checkCard(Live("actions", Kind.NOTIF, "test", null, "A message", actions = actions, sbnKey = "test"))
                }
                prefs.edit().putInt("max_width", 94).apply()
                val replyIntent = PendingIntent.getBroadcast(context, 0, Intent("test.reply").setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)
                val action = Notification.Action.Builder(null, "Reply", replyIntent)
                    .addRemoteInput(RemoteInput.Builder("reply").setLabel("Reply").build()).build()
                val private = Live("private", Kind.NOTIF, "test", null, "Private sender", "Private body",
                    actions = listOf(action), lockscreen = Lockscreen.REDACT, publicTitle = "Messages")
                val replies = mutableListOf<UserIntent>()
                val view = IslandView(context, replies::add).apply {
                    layoutParams = FrameLayout.LayoutParams(1, 1)
                    render(IslandState(Mode.EXPANDED, private))
                }
                base.setContentView(view)
                descendants(view).filterIsInstance<TextView>().first { it.text.toString() == "Reply" }.performClick()
                val input = descendants(view).filterIsInstance<EditText>().single()
                input.setText("Private draft")
                view.failed("Reply did not go through")
                check(descendants(view).filterIsInstance<EditText>().single() === input)
                val updatedIntent = PendingIntent.getBroadcast(context, 2, Intent("test.reply.updated").setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)
                val updatedAction = Notification.Action.Builder(null, "Reply again", updatedIntent)
                    .addRemoteInput(RemoteInput.Builder("reply").setLabel("Reply again").build()).build()
                val updated = private.copy(title = "Private updated sender", text = "Private updated body", actions = listOf(updatedAction))
                view.render(IslandState(Mode.EXPANDED, updated))
                check(descendants(view).filterIsInstance<EditText>().single() === input) { "refresh replaced reply editor" }
                check(input.text.toString() == "Private draft" && input.hasFocus()) { "refresh lost reply draft or focus" }
                check(input.hint.toString() == "Reply again")
                check(descendants(view).filterIsInstance<TextView>().any { it.text.toString() == "Private updated body" }) { "reply card kept stale content" }
                input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEND)
                val reply = replies.filterIsInstance<UserIntent.Reply>().single()
                check(reply.live === updated && reply.action === updatedAction) { "reply dispatched stale notification action" }
                view.render(IslandState(Mode.EXPANDED, updated.onLockscreen(), locked = true))
                check(descendants(view).filterIsInstance<TextView>().none {
                    it.text.contains("Private") || it is EditText
                }) { "locking retained private reply or sender" }
                view.render(IslandState(Mode.EXPANDED, updated))
                check(descendants(view).filterIsInstance<EditText>().none()) { "unlock restored a private reply draft" }
                view.render(IslandState(Mode.HIDDEN, null))
            } finally {
                metrics.widthPixels = savedScreenWidth; metrics.heightPixels = savedScreenHeight
            }
        }
    } finally {
        prefs.edit().apply { if (savedWidth == null) remove("max_width") else putInt("max_width", savedWidth) }.commit()
    }
}

private fun descendants(parent: ViewGroup): Sequence<View> = sequence {
    for (i in 0 until parent.childCount) {
        val child = parent.getChildAt(i)
        yield(child)
        if (child is ViewGroup) yieldAll(descendants(child))
    }
}

private fun fling(view: View, dx: Int, dy: Int) {
    val now = SystemClock.uptimeMillis()
    listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)
        .forEachIndexed { i, action ->
            val offset = i / 3f - 0.5f
            val event = MotionEvent.obtain(now, now + i * 20L, action,
                view.width * (0.5f + dx * 0.6f * offset), view.height * (0.5f + dy * 0.6f * offset), 0)
            view.dispatchTouchEvent(event); event.recycle()
        }
}
