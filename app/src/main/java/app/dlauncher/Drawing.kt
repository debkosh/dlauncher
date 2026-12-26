package app.dlauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A wallpaper scene as sature describes it (github.com/debkosh/sature, DRAWING.md): plain steps
 * with finished lengths, in hundredths of the picture's height, and colours as rules, which gulal
 * works out here. This is the painter, on Android's Canvas.
 */
class Drawing(text: String) {
    class Colour(val slot: Int, val label: String, val value: String)
    class Option(val id: String, val label: String, val value: Double, val values: List<Double>, val labels: List<String>)

    internal class Step(o: JSONObject) {
        val kind: String = o.getString("do")
        val layer: String = o.getString("layer")
        val on = o.optString("when").split(" ").filter { it.isNotEmpty() }
        val with = o.optJSONObject("with")?.let { w -> w.keys().asSequence().associateWith { w.getDouble(it) } }.orEmpty()
        val name = o.optString("name")
        val colors = o.optJSONArray("colors").strings()
        // a number left out is 0
        private val n = HashMap<String, Float>().also { m -> for (k in o.keys()) (o.get(k) as? Number)?.let { m[k] = it.toFloat() } }
        operator fun get(k: String) = n[k] ?: 0f
        val points = o.optJSONArray("points").pairs()
        val circles = o.optJSONArray("circles").rows()
        val shapes = o.optJSONArray("shapes").let { a -> List(a?.length() ?: 0) { a!!.getJSONArray(it).pairs() } }
        val strips = o.optJSONArray("strips").rows()
        val lines = o.optJSONArray("lines").rows()
        val stops = o.optJSONArray("stops").rows()
        val shares = o.optJSONArray("shares").strings().map { java.util.Base64.getDecoder().decode(it) }
    }

    private val root = JSONObject(text).also { check(it.getInt("format") == 1) { "a drawing of format ${it.getInt("format")}" } }
    val id: String = root.getString("scene")
    val name: String = root.getString("name")
    /** The picture's width in u: three pages. */
    val wide = root.getDouble("wide")
    val grain = root.optDouble("grain", 0.0).toFloat()
    val colours = root.getJSONArray("colours").objects { Colour(it.getString("slot").drop(1).toInt(), it.getString("label"), it.getString("value")) }
    val options = root.optJSONArray("options").objects { o ->
        val v = o.getJSONArray("values")
        Option(o.getString("id"), o.getString("label"), o.getDouble("value"), List(v.length()) { v.getDouble(it) }, o.optJSONArray("labels").strings())
    }
    private val steps = root.getJSONArray("steps").objects { Step(it) }

    /** The sun or moon: its way across the picture, in u from the picture's middle and top. */
    inner class Body internal constructor(private val s: Step) {
        val moon = s.kind == "moon"
        val r = s["r"]
        /** How far its glow reaches from its centre. */
        val reach get() = r * 9
        /** Where it is at `at` of its way, 0 rising to 1 setting. */
        fun at(at: Double) = (s["from"] + (s["to"] - s["from"]) * at.toFloat() - wide.toFloat() / 2) to height(at)
        internal fun height(at: Double) = s["low"] - (s["low"] - s["high"]) * sin(PI * at).toFloat()
        /** Where it is on its way in `sky`, or null while it isn't up: the sun by day, the moon by night. */
        fun on(sky: Sky): Double? = if (moon) sky.moon else sky.sun
        internal fun of(o: Step) = o === s
    }

    val bodies = steps.filter { it.kind == "sun" || it.kind == "moon" }.map { Body(it) }

    /**
     * Water: from `top` down, what is above it upside down, in strips `band` high: each `[y, the
     * height it shows, sideways shift]`, in u.
     */
    class Water(val top: Float, val band: Float, val strips: List<FloatArray>)
    val water = steps.firstOrNull { it.kind == "mirror" }?.let { Water(it["y"], it["band"], it.strips) }

