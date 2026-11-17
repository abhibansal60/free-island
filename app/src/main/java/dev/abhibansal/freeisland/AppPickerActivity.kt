package dev.abhibansal.freeisland

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SearchView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.concurrent.thread

/** Checklist of launchable apps, saved as a string set under [EXTRA_KEY]. */
class AppPickerActivity : AppCompatActivity() {
    private data class App(val pkg: String, val label: String, val icon: Drawable)

    private lateinit var prefs: Prefs
    private lateinit var key: String
    private val chosen = HashSet<String>()
    private var all = emptyList<App>()
    private var shown = emptyList<App>()
    private val adapter = Adapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        key = intent.getStringExtra(EXTRA_KEY) ?: return finish()
        title = intent.getStringExtra(EXTRA_TITLE)
        chosen += prefs.apps(key)
        val dp = resources.displayMetrics.density
        val search = SearchView(this).apply {
            queryHint = intent.getStringExtra(EXTRA_TITLE) + ": search apps"
            setIconifiedByDefault(false)
            setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(q: String?) = true
                override fun onQueryTextChange(q: String?): Boolean { filter(q.orEmpty()); return true }
            })
        }
        val list = ListView(this).apply { adapter = this@AppPickerActivity.adapter }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(search)
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding((8 * dp).toInt(), bars.top, (8 * dp).toInt(), bars.bottom)
            insets
        }
        setContentView(root)

        thread {
            val pm = packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != packageName }
                .map { App(it.packageName, pm.getApplicationLabel(it).toString(), pm.getApplicationIcon(it as ApplicationInfo)) }
                // Chosen apps first so the user sees their picks.
                .sortedWith(compareBy({ it.pkg !in chosen }, { it.label.lowercase() }))
            runOnUiThread { all = apps; filter(search.query.toString()) }
        }
    }

    private fun filter(q: String) {
        shown = if (q.isBlank()) all else all.filter { it.label.contains(q, true) || it.pkg.contains(q, true) }
        adapter.notifyDataSetChanged()
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, convert: View?, parent: ViewGroup): View {
            val dp = resources.displayMetrics.density
            val row = convert as? LinearLayout ?: LinearLayout(this@AppPickerActivity).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding((8 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt())
                addView(ImageView(context), LinearLayout.LayoutParams((40 * dp).toInt(), (40 * dp).toInt()))
                addView(TextView(context).apply { textSize = 16f; setPadding((14 * dp).toInt(), 0, 0, 0) },
                    LinearLayout.LayoutParams(0, -2, 1f))
                addView(CheckBox(context).apply { isClickable = false; isFocusable = false })
            }
            val app = shown[i]
            (row.getChildAt(0) as ImageView).setImageDrawable(app.icon)
            (row.getChildAt(1) as TextView).text = app.label
            (row.getChildAt(2) as CheckBox).isChecked = app.pkg in chosen
            row.setOnClickListener {
                if (!chosen.add(app.pkg)) chosen.remove(app.pkg)
                prefs.setApps(key, HashSet(chosen))
                notifyDataSetChanged()
            }
            return row
        }
    }

    companion object {
        const val EXTRA_KEY = "key"
        const val EXTRA_TITLE = "title"
    }
}
