package app.dlauncher

/**
 * The pure geometry and order behind our own widgets (docs/ux/widgets.md), kept free of Android
 * and JSON so every rule is tested on the JVM.
 */

/** A widget's place on a page: its top-left cell and its size in cells. */
data class Span(val col: Int, val row: Int, val w: Int, val h: Int) {
    val right get() = col + w
    val bottom get() = row + h
    fun cells(columns: Int): List<Int> = (row until bottom).flatMap { r -> (col until right).map { c -> r * columns + c } }
    fun covers(c: Int, r: Int) = c in col until right && r in row until bottom
    fun overlaps(o: Span) = col < o.right && o.col < right && row < o.bottom && o.row < bottom
}

/** A size in cells; [PAGE] is the whole page. */
data class Size(val w: Int, val h: Int) {
    val page get() = w == 0 && h == 0
    override fun toString() = if (page) "Page" else "$w×$h"
    companion object { val PAGE = Size(0, 0) }
}

object WidgetGeometry {
    /** The first free area of [w] × [h] on a [columns] × [rows] page, top-left first; null when none fits. */
    fun firstFit(taken: Set<Int>, columns: Int, rows: Int, w: Int, h: Int): Span? {
        if (w > columns || h > rows) return null
        for (r in 0..rows - h) for (c in 0..columns - w) {
            val s = Span(c, r, w, h)
            if (s.cells(columns).none { it in taken }) return s
        }
        return null
    }

    /** Which corner a handle is on. */
    enum class Corner(val left: Boolean, val top: Boolean) { TOP_LEFT(true, true), TOP_RIGHT(false, true), BOTTOM_LEFT(true, false), BOTTOM_RIGHT(false, false) }

    /**
     * Dragging [corner] of [start] by [dCols] × [dRows] whole cells. The frame moves one cell at a
     * time and stops at [min], at the page edge and at the first taken cell; nothing is pushed.
     */
    fun resize(start: Span, corner: Corner, dCols: Int, dRows: Int, min: Size, columns: Int, rows: Int, taken: Set<Int>): Span {
        fun ok(s: Span) = s.w >= min.w && s.h >= min.h && s.col >= 0 && s.row >= 0 && s.right <= columns && s.bottom <= rows &&
            s.cells(columns).none { it in taken }
        fun step(s: Span, dc: Int, dr: Int): Span {
            var c = s.col; var r = s.row; var w = s.w; var h = s.h
            if (corner.left) { c += dc; w -= dc } else w += dc
            if (corner.top) { r += dr; h -= dr } else h += dr
            return Span(c, r, w, h)
        }
        var s = start
        val sc = Integer.signum(dCols); val sr = Integer.signum(dRows)
        repeat(kotlin.math.abs(dCols)) { val n = step(s, sc, 0); if (ok(n)) s = n else return@repeat }
        repeat(kotlin.math.abs(dRows)) { val n = step(s, 0, sr); if (ok(n)) s = n else return@repeat }
        return s
    }

    /**
     * Shrink after Fill page: of the apps Fill page [moved] (slot to key) to the overflow page, those
     * that come back. One comes back only if it is still where Fill page put it there, its old
     * slot here is still empty, and the shrunk widget does not cover it ([covered]).
     */
    fun comeBack(moved: List<Pair<Int, String>>, overflow: List<String?>, here: List<String?>, covered: Set<Int>): List<Pair<Int, String>> =
        moved.filter { (i, k) -> overflow.getOrNull(i) == k && here.getOrNull(i) == null && i !in covered }

    /**
     * A widget's span after the grid becomes [columns] × [rows]: a full-page one takes the new
     * page; any other keeps its row and column, as apps do, and is cut back at the new edges.
     */
    fun refit(span: Span, full: Boolean, columns: Int, rows: Int): Span {
        if (full) return Span(0, 0, columns, rows)
        val c = span.col.coerceAtMost(columns - 1); val r = span.row.coerceAtMost(rows - 1)
        return Span(c, r, span.w.coerceAtMost(columns - c), span.h.coerceAtMost(rows - r))
    }