    /** What to draw a scene with: `colours` are "#rrggbb" by slot, the scene's own where left out. */
    class Choice(val dark: Boolean, val strong: Boolean = false, val colours: Map<Int, String> = emptyMap(), val values: Map<String, Double> = emptyMap())

    /** The option's chosen value, or the nearest to it that the scene has. */
    private fun value(id: String, c: Choice) = options.first { it.id == id }.let { o -> (c.values[id] ?: o.value).let { v -> o.values.minBy { abs(it - v) } } }

    private fun holds(s: Step, c: Choice, sky: Sky) = s.with.all { (k, v) -> value(k, c) == v } && s.on.all {
        when (it) {
            "day" -> sky.day
            "night" -> !sky.day
            "light" -> !c.dark
            "dark" -> c.dark
            else -> value(it, c) > 0
        }
    }

    /** Works out colour rules, remembering the colours that steps name. */
    private inner class Inks(val c: Choice) {
        val g = Gulal(SEED, scheme = if (c.dark) "dark" else "light")
        val picked = colours.mapNotNull { s -> c.colours[s.slot]?.takeIf { !it.equals(s.value, true) }?.let { s.slot to it } }.toMap()
        val slots = colours.associate { s -> s.slot to g.scene(1, listOf(picked[s.slot] ?: s.value), radiant = c.strong, soft = !c.strong)[0] }
        val named = hashMapOf("page" to g.pageRgb)
        /** Every tone each slot was painted in. */
        val tones = HashMap<Int, MutableList<Int>>()

        fun of(rule: String): Int {
            if (rule.startsWith("mix(")) {
                val (a, b, t) = split(rule.substring(4, rule.length - 1))
                return Gulal.mix(of(a), of(b), t.toDouble())
            }
            named[rule]?.let { return it }
            val m = RULE.matchEntire(rule) ?: error("scene $id: not a colour: $rule")
            val (what, away, n, from) = m.destructured
            val ink = if (what[0] == '#') Gulal.lch(Gulal.parse(what)).let { g.Colour(it[2], it[1], null) } else slots.getValue(what[1].digitToInt())
            val steps = (n.toDoubleOrNull() ?: 0.0).let { if (away.isNotEmpty() && !c.dark) -it else it }
            return ink.shade(abs(steps), if (from.isEmpty()) g.pageRgb else of(from), up = steps > 0)
                .also { if (what[0] == 'c') tones.getOrPut(what[1].digitToInt()) { ArrayList() } += it }
        }

        /** The last wash: top, foot and where the foot starts. */
        private var wash = Triple(g.pageRgb, g.pageRgb, 1f)

        /**
         * A step's finished colours. `bodies` is when the sun and moon are placed for: a picked one
         * must show on the sky behind it, and one that isn't up is no tone of the picture's.
         */
        fun step(s: Step, bodies: Sky): List<Int> {
            val sky = s.kind == "wash"
            val body = this@Drawing.bodies.firstOrNull { it.of(s) }
            val before = tones.mapValues { it.value.size }
            // a wash's second colour may step from its first, so each is named as it is worked out
            val inks = s.colors.mapIndexed { i, rule ->
                of(rule).also { if (s.name.isNotEmpty() && i <= (if (sky) 1 else 0)) named[if (sky && i == 0) s.name + ".top" else s.name] = it }
            }.toMutableList()
            if (sky) wash = Triple(inks[0], inks[1], s["to"])
            val hex = s.colors.firstOrNull()?.takeIf { it[0] == 'c' }?.let { picked[it[1].digitToInt()] }
            if (body != null) {
                val at = body.on(bodies)
                if (at == null) for ((k, l) in tones) while (l.size > (before[k] ?: 0)) l.removeAt(l.size - 1)
                else if (hex != null) {
                    inks[0] = shows(Gulal.parse(hex), Gulal.mix(wash.first, wash.second, ease(min(1f, body.height(at) / wash.third))))
                    tones[s.colors[0][1].digitToInt()] = mutableListOf(inks[0])
                }
            }
            // so near white, a picked first colour would hardly show
            if (s.kind == "patch" && !c.dark && hex != null) {
                inks[0] = Scenes.Ok.of(inks[0]).let { rgbOf(Scenes.Ok(it.L, it.a * 2, it.b * 2)) }
                tones[s.colors[0][1].digitToInt()] = mutableListOf(inks[0])
            }
            return inks
        }

        /** The picked hue and chroma, as light as still shows on the sky behind. */
        private fun shows(picked: Int, sky: Int): Int {
            val behind = Scenes.Ok.of(sky)
            val to = Scenes.Ok.of(picked)
            var l = 0.82
            while (true) {
                val out = rgbOf(Scenes.Ok(l, to.a, to.b))
                val far = Scenes.Ok.of(out).let { sqrt((it.L - behind.L).pow(2) + (it.a - behind.a).pow(2) + (it.b - behind.b).pow(2)) }
                if (far >= 0.13 || l <= 0.5) return out
                l -= 0.01
            }
        }

        private fun split(s: String): List<String> {
            val parts = ArrayList<String>()
            var deep = 0
            var start = 0
            s.forEachIndexed { i, ch ->
                when (ch) {
                    '(' -> deep++
                    ')' -> deep--
                    ',' -> if (deep == 0) { parts += s.substring(start, i).trim(); start = i + 1 }
                }
            }
            return parts + s.substring(start).trim()
        }
    }

