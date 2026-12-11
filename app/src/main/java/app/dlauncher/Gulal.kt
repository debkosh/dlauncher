package app.dlauncher

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The part of gulal (debkosh/gulal v0.8.0) dlauncher needs: an environment of seed, scheme,
 * background, accent, contrast, text and inks; fromText(); fluent(n); scene(n, picks); hue(h); a colour's
 * shade() and mix() for scenes; the seeded stream; and the OKLCH maths. Held to gulal's shared vectors by GulalTest, so a palette made here has
 * the same hex strings as gulal on the web. Hue bands and avoid lists are left out.
 */
class Gulal(
    val seed: String,
    val scheme: String? = null, // "light" or "dark"
    background: String? = null,
    accent: String? = null,
    contrast: String = "apca", // or "wcag2"
    text: Double? = null,
    inks: List<String> = emptyList(),
) {
    /** How many draws the stream has given; replay strings carry it as `at`. */
    var at = 0

    private val page: Int? = background?.let { parse(it) } ?: when (scheme) {
        "light" -> 0xffffff
        "dark" -> 0x1c1d20
        else -> null
    }
    private val pageL: Double
    private val pageC: Double
    private val pageDark: Boolean
    private val chroma: Double?
    private val accentH: Double?
    private val wcag = contrast == "wcag2"
    private val level = text ?: if (wcag) 4.5 else 60.0
    private val inks = inks.map { parse(it) }

    init {
        if (page != null) {
            val p = lch(page)
            pageL = p[0]; pageC = p[1]
            pageDark = pageL < 0.45 || (pageL < 0.8 && scheme == "dark")
        } else {
            pageL = 1.0; pageC = 0.0
            pageDark = scheme == "dark"
        }
        var c: Double? = null
        var h: Double? = null
        if (accent != null) {
            val a = lch(parse(accent))
            if (a[1] < 0.03) c = 0.06 else {
                c = min(0.15, max(0.04, 0.8 * a[1]))
                h = a[2]
            }
        }
        chroma = c; accentH = h
    }

    /** The next draw of the seeded stream, in [0, 1). */
    fun draw(): Double {
        at++
        return unit(fmix(hash(seed) + at * GOLDEN))
    }

    private fun chromaFor(u: Double = 0.5): Double {
        var c = chroma ?: (0.06 + u * 0.09)
        if (page != null) c = max(c, 0.9 * pageC)
        return min(0.16, c)
    }

    private fun lean(h: Double): Double {
        val a = accentH ?: return h
        val d = wrap(a - h)
        val diff = if (d > 180) 360 - d else d
        val turn = min(diff / 2, 15.0)
        return wrap(h + if (d > 180) -turn else turn)
    }

    /** The same colour for the same text, every time. */
    fun fromText(text: String): Colour {
        val h = unit(hash(text)) * 360
        val c = chromaFor(unit(hash(text, 1)))
        val l = if (page != null) null else 0.45 + unit(hash(text, 2)) * 0.3
        return Colour(lean(h), c, l)
    }

    /**
     * `n` colours that sit well side by side: one strength and lightness, hues in even steps.
     * `from` is "accent", "random", "zero" or any text to hash; by default the accent's hue, else
     * a draw.
     */
    fun fluent(n: Int, arc: Double? = null, from: String? = null): List<Colour> {
        val s = when (val f = from ?: if (accentH != null) "accent" else "random") {
            "accent" -> accentH ?: 0.0
            "zero" -> 0.0
            "random" -> draw() * 360
            else -> unit(hash(f)) * 360
        }
        var a = arc ?: min(360.0, 40.0 * n)
        fun stepOf(a: Double) = if (a >= 360) 360.0 / n else if (n > 1) a / (n - 1) else 0.0
        var step = stepOf(a)
        if (n > 1 && step < 18) {
            a = min(360.0, 18.0 * n)
            step = stepOf(a)
        }
        val alternate = n > 1 && step < 18
        val c = chromaFor()
        return List(n) { i ->
            Colour(wrap(s + i * step), c, if (page != null) null else 0.6,
                if (alternate) (if (i % 2 == 0) 0.06 else -0.06) else 0.0)
        }
    }

    /** A colour at hue `h`: no lean, chroma as fluent's, lightness from the page (§3.8). */
    fun hue(h: Double) = Colour(wrap(h), chromaFor(), if (page != null) null else 0.6)

    /**
     * A scene's palette (§3.9): up to two picks, a colour ("#rrggbb") or a hue (a Double), come
     * first; the rest are made in harmony with them. With no picks, fluent(n). With `shuffle`,
     * two draws give the picks new companions, still in harmony.
     */
    fun scene(n: Int, picks: List<Any> = emptyList(), shuffle: Boolean = false, radiant: Boolean = false, soft: Boolean = false): List<Colour> {
        require(n >= 1 && picks.size <= 2) { "gulal: scene($n, $picks)" }
        require(!(radiant && soft)) { "gulal: a scene is radiant or soft, not both" }
        if (radiant) return radiant(n, picks, shuffle)
        if (picks.isEmpty()) return if (soft) softNoPicks(n) else fluent(n)
        val u1 = if (shuffle) draw() else 0.0
        val u2 = if (shuffle) draw() else 0.0
        val ps = picks.map { p ->
            if (p is String) parse(p).let { c -> lch(c).let { Colour(it[2], it[1], null, fixed = c) } } else hue((p as Number).toDouble())
        }
        if (n <= ps.size) return ps.take(n).onEach { if (soft) it.softShade() }
        var sum = 0.0
        for (p in ps) sum += p.chroma
        val c = sum / ps.size
        val a = ps[0].hue
        val b = ps[ps.size - 1].hue
        var d = wrap(b - a)
        if (d > 180) d -= 360
        val between = ps.size == 2 && abs(d) >= 18.0 * (n - 1)
        var dir = if (d < 0) -1.0 else 1.0
        if (shuffle && u2 >= 0.5) dir = -dir
        val s = if (shuffle) (20 + u1 * 25) * dir else 30.0 * dir
        val out = ArrayList(ps)
        for (j in 0 until n - ps.size) {
            val m = j / 2 + 1
            val h = if (between) {
                if (shuffle) a + d * (j + 1) / (n - 1) + (u1 - 0.5) * (d / (n - 1)) else a + d * (j + 1) / (n - 1)
            } else if (j % 2 == 0) b + m * s else a - m * s
            var hh = wrap(h)
            if (soft && hh > 75 && hh < 125) hh = if (hh < 100) 75.0 else 125.0
            out += if (soft) Colour(hh, 0.07, 0.78) else Colour(hh, c, if (page != null) null else 0.6)
        }
        if (soft) out.forEach { it.softShade() }
        return out
    }

    /**
     * scene's soft palette with no picks (gulal 0.8, §3.9): fluent's even steps over the wheel
     * less the muddy olive band (75 to 125), at chroma 0.07 and fill lightness 0.78.
     */
    private fun softNoPicks(n: Int): List<Colour> {
        val start = draw() * 360
        val arc = min(360.0, 22.0 * n)
        val step = if (arc >= 360) 360.0 / n else if (n > 1) arc / (n - 1) else 0.0
        return List(n) { i ->
            // along [0, 75) and [125, 360): 310 degrees of wheel
            val x = wrap(start + i * step) / 360 * 310
            Colour(if (x < 75) x else x + 50, 0.07, 0.78).apply { softShade() }
        }
    }

    /**
     * scene's radiant palette (gulal 0.7, §3.9): companions round the whole wheel at chroma 0.24,
     * in an order that makes neighbours contrast; every colour keeps its strength in shade().
     */
    private fun radiant(n: Int, picks: List<Any>, shuffle: Boolean): List<Colour> {
        val l = if (page != null) null else 0.6
        val out = ArrayList<Colour>()
        if (picks.isEmpty()) {
            val start = draw() * 360
            val step = 360.0 / n
            for (i in (0 until n step 2) + (1 until n step 2)) out += Colour(wrap(start + i * step), 0.24, l)
        } else {
            val made = picks.map { p ->
                if (p is String) parse(p).let { c -> lch(c).let { Colour(it[2], it[1], null, fixed = c) } } else hue((p as Number).toDouble())
            }
            val taken = made.mapTo(ArrayList()) { it.hue }
            val phantom = ArrayList<Double>()
            if (shuffle) {
                phantom += wrap(taken[0] + draw() * 360)
                draw()
            }
            out += made.take(n)
            while (out.size < n) {
                val h = farthest(taken + phantom)
                taken += h
                out += Colour(h, 0.24, l)
            }
        }
        out.forEach { it.kDark = 0.6; it.kLight = 0.6 }
        return out
    }

    /** The hue on the 0.5° grid farthest round the wheel from all of `from`, ties to the smaller (§5.7). */
    private fun farthest(from: List<Double>): Double {
        var best = 0.0
        var score = -1.0
        for (k in 0 until 720) {
            val h = k * 0.5
            var d = 360.0
            for (f in from) { val a = abs(wrap(h - f)); d = min(d, min(a, 360 - a)) }
            if (d > score) { score = d; best = h }
        }
        return best
    }

    /** The page colours sit on: the background, else the scheme's own, else white. */
    val pageRgb: Int get() = page ?: WHITE
    val dark: Boolean get() = pageDark

    private fun score(ink: Int, bg: Int) = if (wcag) wcag2(ink, bg) else apca(ink, bg)

    /** A made colour: a hue and a chroma, and a lightness when drawn or fixed. */
    inner class Colour(val hue: Double, val chroma: Double, private val free: Double?, private val shift: Double = 0.0, private val fixed: Int? = null) {
        /** The solid fill, as 0xRRGGBB (§5.9); a colour pick's is the pick itself. */
        val rgb: Int by lazy { fixed ?: solid() }

        /** shade's chroma cap, min(kDark × L, kLight × (1 − L)) (§5.12): 0.6 both radiant, 0.2 dark soft. */
        var kDark = 0.35
        var kLight = 0.35

        internal fun softShade() { kDark = 0.2; kLight = 0.35 }
        val hex: String get() = hexOf(rgb)
        val css: String
            get() {
                val p = lch(rgb)
                return "oklch(%.3f %.3f %.1f)".format(java.util.Locale.ROOT, p[0], p[1], p[2])
            }

        /**
         * Depth tones (gulal 0.4): this hue and chroma,
         * `steps` steps of 0.06 OKLab lightness down from `from` (the page by default), or up.
         */
        fun shade(steps: Double, from: Int = pageRgb, up: Boolean = false): Int {
            val ref = lch(from)[0]
            val L = soft(ref + (if (up) 1 else -1) * steps * 0.06)
            val C = min(chroma, min(kDark * L, kLight * (1 - L)))
            return oklch(L, C, hue)
        }

        private fun solid(): Int {
            var l0 = if (free != null || page == null) free ?: 0.6 else {
                var l = if (pageDark) 0.62 else 0.6
                if (abs(l - pageL) < 0.15) l = if (pageL >= 0.5) pageL - 0.15 else pageL + 0.15
                l
            }
            l0 += shift
            val fill = oklch(l0, chroma, hue)
            val ink = best(inks.ifEmpty { listOf(WHITE, NEAR_BLACK) }, fill)
            if (score(ink, fill) >= level) return fill
            val end = if (lch(ink)[0] > l0) 0.0 else 1.0
            fun reads(l: Double) = score(ink, oklch(l, chroma, hue)) >= level
            if (!reads(end)) return oklch(end, chroma, hue)
            var lo = l0
            var hi = end
            repeat(20) {
                val mid = (lo + hi) / 2
                if (reads(mid)) hi = mid else lo = mid
            }
            return oklch(hi, chroma, hue)
        }
    }

    private fun best(inks: List<Int>, bg: Int): Int {
        var pick = inks[0]
        var top = score(pick, bg)
        for (c in inks.drop(1)) {
            val s = score(c, bg)
            if (s > top) { top = s; pick = c }
        }
        return pick
    }

    companion object {
        private const val WHITE = 0xffffff
        private const val NEAR_BLACK = 0x1f1f1f
        private const val GOLDEN = 0x9e3779b9.toInt()

        fun parse(hex: String): Int {
            var h = hex.trim().removePrefix("#")
            if (h.length == 3) h = "${h[0]}${h[0]}${h[1]}${h[1]}${h[2]}${h[2]}"
            require(h.length == 6) { "gulal: not a colour: $hex" }
            return h.toInt(16)
        }

        fun hexOf(c: Int) = "#%06x".format(c and 0xffffff)

        /** Lightness kept off the ends: linear in the middle, easing towards 0.10 and 0.98. */
        fun soft(t: Double): Double = when {
            t < 0.3 -> 0.1 + 0.2 * kotlin.math.exp((t - 0.3) / 0.2)
            t > 0.88 -> 0.98 - 0.1 * kotlin.math.exp((0.88 - t) / 0.1)
            else -> t
        }

        /** Two colours mixed in OKLab at t (0 is a, 1 is b), fitted to sRGB as oklch() does. */
        fun mix(a: Int, b: Int, t: Double): Int {
            val k = min(1.0, max(0.0, t))
            fun lab(c: Int): DoubleArray {
                val p = lch(c)
                val r = p[2] * Math.PI / 180
                return doubleArrayOf(p[0], p[1] * cos(r), p[1] * sin(r))
            }
            val p = lab(a)
            val q = lab(b)
            val L = p[0] + (q[0] - p[0]) * k
            val A = p[1] + (q[1] - p[1]) * k
            val B = p[2] + (q[2] - p[2]) * k
            val C = sqrt(A * A + B * B)
            var H = if (C < 1e-4) 0.0 else atan2(B, A) * 180 / Math.PI
            if (H < 0) H += 360
            return oklch(L, C, H)
        }

        /** FNV-1a over the UTF-8 bytes (and one extra byte when given), then murmur3's finaliser. */
        fun hash(text: String, extra: Int? = null): Int {
            var h = 0x811c9dc5.toInt()
            for (b in text.toByteArray(Charsets.UTF_8)) h = (h xor (b.toInt() and 0xff)) * 0x01000193
            if (extra != null) h = (h xor extra) * 0x01000193
            return fmix(h)
        }

        fun fmix(x: Int): Int {
            var z = x
            z = (z xor (z ushr 16)) * 0x85ebca6b.toInt()
            z = (z xor (z ushr 13)) * 0xc2b2ae35.toInt()
            return z xor (z ushr 16)
        }

        fun unit(h: Int) = (h.toLong() and 0xffffffffL) / 4294967296.0

        fun wrap(h: Double): Double {
            val x = h % 360
            return if (x < 0) x + 360 else x
        }

        fun toLinear(v8: Int): Double {
            val v = v8 / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }

        fun fromLinear(v: Double): Int {
            val x = min(1.0, max(0.0, v))
            val s = if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - 0.055
            return floor(s * 255 + 0.5).toInt()
        }

        /** OKLab of linear sRGB: [L, a, b]. */
        fun oklab(r: Double, g: Double, b: Double): DoubleArray {
            val l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            return doubleArrayOf(
                0.2104542553 * l + 0.793617785 * m - 0.0040720420 * s,
                1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s,
            )
        }

        /** Linear sRGB of OKLab, unclamped: [r, g, b]. */
        fun linearOf(L: Double, a: Double, b: Double): DoubleArray {
            val l_ = L + 0.3963377774 * a + 0.2158037573 * b
            val m_ = L - 0.1055613458 * a - 0.0638541728 * b
            val s_ = L - 0.0894841775 * a - 1.291485548 * b
            val l = l_ * l_ * l_
            val m = m_ * m_ * m_
            val s = s_ * s_ * s_
            return doubleArrayOf(
                4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
                -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
                -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
            )
        }

        /** OKLCH of an 8-bit colour: [L, C, H]; a colour with almost no chroma has hue 0. */
        fun lch(c: Int): DoubleArray {
            val p = oklab(toLinear(c shr 16 and 0xff), toLinear(c shr 8 and 0xff), toLinear(c and 0xff))
            val C = sqrt(p[1] * p[1] + p[2] * p[2])
            if (C < 1e-4) return doubleArrayOf(p[0], C, 0.0)
            var H = atan2(p[2], p[1]) * 180 / Math.PI
            if (H < 0) H += 360
            return doubleArrayOf(p[0], C, H)
        }

        private fun linearLch(L: Double, C: Double, H: Double): DoubleArray {
            val hr = H * Math.PI / 180
            return linearOf(L, C * cos(hr), C * sin(hr))
        }

        private fun inGamut(v: DoubleArray) = v.all { it >= -1e-4 && it <= 1 + 1e-4 }

        /** An OKLCH colour as 0xRRGGBB: lightness and hue kept, chroma lowered until it fits. */
        fun oklch(L0: Double, C0: Double, H: Double): Int {
            val L = min(1.0, max(0.0, L0))
            val C = max(0.0, C0)
            var v = linearLch(L, C, H)
            if (!inGamut(v)) {
                var lo = 0.0
                var hi = C
                repeat(16) {
                    val mid = (lo + hi) / 2
                    if (inGamut(linearLch(L, mid, H))) lo = mid else hi = mid
                }
                v = linearLch(L, lo, H)
            }
            return (fromLinear(v[0]) shl 16) or (fromLinear(v[1]) shl 8) or fromLinear(v[2])
        }

        private fun apcaY(c: Int): Double {
            var y = 0.2126729 * ((c shr 16 and 0xff) / 255.0).pow(2.4) +
                0.7151522 * ((c shr 8 and 0xff) / 255.0).pow(2.4) +
                0.072175 * ((c and 0xff) / 255.0).pow(2.4)
            if (y < 0.022) y += (0.022 - y).pow(1.414)
            return y
        }

        /** APCA 0.0.98G lightness contrast of text on a background, as a magnitude. */
        fun apca(text: Int, bg: Int): Double {
            val t = apcaY(text)
            val b = apcaY(bg)
            if (b > t) {
                val s = (b.pow(0.56) - t.pow(0.57)) * 1.14
                return if (s < 0.1) 0.0 else (s - 0.027) * 100
            }
            val s = (b.pow(0.65) - t.pow(0.62)) * 1.14
            return if (s > -0.1) 0.0 else -(s + 0.027) * 100
        }

        fun wcag2(a: Int, b: Int): Double {
            fun y(c: Int) = 0.2126 * toLinear(c shr 16 and 0xff) + 0.7152 * toLinear(c shr 8 and 0xff) + 0.0722 * toLinear(c and 0xff)
            val x = y(a)
            val z = y(b)
            return (max(x, z) + 0.05) / (min(x, z) + 0.05)
        }
    }
}
