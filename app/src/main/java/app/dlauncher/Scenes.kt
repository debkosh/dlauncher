package app.dlauncher

import kotlin.math.max
import kotlin.math.min

/** What scenes (Drawing) need of colour maths, and finishing a picture, on plain pixels. */
object Scenes {
    /** An OKLab colour. */
    class Ok(val L: Double, val a: Double, val b: Double) {
        fun mix(o: Ok, t: Double) = Ok(L + (o.L - L) * t, a + (o.a - a) * t, b + (o.b - b) * t)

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
            fun of(rgb: Int): Ok = Gulal.oklab(
                Gulal.toLinear(rgb shr 16 and 0xff), Gulal.toLinear(rgb shr 8 and 0xff), Gulal.toLinear(rgb and 0xff),
            ).let { Ok(it[0], it[1], it[2]) }

            private fun enc(v: Double): Float {
                val x = min(1.0, max(0.0, v))
                return (if (x <= 0.0031308) 12.92 * x else 1.055 * Math.pow(x, 1 / 2.4) - 0.055).toFloat()
            }
        }
    }

    // Finishing a scene: brightness, dim, then blur. Any other wallpaper is dimmed by home's own
    // scrim (HomeActivity.backdrop) and is never blurred.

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
}