    /**
     * What Fill page moves: every app slot and every other widget on the page, in reading order
     * (top-left first). They go to a new page after this one at the places they had, so the order
     * he made is kept and everything fits.
     */
    fun displaced(slots: List<String?>, widgets: List<Pair<String, Span>>, self: String, columns: Int): List<Any> {
        val items = ArrayList<Pair<Int, Any>>()
        slots.forEachIndexed { i, k -> if (k != null) items += i to (i to k) }
        widgets.filter { it.first != self }.forEach { (id, s) -> items += (s.row * columns + s.col) to (id to s) }
        return items.sortedBy { it.first }.map { it.second }
    }
}

/**
 * Which photo comes next. Shuffle deals every photo once in a random order before dealing again,
 * and a new deal never starts with the photo just shown. In order goes round.
 */
data class Rotation(val order: List<Int>, val pos: Int) {
    val current get() = order.getOrNull(pos) ?: 0

    fun next(n: Int, shuffle: Boolean, random: java.util.Random): Rotation {
        if (n <= 0) return Rotation(emptyList(), 0)
        if (!shuffle) return Rotation((0 until n).toList(), if (order.size == n && pos in 0 until n) (current + 1) % n else 0)
        if (order.size == n && pos + 1 < n) return Rotation(order, pos + 1)
        return Rotation(deal(n, if (order.isEmpty()) -1 else current, random), 0)
    }

    companion object {
        fun deal(n: Int, avoidFirst: Int, random: java.util.Random): List<Int> {
            val d = (0 until n).toMutableList()
            for (i in n - 1 downTo 1) { val j = random.nextInt(i + 1); val t = d[i]; d[i] = d[j]; d[j] = t }
            // Never the same photo twice in a row across deals.
            if (n > 1 && d[0] == avoidFirst) { val t = d[0]; d[0] = d[1]; d[1] = t }
            return d
        }
    }
}

/** An Android app widget's sizes in our cells, and whether it may fill a page. */
data class AppSizing(val default: Size, val min: Size, val resizeW: Boolean, val resizeH: Boolean, val canFill: Boolean)

/**
 * Android app widgets in our cells (widgets.md, "Android app widgets", Size). All lengths in dp.
 * A cell is [pitchW] × [pitchH]; a widget is drawn [gapW] × [gapH] smaller than its cells.
 */
object AppWidgetCells {
    /** How many cells [dp] needs: (dp + gap) / pitch, rounded up, 1 to [max]. */
    fun cells(dp: Int, pitch: Float, gap: Float, max: Int): Int =
        kotlin.math.ceil((dp + gap) / pitch).toInt().coerceIn(1, max.coerceAtLeast(1))

    fun sizing(
        minW: Int, minH: Int, minResizeW: Int, minResizeH: Int, maxResizeW: Int, maxResizeH: Int,
        targetW: Int, targetH: Int, resizeW: Boolean, resizeH: Boolean,
        pitchW: Float, pitchH: Float, gapW: Float, gapH: Float, columns: Int, rows: Int,
    ): AppSizing {
        // Android 12's target cells when the provider gives them, else its minimum rounded up.
        val w = if (targetW > 0) targetW.coerceIn(1, columns) else cells(minW, pitchW, gapW, columns)
        val h = if (targetH > 0) targetH.coerceIn(1, rows) else cells(minH, pitchH, gapH, rows)
        // It shrinks only along the axes it resizes on, to its minResize size.
        val mw = if (resizeW) cells(if (minResizeW > 0) minResizeW else minW, pitchW, gapW, columns).coerceAtMost(w) else w
        val mh = if (resizeH) cells(if (minResizeH > 0) minResizeH else minH, pitchH, gapH, rows).coerceAtMost(h) else h
        // Fill page only when it resizes both ways and no maximum stops short of the page.
        val fillW = resizeW && (maxResizeW <= 0 || maxResizeW >= columns * pitchW - gapW)
        val fillH = resizeH && (maxResizeH <= 0 || maxResizeH >= rows * pitchH - gapH)
        return AppSizing(Size(w, h), Size(mw, mh), resizeW, resizeH, fillW && fillH)
    }
}
