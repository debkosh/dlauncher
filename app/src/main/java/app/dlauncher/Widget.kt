package app.dlauncher

import android.app.Activity
import android.content.Context
import android.view.View
import org.json.JSONObject

/**
 * A widget on a page (docs/ux/widgets.md). dlauncher's own are plain Views drawn by us; an
 * Android app widget ([AppWidget]) sits behind the same interface, so every gesture has one model.
 */
interface Widget {
    val kind: String
    val minSize: Size
    val defaultSize: Size
    /** The sizes offered in the picker, as chips. */
    val sizes: List<Size>
    /** Its view; made once per placed widget and kept. */
    fun view(context: Context): View
    /** Its page came into view: home came to the front on it, or he swiped to it. */
    fun onShown() {}
    /** Its page left the view, so a change now is never watched (Photos moves on here). */
    fun onHidden() {}
    /** Its own choice: the clock's cities, or Photos' pictures. */
    fun settings(activity: Activity)
    /** The bar's settings button, or null for none ("Cities", "Photos", an app widget's "Settings"). */
    val settingsLabel: String?
    /** Whether Fill page is offered; an app widget may stop short of the page. */
    val canFill: Boolean get() = true
    /** Which ways its handles resize it. */
    val resizeW: Boolean get() = true
    val resizeH: Boolean get() = true
    /** Its drawn size changed, in dp (app widgets pass it on to their provider). */
    fun sized(widthDp: Int, heightDp: Int) {}
    /** Its record or its provider may have changed: show what is true now. */
    fun changed() {}
}

/**
 * What Fill page moved off a widget's page: the new page after it, the apps by slot, and the
 * other widgets. Shrink brings back those still untouched.
 */
data class Spill(val page: String, val apps: List<Pair<Int, String>>, val widgets: List<String>) {
    fun toJson(): JSONObject = JSONObject().put("page", page)
        .put("apps", org.json.JSONArray(apps.map { JSONObject().put("i", it.first).put("k", it.second) }))
        .put("widgets", org.json.JSONArray(widgets))

    companion object {
        fun from(o: JSONObject?): Spill? {
            o ?: return null
            val a = o.optJSONArray("apps"); val w = o.optJSONArray("widgets")
            return Spill(o.optString("page").ifEmpty { return null },
                (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it).let { j -> j.optInt("i") to j.optString("k") } },
                (0 until (w?.length() ?: 0)).map { w!!.getString(it) })
        }
    }
}

/** A placed widget, as the layout model keeps it. [was] is the size Shrink returns to, [spill] what it brings back. */
data class Placed(
    val id: String,
    val kind: String,
    val page: String,
    val span: Span,
    val full: Boolean = false,
    val was: Span? = null,
    val state: JSONObject = JSONObject(),
    val spill: Spill? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("kind", kind); put("page", page)
        put("col", span.col); put("row", span.row); put("w", span.w); put("h", span.h)
        if (full) put("full", true)
        was?.let { put("was", "${it.col},${it.row},${it.w},${it.h}") }
        put("state", state)
        spill?.let { put("spill", it.toJson()) }
    }

    companion object {
        fun from(id: String, o: JSONObject): Placed? {
            val kind = o.optString("kind").ifEmpty { return null }
            val was = o.optString("was").split(',').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 }?.let { Span(it[0], it[1], it[2], it[3]) }
            return Placed(id, kind, o.optString("page", Layout.PAGE),
                Span(o.optInt("col"), o.optInt("row"), o.optInt("w", 1), o.optInt("h", 1)),
                o.optBoolean("full"), was, o.optJSONObject("state") ?: JSONObject(), Spill.from(o.optJSONObject("spill")))
        }

        fun newId(): String = "w" + java.lang.Long.toString(System.currentTimeMillis(), 36) + Integer.toString((Math.random() * 1296).toInt(), 36)
    }
}

/** The widgets there are, by kind; the picker lists them in this order. */
object Widgets {
    val kinds = listOf(WorldClock.KIND, Photos.KIND)

    /** A live widget for a placed one. */
    fun make(p: Placed, layout: Layout): Widget? = when (p.kind) {
        WorldClock.KIND -> WorldClock(p.id, layout)
        Photos.KIND -> Photos(p.id, layout)
        AppWidget.KIND -> AppWidget(p.id, layout, Launcher.instance)
        else -> null
    }
}
