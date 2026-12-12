package app.dlauncher

import java.io.File
import java.util.TimeZone
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenesTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val india = TimeZone.getTimeZone("Asia/Kolkata")
    private fun files() = File("src/main/assets/scenes").listFiles()!!.filter { it.name.endsWith(".scene") }
        .map { SceneFile(it.name.removeSuffix(".scene"), it.readText()) }

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int, z: TimeZone = utc) =
        java.util.Calendar.getInstance(z).apply { clear(); set(y, m - 1, d, h, min) }.timeInMillis

    /** Every shipped scene draws in both schemes, by day and by night, the same each time. */
    @Test
    fun everySceneDrawsAndIsRepeatable() {
        val noon = Sky(millis(2026, 12, 10, 12, 0, india), india)
        val night = Sky(millis(2026, 12, 10, 23, 0, india), india)
        val fs = files()
        assertTrue(fs.size >= 7)
        for (f in fs) for (dark in listOf(false, true)) for (sky in listOf(noon, night)) {
            val look = Look(f.id, "test")
            val a = Painter.paint(f, look, 240, 180, dark, sky)
            val b = Painter.paint(f, look, 240, 180, dark, sky)
            assertTrue("${f.id} repeatable", a.contentEquals(b))
        }
    }

    /**
     * The picture in parts (behind, the sun or moon, in front) put back together is the picture
     * drawn whole, in every scene with a sun or moon, by day and by night, dimmed or not.
     */
    @Test
    fun partsMakeTheWholePicture() {
        val w = 300
        val h = 220
        for (f in files().filter { it.usesTime }) for ((hour, dark) in listOf(9 to false, 23 to true)) for (dim in listOf(0.0, 0.3)) {
            val sky = Sky(millis(2026, 12, 10 + (if (dark) 8 else 0), hour, 0, india), india)
            val look = Look(f.id, "test", dim = dim)
            val whole = Painter.paint(f, look, w, h, dark, sky)
            val parts = Painter.paintParts(f, look, w, h, dark, sky)
            val out = parts.back.copyOf()
            var shown = 0
            for (s in parts.sprites) {
                val at = s.body.on(sky) ?: continue
                shown++
                val (cx, cy) = s.body.at(at)
                val x0 = (cx - s.size / 2f).let { Math.round(it) }
                val y0 = (cy - s.size / 2f).let { Math.round(it) }
                for (y in 0 until s.size) for (x in 0 until s.size) {
                    val X = x0 + x
                    val Y = y0 + y
                    if (X in 0 until w && Y in 0 until h) out[Y * w + X] = over(out[Y * w + X], s.px[y * s.size + x])
                }
            }
            assertTrue("${f.id} hour $hour shows a body", shown == 1)
            for (i in out.indices) out[i] = over(out[i], parts.front[i])
            val off = whole.indices.map { i -> (0..2).maxOf { k -> abs((whole[i] shr (8 * k) and 0xff) - (out[i] shr (8 * k) and 0xff)) } }
            assertTrue("${f.id} hour $hour dim $dim: worst ${off.max()}", off.count { it > 6 } < whole.size / 500)
        }
    }

    private fun abs(v: Int) = kotlin.math.abs(v)

    /** `top` (with its own alpha) over opaque `under`. */
    private fun over(under: Int, top: Int): Int {
        val a = (top ushr 24) / 255f
        var o = 0xff shl 24
        for (k in 0..2) {
            val u = under shr (8 * k) and 0xff
            val t = top shr (8 * k) and 0xff
            o = o or (Math.round(u + (t - u) * a) shl (8 * k))
        }
        return o
    }

    /** The sun crosses the sky by day and the moon by night, whatever the phase: never both at once. */
    @Test
    fun sunByDayMoonByNight() {
        // 2026-12-11 is near new moon, when the real moon is up all day with the sun
        for (h in 0 until 24) {
            val sky = Sky(millis(2026, 12, 11, h, 30, india), india)
            assertTrue("$h:30", (sky.sun == null) != (sky.moon == null))
        }
        // the moon rises at sunset on the left and is highest around midnight
        val dusk = Sky(millis(2026, 12, 11, 17, 50, india), india)
        assertEquals(0.0, dusk.moon!!, 0.05)
        assertEquals(0.5, Sky(millis(2026, 12, 12, 0, 0, india), india).moon!!, 0.06)
    }

    /** One file, two schemes: the dark one is darker on average, the light one lighter. */
    @Test
    fun schemesFollowDarkMode() {
        val sky = Sky(millis(2026, 12, 10, 12, 0, india), india)
        for (f in files()) {
            fun mean(dark: Boolean) = Painter.paint(f, Look(f.id, "test"), 120, 260, dark, sky).map { (it shr 8) and 0xff }.average()
            assertTrue("${f.id}: ${mean(false)} vs ${mean(true)}", mean(false) > 170 && mean(true) < 90)
        }
    }

    /** Brightness in light turns the light picture down and leaves the dark one alone; at 1 it changes nothing. */
    @Test
    fun brightnessIsPerScheme() {
        val sky = Sky(millis(2026, 12, 10, 12, 0, india), india)
        val f = files().first { it.id == "meadow" }
        fun paint(l: Look, dark: Boolean) = Painter.paint(f, l, 120, 260, dark, sky)
        fun mean(px: IntArray) = px.map { (it shr 8) and 0xff }.average()
        val base = Look(f.id, "test")
        val down = base.copy(lightLevel = 0.8)
        assertTrue(mean(paint(down, false)) < mean(paint(base, false)) - 20)
        assertArrayEquals(paint(base, true), paint(down, true))
        assertTrue(mean(paint(base.copy(darkLevel = 1.2), true)) > mean(paint(base, true)))
        val px = paint(base, false).copyOf()
        Scenes.expose(px, 1f)
        assertArrayEquals(paint(base, false), px)
    }

    /** Ranges step darker towards the front in both schemes: land below sky, nearer below farther. */
    @Test
    fun rangesGetDarkerTowardsTheFront() {
        val f = files().first { it.id == "ranges" }
        val sky = Sky(millis(2026, 12, 10, 1, 0, india), india) // night: the moon, no sun
        for (dark in listOf(false, true)) {
            val px = Painter.paint(f, Look(f.id, "test", values = mapOf("stars" to 0.0)), 300, 400, dark, sky)
            val column = (0 until 400).map { y -> px[y * 300 + 150].let { (it shr 8) and 0xff } }
            assertTrue("dark=$dark: sky ${column[20]} over front ${column[390]}", column[20] > column[390] || column[200] > column[390])
        }
    }

    @Test
    fun moonPhaseOnKnownDates() {
        // full moon 2025-01-13 22:27 UTC; new moon 2025-01-29 12:36 UTC; first quarter 2025-02-05 08:02 UTC
        assertEquals(0.5, Sky(millis(2025, 1, 13, 22, 27), utc).moonPhase, 0.02)
        val new = Sky(millis(2025, 1, 29, 12, 36), utc).moonPhase
        assertTrue("new $new", new < 0.02 || new > 0.98)
        assertEquals(0.25, Sky(millis(2025, 2, 5, 8, 2), utc).moonPhase, 0.02)
    }

    @Test
    fun sunIsUpByDayAndLongerInSummer() {
        val dec = Sky(millis(2026, 12, 21, 12, 0, india), india)
        val jun = Sky(millis(2026, 6, 21, 12, 0, india), india)
        assertNotNull(dec.sun)
        assertEquals(0.5, dec.sun!!, 0.01)
        assertTrue(jun.sunset - jun.sunrise > dec.sunset - dec.sunrise + 1.5)
        assertNull(Sky(millis(2026, 12, 21, 2, 0, india), india).sun)
        // the moon is up by night
        assertNotNull(Sky(millis(2025, 1, 14, 0, 0, india), india).moon)
    }

    /** Home sits where he put it; each page turned moves half a screen, never off the picture. */
    @Test
    fun windowPlacement() {
        val look = Look("x", "s", start = 0.5)
        val home = Placement.window(3000, 2000, 1000, 2000, look, 0f)
        assertEquals(1000, home.left)
        assertEquals(500, Placement.window(3000, 2000, 1000, 2000, look, -1f).left)
        assertEquals(0, Placement.window(3000, 2000, 1000, 2000, look, -5f).left)
        assertEquals(2000, Placement.window(3000, 2000, 1000, 2000, look, 5f).left)
        // nine pages share the two screens of travel: a quarter screen each
        assertEquals(1250, Placement.window(3000, 2000, 1000, 2000, look, 1f, 9).left)
        val zoomed = Placement.window(3000, 2000, 1000, 2000, look.copy(zoom = 2.0), 0f)
        assertEquals(500, zoomed.width())
        assertEquals(500, zoomed.top)
    }

    @Test
    fun lookRoundTrips() {
        val l = Look("ranges", "abc", colours = mapOf(0 to "#5b6f9a", 3 to "#3f6b4a"), scheme = "daynight", hour = 18.5, values = mapOf("ridges" to 5.0), start = 0.3, zoom = 1.4, dim = 0.2, blur = 0.5, lightLevel = 0.8, darkLevel = 1.15)
        assertEquals(l, Look.parse(l.toJson()))
        assertNull(Look.parse(""))
    }

    /** His colours sit in their slots exactly as chosen; the others are gulal's palette. */
    @Test
    fun hisColoursSitInTheirSlots() {
        val l = Look("x", "s", colours = mapOf(3 to "#3f6b4a", 1 to "#a7c48a"))
        val pal = l.palette(false).second
        assertEquals("#3f6b4a", pal[3].hex)
        assertEquals("#a7c48a", pal[1].hex)
        assertEquals(Look("x", "s").palette(false).second[0].hex, pal[0].hex)
    }

    /** A chip shows what its colour becomes: Ranges' sun by day is far lighter than the colour chosen. */
    @Test
    fun tonesAreWhatThePictureIsPaintedIn() {
        val f = SceneFile("ranges", java.io.File("src/main/assets/scenes/ranges.scene").readText())
        val look = Look.of(f)
        val sky = Sky(millis(2026, 12, 10, 12, 0), utc)
        val t0 = System.nanoTime()
        val tones = Painter.tones(f, look, false, sky)
        val ms = (System.nanoTime() - t0) / 1e6
        assertEquals(setOf(0, 1), tones.keys)
        assertTrue(Gulal.lch(tones[1]!!.first())[0] > Gulal.lch(Gulal.parse("#e8b06a"))[0] + 0.1)
        assertTrue(tones.values.all { l -> l.zipWithNext().all { (a, b) -> Gulal.lch(a)[0] >= Gulal.lch(b)[0] } })
        println("tones in %.1f ms".format(ms))
    }

    /** Every scene names the colours it uses, starts with its own designed ones, and uses no others. */
    @Test
    fun everySceneNamesItsColours() {
        for (f in java.io.File("src/main/assets/scenes").listFiles()!!.filter { it.name.endsWith(".scene") }) {
            val file = SceneFile(f.name.removeSuffix(".scene"), f.readText())
            assertTrue(f.name, file.colours.isNotEmpty())
            val used = Regex("""\bc([0-4])\b""").findAll(f.readText().substringAfterLast("<colour ")).map { it.groupValues[1].toInt() }.toSet()
            assertEquals(f.name, used, file.colours.map { it.slot }.toSet())
            assertEquals(f.name, file.colours.associate { it.slot to it.value }, Look.of(file, "s").colours)
        }
    }

    /** A fixed day and hour hold the sun and moon there, this year; the day survives saving. */
    @Test
    fun aFixedDayHoldsTheMoon() {
        val now = millis(2026, 12, 10, 12, 0)
        val l = Look("x", "s", hour = 21.0, day = 32)
        val held = l.sky(now, utc)
        val feb1 = Sky(millis(2026, 2, 1, 21, 0), utc)
        assertEquals(feb1.moonPhase, held.moonPhase, 1e-9)
        assertEquals(21.0, held.hour, 0.02)
        assertEquals(l, Look.parse(l.toJson()))
    }

    /** Radiant is gulal's radiant scene, his own colours included, and survives saving. */
    @Test
    fun radiantIsGulalsRadiantScene() {
        val l = Look("x", "look1", radiant = true)
        assertEquals(listOf("#009a43", "#8d52fe", "#a97500", "#008eaf", "#e8036c"), l.palette(false).second.map { it.hex })
        assertEquals(l, Look.parse(l.toJson()))
        val pal = l.copy(colours = mapOf(2 to "#3f6b4a")).palette(false).second
        assertEquals("#3f6b4a", pal[2].hex)
        assertTrue(pal.all { it.kDark == 0.6 && it.kLight == 0.6 })
        assertEquals(Look("x", "look1"), Look.parse(Look("x", "look1").toJson()))
    }

    @Test
    fun coloursComeFromTheExpressions() {
        val f = SceneFile("t", """<scene><sky top="c0 -2" bottom="mix(c0 -2, page, 0.5)"/></scene>""")
        val sky = Sky(millis(2026, 12, 10, 12, 0), utc)
        val look = Look("t", "seed")
        val (g, pal) = look.palette(false)
        val px = Painter.paint(f, look.copy(), 4, 100, false, sky)
        val top = pal[0].shade(2.0)
        assertNotEquals(0, top)
        // the first row is the top colour, give or take the dither
        val c = px[0]
        for (sh in listOf(16, 8, 0)) assertTrue(kotlin.math.abs(((c shr sh) and 0xff) - ((top shr sh) and 0xff)) <= 2)
        assertEquals(0xffffff, g.pageRgb)
    }
}
