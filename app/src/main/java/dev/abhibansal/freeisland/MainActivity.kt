package dev.abhibansal.freeisland

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.security.advancedprotection.AdvancedProtectionManager
import androidx.activity.result.contract.ActivityResultContracts
import android.text.style.TtsSpan
import android.text.SpannableString
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(android.R.id.content, SettingsFragment()).commit()
        }
    }

    private companion object { const val REPORT_TO = "townlabshq@gmail.com" }

    class SettingsFragment : PreferenceFragmentCompat() {
        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            val prefs = Prefs(requireContext())
            if (!prefs.sp.contains("border")) prefs.sp.edit { putString("border", prefs.border) }
            setPreferencesFromResource(R.xml.prefs, rootKey)
            click("perm_a11y") {
                if (advancedProtection()) explain(R.string.aapm_title, R.string.aapm, withButton = false)
                else disclose(R.string.disclose_a11y_title, R.string.disclose_a11y, ::openAccessibility)
            }
            click("help_gone") { explain(R.string.help_gone_title, R.string.help_gone) }
            click("help_bank") { explain(R.string.help_bank_title, R.string.help_bank) }
            click("report") { reportProblem() }
            click("perm_notif") {
                // Access is granted but Android dropped the listener: ask for it back instead of sending the user
                // to grant it again.
                if (notifsGranted() && IslandListener.instance == null) {
                    runCatching { NotificationListenerService.requestRebind(component(IslandListener::class.java)) }
                    return@click toast("Reconnecting notifications")
                }
                // Straight to Free Island's own switch, else the list.
                disclose(R.string.disclose_notif_title, R.string.disclose_notif) {
                    open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(IslandListener::class.java).flattenToString()),
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            }
            click("perm_bt") { bluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT) }
            click("perm_battery") { askBattery() }
            click("save_settings") { saveFile.launch("free-island-settings.txt") }
            click("load_settings") { loadFile.launch(arrayOf("text/plain", "application/octet-stream")) }
            click(MY_UPI_QR) {
                startActivity(Intent(requireContext(), UpiQrActivity::class.java))
            }
            click("demo") { IslandService.instance?.demo() ?: noIsland() }
            listOf(
                Prefs.APPS_HIDE to "Hide the island in",
                Prefs.APPS_BLOCK to "Never pop up for",
                Prefs.APPS_ONGOING to "Also show ongoing from",
                Prefs.APPS_SHORTCUTS to "Shortcuts",
            ).forEach { (key, title) ->
                click(key) {
                    startActivity(Intent(requireContext(), AppPickerActivity::class.java)
                        .putExtra(AppPickerActivity.EXTRA_KEY, key)
                        .putExtra(AppPickerActivity.EXTRA_TITLE, title))
                }
            }
        }

        private val refresh = { showReadiness() }

        // Services connect and drop while this screen is visible; redraw then, and hold no reference once hidden.
        override fun onStart() { super.onStart(); ReadinessWatch.watch(refresh) }
        override fun onStop() { ReadinessWatch.unwatch(refresh); super.onStop() }

        override fun onResume() {
            super.onResume()
            val ctx = requireContext()
            showReadiness()
            status("perm_bt", ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)
            status("perm_battery", ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName))
            val prefs = Prefs(ctx)
            listOf(Prefs.APPS_HIDE, Prefs.APPS_BLOCK, Prefs.APPS_ONGOING, Prefs.APPS_SHORTCUTS).forEach { key ->
                findPreference<Preference>(key)?.summary = "${prefs.apps(key).size} apps chosen"
            }
        }

        private fun showReadiness() {
            val facts = ReadyFacts(
                islandEnabled = islandEnabled(),
                islandShown = IslandService.instance?.shown() == true,
                islandFailed = IslandService.windowFailed,
                notifsGranted = notifsGranted(),
                notifsConnected = IslandListener.instance != null,
                advancedProtection = advancedProtection(),
            )
            val readiness = readiness(facts)
            status("perm_a11y", facts.islandShown)
            status("perm_notif", facts.notifsGranted)
            findPreference<Preference>("perm_a11y")?.summary =
                if (readiness == Readiness.BLOCKED) "Blocked by Advanced Protection: tap to see why" else "Accessibility: Free Island"
            findPreference<Preference>("status")?.summary = when (readiness) {
                Readiness.BLOCKED -> "Can't run while Advanced Protection is on"
                Readiness.OFF -> "Off: do step 1"
                Readiness.STARTING -> "Starting. If this stays, turn step 1 off and on again"
                Readiness.FAILED -> "Android didn't let the island start: turn step 1 off and on again"
                Readiness.NEEDS_NOTIFS -> "On, but notifications, music and calls need step 2"
                Readiness.NOTIFS_CONNECTING -> "On. Notifications are connecting; if this stays, tap step 2"
                Readiness.READY -> "Ready: the island is running"
            }
        }

        private fun islandEnabled(): Boolean {
            val on = Settings.Secure.getString(requireContext().contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val island = component(IslandService::class.java)
            return on.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == island }
        }

        private fun notifsGranted() = requireContext().getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(component(IslandListener::class.java))

        private fun status(key: String, ok: Boolean) {
            val pref = findPreference<Preference>(key) ?: return
            val base = pref.title.toString().removeSuffix("  ✓")
            // TalkBack reads the tick as "done", not "check mark".
            pref.title = if (!ok) base else SpannableString("$base  ✓").apply {
                setSpan(TtsSpan.TextBuilder("done").build(), length - 1, length, 0)
            }
        }

        /** After "Don't allow" twice, Android stops asking; send the user to App info instead of doing nothing. */
        private val bluetooth = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted || shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)) return@registerForActivityResult
            Toast.makeText(requireContext(), "Open Permissions, then Nearby devices, and allow it", Toast.LENGTH_LONG).show()
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", requireContext().packageName, null)))
        }

        private val saveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            uri ?: return@registerForActivityResult
            val text = writeSettings(Prefs(requireContext()).sp.all)
            val saved = runCatching { requireContext().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
            toast(if (saved.isSuccess) "Settings saved" else "Couldn't save the file")
        }

        private val loadFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri ?: return@registerForActivityResult
            // A settings file is a few KB; anything bigger is not one.
            val text = runCatching { requireContext().contentResolver.openInputStream(uri)!!.use { String(it.readNBytes(64 * 1024)) } }
            val settings = text.getOrNull()?.let(::readSettings).orEmpty()
            if (settings.isEmpty()) return@registerForActivityResult toast("That file has no Free Island settings")
            Prefs(requireContext()).sp.edit(commit = true) {
                clear()
                settings.forEach { (k, v) ->
                    when (v) {
                        is Boolean -> putBoolean(k, v)
                        is Int -> putInt(k, v)
                        is String -> putString(k, v)
                        is Set<*> -> putStringSet(k, v.map { it.toString() }.toSet())
                    }
                }
            }
            toast("Settings loaded")
            requireActivity().recreate()
        }

        private fun toast(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

        private fun click(key: String, block: () -> Unit) {
            findPreference<Preference>(key)?.setOnPreferenceClickListener { block(); true }
        }

        /** Opens a prefilled draft in the user's own email app; what happens to it from there is theirs. */
        private fun reportProblem() {
            val ctx = requireContext()
            val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            val subject = "Free Island $version: problem"
            val body = "What happened:\n\n\n---\nFree Island $version\n" +
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n${Build.MANUFACTURER} ${Build.MODEL}\n"
            val draft = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$REPORT_TO?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"))
                .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body)
            if (runCatching { startActivity(draft) }.isSuccess) return
            MaterialAlertDialogBuilder(ctx)
                .setTitle("Report a problem")
                .setMessage("No email app was found. Write to $REPORT_TO")
                .setPositiveButton(android.R.string.ok, null)
                .show()
                .findViewById<TextView>(android.R.id.message)?.setTextIsSelectable(true)
        }

        private fun advancedProtection() = Build.VERSION.SDK_INT >= 36 && runCatching {
            requireContext().getSystemService(AdvancedProtectionManager::class.java).isAdvancedProtectionEnabled
        }.getOrDefault(false)

        private fun openAccessibility() {
            // Apps can't open the per-service page; the list scrolls to Free Island where Settings supports it.
            val key = component(IslandService::class.java).flattenToString()
            open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(":settings:fragment_args_key", key)
                .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", key) }))
        }

        private fun explain(title: Int, message: Int, withButton: Boolean = true) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setMessage(message)
                .apply { if (withButton) setPositiveButton(R.string.open_a11y) { _, _ -> openAccessibility() } }
                .setNegativeButton(android.R.string.ok, null)
                .show()
        }

        /** Play policy: say what the permission reads and get a yes before sending the user to the system switch. */
        private fun disclose(title: Int, message: Int, onAgree: () -> Unit) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(R.string.disclose_agree) { _, _ -> onAgree() }
                .setNegativeButton(R.string.disclose_decline, null)
                .show()
        }

        // Play restricts REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, so open the list and let the user pick the app.
        private fun askBattery() {
            Toast.makeText(requireContext(), R.string.battery_hint, Toast.LENGTH_LONG).show()
            open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        }

        private fun component(cls: Class<*>) = ComponentName(requireContext(), cls)

        /** Some phones (Android Go, some OEM builds) lack a settings screen; a missing one must not crash the app. */
        private fun open(vararg intents: Intent) {
            if (intents.none { runCatching { startActivity(it) }.isSuccess }) {
                Toast.makeText(requireContext(), "This phone has no such settings screen", Toast.LENGTH_LONG).show()
            }
        }

        private fun noIsland() = Toast.makeText(requireContext(), "Turn on step 1 first", Toast.LENGTH_SHORT).show()
    }
}
