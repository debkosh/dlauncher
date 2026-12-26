package app.dlauncher

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The Quick surface (docs/ux/home-quick.md): pages side by side (his own and Frequent, in his
 * order), the five-slot dock, and the dock's slide-up row with the settings gear.
 */
@SuppressLint("ViewConstructor")
class QuickView(private val home: HomeActivity) : FrameLayout(home), Surface {
    override val view: View get() = this
    private val l = home.l
    private val d = resources.displayMetrics.density
    // home-spacing.md: the dock band, side margins from Spacing shared by grid and dock, the dot strip.
    private val dockH get() = dockBand(d)
    private val side = (l.layout.spacing.margin * d).toInt()
    private val dotsH = (DOTS_DP * d).toInt()
    private val showDots = l.layout.pref("pageDots", true)
    private val names = l.layout.pref("iconNames", true)
    private val wallpaperScroll = l.layout.pref("wallpaperScroll", true)
    private var wallpaperX = -1f
    private val gearH = (40 * d).toInt()
    private var insetTop = 0
    private var insetBottom = 0

    private val frequent = Grid(home, l.layout.columns, rows = 6)
    /** His own pages by name; while an app is dragged, a blank one waits after the last. */
    private val own = LinkedHashMap<String, Grid>()
    private var spare: Grid? = null
    private var spareName = ""
    private val hint = TextView(home)
    private val dots = LinearLayout(home)
    private var current = 0
    private var firstRefresh = true
    private var pageOffset = 0f
    private var pageAnim: android.animation.ValueAnimator? = null
    /** Where the pages stood when this swipe began; a swipe that catches a settle carries on from there. */
    private var dragBase: Float? = null
    /** Each page grid's widgets, laid over it (docs/ux/widgets.md). */
    private val layers = HashMap<View, WidgetLayer>()
    internal val widgets = WidgetHost(this, home)

    /** The pages in his order, then the blank one while an app is dragged. Frequent is a page he can turn off. */
    private fun pages(): List<View> = buildList {
        for (n in l.layout.pageOrder()) (if (n == Layout.FREQUENT) frequent else own[n])?.let { add(it) }
        spare?.let { add(it) }
    }

    private fun homeIndex() = l.layout.pageOrder().indexOf(l.layout.homePage()).coerceAtLeast(0)

    private fun newPage(): Grid = Grid(home, l.layout.columns, rows = frequent.rows).also { g ->
        g.setPadding(side, insetTop + (8 * d).toInt(), side, 0)
        addView(g, indexOfChild(frequent), LayoutParams(LayoutParams.MATCH_PARENT, frequent.layoutParams?.height ?: 0))
        // Its widgets sit right above it, under the dots, the dock and everything else.
        val layer = WidgetLayer(home, g)
        layers[g] = layer
        addView(layer, indexOfChild(g) + 1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun dropPage(g: View) { removeView(g); layers.remove(g)?.let { removeView(it) } }

    // For the widgets (WidgetHost).
    internal fun gridOfPage(n: String): Grid? = own[n]
    internal fun layerOf(g: View): WidgetLayer? = layers[g]
    internal fun allGrids(): List<Grid> = own.values.toList()
    internal val insetTopPx get() = insetTop
    internal val insetBottomPx get() = insetBottom
    internal fun snack(text: String, undo: (() -> Unit)?) = snackbar(text, undo)
    internal fun showPageNamed(n: String) {
        val i = pages().indexOf(own[n] ?: return)
        if (ovOpen) zoomIn(i) else goTo(i)
    }

    /** The page in view has settled: its widgets are shown, every other one hidden (Photos moves on then). */
    private fun settled() = widgets.shown(if (ovOpen) null else currentPage())

    override fun shown() = settled()

    /** One grid per own page, matching the layout's count. */
    private fun syncOwn() {
        val names = l.layout.ownPageNames()
        for (n in names) if (n !in own) own[n] = newPage()
        for (n in own.keys - names.toSet()) own.remove(n)?.let { dropPage(it) }
    }

    private fun containerOfGrid(g: View): String? = when {
        g === dock -> Layout.DOCK; g === row -> Layout.ROW
        g === spare -> spareName
        else -> own.entries.firstOrNull { it.value === g }?.key
    }
    private val partial = TextView(home)
    private val dock = Grid(home, Layout.DOCK_SLOTS)
    private val panel = FrameLayout(home)
    private val row = Grid(home, Layout.DOCK_SLOTS)
    private val gear = ImageView(home)
    private val panelBg = roundRect(0xF2202124.toInt(), 24 * d, topOnly = true)
    private val rowHint = TextView(home).apply {
        text = "Drag apps here"; textSize = 14f; setTextColor(0xFFC4C7CE.toInt()); gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
        visibility = GONE
    }

    private var rowProgress = 0f

    /** Every page's height, taken from the layout so it holds while Frequent is hidden. */
    private val pageH get() = frequent.layoutParams.height

    companion object {
        private const val THUMB = 0.71f

        /** The dot strip's height, in dp (home-spacing.md). */
        const val DOTS_DP = 16

        /** The dock band: the icon plus 12 dp above and below (home-spacing.md), 76 dp at 52 dp icons. */
        fun dockBand(d: Float): Int = ((Cell.iconDp() + 24) * d).toInt()

        /** Auto rows: the gap down equals the gap across (equalGapRows), between the status bar and
         *  the dot strip. Settings asks too, to show the grid home will have. */
        fun autoRows(w: Int, h: Int, insetTop: Int, insetBottom: Int, d: Float): Int {
            val lay = Launcher.instance.layout
            val gridH = h - insetBottom - dockBand(d) - (DOTS_DP * d).toInt() - insetTop - (8 * d).toInt()
            val cellW = (w - 2 * lay.spacing.margin * d) / lay.columns
            return equalGapRows(gridH.toFloat(), cellW, Cell.iconDp() * d, Cell.labelPx(), 8 * d)
        }
    }

    // Soft shades behind the status and navigation bars, so their icons read on any wallpaper:
    // dark behind light ink, light behind dark ink (home ink).
    private val topShade = View(home).apply {
        background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(if (l.darkInk) 0x47FFFFFF else 0x47000000, 0))
    }
    private val bottomShade = View(home).apply {
        background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(if (l.darkInk) 0x59FFFFFF else 0x59000000, 0))
    }

