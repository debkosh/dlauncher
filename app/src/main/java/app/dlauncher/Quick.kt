package app.dlauncher

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The Quick surface (docs/ux/home-quick.md): pages side by side (his own home page first, then
 * Frequent), the five-slot dock, and the dock's slide-up row with the settings gear.
 */
@SuppressLint("ViewConstructor")
class QuickView(private val home: HomeActivity) : FrameLayout(home), Surface {
    override val view: View get() = this
    private val l = home.l
    private val d = resources.displayMetrics.density
    // home-spacing.md: a 96 dp dock band, 12 dp side margins shared by grid and dock, a 24 dp dot strip.
    private val dockH get() = maxOf((96 * d).toInt(), ((Cell.iconDp() + 24) * d).toInt())
    private val side = (12 * d).toInt()
    private val dotsH = (24 * d).toInt()
    private val gearH = (40 * d).toInt()
    private var insetTop = 0
    private var insetBottom = 0

    private val frequent = Grid(home, l.layout.columns, rows = 6)
    /** His own pages, page1 (home) first; while an app is dragged, a blank one waits after the last. */
    private val own = LinkedHashMap<String, Grid>()
    private var spare: Grid? = null
    private var spareName = ""
    private val hint = TextView(home)
    private val dots = LinearLayout(home)
    private var current = 0 // set to home on the first refresh
    private var pageOffset = 0f
    /** The pages in order; the first is home. Frequent is a page he can turn off. */
    private fun pages(): List<View> = buildList {
        for (n in l.layout.pageOrder()) (if (n == Layout.FREQUENT) frequent else own[n])?.let { add(it) }
        spare?.let { add(it) }
    }

    private fun homeIndex() = l.layout.pageOrder().indexOf(l.layout.homePage()).coerceAtLeast(0)

    private fun newPage(): Grid = Grid(home, l.layout.columns, rows = frequent.rows).also { g ->
        g.setPadding(side, insetTop + (8 * d).toInt(), side, 0)
        addView(g, indexOfChild(frequent), LayoutParams(LayoutParams.MATCH_PARENT, frequent.layoutParams?.height ?: 0))
    }

