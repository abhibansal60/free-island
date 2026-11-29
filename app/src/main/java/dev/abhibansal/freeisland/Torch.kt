package dev.abhibansal.freeisland

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler

/** The flashlight: whether it is on, and a switch for the Flashlight tile. [onChange] runs when it turns on or off. */
class Torch(context: Context, handler: Handler, private val onChange: () -> Unit) {
    private val cm = context.getSystemService(CameraManager::class.java)
    private val id: String? = runCatching {
        cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    }.getOrNull()

    var on = false
        private set

    /** Strength steps the flash supports; 1 means on/off only, so there is no slider. */
    val maxLevel = runCatching {
        id?.let { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) }
    }.getOrNull() ?: 1

    fun level() = id?.let { runCatching { cm.getTorchStrengthLevel(it) }.getOrNull() } ?: maxLevel

    fun setLevel(level: Int) {
        id?.let { runCatching { cm.turnOnTorchWithStrengthLevel(it, level.coerceIn(1, maxLevel)) } }
    }

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            // Dragging the strength slider repeats "on"; redrawing then would rebuild the card under the finger.
            if (cameraId != id || enabled == on) return
            on = enabled
            onChange()
        }
    }

    init {
        if (id != null) cm.registerTorchCallback(callback, handler)
    }

    fun toggle() {
        id?.let { runCatching { cm.setTorchMode(it, !on) } }
    }

    fun release() {
        if (id != null) runCatching { cm.unregisterTorchCallback(callback) }
    }
}
