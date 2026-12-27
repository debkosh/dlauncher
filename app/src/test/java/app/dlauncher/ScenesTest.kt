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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws on Android's own Canvas (Robolectric's native graphics), as the phone does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class ScenesTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val india = TimeZone.getTimeZone("Asia/Kolkata")
    private fun files() = SceneLibrary.NAMES.keys.map { scene(it) }
    private fun scene(id: String) = Drawing(File("src/main/assets/scenes/$id.json").readText())
    private fun pixels(b: android.graphics.Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    private fun paint(f: Drawing, l: Look, w: Int, h: Int, dark: Boolean, sky: Sky, fin: Finish = Finish.NONE) = pixels(Painter.paint(f, l, w, h, dark, sky, fin = fin))

    private fun millis(y: Int, m: Int, d: Int, h: Int, min: Int, z: TimeZone = utc) =
        java.util.Calendar.getInstance(z).apply { clear(); set(y, m - 1, d, h, min) }.timeInMillis

    /** The still wallpaper is what home's own page shows, so nothing moves when home draws over it; it changes only once the sun has moved a visible way. */
    @Test
    fun theStillPictureIsHomesPage() {
        val at = millis(2026, 12, 10, 12, 0, india)
        val lake = scene("lake")
        val look = Look.of(lake).copy(start = 0.3)
        val b = Painter.paint(lake, look, 1386, 1000, false, Sky(at, india))
        val still = pixels(StillPicture.Pic(b, look, "k", false, at, Finish.NONE).home(462, 1000))
        val left = Placement.window(1386, 1000, 462, 1000, look, 0f).left
        val whole = pixels(b)
        assertTrue((0 until 1000).all { y -> (0 until 462).all { x -> still[y * 462 + x] == whole[y * 1386 + left + x] } })
        val noon = java.util.Calendar.getInstance().apply { set(2026, 11, 10, 12, 0) }.timeInMillis
        assertTrue(!StillPicture.moved(look, noon, noon + 5 * 60_000))
        assertTrue(StillPicture.moved(look, noon, noon + 60 * 60_000))
        assertTrue(!StillPicture.moved(look.copy(hour = 9.0), noon, noon + 60 * 60_000))
    }

    /** The lock screen's picture is due within the hour, or as the sun rises or sets; never when nothing in it changes. */
    @Test
    fun theLockScreenIsKeptNearTheTime() {
        val look = Look.of(scene("lake"))
        val noon = millis(2026, 12, 10, 12, 0, india)
        fun next(l: Look, at: Long, bodies: Boolean = true) = LockScreen.next(l, bodies, at, india)
        assertEquals(noon + LockScreen.WAIT, next(look, noon))
        val set = next(look.copy(scheme = "daynight"), noon, bodies = false)!!
        assertTrue(Sky(set - 60_000, india).day && !Sky(set, india).day)
        assertEquals(set, next(look, set - 20 * 60_000))
        assertEquals(noon + LockScreen.WAIT, next(look, noon, bodies = false))
        assertNull(next(look.copy(hour = 9.0, scheme = "light"), noon))
        assertEquals(noon + LockScreen.WAIT, next(look.copy(hour = 9.0), noon))
    }

    /** Every shipped scene draws in both schemes, by day and by night, the same each time. */
    @Test
    fun everySceneDrawsAndIsRepeatable() {
        val noon = Sky(millis(2026, 12, 10, 12, 0, india), india)
        val night = Sky(millis(2026, 12, 10, 23, 0, india), india)
        val fs = files()
        for (f in fs) for (dark in listOf(false, true)) for (sky in listOf(noon, night)) {
            val look = Look(f.id, "test")
            val a = paint(f, look, 240, 180, dark, sky)
            val b = paint(f, look, 240, 180, dark, sky)
            assertTrue("${f.id} repeatable", a.contentEquals(b))
        }
    }

    /** The files are the ones the library lists, by the same names, and as wide as the wallpaper draws them. */
    @Test
    fun theLibraryListsEveryScene() {
        assertEquals(SceneLibrary.NAMES.keys, File("src/main/assets/scenes").list()!!.map { it.removeSuffix(".json") }.toSet())
        for ((id, name) in SceneLibrary.NAMES) scene(id).let { assertEquals(name, it.name); assertEquals(id, it.id); assertEquals(Drawing.WIDE, it.wide, 0.0) }
    }

    /**
     * The picture's four layers put back together are the picture drawn whole, by day and by
     * night: the water, too, which turns each layer over by itself.
     */
    @Test
    fun layersMakeTheWholePicture() {
        for (f in files().filter { it.bodies.isNotEmpty() }) for ((hour, dark) in listOf(9 to false, 23 to true)) {
            val sky = Sky(millis(2026, 12, 10 + (if (dark) 8 else 0), hour, 0, india), india)
            val c = Look.of(f).choice(f, dark)
            val whole = pixels(f.paint(416, 300, c, sky))
            val out = pixels(f.paint(416, 300, c, sky, layer = "back"))
            for (l in Drawing.LAYERS.drop(1)) pixels(f.paint(416, 300, c, sky, layer = l)).forEachIndexed { i, p -> out[i] = over(out[i], p) }
            val off = whole.indices.map { i -> (0..2).maxOf { k -> abs((whole[i] shr (8 * k) and 0xff) - (out[i] shr (8 * k) and 0xff)) } }
            assertTrue("${f.id} hour $hour: worst ${off.max()}, ${off.count { it > 6 }} over 6", off.count { it > 6 } < whole.size / 500)
        }
    }

    /** The faint shadow above a hill is as dark on a see-through layer as on the picture: none of it is rounded away. */
    @Test
    fun aHillsShadowKeepsItsDarkness() {
        val f = scene("hills")
        for ((hour, dark) in listOf(15 to false, 22 to true)) {
            val sky = Sky(millis(2026, 12, 20, hour, 0, india), india)
            val c = Look.of(f).choice(f, dark)
            val whole = pixels(f.paint(1386, 1000, c, sky))
            val out = pixels(f.paint(1386, 1000, c, sky, layer = "back"))
            for (l in Drawing.LAYERS.drop(1)) pixels(f.paint(1386, 1000, c, sky, layer = l)).forEachIndexed { i, p -> out[i] = over(out[i], p) }
            val off = whole.indices.count { i -> (0..2).any { k -> abs((whole[i] shr (8 * k) and 0xff) - (out[i] shr (8 * k) and 0xff)) > 1 } }
            // under 400 on a Mac and on Linux; faint fills over one another gave over 5000
            assertTrue("hour $hour: $off over 1", off < whole.size / 1000)
        }
    }

    /** The sun or moon's own sprite, moved to where it is now, is the sun or moon in the picture. */
    @Test
    fun aSpriteIsTheBody() {
        for (f in files().filter { it.bodies.isNotEmpty() }) for ((hour, dark) in listOf(12 to false, 23 to true)) {
            val sky = Sky(millis(2026, 12, 18, hour, 0, india), india)
            val c = Look.of(f).choice(f, dark)
            val b = f.bodies.firstOrNull { it.on(sky) != null } ?: continue // Aurora has no sun
            val layer = f.paint(416, 300, c, sky, layer = if (b.moon) "moon" else "sun")
            val s = f.sprite(b, 300, c, sky)
            val (x, y) = b.at(b.on(sky)!!)
            val mid = layer.getPixel((208 + x * 3).toInt(), (y * 3).toInt())
            assertEquals("${f.id} $hour", mid, s.getPixel(s.width / 2, s.width / 2))
            assertEquals(255, mid ushr 24)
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
            fun mean(dark: Boolean) = paint(f, Look.of(f), 240, 180, dark, sky).map { (it shr 8) and 0xff }.average()
            assertTrue("${f.id}: ${mean(false)} vs ${mean(true)}", mean(false) > 170 && mean(true) < 90)
        }
    }

    /** Brightness in light turns the light picture down and leaves the dark one alone; at 1 it changes nothing. */
    @Test
    fun brightnessIsPerScheme() {
        val sky = Sky(millis(2026, 12, 10, 12, 0, india), india)
        val f = scene("meadow")
        fun paint(l: Look, dark: Boolean) = paint(f, l, 120, 260, dark, sky)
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
        val f = scene("ranges")
        val sky = Sky(millis(2026, 12, 10, 1, 0, india), india) // night: the moon, no sun
        for (dark in listOf(false, true)) {
            val px = paint(f, Look(f.id, "test", values = mapOf("stars" to 0.0)), 300, 400, dark, sky)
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
        val l = Look("ranges", "abc", colours = mapOf(0 to "#5b6f9a", 3 to "#3f6b4a"), scheme = "daynight", hour = 18.5, values = mapOf("ridges" to 5.0), start = 0.3, zoom = 1.4, lightLevel = 0.8, darkLevel = 1.15)
        assertEquals(l, Look.parse(l.toJson()))
        assertNull(Look.parse(""))
    }

    /** His colours sit in their slots exactly as chosen; the others are gulal's palette. */
    @Test
    fun hisColoursSitInTheirSlots() {
        val f = scene("ranges")
        val s = Look("ranges", "s", colours = mapOf(3 to "#3f6b4a", 1 to "#a7c48a")).slots(f)
        assertEquals("#3f6b4a", s[3])
        assertEquals("#a7c48a", s[1])
        assertEquals(Look("ranges", "s").palette(5)[0].hex, s[0])
        // a scene with a sixth slot has a palette of six, no two the same
        val six = Look("palms", "s").slots(scene("palms"))
        assertEquals(six.size, six.values.toSet().size)
    }

    /**
     * A look saved while the sun and moon, or the sky and land, shared a colour: a part he had
     * coloured keeps his colour in both, one he hadn't gets the scene's own, and a palette's look
     * keeps the palette's. A look saved since is left as it is.
     */
    @Test
    fun looksSavedBeforeTheColoursWereSplit() {
        val find = { id: String -> scene(id) }
        fun old(l: Look) = org.json.JSONObject(l.toJson()).apply { remove("format") }.toString()
        val his = Look("dunes", "dlauncher", colours = mapOf(1 to "#c98a5a", 2 to "#112233"))
        assertEquals(mapOf(1 to "#c98a5a", 2 to "#112233", 0 to "#c98a5a", 3 to "#112233"), Look.parse(old(his), find)!!.colours)
        assertEquals("#7fa8c9", Look.parse(old(Look("hills", "x", colours = mapOf(0 to "#7fa8c9", 4 to "#7a9a5a", 1 to "#7fa8c9"))), find)!!.colours[2])
        val palette = Look("sea", "abc", radiant = true)
        val was = palette.palette(5)
        assertEquals(mapOf(2 to was[0].hex, 3 to was[1].hex), Look.parse(old(palette), find)!!.colours)
        assertEquals(palette, Look.parse(palette.toJson(), find))
        val aura = Look("aura", "abc")
        assertEquals(aura, Look.parse(old(aura), find))
    }

    /** A chip shows what its colour becomes: Ranges' sun by day is far lighter than the colour chosen. */
    @Test
    fun tonesAreWhatThePictureIsPaintedIn() {
        val f = scene("ranges")
        val noon = Sky(millis(2026, 12, 10, 12, 0), utc)
        val tones = Painter.tones(f, Look.of(f), false, noon)
        assertEquals("the moon isn't up", setOf(0, 1, 2), tones.keys)
        assertTrue(Gulal.lch(tones[1]!!.first())[0] > Gulal.lch(Gulal.parse("#e8b06a"))[0] + 0.1)
        assertTrue(tones.values.all { l -> l.zipWithNext().all { (a, b) -> Gulal.lch(a)[0] >= Gulal.lch(b)[0] } })
    }

    /** A sun he coloured himself still shows on the sky behind it, whatever the colour, light or dark. */
    @Test
    fun aPickedSunShows() {
        val noon = Sky(millis(2026, 12, 10, 12, 0), utc)
        for (f in files().filter { it.bodies.isNotEmpty() && it.id != "aurora" }) for (hex in listOf("#7fa8c9", "#ffffff", "#c8553d")) for (dark in listOf(false, true)) {
            val slot = f.colours.first { it.label == "Sun" }.slot
            val l = Look.of(f).let { it.copy(colours = it.colours + (slot to hex)) }
            val sun = f.bodies.first { !it.moon }
            val (x, y) = sun.at(0.5)
            val b = f.paint(832, 600, l.choice(f, dark), noon, layer = "sun")
            val back = f.paint(832, 600, l.choice(f, dark), noon, layer = "back")
            val at = (416 + x * 6).toInt() to (y * 6).toInt()
            val off = Scenes.Ok.of(b.getPixel(at.first, at.second)).let { p -> Scenes.Ok.of(back.getPixel(at.first, at.second)).let { q ->
                Math.sqrt((p.L - q.L) * (p.L - q.L) + (p.a - q.a) * (p.a - q.a) + (p.b - q.b) * (p.b - q.b)) } }
            assertTrue("${f.id} $hex dark=$dark: $off", off > 0.12)
        }
    }

    /** Every value of every option draws, and each is a picture of its own. */
    @Test
    fun everyOptionDraws() {
        val night = Sky(millis(2026, 12, 18, 23, 0, india), india)
        for (f in files()) for (o in f.options) {
            val seen = o.values.map { v -> paint(f, Look.of(f).copy(values = mapOf(o.id to v)), 208, 150, true, night).contentHashCode() }
            assertEquals("${f.id} ${o.id}", o.values.size, seen.toSet().size)
            assertTrue(o.value in o.values && (o.labels.isEmpty() || o.labels.size == o.values.size))
            // a saved value the scene no longer has shows the nearest it has
            assertEquals(seen.last(), paint(f, Look.of(f).copy(values = mapOf(o.id to o.values.last() + 9)), 208, 150, true, night).contentHashCode())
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
        val f = scene("aura")
        val l = Look("aura", "look1", radiant = true)
        assertEquals(listOf("#009a43", "#8d52fe", "#a97500", "#008eaf", "#e8036c"), l.slots(f).values.toList())
        assertEquals(l, Look.parse(l.toJson()))
        assertEquals("#3f6b4a", l.copy(colours = mapOf(2 to "#3f6b4a")).slots(f)[2])
        assertEquals(Look("x", "look1"), Look.parse(Look("x", "look1").toJson()))
    }

    /** A step's colours come from its rules: steps from the page, from another colour, away, and mixes. */
    @Test
    fun coloursComeFromTheRules() {
        fun top(rule: String, dark: Boolean): Int {
            val f = Drawing("""{"format":1,"scene":"t","name":"T","wide":138.6,"colours":[{"slot":"c0","label":"Sky","value":"#7fa8c9"}],
                "steps":[{"do":"wash","layer":"back","name":"sky","colors":["c0 -2","c0 +1 from sky.top"],"to":100},
                {"do":"land","layer":"front","colors":["$rule"],"points":[[-1,0],[140,0]]}]}""")
            return f.paint(8, 100, Drawing.Choice(dark), Sky(millis(2026, 12, 10, 12, 0), utc)).getPixel(4, 50) and 0xffffff
        }
        for (dark in listOf(false, true)) {
            val g = Gulal("dlauncher", scheme = if (dark) "dark" else "light")
            val c = g.scene(1, listOf("#7fa8c9"), soft = true)[0]
            val skyTop = c.shade(2.0)
            assertEquals(skyTop, top("sky.top", dark))
            assertEquals(c.shade(1.0, skyTop, up = true), top("sky", dark))
            assertEquals(c.shade(3.0, up = dark), top("c0 away 3", dark))
            assertEquals(Gulal.mix(skyTop, g.pageRgb, 0.5), top("mix(sky.top, page, 0.5)", dark))
        }
    }
}
