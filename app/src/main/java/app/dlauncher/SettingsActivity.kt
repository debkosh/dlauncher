package app.dlauncher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** Settings: one plain list. Every change is a layout-model command, so it exports and syncs. */
class SettingsActivity : Activity() {
    private lateinit var l: Launcher
    private lateinit var box: LinearLayout
    private val d get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        l = application as Launcher
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, (16 * d).toInt(), 0, (32 * d).toInt()) }
        setContentView(ScrollView(this).apply { addView(box); fitsSystemWindows = true })
    }

    private fun isHome() = DefaultHome.held(this)

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        box.removeAllViews()
        val layout = l.layout
        title("dlauncher")
        if (!isHome()) {
            box.addView(android.widget.Button(this).apply {
                text = "Make dlauncher your home"; textSize = 17f
                setOnClickListener { makeHome() }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (56 * d).toInt()).apply {
                val m = (24 * d).toInt(); setMargins(m, (8 * d).toInt(), m, (8 * d).toInt())
            })
        }

        section("Setup")
        row("Default home", if (isHome()) "dlauncher is your home" else "Tap to make dlauncher your home") { makeHome() }
        row("Usage access", if (l.usage.granted()) "Allowed: Frequent and recent use every app you open"
            else "Off: only apps opened here are counted. Tap to allow") {
            UsageAccess.open(this)
        }

        section("Look")
        row("Surface", if (layout.surface == "calm") "Calm: names only" else "Quick: icons, dock and Frequent") {
            layout.setPref("surface", if (layout.surface == "calm") "quick" else "calm"); build()
        }
        val order = layout.pageOrder()
        val freq = Layout.FREQUENT in order
        row("Frequent page", if (freq) "On" else "Off") {
            layout.setPageOrder(if (freq) order - Layout.FREQUENT else order.take(1) + Layout.FREQUENT + order.drop(1)); build()
        }
        val sizes = listOf("small", "medium", "large")
        val size = layout.pref("iconSize", "medium")
        row("Icon size", size.replaceFirstChar { it.uppercase() }) {
            layout.setPref("iconSize", sizes[(sizes.indexOf(size) + 1) % sizes.size]); build()
        }
        val rowsSet = layout.pref("rows", 0)
        row("Rows", if (rowsSet in 5..7) "$rowsSet" else "Automatic") {
            layout.setPref("rows", when (rowsSet) { 0 -> 5; 5 -> 6; 6 -> 7; else -> 0 }); build()
        }
        row("Columns", "${layout.columns}") { layout.setPref("columns", if (layout.columns >= 6) 4 else layout.columns + 1); build() }
        toggle("Letter strip in the drawer", layout.pref("strip", true)) { layout.setPref("strip", it) }
        val hidden = layout.hiddenKeys().toList()
        if (hidden.isNotEmpty()) row("Hidden apps", "${hidden.size}, tap to unhide") {
            val l = Launcher.instance
            val names = hidden.map { l.catalog.byKey[it]?.label ?: it.substringBefore('/') }.toTypedArray()
            android.app.AlertDialog.Builder(this).setTitle("Unhide").setItems(names) { _, i -> layout.setFlag(hidden[i], "hidden", null); build() }
                .setNegativeButton("Done", null).show()
        }
        toggle("Keyboard up when the drawer opens", layout.pref("keyboardOnOpen", false)) { layout.setPref("keyboardOnOpen", it) }
        row("Names on Calm", "${layout.pref("calmCount", 6)}") {
            val n = layout.pref("calmCount", 6); layout.setPref("calmCount", if (n >= 8) 4 else n + 1); build()
        }
        toggle("Calm names on the right", layout.pref("calmRight", false)) { layout.setPref("calmRight", it) }

        section("Updates")
        val u = l.updater
        if (u == null) row("Updates", "Not available in this build") {}
        else {
            toggle("Automatic updates", u.autoUpdate) { u.autoUpdate = it }
            row("Channel", if (u.channel == "stable") "Stable: tested releases" else "Dev: every build of main") {
                u.channel = if (u.channel == "stable") "dev" else "stable"; build()
            }
            row("Check for updates", "Version ${BuildConfig.VERSION_NAME}") { u.checkNow(this) }
        }
    }

    private fun makeHome() = DefaultHome.request(this)

    private fun title(t: String) = box.addView(TextView(this).apply {
        text = t; textSize = 28f; setPadding((24 * d).toInt(), (16 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
    })

    private fun section(t: String) = box.addView(TextView(this).apply {
        text = t.uppercase(); textSize = 12f; letterSpacing = 0.08f; alpha = 0.7f
        setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (4 * d).toInt())
    })

    private fun row(t: String, sub: String, onTap: () -> Unit) {
        box.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = (64 * d).toInt(); gravity = Gravity.CENTER_VERTICAL
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), (8 * d).toInt())
            addView(TextView(context).apply { text = t; textSize = 17f })
            addView(TextView(context).apply { text = sub; textSize = 14f; alpha = 0.7f })
            isClickable = true
            background = with(android.util.TypedValue()) {
                theme.resolveAttribute(android.R.attr.selectableItemBackground, this, true); getDrawable(resourceId)
            }
            setOnClickListener { onTap() }
        })
    }

    private fun toggle(t: String, on: Boolean, set: (Boolean) -> Unit) {
        box.addView(Switch(this).apply {
            text = t; textSize = 17f; isChecked = on
            minimumHeight = (64 * d).toInt()
            setPadding((24 * d).toInt(), 0, (24 * d).toInt(), 0)
            setOnCheckedChangeListener { _, v -> set(v) }
        })
    }

}
