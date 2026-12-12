package app.dlauncher

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The drawing kit under wallpaper scenes (docs/ux/wallpapers.md): scene files (SceneFile) turn
 * into these layers, which fill an ARGB IntArray, so the same code runs on the phone
 * (Bitmap.setPixels) and in JVM tests. Colours come in already chosen by gulal.
 *
 * Drawing is a small vector rasteriser that works one row at a time: every layer adds itself to
 * a float row, so gradients never band, and the row is dithered to 8 bits at the end.
 */
object Scenes {
    // ---------------------------------------------------------------------------------------
    // Colour: OKLab in, gamma-encoded sRGB floats out.

    class Ok(val L: Double, val a: Double, val b: Double) {
        fun mix(o: Ok, t: Double) = Ok(L + (o.L - L) * t, a + (o.a - a) * t, b + (o.b - b) * t)
        val C get() = sqrt(a * a + b * b)
        val H get() = Gulal.wrap(Math.toDegrees(kotlin.math.atan2(b, a)))
        fun withL(l: Double) = Ok(l, a, b)
        fun chroma(k: Double) = Ok(L, a * k, b * k)

        /** Gamma-encoded sRGB, 0..1, chroma lowered to fit. */
        fun rgb(): FloatArray {
            var v = Gulal.linearOf(L, a, b)
            if (v.any { it < -1e-4 || it > 1 + 1e-4 }) {
                var lo = 0.0
                var hi = 1.0
                repeat(16) {
                    val m = (lo + hi) / 2
                    val t = Gulal.linearOf(L, a * m, b * m)
                    if (t.all { it >= -1e-4 && it <= 1 + 1e-4 }) lo = m else hi = m
                }
                v = Gulal.linearOf(L, a * lo, b * lo)
            }
            return FloatArray(3) { enc(v[it]) }
        }

        companion object {
            fun lch(L: Double, C: Double, H: Double): Ok {
                val r = Math.toRadians(H)
                return Ok(L, C * cos(r), C * sin(r))
            }

            fun of(rgb: Int): Ok = Gulal.oklab(
                Gulal.toLinear(rgb shr 16 and 0xff), Gulal.toLinear(rgb shr 8 and 0xff), Gulal.toLinear(rgb and 0xff),
            ).let { Ok(it[0], it[1], it[2]) }

            private fun enc(v: Double): Float {
                val x = min(1.0, max(0.0, v))
                return (if (x <= 0.0031308) 12.92 * x else 1.055 * Math.pow(x, 1 / 2.4) - 0.055).toFloat()
            }
        }
    }

    /** SplitMix32 over the seed: the scene's own randomness, separate from the palette's. */
    class Rng(seed: Int) {
        private var s = seed
        fun next(): Double {
            s += 0x9e3779b9.toInt()
            return Gulal.unit(Gulal.fmix(s))
        }

        fun range(a: Double, b: Double) = a + (b - a) * next()
        fun int(n: Int) = (next() * n).toInt()
        val key = Gulal.fmix(seed xor 0x5bd1e995)
    }

    // ---------------------------------------------------------------------------------------
    // Noise.

    private fun lattice(key: Int, i: Int) = Gulal.unit(Gulal.fmix(key + i * 0x27d4eb2d))

    /** Smooth value noise in 0..1, periodic every `period` units when given. */
    fun noise(key: Int, x: Double, period: Int = 0): Double {
        val i = floor(x).toInt()
        val f = x - i
        val u = f * f * f * (f * (f * 6 - 15) + 10)
        val a = if (period > 0) Math.floorMod(i, period) else i
        val b = if (period > 0) Math.floorMod(i + 1, period) else i + 1
        return lattice(key, a) + (lattice(key, b) - lattice(key, a)) * u
    }

