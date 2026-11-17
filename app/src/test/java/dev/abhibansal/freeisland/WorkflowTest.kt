package dev.abhibansal.freeisland

import android.app.Notification
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SearchView
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkflowTest {
    private val context get() = RuntimeEnvironment.getApplication() as Context

    @Test fun `a new demo gets its own full lifetime`() {
        val controller = Robolectric.buildService(IslandService::class.java).create()
        val service = controller.get()
        IslandService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        try {
            service.demo()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
            service.demo()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
            val island = field<Island>(service, "island")
            assertEquals(4, island.state().count)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
            assertEquals(0, island.state().count)
        } finally { controller.destroy() }
    }

    @Test fun `loading apps preserves a query entered before the result is delivered`() {
        val loading = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        shadowOf(context.packageManager).addResolveInfoForIntent(launcher, android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = "test.clock"
                applicationInfo = android.content.pm.ApplicationInfo().apply {
                    packageName = "test.clock"
                    nonLocalizedLabel = object : CharSequence by "Clock" {
                        override fun toString(): String {
                            loading.countDown()
                            check(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                            return "Clock"
                        }
                    }
                }
            }
        })
        val intent = Intent(context, AppPickerActivity::class.java)
            .putExtra(AppPickerActivity.EXTRA_KEY, Prefs.APPS_HIDE)
        val controller = Robolectric.buildActivity(AppPickerActivity::class.java, intent).setup()
        try {
            val activity = controller.get()
            val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            val root = content.getChildAt(0) as LinearLayout
            val search = root.getChildAt(0) as SearchView
            assertTrue("App loader did not start", loading.await(5, java.util.concurrent.TimeUnit.SECONDS))
            search.setQuery("no.app.matches.this.query", false)
            release.countDown()
            // The loader posts to the paused main looper. Wait for that thread to finish first.
            Thread.getAllStackTraces().filterValues { stack ->
                stack.any { it.className.startsWith(AppPickerActivity::class.java.name) }
            }.keys.forEach { it.join(5_000); assertFalse("App loader did not finish", it.isAlive) }
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse("Fixture must load a launchable app", field<List<*>>(activity, "all").isEmpty())
            assertEquals("no.app.matches.this.query", search.query.toString())
            assertTrue(field<List<*>>(activity, "shown").isEmpty())
        } finally { release.countDown(); controller.pause().stop().destroy() }
    }

    @Test fun `battery reports require that same device to be recently connected`() {
        val lives = mutableListOf<Live>()
        val events = SystemEvents(context, Prefs(context), lives::add)
        val receiver = field<BroadcastReceiver>(events, "receiver")
        val adapter = BluetoothAdapter.getDefaultAdapter()
        val first = adapter.getRemoteDevice("00:11:22:33:44:55")
        val other = adapter.getRemoteDevice("00:11:22:33:44:66")
        fun receive(action: String, device: android.bluetooth.BluetoothDevice) {
            receiver.onReceive(context, Intent(action).putExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE, device)
                .putExtra("android.bluetooth.device.extra.BATTERY_LEVEL", 80))
        }
        val battery = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        receive(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED, first)
        receive(battery, other)
        assertEquals("Connected", lives.last().badge)
        receive(battery, first)
        assertEquals("80%", lives.last().badge)
        receive(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED, first)
        receive(battery, first)
        assertEquals("Off", lives.last().badge)
    }

    @Test fun `reply keeps draft and focus but refreshes content and sends the current action`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val sent = mutableListOf<UserIntent>()
            val view = IslandView(activity, sent::add)
            activity.setContentView(view)
            fun action(label: String) = Notification.Action.Builder(null, label,
                PendingIntent.getBroadcast(activity, label.hashCode(), Intent(label), PendingIntent.FLAG_MUTABLE))
                .addRemoteInput(android.app.RemoteInput.Builder("reply").setLabel(label).build()).build()
            val oldAction = action("Reply before update")
            val live = Live("message", Kind.NOTIF, "pkg", null, "Old title", text = "Old body", actions = listOf(oldAction), sbnKey = "message")
            view.render(IslandState(Mode.EXPANDED, live))
            val showReply = IslandView::class.java.getDeclaredMethod("showReply", Live::class.java, Notification.Action::class.java, Int::class.javaPrimitiveType)
            showReply.isAccessible = true
            showReply.invoke(view, live, oldAction, 0xFFFFFFFF.toInt())
            val input = find<EditText>(view).single()
            input.setText("My draft")
            showReply.invoke(view, live, oldAction, 0xFFFFFFFF.toInt())
            assertSame("Opening Reply twice must retain one editor", input, find<EditText>(view).single())
            assertTrue("Editor must start focused", input.hasFocus())
            view.failed("Reply did not go through")
            assertSame(input, find<EditText>(view).single())
            assertEquals("My draft", input.text.toString())
            assertTrue(find<TextView>(view).any { it.text.toString() == "Reply did not go through" })
            val newAction = action("Reply after update")
            val updated = live.copy(title = "New title", text = "New body", actions = listOf(newAction))
            view.render(IslandState(Mode.EXPANDED, updated))
            assertSame(input, find<EditText>(view).single())
            assertEquals("My draft", input.text.toString())
            assertTrue(input.hasFocus())
            assertTrue(find<TextView>(view).any { it.text.toString() == "New title" })
            assertTrue(find<TextView>(view).any { it.text.toString() == "New body" })
            input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEND)
            val reply = sent.filterIsInstance<UserIntent.Reply>().single()
            assertSame(newAction, reply.action)
            assertSame(updated, reply.live)
            view.render(IslandState(Mode.EXPANDED, updated.onLockscreen(), locked = true))
            assertTrue(find<EditText>(view).isEmpty())
        } finally { controller.pause().stop().destroy() }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(target: Any, name: String): T = target.javaClass.getDeclaredField(name).let {
        it.isAccessible = true
        it.get(target) as T
    }

    private inline fun <reified T : android.view.View> find(root: android.view.View): List<T> {
        val result = mutableListOf<T>()
        val queue = java.util.ArrayDeque<android.view.View>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val view = queue.removeFirst()
            if (view is T) result.add(view)
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) queue.add(view.getChildAt(i))
        }
        return result
    }
}
