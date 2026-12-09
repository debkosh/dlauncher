package app.dlauncher

import org.json.JSONArray
import org.json.JSONObject

/**
 * The layout model: the one source of truth every surface reads (docs/design.md). Each node
 * is an item in the "launcher" collection of [Store]:
 * - "slot", guid "<container>/<index>" (dock, row, frequent pins): {"app": key}
 * - "app", guid = app key: {"hidden", "pause", "label"}
 * - "frequent", guid "order": {"apps": [...]} — the Frequent order last shown, so a new phone
 *   knows what belonged there
 * - "prefs", guid "prefs": the settings
 * Every change is one named command and is saved at once.
 */
class Layout(private val store: Store) {
    private val listeners = ArrayList<() -> Unit>()
    fun onChange(l: () -> Unit) { listeners += l }
    private fun changed() = listeners.forEach { it() }

    // Slots

    fun slot(container: String, i: Int): String? =
        store.get(C, "$container/$i")?.private?.optString("app")?.ifEmpty { null }

    fun slots(container: String, n: Int): List<String?> = (0 until n).map { slot(container, it) }

    fun pins(): Map<Int, String> = store.all(C, "slot")
        .filter { it.guid.startsWith("frequent/") }
        .mapNotNull { i -> i.private?.optString("app")?.ifEmpty { null }?.let { i.guid.substringAfter('/').toInt() to it } }
        .toMap()

    fun setSlot(container: String, i: Int, key: String?) {
        if (key == null) store.delete(C, "slot", "$container/$i")
        else store.put(C, "slot", "$container/$i", JSONObject().put("app", key))
        changed()
    }

    /** The first free slot of [container] gets [key]; false when it is full. */
    fun addTo(container: String, n: Int, key: String): Boolean {
        val free = (0 until n).firstOrNull { slot(container, it) == null } ?: return false
        setSlot(container, free, key)
        return true
    }

    fun removeFrom(container: String, n: Int, key: String) {
        (0 until n).filter { slot(container, it) == key }.forEach { setSlot(container, it, null) }
    }

    // Per app

    private fun flags(key: String): JSONObject = store.get(C, key)?.private ?: JSONObject()

    fun hidden(key: String) = flags(key).optBoolean("hidden")
    fun paused(key: String) = flags(key).optBoolean("pause")
    fun label(key: String): String? = flags(key).optString("label").ifEmpty { null }

    fun hiddenKeys(): Set<String> = store.all(C, "app").filter { it.private?.optBoolean("hidden") == true }.map { it.guid }.toSet()

    /** Apps the person took off Frequent ("Don't show in Frequent"). */
    fun excludedKeys(): Set<String> = store.all(C, "app").filter { it.private?.optBoolean("exclude") == true }.map { it.guid }.toSet()

    fun setFlag(key: String, name: String, value: Any?) {
        val f = flags(key)
        if (value == null || value == false || value == "") f.remove(name) else f.put(name, value)
        if (f.length() == 0) store.delete(C, "app", key) else store.put(C, "app", key, f)
        changed()
    }

    // Frequent

    fun frequentOrder(): List<String> =
        store.get(C, "order")?.private?.optJSONArray("apps")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()

    /** Saved without telling listeners: the order is computed off screen and shown at the next home. */
    fun saveFrequentOrder(keys: List<String>) {
        if (keys == frequentOrder()) return
        store.put(C, "frequent", "order", JSONObject().put("apps", JSONArray(keys)))
    }

    // Settings

    private fun prefsObj(): JSONObject = store.get(C, "prefs")?.private ?: JSONObject()

    fun pref(name: String, default: String): String = prefsObj().optString(name, default)
    fun pref(name: String, default: Int): Int = prefsObj().optInt(name, default)
    fun pref(name: String, default: Boolean): Boolean = prefsObj().optBoolean(name, default)

    /** How many own pages there are. */
    fun ownPages(): Int = pref("ownPages", 1).coerceAtLeast(1)

    /** Drops empty own pages after the first, moving later ones down, so no blank page lingers. */
    fun compactPages(cells: Int) {
        val n = ownPages()
        val kept = (2..n).map { slots(page(it), cells) }.filter { p -> p.any { it != null } }
        kept.forEachIndexed { i, p -> p.forEachIndexed { j, k -> if (slot(page(i + 2), j) != k) setSlot(page(i + 2), j, k) } }
        for (pg in kept.size + 2..n) for (j in 0 until cells) if (slot(page(pg), j) != null) setSlot(page(pg), j, null)
        if (kept.size + 1 != n) setPref("ownPages", kept.size + 1)
    }

    fun setPref(name: String, value: Any) {
        store.put(C, "prefs", "prefs", prefsObj().put(name, value))
        changed()
    }

    val surface: String get() = pref("surface", "quick")
    val columns: Int get() = pref("columns", 5).coerceIn(4, 6)

    companion object {
        const val C = "launcher"
        const val DOCK = "dock"
        const val ROW = "row"
        const val FREQUENT = "frequent"
        /** His own pages: "page1" (home) and on. */
        const val PAGE = "page1"
        fun page(n: Int) = "page$n"
        fun isPage(c: String) = c.startsWith("page")
        const val DOCK_SLOTS = 5
    }
}