    fun fbm(key: Int, x: Double, octaves: Int, gain: Double = 0.5, period: Int = 0): Double {
        var sum = 0.0
        var amp = 1.0
        var norm = 0.0
        var f = 1.0
        for (o in 0 until octaves) {
            sum += amp * noise(key + o * 1013, x * f, if (period > 0) (period * f).toInt() else 0)
            norm += amp
            amp *= gain
            f *= 2
        }
        return sum / norm
    }

    // ---------------------------------------------------------------------------------------
    // Layers: each composites itself onto one row of gamma sRGB floats.

    abstract class Layer {
        abstract fun row(y: Int, buf: FloatArray, w: Int)
    }

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    private fun put(buf: FloatArray, x: Int, c: FloatArray, a: Float) {
        val i = x * 3
        buf[i] += (c[0] - buf[i]) * a
        buf[i + 1] += (c[1] - buf[i + 1]) * a
        buf[i + 2] += (c[2] - buf[i + 2]) * a
    }

    /** A vertical gradient through OKLab stops at fractions of the height. */
    class Gradient(h: Int, stops: List<Pair<Double, Ok>>) : Layer() {
        private val rows = Array(h) { y ->
            val t = (y + 0.5) / h
            val k = stops.indexOfLast { it.first <= t }.coerceAtLeast(0)
            val a = stops[k]
            val b = stops.getOrElse(k + 1) { a }
            val f = if (b.first > a.first) ((t - a.first) / (b.first - a.first)).coerceIn(0.0, 1.0) else 0.0
            val s = f * f * (3 - 2 * f)
            a.second.mix(b.second, s).rgb()
        }

        override fun row(y: Int, buf: FloatArray, w: Int) {
            val c = rows[y]
            for (x in 0 until w) {
                buf[x * 3] = c[0]; buf[x * 3 + 1] = c[1]; buf[x * 3 + 2] = c[2]
            }
        }
    }

    /** A soft light: colour blended in by strength × a gaussian of distance. */
    class Glow(val cx: Float, val cy: Float, val r: Float, col: Ok, val strength: Float) : Layer() {
        private val c = col.rgb()
        override fun row(y: Int, buf: FloatArray, w: Int) {
            val dy = y + 0.5f - cy
            if (abs(dy) > r * 3) return
            val x0 = max(0, (cx - r * 3).toInt())
            val x1 = min(w, (cx + r * 3).toInt() + 1)
            for (x in x0 until x1) {
                val dx = x + 0.5f - cx
                val d2 = (dx * dx + dy * dy) / (r * r)
                put(buf, x, c, strength * exp(-d2))
            }
        }
    }

    /**
     * Land: everything below the curve `top`. The colour is `base` at the crest and turns to
     * `mist` lower down, over `depth` pixels, as haze settles in the valleys; `shadow` darkens
     * what lies just above the crest, as paper cut-outs cast on the layer behind.
     */
    class Ridge(
        val top: FloatArray, base: Ok, mist: Ok, val depth: Float,
        val shadow: Float = 0f, val shadowLen: Float = 0f,
        /** When set, the land is `rim` near the crest on the side away from (sx, sy), as a dune's slip face. */
        rim: Ok? = null, val sx: Int = 0, val sy: Float = 0f,
        /** When set, mist rises from this line down instead of following the crest, as valley fog does. */
        val mistY: Float = Float.NaN,
    ) : Layer() {
        private val b = base.rgb()
        private val m = mist.rgb()
        private val l = rim?.rgb()
        private val slope = FloatArray(top.size) { x ->
            val a = top[max(0, x - 1)]
            val c = top[min(top.size - 1, x + 1)]
            (c - a) / 2
        }
        private val minTop = (top.minOrNull() ?: 0f) - shadowLen - 2
        private val col = FloatArray(3)

        override fun row(y: Int, buf: FloatArray, w: Int) {
            val fy = y + 0.5f
            if (fy < minTop) return
            for (x in 0 until w) {
                val s = slope[x]
                val d = (fy - top[x]) / sqrt(1 + s * s)
                if (d < -0.5f) {
                    if (shadow > 0 && d > -shadowLen) {
                        val t = 1 + d / shadowLen
                        val a = shadow * t * t
                        val i = x * 3
                        buf[i] *= 1 - a; buf[i + 1] *= 1 - a; buf[i + 2] *= 1 - a
                    }
                    continue
                }
                val cov = (d + 0.5f).coerceAtMost(1f)
                val t = if (mistY.isNaN()) smooth(0f, depth, fy - top[x]) else smooth(mistY, mistY + depth, fy)
                col[0] = b[0] + (m[0] - b[0]) * t
                col[1] = b[1] + (m[1] - b[1]) * t
                col[2] = b[2] + (m[2] - b[2]) * t
                if (l != null) {
                    // in the land but not in the land moved by (sx, sy): the shaded rim
                    val k = (0.5f - (fy - sy - top[(x - sx).coerceIn(0, top.size - 1)])).coerceIn(0f, 1f) * (1 - t * 0.6f)
                    col[0] += (l[0] - col[0]) * k
                    col[1] += (l[1] - col[1]) * k
                    col[2] += (l[2] - col[2]) * k
                }
                put(buf, x, col, cov)
            }
        }
    }

