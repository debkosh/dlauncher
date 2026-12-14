package app.dlauncher

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A wallpaper scene written as a small SVG-like file (docs/ux/wallpapers.md, "Scene files").
 *
 * A scene is a list of elements drawn in order, on a picture three screens wide. Positions are
 * `x` in percent of the picture's width and `y` in percent of its height; sizes are in u, one
 * percent of the height. Every colour is a palette colour shaded by gulal, so one file draws the
 * light and dark schemes alike:
 *
 * - `c0` .. `c4`: the palette's colours, `c0 -2` two steps darker than the page, `c1 +3` three
 *   steps lighter, `c0 -2 .. -5 from sky` darker than the element named sky, stepping over repeats.
 * - `c2 away 3`: three steps away from the page, darker in the light scheme and lighter in the dark.
 * - `#3f6b4a -2`: a fixed colour's hue and chroma, shaded the same way, for things that keep their
 *   colour whatever the palette (green land, a warm sun).
 * - `mix(a, b, t)`: two colours mixed.
 *
 * Numbers are a value, an option's id, `a .. b` across an element's repeats, or `rand(a, b)`.
 * `when="day|night|light|dark"`, or a switch option's id, shows an element only then; `<sun>` and `<moon>` follow the time
 * of day and the moon its phase. `<option>`s are the scene's own choices on the customise screen.
 */
class SceneFile(val id: String, text: String) {
    class Node(val name: String, val attrs: Map<String, String>, val children: List<Node>) {
        operator fun get(k: String) = attrs[k]
    }

    /** A choice the scene offers: a range, a set of named values, or a switch. Values are numbers. */
    class Option(val id: String, val label: String, val type: String, val min: Double, val max: Double, val step: Double,
                 val value: Double, val choices: List<Pair<String, Double>>)

    val root: Node = Xml(text).parse()
    val name = root["name"] ?: id
    val order = root["order"]?.toIntOrNull() ?: 99
    /** A colour the scene uses, by slot: what it paints, and its designed value. */
    class Colour(val slot: Int, val label: String, val value: String)

    /** `<colour slot="c0" label="Sky" value="#7fa8c9"/>`: the slots he can change, and how the scene starts. */
    val colours = root.children.filter { it.name == "colour" }.map { Colour(it["slot"]!!.removePrefix("c").toInt(), it["label"]!!, it["value"]!!) }
    val options = root.children.filter { it.name == "option" }.map { o ->
        val choices = o["choices"]?.split(",")?.map { c -> c.trim().split(":").let { it[0].trim() to it[1].trim().toDouble() } }.orEmpty()
        Option(o["id"]!!, o["label"] ?: o["id"]!!, o["type"] ?: if (choices.isNotEmpty()) "choice" else "range",
            o["min"]?.toDouble() ?: 0.0, o["max"]?.toDouble() ?: 1.0, o["step"]?.toDouble() ?: 1.0,
            o["value"]?.toDouble() ?: 0.0, choices)
    }
    val elements = root.children.filter { it.name != "option" && it.name != "colour" }
    /** Whether the scene has a sun or moon, so the time-of-day choice means something. */
    val usesTime = elements.any { e -> e.name == "sun" || e.name == "moon" || e["when"].orEmpty().split(" ").any { it == "day" || it == "night" } }

    /**
     * The layers for a w × h picture. `palette` is the look's five scene colours from gulal
     * ([Look.palette]), `g` the env they came from (its page is what shades step from), `values`
     * the option values chosen. `bodies` is when the sun and moon are placed for, if not `sky`'s
     * time: where he last saw them.
     */
    fun build(w: Int, h: Int, g: Gulal, palette: List<Gulal.Colour>, sky: Sky, seed: Int, values: Map<String, Double>, bodies: Sky = sky): List<Scenes.Layer> =
        Builder(w, h, g, palette, sky, seed, values, bodySky = bodies).run()

    /**
     * The same picture in three parts, so the sun and moon can move over it without drawing it
     * again: what lies behind them, the sun and moon themselves (placeable anywhere on their arc),
     * and what lies in front of them (land and water that they set behind).
     */
    class Parts(val back: List<Scenes.Layer>, val bodies: List<Body>, val front: List<Scenes.Layer>)

