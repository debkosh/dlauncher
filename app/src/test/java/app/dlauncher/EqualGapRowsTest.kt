package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EqualGapRowsTest {
    // His phone on Compact, 6 columns, no names: 395 dp wide grid, about 717 dp tall, 40 dp icons.
    @Test fun noNamesMatchesTheColumnGap() {
        val cellW = 395f / 6; val gridH = 717f
        val rows = equalGapRows(gridH, cellW, 40f, 0f, 8f)
        assertEquals(11, rows)
        val across = cellW - 40f; val down = gridH / rows - 40f
        assertTrue("across $across down $down", abs(across - down) < 3f)
    }

    @Test fun namesAddTheirHeightToEachRow() {
        val rows = equalGapRows(717f, 395f / 6, 40f, 21f, 8f)
        assertEquals(8, rows)
    }

    @Test fun neverSoTightTheGapVanishes() {
        // 400 / 60 rounds up to 7 rows of 57, under a 50 dp icon plus 8 dp: one row fewer.
        assertEquals(6, equalGapRows(400f, 60f, 50f, 0f, 8f))
    }
}
