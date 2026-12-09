package app.dlauncher

import org.json.JSONObject

/**
 * His wallpaper choices for a scene (docs/ux/wallpapers.md, "Customise"), kept in the layout's
 * prefs as `wallpaperLook`, so they sync with the rest of his setup.
 *
 * - `seed` makes the shapes and the palette; Shuffle picks a new one.
 * - `picks`: up to two colours he chose, "#rrggbb" or a hue in degrees; gulal's scene(5)
 *   makes the rest in harmony. None: the seed's own fluent palette. (Not the phone's accent:
 *   Android takes its accent from the wallpaper, so following it would chase our own tail.)
 * - `scheme`: "auto" follows the phone's dark theme, "light", "dark", or "daynight", dark
 *   while the sun is down.
 * - `hour`: null follows the time of day; otherwise the sun and moon hold at that hour.
 * - `values`: the scene's own options.
 * - `start`: where home sits across the picture, 0 (left) to 1 (right); `zoom`, 1 to 2.
 * - `dim` 0 to 0.6 and `blur` 0 to 1, for the icons' sake.
 */
data class Look(
    val scene: String,
    val seed: String,
    val picks: List<String> = emptyList(),
    val scheme: String = "auto",
    val hour: Double? = null,
    val values: Map<String, Double> = emptyMap(),
    val start: Double = 0.5,
    val zoom: Double = 1.0,
    val dim: Double = 0.0,
    val blur: Double = 0.0,
) {
    fun toJson(): String = JSONObject().apply {
        put("scene", scene); put("seed", seed); put("scheme", scheme)
        if (picks.isNotEmpty()) put("picks", org.json.JSONArray(picks))
        hour?.let { put("hour", it) }
        put("values", JSONObject().apply { values.forEach { (k, v) -> put(k, v) } })
        put("start", start); put("zoom", zoom); put("dim", dim); put("blur", blur)
    }.toString()

    /** Light or dark, from the scheme, the phone's theme and the sun. */
    fun dark(phoneDark: Boolean, sky: Sky) = when (scheme) {
        "light" -> false
        "dark" -> true
        "daynight" -> !sky.day
        else -> phoneDark
    }

    /** The sun and moon's clock: now, or now's date at the hour he fixed. */
    fun sky(now: Long, zone: java.util.TimeZone): Sky {
        val h = hour ?: return Sky(now, zone)
        val cal = java.util.Calendar.getInstance(zone).apply {
            timeInMillis = now
            set(java.util.Calendar.HOUR_OF_DAY, h.toInt()); set(java.util.Calendar.MINUTE, ((h % 1) * 60).toInt())
        }
        return Sky(cal.timeInMillis, zone)
    }

    /** gulal's environment and the scene's five colours: from his picks, else the seed's fluent palette. */
    fun palette(dark: Boolean): Pair<Gulal, List<Gulal.Colour>> {
        val g = Gulal(seed, scheme = if (dark) "dark" else "light")
        if (picks.isEmpty()) return g to g.fluent(5, arc = 110.0)
        return g to g.scene(5, picks.map { if (it.startsWith("#")) it else it.toDouble() })
    }

    companion object {
        fun parse(s: String): Look? = try {
            val o = JSONObject(s)
            val v = o.optJSONObject("values")
            Look(
                o.getString("scene"), o.getString("seed"),
                o.optJSONArray("picks")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(),
                o.optString("scheme", "auto"),
                if (o.has("hour")) o.getDouble("hour") else null,
                v?.keys()?.asSequence()?.associateWith { v.getDouble(it) }.orEmpty(),
                o.optDouble("start", 0.5), o.optDouble("zoom", 1.0), o.optDouble("dim", 0.0), o.optDouble("blur", 0.0),
            )
        } catch (_: Exception) {
            null
        }
    }
}

/** Drawing a scene for a look: the picture three screens wide, dimmed and blurred as he chose. */
object Painter {
    /** How many screens wide every scene is drawn. */
    const val SCREENS = 3

    fun paint(file: SceneFile, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky): IntArray {
        val (g, pal) = look.palette(dark)
        val seed = Gulal.hash(look.seed)
        val px = IntArray(w * h)
        Scenes.render(file.build(w, h, g, pal, sky, seed, look.values), px, w, h, seed, file.root["grain"]?.toFloat() ?: 1.6f)
        finish(px, w, h, look)
        return px
    }

    /** Dim, then blur (in u, up to 3), for scenes and photos alike. */
    fun finish(px: IntArray, w: Int, h: Int, look: Look) {
        Scenes.dim(px, look.dim.toFloat())
        Scenes.blur(px, w, h, (look.blur * 3 * h / 100).toInt())
    }
}
