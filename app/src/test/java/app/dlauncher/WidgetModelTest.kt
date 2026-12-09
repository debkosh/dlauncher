package app.dlauncher

import app.dlauncher.WidgetGeometry.Corner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetModelTest {
    private val cols = 5
    private val rows = 6

    @Test fun firstFitIsTopLeft() = assertEquals(Span(0, 0, 5, 2), WidgetGeometry.firstFit(emptySet(), cols, rows, 5, 2))

    @Test fun firstFitSkipsTaken() =
        // An app at cell 2 (row 0) blocks a 5-wide area on row 0.
        assertEquals(Span(0, 1, 5, 2), WidgetGeometry.firstFit(setOf(2), cols, rows, 5, 2))

    @Test fun firstFitFindsAGapInARow() = assertEquals(Span(3, 0, 2, 1), WidgetGeometry.firstFit(setOf(0, 1, 2), cols, rows, 2, 1))

    @Test fun firstFitNoneWhenFull() = assertNull(WidgetGeometry.firstFit((0 until 30).toSet() - 29, cols, rows, 2, 1))

    @Test fun firstFitTooBig() = assertNull(WidgetGeometry.firstFit(emptySet(), cols, rows, 6, 1))

    private val start = Span(1, 1, 2, 2)
    private val min = Size(2, 1)

    @Test fun growsByWholeCells() =
        assertEquals(Span(1, 1, 4, 3), WidgetGeometry.resize(start, Corner.BOTTOM_RIGHT, 2, 1, min, cols, rows, emptySet()))

    @Test fun stopsAtThePageEdge() =
        assertEquals(Span(1, 1, 4, 2), WidgetGeometry.resize(start, Corner.BOTTOM_RIGHT, 9, 0, min, cols, rows, emptySet()))

    @Test fun stopsAtTheMinimum() =
        assertEquals(Span(1, 1, 2, 1), WidgetGeometry.resize(start, Corner.BOTTOM_RIGHT, -3, -3, min, cols, rows, emptySet()))

    @Test fun stopsBeforeATakenCell() =
        // Cell 9 is row 1, column 4: the frame grows to column 3 and stops.
        assertEquals(Span(1, 1, 3, 2), WidgetGeometry.resize(start, Corner.BOTTOM_RIGHT, 3, 0, min, cols, rows, setOf(9)))

    @Test fun topLeftMovesTheOrigin() =
        assertEquals(Span(0, 0, 3, 3), WidgetGeometry.resize(start, Corner.TOP_LEFT, -1, -1, min, cols, rows, emptySet()))

    @Test fun topLeftStopsAtTheEdge() =
        assertEquals(Span(0, 0, 3, 3), WidgetGeometry.resize(start, Corner.TOP_LEFT, -5, -5, min, cols, rows, emptySet()))

    @Test fun displacedInReadingOrder() {
        val slots = listOf(null, "b", null, null, null, "a")
        val ws = listOf("self" to Span(0, 0, 1, 1), "w2" to Span(2, 0, 2, 1))
        assertEquals(listOf(1 to "b", "w2" to Span(2, 0, 2, 1), 5 to "a"), WidgetGeometry.displaced(slots, ws, "self", cols))
    }

    @Test fun inOrderGoesRound() {
        var r = Rotation(emptyList(), 0)
        val seen = (0 until 7).map { r = r.next(3, false, java.util.Random(1)); r.current }
        assertEquals(listOf(0, 1, 2, 0, 1, 2, 0), seen)
    }

    @Test fun shuffleShowsAllBeforeRepeatingAndNeverTwiceInARow() {
        for (seed in 0L until 200L) {
            val random = java.util.Random(seed)
            var r = Rotation(emptyList(), 0)
            val seen = (0 until 40).map { r = r.next(4, true, random); r.current }
            seen.chunked(4).forEach { deal -> assertEquals(setOf(0, 1, 2, 3), deal.toSet()) }
            seen.zipWithNext().forEach { (a, b) -> assertNotEquals("seed $seed: $seen", a, b) }
        }
    }

    @Test fun shuffleOfOne() {
        var r = Rotation(emptyList(), 0)
        repeat(3) { r = r.next(1, true, java.util.Random(3)); assertEquals(0, r.current) }
    }

    @Test fun shuffleAfterTheAlbumChangesStartsAFreshDeal() {
        var r = Rotation(listOf(2, 0, 1), 1)
        r = r.next(5, true, java.util.Random(9))
        assertEquals(setOf(0, 1, 2, 3, 4), r.order.toSet())
    }

    @Test fun refitKeepsAWidgetThatStillFits() = assertEquals(Span(1, 2, 2, 2), WidgetGeometry.refit(Span(1, 2, 2, 2), false, 4, 6))
    @Test fun refitCutsAtTheNewEdge() = assertEquals(Span(0, 0, 4, 2), WidgetGeometry.refit(Span(0, 0, 5, 2), false, 4, 6))
    @Test fun refitFullTakesTheNewPage() = assertEquals(Span(0, 0, 4, 5), WidgetGeometry.refit(Span(0, 0, 5, 6), true, 4, 5))

    // Shrink brings back what Fill page moved, unless he has touched it since.
    @Test fun comeBackReturnsUntouchedApps() = assertEquals(listOf(0 to "a", 3 to "b"),
        WidgetGeometry.comeBack(listOf(0 to "a", 3 to "b"), listOf("a", null, null, "b"), listOf(null, null, null, null), emptySet()))
    @Test fun comeBackLeavesAMovedApp() = assertEquals(listOf(3 to "b"),
        WidgetGeometry.comeBack(listOf(0 to "a", 3 to "b"), listOf(null, "a", null, "b"), listOf(null, null, null, null), emptySet()))
    @Test fun comeBackLeavesATakenSlot() = assertEquals(listOf(3 to "b"),
        WidgetGeometry.comeBack(listOf(0 to "a", 3 to "b"), listOf("a", null, null, "b"), listOf("x", null, null, null), emptySet()))
    @Test fun comeBackLeavesWhatTheWidgetCovers() = assertEquals(listOf(3 to "b"),
        WidgetGeometry.comeBack(listOf(0 to "a", 3 to "b"), listOf("a", null, null, "b"), listOf(null, null, null, null), setOf(0, 1)))

    // App widgets in cells of 80 x 100 dp, drawn 16 dp smaller each way, on a 5 x 6 page.
    private fun app(minW: Int, minH: Int, rW: Int = 0, rH: Int = 0, maxW: Int = 0, maxH: Int = 0, tW: Int = 0, tH: Int = 0, resizeW: Boolean = true, resizeH: Boolean = true) =
        AppWidgetCells.sizing(minW, minH, rW, rH, maxW, maxH, tW, tH, resizeW, resizeH, 80f, 100f, 16f, 16f, 5, 6)

    @Test fun appMinimumRoundsUpToCells() = assertEquals(Size(4, 2), app(250, 110).default)
    @Test fun appTargetCellsWin() = assertEquals(Size(3, 3), app(250, 110, tW = 3, tH = 3).default)
    @Test fun appTargetNeverPastThePage() = assertEquals(Size(5, 6), app(40, 40, tW = 9, tH = 9).default)
    @Test fun appShrinksToItsMinResize() = assertEquals(Size(2, 1), app(250, 110, rW = 110, rH = 40).min)
    @Test fun appFixedAxisKeepsItsSize() = assertEquals(Size(4, 1), app(250, 110, rW = 110, rH = 40, resizeW = false).min)
    @Test fun appWithNoMaximumMayFill() = assertEquals(true, app(250, 110).canFill)
    @Test fun appWhoseMaximumStopsShortMayNotFill() = assertEquals(false, app(250, 110, maxW = 300).canFill)
    @Test fun appThatDoesNotResizeMayNotFill() = assertEquals(false, app(250, 110, resizeH = false).canFill)
}
