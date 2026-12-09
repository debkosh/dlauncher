package app.dlauncher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlingCarryTest {
    private val touch = 1

    /** Down, flick down fast, the list flings, scrolls, and reaches the top while flinging. */
    private fun flick(vDp: Float, dy: Float = 300f, vertical: Boolean = true, inStrip: Boolean = false, reachTop: Boolean = true): Boolean {
        val c = FlingCarry()
        c.down(); c.state(touch)
        c.released(vertical, dy, vDp, inStrip)
        c.state(FlingCarry.FLING)
        var closed = false
        repeat(5) { closed = closed or c.scrolled(atTop = false) }
        if (reachTop) closed = closed or c.scrolled(atTop = true)
        return closed
    }

    @Test fun fastFlickThatReachesTheTopCloses() = assertTrue(flick(vDp = 1200f))
    @Test fun slowFlickDoesNot() = assertFalse(flick(vDp = 400f))
    @Test fun flickUpDoesNot() = assertFalse(flick(vDp = 1200f, dy = -300f))
    @Test fun sidewaysDoesNot() = assertFalse(flick(vDp = 1200f, vertical = false))
    @Test fun onTheLetterStripDoesNot() = assertFalse(flick(vDp = 1200f, inStrip = true))
    @Test fun flingThatStopsShortDoesNot() = assertFalse(flick(vDp = 1200f, reachTop = false))

    @Test fun flingThatStopsBeforeTheTopThenScrollsThereLaterDoesNot() {
        val c = FlingCarry()
        c.down(); c.released(true, 300f, 1200f, false); c.state(FlingCarry.FLING)
        c.scrolled(false); c.state(FlingCarry.IDLE)
        // A later slow drag brings the list to its top: no close, the fling is spent.
        c.state(touch)
        assertFalse(c.scrolled(true))
    }

    @Test fun closesOnlyOnce() {
        val c = FlingCarry()
        c.down(); c.released(true, 300f, 1200f, false); c.state(FlingCarry.FLING)
        assertTrue(c.scrolled(true))
        assertFalse(c.scrolled(true))
    }
}
