package dev.abhibansal.freeisland

import android.app.Activity
import android.app.Instrumentation
import android.app.Notification
import android.app.Person
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.os.Parcel

/** Uses real framework notifications without UiAutomation, which would suppress the island's service. */
class IslandChecks : Instrumentation() {
    private var readinessOnly = false
    private var benchmarkSamples: String? = null

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        readinessOnly = arguments?.getString("readiness") != null
        benchmarkSamples = arguments?.getString("benchmark")
        start()
    }

    override fun onStart() {
        try {
            benchmarkSamples?.let { samples ->
                val csv = IslandBenchmark(this).run(samples.toInt())
                return finish(Activity.RESULT_OK, Bundle().apply { putString("benchmark_csv", csv) })
            }
            if (readinessOnly) {
                runReadinessChecks(this)
                runLivePreferenceChecks(this)
                return finish(Activity.RESULT_OK, Bundle().apply { putString("checks", "passed: setup status follows the real services") })
            }
            val user = Person.Builder().setName("You").setKey("self").build()
            val avatar = Icon.createWithBitmap(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))
            val sender = Person.Builder().setName("Priya").setKey("priya").setIcon(avatar).build()
            fun style() = Notification.MessagingStyle(user).addMessage("Dinner?", 1L, sender)
            fun delivered(notification: Notification): Notification {
                val parcel = Parcel.obtain()
                return try {
                    notification.writeToParcel(parcel, 0)
                    parcel.setDataPosition(0)
                    Notification.CREATOR.createFromParcel(parcel)
                } finally { parcel.recycle() }
            }
            fun read(notification: Notification) = messagePreview(targetContext, delivered(notification))
            fun notification(style: Notification.MessagingStyle) = Notification.Builder(targetContext, "test")
                .setSmallIcon(android.R.drawable.ic_dialog_info).setStyle(style).build()
            fun preview(style: Notification.MessagingStyle) = read(notification(style))
            val direct = preview(style())!!
            check(direct.title.toString() == "Priya" && direct.text.toString() == "Dinner?")
            check(direct.icon?.type == Icon.TYPE_BITMAP)
            val group = preview(style().setConversationTitle("Weekend plans").setGroupConversation(true))!!
            check(group.title.toString() == "Priya · Weekend plans")
            check(preview(style().addMessage("My reply", 2L, null as Person?))?.text.toString() == "Dinner?")
            check(preview(style().addMessage("My reply", 2L, user))?.text.toString() == "Dinner?")
            val selfWithChangedName = Person.Builder().setName("Me").setKey("self").build()
            check(preview(style().addMessage("My reply", 2L, selfWithChangedName))?.text.toString() == "Dinner?")
            val attachment = style().addMessage(Notification.MessagingStyle.Message("", 2L, sender)
                .setData("image/png", Uri.parse("content://not-read/image")))
                .addMessage("My reply", 3L, null as Person?)
            check(preview(attachment)?.text.toString() == "Attachment")
            val uriSender = Person.Builder().setName("Priya").setIcon(Icon.createWithContentUri("content://not-read/avatar")).build()
            check(preview(Notification.MessagingStyle(user).addMessage("Hi", 1L, uriSender))?.icon == null)
            val selfOnly = preview(Notification.MessagingStyle(user).addMessage("My reply", 1L, null as Person?))!!
            check(selfOnly.title.toString() == "You" && selfOnly.text.toString() == "My reply" && selfOnly.icon == null)
            val unnamed = Person.Builder().setKey("other").setIcon(avatar).build()
            val unnamedLatest = style().addMessage("Different message", 2L, unnamed)
                .addMessage("My reply", 3L, null as Person?)
            val neutral = preview(unnamedLatest)!!
            check(neutral.title.toString() == "Unknown sender" && neutral.text.toString() == "Different message")
            check(preview(unnamedLatest.setConversationTitle("Weekend plans").setGroupConversation(true))
                ?.title.toString() == "Unknown sender · Weekend plans")
            val uriUser = Person.Builder().setName("You").setUri("person:self").build()
            val uriSelf = Person.Builder().setName("Me").setUri("person:self").build()
            check(preview(Notification.MessagingStyle(uriUser).addMessage("Dinner?", 1L, sender)
                .addMessage("My reply", 2L, uriSelf))?.text.toString() == "Dinner?")
            val adaptiveUriSender = Person.Builder().setName("Priya")
                .setIcon(Icon.createWithAdaptiveBitmapContentUri(Uri.parse("content://not-read/avatar"))).build()
            check(preview(Notification.MessagingStyle(user).addMessage("Hi", 1L, adaptiveUriSender))?.icon == null)
            val bitmapUser = Person.Builder().setName("Me").setIcon(avatar).build()
            val parcelledReply = preview(Notification.MessagingStyle(bitmapUser)
                .addMessage("Dinner?", 1L, sender).addMessage("My reply", 2L, bitmapUser))!!
            check(parcelledReply.title.toString() == "Priya" && parcelledReply.text.toString() == "Dinner?")
            check(preview(Notification.MessagingStyle(bitmapUser).addMessage("My reply", 1L, bitmapUser))?.title.toString() == "You")
            // No name, key or URI cannot establish who spoke. Preserve the matching body under a neutral label.
            val anonymous = Person.Builder().build()
            val anonymousPreview = preview(Notification.MessagingStyle(user).addMessage("Unidentified message", 1L, anonymous))!!
            check(anonymousPreview.title.toString() == "Unknown sender" && anonymousPreview.text.toString() == "Unidentified message")
            val malformed = notification(style())
            malformed.extras.putParcelableArray(Notification.EXTRA_MESSAGES, arrayOf(android.content.Intent("bad")))
            check(read(malformed) == null)
            val withoutIcon = Person.Builder().setName("Priya").setKey("priya").build()
            fun large(style: Notification.MessagingStyle, icon: Icon = avatar) = Notification.Builder(targetContext, "test")
                .setSmallIcon(android.R.drawable.ic_dialog_info).setLargeIcon(icon).setStyle(style).build()
            check(read(large(Notification.MessagingStyle(user).addMessage("Hi", 1L, withoutIcon)))?.icon?.type == Icon.TYPE_BITMAP)
            check(read(large(Notification.MessagingStyle(user).addMessage("Earlier", 1L, withoutIcon)
                .addMessage("Later", 2L, Person.Builder().setName("Priya").setKey("priya").build())))?.icon?.type == Icon.TYPE_BITMAP)
            check(read(large(Notification.MessagingStyle(user).addMessage("Reply", 1L, null as Person?)))?.icon == null)
            check(read(large(Notification.MessagingStyle(user).addMessage("Hi", 1L, Person.Builder().setKey("other").build())))?.icon == null)
            check(read(large(Notification.MessagingStyle(user).addMessage("Hi", 1L, withoutIcon).setGroupConversation(true)))?.icon == null)
            check(read(large(Notification.MessagingStyle(user).addMessage("Hi", 1L, withoutIcon), Icon.createWithContentUri("content://not-read/large")))?.icon == null)
            runUpiQrCheck(targetContext)
            runDispatchChecks(targetContext)
            runRefusedWindowChecks(this)
            val host = startActivitySync(android.content.Intent(targetContext, UxTestActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            try {
                waitForIdleSync()
                runUxChecks(this, host)
                checkOnMain { runBubbleChecks(host) }
                runBorderChecks(this, host)
            } finally {
                runOnMainSync { host.finish() }
            }
            finish(Activity.RESULT_OK, Bundle().apply { putString("checks", "passed: UPI QR image round trip, dispatch outcome, refused window, sender, avatar, group, self replies, attachment, URI fallback, malformed extras, bounded cards, large text, touch targets, accessibility, reply privacy, side bubble, border drawing and lifecycle") })
        } catch (failure: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("error", failure.stackTraceToString()) })
        }
    }
}

/** Return check failures to the instrumentation thread, where the runner reports them. */
internal fun Instrumentation.checkOnMain(block: () -> Unit) {
    var failure: Throwable? = null
    runOnMainSync { failure = runCatching(block).exceptionOrNull() }
    failure?.let { throw it }
}