    /** Fills for shapes. */
    abstract class Fill {
        abstract fun at(x: Float, y: Float, out: FloatArray)
    }

    class Flat(c: Ok) : Fill() {
        private val c = c.rgb()
        override fun at(x: Float, y: Float, out: FloatArray) {
            out[0] = c[0]; out[1] = c[1]; out[2] = c[2]
        }
    }

    /** `lit` inside a second shape (the first, moved towards the light), `shade` outside it. */
    class Inner(val sdf: (Float, Float) -> Float, lit: Ok, shade: Ok) : Fill() {
        private val a = lit.rgb()
        private val b = shade.rgb()
        override fun at(x: Float, y: Float, out: FloatArray) {
            val t = (sdf(x, y) + 0.5f).coerceIn(0f, 1f)
            for (i in 0..2) out[i] = a[i] + (b[i] - a[i]) * t
        }
    }

    class VFade(val y0: Float, val y1: Float, top: Ok, bottom: Ok) : Fill() {
        private val a = top.rgb()
        private val b = bottom.rgb()
        override fun at(x: Float, y: Float, out: FloatArray) {
            val t = ((y - y0) / (y1 - y0)).coerceIn(0f, 1f)
            for (i in 0..2) out[i] = a[i] + (b[i] - a[i]) * t
        }
    }

    class Shape(
        val x0: Float, val y0: Float, val x1: Float, val y1: Float,
        val fill: Fill, val alpha: Float = 1f, val soft: Float = 0.5f,
        val sdf: (Float, Float) -> Float,
    )

    /** Shapes with signed distances, edges antialiased (or soft, for clouds and glows). */
    class Shapes(val list: List<Shape>) : Layer() {
        private val col = FloatArray(3)
        private val top = list.minOfOrNull { it.y0 - it.soft } ?: 0f
        private val bottom = list.maxOfOrNull { it.y1 + it.soft } ?: 0f
        override fun row(y: Int, buf: FloatArray, w: Int) {
            val fy = y + 0.5f
            if (fy < top || fy > bottom) return
            for (s in list) {
                if (fy < s.y0 - s.soft || fy > s.y1 + s.soft) continue
                val x0 = max(0, floor(s.x0 - s.soft).toInt())
                val x1 = min(w, (s.x1 + s.soft).toInt() + 1)
                for (x in x0 until x1) {
                    val fx = x + 0.5f
                    val d = s.sdf(fx, fy)
                    if (d > s.soft) continue
                    val cov = if (s.soft <= 0.5f) (0.5f - d).coerceIn(0f, 1f) else smooth(s.soft, -s.soft, d)
                    if (cov <= 0f) continue
                    s.fill.at(fx, fy, col)
                    put(buf, x, col, cov * s.alpha)
                }
            }
        }
    }

