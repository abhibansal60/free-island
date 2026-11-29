package dev.abhibansal.freeisland

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

internal const val MY_UPI_QR = "my_upi_qr"

class UpiQrActivity : AppCompatActivity() {
    private val store by lazy { UpiQrStore(this) }
    private val viewing get() = intent.getBooleanExtra(EXTRA_VIEW, false)
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var pick: Button
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            closeViewer()
        }
    }
    private var watchingScreen = false
    private val picker = registerForActivityResult(PickVisualMedia()) { uri -> uri?.let(::importImage) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(FLAG_SECURE)
        if (viewing) {
            val restoringInProcess = savedInstanceState?.getString(VIEWER_SESSION) == viewerSession
            if ((savedInstanceState != null && !restoringInProcess) || !unlocked()) return finish()
            window.addFlags(FLAG_KEEP_SCREEN_ON)
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(32), dp(24), dp(24))
        }
        scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content, MATCH_PARENT, WRAP_CONTENT)
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(scroll)
        val saved = store.load()
        if (viewing) {
            if (saved == null || !unlocked()) return finish()
            viewers.add(this)
            show(saved)
        } else {
            settings(saved)
        }
    }

    override fun onStart() {
        super.onStart()
        if (viewing && !isFinishing) {
            registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED)
            watchingScreen = true
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (viewing) outState.putString(VIEWER_SESSION, viewerSession)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (viewing && !unlocked()) closeViewer()
    }

    override fun onStop() {
        if (watchingScreen) {
            unregisterReceiver(screenOff)
            watchingScreen = false
        }
        viewers.remove(this)
        if (viewing && !isChangingConfigurations) closeViewer()
        super.onStop()
    }

    private fun closeViewer() {
        if (::content.isInitialized) content.removeAllViews()
        finish()
    }

    private fun unlocked(): Boolean = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun show(qr: UpiQr) {
        heading()
        identity(qr)
        val image = ImageView(this).apply {
            setImageBitmap(qr.bitmap())
            contentDescription = getString(R.string.upi_qr_image)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        content.addView(image, MATCH_PARENT, dp(340))
        scroll.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val height = (bottom - top - scroll.paddingTop - scroll.paddingBottom).coerceAtLeast(1)
            val width = (right - left - scroll.paddingLeft - scroll.paddingRight - content.paddingLeft - content.paddingRight)
                .coerceAtLeast(1)
            val edge = minOf(height, width, dp(340))
            if (image.layoutParams.height != edge) {
                image.layoutParams = image.layoutParams.apply { this.height = edge }
            }
        }
        button(R.string.upi_qr_close, ::finish)
    }

    private fun settings(saved: UpiQr?) {
        content.removeAllViews()
        heading()
        line(getString(R.string.upi_qr_setup))
        saved?.let(::identity)
        pick = button(if (saved == null) R.string.upi_qr_import else R.string.upi_qr_replace) {
            picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }
        if (saved != null) button(R.string.upi_qr_remove) {
            try {
                store.remove()
                updated()
            } catch (_: java.io.IOException) {
                message(R.string.upi_qr_remove_failed)
            }
        }
    }

    private fun importImage(uri: Uri) {
        pick.isEnabled = false
        lifecycleScope.launch {
            val qr = withContext(Dispatchers.IO) {
                try {
                    UpiQr.fromImage(this@UpiQrActivity, uri)
                } catch (_: java.io.IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
            }
            pick.isEnabled = true
            if (qr == null) {
                message(R.string.upi_qr_import_failed)
            } else {
                val dialog = MaterialAlertDialogBuilder(this@UpiQrActivity)
                    .setTitle(R.string.upi_qr_confirm)
                    .setMessage(getString(R.string.upi_qr_confirm_message, recipient(qr)))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.upi_qr_save) { _, _ ->
                        try {
                            store.save(qr)
                            updated()
                        } catch (_: java.io.IOException) {
                            message(R.string.upi_qr_save_failed)
                        }
                    }
                    .create()
                dialog.window?.addFlags(FLAG_SECURE)
                dialog.show()
            }
        }
    }

    private fun updated() {
        viewerSession = UUID.randomUUID().toString()
        viewers.toList().forEach { it.closeViewer() }
        val saved = store.load()
        settings(saved)
        IslandService.instance?.refreshUpiQr(saved != null)
    }

    private fun heading() = line(getString(R.string.upi_qr_title), 26f).apply {
        isAccessibilityHeading = true
    }

    private fun identity(qr: UpiQr) = line(recipient(qr)).apply { textDirection = TextView.TEXT_DIRECTION_LTR }

    private fun recipient(qr: UpiQr): String {
        val id = getString(R.string.upi_qr_id, qr.payee)
        val name = qr.name ?: return id
        return "$id\n${getString(R.string.upi_qr_name, name)}"
    }

    private fun line(value: String, size: Float = 16f) = TextView(this).apply {
        text = value
        textSize = size
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(12))
        content.addView(this, MATCH_PARENT, WRAP_CONTENT)
    }

    private fun button(label: Int, action: () -> Unit) = Button(this).apply {
        setText(label)
        setOnClickListener { action() }
        content.addView(this, WRAP_CONTENT, WRAP_CONTENT)
    }

    private fun message(id: Int) {
        MaterialAlertDialogBuilder(this).setMessage(id).setPositiveButton(android.R.string.ok, null).show()
    }

    private fun dp(size: Int) = (size * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val EXTRA_VIEW = "view_qr"
        private const val VIEWER_SESSION = "viewer_session"
        private var viewerSession = UUID.randomUUID().toString()
        private val viewers = mutableSetOf<UpiQrActivity>()

        internal fun viewer(context: Context) = Intent(context, UpiQrActivity::class.java)
            .putExtra(EXTRA_VIEW, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
    }
}