    /**
     * The tones each colour slot is painted in, lightest first (up to three: lightest, middle,
     * darkest), so a colour chip can show what the colour becomes in the picture.
     */
    fun tones(choice: Choice, sky: Sky): Map<Int, List<Int>> {
        val inks = Inks(choice)
        for (s in steps) if (holds(s, choice, sky)) inks.step(s, sky)
        return inks.tones.filterValues { it.isNotEmpty() }.mapValues { (_, l) ->
            val s = l.distinct().sortedByDescending { Gulal.lch(it)[0] }
            listOf(s.first(), s[s.size / 2], s.last()).distinct()
        }
    }

    /**
     * Draws the picture `w` × `h`, as high as itself and cut evenly at both sides. With `layer`,
     * only that one of back, sun, moon and front, see-through but for back; the four stacked are
     * the picture. `bodies` is when the sun and moon are placed for, if not `sky`'s time. The grain
     * is not in it: see [grain].
     */
    fun paint(w: Int, h: Int, choice: Choice, sky: Sky, bodies: Sky = sky, layer: String? = null): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val b = Brush(bmp, h / 100f, sky.moonPhase, layer)
        val inks = Inks(choice)
        for (s in steps) if (holds(s, choice, sky)) {
            val ink = inks.step(s, bodies)
            // water turns every layer over, each by itself; its tint and glints are only the front's
            if (layer == null || layer == s.layer || s.kind == "mirror") {
                val body = this.bodies.firstOrNull { it.of(s) }
                if (body == null) b.step(s, ink)
                else body.on(bodies)?.let { at -> val (x, y) = body.at(at); b.body(s, body, w / 2f + x * b.u, y * b.u, ink[0]) }
            }
        }
        return bmp
    }

    /** The sun or moon alone, see-through, in the middle of a square, for moving over the picture `h` high. */
    fun sprite(body: Body, h: Int, choice: Choice, sky: Sky): Bitmap {
        val u = h / 100f
        val size = (2 * body.reach * u).toInt() + 2
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val inks = Inks(choice)
        for (s in steps) if (holds(s, choice, sky)) {
            val ink = inks.step(s, sky)
            if (body.of(s)) Brush(bmp, u, sky.moonPhase, null).body(s, body, size / 2f, size / 2f, ink[0])
        }
        return bmp
    }

    private inner class Brush(val bmp: Bitmap, val u: Float, val phase: Double, val layer: String?) {
        val c = Canvas(bmp)
        val w = bmp.width
        val h = bmp.height
        val left = (w - wide.toFloat() * u) / 2
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)

        fun x(v: Float) = left + v * u
        fun flat(rgb: Int, a: Float = 1f) = p.also { it.shader = null; it.style = Paint.Style.FILL; it.color = ink(rgb, a) }
        fun with(s: Shader) = p.also { it.style = Paint.Style.FILL; it.color = -0x1000000; it.shader = s }

        fun step(s: Step, ink: List<Int>) {
            when (s.kind) {
                "wash" -> c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), with(gradient(0f, s["to"] * u, 16) { Gulal.mix(ink[0], ink[1], ease(it)) }))
                "glow" -> glow(x(s["x"]), s["y"] * u, s["r"] * u, ink[0], s["alpha"])
                "shapes" -> {
                    for (q in s.circles) c.drawCircle(x(q[0]), q[1] * u, q[2] * u, flat(ink[0], q[3]))
                    for (l in s.shapes) c.drawPath(trace(l).apply { close() }, flat(ink[0], s["alpha"]))
                }
                "lines" -> {
                    flat(ink[0], s["alpha"]).apply { style = Paint.Style.STROKE; strokeWidth = s["r"] * u; strokeJoin = Paint.Join.ROUND }
                    for (l in s.shapes) c.drawPath(trace(l), p)
                }
                "land" -> c.drawPath(below(s.points),
                    if (ink.size < 2) flat(ink[0]) else with(gradient(s["from"] * u, s["to"] * u, 8) { evenly(ink[0], ink[1], ease(it)) }))
                "crest" -> {
                    val land = below(s.points)
                    val n = max(2, ceil(s["r"] / s["band"] - 1e-3f).toInt())
                    for (i in 0..n) down(s["r"] * u * i / n) { c.drawPath(land, flat(evenly(ink[0], ink[1], ease(i / n.toFloat())))) }
                }
                "shade" -> {
                    val land = below(s.points)
                    val n = max(2, ceil(s["r"] / s["band"] - 1e-3f).toInt())
                    // each band once, at its own darkness: faint fills over one another are rounded away in 8 bits
                    for (i in 1..n) {
                        val top = -(1 - (i - 1f) / n) * s["r"]
                        val band = if (i == n) land else strip(s.points, s["r"] / n)
                        down(top * u) { c.drawPath(band, flat(0, s["alpha"] * ((i - 0.5f) / n).pow(2))) }
                    }
                }
                "patch" -> patch(s, ink)
                "curtain" -> {
                    val lo = s.stops.first()[0]
                    val hi = s.stops.last()[0]
                    val at = FloatArray(s.stops.size) { (s.stops[it][0] - lo) / (hi - lo) }
                    for ((sx, foot, a) in s.strips) {
                        val l = x(sx).roundToInt()
                        val r = x(sx + s["band"]).roundToInt()
                        if (r < 0 || l > w) continue
                        val y0 = (foot - lo * s["r"]) * u
                        val y1 = (foot - hi * s["r"]) * u
                        val cs = IntArray(at.size) { ink(ink[0], s.stops[it][1] * a) }
                        c.drawRect(l.toFloat(), y1, r.toFloat(), y0, with(LinearGradient(0f, y0, 0f, y1, cs, at, Shader.TileMode.CLAMP)))
                    }
                }
                "mirror" -> mirror(s, ink[0])
                else -> error("scene $id: no step ${s.kind}")
            }
        }

        fun glow(x: Float, y: Float, r: Float, rgb: Int, a: Float) {
            val cs = IntArray(17) { ink(rgb, if (it == 16) 0f else a * exp(-(it / 16f * 3).pow(2))) }
            c.drawCircle(x, y, r * 3, with(RadialGradient(x, y, r * 3, cs, FloatArray(17) { it / 16f }, Shader.TileMode.CLAMP)))
        }

        fun body(s: Step, b: Body, x: Float, y: Float, rgb: Int) {
            val r = s["r"] * u
            if (!b.moon) {
                glow(x, y, r * 3, rgb, s["alpha"])
                c.drawCircle(x, y, r, flat(rgb))
                return
            }
            val k = cos(2 * PI * phase).toFloat() // 1 new, -1 full
            glow(x, y, r * 3, rgb, s["alpha"] * (1 - k) / 2)
            c.drawCircle(x, y, r, flat(rgb, s["shine"]))
            // the lit half's edge, then back along the ellipse where the light ends
            val side = if (phase < 0.5) 1 else -1
            val lit = Path()
            for (i in 0..96) {
                val a = PI * (if (i <= 48) i / 48.0 - 0.5 else 1.5 - i / 48.0)
                val px = x + side * r * (if (i <= 48) 1f else k) * cos(a).toFloat()
                val py = y + r * sin(a).toFloat()
                if (i == 0) lit.moveTo(px, py) else lit.lineTo(px, py)
            }
            lit.close()
            c.drawPath(lit, flat(rgb))
        }

        fun patch(s: Step, inks: List<Int>) {
            val cols = s["cols"].toInt()
            val n = s.shares[0].size
            val px = IntArray(n) { i ->
                var rest = 1f
                val sum = FloatArray(3)
                s.shares.forEachIndexed { j, b ->
                    val v = (b[i].toInt() and 255) / 255f
                    rest -= v
                    for (k in 0..2) sum[k] += v * (inks[j + 1] shr (16 - 8 * k) and 255)
                }
                val o = IntArray(3) { k -> (sum[k] + max(0f, rest) * (inks[0] shr (16 - 8 * k) and 255)).roundToInt().coerceIn(0, 255) }
                (0xff shl 24) or (o[0] shl 16) or (o[1] shl 8) or o[2]
            }
            val z = s["cell"] * u
            c.drawBitmap(Bitmap.createBitmap(px, cols, n / cols, Bitmap.Config.ARGB_8888), null,
                RectF(left - z / 2, -z / 2, left + (cols - 0.5f) * z, (n / cols - 0.5f) * z), flat(0))
        }

        /** Water: what is above `y`, upside down in strips, then its tint and glints. */
        fun mirror(s: Step, rgb: Int) {
            val was = bmp.copy(Bitmap.Config.ARGB_8888, false)
            val sh = ceil(s["band"] * u).toInt()
            val top = s["y"] * u
            c.save()
            c.clipRect(0f, top, w.toFloat(), h.toFloat())
            c.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR)
            flat(0)
            for ((y, from, shift) in s.strips) {
                val sy = max(0f, min(top - sh, from * u - sh)).roundToInt()
                val src = Rect(0, sy, w, sy + sh)
                val dx = -(shift * u).roundToInt()
                c.save()
                c.translate(0f, floor(y * u) + sh)
                c.scale(1f, -1f)
                // strips overlap by part of a pixel, and a see-through layer must not add up there
                c.clipRect(0, 0, w, sh)
                c.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR)
                // the gap a shift leaves at an end shows the strip unshifted, and only the gap: a layer is see-through
                val gap = abs(dx)
                if (gap > 0) {
                    val g = if (dx > 0) Rect(0, 0, gap, sh) else Rect(w - gap, 0, w, sh)
                    c.save(); c.clipRect(g); c.drawBitmap(was, src, Rect(0, 0, w, sh), p); c.restore()
                    c.clipRect(if (dx > 0) Rect(gap, 0, w, sh) else Rect(0, 0, w - gap, sh))
                }
                c.drawBitmap(was, src, Rect(dx, 0, w + dx, sh), p)
                c.restore()
            }
            was.recycle()
            if (layer == null || layer == s.layer) {
                c.drawRect(0f, top, w.toFloat(), h.toFloat(), with(LinearGradient(0f, top, 0f, h.toFloat(), ink(rgb, s["alpha"]), ink(rgb, s["to"]), Shader.TileMode.CLAMP)))
                for ((x0, y, x1, a) in s.lines) {
                    val l = LinearGradient(x(x0), 0f, x(x1), 0f, intArrayOf(ink(rgb, 0f), ink(rgb, a), ink(rgb, a), ink(rgb, 0f)), floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
                    c.drawRect(x(x0), y * u, x(x1), (y + s["band"]) * u, with(l))
                }
            }
            c.restore()
        }

        inline fun down(dy: Float, f: () -> Unit) { c.save(); c.translate(0f, dy); f(); c.restore() }

        /** Points come as x, y, x, y. */
        fun trace(l: FloatArray) = Path().apply { for (i in l.indices step 2) if (i == 0) moveTo(x(l[0]), l[1] * u) else lineTo(x(l[i]), l[i + 1] * u) }
        /** Everything below a line, far enough down to be shifted up. */
        fun below(l: FloatArray) = trace(l).apply { lineTo(x(l[l.size - 2]), 3f * h); lineTo(x(l[0]), 3f * h); close() }
        /** The strip from a line to `d` below it. */
        fun strip(l: FloatArray, d: Float) = trace(l).apply { for (i in l.size - 2 downTo 0 step 2) lineTo(x(l[i]), (l[i + 1] + d) * u); close() }
        fun gradient(y0: Float, y1: Float, n: Int, at: (Float) -> Int) =
            LinearGradient(0f, y0, 0f, y1, IntArray(n + 1) { at(it / n.toFloat()) or (0xff shl 24) }, FloatArray(n + 1) { it / n.toFloat() }, Shader.TileMode.CLAMP)
    }

    companion object {
        /** Every scene's shapes and colours come from this seed. */
        const val SEED = "dlauncher"
        /** How wide every scene we ship is, in u. */
        const val WIDE = 138.6
        val LAYERS = listOf("back", "sun", "moon", "front")
        private val RULE = Regex("""(c\d|#[0-9a-f]{6})( away)?(?: ([-+.\d]+))?(?: from (\S+))?""")

        private fun ease(t: Float): Double = (t * t * (3 - 2 * t)).toDouble()
        private fun evenly(a: Int, b: Int, t: Double): Int {
            fun at(s: Int) = ((a shr s and 255) * (1 - t) + (b shr s and 255) * t).roundToInt() shl s
            return at(16) or at(8) or at(0)
        }
        private fun ink(rgb: Int, a: Float) = (rgb and 0xffffff) or ((a.coerceIn(0f, 1f) * 255).roundToInt() shl 24)
        private fun rgbOf(c: Scenes.Ok) = c.rgb().let { v -> ((v[0] * 255).roundToInt() shl 16) or ((v[1] * 255).roundToInt() shl 8) or (v[2] * 255).roundToInt() }

        /** Film grain, which also hides the steps in soft gradients. A pixel keeps its alpha. */
        fun grain(px: IntArray, levels: Float) {
            if (levels == 0f) return
            var r = 12345
            for (i in px.indices) {
                r = r * 1664525 + 1013904223
                val n = ((r ushr 8 and 0xffff) / 65536f + (r ushr 24) / 256f - 1) * levels + 0.5f
                val v = px[i]
                fun at(s: Int) = floor((v shr s and 255) + n).toInt().coerceIn(0, 255) shl s
                px[i] = (v and (0xff shl 24)) or at(16) or at(8) or at(0)
            }
        }

        private fun JSONArray?.strings() = List(this?.length() ?: 0) { this!!.getString(it) }
        private fun <T> JSONArray?.objects(f: (JSONObject) -> T) = List(this?.length() ?: 0) { f(this!!.getJSONObject(it)) }
        private fun JSONArray?.rows() = List(this?.length() ?: 0) { i -> this!!.getJSONArray(i).let { a -> FloatArray(a.length()) { a.getDouble(it).toFloat() } } }
        private fun JSONArray?.pairs() = FloatArray((this?.length() ?: 0) * 2) { i -> this!!.getJSONArray(i / 2).getDouble(i % 2).toFloat() }
    }
}
