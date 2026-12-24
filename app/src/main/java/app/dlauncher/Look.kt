package app.dlauncher

import android.graphics.Bitmap
import kotlin.math.max
import org.json.JSONObject

/**
 * His wallpaper choices for a scene (docs/ux/wallpapers.md, "Customise"), kept in the layout's
 * prefs as `wallpaperLook`, so they sync with the rest of his setup.
 *
 * - `seed` makes gulal's palette; a palette tile or Shuffle picks a new one.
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
        put("format", FORMAT)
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

    /** gulal's `n` colours from the seed: calm (its soft scene: airy, never olive) or radiant. */
    fun palette(n: Int) = Gulal(seed, scheme = "light").scene(n, radiant = radiant, soft = !radiant)

    /** The colour in each of the scene's slots: his (or the scene's own), else the seed's palette's. */
    fun slots(file: Drawing): Map<Int, String> {
        // a slot past the palette's five makes it one longer, so no two of a scene's parts share a colour
        val pal = palette(max(5, file.colours.maxOf { it.slot } + 1))
        return file.colours.associate { it.slot to (colours[it.slot] ?: pal[it.slot].hex) }
    }

    fun choice(file: Drawing, dark: Boolean) = Drawing.Choice(dark, radiant, slots(file), values)

    /**
     * A look saved when some of the scene's parts still shared a colour, such as the sun and moon:
     * each new part takes the colour it had, unless that was the scene's own, when it takes its own.
     */
    private fun split(file: Drawing): Look {
        fun own(slot: Int) = file.colours.first { it.slot == slot }.value
        val parts = SPLIT[scene].orEmpty().mapValues { (to, from) ->
            val was = colours[from] ?: palette(5)[from].hex
            if (was == own(from)) own(to) else was
        }
        return copy(colours = colours + parts)
    }

    companion object {
        /**
         * A scene's look before he changes anything: its designed colours, its options' defaults,
         * and one fixed seed, so it is the same picture everywhere every time.
         */
        fun of(file: Drawing, seed: String = Drawing.SEED) = Look(file.id, seed, colours = file.colours.associate { it.slot to it.value },
            values = file.options.associate { it.id to it.value })

        /** Looks saved without a format are from before parts got colours of their own (SPLIT). */
        private const val FORMAT = 2
        /** By scene, the slots that got a colour of their own and the slot each shared until then. */
        private val SPLIT = mapOf("ranges" to mapOf(2 to 0, 3 to 1), "sea" to mapOf(2 to 0, 3 to 1), "dunes" to mapOf(0 to 1, 3 to 2),
            "hills" to mapOf(2 to 1), "forest" to mapOf(2 to 1), "meadow" to mapOf(2 to 1))

        /** The saved look, its colours as the scene has them now; `file` finds the scene. */
        fun parse(s: String, file: (String) -> Drawing?): Look? {
            val look = parse(s) ?: return null
            if (JSONObject(s).has("format") || look.scene !in SPLIT) return look
            return file(look.scene)?.let { look.split(it) } ?: look
        }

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

/** Drawing a scene for a look: up to three screens wide, dimmed and blurred as he chose. */
object Painter {
    /** How many screens wide a scene is drawn, unless the screen is wider than a page of it. */
    const val SCREENS = 3

    fun paint(file: Drawing, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky, bodies: Sky = sky, fin: Finish = Finish.NONE): Bitmap =
        finish(file.paint(w, h, look.choice(file, dark), sky, bodies), file, look, dark, fin)

    /** What each colour slot becomes in the picture, lightest first (Drawing.tones). */
    fun tones(file: Drawing, look: Look, dark: Boolean, sky: Sky): Map<Int, List<Int>> {
        val k = look.level(dark).toFloat()
        return file.tones(look.choice(file, dark), sky).mapValues { (_, t) -> t.toIntArray().also { Scenes.expose(it, k) }.toList() }
    }

    /**
     * The picture in parts, for moving the sun and moon over it: `back` opaque, `front` see-through,
     * and each body as a square sprite centred on it. Not for a blurred look, since blur would join
     * the parts.
     */
    class Layered(val back: Bitmap, val front: Bitmap, val sprites: List<Sprite>)
    class Sprite(val body: Drawing.Body, val bmp: Bitmap)

    fun paintParts(file: Drawing, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky, fin: Finish = Finish.NONE): Layered {
        val c = look.choice(file, dark)
        fun part(b: Bitmap) = finish(b, file, look, dark, fin.copy(blur = 0.0))
        return Layered(part(file.paint(w, h, c, sky, layer = "back")), part(file.paint(w, h, c, sky, layer = "front")),
            file.bodies.map { Sprite(it, part(file.sprite(it, h, c, sky))) })
    }

    /** Grain, brightness, dim, then blur (in u, up to 3). */
    private fun finish(b: Bitmap, file: Drawing, look: Look, dark: Boolean, fin: Finish): Bitmap {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        Drawing.grain(px, file.grain)
        Scenes.expose(px, look.level(dark).toFloat())
        Scenes.dim(px, fin.dim.toFloat())
        Scenes.blur(px, w, h, (fin.blur * 3 * h / 100).toInt())
        b.setPixels(px, 0, w, 0, 0, w, h)
        return b
    }
}

/** The scenes shipped in assets/scenes, by id, in the order he sees them; each file is read once, when first asked for. */
object SceneLibrary {
    val NAMES = linkedMapOf("ranges" to "Ranges", "hills" to "Hills", "forest" to "Forest", "meadow" to "Meadow", "dunes" to "Dunes", "sea" to "Sea",
        "lake" to "Lake", "peak" to "Peak", "clouds" to "Clouds", "islands" to "Islands", "buttes" to "Buttes", "palms" to "Backwaters",
        "aurora" to "Aurora", "birches" to "Birches", "aura" to "Aura", "contours" to "Contours", "shapes" to "Shapes")
    private val files = java.util.concurrent.ConcurrentHashMap<String, Drawing>()

    fun get(c: android.content.Context, id: String): Drawing? = if (id !in NAMES) null
        else files.getOrPut(id) { Drawing(c.assets.open("scenes/$id.json").bufferedReader().use { it.readText() }) }

    /** The scene if it has been read already, for the main thread. */
    fun ready(id: String): Drawing? = files[id]
}
