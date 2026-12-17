package app.dlauncher

import org.json.JSONArray
import org.json.JSONObject

/** An app as an export lists it. */
class PhoneApp(
    /** Its place in the layout, "package/activity" (Catalog). */
    val key: String,
    val name: String,
    /** How much it was used on that phone (Usage's score). */
    val score: Double,
    val kind: Kind,
    /** What it does there, by [Roles]: "dialer", "camera". Its counterpart here is found by these. */
    val roles: List<String>,
    /** Its icon, small, as base64 WebP: what it looks like until it is installed. */
    val icon: String,
) {
    val pkg get() = key.substringBefore('/')

    enum class Kind(val key: String) {
        /** Came with the phone: another phone can't install it. */
        SYSTEM("system"),
        PLAY("play"),
        /** Installed from a file or another store. */
        OTHER("other"),
    }

    fun toJson(): JSONObject = JSONObject().put("key", key).put("name", name).put("score", Math.round(score * 100) / 100.0)
        .put("kind", kind.key).put("roles", JSONArray(roles)).put("icon", icon)

    companion object {
        fun from(o: JSONObject): PhoneApp {
            val r = o.getJSONArray("roles")
            return PhoneApp(o.getString("key"), o.getString("name"), o.getDouble("score"),
                Kind.values().first { it.key == o.getString("kind") }, (0 until r.length()).map { r.getString(it) }, o.getString("icon"))
        }
    }
}

/**
 * What an export holds (docs/design.md, "Export and import"): the phone's apps, and its home, which
 * is every item of the layout. In the file the layout's items follow one more item, "phone", with
 * the rest. An export made before that item existed is [home] alone.
 */
class PhoneCopy(
    val name: String,
    val at: Long,
    val columns: Int,
    val rows: Int,
    /** Whether one of our scenes was its wallpaper; which one, and its colours, are in the settings. */
    val scene: Boolean,
    val apps: List<PhoneApp>,
    val home: List<Item>,
) {
    fun items(): List<Item> = listOf(Item(Layout.C, PHONE, PHONE, JSONObject().put("name", name).put("at", at)
        .put("columns", columns).put("rows", rows).put("scene", scene).put("apps", JSONArray(apps.map { it.toJson() })))) + home

    companion object {
        const val PHONE = "phone"
        /** An app to install, one item each: in the layout of the phone that imported. */
        const val WANTED = "wanted"

        /** Null for an export from before the "phone" item. */
        fun from(items: List<Item>): PhoneCopy? {
            val o = items.firstOrNull { it.datatype == PHONE }?.private ?: return null
            val apps = o.getJSONArray("apps")
            return PhoneCopy(o.getString("name"), o.getLong("at"), o.getInt("columns"), o.getInt("rows"), o.getBoolean("scene"),
                (0 until apps.length()).map { PhoneApp.from(apps.getJSONObject(it)) }, items.filter { it.datatype != PHONE })
        }
    }

    /** The apps that phone had and this one ([here], keys by package) doesn't, bar those that came with it. */
    fun wanted(here: Map<String, List<String>>): List<PhoneApp> = apps.filter { it.kind != PhoneApp.Kind.SYSTEM && it.pkg !in here }

    /**
     * A key of that phone's home as this phone has it: itself when the app is here or can be
     * installed (a placeholder until then); the app that does the same job here for one that came
     * with that phone ([roleHere]: its dialer for that phone's dialer); else null, as a slot that
     * could never work is worse than a free one. Work profile apps stay behind: their profile does.
     */
    fun keyHere(key: String, here: Map<String, List<String>>, roleHere: Map<String, String>): String? {
        if (WORK.containsMatchIn(key)) return null
        val shortcut = key.startsWith("sc:")
        val pkg = if (shortcut) key.removePrefix("sc:").substringBefore(':') else key.substringBefore('/')
        here[pkg]?.let { keys -> return if (shortcut || key in keys) key else keys.first() }
        val app = apps.firstOrNull { it.pkg == pkg } ?: return null
        if (app.kind != PhoneApp.Kind.SYSTEM) return key
        return if (shortcut) null else app.roles.firstNotNullOfOrNull { roleHere[it] }
    }

    /**
     * Its home for a phone whose grid is [cols] × [rowsHere]: every app and widget keeps its row
     * and column while both exist; the rest go, in reading order, to new pages at the end, as when
     * the grid is changed in settings. [key] is [keyHere]. App widgets leave their id, which is
     * that phone's, and Photos its pictures; a widget whose app isn't [here] is left out.
     */
    fun homeFor(cols: Int, rowsHere: Int, here: Set<String>, key: (String) -> String?): List<Item> {
        val out = ArrayList<Item>()
        fun slot(container: String, i: Int, k: String) { out += Item(Layout.C, "slot", "$container/$i", JSONObject().put("app", k)) }
        val slots = home.filter { it.datatype == "slot" }.mapNotNull { s ->
            key(s.private!!.getString("app"))?.let { Triple(s.guid.substringBeforeLast('/'), s.guid.substringAfterLast('/').toInt(), it) }
        }.groupBy { it.first }
        val prefs = JSONObject(home.firstOrNull { it.datatype == "prefs" }?.private?.toString() ?: "{}")
        val moved = ArrayList<String>()
        for ((container, list) in slots) {
            if (container == Layout.DOCK || container == Layout.ROW) { list.forEach { slot(container, it.second, it.third) }; continue }
            val grid = arrayOfNulls<String>(columns * rows)
            list.forEach { if (it.second in grid.indices) grid[it.second] = it.third }
            // Frequent keeps its last row empty; a pin with no place here is just a Frequent app again.
            val frequent = container == Layout.FREQUENT
            val (kept, gone) = regrid(grid.toList(), columns, cols, if (frequent) rowsHere - 1 else rowsHere)
            kept.forEachIndexed { i, k -> if (k != null) slot(container, i, k) }
            if (!frequent) moved += gone
        }
        val order = prefs.optString("pageOrder").split(',').filter { it.isNotEmpty() }.ifEmpty { listOf(Layout.PAGE, Layout.FREQUENT) }
        val added = moved.chunked(cols * rowsHere).mapIndexed { n, keys ->
            val name = generateSequence(1) { it + 1 }.map { Layout.page(it) }.filter { it !in order }.elementAt(n)
            keys.forEachIndexed { i, k -> slot(name, i, k) }
            name
        }
        prefs.put("pageOrder", (order + added).joinToString(",")).put("pageCells", cols * rowsHere).put("frequentCells", cols * (rowsHere - 1))
        out += Item(Layout.C, "prefs", "prefs", prefs)
        for (w in home.filter { it.datatype == "widget" }) {
            val p = Placed.from(w.guid, w.private!!) ?: continue
            val state = JSONObject(p.state.toString())
            if (p.kind == AppWidget.KIND) {
                if (state.optString("provider").substringBefore('/') !in here) continue
                state.put("appWidgetId", -1)
            }
            if (p.kind == Photos.KIND) listOf("uris", "deal", "pos").forEach { state.remove(it) }
            out += Item(Layout.C, "widget", w.guid, p.copy(span = WidgetGeometry.refit(p.span, p.full, cols, rowsHere),
                was = p.was?.let { WidgetGeometry.refit(it, false, cols, rowsHere) }, state = state, spill = null).toJson())
        }
        out += home.filter { it.datatype == "app" && !WORK.containsMatchIn(it.guid) || it.datatype == "frequent" }
        return out
    }
}

/** The end of a work profile app's key: "@" and the profile's serial number. */
private val WORK = Regex("@\\d+$")
