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
    // A 3-column grid: a full row sends the displaced app straight down, not across a wrap.
    @Test fun otherRowMovesOnlyTheDisplaced() =
        assertEquals(listOf("a", "x", "c", null, "b", null), arrange(listOf("a", "b", "c", null, null, null), null, 1, "x", 3))
    // Free beside and free below are equally near: the row wins, and the app slides along it.
    @Test fun tieGoesToTheRow() =
        assertEquals(listOf("a", "x", "b", null, null, null), arrange(listOf("a", "b", null, null, null, null), null, 1, "x", 3))
    // The case from the review: the last app of a row is not wrapped onto the next row.
    @Test fun lastInRowNeverWraps() {
        val before = listOf(null, null, null, "c", "g", null, null, null, "d", null) // 5 columns
        val after = arrange(before, 8, 4, "d", 5)!!
        assertEquals("d", after[4]); assertEquals("c", after[3])
        assertEquals(null, after[5]) // not wrapped to the next row's first slot
        assertEquals("g", after[9]) // straight below, the nearest free slot
    }
    @Test fun alreadyThereMoves() = assertEquals(listOf("x", "a", null), arrange(listOf("a", null, "x"), null, 0, "x"))

    // Slots under a widget (here slot 1 of a 4-wide row) take nothing, and no slide crosses them.
    @Test fun blockedTakesNothing() = assertNull(arrange(listOf("a", null, null, null), null, 1, "x", 4, setOf(1)))
    @Test fun blockedIsNotFree() =
        assertEquals(listOf("x", null, null, null, "a", null, null, null), arrange(listOf("a", null, null, null, null, null, null, null), null, 0, "x", 4, setOf(1, 2, 3)))
    // Slot 2 is under a widget: the displaced app jumps it straight to the free slot, nothing slides through.
    @Test fun noSlideAcrossAWidget() =
        assertEquals(listOf("c", "x", null, "a", "d", "e", "f", "g"), arrange(listOf("c", "a", null, null, "d", "e", "f", "g"), null, 1, "x", 4, setOf(2)))
}
