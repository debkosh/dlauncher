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
 * The Quick surface (docs/ux/home-quick.md): the Frequent page, the five-slot dock, and the
 * dock's slide-up row with the settings gear. His own pages and widgets come next.
 */
@SuppressLint("ViewConstructor")
class QuickView(private val home: HomeActivity) : FrameLayout(home), Surface {
    override val view: View get() = this
    private val l = home.l
    private val d = resources.displayMetrics.density
    private val cellH get() = ((Cell.iconDp() + 36) * d).toInt()
    private val dockH get() = ((Cell.iconDp() + 20) * d).toInt()
    private val gearH = (40 * d).toInt()
    private var insetTop = 0
    private var insetBottom = 0

    private val frequent = Grid(home, l.layout.columns, spreadRows = true)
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
        panel.addView(gear, LayoutParams((48 * d).toInt(), gearH, Gravity.END or Gravity.TOP).apply { marginEnd = (8 * d).toInt() })
        panel.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, dockH, Gravity.TOP).apply { topMargin = gearH })
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        addView(dock, LayoutParams(LayoutParams.MATCH_PARENT, dockH, Gravity.BOTTOM))
        homeMenuOnLongPress { home.root }
        setRow(0f)
        refresh()
    }

    override fun setInsets(top: Int, bottom: Int) {
        insetTop = top; insetBottom = bottom
        topShade.layoutParams.height = top + (32 * d).toInt()
        bottomShade.layoutParams.height = bottom + dockH + (48 * d).toInt()
        dock.layoutParams.height = dockH; row.layoutParams.height = dockH
        (dock.layoutParams as LayoutParams).bottomMargin = bottom
        panel.layoutParams.height = gearH + dockH + dockH + bottom
        frequent.setPadding(0, top + (8 * d).toInt(), 0, 0)
        (partial.layoutParams as LayoutParams).bottomMargin = bottom + dockH
        requestLayout()
        setRow(rowProgress)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val avail = h - insetTop - (8 * d).toInt() - dockH - insetBottom - (24 * d).toInt()
        val rows = Grid.rowsThatFit(avail, cellH)
        (frequent.layoutParams as LayoutParams).height = rows * cellH + insetTop + (8 * d).toInt() + (rows * 4 * d).toInt()
        val cells = rows * l.layout.columns
        if (cells != l.cells()) post { l.layout.setPref("frequentCells", cells); l.prepare { if (l.apply()) refresh() } }
        post { requestLayout() }
    }

    override fun refresh() {
        frequent.columns = l.layout.columns
        fill(frequent, l.frequent.take(l.cells()), Place.FREQUENT, labels = true)
        fill(dock, l.layout.slots(Layout.DOCK, Layout.DOCK_SLOTS), Place.DOCK, labels = false)
        fill(row, l.layout.slots(Layout.ROW, Layout.DOCK_SLOTS), Place.ROW, labels = false)
        partial.visibility = if (l.usagePartial && !l.layout.pref("partialDismissed", false)) VISIBLE else GONE
    }

    private fun fill(grid: Grid, keys: List<String?>, place: Place, labels: Boolean) {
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
            c.tag = i; c.place = place; c.slot = i
            c.alpha = if (keep && app == null) 0.4f else 1f
        }
    }

    private fun cell(place: Place, labels: Boolean): Cell = Cell(home, labels, Color.WHITE).apply {
        setOnClickListener { v -> key?.let { home.launch(v, it) }; if (place == Place.ROW) postDelayed({ closeRow() }, 300) }
        setOnLongClickListener { v -> key?.let { Actions.show(home, v as Cell, place, tag as Int) }; true }
    }

    // The dock row

    private fun rowSpan() = (gearH + dockH).toFloat()

    private fun setRow(p: Float) {
        rowProgress = p.coerceIn(0f, 1f)
        panel.translationY = rowSpan() * (1 - rowProgress)
        panelBg.alpha = (rowProgress * 255).toInt()
        row.alpha = rowProgress; gear.alpha = rowProgress
        row.visibility = if (rowProgress == 0f) INVISIBLE else VISIBLE
        gear.visibility = row.visibility
    }

    override fun dropTarget(rawX: Float, rawY: Float): Pair<Place, Int>? {
        val grids = buildList {
            add(dock to Place.DOCK)
            if (rowProgress > 0.5f) add(row to Place.ROW)
            add(frequent to Place.FREQUENT)
        }
        val loc = IntArray(2)
        for ((g, p) in grids) for (i in 0 until g.childCount) {
            val c = g.getChildAt(i); c.getLocationOnScreen(loc)
            if (rawX >= loc[0] && rawX < loc[0] + c.width && rawY >= loc[1] && rawY < loc[1] + c.height) return p to i
        }
        return null
    }

    override fun openRowForDrag() { if (rowProgress == 0f) settleRow(1f) }

    override fun rowTop(): Float = height - insetBottom - dockH - rowSpan()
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

    override fun home() { if (rowProgress > 0f) closeRow() }
    override fun back() { if (rowProgress > 0f) closeRow() }
    override fun reset() { setRow(0f) }
}

/** Where an app sits; decides what its actions offer (docs/ux/app-actions.md). */
enum class Place { FREQUENT, DOCK, ROW, DRAWER, CALM }
