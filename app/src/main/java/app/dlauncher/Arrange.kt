package app.dlauncher

/**
 * Where everything goes when [key] is dropped on slot [to] of a container
 * (docs/ux/app-actions.md, "One collision rule"). [from] is its old slot when it moves within
 * the same container, else null. A free target takes it; an occupied one makes room by
 * shifting the apps between it and the nearest free slot one step toward that slot, so
 * nothing is ever covered. Null when the container is full.
 */
fun arrange(slots: List<String?>, from: Int?, to: Int, key: String): List<String?>? {
    val s = slots.toMutableList()
    if (from != null) s[from] = null
    val i = s.indexOf(key); if (i >= 0) s[i] = null // already here elsewhere: it moves
    if (s[to] == null) { s[to] = key; return s }
    // The nearest free slot, preferring the side the app came from on a tie.
    var free = -1
    for (dist in 1 until s.size) {
        val before = to - dist; val after = to + dist
        val order = if (from != null && from > to) listOf(after, before) else listOf(before, after)
        free = order.firstOrNull { it in s.indices && s[it] == null } ?: -1
        if (free >= 0) break
    }
    if (free < 0) return null
    if (free > to) for (j in free downTo to + 1) s[j] = s[j - 1] else for (j in free until to) s[j] = s[j + 1]
    s[to] = key
    return s
}