    /** A sun or moon: where it sits at a point `at` of its arc (0 rising, 1 setting), and its layers drawn there. */
    class Body(val moon: Boolean, val r: Float, private val place: (Double) -> Pair<Float, Float>, private val draw: (Float, Float) -> List<Scenes.Layer>) {
        /** How far its glow reaches from its centre. */
        val reach get() = r * 9
        fun at(a: Double) = place(a)
        fun layers(x: Float, y: Float) = draw(x, y)
        /** Where it is on its arc in `sky`, or null while it isn't up: the sun by day, the moon by night. */
        fun on(sky: Sky): Double? = if (moon) sky.moon else sky.sun
    }

    fun parts(w: Int, h: Int, g: Gulal, palette: List<Gulal.Colour>, sky: Sky, seed: Int, values: Map<String, Double>): Parts {
        val b = Builder(w, h, g, palette, sky, seed, values, withBodies = false)
        val all = b.run()
        val at = b.bodiesAt ?: all.size
        return Parts(all.subList(0, at), b.bodies, all.subList(at, all.size))
    }

    /**
     * The tones each palette slot is painted in, lightest first (up to three: lightest, middle,
     * darkest), so a colour chip can show what the colour becomes in the picture.
     */
    fun tones(w: Int, h: Int, g: Gulal, palette: List<Gulal.Colour>, sky: Sky, seed: Int, values: Map<String, Double>): Map<Int, List<Int>> {
        val b = Builder(w, h, g, palette, sky, seed, values)
        b.run()
        return b.painted.mapValues { (_, l) ->
            val s = l.distinct().sortedByDescending { Gulal.lch(it)[0] }
            listOf(s.first(), s[s.size / 2], s.last()).distinct()
        }
    }

