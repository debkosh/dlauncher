package app.dlauncher

import android.app.Activity
import android.content.Context
import android.view.View
import org.json.JSONObject

/**
 * One of dlauncher's own widgets (docs/ux/widgets.md): plain Views drawn by us. Android app
 * widgets later come in behind the same interface, so every gesture has one model.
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
}

/** A placed widget, as the layout model keeps it. [was] is the size Shrink returns to. */
data class Placed(
    val id: String,
    val kind: String,
    val page: String,
    val span: Span,
    val full: Boolean = false,
    val was: Span? = null,
    val state: JSONObject = JSONObject(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("kind", kind); put("page", page)
        put("col", span.col); put("row", span.row); put("w", span.w); put("h", span.h)
        if (full) put("full", true)
        was?.let { put("was", "${it.col},${it.row},${it.w},${it.h}") }
        put("state", state)
    }

    companion object {
        fun from(id: String, o: JSONObject): Placed? {
            val kind = o.optString("kind").ifEmpty { return null }
            val was = o.optString("was").split(',').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 }?.let { Span(it[0], it[1], it[2], it[3]) }
            return Placed(id, kind, o.optString("page", Layout.PAGE),
                Span(o.optInt("col"), o.optInt("row"), o.optInt("w", 1), o.optInt("h", 1)),
                o.optBoolean("full"), was, o.optJSONObject("state") ?: JSONObject())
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
        else -> null
    }
}