    /** Water: rows below `axis` show the layers above it mirrored, rippled and tinted. */
    class Mirror(val axis: Float, val from: Int, val to: Int, val sources: List<Layer>, tint: Ok, val tintK: Float, val ripple: Float, val key: Int) : Layer() {
        private val t = tint.rgb()
        private var tmp = FloatArray(0)
        override fun row(y: Int, buf: FloatArray, w: Int) {
            if (y < from || y >= to) return
            if (tmp.size != buf.size) tmp = FloatArray(buf.size)
            val depth = (y - axis) / (to - axis)
            val my = (2 * axis - y - 1).toInt().coerceAtLeast(0)
            for (s in sources) s.row(my, tmp, w)
            // ripple: the mirrored row is shifted sideways, more further down
            val shift = ((noise(key, y * 0.35) - 0.5) * ripple * (0.3f + depth)).toFloat()
            val k = tintK + (1 - tintK) * min(1f, depth * 1.6f)
            for (x in 0 until w) {
                val sx = (x + shift).toInt().coerceIn(0, w - 1) * 3
                val i = x * 3
                buf[i] = tmp[sx] + (t[0] - tmp[sx]) * k
                buf[i + 1] = tmp[sx + 1] + (t[1] - tmp[sx + 1]) * k
                buf[i + 2] = tmp[sx + 2] + (t[2] - tmp[sx + 2]) * k
            }
        }
    }

    /** Fine paper grain and dithering, so gradients never band. */
    fun render(layers: List<Layer>, px: IntArray, w: Int, h: Int, seed: Int, grain: Float) {
        val buf = FloatArray(w * 3)
        val n = FloatArray(w)
        for (y in 0 until h) {
            for (l in layers) l.row(y, buf, w)
            grainRow(seed, y, grain, n)
            val o = y * w
            for (x in 0 until w) px[o + x] = argb(buf, x, n[x], 1f)
        }
    }

    /**
     * Layers that lie over others, drawn on their own with their transparency, so they can go
     * over something drawn separately: once on black and once on white, the difference is how
     * much shows through. Exact for every layer here, since each blends towards its own colour.
     * Grain is added as in [render], so over the same background the result matches it.
     */
    fun renderOver(layers: List<Layer>, px: IntArray, w: Int, h: Int, seed: Int, grain: Float, rows: IntRange = 0 until h) {
        val black = FloatArray(w * 3)
        val white = FloatArray(w * 3)
        val n = FloatArray(w)
        val c = FloatArray(3)
        for (y in rows) {
            black.fill(0f); white.fill(1f)
            for (l in layers) { l.row(y, black, w); l.row(y, white, w) }
            grainRow(seed, y, grain, n)
            val o = (y - rows.first) * w
            for (x in 0 until w) {
                val i = x * 3
                val a = 1f - ((white[i] - black[i]) + (white[i + 1] - black[i + 1]) + (white[i + 2] - black[i + 2])) / 3f
                if (a < 0.5f / 255) { px[o + x] = 0; continue }
                // on black the colour shows times its cover: divide it out
                c[0] = black[i] / a; c[1] = black[i + 1] / a; c[2] = black[i + 2] / a
                px[o + x] = argb(c, 0, n[x], a)
            }
        }
    }

    private fun grainRow(seed: Int, y: Int, grain: Float, n: FloatArray) {
        var hsh = Gulal.fmix(seed + y * 0x632be5ab)
        for (x in n.indices) {
            hsh = hsh * 1664525 + 1013904223
            val n1 = ((hsh ushr 8) and 0xffff) / 65536f
            val n2 = ((hsh ushr 24) and 0xff) / 256f
            n[x] = (n1 + n2 - 1f) * grain // triangular: dithering, or film grain when larger
        }
    }