    private inner class Builder(
        val w: Int, val h: Int, val g: Gulal, val pal: List<Gulal.Colour>, val sky: Sky, val seed: Int, val values: Map<String, Double>,
        /** False when building parts: the sun and moon go into `bodies`, not into the layers. */
        val withBodies: Boolean = true,
        val bodySky: Sky = sky,
    ) {
        val bodies = ArrayList<Body>()
        /** Where in the layers the sun and moon would be drawn. */
        var bodiesAt: Int? = null
        val u = h / 100f
        val named = HashMap<String, Int>()
        /** Every tone each palette slot was painted in. */
        val painted = HashMap<Int, MutableList<Int>>()
        val out = ArrayList<Scenes.Layer>()
        var rng = Scenes.Rng(seed)
        var t = 0.0 // where this repeat is, 0..1

        fun run(): List<Scenes.Layer> {
            elements.forEachIndexed { k, e ->
                if (!shows(e["when"])) return@forEachIndexed
                rng = Scenes.Rng(seed * 31 + k)
                val n = e["repeat"]?.let { num(it).toInt() } ?: 1
                for (i in 0 until n) {
                    t = if (n > 1) i / (n - 1.0) else 0.0
                    element(e, k * 1009 + i * 77)
                }
            }
            return out
        }

        /** `when` holds when each of its words does: "night dark" is at night in the dark scheme. */
        fun shows(w: String?): Boolean = w == null || w.split(" ").filter { it.isNotEmpty() }.all { cond(it) }

        fun cond(w: String) = when (w) {
            "day" -> sky.day
            "night" -> !sky.day
            "light" -> !g.dark
            "dark" -> g.dark
            // a switch the scene offers: shown while it is on
            else -> (values[w] ?: options.firstOrNull { it.id == w }?.value ?: error("scene $id: when=$w")) > 0
        }

        // Values

        fun num(s: String): Double {
            val v = s.trim()
            if (v.startsWith("rand(")) {
                val (a, b) = v.removePrefix("rand(").removeSuffix(")").split(",").map { num(it) }
                return a + (b - a) * rng.next()
            }
            val dots = v.indexOf("..")
            if (dots > 0) {
                val a = num(v.substring(0, dots))
                val b = num(v.substring(dots + 2))
                return a + (b - a) * t
            }
            v.toDoubleOrNull()?.let { return it }
            values[v]?.let { return it }
            options.firstOrNull { it.id == v }?.let { return it.value }
            error("scene $id: not a number: $s")
        }

        fun Node.n(k: String, d: Double) = this[k]?.let { num(it) } ?: d
        fun Node.f(k: String, d: Double) = n(k, d).toFloat()

        /** A colour expression, as 0xRRGGBB. */
        fun colour(s: String): Int {
            val v = s.trim()
            if (v.startsWith("mix(")) {
                val parts = split(v.substring(4, v.length - 1))
                return Gulal.mix(colour(parts[0]), colour(parts[1]), num(parts[2]))
            }
            if (v == "page") return g.pageRgb
            named[v]?.let { return it }
            val m = Regex("""(c\d|#[0-9a-fA-F]{6})\s*(away\s+)?(.*?)(?:\s+from\s+(\S+))?""").matchEntire(v) ?: error("scene $id: not a colour: $s")
            val name = m.groupValues[1]
            // a fixed colour keeps its own hue and chroma; gulal still sets its lightness
            val c = if (name.startsWith("#")) Gulal.lch(Gulal.parse(name)).let { g.Colour(it[2], it[1], null) } else pal[name[1].digitToInt() % pal.size]
            var steps = m.groupValues[3].trim().takeIf { it.isNotEmpty() }?.let { num(it) } ?: 0.0
            // away: darker in the light scheme, lighter in the dark one
            if (m.groupValues[2].isNotEmpty()) steps = if (g.dark) steps else -steps
            val from = m.groupValues[4].takeIf { it.isNotEmpty() }?.let { colour(it) } ?: g.pageRgb
            val out = c.shade(kotlin.math.abs(steps), from, up = steps > 0)
            if (name.startsWith("c")) painted.getOrPut(name[1].digitToInt() % pal.size) { ArrayList() } += out
            return out
        }

        fun split(s: String): List<String> {
            val parts = ArrayList<String>()
            var depth = 0
            var start = 0
            s.forEachIndexed { i, ch ->
                when (ch) {
                    '(' -> depth++
                    ')' -> depth--
                    ',' -> if (depth == 0) { parts += s.substring(start, i); start = i + 1 }
                }
            }
            parts += s.substring(start)
            return parts
        }

        fun ok(c: Int) = Scenes.Ok.of(c)
        fun X(e: Node, k: String, d: Double) = (e.n(k, d) / 100 * w).toFloat()
        fun Y(e: Node, k: String, d: Double) = (e.n(k, d) / 100 * h).toFloat()

        // Elements

        fun element(e: Node, key: Int) {
            val id = e["id"]
            when (e.name) {
                "sky" -> {
                    val top = colour(e["top"]!!)
                    named["${id ?: "sky"}.top"] = top
                    val bottom = colour(e["bottom"] ?: e["top"]!!)
                    val at = e.n("horizon", 100.0) / 100
                    out += Scenes.Gradient(h, listOf(0.0 to ok(top), at to ok(bottom), 1.0 to ok(bottom)))
                    named[id ?: "sky"] = bottom
                }
                "glow" -> {
                    val c = colour(e["fill"]!!)
                    out += Scenes.Glow(X(e, "x", 50.0), Y(e, "y", 50.0), e.f("r", 20.0) * u, ok(c), e.f("strength", 0.5))
                }
                "sun", "moon" -> body(e, e.name == "moon")
                "stars" -> stars(e)
                "ridge" -> ridge(e, key)
                "circle", "ellipse", "rect", "half" -> shape(e)
                "mesh" -> mesh(e, key)
                "contours" -> contours(e, key)
                else -> error("scene $id: no element <${e.name}>")
            }
            if (id != null && e.name != "sky" && e["fill"] != null) named[id] = colour(e["fill"]!!)
        }

        /** The sun or moon on its arc: rising at `low` on the left, highest (`high`) at the middle of `x`. */
        fun body(e: Node, moon: Boolean) {
            val x0 = e.n("from", 30.0)
            val x1 = e.n("to", 70.0)
            val low = e.n("low", 60.0)
            val high = e.n("high", 20.0)
            val r = e.f("r", 4.0) * u
            val before = painted.mapValues { it.value.size }
            val c = ok(colour(e["fill"]!!))
            // a sun or moon that isn't up now isn't one of the picture's tones
            if ((if (moon) sky.moon else sky.sun) == null) painted.forEach { (k, l) -> while (l.size > (before[k] ?: 0)) l.removeAt(l.size - 1) }
            val glow = e.f("glow", 0.4)
            val b = Body(moon, r, { at ->
                ((x0 + (x1 - x0) * at) / 100 * w).toFloat() to ((low - (low - high) * sin(PI * at)) / 100 * h).toFloat()
            }) { x, y -> bodyLayers(e, moon, x, y, r, c, glow) }
            if (bodiesAt == null) bodiesAt = out.size
            if (!withBodies) { bodies += b; return }
            val (x, y) = b.at(b.on(bodySky) ?: return)
            out += b.layers(x, y)
        }

        fun bodyLayers(e: Node, moon: Boolean, x: Float, y: Float, r: Float, c: Scenes.Ok, glow: Float): List<Scenes.Layer> {
            val out = ArrayList<Scenes.Layer>()
            if (!moon) {
                if (glow > 0) out += Scenes.Glow(x, y, r * 3, c, glow)
                out += Scenes.Shapes(listOf(Scenes.Shape(x - r, y - r, x + r, y + r, Scenes.Flat(c), 1f, 0.6f, Scenes.circle(x, y, r))))
                return out
            }
            // the lit part: the disc, cut by the terminator, an ellipse whose width follows the phase
            val k = cos(2 * PI * sky.moonPhase).toFloat() // 1 new, 0 at the quarters, -1 full
            val s = if (sky.moonPhase < 0.5) 1f else -1f // waxing is lit on the right
            val disc = Scenes.circle(x, y, r)
            val lit = { px: Float, py: Float ->
                val dx = px - x
                val dy = py - y
                max(disc(px, py), k * sqrt(max(0f, r * r - dy * dy)) - s * dx)
            }
            if (glow > 0) out += Scenes.Glow(x, y, r * 3, c, glow * (1 - k) / 2)
            out += Scenes.Shapes(listOf(
                Scenes.Shape(x - r, y - r, x + r, y + r, Scenes.Flat(c), e.f("earthshine", 0.12), 0.6f, disc),
                Scenes.Shape(x - r, y - r, x + r, y + r, Scenes.Flat(c), 1f, 0.6f, lit),
            ))
            return out
        }

        fun stars(e: Node) {
            val c = ok(colour(e["fill"]!!))
            val n = e.n("count", 60.0).toInt()
            val y0 = e.n("top", 2.0)
            val y1 = e.n("bottom", 50.0)
            val list = List(n) {
                val x = rng.next().toFloat() * w
                val yy = (y0 + (y1 - y0) * rng.next() * rng.next()).toFloat() / 100 * h // more stars higher up
                val r = (0.12 + 0.22 * rng.next() * rng.next()).toFloat() * u
                Scenes.Shape(x - r, yy - r, x + r, yy + r, Scenes.Flat(c), (0.35 + 0.65 * rng.next()).toFloat(), 0.5f, Scenes.circle(x, yy, r))
            }
            out += Scenes.Shapes(list)
        }

        /**
         * Land or water: everything under a line at `y`, ± `amp` u of fractal noise `scale` u to a
         * feature (`peaks` makes them sharp), plus a `swell` of length `len` u. Hazed towards
         * `hazeTo` (the sky) by `haze`, lower down over `depth` u.
         */
        fun ridge(e: Node, key: Int) {
            val base = Y(e, "y", 70.0)
            val amp = e.f("amp", 5.0) * u
            val scale = e.f("scale", 20.0) * u
            val oct = e.n("octaves", 5.0).toInt()
            val gain = e.n("gain", 0.5)
            val peaks = e["peaks"] == "true"
            val swell = e.f("swell", 0.0) * u
            val len = e.f("len", 60.0) * u
            val ph = rng.next() * 2 * PI
            val k = rng.key + key
            val top = FloatArray(w) { x ->
                var nz = Scenes.fbm(k, x / scale.toDouble(), oct, gain)
                if (peaks) nz = 1 - kotlin.math.abs(nz * 2 - 1)
                base - amp * ((nz - 0.5) * 2).toFloat() - swell * sin(x / len * 2 * PI + ph).toFloat()
            }
            val fill = colour(e["fill"]!!)
            val round = e["trees"]?.let { trees(e, top, it, fill) }
            val haze = colour(e["hazeTo"] ?: "sky")
            val low = Gulal.mix(fill, haze, e.n("haze", 0.0))
            val mist = e["mist"]?.let { base + num(it).toFloat() * u } ?: Float.NaN
            out += Scenes.Ridge(top, ok(fill), ok(low), e.f("depth", 10.0) * u,
                shadow = e.f("shadow", 0.0), shadowLen = e.f("shadowLen", 3.0) * u, mistY = mist)
            if (!round.isNullOrEmpty()) out += Scenes.Shapes(round)
        }

        /**
         * Trees standing on a crest, cut into its line: `pine` (narrow cones) or `round` (a dome on a
         * short trunk), `treeSize` u tall, in woods where the seed's noise passes `cover` (0..1).
         */
        fun trees(e: Node, top: FloatArray, kind: String, fill: Int): List<Scenes.Shape> {
            val shapes = ArrayList<Scenes.Shape>()
            val leaf = Scenes.Flat(ok(fill))
            val crest = top.copyOf()
            val size = e.f("treeSize", 4.0) * u
            val cover = e.n("cover", 0.5)
            val k = rng.key + 4099
            val wood = 30 * u
            var x = rng.next().toFloat() * size
            while (x < w) {
                val dense = Scenes.fbm(k, x / wood.toDouble(), 3)
                val step = size * (if (kind == "pine") 0.32f else 0.9f) * (0.7f + 0.6f * rng.next().toFloat())
                if (dense > 1 - cover) {
                    val th = size * (0.65f + 0.5f * rng.next().toFloat())
                    val xi = x.toInt().coerceIn(0, w - 1)
                    val y0 = crest[xi] + 0.6f * u // rooted a little below the crest
                    if (kind == "pine") {
                        val hw = th * 0.24f
                        for (px in max(0, (x - hw).toInt())..min(w - 1, (x + hw).toInt())) {
                            val t = kotlin.math.abs(px - x) / hw
                            // three tiers of branches, each wider at its foot
                            val f = 1 - t
                            val tier = (f * 3) % 1f
                            top[px] = min(top[px], y0 - th * (f * 0.92f + 0.08f * tier * f + 0.04f))
                        }
                    } else {
                        // a crown of three soft lobes on a thin trunk, standing on the land
                        val r = th * 0.34f
                        val trunk = th - 2 * r
                        val cx = x
                        val cy = y0 - trunk - r
                        val lobes = floatArrayOf(cx, cy, r, cx - r * 0.55f, cy + r * 0.25f, r * 0.7f, cx + r * 0.55f, cy + r * 0.3f, r * 0.68f)
                        val tw = max(1f, r * 0.12f)
                        val sdf = { px: Float, py: Float ->
                            val crown = Scenes.blob(lobes)(px, py)
                            val qx = kotlin.math.abs(px - cx) - tw
                            val qy = kotlin.math.abs(py - (y0 + cy) / 2) - (y0 - cy) / 2
                            min(crown, max(qx, qy))
                        }
                        shapes += Scenes.Shape(cx - r * 1.3f, cy - r, cx + r * 1.3f, y0, leaf, 1f, 0.6f, sdf)
                    }
                }
                x += step
            }
            return shapes
        }

        fun shape(e: Node) {
            val c = ok(colour(e["fill"]!!))
            val a = e.f("opacity", 1.0)
            val soft = e.f("soft", 0.0) * u + 0.5f
            val s = when (e.name) {
                "circle", "half" -> {
                    val x = X(e, "cx", 50.0)
                    val y = Y(e, "cy", 50.0)
                    val r = e.f("r", 10.0) * u
                    val d = Scenes.circle(x, y, r)
                    val sdf: (Float, Float) -> Float = if (e.name == "circle") d else {
                        // a half disc, flat side towards `side`
                        val ang = Math.toRadians(e.n("angle", 0.0))
                        val nx = cos(ang).toFloat()
                        val ny = sin(ang).toFloat()
                        val f = { px: Float, py: Float -> max(d(px, py), (px - x) * nx + (py - y) * ny) }
                        f
                    }
                    Scenes.Shape(x - r, y - r, x + r, y + r, Scenes.Flat(c), a, soft, sdf)
                }
                "ellipse" -> {
                    val x = X(e, "cx", 50.0)
                    val y = Y(e, "cy", 50.0)
                    val rx = e.f("rx", 10.0) * u
                    val ry = e.f("ry", 5.0) * u
                    Scenes.Shape(x - rx, y - ry, x + rx, y + ry, Scenes.Flat(c), a, soft, Scenes.ellipse(x, y, rx, ry))
                }
                else -> {
                    val x = X(e, "x", 0.0)
                    val y = Y(e, "y", 0.0)
                    val ww = e.f("width", 10.0) * u
                    val hh = e.f("height", 10.0) * u
                    val rr = e.f("rx", 0.0) * u
                    val cx = x + ww / 2
                    val cy = y + hh / 2
                    val sdf = { px: Float, py: Float ->
                        val qx = kotlin.math.abs(px - cx) - ww / 2 + rr
                        val qy = kotlin.math.abs(py - cy) - hh / 2 + rr
                        sqrt(max(qx, 0f).let { it * it } + max(qy, 0f).let { it * it }) + min(max(qx, qy), 0f) - rr
                    }
                    Scenes.Shape(x, y, x + ww, y + hh, Scenes.Flat(c), a, soft, sdf)
                }
            }
            out += Scenes.Shapes(listOf(s))
        }

        /** Soft colour blobs flowing into each other over `fill`, gently warped: a mesh gradient. */
        fun mesh(e: Node, key: Int) {
            val base = ok(colour(e["fill"]!!)).rgb()
            val blobs = e.children.map { b ->
                floatArrayOf(X(b, "x", 50.0), Y(b, "y", 50.0), b.f("r", 30.0) * u, b.f("strength", 0.85)) to ok(colour(b["fill"]!!)).rgb()
            }
            val wk = rng.key + key
            val warp = e.f("warp", 24.0) * u
            out += Scenes.Field(w, h, 8) { x, y, o ->
                o[0] = base[0]; o[1] = base[1]; o[2] = base[2]
                val wx = x + ((Scenes.fbm2(wk, x / (30.0 * u), y / (30.0 * u), 2) - 0.5) * warp).toFloat()
                val wy = y + ((Scenes.fbm2(wk + 7, x / (30.0 * u), y / (30.0 * u), 2) - 0.5) * warp).toFloat()
                for ((b, c) in blobs) {
                    val dx = wx - b[0]
                    val dy = wy - b[1]
                    val a = b[3] * kotlin.math.exp(-(dx * dx + dy * dy) / (b[2] * b[2]))
                    o[0] += (c[0] - o[0]) * a; o[1] += (c[1] - o[1]) * a; o[2] += (c[2] - o[2]) * a
                }
            }
        }

        /** Level lines of a smooth, warped field: a topographic map. */
        fun contours(e: Node, key: Int) {
            val k = rng.key + key
            val sc = e.f("scale", 40.0) * u
            val field = { x: Float, y: Float ->
                val px = x / sc.toDouble()
                val py = y / sc.toDouble()
                val wx = px + 0.35 * Scenes.perlin2(k + 5, px * 0.7, py * 0.7)
                val wy = py + 0.35 * Scenes.perlin2(k + 6, px * 0.7, py * 0.7)
                (Scenes.perlin2(k, wx, wy) * 0.75 + Scenes.perlin2(k + 1, (wx * 0.8 - wy * 0.6) * 2.1, (wx * 0.6 + wy * 0.8) * 2.1) * 0.25).toFloat()
            }
            out += Scenes.Contours(w, h, 3, e.f("levels", 11.0), e.f("width", 0.12) * u, ok(colour(e["fill"]!!)), e.f("opacity", 0.5), field)
        }
    }

