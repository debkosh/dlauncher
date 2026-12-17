package app.dlauncher

import kotlin.math.roundToInt
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * Launcher settings (docs/ux/settings.md): a main page of sections, each opening one sub-page.
 * Sub-pages are views swapped in one window with a small back stack, so the push is our own
 * motion. Every change is a layout-model command and applies at once; there is no Save.
 */
class SettingsActivity : Activity() {
    companion object {
        const val PAGE = "page"
        private const val EXPORT = 1
        private const val IMPORT = 2

        /** The last import's message and way back. Not the screen's own: a new wallpaper's colours make Android rebuild it. */
        private var imported: Imported? = null
    }

    /** [until] is 0 until it is first shown. */
    private class Imported(val said: String, val undo: () -> Unit, var until: Long = 0)

    private lateinit var l: Launcher
    private lateinit var p: Palette
    private lateinit var k: Kit
    private lateinit var host: Backdrop
    private val d get() = resources.displayMetrics.density
    private val stack = ArrayList<String>()
    private var current: View? = null
    private val holesOf = HashMap<View, List<Backdrop.Hole>>()
    private var insetTop = 0
    private var insetBottom = 0
    /** The current page's rows that show state, re-read after any change. */
    private val live = ArrayList<() -> Unit>()
    private val standard = PathInterpolator(0.2f, 0f, 0f, 1f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        l = application as Launcher
        p = Palette.of(this)
        k = Kit(this, p)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            (if (p.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        host = Backdrop(this, p.bg)
        setContentView(host)
        // Opened on one page from home (PAGE): that page alone, so Back goes straight home.
        stack.addAll(savedInstanceState?.getStringArrayList("stack") ?: arrayListOf(intent.getStringExtra(PAGE) ?: "main"))
        host.setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION") val t = insets.systemWindowInsetTop
            @Suppress("DEPRECATION") val b = insets.systemWindowInsetBottom
            if (t != insetTop || b != insetBottom || current == null) { insetTop = t; insetBottom = b; show(null) }
            insets
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("stack", stack)
    }

    override fun onResume() {
        super.onResume()
        // Usage access, the default home and the wallpaper can change while he is away.
        if (current != null) show(null)
        host.post { tellImported() }
    }

    @Deprecated("Back pops a sub-page, then closes settings")
    override fun onBackPressed() {
        if (stack.size > 1) { stack.removeAt(stack.size - 1); show(false) } else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun push(name: String) { stack += name; show(true) }

    /** After a change: re-read every row that shows state. */
    private fun changed() = live.forEach { it() }

    // Navigation: push 250 ms, a 30 % slide from the right with a fade in; pop 200 ms, reversed.

    private fun show(forward: Boolean?) {
        live.clear()
        pendingHoles = ArrayList()
        val next = page(stack.last())
        holesOf[next] = pendingHoles
        val old = current
        current = next
        if (forward == null || old == null) {
            old?.let { host.removeView(it); holesOf.remove(it) }
            host.addView(next, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            host.holes.clear(); host.holes.addAll(holesOf[next].orEmpty())
            host.invalidate()
            return
        }
        // Shared axis: the old page slides 30 % away and is gone in the first third; the new one
        // slides in from the other side and fades in after, so the two pages never show at once.
        val w = host.width * 0.3f * if (forward) 1 else -1
        host.addView(next)
        host.holes.clear(); host.holes.addAll(holesOf[next].orEmpty()); host.holes.addAll(holesOf[old].orEmpty())
        next.alpha = 0f; next.translationX = w
        fun frame(f: Float) {
            old.translationX = -w * f; old.alpha = (1f - f / 0.35f).coerceIn(0f, 1f)
            next.translationX = w * (1f - f); next.alpha = ((f - 0.35f) / 0.65f).coerceIn(0f, 1f)
            host.invalidate()
        }
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (forward) 250 else 200; interpolator = standard
            addUpdateListener { frame(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    host.removeView(old); holesOf.remove(old)
                    host.holes.clear(); host.holes.addAll(holesOf[next].orEmpty()); host.invalidate()
                }
            })
            start()
        }
    }

    private fun page(name: String): View = when (name) {
        "home" -> homePage()
        "icons" -> iconsPage()
        "wallpaper" -> wallpaperPage()
        "drawer" -> drawerPage()
        "hidden" -> hiddenPage()
        "style" -> stylePage()
        "about" -> aboutPage()
        else -> mainPage()
    }

    // Frames

    /** A sub-page: a 64 dp bar with the back arrow and title, an optional pinned preview, then rows that scroll. */
    private fun frame(title: String, pinned: View?, vararg rows: View): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(k.px(4), insetTop, k.px(16), 0)
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_back); imageTintList = android.content.res.ColorStateList.valueOf(p.onSurface)
                scaleType = ImageView.ScaleType.CENTER; background = k.ripple(24f); contentDescription = "Back"
                @Suppress("DEPRECATION") setOnClickListener { onBackPressed() }
            }, LinearLayout.LayoutParams(k.px(48), k.px(48)))
            addView(k.text(title, 22f, p.onSurface).apply { setPadding(k.px(8), 0, 0, 0) })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, insetTop + k.px(64)))
        pinned?.let { col.addView(it) }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, k.px(8), 0, insetBottom + k.px(16))
            rows.forEach { addView(it) }
        }
        col.addView(ScrollView(this).apply { clipToPadding = false; isVerticalScrollBarEnabled = false; addView(list) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return col
    }

    /** A row whose subtitle shows state is re-read after every change. */
    private fun liveRow(glyph: Int?, title: String, subtitle: (() -> String?)? = null, control: View? = null, onTap: (() -> Unit)? = null): Row =
        k.row(glyph, title, subtitle, control, onTap).also { r -> if (subtitle != null) live += { r.update() } }

    private fun pref(name: String, default: Boolean) = l.layout.pref(name, default)
    private fun pref(name: String, default: Int) = l.layout.pref(name, default)
    private fun pref(name: String, default: String) = l.layout.pref(name, default)
    private fun set(name: String, value: Any) { l.layout.setPref(name, value); changed() }

    // Main page

    private class Section(val key: String, val title: String, val glyph: Int, val dark: Int, val light: Int, val subtitle: () -> String)

    private fun mainPage(): View {
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, insetBottom + k.px(16)) }
        list.addView(k.text("Launcher settings", 28f, p.onSurface).apply {
            gravity = Gravity.BOTTOM; setPadding(k.px(16), insetTop, k.px(16), k.px(16))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, insetTop + k.px(96)))
        if (!DefaultHome.held(this)) list.addView(banner())
        val sections = listOf(
            Section("home", "Home screen", R.drawable.ic_home, 0xFF7FADFA.toInt(), 0xFF1F63D6.toInt()) { homeSummary() },
            Section("icons", "Icons", R.drawable.ic_squircle, 0xFF66D9E8.toInt(), 0xFF0B7285.toInt()) { iconsSummary() },
            Section("wallpaper", "Wallpaper", R.drawable.ic_image, 0xFFF48A8A.toInt(), 0xFFC93B3B.toInt()) {
                if (pref("wallpaperScroll", true)) "Moves with pages" else "Stays still"
            },
            Section("drawer", "App drawer", R.drawable.ic_apps, 0xFFF7B955.toInt(), 0xFFB86E00.toInt()) { drawerSummary() },
            Section("style", "Style", R.drawable.ic_palette, 0xFFBB97F5.toInt(), 0xFF7240D6.toInt()) {
                if (l.layout.surface == "calm") "Calm: names only" else "Quick: icons, dock and Frequent"
            },
            Section("phone", "Phone settings", R.drawable.ic_gear, 0xFFB4B7BF.toInt(), 0xFF5D6069.toInt()) { "Opens Android settings" },
            Section("about", "About and updates", R.drawable.ic_info, 0xFF5FCB8B.toInt(), 0xFF1E8A4A.toInt()) { aboutSummary() },
        )
        for (s in sections) list.addView(sectionRow(s))
        return ScrollView(this).apply { clipToPadding = false; isVerticalScrollBarEnabled = false; addView(list) }
    }

    /** 72 dp: a 40 dp circle of the hue at 16 % holding the glyph, then the title and its current state. */
    private fun sectionRow(s: Section): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        minimumHeight = k.px(72); setPadding(k.px(16), k.px(8), k.px(16), k.px(8))
        background = k.ripple()
        val hue = if (p.dark) s.dark else s.light
        addView(FrameLayout(context).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor((hue and 0x00FFFFFF) or 0x29000000) }
            addView(k.glyph(s.glyph, hue), FrameLayout.LayoutParams(k.px(24), k.px(24), Gravity.CENTER))
        }, LinearLayout.LayoutParams(k.px(40), k.px(40)).apply { marginEnd = k.px(16) })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(k.text(s.title, 16f, p.onSurface))
            addView(k.text(s.subtitle(), 14f, p.variant))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (s.key == "phone") addView(k.glyph(R.drawable.ic_open_new, p.variant))
        setOnClickListener {
            if (s.key == "phone") try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
            else push(s.key)
        }
    }

    private fun banner(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = roundRect(p.primaryContainer, 20 * d)
        setPadding(k.px(16), k.px(16), k.px(16), k.px(16))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(k.text("dlauncher isn't your home yet", 16f, p.onPrimaryContainer, bold = true))
            addView(k.text("The home button still opens the old launcher", 14f, p.onPrimaryContainer))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = k.px(12) })
        addView(k.filledButton("Set") { DefaultHome.request(this@SettingsActivity) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, k.px(40)))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            val m = k.px(16); setMargins(m, 0, m, k.px(8))
        }
    }

    // Summaries: each section's current state, on the main page.

    private fun rowsNow(): Int = pref("rows", 0).takeIf { it in 5..7 }
        ?: QuickView.autoRows(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels.coerceAtLeast(host.height), insetTop, insetBottom, d)
    private fun frequentOn() = Layout.FREQUENT in l.layout.pageOrder()

    private fun homeSummary() = listOfNotNull("${l.layout.columns} × ${rowsNow()} grid", if (pref("pageDots", true)) "page dots" else null,
        if (frequentOn()) "Frequent page" else null).joinToString(", ")

    private fun sizeWord() = when (Cell.iconDp()) { 40 -> "Smallest"; 46 -> "Small"; 58 -> "Large"; 64 -> "Largest"; else -> "Medium" }
    private fun shapeWord(sh: String = IconShape.current()) = when (sh) { "circle" -> "circle"; "squircle" -> "squircle"; "rounded" -> "rounded"; "square" -> "square"; else -> "phone's shape" }
    private fun iconsSummary() = "${sizeWord()}, ${shapeWord()}, " + if (pref("iconNames", true)) "names shown" else "no names"

    private fun drawerSummary(): String {
        val n = l.layout.hiddenKeys().size
        return listOf(if (pref("strip", true)) "Letter strip" else "No letter strip",
            when (n) { 0 -> "no hidden apps"; 1 -> "1 hidden app"; else -> "$n hidden apps" }).joinToString(", ")
    }

    private fun aboutSummary(): String {
        val u = l.updater ?: return BuildConfig.VERSION_NAME
        return BuildConfig.VERSION_NAME + if (u.autoUpdate) ", updates automatically" else ", updates off"
    }

    // Home screen

    /**
     * Columns, rows, spacing, or icon size and names (which move auto rows) changed (settings.md):
     * every app keeps its row and column while
     * both still exist; the ones past the new edge move, in reading order, to new pages at the end,
     * never dropped. Undo for 4 s puts the setting, the pages and every slot back as they were.
     */
    private fun resize(name: String, value: Any, old: Any? = null) {
        val lay = l.layout
        val oldCols = pref("columns", 0)
        val oldRows = pref("rows", 0)
        val oldSpacing = lay.spacing.key
        val cols0 = lay.columns; val rows0 = rowsNow()
        set(name, value)
        val cols1 = lay.columns; val rows1 = rowsNow()
        if (cols1 == cols0 && rows1 == rows0) return
        val before = cols0 * rows0; val after = cols1 * rows1
        val order = lay.pageOrder()
        val own = lay.ownPageNames()
        val saved = own.associateWith { lay.slots(it, before) }
        val moved = ArrayList<String>()
        own.forEach { n ->
            val (out, gone) = regrid(saved.getValue(n), cols0, cols1, rows1)
            moved += gone
            (0 until maxOf(before, after)).forEach { i -> val k = out.getOrNull(i); if (lay.slot(n, i) != k) lay.setSlot(n, i, k) }
        }
        // Widgets keep their row and column too, cut back at the new edges; a full-page one fills the new page.
        val widgetsBefore = lay.widgets()
        widgetsBefore.forEach { w ->
            val s = WidgetGeometry.refit(w.span, w.full, cols1, rows1)
            if (s != w.span) lay.putWidget(w.copy(span = s, was = w.was?.let { WidgetGeometry.refit(it, false, cols1, rows1) }))
        }
        val added = ArrayList<String>()
        moved.chunked(after).forEach { chunk ->
            val n = lay.newPageName()
            chunk.forEachIndexed { i, key -> lay.setSlot(n, i, key) }
            lay.setPageOrder(lay.pageOrder() + n)
            added += n
        }
        changed()
        if (moved.isEmpty()) return
        val where = if (added.size == 1) "a new page" else "${added.size} new pages"
        k.snackbar(host, insetBottom, "${moved.size} ${if (moved.size == 1) "app" else "apps"} moved to $where") {
            added.forEach { n -> (0 until after).forEach { i -> if (lay.slot(n, i) != null) lay.setSlot(n, i, null) } }
            saved.forEach { (n, keys) -> (0 until maxOf(before, after)).forEach { i -> val k = keys.getOrNull(i); if (lay.slot(n, i) != k) lay.setSlot(n, i, k) } }
            lay.setPageOrder(order)
            widgetsBefore.forEach { lay.putWidget(it) }
            lay.setPref("columns", oldCols); lay.setPref("rows", oldRows); lay.setPref("spacing", oldSpacing)
            if (old != null) lay.setPref(name, old)
            show(null)
        }
    }

    private fun homePage(): View {
        val cols = Segmented(k, listOf(0, 4, 5, 6), pref("columns", 0).takeIf { it in 4..6 } ?: 0, label = { if (it == 0) "Auto" else "$it" }) { resize("columns", it) }
        val spacing = Segmented(k, Layout.Spacing.values().toList(), l.layout.spacing, widthDp = 80, label = { it.label }) { resize("spacing", it.key) }
        val rows = Segmented(k, listOf(0, 5, 6, 7), pref("rows", 0).takeIf { it in 5..7 } ?: 0, label = { if (it == 0) "Auto" else "$it" }) { resize("rows", it) }
        val order = l.layout.pageOrder()
        val freq = k.switch(Layout.FREQUENT in order) { on ->
            val o = l.layout.pageOrder()
            l.layout.setPageOrder(if (!on) o - Layout.FREQUENT else if (Layout.FREQUENT in o) o else o.take(1) + Layout.FREQUENT + o.drop(1))
            changed()
        }
        val usage = liveRow(R.drawable.ic_bars, "Usage access", {
            if (l.usage.granted()) "On: counts every app you open" else "Off: counts only apps opened here"
        }) { UsageAccess.open(this) }
        live += { usage.visibility = if (frequentOn()) View.VISIBLE else View.GONE }
        changed()
        return frame("Home screen", homePreview(),
            k.header("Layout"),
            liveRow(R.drawable.ic_grid, "Columns", { "Auto fits your screen" }, cols),
            liveRow(R.drawable.ic_grid, "Rows", null, rows),
            liveRow(R.drawable.ic_size, "Spacing", null, spacing),
            liveRow(R.drawable.ic_dots, "Page dots", null, k.switch(pref("pageDots", true)) { set("pageDots", it) }),
            k.header("Frequent"),
            liveRow(R.drawable.ic_trending, "Frequent page", { "Your most used apps, after home" }, freq),
            usage,
            k.header("Wallpaper"),
            wallSlider("Dim", HomeActivity.WALLPAPER_DIM, HomeActivity.MAX_DIM) { if (it < 0.005) "Off" else "${(it / HomeActivity.MAX_DIM * 100).roundToInt()} %" },
            wallSlider("Blur", HomeActivity.WALLPAPER_BLUR, 1.0, note = "On dlauncher scenes") { if (it < 0.01) "Off" else "${(it * 100).roundToInt()} %" },
            liveRow(R.drawable.ic_title, "Label shadows", { "Under names and text on the wallpaper" },
                Segmented(k, listOf("off", "soft", "strong"), pref(Ink.SHADOW, "soft"), widthDp = 68, label = { it.replaceFirstChar(Char::uppercase) }) { set(Ink.SHADOW, it) }),
        )
    }

    /**
     * A wallpaper slider for every wallpaper (our scene reads both, home dims any other and blurs none).
     * Written once the finger rests, so the scene isn't redrawn at every step of a drag.
     */
    private fun wallSlider(title: String, name: String, max: Double, note: String? = null, shows: (Double) -> String): View {
        var v = l.layout.pref(name, 0.0)
        val value = k.text(shows(v), 14f, p.variant)
        val save = Runnable { set(name, v) }
        val s = Slider(this, k, (v / max).toFloat()) { at ->
            v = at * max; value.text = shows(v)
            host.removeCallbacks(save); host.postDelayed(save, 250)
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(k.px(56), k.px(8), k.px(16), 0)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(k.text(title, 16f, p.onSurface), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(value)
            })
            note?.let { addView(k.text(it, 14f, p.variant)) }
            addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(40)))
        }
    }

    // Previews: the real Cell and Grid that home uses, so they can't drift from it.

    /** A card that takes every touch, so nothing in a preview opens or drags. */
    private inner class Still : FrameLayout(this@SettingsActivity) {
        override fun onInterceptTouchEvent(ev: android.view.MotionEvent) = true
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: android.view.MotionEvent) = true
    }

    /** Lays [child] out at [vw] × [vh] and shows it scaled down to fit, centred. */
    private inner class Scaled(private val child: View, private val vw: Int, private val vh: Int) : ViewGroup(this@SettingsActivity) {
        init { addView(child) }
        override fun onMeasure(w: Int, h: Int) {
            child.measure(MeasureSpec.makeMeasureSpec(vw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(vh, MeasureSpec.EXACTLY))
            setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val s = minOf((r - l).toFloat() / vw, (b - t).toFloat() / vh)
            val left = ((r - l) - vw * s) / 2; val top = ((b - t) - vh * s) / 2
            child.pivotX = 0f; child.pivotY = 0f; child.scaleX = s; child.scaleY = s
            child.layout(left.toInt(), top.toInt(), left.toInt() + vw, top.toInt() + vh)
        }
    }

    private fun previewCell(key: String?, labels: Boolean) = Cell(this, labels, Color.WHITE).apply {
        bind(key?.let { l.catalog.byKey[it] }, key, key?.let { l.layout.label(it) })
        isClickable = false
    }

    /**
     * Home screen preview (pinned, 240 dp): his home page drawn small at its real proportions, with
     * his grid, names, page dots and dock, on his wallpaper. Redrawn on any change here or on Icons.
     */
    private fun homePreview(): View {
        val card = Still()
        card.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(240)).apply {
            val m = k.px(16); setMargins(m, k.px(4), m, k.px(8))
        }
        card.background = GradientDrawable().apply { cornerRadius = 20 * d; setStroke(k.px(1), p.outlineVariant) }
        hole(card, 20f)
        val draw = { card.removeAllViews(); card.addView(Scaled(miniHome(), resources.displayMetrics.widthPixels, screenH()), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
        live += draw; draw()
        return card
    }

    private fun screenH() = maxOf(resources.displayMetrics.heightPixels, host.height)

    /** His home page as home lays it out (QuickView): grid, dot strip, dock. */
    private fun miniHome(): View {
        val w = resources.displayMetrics.widthPixels; val h = screenH()
        val cols = l.layout.columns; val rows = rowsNow()
        val side = k.px(l.layout.spacing.margin)
        val dockH = QuickView.dockBand(d)
        val dotsH = k.px(QuickView.DOTS_DP)
        val gridBottom = h - insetBottom - dockH - dotsH
        val names = pref("iconNames", true)
        val frame = FrameLayout(this)
        // A thin outline, so the small screen reads as a phone.
        frame.foreground = GradientDrawable().apply { cornerRadius = 36 * d; setStroke(k.px(3), 0x66FFFFFF) }
        val grid = Grid(this, cols, rows = rows).apply { setPadding(side, insetTop + k.px(8), side, 0) }
        l.layout.slots(l.layout.homePage(), rows * cols).forEach { grid.addView(previewCell(it, names)) }
        frame.addView(grid, FrameLayout.LayoutParams(w, gridBottom))
        if (pref("pageDots", true)) {
            val n = l.layout.pageOrder().size
            val at = l.layout.pageOrder().indexOf(l.layout.homePage())
            frame.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
                if (n > 1) for (i in 0 until n) addView(View(context).apply { background = roundRect(Color.WHITE, 3 * d); alpha = if (i == at) 1f else 0.4f },
                    LinearLayout.LayoutParams(k.px(6), k.px(6)).apply { val m = k.px(4); setMargins(m, 0, m, 0) })
            }, FrameLayout.LayoutParams(w, dotsH).apply { topMargin = gridBottom })
        }
        val dock = Grid(this, Layout.DOCK_SLOTS).apply { setPadding(side, 0, side, 0) }
        l.layout.slots(Layout.DOCK, Layout.DOCK_SLOTS).forEach { dock.addView(previewCell(it, false)) }
        frame.addView(dock, FrameLayout.LayoutParams(w, dockH).apply { topMargin = h - insetBottom - dockH })
        return frame
    }

    /** Icons preview (pinned, 128 dp): five of his own apps at the chosen size, shape and names, on his wallpaper. */
    private fun iconsPreview(): View {
        val card = Still()
        card.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(128)).apply {
            val m = k.px(16); setMargins(m, k.px(4), m, k.px(8))
        }
        hole(card, 20f)
        val draw = {
            card.removeAllViews()
            val g = Grid(this, 5).apply { setPadding(k.px(4), 0, k.px(4), 0) }
            homeKeys().take(5).forEach { g.addView(previewCell(it, pref("iconNames", true))) }
            card.addView(g, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL))
        }
        live += draw; draw()
        return card
    }

    // Icons

    private fun iconsPage(): View {
        // Five squares, 10 to 22 dp, for 40 to 64 dp icons.
        val size = Segmented(k, Cell.SIZES, Cell.iconDp(), widthDp = 40,
            draw = { c, r, s, color -> drawSquare(k, c, r, 10f + (s - 40) / 2f, color) },
            label = { "$it dp" }) { resize("iconSize", it, Cell.iconDp()) }
        // Auto as a word, then each shape drawn at 18 dp.
        val shape = Segmented(k, IconShape.ALL, IconShape.current(), widthDp = 44,
            draw = { c, r, sh, color ->
                if (sh == IconShape.AUTO) {
                    val tp = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = color; textSize = 13 * resources.displayMetrics.scaledDensity; textAlign = android.graphics.Paint.Align.CENTER
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    }
                    c.drawText("Auto", r.centerX(), r.centerY() - (tp.descent() + tp.ascent()) / 2, tp)
                } else {
                    val s18 = 18 * d
                    val path = IconShape.path(sh, s18).apply { offset(r.centerX() - s18 / 2, r.centerY() - s18 / 2) }
                    c.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
                }
            }, label = { if (it == IconShape.AUTO) "Auto, the phone's shape" else it.replaceFirstChar { ch -> ch.uppercase() } }) { set("iconShape", it) }
        val names = k.switch(pref("iconNames", true)) { resize("iconNames", it, pref("iconNames", true)) }
        return frame("Icons", iconsPreview(),
            liveRow(R.drawable.ic_size, "Size", null, size),
            liveRow(R.drawable.ic_squircle, "Shape", null, shape),
            liveRow(R.drawable.ic_title, "Names under icons", null, names),
        )
    }

    // Wallpaper

    /**
     * wallpapers.md: Now, his wallpaper as a 150 dp strip (the window shows it through) with a
     * phone-shaped window over the part his home page shows; Moves with pages; the scenes made
     * by dlauncher (Made for you); and the row for the phone's own picker.
     */
    private fun wallpaperPage(): View {
        val pages = l.layout.pageOrder()
        val n = pages.size
        val at = pages.indexOf(l.layout.homePage()).coerceAtLeast(0)
        val strip = WallStrip(n, at)
        val ours = SceneWallpaper.isCurrent(this)
        val nowName = if (ours) SceneWallpaper.current(l)?.let { SceneLibrary.get(this, it.scene)?.name } else null
        val caption = k.text("Now: " + (nowName ?: "your own picture"), 13f, p.variant).apply { gravity = Gravity.CENTER; setPadding(0, k.px(8), 0, k.px(4)) }
        live += { strip.moves = pref("wallpaperScroll", true) && n > 1; strip.invalidate() }
        val card = LinearLayout(this).apply {
            // No card colour behind the strip: it would cover the hole the wallpaper shows through.
            orientation = LinearLayout.VERTICAL
            addView(strip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(150)))
            addView(caption)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                val m = k.px(16); setMargins(m, k.px(8), m, k.px(8))
            }
        }
        val look = if (ours) SceneWallpaper.current(l) else null
        if (look != null) MadeForYou.picture(this, look) { strip.pic = it; strip.look = look; strip.invalidate() } else hole(strip, 20f)
        val moves = k.switch(pref("wallpaperScroll", true)) { set("wallpaperScroll", it) }
        changed()
        return frame("Wallpaper", card,
            liveRow(R.drawable.ic_swap, "Moves with pages", { "Slides as you turn pages" }, moves),
            MadeForYou.view(this, k),
            k.row(R.drawable.ic_image, "Your photos or the phone's", { "Opens the phone's wallpaper picker" },
                k.glyph(R.drawable.ic_open_new, p.variant, 24)) { wallpaperPicker(this) },
        )
    }

    /** The phone window over the strip: where page [at] of [n] sits on the picture, the rest darkened. */
    private inner class WallStrip(private val n: Int, private val at: Int) : View(this@SettingsActivity) {
        var moves = true
        private val dim = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0x8C000000.toInt() }
        private val frame = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = android.graphics.Paint.Style.STROKE; strokeWidth = 2 * d
        }
        private val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val path = android.graphics.Path()
        private val win = android.graphics.RectF()
        /** Our scene, when it is the wallpaper: drawn whole, three screens wide, home's window over it. */
        var pic: android.graphics.Bitmap? = null
        var look: Look? = null
        private val bmpPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        private val box = android.graphics.RectF()

        override fun onDraw(c: android.graphics.Canvas) {
            val b = pic
            val lk = look
            if (b != null && lk != null) return drawScene(c, b, lk)
            val m = 8 * d
            val h = height - 2 * m
            val dm = resources.displayMetrics
            val w = h * dm.widthPixels / dm.heightPixels.toFloat()
            val frac = if (moves && n > 1) at / (n - 1f) else 0.5f
            val x = m + frac * (width - 2 * m - w)
            win.set(x, m, x + w, m + h)
            path.reset()
            path.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 20 * d, 20 * d, android.graphics.Path.Direction.CW)
            path.addRoundRect(win, 12 * d, 12 * d, android.graphics.Path.Direction.CCW)
            c.drawPath(path, dim)
            c.drawRoundRect(win, 12 * d, 12 * d, frame)
            if (n > 1) {
                val gap = 8 * d
                val start = win.centerX() - gap * (n - 1) / 2
                for (i in 0 until n) {
                    dot.alpha = if (i == at) 255 else 110
                    c.drawCircle(start + i * gap, win.bottom - 10 * d, 2.5f * d, dot)
                }
            }
        }

        private fun drawScene(c: android.graphics.Canvas, b: android.graphics.Bitmap, lk: Look) {
            val dm = resources.displayMetrics
            val pw = height * b.width / b.height.toFloat()
            box.set((width - pw) / 2, 0f, (width + pw) / 2, height.toFloat())
            path.reset(); path.addRoundRect(box, 20 * d, 20 * d, android.graphics.Path.Direction.CW)
            c.save(); c.clipPath(path)
            c.drawBitmap(b, null, box, bmpPaint)
            val r = Placement.window(b.width, b.height, dm.widthPixels, dm.heightPixels, lk, 0f)
            val k = pw / b.width
            win.set(box.left + r.left * k, r.top * k, box.left + r.right * k, r.bottom * k)
            c.drawRect(box.left, 0f, win.left, box.bottom, dim); c.drawRect(win.right, 0f, box.right, box.bottom, dim)
            c.drawRect(win.left, 0f, win.right, win.top, dim); c.drawRect(win.left, win.bottom, win.right, box.bottom, dim)
            c.restore()
            c.drawRoundRect(win, 8 * d, 8 * d, frame)
        }
    }

    // App drawer

    private fun drawerPage(): View {
        val strip = k.switch(pref("strip", true)) { set("strip", it) }
        val kb = k.switch(pref("keyboardOnOpen", false)) { set("keyboardOnOpen", it) }
        return frame("App drawer", null,
            liveRow(R.drawable.ic_alpha, "Letter strip", { "Jump to a letter from the right edge" }, strip),
            liveRow(R.drawable.ic_keyboard, "Keyboard on open", { if (pref("keyboardOnOpen", false)) "On: type at once" else "Off: tap search to type" }, kb),
            liveRow(R.drawable.ic_hide, "Hidden apps", { hiddenSummary() }, k.glyph(R.drawable.ic_chevron, p.variant)) { push("hidden") },
        )
    }

    private fun hiddenNames() = l.layout.hiddenKeys().map { l.nameOf(it) }.sortedBy { it.lowercase() }

    private fun hiddenSummary(): String {
        val names = hiddenNames()
        if (names.isEmpty()) return "None"
        return "${names.size}: " + names.take(3).joinToString(", ") + if (names.size > 3) " +${names.size - 3}" else ""
    }

    /** One 56 dp row per hidden app; Unhide takes effect at once, slides the row out, and offers Undo. */
    private fun hiddenPage(): View {
        val keys = l.layout.hiddenKeys().sortedBy { l.nameOf(it).lowercase() }
        if (keys.isEmpty()) return frame("Hidden apps", null, k.text("Hide an app from its long-press menu.", 14f, p.variant).apply {
            setPadding(k.px(16), k.px(16), k.px(16), k.px(16))
        })
        val rows = keys.map { key ->
            val app = l.catalog.byKey[key]
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(k.px(16), 0, k.px(8), 0)
                val icon = ImageView(context)
                app?.let { a -> l.icons.get(a) { b -> icon.setImageBitmap(b) } }
                addView(icon, LinearLayout.LayoutParams(k.px(40), k.px(40)).apply { marginEnd = k.px(16) })
                addView(k.text(l.nameOf(key), 16f, p.onSurface).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val row = this
                addView(k.textButton("Unhide") {
                    l.layout.setFlag(key, "hidden", null)
                    row.animate().alpha(0f).translationX(row.width * 0.3f).setDuration(150).withEndAction { row.visibility = View.GONE }.start()
                    k.snackbar(host, insetBottom, "${app?.label ?: "App"} is back in the drawer") {
                        l.layout.setFlag(key, "hidden", true)
                        row.animate().cancel(); row.alpha = 1f; row.translationX = 0f; row.visibility = View.VISIBLE
                    }
                })
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(56))
            }
        }
        return frame("Hidden apps", null, *rows.toTypedArray())
    }

    // Style

    private fun stylePage(): View {
        val cards = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(k.px(16), k.px(8), k.px(16), k.px(8))
        }
        val quick = styleCard("quick", "Quick", "Icons, dock, Frequent")
        val calm = styleCard("calm", "Calm", "Names only, quiet")
        cards.addView(quick, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = k.px(6) })
        cards.addView(calm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = k.px(6) })
        val count = Segmented(k, listOf(4, 5, 6, 7, 8), pref("calmCount", 6)) { set("calmCount", it) }
        val right = k.switch(pref("calmRight", false)) { set("calmRight", it) }
        return frame("Style", null,
            cards,
            k.header("Calm"),
            liveRow(R.drawable.ic_list_num, "Names", null, count),
            liveRow(R.drawable.ic_align_right, "Names on the right", { "Easier for the right thumb" }, right),
        )
    }

    /** A choice card: a 150 dp picture, then its name and a line; the outline turns primary when chosen. */
    private fun styleCard(value: String, title: String, line: String): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(k.px(8), k.px(8), k.px(8), k.px(12)) }
        val pic: View = if (value == "quick") FrameLayout(this).apply {
            // His wallpaper shows through; four of his apps sit on it.
            val g = Grid(context, 2, rows = 2)
            homeKeys().take(4).forEach { key -> g.addView(Cell(context, false, Color.WHITE).apply { bind(l.catalog.byKey[key], key, null); isClickable = false }) }
            addView(g, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        } else LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            background = roundRect(Color.BLACK, 14 * d)
            setPadding(k.px(16), 0, k.px(12), 0)
            addView(k.text(android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date()), 24f, Color.WHITE).apply { typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) })
            homeKeys().take(4).forEach { key -> addView(k.text(l.catalog.byKey[key]?.label ?: "", 13f, 0xCCFFFFFF.toInt()).apply { maxLines = 1 }) }
        }
        box.addView(pic, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, k.px(150)))
        if (value == "quick") hole(pic, 14f)
        box.addView(k.text(title, 16f, p.onSurface, bold = true).apply { setPadding(k.px(4), k.px(10), 0, 0) })
        box.addView(k.text(line, 13f, p.variant).apply { setPadding(k.px(4), 0, 0, 0) })
        fun paint() {
            val on = l.layout.surface == value
            box.background = GradientDrawable().apply { cornerRadius = 20 * d; setStroke(k.px(2), if (on) p.primary else p.outlineVariant) }
        }
        paint(); live += { paint() }
        box.foreground = k.ripple(20f)
        box.setOnClickListener { set("surface", value) }
        return box
    }

    /** His apps for previews: the home page's, then the dock's, then any. */
    private fun homeKeys(): List<String> {
        val lay = l.layout
        val keys = (lay.slots(lay.homePage(), l.pageCells()) + lay.slots(Layout.DOCK, Layout.DOCK_SLOTS)).filterNotNull()
            .filter { l.catalog.byKey[it] != null }.distinct()
        return (keys + l.catalog.apps.map { it.key }).distinct()
    }

    /** A window onto the wallpaper behind [v], for as long as the page being built shows. */
    private fun hole(v: View, radiusDp: Float) { pendingHoles += Backdrop.Hole(v, radiusDp * d) }
    private var pendingHoles = ArrayList<Backdrop.Hole>()

    // About and updates

    private var checkStatus: String? = null

    private fun aboutPage(): View {
        val u = l.updater
        val rows = ArrayList<View>()
        if (u != null) {
            rows += liveRow(R.drawable.ic_update, "Automatic updates", { "Dev checks every 5 minutes, Stable every 30" }, k.switch(u.autoUpdate) { u.autoUpdate = it; changed() })
            val ch = Segmented(k, listOf("dev", "stable"), if (u.channel == "stable") "stable" else "dev", label = { it.replaceFirstChar { c -> c.uppercase() } }) { u.channel = it; changed() }
            rows += liveRow(R.drawable.ic_channel, "Channel", { if (u.channel == "stable") "Stable gets tested releases" else "Dev gets every build of main" }, ch)
        }
        val check = u?.let { up ->
            k.textButton("Check") {
                checkStatus = "Checking…"; changed()
                up.checkNow(this) { r ->
                    runOnUiThread {
                        checkStatus = r.fold({ dec -> if (dec.update) "${dec.version} ready, installing" else "Up to date, checked just now" },
                            { "Couldn't check: ${it.message ?: "no connection"}" })
                        changed()
                    }
                }
            }
        }
        // Export and import (design.md): everything in one file, which Import reads on any phone.
        rows += liveRow(R.drawable.ic_backup, "Export", { "Saves apps, home and settings to a file" }) {
            val name = "dlauncher-" + Transfer.phoneName(this).replace(Regex("[^A-Za-z0-9]+"), "-") + "-" +
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date()) + ".jsonl"
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name), EXPORT)
            } catch (_: Exception) {}
        }
        rows += liveRow(R.drawable.ic_restore, "Import", { "Sets up this phone from an exported file" }) {
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT)
            } catch (_: Exception) {}
        }
        rows += liveRow(R.drawable.ic_info, "Version ${BuildConfig.VERSION_NAME}", { checkStatus ?: lastChecked() }, check)
        rows += liveRow(R.drawable.ic_code, "Source and licence", { "github.com/debkosh/dlauncher, MIT" }) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/debkosh/dlauncher"))) } catch (_: Exception) {}
        }
        return frame("About and updates", null, *rows.toTypedArray())
    }

    @Deprecated("Activity results, without AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            EXPORT -> l.executor.execute {
                val ok = try {
                    val text = Store.write(Transfer.read(l).items())
                    contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }; true
                } catch (e: Exception) { android.util.Log.w("dlauncher", "export", e); false }
                runOnUiThread { k.snackbar(host, insetBottom, if (ok) "Exported" else "Couldn't save the file", undo = null) }
            }
            IMPORT -> l.executor.execute {
                val items = try { contentResolver.openInputStream(uri)!!.use { Store.parse(String(it.readBytes(), Charsets.UTF_8)) } } catch (_: Exception) { emptyList() }
                runOnUiThread { import(items) }
            }
        }
    }

    private fun import(items: List<Item>) {
        if (items.isEmpty()) { k.snackbar(host, insetBottom, "That file isn't a dlauncher export", undo = null); return }
        val from = PhoneCopy.from(items)
        val undo: () -> Unit = if (from != null) Transfer.apply(l, from) { l.layout.columns to rowsNow() }
        else l.store.everything().let { before ->
            l.store.replaceAll(items); l.layout.reloaded()
            val back = { l.store.replaceAll(before); l.layout.reloaded() }
            back
        }
        show(null)
        val n = l.wanted.byKey.size
        val said = "Imported" + (from?.let { " from ${it.name}" } ?: "") + when (n) { 0 -> ""; 1 -> ". 1 app to install"; else -> ". $n apps to install" }
        imported = Imported(said, undo)
        // Its wallpaper was one of our scenes: Android's own screen sets it here, and the message waits for him to be back.
        if (from?.scene == true && !SceneWallpaper.isCurrent(this)) try { startActivity(Transfer.wallpaper(this)); return } catch (_: Exception) {}
        tellImported()
    }

    /** What the import did, with Undo for 10 s: it replaced his whole home, so he gets a moment to look first (settings.md). */
    private fun tellImported() {
        val i = imported ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (i.until == 0L) i.until = now + 10_000
        if (now >= i.until) { imported = null; return }
        k.snackbar(host, insetBottom, i.said, ms = i.until - now) { imported = null; i.undo(); show(null) }
    }

    private fun lastChecked(): String? {
        val u = l.updater ?: return null
        u.lastDecision?.takeIf { it.update }?.let { return "${it.version} ready" }
        val t = try { getSharedPreferences("amarit", MODE_PRIVATE).getLong("last_check", 0L) } catch (_: Exception) { 0L }
        if (t <= 0L) return "Not checked yet"
        return "Up to date, checked " + DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    }
}
