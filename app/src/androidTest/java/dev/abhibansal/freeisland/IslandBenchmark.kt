package dev.abhibansal.freeisland

import android.Manifest
import android.app.Instrumentation
import android.app.UiAutomation
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings.Secure
import android.view.Choreographer
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Opt-in, through IslandChecks. Times real app inputs to the first matching frame submission. */
internal class IslandBenchmark(private val instrumentation: Instrumentation) {
    private val context = instrumentation.targetContext
    private val automation = instrumentation.getUiAutomation(
        UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES or UiAutomation.FLAG_DONT_USE_ACCESSIBILITY,
    )
    private val serviceView = IslandService::class.java.getDeclaredField("view").apply { isAccessible = true }
    private val viewState = IslandView::class.java.getDeclaredField("state").apply { isAccessible = true }
    private val compact = IslandView::class.java.getDeclaredField("compact").apply { isAccessible = true }

    fun run(samples: Int): String {
        require(samples in 1..100)
        val resolver = context.contentResolver
        val service = ComponentName(context, IslandService::class.java).flattenToString()
        val servicesKey = Secure.ENABLED_ACCESSIBILITY_SERVICES
        val enabledKey = Secure.ACCESSIBILITY_ENABLED
        val savedServices = Secure.getString(resolver, servicesKey)
        val savedEnabled = Secure.getString(resolver, enabledKey)
        val withoutIsland = savedServices.orEmpty().split(':').filter { name ->
            name.isNotEmpty() && ComponentName.unflattenFromString(name)?.flattenToString() != service
        }
        val prefs = Prefs(context).sp
        val values = mapOf("show_idle" to true, "f_nav" to true, "f_notifs" to true, "f_media" to false,
            "side_bubble" to true, "popup_style" to "compact")
        val oldValues = prefs.all.filterKeys { it in values }
        fun applyPrefs(newValues: Map<String, Any?>) = main {
            val editor = prefs.edit()
            for (key in values.keys) when (val value = newValues[key]) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                else -> editor.remove(key)
            }
            editor.apply()
        }

        val idle: (IslandState) -> Boolean = { it.mode == Mode.IDLE && !it.locked }
        val rows = StringBuilder("scenario,sample,ns\n")
        fun sample(scenario: String, block: () -> Long) {
            repeat(2) { block() }
            repeat(samples) { index -> rows.appendLine("$scenario,${index + 1},${block()}") }
        }
        automation.adoptShellPermissionIdentity(Manifest.permission.WRITE_SECURE_SETTINGS)
        try {
            applyPrefs(values)
            context.startActivity(Intent().setClassName(POSTER, "$POSTER.Stage")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
            post(0)
            check(Secure.putInt(resolver, enabledKey, 1))
            sample("service_to_pill") {
                check(Secure.putString(resolver, servicesKey, withoutIsland.joinToString(":")))
                waitFor("service to disconnect") { IslandService.instance == null }
                val enabled = (withoutIsland + service).joinToString(":")
                frame("resting pill", idle) {
                    val start = SystemClock.elapsedRealtimeNanos()
                    check(Secure.putString(resolver, servicesKey, enabled))
                    start
                }
            }
            waitFor("notification listener") { IslandListener.instance != null }
            sample("notification_to_capsule") {
                post(0)
                waitFor("resting pill") { state()?.let(idle) == true }
                frame("message capsule", { it.mode == Mode.COMPACT && it.live?.title == "Benchmark message" }) { post(1) }
            }
            for (count in listOf(4, 32)) {
                post(0)
                waitFor("empty island") { state()?.let(idle) == true }
                post(count)
                waitFor("$count ongoing Lives") { state()?.let { it.count == count && it.next != null } == true }
                SystemClock.sleep(1_200) // Let SystemUI finish handling the fixture's notification burst.
                sample("swipe_${count}_to_capsule") {
                    SystemClock.sleep(300) // Let the preceding capsule's morph and fade finish before touching it.
                    val state = main { requireNotNull(state()) }
                    val next = requireNotNull(state.next)
                    frame("swipe from ${state.live?.title} to ${next.title}", { it.mode == Mode.COMPACT && it.live?.key == next.key }) { swipe() }
                }
            }
            return rows.toString()
        } finally {
            try {
                post(0)
            } finally {
                applyPrefs(oldValues)
                Secure.putString(resolver, servicesKey, savedServices)
                Secure.putString(resolver, enabledKey, savedEnabled)
                automation.dropShellPermissionIdentity()
            }
        }
    }

