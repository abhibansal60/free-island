package dev.abhibansal.poster

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Bundle
import android.util.Log

/** Posts one notification per `kind` extra, then finishes. Button taps are logged by [Tapped] under tag POSTER. */
class Post : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(HIGH, "High", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(LOW, "Low", NotificationManager.IMPORTANCE_LOW))
        val kind = intent.getStringExtra("kind") ?: "msg"
        val notification = if (kind == "cancel") null else build(kind)
        // `--el delay <ms>`: posts after a UI driver that briefly holds UiAutomation (which unbinds the island) lets go.
        android.os.Handler(mainLooper).postDelayed({
            // "progress_done" replaces "progress", as Chrome and Photos do when a transfer finishes.
            if (notification == null) nm.cancelAll() else nm.notify(kind.removeSuffix("_done").removeSuffix("_queued").hashCode(), notification)
            // The notification stays up but every button now fails, as when an app cancels or replaces its intents.
            if (kind == "dead_reply") DEAD.forEach { tap(it).cancel() }
            Log.i("POSTER", "posted $kind")
        }, intent.getLongExtra("delay", 0))
        finish()
    }

    private fun tap(name: String) = PendingIntent.getBroadcast(
        this, name.hashCode(), Intent(this, Tapped::class.java).putExtra("name", name),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    private fun action(name: String) = Notification.Action.Builder(null, name, tap(name)).build()

    private fun build(kind: String): Notification {
        val b = Notification.Builder(this, if (kind == "low") LOW else HIGH)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(tap("content:$kind"))
        val mum = Person.Builder().setName("Mum").setImportant(true).build()
        val fsi = PendingIntent.getActivity(this, 1, Intent(this, Post::class.java).putExtra("kind", "noop"), PendingIntent.FLAG_IMMUTABLE)
        if (kind.startsWith("store_")) return Store.build(this, kind, b, ::tap).build()
        return when (kind) {
            "call_ring" -> b.setStyle(Notification.CallStyle.forIncomingCall(mum, tap("decline"), tap("answer")))
                .setCategory(Notification.CATEGORY_CALL).setFullScreenIntent(fsi, true).setOngoing(true)
            "call_ongoing" -> b.setStyle(Notification.CallStyle.forOngoingCall(mum, tap("hangup")))
                .setCategory(Notification.CATEGORY_CALL).setFullScreenIntent(fsi, false).setOngoing(true)
                .setUsesChronometer(true).setWhen(System.currentTimeMillis() - 30_000)
            "progress" -> b.setContentTitle("movie.mp4").setContentText("Downloading").setProgress(100, 42, false).setOngoing(true)
            "progress_queued" -> b.setContentTitle("movie.mp4").setContentText("Waiting to download")
            "progress_done" -> Notification.Builder(this, LOW).setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("movie.mp4").setContentText("Download complete")
            // Another app's extras under a platform key, holding the wrong types; the island must not crash on it.
            "bad_metrics" -> b.setContentTitle("Bad metrics").setOngoing(true)
                .addExtras(Bundle().apply { putParcelableArrayList("android.metrics", arrayListOf<android.os.Parcelable>(Intent("x"))) })
            "nav" -> b.setContentTitle("250 m").setContentText("Turn right onto MG Road")
                .setCategory(Notification.CATEGORY_NAVIGATION).setOngoing(true)
            "live" -> b.setContentTitle("Your ride").setContentText("Driver arriving in a white Swift")
                .setOngoing(true)
                // API 36.1 setters; the raw extras are what the platform reads.
                .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true); putCharSequence("android.shortCriticalText", "5 min") })
                .setStyle(Notification.BigTextStyle().bigText("Driver arriving in a white Swift"))
            // Synthetic platform contract, not a captured Blinkit notification.
            "live_plain" -> b.setContentTitle("Your delivery").setContentText("Your order is on the way")
                .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .addExtras(Bundle().apply { putCharSequence("android.shortCriticalText", "8 min") })
            "alarm" -> b.setContentTitle("Wake up").setContentText("7:00 am")
                .setCategory(Notification.CATEGORY_ALARM).setOngoing(true)
                .addAction(action("snooze")).addAction(action("stop"))
            "timer" -> b.setContentTitle("Pasta").setUsesChronometer(true).setChronometerCountDown(true)
                .setWhen(System.currentTimeMillis() + 300_000).setOngoing(true)
            "reply" -> b.setContentTitle("Priya").setContentText("Dinner at 8?")
                .addAction(Notification.Action.Builder(null, "Reply", tap("reply"))
                    .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Reply to Priya").build()).build())
                .addAction(action("markread"))
            "dead_reply" -> b.setContentTitle("Priya").setContentText("Dinner at 8?").setContentIntent(tap(DEAD[0]))
                .addAction(Notification.Action.Builder(null, "Reply", tap(DEAD[1]))
                    .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Reply to Priya").build()).build())
                .addAction(action(DEAD[2]))
            "msg_sender", "msg_group", "msg_self", "msg_self_person", "msg_attachment" -> {
                val user = Person.Builder().setName("You").setKey("self").build()
                val sender = Person.Builder().setName("Priya").setKey("priya").setIcon(face()).build()
                val style = Notification.MessagingStyle(user)
                    .addMessage("Dinner at eight?", System.currentTimeMillis() - 1000, sender)
                if (kind != "msg_sender") style.setConversationTitle("Weekend plans").setGroupConversation(true)
                if (kind == "msg_self") style.addMessage("See you there", System.currentTimeMillis(), null as Person?)
                if (kind == "msg_self_person") style.addMessage("See you there", System.currentTimeMillis(), user)
                if (kind == "msg_attachment") {
                    style.addMessage(Notification.MessagingStyle.Message("", System.currentTimeMillis(), sender)
                        .setData("image/png", android.net.Uri.parse("content://dev.abhibansal.poster/not-read")))
                    style.addMessage("See you there", System.currentTimeMillis(), null as Person?)
                }
                b.setStyle(style).setVisibility(Notification.VISIBILITY_PRIVATE)
                    .addAction(Notification.Action.Builder(null, "Reply", tap("reply"))
                        .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Reply to Priya").build()).build())
            }
            "bad_messages" -> b.setContentTitle("Message fallback").setContentText("Still readable")
                .addExtras(Bundle().apply { putParcelableArray(Notification.EXTRA_MESSAGES, arrayOf(Intent("bad"))) })
            "secret" -> b.setContentTitle("Bank OTP 482913").setContentText("Do not share").setVisibility(Notification.VISIBILITY_SECRET)
            "private" -> b.setContentTitle("Priya: secret plans").setContentText("Surprise party Saturday")
                .setLargeIcon(face()).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(Notification.Builder(this, HIGH).setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("Chat").setContentText("1 new message").build())
            "long" -> b.setContentTitle("A very long notification title that keeps going and going")
                .setStyle(Notification.BigTextStyle().bigText((1..12).joinToString("\n") { "Line $it of a long message body" }))
            "low" -> b.setContentTitle("Low importance").setContentText("Should not pop up")
            else -> b.setContentTitle("Hello").setContentText("Plain message")
        }.build()
    }

    /** A solid square standing in for a contact photo. */
    private fun face() = Icon.createWithBitmap(Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) })

    companion object {
        const val HIGH = "high"
        const val LOW = "low"
        const val KEY_REPLY = "reply_text"
        /** Taps of the dead_reply kind, cancelled once it is posted. */
        val DEAD = listOf("dead:content", "dead:reply", "Mark read")
    }
}

class Tapped : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Post.KEY_REPLY)
        Log.i("POSTER", "tapped ${intent.getStringExtra("name")}" + (reply?.let { " reply=$it" } ?: ""))
    }
}
