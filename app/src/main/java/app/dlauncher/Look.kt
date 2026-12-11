package app.dlauncher

import org.json.JSONObject

/**
 * His wallpaper choices for a scene (docs/ux/wallpapers.md, "Customise"), kept in the layout's
 * prefs as `wallpaperLook`, so they sync with the rest of his setup.
 *
 * - `seed` makes the shapes and the palette; Shuffle picks a new one.
 * - `picks`: up to two colours he kept, "#rrggbb" or a hue in degrees, each in its chip's slot
 *   (`slots`); gulal's scene(5) makes the rest in harmony. None: the seed's own fluent palette,
 *   leaned towards `hue` when he moved the Hue slider. (Not the phone's accent:
 *   Android takes its accent from the wallpaper, so following it would chase our own tail.)
 * - `radiant`: gulal's radiant palette, vivid and round the whole wheel, instead of the calm one.
 * - `scheme`: "auto" follows the phone's dark theme, "light", "dark", or "daynight", dark
 *   while the sun is down.
 * - `hour`: null follows the time; otherwise the sun and moon hold at that hour, on `day` of the
 *   year (1 to 365; null is today), which sets the moon's phase and the season.
 * - `values`: the scene's own options.
 * - `start`: where home sits across the picture, 0 (left) to 1 (right); `zoom`, 1 to 2.
 * - `dim` 0 to 0.6 and `blur` 0 to 1, for the icons' sake.
 */
data class Look(
    val scene: String,
    val seed: String,
    val picks: List<String> = emptyList(),
    val slots: List<Int> = picks.indices.toList(),
    val hue: Double? = null,
    val radiant: Boolean = false,
    val scheme: String = "auto",
    val hour: Double? = null,
    val day: Int? = null,
    val values: Map<String, Double> = emptyMap(),
    val start: Double = 0.5,
    val zoom: Double = 1.0,
    val dim: Double = 0.0,
    val blur: Double = 0.0,
) {
    fun toJson(): String = JSONObject().apply {
        put("scene", scene); put("seed", seed); put("scheme", scheme)
        if (picks.isNotEmpty()) { put("picks", org.json.JSONArray(picks)); put("slots", org.json.JSONArray(slots)) }
        hue?.let { put("hue", it) }
        if (radiant) put("radiant", true)
        hour?.let { put("hour", it) }
        day?.let { put("day", it) }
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

    /** The sun and moon's clock: now, or the day and hour he fixed (this year). */
    fun sky(now: Long, zone: java.util.TimeZone): Sky {
        val h = hour ?: return Sky(now, zone)
        val cal = java.util.Calendar.getInstance(zone).apply {
            timeInMillis = now
            day?.let { set(java.util.Calendar.DAY_OF_YEAR, it) }
            set(java.util.Calendar.HOUR_OF_DAY, h.toInt()); set(java.util.Calendar.MINUTE, ((h % 1) * 60).toInt())
        }
        return Sky(cal.timeInMillis, zone)
    }

    /**
     * gulal's environment and the scene's five colours: his kept colours in their slots and
     * gulal's harmony in the others, else the seed's own palette: calm (fluent, a narrow arc) or
     * radiant.
     */
    fun palette(dark: Boolean): Pair<Gulal, List<Gulal.Colour>> {
        if (picks.isEmpty()) {
            val g = Gulal(seed, scheme = if (dark) "dark" else "light", accent = hue?.let { Gulal.hexOf(Gulal.oklch(0.6, 0.12, it)) })
            return g to if (radiant) g.scene(5, radiant = true) else g.fluent(5, arc = 110.0)
        }
        val g = Gulal(seed, scheme = if (dark) "dark" else "light")
        // a new seed gives the kept colours new companions
        val made = g.scene(5, picks.map { if (it.startsWith("#")) it else it.toDouble() }, shuffle = true, radiant = radiant)
        val out = arrayOfNulls<Gulal.Colour>(5)
        picks.indices.forEach { out[slots[it]] = made[it] }
        val rest = made.drop(picks.size).iterator()
        for (i in out.indices) if (out[i] == null) out[i] = rest.next()
        return g to out.map { it!! }
    }

    /** Keeps the colour in chip `i`, or lets it go if kept; a third keep lets go of the oldest. */
    fun keep(i: Int, hex: String): Look {
        val k = slots.indexOf(i)
        if (k >= 0) return copy(picks = picks.filterIndexed { j, _ -> j != k }, slots = slots.filterIndexed { j, _ -> j != k })
        return copy(picks = (picks + hex).takeLast(2), slots = (slots + i).takeLast(2))
    }

    companion object {
        fun parse(s: String): Look? = try {
            val o = JSONObject(s)
            val v = o.optJSONObject("values")
            Look(
                o.getString("scene"), o.getString("seed"),
                o.optJSONArray("picks")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(),
                o.optJSONArray("slots")?.let { a -> List(a.length()) { a.getInt(it) } } ?: o.optJSONArray("picks")?.let { List(it.length()) { i -> i } }.orEmpty(),
                if (o.has("hue")) o.getDouble("hue") else null,
                o.optBoolean("radiant", false),
                o.optString("scheme", "auto"),
                if (o.has("hour")) o.getDouble("hour") else null,
                if (o.has("day")) o.getInt("day") else null,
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

    fun paint(file: SceneFile, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky, bodies: Sky = sky): IntArray {
        val (g, pal) = look.palette(dark)
        val seed = Gulal.hash(look.seed)
        val px = IntArray(w * h)
        Scenes.render(file.build(w, h, g, pal, sky, seed, look.values, bodies), px, w, h, seed, file.root["grain"]?.toFloat() ?: 1.6f)
        finish(px, w, h, look)
        return px
    }

    /**
     * The picture in parts, for moving the sun and moon over it (SceneFile.Parts): `back` opaque,
     * `front` with its transparency, and each body as a square sprite `size` wide, centred on it.
     * Not for a blurred look, since blur would join the parts.
     */
    class Layered(val back: IntArray, val front: IntArray, val sprites: List<Sprite>)
    class Sprite(val body: SceneFile.Body, val px: IntArray, val size: Int)

    fun paintParts(file: SceneFile, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky): Layered {
        val (g, pal) = look.palette(dark)
        val seed = Gulal.hash(look.seed)
        val grain = file.root["grain"]?.toFloat() ?: 1.6f
        val parts = file.parts(w, h, g, pal, sky, seed, look.values)
        val back = IntArray(w * h)
        Scenes.render(parts.back, back, w, h, seed, grain)
        val front = IntArray(w * h)
        Scenes.renderOver(parts.front, front, w, h, seed, grain)
        val sprites = parts.bodies.map { b ->
            val size = (2 * b.reach).toInt() + 2
            val px = IntArray(size * size)
            Scenes.renderOver(b.layers(size / 2f, size / 2f), px, size, size, seed, grain)
            Scenes.dim(px, look.dim.toFloat())
            Sprite(b, px, size)
        }
        Scenes.dim(back, look.dim.toFloat())
        Scenes.dim(front, look.dim.toFloat())
        return Layered(back, front, sprites)
    }

    /** Dim, then blur (in u, up to 3), for scenes and photos alike. */
    fun finish(px: IntArray, w: Int, h: Int, look: Look) {
        Scenes.dim(px, look.dim.toFloat())
        Scenes.blur(px, w, h, (look.blur * 3 * h / 100).toInt())
    }
}
