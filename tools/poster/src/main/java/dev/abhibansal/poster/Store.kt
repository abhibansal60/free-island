package dev.abhibansal.poster

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.View
import android.view.WindowInsetsController

/** Store screenshot scenes: lifelike notifications with avatars, for kinds starting with "store_". */
object Store {
    fun build(ctx: Context, kind: String, b: Notification.Builder, tap: (String) -> PendingIntent): Notification.Builder {
        fun action(name: String) = Notification.Action.Builder(null, name, tap(name)).build()
        val now = System.currentTimeMillis()
        return when (kind) {
            "store_msg" -> {
                val priya = Person.Builder().setName("Priya Sharma").setIcon(avatar("PS", 0xFFE8618C.toInt())).build()
                b.setStyle(Notification.MessagingStyle(Person.Builder().setName("You").build())
                    .addMessage("Landed! See you at the café in 20 ☕", now, priya))
                    .setLargeIcon(avatar("PS", 0xFFE8618C.toInt()))
                    .addAction(Notification.Action.Builder(null, "Reply", tap("reply"))
                        .addRemoteInput(android.app.RemoteInput.Builder(Post.KEY_REPLY).setLabel("Reply to Priya").build()).build())
                    .addAction(action("Mark as read"))
            }
            "store_call_ring", "store_call_ongoing" -> {
                val aarav = Person.Builder().setName("Aarav Mehta").setIcon(avatar("AM", 0xFF4F7CFF.toInt())).setImportant(true).build()
                val fsi = PendingIntent.getActivity(ctx, 2, Intent(ctx, Stage::class.java), PendingIntent.FLAG_IMMUTABLE)
                if (kind == "store_call_ring") b.setStyle(Notification.CallStyle.forIncomingCall(aarav, tap("decline"), tap("answer")))
                    .setFullScreenIntent(fsi, true)
                else b.setStyle(Notification.CallStyle.forOngoingCall(aarav, tap("hangup")))
                    .setFullScreenIntent(fsi, false).setUsesChronometer(true).setWhen(now - 154_000)
                b.setCategory(Notification.CATEGORY_CALL).setOngoing(true).setLargeIcon(avatar("AM", 0xFF4F7CFF.toInt()))
            }
            "store_live" -> b.setContentTitle("Your ride is arriving").setContentText("White Swift · Rahul ★4.9")
                .setLargeIcon(avatar("🚕", 0xFFFFC233.toInt())).setOngoing(true).setProgress(100, 72, false)
                .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true); putCharSequence("android.shortCriticalText", "3 min") })
            "store_nav" -> b.setContentTitle("200 m").setContentText("Turn right onto MG Road")
                .setLargeIcon(avatar("➜", 0xFF1E88E5.toInt())).setCategory(Notification.CATEGORY_NAVIGATION).setOngoing(true)
            "store_timer" -> b.setContentTitle("Pasta").setUsesChronometer(true).setChronometerCountDown(true)
                .setWhen(now + 8 * 60_000 + 30_000).setOngoing(true).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            "store_progress" -> b.setContentTitle("Goa trip photos.zip").setContentText("Downloading · 312 of 488 MB")
                .setLargeIcon(avatar("⬇", 0xFF26A69A.toInt())).setProgress(100, 64, false).setOngoing(true)
            "store_alarm" -> b.setContentTitle("Morning run").setContentText("6:30 am")
                .setCategory(Notification.CATEGORY_ALARM).setOngoing(true).setLargeIcon(avatar("⏰", 0xFFFF7043.toInt()))
                .addAction(action("Snooze")).addAction(action("Stop"))
            else -> b.setContentTitle("Hello").setContentText("Plain message")
        }
    }

    /** A round contact-style avatar: initials or an emoji on a colour. */
    fun avatar(text: String, color: Int): Icon {
        val s = 192
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawCircle(s / 2f, s / 2f, s / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textSize = if (text.length > 1 && text.all { it.isLetter() }) 72f else 96f
        }
        c.drawText(text, s / 2f, s / 2f - (p.descent() + p.ascent()) / 2, p)
        return Icon.createWithBitmap(bmp)
    }

    /** Album art: a dusk sky with a low sun, drawn so no real cover art is used. */
    fun albumArt(): Bitmap {
        val s = 512
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, s.toFloat(), intArrayOf(0xFF2B1055.toInt(), 0xFFD53A9D.toInt(), 0xFFFF9A44.toInt()), null, Shader.TileMode.CLAMP)
        })
        c.drawCircle(s * 0.5f, s * 0.68f, s * 0.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFE29A.toInt() })
        c.drawRect(0f, s * 0.72f, s.toFloat(), s.toFloat(), Paint().apply { color = 0xFF1A0B33.toInt() })
        return bmp
    }
}

/** A clean full-screen backdrop for screenshots, so no real wallpaper or app is in frame. `dark` extra picks the night look, `immersive` hides the system bars like a video or game. */
class Stage : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = intent.getBooleanExtra("dark", false)
        setContentView(object : View(this) {
            override fun onDraw(c: Canvas) {
                val w = width.toFloat(); val h = height.toFloat()
                val top = if (dark) 0xFF0F1530.toInt() else 0xFFF3E9FF.toInt()
                val bottom = if (dark) 0xFF2A1446.toInt() else 0xFFFFE3D3.toInt()
                c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, w, h, top, bottom, Shader.TileMode.CLAMP) })
                val blob = if (dark) 0x553D6BFF else 0x66B98BFF
                c.drawCircle(w * 0.2f, h * 0.35f, w * 0.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(w * 0.2f, h * 0.35f, w * 0.6f, blob, 0, Shader.TileMode.CLAMP)
                })
                c.drawCircle(w * 0.85f, h * 0.75f, w * 0.7f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(w * 0.85f, h * 0.75f, w * 0.7f, if (dark) 0x55FF5FA2 else 0x66FFB38A, 0, Shader.TileMode.CLAMP)
                })
            }
        })
        if (intent.getBooleanExtra("immersive", false)) window.insetsController?.hide(android.view.WindowInsets.Type.systemBars())
        // Dark status bar icons on the light backdrop; needs the content view in place first.
        window.insetsController?.setSystemBarsAppearance(
            if (dark) 0 else WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
        )
    }
}

/** Plays nothing, but holds a real MediaSession with art, so the island shows its music card. `paused` extra pauses it. */
class Music : Service() {
    private var session: MediaSession? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("music", "Music", NotificationManager.IMPORTANCE_LOW))
        val art = Store.albumArt()
        val s = session ?: MediaSession(this, "store").also { session = it }
        s.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Midnight Drive")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Lumen Lake")
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "City Lights")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 214_000)
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
            .build())
        s.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO)
            .setState(if (intent?.getBooleanExtra("paused", false) == true) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING,
                83_000, 1f, SystemClock.elapsedRealtime())
            .build())
        s.isActive = true
        val n = Notification.Builder(this, "music")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Midnight Drive").setContentText("Lumen Lake")
            .setLargeIcon(BitmapDrawable(resources, art).bitmap)
            .setStyle(Notification.MediaStyle().setMediaSession(s.sessionToken))
            .build()
        startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        return START_NOT_STICKY
    }

    override fun onDestroy() { session?.release(); super.onDestroy() }

    override fun onBind(intent: Intent?): IBinder? = null
}
