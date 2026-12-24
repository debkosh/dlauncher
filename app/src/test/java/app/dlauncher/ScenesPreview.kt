package app.dlauncher

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import org.junit.Assume.assumeTrue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the scene files to PNGs for looking at, only when SCENES_PREVIEW names a folder:
 * SCENES_PREVIEW=/some/dir ./gradlew :app:testDebugUnitTest --tests app.dlauncher.ScenesPreview --rerun
 * Optional: SCENES (comma-separated scene ids, the file names without .json), SCENES_SEEDS,
 * SCENES_DIM, SCENES_BLUR.
 *
 * Per scene and seed, `<scene>-<seed>.png`: the home screen (the middle of the picture) with icons
 * on top, through a day in the light scheme and a night in the dark one; and
 * `<scene>-<seed>-wide.png`: the whole picture. `gallery.png` puts every scene's noon and late
 * night side by side.
 * Prints the APCA of white and of near-black labels on each, as home-quick.md's ink rule needs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class ScenesPreview {
    private val zone = java.util.TimeZone.getTimeZone("Asia/Kolkata")

    /** 2026-12-10 at `hour` local, moved by `days`, for the moon's phase. */
    private fun at(hour: Double, days: Double = 0.0): Long {
        val c = java.util.Calendar.getInstance(zone).apply { clear(); set(2026, 11, 10, hour.toInt(), ((hour % 1) * 60).toInt()) }
        return c.timeInMillis + (days * 86_400_000).toLong()
    }

    @Test
    fun preview() {
        val dir = System.getenv("SCENES_PREVIEW")
        assumeTrue(dir != null)
        val out = File(dir!!).apply { mkdirs() }
        val files = SceneLibrary.NAMES.keys.filter { System.getenv("SCENES")?.split(",")?.contains(it) ?: true }
            .map { Drawing(File("src/main/assets/scenes/$it.json").readText()) }
        val seeds = System.getenv("SCENES_SEEDS")?.split(",") ?: listOf(Drawing.SEED)
        val sw = 540
        val h = 1170
        val w = sw * Painter.SCREENS
        val dp = sw / 411f
        // a day in light, a night in dark: (hour, days ahead for the moon, dark)
        val frames = listOf(Triple(7.5, 0.0, false), Triple(12.5, 0.0, false), Triple(17.0, 0.0, false),
            Triple(21.0, 6.0, true), Triple(23.0, 12.0, true), Triple(3.0, 19.0, true))
        val gallery = ArrayList<IntArray>()
        for (f in files) for (seed in seeds) {
            val tiles = ArrayList<IntArray>()
            val strips = ArrayList<IntArray>()
            for ((hour, days, dark) in frames) {
                val sky = Sky(at(hour, days), zone)
                val look = Look.of(f, seed)
                val fin = Finish(System.getenv("SCENES_DIM")?.toDouble() ?: 0.0, System.getenv("SCENES_BLUR")?.toDouble() ?: 0.0)
                val t0 = System.nanoTime()
                val b = Painter.paint(f, look, w, h, dark, sky, fin = fin)
                val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
                val ms = (System.nanoTime() - t0) / 1_000_000
                val mid = crop(px, w, h, (w - sw) / 2, sw)
                val (white, ink) = labels(mid, sw, h, dp)
                println("%-9s %-6s %5.1fh moon %.2f %-5s %4dms | white labels Lc min %3.0f median %3.0f | dark labels min %3.0f median %3.0f".format(
                    f.id, seed, hour, sky.moonPhase, if (dark) "dark" else "light", ms, white.min(), white.sorted()[white.size / 2], ink.min(), ink.sorted()[ink.size / 2]))
                if (hour == 12.5 || hour == 23.0) gallery += shrink(mid, sw, h, 2)
                overlay(mid, sw, h, dp)
                tiles += shrink(mid, sw, h, 2)
                val small = shrink(px, w, h, 3)
                for (y in 0 until h / 3) for (k in 1 until Painter.SCREENS) small[y * (w / 3) + k * sw / 3] = 0xff202124.toInt()
                strips += small
            }
            sheet(File(out, "${f.id}-$seed.png"), tiles, sw / 2, h / 2, 3)
            sheet(File(out, "${f.id}-$seed-wide.png"), strips, w / 3, h / 3, 1)
        }
        sheet(File(out, "gallery.png"), gallery, sw / 2, h / 2, 6)
    }

    private fun sheet(f: File, tiles: List<IntArray>, tw: Int, th: Int, cols: Int) {
        val gap = 10
        val rows = (tiles.size + cols - 1) / cols
        val shW = cols * (tw + gap) + gap
        val shH = rows * (th + gap) + gap
        val sheet = IntArray(shW * shH) { 0xff202124.toInt() }
        tiles.forEachIndexed { i, t ->
            val ox = gap + (i % cols) * (tw + gap)
            val oy = gap + (i / cols) * (th + gap)
            for (y in 0 until th) System.arraycopy(t, y * tw, sheet, (oy + y) * shW + ox, tw)
        }
        png(f, sheet, shW, shH)
    }

    private fun crop(px: IntArray, w: Int, h: Int, x0: Int, cw: Int) = IntArray(cw * h).also {
        for (y in 0 until h) System.arraycopy(px, y * w + x0, it, y * cw, cw)
    }

    private class Geo(val sw: Int, val h: Int, val dp: Float) {
        val icon = 52 * dp
        val cellW = sw / 5f
        val gridTop = 56 * dp
        val dockC = h - 48 * dp - 40 * dp
        val cellH = (dockC - 40 * dp - 24 * dp - gridTop) / 6
        val labelH = 11 * dp
        val labelW = 44 * dp
        val gap = 4 * dp
        fun iconTop(row: Int) = gridTop + row * cellH + 6 * dp
        fun labelTop(row: Int) = iconTop(row) + icon + gap
    }

    /** APCA of white and of #1f1f1f labels on the average wallpaper colour under each label. */
    private fun labels(px: IntArray, w: Int, h: Int, dp: Float): Pair<List<Double>, List<Double>> {
        val g = Geo(w, h, dp)
        val white = ArrayList<Double>()
        val ink = ArrayList<Double>()
        for (row in 0 until 6) for (col in 0 until 5) {
            val cx = (col + 0.5f) * g.cellW
            val y0 = g.labelTop(row).toInt()
            var r = 0L; var gg = 0L; var b = 0L; var n = 0
            for (y in y0 until (y0 + g.labelH).toInt()) for (x in (cx - g.labelW / 2).toInt() until (cx + g.labelW / 2).toInt()) {
                val c = px[y * w + x]
                r += c shr 16 and 0xff; gg += c shr 8 and 0xff; b += c and 0xff; n++
            }
            val avg = ((r / n).toInt() shl 16) or ((gg / n).toInt() shl 8) or (b / n).toInt()
            white += Gulal.apca(0xffffff, avg)
            ink += Gulal.apca(0x1f1f1f, avg)
        }
        return white to ink
    }

    /** Icons, white labels with a soft shadow, the page dots and the dock, drawn over px. */
    private fun overlay(px: IntArray, w: Int, h: Int, dp: Float) {
        val g = Geo(w, h, dp)
        val colours = intArrayOf(0x4285f4, 0xea4335, 0xfbbc05, 0x34a853, 0xffffff, 0x202124, 0x7e57c2, 0x00acc1, 0xff7043, 0x8d6e63)
        var k = 0
        fun rect(x0: Float, y0: Float, x1: Float, y1: Float, rad: Float, c: Int, a: Float, blur: Float = 0.7f) {
            for (y in max(0, (y0 - blur).toInt()) until min(h, (y1 + blur).toInt() + 1)) for (x in max(0, (x0 - blur).toInt()) until min(w, (x1 + blur).toInt() + 1)) {
                val qx = max(abs(x + 0.5f - (x0 + x1) / 2) - ((x1 - x0) / 2 - rad), 0f)
                val qy = max(abs(y + 0.5f - (y0 + y1) / 2) - ((y1 - y0) / 2 - rad), 0f)
                val d = Math.sqrt((qx * qx + qy * qy).toDouble()).toFloat() - rad
                val cov = ((blur - d) / (2 * blur)).coerceIn(0f, 1f) * a
                if (cov <= 0) continue
                val o = px[y * w + x]
                fun m(sh: Int) = (((o shr sh) and 0xff) + (((c shr sh) and 0xff) - ((o shr sh) and 0xff)) * cov).toInt()
                px[y * w + x] = (0xff shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0)
            }
        }
        for (row in 0 until 6) for (col in 0 until 5) {
            val cx = (col + 0.5f) * g.cellW
            val it = g.iconTop(row)
            rect(cx - g.icon / 2, it, cx + g.icon / 2, it + g.icon, g.icon * 0.28f, colours[k++ % colours.size], 1f)
            val lt = g.labelTop(row)
            val lw = g.labelW * (0.55f + 0.45f * ((row * 7 + col * 3) % 5) / 4f)
            // the label as a bar of text height, with the launcher's soft shadow
            rect(cx - lw / 2, lt + 2 * dp + 1 * dp, cx + lw / 2, lt + g.labelH - 2 * dp + 1 * dp, 2 * dp, 0x000000, 0.45f, 3 * dp)
            rect(cx - lw / 2, lt + 2 * dp, cx + lw / 2, lt + g.labelH - 2 * dp, 2 * dp, 0xffffff, 1f)
        }
        for (i in 0 until 3) rect(w / 2f + (i - 1) * 12 * dp - 3 * dp, g.dockC - 40 * dp, w / 2f + (i - 1) * 12 * dp + 3 * dp, g.dockC - 34 * dp, 3 * dp, 0xffffff, if (i == 1) 1f else 0.5f)
        for (col in 0 until 5) {
            val cx = (col + 0.5f) * g.cellW
            rect(cx - g.icon / 2, g.dockC - g.icon / 2, cx + g.icon / 2, g.dockC + g.icon / 2, g.icon * 0.28f, colours[(k++ + 3) % colours.size], 1f)
        }
    }

    private fun shrink(px: IntArray, w: Int, h: Int, k: Int): IntArray {
        val tw = w / k
        val th = h / k
        return IntArray(tw * th) { i ->
            val x = i % tw
            val y = i / tw
            var r = 0; var g = 0; var b = 0
            for (dy in 0 until k) for (dx in 0 until k) {
                val c = px[(y * k + dy) * w + x * k + dx]
                r += c shr 16 and 0xff; g += c shr 8 and 0xff; b += c and 0xff
            }
            val n = k * k
            (0xff shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
    }

    private fun png(f: File, px: IntArray, w: Int, h: Int) {
        val raw = ByteArrayOutputStream()
        DeflaterOutputStream(raw).use { z ->
            val line = ByteArray(1 + w * 3)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val c = px[y * w + x]
                    line[1 + x * 3] = (c shr 16).toByte(); line[2 + x * 3] = (c shr 8).toByte(); line[3 + x * 3] = c.toByte()
                }
                z.write(line)
            }
        }
        DataOutputStream(f.outputStream().buffered()).use { o ->
            o.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
            fun chunk(type: String, data: ByteArray) {
                o.writeInt(data.size)
                val t = type.toByteArray()
                o.write(t); o.write(data)
                o.writeInt(CRC32().apply { update(t); update(data) }.value.toInt())
            }
            val hdr = ByteArrayOutputStream()
            DataOutputStream(hdr).apply { writeInt(w); writeInt(h); write(byteArrayOf(8, 2, 0, 0, 0)) }
            chunk("IHDR", hdr.toByteArray())
            chunk("IDAT", raw.toByteArray())
            chunk("IEND", ByteArray(0))
        }
    }
}
