package app.dlauncher

/**
 * The Frequent page's order (docs/ux/home-quick.md, "The Frequent page"). Pure.
 *
 * [scores] ranks every candidate; [previous] is the order shown last time, so an app only
 * overtakes the one above it when its score is at least [margin] higher (damping keeps
 * muscle memory). [pins] fixes apps to cells; ranked apps flow around them.
 */
object Ranking {
    fun frequent(
        cells: Int,
        scores: Map<String, Double>,
        previous: List<String>,
        pins: Map<Int, String>,
        excluded: Set<String>,
        margin: Double = 0.15,
    ): List<String?> {
        val pinned = pins.values.toSet()
        val candidates = scores.keys.filter { it !in excluded && it !in pinned && (scores[it] ?: 0.0) > 0 }
        // Start from the previous order (apps still candidates), add newcomers by score,
        // then bubble: a later app moves above an earlier one only past the margin.
        val prev = previous.filter { it in candidates }
        val order = ArrayList(prev)
        candidates.filter { it !in prev.toSet() }.sortedByDescending { scores[it] }.forEach { order += it }
        var moved = true
        while (moved) {
            moved = false
            for (i in 1 until order.size) {
                val above = scores[order[i - 1]] ?: 0.0
                val here = scores[order[i]] ?: 0.0
                if (here > above * (1 + margin)) {
                    val t = order[i - 1]; order[i - 1] = order[i]; order[i] = t; moved = true
                }
            }
        }
        val out = arrayOfNulls<String>(cells)
        for ((cell, key) in pins) if (cell in 0 until cells) out[cell] = key
        val it = order.iterator()
        for (i in 0 until cells) if (out[i] == null && it.hasNext()) out[i] = it.next()
        return out.toList()
    }
}