    /** Just enough XML: elements, attributes in quotes, self-closing tags and comments. */
    private class Xml(val s: String) {
        var i = 0

        fun parse(): Node {
            skip()
            return node()
        }

        fun skip() {
            while (i < s.length) {
                if (s[i].isWhitespace()) i++
                else if (s.startsWith("<!--", i)) i = s.indexOf("-->", i) + 3
                else if (s.startsWith("<?", i)) i = s.indexOf("?>", i) + 2
                else break
            }
        }

        fun node(): Node {
            check(s[i] == '<') { "scene: expected < at $i" }
            i++
            val name = word()
            val attrs = LinkedHashMap<String, String>()
            while (true) {
                while (s[i].isWhitespace()) i++
                if (s.startsWith("/>", i)) { i += 2; return Node(name, attrs, emptyList()) }
                if (s[i] == '>') { i++; break }
                val k = word()
                while (s[i].isWhitespace() || s[i] == '=') i++
                val q = s[i++]
                val end = s.indexOf(q, i)
                attrs[k] = s.substring(i, end).replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                i = end + 1
            }
            val kids = ArrayList<Node>()
            while (true) {
                skip()
                if (s.startsWith("</", i)) { i = s.indexOf('>', i) + 1; return Node(name, attrs, kids) }
                kids += node()
            }
        }

        fun word(): String {
            val st = i
            while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '-' || s[i] == '_' || s[i] == '.')) i++
            return s.substring(st, i)
        }
    }
}

/** The scene files shipped in assets/scenes, read once. */
object SceneLibrary {
    @Volatile private var files: List<SceneFile>? = null

    fun all(c: android.content.Context): List<SceneFile> = files ?: synchronized(this) {
        files ?: c.assets.list("scenes").orEmpty().filter { it.endsWith(".scene") }.map { n ->
            SceneFile(n.removeSuffix(".scene"), c.assets.open("scenes/$n").bufferedReader().use { it.readText() })
        }.sortedBy { it.order }.also { files = it }
    }

    fun get(c: android.content.Context, id: String) = all(c).firstOrNull { it.id == id }
}
