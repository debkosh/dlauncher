package app.dlauncher

import org.json.JSONObject

/**
 * His wallpaper choices for a scene (docs/ux/wallpapers.md, "Customise"), kept in the layout's
 * prefs as `wallpaperLook`, so they sync with the rest of his setup.
 *
 * - `seed` makes the shapes and gulal's palette; a palette tile or Shuffle picks a new one.
 * - `radiant`: gulal's radiant palette, vivid and round the whole wheel, instead of the calm (soft) one.
 * - `colours`: "#rrggbb" by slot, his own or the scene's designed ones, over gulal's palette.
 *   (Not the phone's accent: Android takes its accent from the wallpaper, so following it would
 *   chase our own tail.)
 * - `scheme`: "auto" follows the phone's dark theme, "light", "dark", or "daynight", dark
 *   while the sun is down.
 * - `hour`: null follows the time; otherwise the sun and moon hold at that hour, on `day` of the
 *   year (1 to 365; null is today), which sets the moon's phase and the season.
 * - `values`: the scene's own options.
 * - `start`: where home sits across the picture, 0 (left) to 1 (right); `zoom`, 1 to 2.
 * - `lightLevel` and `darkLevel`: how bright the picture is in light and in dark, 0.6 to 1.2 of
 *   its designed lightness, so a scene too bright by day can be turned down without darkening its night.
 */
data class Look(
    val scene: String,
    val seed: String,
    val radiant: Boolean = false,
    val colours: Map<Int, String> = emptyMap(),
    val scheme: String = "auto",
    val hour: Double? = null,
    val day: Int? = null,
    val values: Map<String, Double> = emptyMap(),
    val start: Double = 0.5,
    val zoom: Double = 1.0,
    val lightLevel: Double = 1.0,
    val darkLevel: Double = 1.0,
) {
    fun level(dark: Boolean) = if (dark) darkLevel else lightLevel

    fun toJson(): String = JSONObject().apply {
        put("scene", scene); put("seed", seed); put("scheme", scheme)
        if (radiant) put("radiant", true)
        put("colours", JSONObject().apply { colours.forEach { (k, v) -> put(k.toString(), v) } })
        hour?.let { put("hour", it) }
        day?.let { put("day", it) }
        put("values", JSONObject().apply { values.forEach { (k, v) -> put(k, v) } })
        put("start", start); put("zoom", zoom)
        put("lightLevel", lightLevel); put("darkLevel", darkLevel)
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
     * gulal's environment and the scene's five colours: the seed's own palette, calm (gulal's
     * soft scene: airy, never olive) or radiant, with his colours (or the scene's) in their slots,
     * exactly as chosen and shaded the same way.
     */
    fun palette(dark: Boolean): Pair<Gulal, List<Gulal.Colour>> {
        val g = Gulal(seed, scheme = if (dark) "dark" else "light")
        val base = g.scene(5, radiant = radiant, soft = !radiant)
        return g to base.mapIndexed { i, c -> colours[i]?.let { g.scene(1, listOf(it), radiant = radiant, soft = !radiant)[0] } ?: c }
    }

    companion object {
        /**
         * A scene's look before he changes anything: its designed colours, its options' defaults,
         * and one fixed seed, so it is the same picture everywhere every time.
         */
        fun of(file: SceneFile, seed: String = "dlauncher") = Look(file.id, seed, colours = file.colours.associate { it.slot to it.value },
            values = file.options.associate { it.id to it.value })

        fun parse(s: String): Look? = try {
            val o = JSONObject(s)
            val v = o.optJSONObject("values")
            Look(
                o.getString("scene"), o.getString("seed"),
                o.optBoolean("radiant", false),
                o.optJSONObject("colours")?.let { c -> c.keys().asSequence().associate { it.toInt() to c.getString(it) } }.orEmpty(),
                o.optString("scheme", "auto"),
                if (o.has("hour")) o.getDouble("hour") else null,
                if (o.has("day")) o.getInt("day") else null,
                v?.keys()?.asSequence()?.associateWith { v.getDouble(it) }.orEmpty(),
                o.optDouble("start", 0.5), o.optDouble("zoom", 1.0),
                o.optDouble("lightLevel", 1.0), o.optDouble("darkLevel", 1.0),
            )
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Dim (0 to 0.6) and blur (0 to 1), for the icons' sake: the launcher's, one for every wallpaper
 * (settings, Home screen, Wallpaper), so not part of a scene's look.
 */
data class Finish(val dim: Double = 0.0, val blur: Double = 0.0) {
    companion object {
        val NONE = Finish()
        fun of(l: Launcher) = Finish(l.layout.pref(HomeActivity.WALLPAPER_DIM, 0.0), l.layout.pref(HomeActivity.WALLPAPER_BLUR, 0.0))
    }
}

/** Drawing a scene for a look: the picture three screens wide, dimmed and blurred as he chose. */
object Painter {
    /** How many screens wide every scene is drawn. */
    const val SCREENS = 3

    fun paint(file: SceneFile, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky, bodies: Sky = sky, fin: Finish = Finish.NONE): IntArray {
        val (g, pal) = look.palette(dark)
        val seed = Gulal.hash(look.seed)
        val px = IntArray(w * h)
        Scenes.render(file.build(w, h, g, pal, sky, seed, look.values, bodies), px, w, h, seed, file.root["grain"]?.toFloat() ?: 1.6f)
        Scenes.expose(px, look.level(dark).toFloat())
        finish(px, w, h, fin)
        return px
    }

    /** What each colour slot becomes in the picture, lightest first (SceneFile.tones), from a small draft. */
    fun tones(file: SceneFile, look: Look, dark: Boolean, sky: Sky): Map<Int, List<Int>> {
        val (g, pal) = look.palette(dark)
        val k = look.level(dark).toFloat()
        return file.tones(270, 195, g, pal, sky, Gulal.hash(look.seed), look.values)
            .mapValues { (_, t) -> t.toIntArray().also { Scenes.expose(it, k) }.toList() }
    }

    /**
     * The picture in parts, for moving the sun and moon over it (SceneFile.Parts): `back` opaque,
     * `front` with its transparency, and each body as a square sprite `size` wide, centred on it.
     * Not for a blurred look, since blur would join the parts.
     */
    class Layered(val back: IntArray, val front: IntArray, val sprites: List<Sprite>)
    class Sprite(val body: SceneFile.Body, val px: IntArray, val size: Int)

    fun paintParts(file: SceneFile, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky, fin: Finish = Finish.NONE): Layered {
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
            Scenes.expose(px, look.level(dark).toFloat())
            Scenes.dim(px, fin.dim.toFloat())
            Sprite(b, px, size)
        }
        for (px in listOf(back, front)) {
            Scenes.expose(px, look.level(dark).toFloat())
            Scenes.dim(px, fin.dim.toFloat())
        }
        return Layered(back, front, sprites)
    }

    /** Dim, then blur (in u, up to 3), for scenes and photos alike. */
    fun finish(px: IntArray, w: Int, h: Int, fin: Finish) {
        Scenes.dim(px, fin.dim.toFloat())
        Scenes.blur(px, w, h, (fin.blur * 3 * h / 100).toInt())
    }
}
