package app.dlauncher

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The world clock's cities (docs/ux/widgets.md): his cities in order, each with a drag handle
 * and a remove ✕, and an Add city search over city and country names.
 */
class CitiesActivity : Activity() {
    private val l get() = Launcher.instance
    private val d get() = resources.displayMetrics.density
    private lateinit var id: String
    private lateinit var list: LinearLayout
    private lateinit var query: EditText
    // Light or dark with the phone, as Launcher settings is.
    private val pal by lazy { Palette.of(this) }
    private val bg get() = pal.bg
    private val fg get() = pal.onSurface
    private val dim get() = pal.variant

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getStringExtra(EXTRA_ID) ?: return finish()
        window.statusBarColor = bg; window.navigationBarColor = bg
        @Suppress("DEPRECATION")
        if (!pal.dark) window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); fitsSystemWindows = true }
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_back); setColorFilter(fg); scaleType = ImageView.ScaleType.CENTER
                contentDescription = "Back"; setOnClickListener { finish() }
            }, LinearLayout.LayoutParams((56 * d).toInt(), (64 * d).toInt()))
            addView(TextView(context).apply { text = "Cities"; textSize = 22f; setTextColor(fg) })
        })
        query = EditText(this).apply {
            hint = "Add city"; setHintTextColor(dim); setTextColor(fg); textSize = 16f; isSingleLine = true
            background = roundRect(pal.card, 28 * d)
            setPadding((20 * d).toInt(), 0, (20 * d).toInt(), 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = build()
            })
        }
        root.addView(query, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (56 * d).toInt()).apply {
            val m = (16 * d).toInt(); setMargins(m, 0, m, (8 * d).toInt())
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        build()
    }

    private fun cities(): MutableList<JSONObject> {
        val a = l.layout.widget(id)?.state?.optJSONArray("cities") ?: return mutableListOf()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.toMutableList()
    }

    private fun save(cs: List<JSONObject>) {
        val w = l.layout.widget(id) ?: return
        l.layout.putWidget(w.copy(state = JSONObject(w.state.toString()).put("cities", JSONArray(cs))))
    }

    private fun build() {
        list.removeAllViews()
        val q = query.text.toString()
        if (q.isNotBlank()) {
            val hits = CitySearch.search(q, WorldClock.cities())
            if (hits.isEmpty()) list.addView(line("No city or country named '$q'", dim))
            hits.forEach { h ->
                list.addView(row(h.label, "${h.city.country.ifEmpty { h.city.zone }} · ${now(h.city.zone)}", null) {
                    save(cities() + JSONObject().put("zone", h.city.zone).put("name", h.label))
                    query.setText("")
                })
            }
            return
        }
        val cs = cities()
        if (cs.isEmpty()) list.addView(line("Add the cities you keep time with. Your own time is always shown.", dim))
        cs.forEachIndexed { i, o -> list.addView(cityRow(i, o)) }
    }

    private fun now(zone: String) = try {
        ZonedDateTime.now(ZoneId.of(zone)).format(java.time.format.DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(this)) "H:mm" else "h:mm a"))
    } catch (_: Exception) { "" }

    private fun line(t: String, color: Int) = TextView(this).apply {
        text = t; textSize = 14f; setTextColor(color); setPadding((24 * d).toInt(), (16 * d).toInt(), (24 * d).toInt(), (16 * d).toInt())
    }

    private fun row(title: String, sub: String, handle: View?, onTap: (() -> Unit)?): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = (64 * d).toInt()
        setPadding(if (handle == null) (24 * d).toInt() else 0, 0, 0, 0)
        handle?.let { addView(it, LinearLayout.LayoutParams((56 * d).toInt(), (64 * d).toInt())) }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply { text = title; textSize = 16f; setTextColor(fg) })
            addView(TextView(context).apply { text = sub; textSize = 13f; setTextColor(dim) })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (onTap != null) {
            background = with(android.util.TypedValue()) { theme.resolveAttribute(android.R.attr.selectableItemBackground, this, true); getDrawable(resourceId) }
            setOnClickListener { onTap() }
        }
    }

    /** One of his cities: drag the handle to reorder, ✕ to remove. */
    @SuppressLint("ClickableViewAccessibility")
    private fun cityRow(i: Int, o: JSONObject): View {
        val handle = ImageView(this).apply { setImageResource(R.drawable.ic_grip); setColorFilter(dim); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Reorder" }
        val zone = o.optString("zone")
        val r = row(o.optString("name"), now(zone), handle, null)
        r.addView(TextView(this).apply {
            text = "✕"; textSize = 18f; setTextColor(dim); gravity = Gravity.CENTER; contentDescription = "Remove"
            setOnClickListener { save(cities().also { it.removeAt(i) }); build() }
        }, LinearLayout.LayoutParams((56 * d).toInt(), (64 * d).toInt()))
        var startY = 0f
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startY = e.rawY; r.elevation = 8 * d; r.setBackgroundColor(pal.card); r.parent.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> r.translationY = e.rawY - startY
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val to = (i + Math.round(r.translationY / r.height.coerceAtLeast(1))).coerceIn(0, list.childCount - 1)
                    if (to != i) save(cities().also { it.add(to, it.removeAt(i)) })
                    build()
                }
            }
            true
        }
        return r
    }

    companion object { const val EXTRA_ID = "widget" }
}