    private fun view() = IslandService.instance?.let { serviceView.get(it) as? IslandView }
    private fun state() = view()?.let { viewState.get(it) as IslandState }

    private fun frame(label: String, expected: (IslandState) -> Boolean, send: () -> Long): Long {
        val complete = CountDownLatch(1)
        var submitted = 0L
        val callback = Runnable { submitted = SystemClock.elapsedRealtimeNanos(); complete.countDown() }
        var tree: ViewTreeObserver? = null
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val island = view() ?: return true
                val state = viewState.get(island) as IslandState
                if (island.isShown && island.width > 1 && expected(state) &&
                    (state.mode != Mode.COMPACT || (compact.get(island) as View).alpha > 0f)) {
                    tree?.removeOnPreDrawListener(this)
                    island.viewTreeObserver.registerFrameCommitCallback(callback)
                }
                return true
            }
        }
        val attach = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                val island = view()
                if (island == null || !island.isAttachedToWindow) {
                    Choreographer.getInstance().postFrameCallback(this)
                    return
                }
                tree = island.viewTreeObserver
                tree?.addOnPreDrawListener(listener)
            }
        }
        main { attach.doFrame(0) }
        try {
            val started = send()
            check(complete.await(8, TimeUnit.SECONDS)) { "timed out waiting for $label, saw ${main(::state)}" }
            check(submitted >= started) { "$label was already drawn before the input" }
            return submitted - started
        } finally {
            main {
                Choreographer.getInstance().removeFrameCallback(attach)
                tree?.takeIf { it.isAlive }?.let {
                    it.removeOnPreDrawListener(listener)
                    it.unregisterFrameCommitCallback(callback)
                }
            }
        }
    }

    private fun post(count: Int): Long {
        val posted = CountDownLatch(1)
        var sent: Long? = null
        val result = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                sent = resultData?.toLongOrNull()
                posted.countDown()
            }
        }
        val intent = Intent().setClassName(POSTER, "$POSTER.BenchmarkPosts").putExtra("count", count)
        context.sendOrderedBroadcast(intent, null, result, null, 0, null, null)
        check(posted.await(8, TimeUnit.SECONDS)) { "Poster did not acknowledge count=$count" }
        return checkNotNull(sent) { "Poster returned no timestamp for count=$count" }
    }

    private fun swipe(): Long {
        val (left, right, y) = main {
            val island = requireNotNull(view())
            val origin = IntArray(2).also(island::getLocationOnScreen)
            Triple(origin[0] + island.width * 0.2f, origin[0] + island.width * 0.8f, origin[1] + island.height / 2f)
        }
        // Fixed sample times keep the fling velocity independent of how fast the emulator handles IPC.
        val down = SystemClock.uptimeMillis() - 64
        fun inject(action: Int, step: Int) {
            val event = MotionEvent.obtain(down, down + step * 16, action, right + (left - right) * step / 4, y, 0)
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                check(automation.injectInputEvent(event, false)) { "swipe input was rejected" }
            } finally {
                event.recycle()
            }
        }
        inject(MotionEvent.ACTION_DOWN, 0)
        for (step in 1..3) inject(MotionEvent.ACTION_MOVE, step)
        val released = SystemClock.elapsedRealtimeNanos()
        inject(MotionEvent.ACTION_UP, 4)
        return released
    }

    private fun waitFor(label: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 8_000
        while (!main(condition)) {
            check(SystemClock.uptimeMillis() < deadline) { "timed out waiting for $label, saw ${main(::state)}" }
            SystemClock.sleep(20)
        }
    }

    private fun <T> main(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return checkNotNull(result).getOrThrow()
    }

    private companion object {
        const val POSTER = "dev.abhibansal.poster"
    }
}
