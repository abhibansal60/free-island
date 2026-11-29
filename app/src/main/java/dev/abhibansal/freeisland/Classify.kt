package dev.abhibansal.freeisland

import android.app.Notification
import android.app.NotificationManager

/** The parts of a notification that decide what kind of island item it becomes. */
data class NotifFacts(
    val pkg: String,
    val category: String? = null,
    val ongoing: Boolean = false,
    val media: Boolean = false,
    val groupSummary: Boolean = false,
    val callPerson: Boolean = false,
    val chronometer: Boolean = false,
    val progressMax: Int = 0,
    val indeterminate: Boolean = false,
    /** Android 16+ FLAG_PROMOTED_ONGOING: a Live Update. */
    val promoted: Boolean = false,
    /** Source requests a Live Update, even when Android has not promoted it. */
    val liveRequest: Boolean = false,
)

data class ClassifySettings(
    val notifs: Boolean = true,
    val calls: Boolean = true,
    val timers: Boolean = true,
    val nav: Boolean = true,
    val progress: Boolean = true,
    val alarms: Boolean = true,
    val blocked: Set<String> = emptySet(),
    /** Apps whose other ongoing notifications (VPN, sync, a recorder) the user wants in the island. */
    val ongoingApps: Set<String> = emptySet(),
)

/** Which island item a notification becomes, or null to ignore it. */
fun kindOf(f: NotifFacts, s: ClassifySettings): Kind? = when {
    f.media -> null // MediaSessions cover music
    f.groupSummary -> null
    (f.category == Notification.CATEGORY_CALL || f.callPerson) && f.ongoing -> Kind.CALL.takeIf { s.calls }
    f.category == Notification.CATEGORY_ALARM && f.ongoing -> Kind.ALARM.takeIf { s.alarms }
    f.category == Notification.CATEGORY_NAVIGATION && f.ongoing -> Kind.NAV.takeIf { s.nav }
    f.chronometer && f.ongoing -> Kind.TIMER.takeIf { s.timers }
    // Never drawn (ADR 0007), but tracked so the capsule grows right of Android's chip.
    f.promoted && f.ongoing -> Kind.LIVE
    f.liveRequest && f.ongoing && s.notifs && f.pkg !in s.blocked -> Kind.LIVE
    (f.progressMax > 0 || f.indeterminate) && f.ongoing -> Kind.PROGRESS.takeIf { s.progress }
    f.ongoing && s.notifs && f.pkg in s.ongoingApps && f.pkg !in s.blocked -> Kind.ONGOING
    f.ongoing -> null
    else -> Kind.NOTIF.takeIf { s.notifs && f.pkg !in s.blocked }
}

/** The parts of a notification and its ranking that decide whether Android would alert for it. */
data class AlertFacts(
    val importance: Int,
    /** Allowed through Do Not Disturb. */
    val matchesFilter: Boolean = true,
    val peekSuppressed: Boolean = false,
    /** Posted with Notification.Builder.setSilent. */
    val silent: Boolean = false,
    val group: String? = null,
    val summary: Boolean = false,
    val groupAlert: Int = Notification.GROUP_ALERT_ALL,
)

/** Whether a new notification pops up: only when Android would alert for it too. */
fun popsUp(f: AlertFacts) = f.importance >= NotificationManager.IMPORTANCE_DEFAULT && f.matchesFilter &&
    !f.peekSuppressed && !f.silent && !alertsElsewhereInGroup(f)

/** Whether Android shows its own heads-up banner: a pop-up at high importance, with banners turned on. */
fun showsBanner(f: AlertFacts, bannersOn: Boolean) =
    bannersOn && f.importance >= NotificationManager.IMPORTANCE_HIGH && popsUp(f)

/** Notification.suppressAlertingDueToGrouping, hidden in the SDK. */
private fun alertsElsewhereInGroup(f: AlertFacts) = when {
    f.summary -> f.groupAlert == Notification.GROUP_ALERT_CHILDREN
    f.group != null -> f.groupAlert == Notification.GROUP_ALERT_SUMMARY
    else -> false
}
