package dev.abhibansal.poster

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/** Posts real notifications from the Poster process and returns the monotonic send time. */
class BenchmarkPosts : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!isOrderedBroadcast) return
        val count = intent.getIntExtra("count", -1)
        if (count !in listOf(0, 1, 4, 32)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (count == 0) {
            for (id in 0 until 32) manager.cancel(TAG, id)
            resultData = SystemClock.elapsedRealtimeNanos().toString()
            return
        }

        val channel = if (count == 1) TAG else "$TAG-routes"
        val importance = if (count == 1) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_LOW
        manager.createNotificationChannel(NotificationChannel(channel, "Benchmark", importance))
        val notifications = List(count) { index ->
            Notification.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(if (count == 1) "Benchmark message" else "Benchmark route ${index + 1}")
                .apply {
                    if (count > 1) {
                        setCategory(Notification.CATEGORY_NAVIGATION).setOngoing(true).setGroup(TAG)
                            .setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
                    }
                }
                .build()
        }
        val sent = SystemClock.elapsedRealtimeNanos()
        notifications.forEachIndexed { index, notification -> manager.notify(TAG, index, notification) }
        resultData = sent.toString()
    }

    private companion object {
        const val TAG = "island-benchmark"
    }
}
