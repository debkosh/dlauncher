package app.dlauncher

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView

/**
 * The Calm surface (docs/ux/calm.md): the clock, and the first few Frequent apps as names,
 * bottom-anchored in thumb reach. Same layout model as Quick, so switching loses nothing.
 */
@SuppressLint("ViewConstructor")
class CalmView(private val home: HomeActivity) : FrameLayout(home), Surface {
    override val view: View get() = this
    private val l = home.l
    private val d = resources.displayMetrics.density
    private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val fg = if (dark) 0xE6FFFFFF.toInt() else 0xE6000000.toInt()
    private val dim = if (dark) 0x8CFFFFFF.toInt() else 0x8C000000.toInt()

    private val clock = LinearLayout(home).apply { orientation = LinearLayout.VERTICAL }
    private val time = TextClock(home)
    private val date = TextClock(home)
    private val list = LinearLayout(home).apply { orientation = LinearLayout.VERTICAL }
    private val rowH = (56 * d).toInt()

    init {
        setBackgroundColor(if (dark) 0xFF0B0B0C.toInt() else 0xFFF6F6F4.toInt())
        time.apply {
            format12Hour = "h:mm"; format24Hour = "HH:mm"; textSize = 56f; setTextColor(fg)
            typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
            contentDescription = "Time, opens clock"
            setOnClickListener { start(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        }
        date.apply {
            format12Hour = "EEE d MMMM"; format24Hour = "EEE d MMMM"; textSize = 16f; setTextColor(dim)
            minHeight = (48 * d).toInt(); gravity = Gravity.CENTER_VERTICAL
            setOnClickListener {
                val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
                    .appendPath(System.currentTimeMillis().toString()).build()
                start(Intent(Intent.ACTION_VIEW, uri))
            }
        }
        clock.addView(time); clock.addView(date)
        addView(clock, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            marginStart = (28 * d).toInt()
        })
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        // A long press on empty space: the pages view's bar, without pages (pages-view.md, Calm).
        setOnLongClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); openBar(); true }
        refresh()
    }

    // Light Calm needs dark status bar icons; Quick and dark Calm keep the light ones.
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        @Suppress("DEPRECATION")
        if (!dark) rootView.systemUiVisibility = rootView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
    }

    override fun onDetachedFromWindow() {
        @Suppress("DEPRECATION")
        rootView.systemUiVisibility = rootView.systemUiVisibility and
            (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()
        super.onDetachedFromWindow()
    }

    private fun start(i: Intent) {
        try { home.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }

    private var bar: View? = null
    private var insetBottom = 0

    private fun openBar() {
        if (bar != null) return
        val b = FrameLayout(home).apply {
            setBackgroundColor(0x80000000.toInt()); alpha = 0f
            setOnClickListener { closeBar() }
            addView(homeBar(home, listOf(
                Triple(R.drawable.ic_wallpaper, "Wallpaper") { closeBar(); wallpaperPicker(home) },
                Triple(R.drawable.ic_dock, "Quick") { closeBar(); home.root.switchSurface() },
                Triple(R.drawable.ic_tune, "Settings") { closeBar(); home.openSettings() })),
                LayoutParams(LayoutParams.MATCH_PARENT, (112 * d).toInt(), Gravity.BOTTOM).apply { bottomMargin = insetBottom })
        }
        addView(b, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        b.getChildAt(0).translationY = 24 * d
        b.animate().alpha(1f).setDuration(250).start(); b.getChildAt(0).animate().translationY(0f).setDuration(250).start()
        list.animate().alpha(0f).setDuration(150).start()
        bar = b
    }

    private fun closeBar() {
        val b = bar ?: return
        bar = null
        b.animate().alpha(0f).setDuration(150).withEndAction { removeView(b) }.start()
        list.animate().alpha(1f).setDuration(150).start()
    }

    override fun busy(): Boolean = bar != null
    override fun back() = closeBar()
    override fun home() = closeBar()

    override fun setInsets(top: Int, bottom: Int) {
        insetBottom = bottom
        (clock.layoutParams as LayoutParams).topMargin = top + (32 * d).toInt()
        (list.layoutParams as LayoutParams).bottomMargin = bottom + (40 * d).toInt()
        requestLayout()
    }

    override fun refresh() {
        val n = l.layout.pref("calmCount", 6).coerceIn(4, 8)
        val hidden = l.layout.hiddenKeys()
        val keys = if (l.catalog.apps.isEmpty()) emptyList()
        else (l.layout.slots(Layout.DOCK, Layout.DOCK_SLOTS) + l.frequent).filterNotNull()
            .filter { it !in hidden }.distinct().take(n)
        // Before any usage, the dock seeds the list (docs/ux/calm.md, "No usage yet").
        while (list.childCount < keys.size) list.addView(row())
        while (list.childCount > keys.size) list.removeViewAt(list.childCount - 1)
        keys.forEachIndexed { i, k ->
            val t = list.getChildAt(i) as TextView
            val app = l.catalog.byKey[k]
            val name = l.layout.label(k) ?: app?.label ?: k.substringBefore('/')
            t.text = if (app?.work == true) "$name  work" else name
            t.tag = k
            t.alpha = if (app == null) 0.4f else 1f
            t.contentDescription = if (app == null) "$name, not installed, opens Play Store" else name
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun row() = TextView(home).apply {
        textSize = 26f; setTextColor(fg); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL or if (l.layout.pref("calmRight", false)) Gravity.END else Gravity.START
        setPadding((28 * d).toInt(), 0, (28 * d).toInt(), 0)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, rowH)
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.alpha = 0.6f
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.alpha = 1f
            }
            false
        }
        setOnClickListener { v -> (v.tag as? String)?.let { home.launch(v, it) } }
        setOnLongClickListener { v -> (v.tag as? String)?.let { Actions.showFor(home, v, it, Place.CALM, -1) }; true }
    }
}
