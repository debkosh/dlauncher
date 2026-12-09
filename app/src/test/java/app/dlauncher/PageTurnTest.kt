package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class PageTurnTest {
    private val w = 1000f
    private fun pos(i: Int, current: Int, offset: Float) = (i - current) * w + offset
    private fun target(current: Int, offset: Float, v: Float = 0f) = PageTurn.target(current, last = 2, offset, commit = w / 3, vDp = v, flingDp = 500f)

    @Test fun carryKeepsEveryPageInPlace() {
        // Pulled 400 left from page 0, landing on page 1: nothing may jump.
        val after = PageTurn.carry(-400f, from = 0, to = 1, unit = w)
        for (i in 0..2) assertEquals(pos(i, 0, -400f), pos(i, 1, after), 0f)
        assertEquals(600f, after, 0f) // page 1 starts right of centre and slides left, the way he pulled
    }

    @Test fun carryBackward() {
        val after = PageTurn.carry(300f, from = 1, to = 0, unit = w)
        for (i in 0..2) assertEquals(pos(i, 1, 300f), pos(i, 0, after), 0f)
        assertEquals(-700f, after, 0f)
    }

    @Test fun pullPastCommitTurns() { assertEquals(1, target(0, -400f)); assertEquals(0, target(1, 400f)) }
    @Test fun shortPullStays() { assertEquals(1, target(1, -200f)) }
    @Test fun flickTurnsAShortPull() { assertEquals(2, target(1, -50f, v = -800f)) }
    @Test fun flickBackOverridesDistance() { assertEquals(0, target(0, -600f, v = 800f)); assertEquals(1, target(1, 600f, v = -800f)) }
    @Test fun edgesHold() { assertEquals(0, target(0, 400f, v = 900f)); assertEquals(2, target(2, -400f, v = -900f)) }
}