    private fun argb(buf: FloatArray, x: Int, n: Float, a: Float): Int {
        val i = x * 3
        val r = (buf[i] * 255f + n + 0.5f).toInt().coerceIn(0, 255)
        val g = (buf[i + 1] * 255f + n + 0.5f).toInt().coerceIn(0, 255)
        val b = (buf[i + 2] * 255f + n + 0.5f).toInt().coerceIn(0, 255)
        return ((a * 255f + 0.5f).toInt().coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
    }

    // ---------------------------------------------------------------------------------------
    // Finishing, for our scenes and for photos alike: dim, then blur.

    /**
     * Brightness: scales every colour's OKLab lightness by `k`, keeping its hue. Lightness is the
     * cube root of linear light, so this is linear light times k³ on each channel, a table lookup;
     * chroma follows lightness, as in less light rather than grey over the top. Alpha is kept.
     */
    fun expose(px: IntArray, k: Float) {
        if (k == 1f) return
        val gain = k.toDouble() * k * k
        val lut = IntArray(256) { v ->
            val c = v / 255.0
            val lin = (if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)) * gain
            val e = if (lin <= 0.0031308) 12.92 * lin else 1.055 * Math.pow(lin, 1 / 2.4) - 0.055
            (e * 255 + 0.5).toInt().coerceIn(0, 255)
        }
        for (i in px.indices) {
            val c = px[i]
            px[i] = (c and 0xff000000.toInt()) or (lut[(c shr 16) and 0xff] shl 16) or (lut[(c shr 8) and 0xff] shl 8) or lut[c and 0xff]
        }
    }

    /** Darkens towards black by `amount` (0..1). */
    fun dim(px: IntArray, amount: Float) {
        if (amount <= 0f) return
        val k = 1 - amount
        for (i in px.indices) {
            val c = px[i]
            px[i] = (c and 0xff000000.toInt()) or ((((c shr 16) and 0xff) * k).toInt() shl 16) or
                ((((c shr 8) and 0xff) * k).toInt() shl 8) or ((c and 0xff) * k).toInt()
        }
    }

