package app.dlauncher

/**
 * Where everything goes when [key] is dropped on slot [to] of a container laid out in rows of
 * [columns] (docs/ux/app-actions.md, "One collision rule"; principles.md §5). [from] is its old
 * slot when it moves within the same container, else null. A free target takes it. An occupied
 * one makes room toward the nearest free slot, measured on the grid: in the same row the apps
 * between slide one step along the row; in another row only the displaced app moves, straight
 * there, so no row ever wraps and no other app moves. Null when the container is full.
 * The hover preview and the drop both call this, so the drop is exactly what the hover showed.
 * [blocked] slots lie under a widget: nothing lands there, and no slide crosses one.
 */
fun arrange(slots: List<String?>, from: Int?, to: Int, key: String, columns: Int = slots.size, blocked: Set<Int> = emptySet()): List<String?>? {
    if (to in blocked) return null
    val s = slots.toMutableList()
    if (from != null) s[from] = null
    val i = s.indexOf(key); if (i >= 0) s[i] = null // already here elsewhere: it moves
    if (s[to] == null) { s[to] = key; return s }
    val row = to / columns; val col = to % columns
    // Nearest on the grid; a tie goes to the same row, then to the side the app came from.
    val free = s.indices.filter { s[it] == null && it !in blocked }.minWithOrNull(compareBy<Int>(
        { kotlin.math.hypot((it / columns - row).toDouble(), (it % columns - col).toDouble()) },
        { if (it / columns == row) 0 else 1 },
        { if (from != null && from > to) -it else it },
    )) ?: return null
    val between = if (free > to) (to + 1 until free) else (free + 1 until to)
    if (free / columns == row && between.none { it in blocked }) {
        if (free > to) for (j in free downTo to + 1) s[j] = s[j - 1] else for (j in free until to) s[j] = s[j + 1]
    } else {
        s[free] = s[to]
    }
    s[to] = key
    return s
}

/**
 * Where an app goes when a drop lands on it in a full container (app-actions.md, the collision
 * rule): from the dock, the dock row's first free slot; then the first free cell on the page he
 * is on, then the next page with room. Null means a new page after the last.
 * [pages] are his own pages in order with their slots; [current] is the page he is on.
 */
fun overflow(fromDock: Boolean, row: List<String?>, pages: List<Pair<String, List<String?>>>, current: String): Pair<String, Int>? {
    if (fromDock) row.indexOf(null).takeIf { it >= 0 }?.let { return Layout.ROW to it }
    val start = pages.indexOfFirst { it.first == current }.coerceAtLeast(0)
    for ((name, slots) in pages.drop(start)) slots.indexOf(null).takeIf { it >= 0 }?.let { return name to it }
    return null
}

/**
 * A page's slots after the grid changes from [oldCols] × [oldRows] to [newCols] × [newRows]
 * (settings.md): every app keeps its row and column while both still exist; the rest leave, in
 * reading order, as the second list, for new pages at the end.
 */
fun regrid(slots: List<String?>, oldCols: Int, newCols: Int, newRows: Int): Pair<List<String?>, List<String>> {
    val out = arrayOfNulls<String>(newCols * newRows)
    val moved = ArrayList<String>()
    slots.forEachIndexed { i, k ->
        if (k == null) return@forEachIndexed
        val r = i / oldCols; val c = i % oldCols
        if (r < newRows && c < newCols) out[r * newCols + c] = k else moved += k
    }
    return out.toList() to moved
}

/**
 * Auto rows (home-spacing.md): the gap under an icon's label equals the gap beside the icon, so a
 * row's pitch is the column's width plus the label. As many such rows as fit [gridH], rounded to
 * the nearest, at least 4, and never so many that the gap drops under [minGap].
 */
fun equalGapRows(gridH: Float, cellW: Float, iconPx: Float, labelPx: Float, minGap: Float): Int {
    var rows = Math.round(gridH / (cellW + labelPx)).coerceAtLeast(4)
    while (rows > 4 && gridH / rows < iconPx + labelPx + minGap) rows--
    return rows
}
