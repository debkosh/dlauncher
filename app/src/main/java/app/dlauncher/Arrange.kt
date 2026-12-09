package app.dlauncher

/**
 * Where everything goes when [key] is dropped on slot [to] of a container laid out in rows of
 * [columns] (docs/ux/app-actions.md, "One collision rule"; principles.md §5). [from] is its old
 * slot when it moves within the same container, else null. A free target takes it. An occupied
 * one makes room toward the nearest free slot, measured on the grid: in the same row the apps
 * between slide one step along the row; in another row only the displaced app moves, straight
 * there, so no row ever wraps and no other app moves. Null when the container is full.
 * The hover preview and the drop both call this, so the drop is exactly what the hover showed.
 */
fun arrange(slots: List<String?>, from: Int?, to: Int, key: String, columns: Int = slots.size): List<String?>? {
    val s = slots.toMutableList()
    if (from != null) s[from] = null
    val i = s.indexOf(key); if (i >= 0) s[i] = null // already here elsewhere: it moves
    if (s[to] == null) { s[to] = key; return s }
    val row = to / columns; val col = to % columns
    // Nearest on the grid; a tie goes to the same row, then to the side the app came from.
    val free = s.indices.filter { s[it] == null }.minWithOrNull(compareBy<Int>(
        { kotlin.math.hypot((it / columns - row).toDouble(), (it % columns - col).toDouble()) },
        { if (it / columns == row) 0 else 1 },
        { if (from != null && from > to) -it else it },
    )) ?: return null
    if (free / columns == row) {
        if (free > to) for (j in free downTo to + 1) s[j] = s[j - 1] else for (j in free until to) s[j] = s[j + 1]
    } else {
        s[free] = s[to]
    }
    s[to] = key
    return s
}