    init {
        addView(topShade, LayoutParams(LayoutParams.MATCH_PARENT, (64 * d).toInt(), Gravity.TOP))
        addView(bottomShade, LayoutParams(LayoutParams.MATCH_PARENT, (160 * d).toInt(), Gravity.BOTTOM))
        addView(frequent)
        own[Layout.PAGE] = newPage()
        hint.apply {
            text = "Your home page\nLong-press an app in the drawer and drag it here"
            textSize = 14f; gravity = Gravity.CENTER
            setTextColor(if (l.darkInk) 0xCC1F1F1F.toInt() else 0xCCFFFFFF.toInt())
            with(Ink) { shaded(l.darkInk, d) }
        }
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        dots.orientation = LinearLayout.HORIZONTAL
        dots.gravity = Gravity.CENTER
        addView(dots, LayoutParams(LayoutParams.MATCH_PARENT, (12 * d).toInt(), Gravity.BOTTOM))
        partial.apply {
            text = "Frequent is partial. Allow usage access   ✕"
            setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
            with(Ink) { shaded(false, d) }
            setPadding(0, (12 * d).toInt(), 0, (12 * d).toInt())
            setOnClickListener { home.openUsageAccess() }
            setOnLongClickListener { l.layout.setPref("partialDismissed", true); true }
        }
        addView(partial, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        panel.background = panelBg
        panelBg.alpha = 0
        gear.setImageResource(R.drawable.ic_gear)
        gear.contentDescription = "Launcher settings"
        gear.scaleType = ImageView.ScaleType.CENTER
        gear.setOnClickListener { home.openSettings() }
        // One panel: the gear, the dock, then its row. Closed, only the dock shows; swiping up
        // lifts the whole panel, dock and all, and the row comes up under it.
        panel.addView(gear, LayoutParams((48 * d).toInt(), gearH, Gravity.END or Gravity.TOP).apply { marginEnd = (8 * d).toInt() })
        panel.addView(dock, LayoutParams(LayoutParams.MATCH_PARENT, dockH, Gravity.TOP).apply { topMargin = gearH })
        panel.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dockH, Gravity.TOP).apply { topMargin = gearH + dockH })
        panel.addView(rowHint, LayoutParams(LayoutParams.MATCH_PARENT, dockH, Gravity.TOP).apply { topMargin = gearH + dockH + dockH / 2 - (8 * d).toInt() })
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        // A long press on empty space opens the pages view (pages-view.md).
        setOnLongClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); openPages(); true }
        setRow(0f)
        refresh()
    }

    override fun setInsets(top: Int, bottom: Int) {
        insetTop = top; insetBottom = bottom
        topShade.layoutParams.height = top + (32 * d).toInt()
        bottomShade.layoutParams.height = bottom + dockH + (48 * d).toInt()
        dock.layoutParams.height = dockH; row.layoutParams.height = dockH
        (dock.layoutParams as LayoutParams).topMargin = gearH
        (row.layoutParams as LayoutParams).topMargin = gearH + dockH
        rowHint.layoutParams.height = dockH; (rowHint.layoutParams as LayoutParams).topMargin = gearH + dockH + dockH / 2 - (8 * d).toInt()
        panel.layoutParams.height = gearH + dockH + dockH + bottom
        (listOf(frequent) + own.values + listOfNotNull(spare)).forEach { it.setPadding(side, top + (8 * d).toInt(), side, 0) }
        dock.setPadding(side, 0, side, 0); row.setPadding(side, 0, side, 0)
        dots.layoutParams.height = dotsH
        (dots.layoutParams as LayoutParams).bottomMargin = bottom + dockH
        (partial.layoutParams as LayoutParams).bottomMargin = bottom + dockH + dotsH
        requestLayout(); layers.values.forEach { it.requestLayout() }
        setRow(rowProgress)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The grid runs from under the status bar to the dot strip, in a fixed number of rows:
        // his setting, else as many as keep the gaps equal both ways (home-spacing.md).
        val gridBottom = h - insetBottom - dockH - dotsH
        val set = l.layout.pref("rows", 0)
        val rows = if (set in 5..7) set else autoRows(w, h, insetTop, insetBottom, d)
        (listOf(frequent) + own.values + listOfNotNull(spare)).forEach { g -> g.rows = rows; (g.layoutParams as LayoutParams).height = gridBottom }
        post { placePages() }
        // Frequent fills all rows but the last, so there is always empty space to press.
        val cols = l.layout.columns
        if ((rows - 1) * cols != l.cells() || rows * cols != l.pageCells()) post {
            l.layout.setPref("pageCells", rows * cols)
            l.layout.setPref("frequentCells", (rows - 1) * cols); l.prepare { if (l.apply()) refresh() }
        }
        // The widgets' layers keep their own size when the rows change, so Android would not measure them again.
        post { requestLayout(); layers.values.forEach { it.requestLayout() } }
    }

    override fun refresh() {
        frequent.columns = l.layout.columns
        fill(frequent, l.frequent.take(l.cells()), Place.FREQUENT, labels = true)
        syncOwn()
        for ((n, g) in own) {
            g.columns = l.layout.columns
            fill(g, l.layout.slots(n, l.pageCells()), Place.PAGE, labels = true, container = n)
        }
        spare?.let { it.columns = l.layout.columns; fill(it, List(l.pageCells()) { null }, Place.PAGE, labels = true, container = spareName) }
        // A hint on his home page while none of his pages has anything yet.
        widgets.sync()
        val empty = own.keys.all { n -> l.layout.slots(n, l.pageCells()).all { it == null } } && l.layout.widgets().isEmpty()
        hint.visibility = if (empty && l.catalog.apps.isNotEmpty() && own[l.layout.homePage()] != null) VISIBLE else GONE
        if (firstRefresh || current >= pages().size) { current = homeIndex(); firstRefresh = false }
        dots.removeAllViews()
        if (pages().size > 1) pages().indices.forEach { i ->
            dots.addView(View(home).apply { background = roundRect(if (l.darkInk) Ink.DARK_LABEL else Color.WHITE, 3 * d) },
                LinearLayout.LayoutParams((6 * d).toInt(), (6 * d).toInt()).apply { val m = (4 * d).toInt(); setMargins(m, 0, m, 0) })
        }
        placePages()
        fill(dock, l.layout.slots(Layout.DOCK, Layout.DOCK_SLOTS), Place.DOCK, labels = false, container = Layout.DOCK)
        val rowSlots = l.layout.slots(Layout.ROW, Layout.DOCK_SLOTS)
        fill(row, rowSlots, Place.ROW, labels = false, container = Layout.ROW)
        // The row always slides up, even empty: its free slots are dashed, and an empty row says what it is for.
        row.placeholders(rowSlots.indices.filter { rowSlots[it] == null }, (Cell.iconDp() * d).toInt())
        rowHint.visibility = if (rowSlots.all { it == null }) VISIBLE else GONE
        syncPartial()
    }

    /** The usage access notice shows on the Frequent page only, while Frequent is partial and he has not dismissed it. */
    private fun syncPartial() {
        partial.visibility = if (l.usagePartial && !l.layout.pref("partialDismissed", false) && pages().getOrNull(current) == frequent) VISIBLE else GONE
    }

    // Pages: side by side, the current one under the finger while a horizontal swipe lasts.

    private fun placePages() {
        val ps = pages()
        val w = width.toFloat()
        frequent.visibility = if (frequent in ps) VISIBLE else GONE
        // In the pages view the add page sits one past the last.
        val last = if (ovOpen) ps.size else ps.size - 1
        if (current > last) current = last
        val s = 1f - (1f - THUMB) * ov
        val step = w * THUMB + 12 * d
        val ty = ov * (96 * d - pageH / 2f * (1f - THUMB))
        val all = if (ovOpen) ps + addThumb else ps
        all.forEachIndexed { i, v ->
            val normal = (i - current) * w + pageOffset
            val zoomed = (i - current) * step + pageOffset
            v.pivotX = w / 2f; v.pivotY = pageH / 2f
            v.scaleX = s; v.scaleY = s
            v.translationX = normal + (zoomed - normal) * ov
            v.translationY = ty
        }
        own[l.layout.homePage()]?.let { hint.translationX = it.translationX; hint.alpha = 1f - ov }
        for (i in 0 until dots.childCount) dots.getChildAt(i).alpha = if (i == current) 1f else 0.4f
        // In the pages view the dots sit just under the thumbnails.
        if (dots.height > 0) dots.translationY = ov * (96 * d + pageH * THUMB + 12 * d - dots.top)
        // Page dots off (settings): gone from home, their strip left as the grid's bottom margin;
        // the pages view still shows them under the thumbnails.
        dots.alpha = dotsAlpha()
        layers.values.forEach { it.follow() }
        if (ovOpen) placeHeaders(all)
        slideWallpaper(ps.size, w, step)
    }

    /**
     * Moves with pages (settings.md, Wallpaper): the wallpaper slides by one step a page as the
     * pages move, the Frequent page counted. Off, or with one page, it stays in the middle.
     */
    private fun slideWallpaper(n: Int, w: Float, step: Float) {
        val token = windowToken ?: return
        val unit = if (ov > 0f) step else w
        val pos = if (unit > 0f) current - pageOffset / unit else current.toFloat()
        val moves = wallpaperScroll && n > 1
        home.root.scene.slide(if (moves) pos.coerceIn(0f, n - 1f) - l.layout.pageOrder().indexOf(l.layout.homePage()).coerceAtLeast(0) else 0f, if (moves) n else 1)
        val x = if (!wallpaperScroll || n <= 1) 0.5f else (pos / (n - 1)).coerceIn(0f, 1f)
        if (x == wallpaperX) return
        wallpaperX = x
        val wm = android.app.WallpaperManager.getInstance(home)
        wm.setWallpaperOffsetSteps(if (n > 1) 1f / (n - 1) else 1f, 1f)
        wm.setWallpaperOffsets(token, x, 0.5f)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        wallpaperX = -1f
        post { placePages() }
    }

    override fun dragPages(dx: Float) {
        pullPages(dx, pages().size - 1)
    }

    /** The pages follow the finger from where they stood; past the first or last page they resist, so the edge is felt, not hit. */
    private fun pullPages(dx: Float, last: Int) {
        val base = dragBase ?: pageOffset.also { pageAnim?.cancel(); dragBase = it }
        val o = base + dx
        pageOffset = if ((current == 0 && o > 0) || (current == last && o < 0)) o * 0.25f else o
        placePages()
    }

    override fun releasePages(dx: Float, vDp: Float) {
        dragBase = null
        goTo(PageTurn.target(current, pages().size - 1, pageOffset, width / 3f, vDp, Swipe.PANEL_FLING_DP))
    }

    private fun goTo(target: Int) {
        val unit = if (ovOpen) width * THUMB + 12 * d else width.toFloat()
        pageAnim?.cancel()
        val from = PageTurn.carry(pageOffset, current, target, unit)
        current = target
        val a = android.animation.ValueAnimator.ofFloat(from, 0f)
        pageAnim = a
        a.duration = 220
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener { pageOffset = it.animatedValue as Float; placePages() }
        a.addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(x: android.animation.Animator) { if (pageAnim === x) settled() } })
        a.start()
        syncPartial()
    }

    override fun flipForDrag(dir: Int) {
        val t = current + dir
        if (t in pages().indices) goTo(t)
    }

    private fun fill(grid: Grid, keys: List<String?>, place: Place, labels: Boolean, container: String? = null) {
        // Names under icons off (settings) hides them on his pages and Frequent; the dock has none.
        while (grid.childCount < keys.size) grid.addView(cell(place, labels && names))
        while (grid.childCount > keys.size) grid.removeViewAt(grid.childCount - 1)
        keys.forEachIndexed { i, k ->
            val c = grid.getChildAt(i) as Cell
            val app = k?.let { l.catalog.byKey[it] }
            // Before the catalog loads every key would look missing: show nothing until then.
            val shown = if (l.catalog.apps.isEmpty()) null else k
            // An unpinned Frequent app that is gone is skipped; one an import brought is a placeholder until installed.
            val keep = shown != null && (app != null || place != Place.FREQUENT || l.layout.pins()[i] == k || k in l.wanted.byKey)
            c.bind(if (keep) app else null, if (keep) k else null, k?.let { l.layout.label(it) })
            c.tag = i; c.place = place; c.slot = i; c.container = container
            c.translationX = 0f; c.translationY = 0f
        }
    }

    private fun cell(place: Place, labels: Boolean): Cell = Cell(home, labels, if (l.darkInk) Ink.DARK_LABEL else Color.WHITE).apply {
        setOnClickListener { v -> key?.let { home.launch(v, it) }; if (place == Place.ROW) postDelayed({ closeRow() }, 300) }
        setOnLongClickListener { v ->
            val k = key
            if (k != null) Actions.show(home, v as Cell, place, tag as Int, (v as Cell).container) else { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); openPages() }
            true
        }
    }

    // The pages view (docs/ux/pages-view.md): the real pages zoomed out side by side, a header on
    // each (home, name, delete), an add page at the end, and Widgets, Wallpaper, Calm and Settings below.

    private var ov = 0f
    private var ovOpen = false
    private val dim = View(home).apply { setBackgroundColor(Color.BLACK); alpha = 0f }
    private val catcher = Catcher()
    private val headers = FrameLayout(home)
    private val ovBar = homeBar(home, listOf(
        Triple(R.drawable.ic_widgets, "Widgets") { widgets.sheet() },
        Triple(R.drawable.ic_wallpaper, "Wallpaper") { closePagesNow(); wallpaperPicker(home) },
        Triple(R.drawable.ic_calm, "Calm") { closePagesNow(); home.root.switchSurface() },
        Triple(R.drawable.ic_tune, "Settings") { closePagesNow(); home.openSettings() }))
    private val addThumb = FrameLayout(home)
    private var anim: android.animation.ValueAnimator? = null

    private fun ovSetup() {
        if (catcher.parent != null) return
        addView(dim, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addThumb.addView(TextView(home).apply { text = "+"; textSize = 40f; setTextColor(Color.WHITE); gravity = Gravity.CENTER },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(addThumb, indexOfChild(frequent) + 1, LayoutParams(LayoutParams.MATCH_PARENT, pageH))
        addView(catcher, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(headers, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(ovBar, LayoutParams(LayoutParams.MATCH_PARENT, (112 * d).toInt(), Gravity.BOTTOM))
    }

    private fun setOv(p: Float) {
        ov = p
        dim.alpha = 0.5f * p
        (ovBar.layoutParams as LayoutParams).bottomMargin = insetBottom
        ovBar.alpha = p; ovBar.translationY = (1 - p) * 24 * d
        headers.alpha = p
        partial.alpha = 1 - p
        // Zoomed out, a full-page widget is cut to its page's card.
        layers.values.forEach { it.clipBounds = if (p > 0f) android.graphics.Rect(0, 0, it.width, pageH) else null }
        setRow(rowProgress)
        placePages()
    }

    private fun openPages() {
        if (ovOpen) return
        showOv()
        animateOv(1f, 250, android.view.animation.PathInterpolator(0.05f, 0.7f, 0.1f, 1f)) {}
    }

    // A pinch follows the fingers, and opens the view once past half way.
    override fun pinch(p: Float) {
        if (!ovOpen) { if (rowProgress > 0f) return; showOv() }
        anim?.cancel(); setOv(p.coerceIn(0f, 1f))
    }

    override fun pinchEnd(open: Boolean) {
        if (!ovOpen) return
        if (open) animateOv(1f, 200, android.view.animation.PathInterpolator(0.05f, 0.7f, 0.1f, 1f)) {}
        else animateOv(0f, 150, android.view.animation.PathInterpolator(0.3f, 0f, 0.8f, 0.15f)) { closePagesNow() }
    }

    private fun showOv() {
        ovSetup()
        ovOpen = true
        catcher.visibility = VISIBLE; headers.visibility = VISIBLE; ovBar.visibility = VISIBLE; addThumb.visibility = VISIBLE
        addThumb.layoutParams.height = pageH
        val dashed = android.graphics.drawable.GradientDrawable().apply {
            setColor(0); cornerRadius = 20 * d / THUMB; setStroke((2 * d / THUMB).toInt(), 0x99FFFFFF.toInt(), 8 * d / THUMB, 6 * d / THUMB)
        }
        addThumb.background = dashed
        frames(true)
        buildHeaders()
    }

    /** Zooms in to page [i] and closes the view. */
    private fun zoomIn(i: Int) {
        if (!ovOpen) return
        val step = width * THUMB + 12 * d
        pageAnim?.cancel()
        pageOffset = PageTurn.carry(pageOffset, current, i, step); current = i
        val startOffset = pageOffset
        animateOv(0f, 200, android.view.animation.PathInterpolator(0.3f, 0f, 0.8f, 0.15f), { f -> pageOffset = startOffset * (1 - f) }) { closePagesNow() }
    }

    private fun closePagesNow() {
        anim?.cancel()
        pageAnim?.cancel(); dragBase = null
        ovOpen = false; pageOffset = 0f
        if (current > pages().size - 1) current = pages().size - 1
        catcher.visibility = GONE; headers.visibility = GONE; ovBar.visibility = GONE; addThumb.visibility = GONE
        frames(false)
        setOv(0f)
        settled()
    }

    private fun animateOv(to: Float, ms: Long, interp: android.view.animation.Interpolator, step: ((Float) -> Unit)? = null, end: () -> Unit) {
        anim?.cancel()
        val from = ov
        anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms; interpolator = interp
            addUpdateListener { val f = it.animatedValue as Float; step?.invoke(f); setOv(from + (to - from) * f) }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { if (anim === a) end() } })
            start()
        }
    }

    /** Each page drawn as a card in the view: a faint fill and an outline, brighter on the centred one. */
    private fun frames(on: Boolean) {
        val cur = current
        pages().forEachIndexed { i, v ->
            val centred = i == cur
            v.background = if (!on) null else android.graphics.drawable.GradientDrawable().apply {
                setColor(0x14FFFFFF); cornerRadius = 20 * d / THUMB
                setStroke(((if (centred) 2f else 1.5f) * d / THUMB).toInt(), if (centred) Color.WHITE else 0x55FFFFFF)
            }
        }
    }

    private fun pageName(n: String, i: Int) = when {
        n == l.layout.homePage() -> "Home"
        n == Layout.FREQUENT -> "Frequent"
        else -> "Page ${i + 1}"
    }

    private fun buildHeaders() {
        headers.removeAllViews()
        val order = l.layout.pageOrder()
        order.forEachIndexed { i, n ->
            headers.addView(LinearLayout(home).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                val isHome = n == l.layout.homePage()
                addView(ImageView(home).apply {
                    setImageResource(if (isHome) R.drawable.ic_home_filled else R.drawable.ic_home); scaleType = ImageView.ScaleType.CENTER
                    background = if (isHome) roundRect(0x26FFFFFF, 20 * d) else null
                    contentDescription = if (isHome) "Home page" else "Make this the home page"
                    setOnClickListener { l.layout.setPref("homePage", n); buildHeaders(); placePages() }
                }, LinearLayout.LayoutParams((40 * d).toInt(), (40 * d).toInt()))
                addView(TextView(home).apply {
                    text = pageName(n, i); textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                    typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                }, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(ImageView(home).apply {
                    setImageResource(R.drawable.ic_delete); scaleType = ImageView.ScaleType.CENTER
                    contentDescription = "Remove page"
                    visibility = if (order.size > 1) VISIBLE else INVISIBLE
                    setOnClickListener { removePage(n, i) }
                }, LinearLayout.LayoutParams((40 * d).toInt(), (40 * d).toInt()))
            }, LayoutParams((width * THUMB).toInt(), (48 * d).toInt()))
        }
        headers.addView(TextView(home).apply { text = "New page"; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER },
            LayoutParams((width * THUMB).toInt(), (48 * d).toInt()))
    }

    private fun placeHeaders(all: List<View>) {
        val w = width * THUMB
        all.forEachIndexed { i, v ->
            val h = headers.getChildAt(i) ?: return@forEachIndexed
            h.translationX = width / 2f + v.translationX - w / 2f
            h.translationY = 96 * d - 48 * d
            // Only the centred page's header is fully shown; neighbours' fade out toward the edges.
            h.alpha = (1f - kotlin.math.abs(v.translationX) / (width * THUMB + 12 * d)).coerceIn(0f, 1f)
        }
    }

    private fun removePage(n: String, i: Int) {
        val lay = l.layout
        val order = lay.pageOrder(); val homeWas = lay.homePage()
        val slots = if (Layout.isPage(n)) lay.slots(n, l.pageCells()) else emptyList()
        val ws = lay.widgets().filter { it.page == n }
        ws.forEach { lay.removeWidget(it.id) }
        lay.setPageOrder(order - n)
        if (homeWas == n) lay.setPref("homePage", (order - n).first())
        slots.forEachIndexed { j, k -> if (k != null) lay.setSlot(n, j, null) }
        frames(true); buildHeaders(); refresh()
        val count = slots.count { it != null }
        snackbar(if (n == Layout.FREQUENT) "Frequent page off" else "Removed ${pageName(n, i)}, $count apps") {
            lay.setPageOrder(order); lay.setPref("homePage", homeWas)
            ws.forEach { lay.putWidget(it) }
            slots.forEachIndexed { j, k -> if (k != null) lay.setSlot(n, j, k) }
            refresh(); if (ovOpen) { frames(true); buildHeaders() }
        }
    }

    private fun addPage() {
        val n = l.layout.newPageName()
        l.layout.setPageOrder(l.layout.pageOrder() + n)
        refresh()
        zoomIn(pages().size - 1)
    }

    /** The Undo bar; with no [undo], a plain notice ("Removed the Gmail widget"). */
    private fun snackbar(text: String, undo: (() -> Unit)?) {
        val bar = LinearLayout(home).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = roundRect(0xFF323236.toInt(), 8 * d); elevation = 6 * d
            setPadding((16 * d).toInt(), 0, (4 * d).toInt(), 0)
            addView(TextView(home).apply { this.text = text; setTextColor(Color.WHITE); textSize = 14f }, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        var done = false
        val remove = { if (!done) { done = true; bar.animate().alpha(0f).setDuration(150).withEndAction { removeView(bar) }.start() } }
        if (undo != null) bar.addView(TextView(home).apply {
            this.text = "Undo"; setTextColor(0xFFA8C7FA.toInt()); textSize = 14f; gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD; minWidth = (64 * d).toInt(); minHeight = (48 * d).toInt()
            setOnClickListener { remove(); undo() }
        })
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, (48 * d).toInt(), Gravity.BOTTOM).apply {
            val m = (16 * d).toInt(); setMargins(m, 0, m, insetBottom + (124 * d).toInt())
        })
        postDelayed({ remove() }, 4000)
    }

    /** Takes every touch while the pages view is open: swipe to scroll, tap to zoom in. */
    @SuppressLint("ClickableViewAccessibility")
    private inner class Catcher : View(home) {
        private val swipe = Swipe(home)
        private var moving = false
        /** The page being reordered, by its index in the order, or -1. */
        private var lifted = -1
        private var liftStartX = 0f
        private var downIndex = -1
        /** An app lifted off a thumbnail, driven by this view's touches. */
        private var appDrag = false
        private var hoverThumb = -1
        private val centreHovered = Runnable { if (appDrag && hoverThumb in pages().indices && hoverThumb != current) { goTo(hoverThumb); frames(true) } }

        private fun appAt(i: Int, rawX: Float, rawY: Float): Cell? {
            val g = pages().getOrNull(i) as? Grid ?: return null
            if (g === frequent) return null
            val r = android.graphics.Rect()
            for (k in 0 until g.childCount) {
                val c = g.getChildAt(k) as Cell
                if (c.key != null && c.getGlobalVisibleRect(r) && r.contains(rawX.toInt(), rawY.toInt())) return c
            }
            return null
        }

        private var downRawX = 0f
        private var downRawY = 0f

        private val longPress = Runnable {
            if (moving || downIndex !in pages().indices) return@Runnable
            appAt(downIndex, downRawX, downRawY)?.let { c ->
                appDrag = true; hoverThumb = downIndex
                home.root.startDrag(c, downRawX, downRawY)
                return@Runnable
            }
            lifted = downIndex; liftStartX = swipe.downX
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            pages()[lifted].animate().scaleX(THUMB * 1.04f).scaleY(THUMB * 1.04f).setDuration(100).start()
            pages()[lifted].elevation = 8 * d
            layers[pages()[lifted]]?.apply { elevation = 8 * d; animate().scaleX(THUMB * 1.04f).scaleY(THUMB * 1.04f).setDuration(100).start() }
        }

        private fun thumbAt(x: Float, y: Float): Int {
            val step = width * THUMB + 12 * d
            val top = 96 * d; val bottom = top + pageH * THUMB
            val i = current + kotlin.math.round((x - width / 2f) / step).toInt()
            val inThumb = y in top..bottom && kotlin.math.abs(x - (width / 2f + (i - current) * step)) < width * THUMB / 2
            return if (inThumb) i else -1
        }

        /** Moves the lifted page to the slot under the finger; the others slide aside. */
        private fun reorderMove(x: Float) {
            val step = width * THUMB + 12 * d
            val ps = pages()
            val v = ps[lifted]
            val home0 = (lifted - current) * step
            v.translationX = home0 + (x - liftStartX)
            layers[v]?.translationX = v.translationX
            val target = (current + kotlin.math.round((x - width / 2f) / step).toInt()).coerceIn(0, ps.size - 1 - if (spare != null) 1 else 0)
            if (target == lifted) return
            val order = l.layout.pageOrder().toMutableList()
            order.add(target, order.removeAt(lifted))
            l.layout.setPageOrder(order)
            liftStartX += (target - lifted) * step
            lifted = target
            pages().forEachIndexed { i, p -> if (p !== v) { p.animate().translationX((i - current) * step).setDuration(150).start(); layers[p]?.animate()?.translationX((i - current) * step)?.setDuration(150)?.start() } }
            buildHeaders(); placeHeaders(pages() + addThumb)
        }

        private fun drop() {
            val v = pages().getOrNull(lifted) ?: return
            lifted = -1
            v.elevation = 0f
            layers[v]?.apply { elevation = 0f; animate().scaleX(THUMB).scaleY(THUMB).translationX((pages().indexOf(v) - current) * (width * THUMB + 12 * d)).setDuration(150).start() }
            v.animate().scaleX(THUMB).scaleY(THUMB).translationX((pages().indexOf(v) - current) * (width * THUMB + 12 * d)).setDuration(150)
                .withEndAction { frames(true); placePages() }.start()
        }

        init { visibility = GONE }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val step = width * THUMB + 12 * d
            if (appDrag) {
                when (e.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        home.root.dragMove(e.rawX, e.rawY)
                        // Held over another page for 500 ms, that page comes to the centre.
                        val t = thumbAt(e.x, e.y)
                        if (t != hoverThumb) { hoverThumb = t; removeCallbacks(centreHovered); if (t >= 0 && t != current) postDelayed(centreHovered, 500) }
                    }
                    MotionEvent.ACTION_UP -> { appDrag = false; removeCallbacks(centreHovered); home.root.drop(e.rawX, e.rawY); swipe.end() }
                    MotionEvent.ACTION_CANCEL -> { appDrag = false; removeCallbacks(centreHovered); home.root.cancelDrag(); swipe.end() }
                }
                return true
            }
            if (lifted >= 0) {
                when (e.actionMasked) {
                    MotionEvent.ACTION_MOVE -> reorderMove(e.x)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { drop(); swipe.end() }
                }
                return true
            }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    swipe.down(e); moving = false; anim?.takeIf { it.isRunning && ov == 1f }?.cancel()
                    downIndex = thumbAt(e.x, e.y); downRawX = e.rawX; downRawY = e.rawY
                    postDelayed(longPress, (android.view.ViewConfiguration.getLongPressTimeout() * 0.75f).toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    swipe.move(e)
                    if (kotlin.math.hypot(swipe.dx, swipe.dy) > swipe.slop) removeCallbacks(longPress)
                    if (swipe.axis == Swipe.HORIZONTAL) {
                        moving = true
                        pullPages(swipe.dx, pages().size)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    removeCallbacks(longPress)
                    if (moving) {
                        dragBase = null
                        goTo(PageTurn.target(current, pages().size, pageOffset, step / 2, swipe.velocityX(e), 1000f)); frames(true)
                    } else {
                        // A tap on a page zooms in to it; on the add page, makes one; elsewhere, the centred page.
                        val i = thumbAt(e.x, e.y)
                        when {
                            i == pages().size -> addPage()
                            i in pages().indices -> zoomIn(i)
                            else -> zoomIn(current.coerceAtMost(pages().size - 1))
                        }
                    }
                    swipe.end()
                }
                MotionEvent.ACTION_CANCEL -> { removeCallbacks(longPress); if (moving) { dragBase = null; goTo(current) }; swipe.end() }
            }
            return true
        }
    }

    // The dock row

    private fun rowSpan() = dockH.toFloat()

    private fun setRow(p: Float) {
        rowProgress = p.coerceIn(0f, 1f)
        panel.translationY = rowSpan() * (1 - rowProgress) + ov * (gearH + 2 * dockH + insetBottom)
        panelBg.alpha = (rowProgress * 255).toInt()
        rowHint.alpha = rowProgress // only with the row's panel: closed, it would sit over the navigation bar
        dots.alpha = dotsAlpha()
        row.alpha = rowProgress; gear.alpha = rowProgress
        row.visibility = if (rowProgress == 0f) INVISIBLE else VISIBLE
        gear.visibility = row.visibility
    }

    override fun dropTarget(rawX: Float, rawY: Float): Pair<String, Int>? {
        val grids = buildList<Grid> {
            add(dock)
            if (rowProgress > 0.5f) add(row)
            // Frequent is ranked, not arranged: it takes no drops.
            val p = pages().getOrNull(current)
            if (p is Grid && p !== frequent) add(p)
        }
        // Over a grid, the drop goes to the cell whose centre is nearest, so a gutter never misses.
        // Visible bounds, so a page shrunk for the drag or in the pages view is hit where it is drawn.
        val r = android.graphics.Rect()
        for (g in grids) {
            if (g.childCount == 0 || !g.getGlobalVisibleRect(r) || !r.contains(rawX.toInt(), rawY.toInt())) continue
            // Slot centres come from the layout, not from where the preview has slid the icons,
            // so the drop lands exactly where the hover showed.
            val loc = IntArray(2); g.getLocationOnScreen(loc)
            var best = -1; var bestD = Float.MAX_VALUE
            for (i in 0 until g.childCount) {
                val c = g.getChildAt(i)
                val cx = loc[0] + (c.left + c.width / 2f) * g.scaleX
                val cy = loc[1] + (c.top + c.height / 2f) * g.scaleY
                val dd = kotlin.math.hypot(cx - rawX, cy - rawY)
                if (dd < bestD) { bestD = dd; best = i }
            }
            if (best < 0) continue
            val c = containerOfGrid(g)!!
            // No app lands under a widget.
            if (Layout.isPage(c) && best in l.layout.covered(c, g.columns)) return null
            return c to best
        }
        return null
    }

    private fun gridOf(c: String): Grid? = when {
        c == Layout.DOCK -> dock; c == Layout.ROW -> row
        c == spareName && spare != null -> spare
        Layout.isPage(c) -> own[c]
        else -> null
    }

    /** While an app hovers over a slot, the others slide to where the drop would put them. */
    override fun preview(toC: String, toIndex: Int, key: String, fromC: String?, fromIndex: Int) {
        clearPreview()
        val g = gridOf(toC) ?: return
        // Outlines on the slot it would land in and the one it came from.
        if (fromC == toC) g.outline(listOf(toIndex, fromIndex)) else {
            g.outline(listOf(toIndex)); fromC?.let { gridOf(it)?.outline(listOf(fromIndex)) }
        }
        val slots = l.layout.slots(toC, g.childCount)
        val after = arrange(slots, if (fromC == toC) fromIndex else null, toIndex, key, g.columns)
        if (after == null) {
            // Full: the drop still lands, and the app here shrinks and fades to show it will make way.
            g.getChildAt(toIndex)?.let { makingWay = it; it.animate().scaleX(0.7f).scaleY(0.7f).alpha(0.4f).setDuration(150).start() }
            return
        }
        slots.forEachIndexed { i, k ->
            if (k == null || k == key) return@forEachIndexed
            val ni = after.indexOf(k)
            if (ni == i || ni < 0 || ni >= g.childCount) return@forEachIndexed
            val c = g.getChildAt(i); val t = g.getChildAt(ni)
            c.animate().translationX((t.left - c.left).toFloat()).translationY((t.top - c.top).toFloat()).setDuration(150).start()
        }
    }

    override fun markOrigin(fromC: String?, fromIndex: Int) { fromC?.let { gridOf(it)?.outline(listOf(fromIndex)) } }

    private var makingWay: View? = null

    override fun currentPage(): String? = own.entries.firstOrNull { it.value === pages().getOrNull(current) }?.key

    override fun liftOccupant(toC: String, toIndex: Int): (String, Int, () -> Unit) -> Unit {
        val cell = gridOf(toC)?.getChildAt(toIndex) as? Cell ?: return { _, _, _ -> }
        val from = cell.iconRectOnScreen(); val label = cell.label
        val loc = IntArray(2); getLocationOnScreen(loc)
        // A copy of its icon, where it is now, carries it to its new place.
        val flyer = android.widget.ImageView(home).apply {
            setImageBitmap(cell.iconBitmap); elevation = 8 * d
            x = (from.left - loc[0]).toFloat(); y = (from.top - loc[1]).toFloat()
            scaleX = cell.scaleX; scaleY = cell.scaleY; alpha = cell.alpha
        }
        addView(flyer, LayoutParams(from.width(), from.height()))
        return { dest, destIndex, undo ->
            post {
                val g = gridOf(dest)
                val shown = (dest == Layout.ROW && rowOpen) || (g != null && g === pages().getOrNull(current))
                val target = if (shown) g?.getChildAt(destIndex) as? Cell else null
                if (target != null) {
                    val to = target.iconRectOnScreen()
                    target.alpha = 0f
                    flyer.animate().x((to.left - loc[0]).toFloat()).y((to.top - loc[1]).toFloat()).scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(200).withEndAction { removeView(flyer); target.alpha = 1f }.start()
                } else {
                    // Its place is off the screen: it fades here, and says where it went.
                    flyer.animate().alpha(0f).setDuration(200).withEndAction { removeView(flyer) }.start()
                    val where = if (dest == Layout.ROW) "the dock row" else "page ${l.layout.pageOrder().indexOf(dest) + 1}"
                    snackbar("$label moved to $where", undo)
                }
            }
        }
    }

    override fun clearPreview() {
        makingWay?.animate()?.scaleX(1f)?.scaleY(1f)?.alpha(1f)?.setDuration(150)?.start(); makingWay = null
        for (g in listOf(dock, row) + own.values + listOfNotNull(spare)) g.outline(emptyList())
        for (g in listOf(dock, row) + own.values + listOfNotNull(spare)) for (i in 0 until g.childCount) {
            val c = g.getChildAt(i)
            if (c.translationX != 0f || c.translationY != 0f) c.animate().translationX(0f).translationY(0f).setDuration(150).start()
        }
    }

    /** While an app is dragged the pages shrink a little toward the dock, clearing room for the
     *  drop bar, and a blank page waits after the last for a new page. */
    override fun dragging(on: Boolean) {
        // In the pages view an app moves only between the pages there; no spare page, no shrink.
        if (ovOpen) {
            // The drop bar takes the top; the page headers under it step aside.
            headers.animate().alpha(if (on) 0f else 1f).setDuration(100).start()
            return
        }
        if (on && spare == null) {
            spareName = l.layout.newPageName()
            spare = newPage().also { (it.layoutParams as LayoutParams).height = frequent.layoutParams.height }
            refresh()
        } else if (!on && spare != null) {
            spare?.let { dropPage(it) }; spare = null
            l.layout.compactPages(l.pageCells())
            refresh()
        }
        for (v in pages()) {
            v.pivotX = width / 2f; v.pivotY = v.height.toFloat()
            v.animate().scaleX(if (on) 0.86f else 1f).scaleY(if (on) 0.86f else 1f).setDuration(180).start()
            layers[v]?.apply { pivotX = v.pivotX; pivotY = v.pivotY; animate().scaleX(if (on) 0.86f else 1f).scaleY(if (on) 0.86f else 1f).setDuration(180).start() }
        }
    }

    /** The dots: off by the setting except in the pages view, and gone under the dock row's panel as it comes up. */
    private fun dotsAlpha() = (if (showDots) 1f else ov) * (1f - rowProgress)

    override fun openRowForDrag() { if (rowProgress == 0f) settleRow(1f) }

    override fun rowTop(): Float = height - insetBottom - gearH - 2f * dockH
    override fun inDockBand(rawY: Float): Boolean {
        val loc = IntArray(2); dock.getLocationOnScreen(loc)
        return rawY >= loc[1] - 12 * d
    }

    override fun dragRow(dy: Float) {
        val start = if (rowOpen) 1f else 0f
        setRow(start - dy / rowSpan())
    }

    override fun releaseRow(dy: Float, vDp: Float) {
        val open = when {
            vDp < -Swipe.PANEL_FLING_DP -> true
            vDp > Swipe.PANEL_FLING_DP -> false
            else -> rowProgress >= 0.5f
        }
        settleRow(if (open) 1f else 0f)
    }

    override fun closeRow() = settleRow(0f)

    private fun settleRow(target: Float) {
        val a = android.animation.ValueAnimator.ofFloat(rowProgress, target)
        a.duration = 180
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener { setRow(it.animatedValue as Float) }
        a.start()
    }

    override fun home() { if (widgets.selected) widgets.deselect() else if (ovOpen) zoomIn(homeIndex()) else if (rowProgress > 0f) closeRow() else if (current != homeIndex()) goTo(homeIndex()) }
    override fun back() { if (widgets.selected) widgets.deselect() else if (ovOpen) zoomIn(current.coerceAtMost(pages().size - 1)) else if (rowProgress > 0f) closeRow() }
    override fun busy(): Boolean = ovOpen || widgets.selected
    override val rowOpen get() = rowProgress == 1f || ovOpen
    override fun reset() { widgets.deselect(); setRow(0f); pageAnim?.cancel(); dragBase = null; current = homeIndex(); pageOffset = 0f; placePages() }
}

/** Where an app sits; decides what its actions offer (docs/ux/app-actions.md). */
enum class Place { PAGE, FREQUENT, DOCK, ROW, DRAWER, CALM }
