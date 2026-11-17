package dev.abhibansal.freeisland

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import androidx.appcompat.content.res.AppCompatResources

/** Ring goes to vibrate; vibrate or silent goes back to ring. */
fun nextRinger(mode: Int) =
    if (mode == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL

/** Switches between ring and vibrate. Leaving silent can need Do Not Disturb access; without it nothing changes. */
fun toggleRinger(context: Context) {
    val am = context.getSystemService(AudioManager::class.java)
    runCatching { am.ringerMode = nextRinger(am.ringerMode) }
}

/** Charging, ringer mode and Bluetooth changes, shown as short [Kind.EVENT] popups. */
class SystemEvents(private val context: Context, private val prefs: Prefs, private val post: (Live) -> Unit) {
    private val btConnectedAt = mutableMapOf<BluetoothDevice, Long>()

    private fun event(key: String, iconRes: Int, title: String, badge: String?, color: Int) =
        post(Live(key, Kind.EVENT, context.packageName, AppCompatResources.getDrawable(context, iconRes), title, badge = badge, accent = color))

    private fun battery() = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (isInitialStickyBroadcast) return
            val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> if (prefs.charging) event("charging", R.drawable.ic_bolt, "Charging", "${battery()}%", IslandView.GREEN)
                Intent.ACTION_POWER_DISCONNECTED -> if (prefs.charging) event("charging", R.drawable.ic_bolt, "Unplugged", "${battery()}%", Color.WHITE)
                Intent.ACTION_BATTERY_LOW -> if (prefs.charging) event("battery_low", R.drawable.ic_bolt, "Battery low", "${battery()}%", IslandView.RED)
                AudioManager.RINGER_MODE_CHANGED_ACTION -> if (prefs.ringer) {
                    when (intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)) {
                        AudioManager.RINGER_MODE_SILENT -> event("ringer", R.drawable.ic_mute, "Silent", "Silent", IslandView.RED)
                        AudioManager.RINGER_MODE_VIBRATE -> event("ringer", R.drawable.ic_vib, "Vibrate", "Vibrate", IslandView.ORANGE)
                        AudioManager.RINGER_MODE_NORMAL -> event("ringer", R.drawable.ic_bell, "Ring", "Ring", Color.WHITE)
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    device?.let { btConnectedAt[it] = SystemClock.elapsedRealtime() }
                    if (prefs.bluetooth) event("bt", R.drawable.ic_bt, btName(intent), "Connected", 0xFF0A84FF.toInt())
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    btConnectedAt.remove(device)
                    if (prefs.bluetooth) event("bt", R.drawable.ic_bt, btName(intent), "Off", Color.WHITE)
                }
                ACTION_BT_BATTERY -> {
                    val connectedAt = btConnectedAt[device] ?: return
                    val level = intent.getIntExtra(EXTRA_BT_BATTERY, -1)
                    // Headphones report battery right after connecting; show it in the same popup.
                    if (prefs.bluetooth && level >= 0 && SystemClock.elapsedRealtime() - connectedAt < 15_000) {
                        event("bt", R.drawable.ic_bt, btName(intent), "$level%", 0xFF0A84FF.toInt())
                    }
                }
            }
        }
    }

    private fun btName(intent: Intent): String {
        @Suppress("DEPRECATION")
        val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
        return try { device?.alias ?: device?.name ?: "Bluetooth" } catch (_: SecurityException) { "Bluetooth" }
    }

    fun register() {
        val filter = IntentFilter().apply {
            listOf(
                Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_BATTERY_LOW,
                AudioManager.RINGER_MODE_CHANGED_ACTION,
                BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED, ACTION_BT_BATTERY,
            ).forEach { addAction(it) }
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
    }

    fun unregister() {
        runCatching { context.unregisterReceiver(receiver) }
    }

    private companion object {
        const val ACTION_BT_BATTERY = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BT_BATTERY = "android.bluetooth.device.extra.BATTERY_LEVEL"
    }
}
