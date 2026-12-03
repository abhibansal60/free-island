package dev.abhibansal.freeisland

import android.content.Intent
import android.net.Uri
import androidx.preference.Preference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReportProblemTest {
    @Test fun `report a problem opens a draft to the maintainer with the facts a bug needs and no more`() {
        ShadowBuild.setManufacturer("Acme")
        ShadowBuild.setModel("Phone 7 & co")
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val fragment = activity.supportFragmentManager.findFragmentById(android.R.id.content) as MainActivity.SettingsFragment
            fragment.findPreference<Preference>("report")!!.performClick()
            val sent = shadowOf(activity).nextStartedActivity
            assertEquals(Intent.ACTION_SENDTO, sent.action)
            // Read the address as a mail app should: split the encoded query first, then decode. (android.net.MailTo
            // decodes first, so it cuts a value at "&".)
            val address = sent.data!!.encodedSchemeSpecificPart
            assertEquals("mailto", sent.data!!.scheme)
            assertEquals("townlabshq@gmail.com", address.substringBefore('?'))
            val query = address.substringAfter('?').split('&').associate { it.substringBefore('=') to Uri.decode(it.substringAfter('=')) }
            val version = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
            val subject = "Free Island $version: problem"
            val body = "What happened:\n\n\n---\nFree Island $version\nAndroid 14 (API 34)\nAcme Phone 7 & co\n"
            assertEquals(mapOf("subject" to subject, "body" to body), query)
            // Mail apps that ignore the address's query still get the same draft.
            assertEquals(subject, sent.getStringExtra(Intent.EXTRA_SUBJECT))
            assertEquals(body, sent.getStringExtra(Intent.EXTRA_TEXT))
        } finally { controller.destroy() }
    }
}
