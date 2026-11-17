package dev.abhibansal.freeisland

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast

/** Android owns the sliders; OEMs without the panel fall back to their sound settings. */
internal fun openVolumePanel(context: Context) {
    val opened = runCatching {
        context.startActivity(Intent(Settings.Panel.ACTION_VOLUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
    if (!opened) runCatching {
        context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Toast.makeText(context, R.string.volume_unavailable, Toast.LENGTH_SHORT).show() }
}
