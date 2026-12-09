package app.dlauncher

import java.text.Normalizer

/**
 * Drawer search (docs/ux/drawer.md, "Matching"). Pure, so it is tested on the JVM.
 * Tiers, best first: name prefix, word prefix, initials, substring (3+ letters),
 * then one typo against a word prefix, only when nothing else matched (4+ letters).
 */
object Search {
    /** What the index keeps per entry: the normalised full name and its words. */
    class Key(val name: String, val words: List<String>, val initials: String)

    fun key(label: String): Key {
        val words = words(label)
        val name = words.joinToString("")
        return Key(name, words, words.joinToString("") { it.take(1) })
    }

    /** Lower case, accents and punctuation dropped, split at spaces, punctuation and a-B case changes. */
    fun words(label: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var prevLower = false
        for (ch in label) {
            val split = !ch.isLetterOrDigit() || (prevLower && ch.isUpperCase())
            if (split && cur.isNotEmpty()) { out += cur.toString(); cur.clear() }
            if (ch.isLetterOrDigit()) cur.append(ch)
            prevLower = ch.isLowerCase() || ch.isDigit()
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out.map { fold(it) }.filter { it.isNotEmpty() }
    }

    fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).filter { it.isLetterOrDigit() }.lowercase()

    /** The tier a query matches a key in, 1 (best) to 4, or 0 for none; typos are [typoMatch]. */
    fun tier(q: String, k: Key): Int {
        if (q.isEmpty()) return 0
        if (k.name.startsWith(q)) return 1
        if (k.words.any { it.startsWith(q) }) return 2
        if (q.length >= 2 && k.words.size >= 2 && k.initials.startsWith(q) && q.length <= k.words.size) return 3
        if (q.length >= 3 && k.name.contains(q)) return 4
        return 0
    }

    /** One insertion, deletion, substitution or swap against the prefix of any word, or the whole name. */
    fun typoMatch(q: String, k: Key): Boolean {
        if (q.length < 4) return false
        return (k.words + k.name).any { w ->
            (q.length - 1..q.length + 1).any { n -> n in 1..w.length && within1(q, w.substring(0, n)) }
        }
    }

    /** Damerau distance at most 1 (adjacent swap counts as one). */
    fun within1(a: String, b: String): Boolean {
        if (a == b) return true
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        if (a.length == b.length) {
            if (a.substring(i + 1) == b.substring(i + 1)) return true // substitution
            return i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i] && a.substring(i + 2) == b.substring(i + 2)
        }
        return if (a.length > b.length) a.substring(i + 1) == b.substring(i) else a.substring(i) == b.substring(i + 1)
    }

    /**
     * Ranks [items] for [query]: tiers 1..4, then typos only when those found nothing.
     * Within a tier the caller's order is kept, so pass items already sorted by usage then name.
     */
    fun <T> rank(query: String, items: List<T>, key: (T) -> Key): List<T> {
        val q = fold(query)
        if (q.isEmpty()) return emptyList()
        val tiers = Array(4) { ArrayList<T>() }
        for (it in items) { val t = tier(q, key(it)); if (t > 0) tiers[t - 1] += it }
        val found = tiers.flatMap { it }
        if (found.isNotEmpty()) return found
        return items.filter { typoMatch(q, key(it)) }
    }
}
