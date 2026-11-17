package dev.abhibansal.freeisland

import android.app.Notification
import android.app.NotificationManager
import android.os.Process
import android.graphics.drawable.Drawable
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Turns notifications into [Live] items and hands them to the island. */
class IslandListener : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
        ReadinessWatch.changed()
        IslandService.instance?.onListenerReady()
        resync()
    }

    /** Re-reads ongoing items (calls, timers, navigation) without popping old notifications. */
    fun resync() {
        runCatching { activeNotifications }.getOrNull()?.forEach { onNotificationPosted(it, null, initial = true) }
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        ReadinessWatch.changed()
        // No removal callbacks will come now, so clear what this listener put on the island.
        posted.forEach { IslandService.instance?.remove(it) }
        posted.clear()
        ongoingKeys.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap?) =
        onNotificationPosted(sbn, rankingMap, initial = false)

    private fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap?, initial: Boolean) {
        val island = IslandService.instance ?: return
        if (sbn.packageName == packageName) return
        val ranking = Ranking().takeIf { (rankingMap ?: currentRanking)?.getRanking(sbn.key, it) == true }
        val live = classify(sbn, ranking)
        // An ongoing item that turned into something else (a finished download) leaves the island.
        if (live?.kind?.popup != false && ongoingKeys.remove(sbn.key)) island.remove(sbn.key)
        live ?: return
        if (live.kind == Kind.NOTIF) {
            // Existing notifications at startup and silent updates must not pop up.
            if (initial) return
            if (sbn.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 && seen.contains(sbn.key)) return
            if (ranking != null && !popsUp(alertFacts(sbn.notification, ranking))) return
            seen.add(sbn.key)
        }
        posted.add(sbn.key)
        if (!live.kind.popup) ongoingKeys.add(sbn.key)
        island.post(live)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        seen.remove(sbn.key)
        posted.remove(sbn.key)
        ongoingKeys.remove(sbn.key)
        IslandService.instance?.remove(sbn.key)
    }

    /**
     * Android's lock screen rules: hidden notifications, hidden sensitive content, secret and private visibility.
     * Work profile notifications are always redacted: their own "hide sensitive work content" setting and the
     * admin's policy live in the work profile, where this app can't read them. Notifications posted to all
     * users (system ones) count as the current user's, as SystemUI treats them.
     */
    private fun lockscreen(sbn: StatusBarNotification, r: Ranking?, kind: Kind): Lockscreen {
        val cr = contentResolver
        return lockscreenOf(LockFacts(
            showNotifications = Settings.Secure.getInt(cr, "lock_screen_show_notifications", 1) == 1,
            allowPrivate = Settings.Secure.getInt(cr, "lock_screen_allow_private_notifications", 1) == 1,
            // SystemUI reads a missing value as "hide silent notifications".
            showSilent = Settings.Secure.getInt(cr, "lock_screen_show_silent_notifications", 0) == 1,
            visibility = sbn.notification.visibility,
            channelVisibility = r?.channel?.lockscreenVisibility ?: Ranking.VISIBILITY_NO_OVERRIDE,
            importance = r?.importance ?: NotificationManager.IMPORTANCE_DEFAULT,
            otherProfile = sbn.user != Process.myUserHandle() && @Suppress("DEPRECATION") sbn.userId != USER_ALL,
            urgent = kind == Kind.CALL || kind == Kind.ALARM,
        ))
    }

    private fun classify(sbn: StatusBarNotification, ranking: Ranking?): Live? {
        val n = sbn.notification
        val ex = n.extras
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0 || !sbn.isClearable
        val metric = timeMetric(ex)
        val chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || metric != null
        // Android 16 ProgressStyle writes these too: max is the sum of its segment lengths (100 without segments).
        val pMax = ex.getInt(Notification.EXTRA_PROGRESS_MAX)
        val pIndet = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        val shortStatus = ex.getCharSequence(EXTRA_SHORT_CRITICAL_TEXT)?.takeIf { it.isNotBlank() }
        val facts = NotifFacts(
            pkg = sbn.packageName,
            category = n.category,
            ongoing = ongoing,
            media = ex.containsKey(Notification.EXTRA_MEDIA_SESSION),
            groupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            callPerson = ex.containsKey(Notification.EXTRA_CALL_PERSON),
            chronometer = chrono,
            progressMax = pMax,
            indeterminate = pIndet,
            liveRequest = ex.getBoolean("android.requestPromotedOngoing") || shortStatus != null,
            promoted = Build.VERSION.SDK_INT >= 36 && n.flags and Notification.FLAG_PROMOTED_ONGOING != 0,
        )
        val kind = kindOf(facts, Prefs(this).classifySettings()) ?: return null
        val message = if (kind == Kind.NOTIF) messagePreview(this, n) else null
        val title = message?.title ?: ex.getCharSequence(Notification.EXTRA_TITLE)
            ?: ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?: metric?.label
            ?: appLabel(sbn)
        val text = if (message != null) message.text else lastMessage(ex)
            ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT)
        // Timers are tinted in the island, so use the monochrome status bar glyph, not the app icon.
        val icon = if (message != null) runCatching { message.icon?.loadDrawable(this) }.getOrNull() ?: appIcon(sbn)
        else runCatching { (if (kind == Kind.TIMER) n.smallIcon else n.getLargeIcon())?.loadDrawable(this) }.getOrNull() ?: appIcon(sbn)
        val progress = ex.getInt(Notification.EXTRA_PROGRESS)
        val badge: CharSequence? = when (kind) {
            Kind.PROGRESS -> percent(progress, pMax)
            Kind.NAV -> title
            // Live Updates carry their own short status ("5 min", "Arriving"); fall back to progress.
            Kind.LIVE -> shortStatus ?: percent(progress, pMax)
            else -> null
        }
        val pub = n.publicVersion?.extras
        return Live(
            key = sbn.key,
            kind = kind,
            pkg = sbn.packageName,
            icon = icon,
            title = title,
            text = text,
            badge = badge,
            chronoBase = when {
                metric != null -> System.currentTimeMillis() + metric.zeroAt - SystemClock.elapsedRealtime()
                chrono -> n.`when`
                else -> 0L
            },
            countDown = metric?.countDown ?: ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN),
            progress = progress,
            progressMax = pMax,
            indeterminate = pIndet,
            actions = n.actions?.toList().orEmpty(),
            contentIntent = n.contentIntent,
            sbnKey = sbn.key,
            lockscreen = lockscreen(sbn, ranking, kind),
            publicTitle = pub?.getCharSequence(Notification.EXTRA_TITLE) ?: appLabel(sbn),
            publicText = pub?.getCharSequence(Notification.EXTRA_TEXT),
            publicIcon = appIcon(sbn),
            // Android shows its own status bar chip for answered calls (12+) and Live Updates (16+).
            promoted = facts.promoted || kind == Kind.CALL && chrono,
            banner = ranking != null && showsBanner(alertFacts(n, ranking),
                Settings.Global.getInt(contentResolver, "heads_up_notifications_enabled", 1) == 1),
        )
    }

    /** Chat apps keep the newest message in EXTRA_MESSAGES; show that, not "3 new messages". */
    private fun lastMessage(ex: Bundle): CharSequence? {
        return runCatching {
            @Suppress("DEPRECATION")
            val msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
            (msgs?.lastOrNull() as? Bundle)?.getCharSequence("text")
        }.getOrNull()
    }

    private fun alertFacts(n: Notification, r: Ranking) = AlertFacts(
        importance = r.importance,
        matchesFilter = r.matchesInterruptionFilter(),
        peekSuppressed = r.suppressedVisualEffects and NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK != 0,
        silent = n.flags and FLAG_SILENT != 0,
        group = n.group,
        summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
        groupAlert = n.groupAlertBehavior,
    )

    private class TimeMetric(val label: CharSequence?, val zeroAt: Long, val countDown: Boolean)

    /**
     * Android 17 MetricStyle (the Clock app's timers and stopwatch) has no chronometer; its times sit in
     * "android.metrics": bundles of label + value{zeroElapsedRealtime, countDown}. Keys read off a Pixel
     * on API 37, as compileSdk 36 has no MetricStyle. Picks the critical metric, else the first live time.
     */
    private fun timeMetric(ex: Bundle): TimeMetric? {
        // Any app can put anything under this key, so keep only the bundles.
        @Suppress("DEPRECATION")
        val metrics = (ex.get("android.metrics") as? List<*>)?.filterIsInstance<Bundle>() ?: return null
        val live = metrics.filter { it.getBundle("value")?.containsKey("zeroElapsedRealtime") == true }
        val pick = metrics.getOrNull(ex.getInt("android.metrics.criticalIndex"))?.takeIf { it in live } ?: live.firstOrNull() ?: return null
        val value = pick.getBundle("value")!!
        return TimeMetric(pick.getCharSequence("label"), value.getLong("zeroElapsedRealtime"), value.getBoolean("countDown"))
    }

    /** The posting app's info in the notification's own profile, so work apps get their label and badged icon. */
    private fun appInfo(sbn: StatusBarNotification) = runCatching {
        getSystemService(LauncherApps::class.java).getApplicationInfo(sbn.packageName, 0, sbn.user)
    }.getOrNull() ?: runCatching { packageManager.getApplicationInfo(sbn.packageName, 0) }.getOrNull()

    private fun appLabel(sbn: StatusBarNotification): CharSequence =
        appInfo(sbn)?.let { packageManager.getApplicationLabel(it) } ?: sbn.packageName

    private fun appIcon(sbn: StatusBarNotification): Drawable? = appInfo(sbn)?.let { info ->
        val icon = runCatching { packageManager.getApplicationIcon(info) }.getOrNull() ?: return null
        // Only work-profile apps need the badge. On Android 14 getUserBadgedIcon asks for the profile type, which
        // needs INTERACT_ACROSS_USERS, and the SecurityException took the whole service down (found by CI smoke).
        if (sbn.user == Process.myUserHandle()) icon
        else runCatching { packageManager.getUserBadgedIcon(icon, sbn.user) }.getOrDefault(icon)
    }

    companion object {
        /** Notification.EXTRA_SHORT_CRITICAL_TEXT, API 36. */
        private const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"
        /** Notification.FLAG_SILENT, hidden: set by Notification.Builder.setSilent on newer Android versions. */
        private const val FLAG_SILENT = 1 shl 17
        var instance: IslandListener? = null
        /** UserHandle.USER_ALL, hidden. */
        private const val USER_ALL = -1
        private val seen = HashSet<String>()
        private val posted = HashSet<String>()
        /** Keys of the ongoing items this listener put on the island. */
        private val ongoingKeys = HashSet<String>()
    }
}