    /** One grid per own page, matching the layout's count. */
    private fun syncOwn() {
        val names = l.layout.ownPageNames()
        for (n in names) if (n !in own) own[n] = newPage()
        for (n in own.keys - names.toSet()) own.remove(n)?.let { removeView(it) }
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

    private var rowProgress = 0f
    override val rowOpen get() = rowProgress == 1f

    // Soft shades behind the status and navigation bars, so their icons read on any wallpaper.
    private val topShade = View(home).apply {
        background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x47000000, 0))
    }
    private val bottomShade = View(home).apply {
        background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0x59000000, 0))
    }

    init {
        addView(topShade, LayoutParams(LayoutParams.MATCH_PARENT, (64 * d).toInt(), Gravity.TOP))
        addView(bottomShade, LayoutParams(LayoutParams.MATCH_PARENT, (160 * d).toInt(), Gravity.BOTTOM))
        addView(frequent)
        own[Layout.PAGE] = newPage()
        hint.apply {
            text = "Your home page\nLong-press an app in the drawer and drag it here"
            setTextColor(0xCCFFFFFF.toInt()); textSize = 14f; gravity = Gravity.CENTER
            setShadowLayer(3 * d, 0f, d, 0x99000000.toInt())
        }
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        dots.orientation = LinearLayout.HORIZONTAL
        dots.gravity = Gravity.CENTER
        addView(dots, LayoutParams(LayoutParams.MATCH_PARENT, (12 * d).toInt(), Gravity.BOTTOM))
        partial.apply {
            text = "Frequent is partial. Allow usage access   ✕"
            setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
            setShadowLayer(3 * d, 0f, d, 0x99000000.toInt())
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
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        homeMenuOnLongPress { home.root }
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
        panel.layoutParams.height = gearH + dockH + dockH + bottom
        (listOf(frequent) + own.values + listOfNotNull(spare)).forEach { it.setPadding(side, top + (8 * d).toInt(), side, 0) }
        dock.setPadding(side, 0, side, 0); row.setPadding(side, 0, side, 0)
        dots.layoutParams.height = dotsH
        (dots.layoutParams as LayoutParams).bottomMargin = bottom + dockH
        (partial.layoutParams as LayoutParams).bottomMargin = bottom + dockH + dotsH
        requestLayout()
        setRow(rowProgress)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The grid runs from under the status bar to the dot strip, in a fixed number of rows:
        // his setting, else as many 104 dp rows as fit, 5 to 7 (home-spacing.md).
        val gridBottom = h - insetBottom - dockH - dotsH
        val gridH = gridBottom - insetTop - (8 * d).toInt()
        val set = l.layout.pref("rows", 0)
        val rows = if (set in 5..7) set else (gridH / (104 * d)).toInt().coerceIn(5, 7)
        (listOf(frequent) + own.values + listOfNotNull(spare)).forEach { g -> g.rows = rows; (g.layoutParams as LayoutParams).height = gridBottom }
        post { placePages() }
        // Frequent fills all rows but the last, so there is always empty space to press.
        val cols = l.layout.columns
        if ((rows - 1) * cols != l.cells() || rows * cols != l.pageCells()) post {
            l.layout.setPref("pageCells", rows * cols)
            l.layout.setPref("frequentCells", (rows - 1) * cols); l.prepare { if (l.apply()) refresh() }
        }
        post { requestLayout() }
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
        val empty = own.keys.all { n -> l.layout.slots(n, l.pageCells()).all { it == null } }
        hint.visibility = if (empty && l.catalog.apps.isNotEmpty() && own[l.layout.homePage()] != null) VISIBLE else GONE
        if (current >= pages().size) current = homeIndex()
        dots.removeAllViews()
        if (pages().size > 1) pages().indices.forEach { i ->
            dots.addView(View(home).apply { background = roundRect(Color.WHITE, 3 * d) },
                LinearLayout.LayoutParams((6 * d).toInt(), (6 * d).toInt()).apply { val m = (4 * d).toInt(); setMargins(m, 0, m, 0) })
        }
        placePages()
        fill(dock, l.layout.slots(Layout.DOCK, Layout.DOCK_SLOTS), Place.DOCK, labels = false, container = Layout.DOCK)
        fill(row, l.layout.slots(Layout.ROW, Layout.DOCK_SLOTS), Place.ROW, labels = false, container = Layout.ROW)
        partial.visibility = if (l.usagePartial && !l.layout.pref("partialDismissed", false) && pages().getOrNull(current) == frequent) VISIBLE else GONE
    }

    // Pages: side by side, the current one under the finger while a horizontal swipe lasts.

    private fun placePages() {
        val ps = pages()
        val w = width.toFloat()
        frequent.visibility = if (frequent in ps) VISIBLE else GONE
        if (current > ps.size - 1) current = ps.size - 1
        ps.forEachIndexed { i, v -> v.translationX = (i - current) * w + pageOffset }
        own[l.layout.homePage()]?.let { hint.translationX = it.translationX }
        for (i in 0 until dots.childCount) dots.getChildAt(i).alpha = if (i == current) 1f else 0.4f
    }

    override fun dragPages(dx: Float) {
        val last = pages().size - 1
        // Past the first or last page the pages resist, so the edge is felt, not hit.
        pageOffset = if ((current == 0 && dx > 0) || (current == last && dx < 0)) dx * 0.25f else dx
        placePages()
    }

    override fun releasePages(dx: Float, vDp: Float) {
        val last = pages().size - 1
        val target = when {
            (vDp < -Swipe.PANEL_FLING_DP || dx < -width / 3f) && current < last -> current + 1
            (vDp > Swipe.PANEL_FLING_DP || dx > width / 3f) && current > 0 -> current - 1
            else -> current
        }
        goTo(target)
    }

    private fun goTo(target: Int) {
        val from = pageOffset + (current - target) * width.toFloat()
        current = target
        val a = android.animation.ValueAnimator.ofFloat(from, 0f)
        a.duration = 220
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener { pageOffset = it.animatedValue as Float; placePages() }
        a.start()
        partial.visibility = if (l.usagePartial && !l.layout.pref("partialDismissed", false) && pages().getOrNull(current) == frequent) VISIBLE else GONE
    }

    override fun flipForDrag(dir: Int) {
        val t = current + dir
        if (t in pages().indices) goTo(t)
    }

    private fun fill(grid: Grid, keys: List<String?>, place: Place, labels: Boolean, container: String? = null) {
        while (grid.childCount < keys.size) grid.addView(cell(place, labels))
        while (grid.childCount > keys.size) grid.removeViewAt(grid.childCount - 1)
        keys.forEachIndexed { i, k ->
            val c = grid.getChildAt(i) as Cell
            val app = k?.let { l.catalog.byKey[it] }
            // Before the catalog loads every key would look missing: show nothing until then.
            val shown = if (l.catalog.apps.isEmpty()) null else k
            // An unpinned Frequent app that is gone is skipped, never a placeholder.
            val keep = shown != null && (app != null || place != Place.FREQUENT || l.layout.pins()[i] == k)
            c.bind(if (keep) app else null, if (keep) k else null, k?.let { l.layout.label(it) })
            c.tag = i; c.place = place; c.slot = i; c.container = container
            c.translationX = 0f; c.translationY = 0f
            c.alpha = if (keep && app == null && !Shortcuts.isKey(k)) 0.4f else 1f
        }
    }

    private fun cell(place: Place, labels: Boolean): Cell = Cell(home, labels, Color.WHITE).apply {
        setOnClickListener { v -> key?.let { home.launch(v, it) }; if (place == Place.ROW) postDelayed({ closeRow() }, 300) }
        setOnLongClickListener { v ->
            val k = key
            if (k != null) Actions.show(home, v as Cell, place, tag as Int, (v as Cell).container) else home.root.homeMenu(v, v.width / 2f, v.height / 2f)
            true
        }
    }

    // The dock row

    private fun rowSpan() = dockH.toFloat()

    private fun setRow(p: Float) {
        rowProgress = p.coerceIn(0f, 1f)
        panel.translationY = rowSpan() * (1 - rowProgress)
        panelBg.alpha = (rowProgress * 255).toInt()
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
        val r = android.graphics.Rect()
        for (g in grids) for (i in 0 until g.childCount) {
            // Visible bounds, so a page shrunk for the drag is hit where it is drawn.
            if (g.getChildAt(i).getGlobalVisibleRect(r) && r.contains(rawX.toInt(), rawY.toInt())) return containerOfGrid(g)!! to i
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
        val after = arrange(slots, if (fromC == toC) fromIndex else null, toIndex, key) ?: return
        slots.forEachIndexed { i, k ->
            if (k == null || k == key) return@forEachIndexed
            val ni = after.indexOf(k)
            if (ni == i || ni < 0 || ni >= g.childCount) return@forEachIndexed
            val c = g.getChildAt(i); val t = g.getChildAt(ni)
            c.animate().translationX((t.left - c.left).toFloat()).translationY((t.top - c.top).toFloat()).setDuration(150).start()
        }
    }

    override fun markOrigin(fromC: String?, fromIndex: Int) { fromC?.let { gridOf(it)?.outline(listOf(fromIndex)) } }

    override fun clearPreview() {
        for (g in listOf(dock, row) + own.values + listOfNotNull(spare)) g.outline(emptyList())
        for (g in listOf(dock, row) + own.values + listOfNotNull(spare)) for (i in 0 until g.childCount) {
            val c = g.getChildAt(i)
            if (c.translationX != 0f || c.translationY != 0f) c.animate().translationX(0f).translationY(0f).setDuration(150).start()
        }
    }

    /** While an app is dragged the pages shrink a little toward the dock, clearing room for the
     *  drop bar, and a blank page waits after the last for a new page. */
    override fun dragging(on: Boolean) {
        if (on && spare == null) {
            spareName = l.layout.newPageName()
            spare = newPage().also { (it.layoutParams as LayoutParams).height = frequent.layoutParams.height }
            refresh()
        } else if (!on && spare != null) {
            removeView(spare); spare = null
            l.layout.compactPages(l.pageCells())
            refresh()
        }
        for (v in pages()) {
            v.pivotX = width / 2f; v.pivotY = v.height.toFloat()
            v.animate().scaleX(if (on) 0.86f else 1f).scaleY(if (on) 0.86f else 1f).setDuration(180).start()
        }
    }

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

    override fun home() { if (rowProgress > 0f) closeRow() else if (current != homeIndex()) goTo(homeIndex()) }
    override fun back() { if (rowProgress > 0f) closeRow() }
    override fun reset() { setRow(0f); current = homeIndex(); pageOffset = 0f; placePages() }
}

/** Where an app sits; decides what its actions offer (docs/ux/app-actions.md). */
enum class Place { PAGE, FREQUENT, DOCK, ROW, DRAWER, CALM }
