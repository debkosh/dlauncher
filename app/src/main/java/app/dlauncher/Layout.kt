package app.dlauncher

import org.json.JSONArray
import org.json.JSONObject

/**
 * The layout model: the one source of truth every surface reads (docs/design.md). Each node
 * is an item in the "launcher" collection of [Store]:
 * - "slot", guid "<container>/<index>" (dock, row, his pages, frequent pins): {"app": key}
 * - "app", guid = app key: {"hidden", "pause", "label", "exclude"}
 * - "frequent", guid "order": {"apps": [...]} — the Frequent order last shown, so a new phone
 *   knows what belonged there
 * - "prefs", guid "prefs": the settings
 * - "widget", guid = its id: {"kind", "page", "col", "row", "w", "h", "full", "was", "state", "spill"}
 * Every change is one named command and is saved at once.
 */
class Layout(private val store: Store) {
    private val listeners = ArrayList<() -> Unit>()
    fun onChange(l: () -> Unit) { listeners += l }
    fun removeOnChange(l: () -> Unit) { listeners -= l }
    private fun changed() = listeners.forEach { it() }
    /** Every item may have changed at once (a restore): everyone reads again. */
    fun reloaded() = changed()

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

    /** Apps the person took off Frequent ("Not here" in its popup, or dragged to Remove). */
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

    // Widgets (docs/ux/widgets.md): our own, placed on his pages by span, each with a small
    // JSON of its own state (cities, or photos and their order).

    fun widgets(): List<Placed> = store.all(C, "widget").mapNotNull { i -> i.private?.let { Placed.from(i.guid, it) } }

    fun widget(id: String): Placed? = store.get(C, id)?.private?.let { Placed.from(id, it) }

    fun putWidget(w: Placed) {
        store.put(C, "widget", w.id, w.toJson())
        changed()
    }

    /** Saved without telling listeners: a widget's own running state (which photo is next). */
    fun saveWidgetQuietly(w: Placed) = store.put(C, "widget", w.id, w.toJson())

    /** The slots of [page] under its widgets: no app lands there. */
    fun covered(page: String, columns: Int): Set<Int> = widgets().filter { it.page == page }.flatMap { it.span.cells(columns) }.toSet()

    fun removeWidget(id: String) {
        store.delete(C, "widget", id)
        changed()
    }

    // Settings

    private fun prefsObj(): JSONObject = store.get(C, "prefs")?.private ?: JSONObject()

    fun pref(name: String, default: String): String = prefsObj().optString(name, default)
    fun pref(name: String, default: Int): Int = prefsObj().optInt(name, default)
    fun pref(name: String, default: Boolean): Boolean = prefsObj().optBoolean(name, default)
    fun pref(name: String, default: Double): Double = prefsObj().optDouble(name, default)

    // Pages (docs/ux/pages-view.md): an ordered list of "frequent" and his own pages ("page1",
    // "page2", ...), one of which is home. Any page can come first; Frequent can be left out.

    fun pageOrder(): List<String> {
        val saved = pref("pageOrder", "").split(',').filter { it.isNotEmpty() }
        if (saved.isNotEmpty()) return saved
        // Before the order was saved: his first page, then Frequent unless he turned it off.
        return if (pref("frequentPage", true)) listOf(PAGE, FREQUENT) else listOf(PAGE)
    }

    fun setPageOrder(order: List<String>) = setPref("pageOrder", order.joinToString(","))

    fun ownPageNames(): List<String> = pageOrder().filter { isPage(it) }

    /** A name no page has yet. */
    fun newPageName(): String = generateSequence(1) { it + 1 }.map { page(it) }.first { it !in pageOrder() }

    fun homePage(): String = pref("homePage", PAGE).takeIf { it in pageOrder() } ?: pageOrder().first()

    /** Drops his pages that are empty, so no blank page lingers; home and a last page stay. */
    fun compactPages(cells: Int) {
        val order = pageOrder()
        val withWidgets = widgets().map { it.page }.toSet()
        val drop = order.filter { isPage(it) && it != homePage() && it !in withWidgets && slots(it, cells).all { k -> k == null } }
        val kept = order - drop.toSet()
        if (drop.isNotEmpty() && kept.isNotEmpty()) setPageOrder(kept)
    }

    fun setPref(name: String, value: Any) {
        store.put(C, "prefs", "prefs", prefsObj().put(name, value))
        changed()
    }

    val surface: String get() = pref("surface", "quick")
    /** Spacing (home-spacing.md): the side margin and the smallest cell Auto allows, in dp. */
    // Rows follow from the columns (equalGapRows), so spacing sets only the margin and the cell width.
    enum class Spacing(val key: String, val label: String, val margin: Int, val cellW: Int) {
        SPACIOUS("spacious", "Spacious", 16, 84),
        STANDARD("standard", "Standard", 12, 76),
        COMPACT("compact", "Compact", 8, 64),
    }

    val spacing: Spacing get() = pref("spacing", "").let { k -> Spacing.values().firstOrNull { it.key == k } } ?: Spacing.STANDARD

    /** His columns, 4 to 6; on Auto (0, the default) as many of Spacing's smallest cells as fit the screen's width. */
    val columns: Int get() {
        val set = pref("columns", 0)
        if (set in 4..6) return set
        val dm = android.content.res.Resources.getSystem().displayMetrics
        val s = spacing
        return ((minOf(dm.widthPixels, dm.heightPixels) / dm.density - 2 * s.margin) / s.cellW).toInt().coerceIn(4, 6)
    }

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