    /** A soft blur: three box passes each way, `radius` pixels, close to a gaussian. */
    fun blur(px: IntArray, w: Int, h: Int, radius: Int) {
        if (radius < 1) return
        val tmp = IntArray(px.size)
        repeat(3) {
            boxPass(px, tmp, w, h, radius, true)
            boxPass(tmp, px, w, h, radius, false)
        }
    }

    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, across: Boolean) {
        val lines = if (across) h else w
        val len = if (across) w else h
        val stride = if (across) 1 else w
        val n = 2 * r + 1
        for (l in 0 until lines) {
            val o = if (across) l * w else l
            var sr = 0; var sg = 0; var sb = 0
            for (k in -r..r) {
                val c = src[o + k.coerceIn(0, len - 1) * stride]
                sr += (c shr 16) and 0xff; sg += (c shr 8) and 0xff; sb += c and 0xff
            }
            for (i in 0 until len) {
                dst[o + i * stride] = (0xff shl 24) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
                val out = src[o + (i - r).coerceIn(0, len - 1) * stride]
                val inn = src[o + (i + r + 1).coerceIn(0, len - 1) * stride]
                sr += ((inn shr 16) and 0xff) - ((out shr 16) and 0xff)
                sg += ((inn shr 8) and 0xff) - ((out shr 8) and 0xff)
                sb += (inn and 0xff) - (out and 0xff)
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Shape helpers: signed distances.

    fun circle(cx: Float, cy: Float, r: Float) = { x: Float, y: Float ->
        val dx = x - cx
        val dy = y - cy
        sqrt(dx * dx + dy * dy) - r
    }

    fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float) = { x: Float, y: Float ->
        val dx = (x - cx) / rx
        val dy = (y - cy) / ry
        (sqrt(dx * dx + dy * dy) - 1) * min(rx, ry)
    }

    /** Union of circles (x, y, r triples). */
    fun blob(c: FloatArray) = { x: Float, y: Float ->
        var d = Float.MAX_VALUE
        var i = 0
        while (i < c.size) {
            val dx = x - c[i]
            val dy = y - c[i + 1]
            d = min(d, sqrt(dx * dx + dy * dy) - c[i + 2])
            i += 3
        }
        d
    }

    /** A simple polygon (x, y pairs). */
    fun polygon(p: FloatArray) = { x: Float, y: Float ->
        val n = p.size / 2
        var d = Float.MAX_VALUE
        var s = 1f
        var j = n - 1
        for (i in 0 until n) {
            val ax = p[i * 2]
            val ay = p[i * 2 + 1]
            val bx = p[j * 2]
            val by = p[j * 2 + 1]
            val ex = bx - ax
            val ey = by - ay
            val wx = x - ax
            val wy = y - ay
            val t = ((wx * ex + wy * ey) / (ex * ex + ey * ey)).coerceIn(0f, 1f)
            val qx = wx - ex * t
            val qy = wy - ey * t
            d = min(d, qx * qx + qy * qy)
            val c1 = y >= ay
            val c2 = y < by
            val c3 = ex * wy > ey * wx
            if ((c1 && c2 && c3) || (!c1 && !c2 && !c3)) s = -s
            j = i
        }
        s * sqrt(d)
    }

    fun bbox(c: FloatArray, stride: Int = 3): FloatArray {
        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        var i = 0
        while (i < c.size) {
            val r = if (stride == 3) c[i + 2] else 0f
            x0 = min(x0, c[i] - r); x1 = max(x1, c[i] + r)
            y0 = min(y0, c[i + 1] - r); y1 = max(y1, c[i + 1] + r)
            i += stride
        }
        return floatArrayOf(x0, y0, x1, y1)
    }

    /** A curve across the width: base ± amp of fractal noise, `scale` pixels per feature. */
    fun curve(w: Int, key: Int, base: Float, amp: Float, scale: Float, octaves: Int = 5, gain: Double = 0.5, ridged: Boolean = false, period: Int = 0) =
        FloatArray(w) { x ->
            var n = fbm(key, x / scale.toDouble(), octaves, gain, period)
            if (ridged) n = 1 - abs(n * 2 - 1)
            base - amp * ((n - 0.5) * 2).toFloat()
        }

    // ---------------------------------------------------------------------------------------
    // Fields: smooth things worked out on a coarse grid and blended up to every pixel.

    fun noise2(key: Int, x: Double, y: Double): Double {
        val i = floor(x).toInt()
        val j = floor(y).toInt()
        val fx = x - i
        val fy = y - j
        val ux = fx * fx * fx * (fx * (fx * 6 - 15) + 10)
        val uy = fy * fy * fy * (fy * (fy * 6 - 15) + 10)
        fun l(a: Int, b: Int) = Gulal.unit(Gulal.fmix(key + a * 0x27d4eb2d + b * 0x165667b1))
        val a = l(i, j) + (l(i + 1, j) - l(i, j)) * ux
        val b = l(i, j + 1) + (l(i + 1, j + 1) - l(i, j + 1)) * ux
        return a + (b - a) * uy
    }

    /** Gradient (Perlin) noise in about 0..1: no grid-aligned edges, so level lines run freely. */
    fun perlin2(key: Int, x: Double, y: Double): Double {
        val i = floor(x).toInt()
        val j = floor(y).toInt()
        val fx = x - i
        val fy = y - j
        fun dot(a: Int, b: Int, dx: Double, dy: Double): Double {
            val ang = Gulal.unit(Gulal.fmix(key + a * 0x27d4eb2d + b * 0x165667b1)) * 2 * Math.PI
            return cos(ang) * dx + sin(ang) * dy
        }
        val ux = fx * fx * fx * (fx * (fx * 6 - 15) + 10)
        val uy = fy * fy * fy * (fy * (fy * 6 - 15) + 10)
        val a = dot(i, j, fx, fy) + (dot(i + 1, j, fx - 1, fy) - dot(i, j, fx, fy)) * ux
        val b = dot(i, j + 1, fx, fy - 1) + (dot(i + 1, j + 1, fx - 1, fy - 1) - dot(i, j + 1, fx, fy - 1)) * ux
        return 0.5 + (a + (b - a) * uy) * 0.7
    }

    fun fbm2(key: Int, x: Double, y: Double, octaves: Int, gain: Double = 0.5): Double {
        var sum = 0.0
        var amp = 1.0
        var norm = 0.0
        var f = 1.0
        for (o in 0 until octaves) {
            sum += amp * noise2(key + o * 1013, x * f, y * f)
            norm += amp
            amp *= gain
            f *= 2
        }
        return sum / norm
    }

    /** A colour field: `fn` fills rgb at grid points `step` pixels apart; pixels blend between them. */
    class Field(w: Int, h: Int, private val step: Int, fn: (Float, Float, FloatArray) -> Unit) : Layer() {
        private val gw = w / step + 2
        private val gh = h / step + 2
        private val g = FloatArray(gw * gh * 3)

        init {
            val c = FloatArray(3)
            for (j in 0 until gh) for (i in 0 until gw) {
                fn(i * step.toFloat(), j * step.toFloat(), c)
                val k = (j * gw + i) * 3
                g[k] = c[0]; g[k + 1] = c[1]; g[k + 2] = c[2]
            }
        }

        override fun row(y: Int, buf: FloatArray, w: Int) {
            val fy = y.toFloat() / step
            val j = fy.toInt()
            val ty = fy - j
            for (x in 0 until w) {
                val fx = x.toFloat() / step
                val i = fx.toInt()
                val tx = fx - i
                val k00 = (j * gw + i) * 3
                val k10 = k00 + 3
                val k01 = k00 + gw * 3
                val k11 = k01 + 3
                for (c in 0..2) {
                    val a = g[k00 + c] + (g[k10 + c] - g[k00 + c]) * tx
                    val b = g[k01 + c] + (g[k11 + c] - g[k01 + c]) * tx
                    buf[x * 3 + c] = a + (b - a) * ty
                }
            }
        }
    }

    /** Lines where a smooth scalar field crosses each level: a topographic map. */
    class Contours(w: Int, h: Int, private val step: Int, private val levels: Float, private val width: Float, line: Ok, private val alpha: Float, f: (Float, Float) -> Float) : Layer() {
        private val gw = w / step + 2
        private val gh = h / step + 2
        private val g = FloatArray(gw * gh) { f((it % gw) * step.toFloat(), (it / gw) * step.toFloat()) * levels }
        private val c = line.rgb()

        override fun row(y: Int, buf: FloatArray, w: Int) {
            val fy = y.toFloat() / step
            val j = fy.toInt()
            val ty = fy - j
            for (x in 0 until w) {
                val fx = x.toFloat() / step
                val i = fx.toInt()
                val tx = fx - i
                val k = j * gw + i
                val a = g[k] + (g[k + 1] - g[k]) * tx
                val b = g[k + gw] + (g[k + gw + 1] - g[k + gw]) * tx
                val v = a + (b - a) * ty
                // the field's slope per pixel, from the cell's corners
                val dx = ((g[k + 1] - g[k]) * (1 - ty) + (g[k + gw + 1] - g[k + gw]) * ty) / step
                val dy = (b - a) / step
                val grad = sqrt(dx * dx + dy * dy) + 1e-6f
                val e = abs(v - Math.round(v))
                val d = e / grad // pixels to the nearest level
                val cov = (width / 2 + 0.5f - d).coerceIn(0f, 1f)
                if (cov > 0) put(buf, x, c, cov * alpha)
            }
        }
    }
}
