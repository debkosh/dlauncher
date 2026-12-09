package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArrangeTest {
    @Test fun freeSlotTakesIt() = assertEquals(listOf("a", "x", null), arrange(listOf("a", null, null), null, 1, "x"))
    @Test fun occupiedShiftsTowardFree() = assertEquals(listOf("x", "a", "b"), arrange(listOf("a", "b", null), null, 0, "x"))
    @Test fun moveWithinSwapsThroughVacatedSlot() = assertEquals(listOf("b", "c", "a"), arrange(listOf("a", "b", "c"), 0, 2, "a"))
    @Test fun moveBackward() = assertEquals(listOf("c", "a", "b"), arrange(listOf("a", "b", "c"), 2, 0, "c"))
    @Test fun fullRefuses() = assertNull(arrange(listOf("a", "b"), null, 0, "x"))
    @Test fun alreadyThereMoves() = assertEquals(listOf("x", "a", null), arrange(listOf("a", null, "x"), null, 0, "x"))
}
