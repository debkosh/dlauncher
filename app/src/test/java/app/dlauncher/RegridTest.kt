package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class RegridTest {
    // UX's case: Standard 5 × 5 to Spacious 4 × 5.
    private val five: List<String?> = listOf(
        null, null, null, null, null,
        null, null, null, "Clock", "Contacts",
        "Files", "Calendar", "Camera", "Google", null,
        "Maps", "Gmail", null, null, null,
        null, null, null, null, null,
    )

    @Test fun fewerColumnsKeepsRowAndColumn() {
        val (out, moved) = regrid(five, oldCols = 5, newCols = 4, newRows = 5)
        assertEquals("Clock", out[1 * 4 + 3])
        assertEquals(listOf("Files", "Calendar", "Camera", "Google"), out.subList(8, 12))
        assertEquals(listOf("Maps", "Gmail", null, null), out.subList(12, 16))
        assertEquals(listOf("Contacts"), moved) // Google is in column 4, so it stays
    }

    @Test fun moreColumnsMovesNothing() {
        val (out, moved) = regrid(five, oldCols = 5, newCols = 6, newRows = 5)
        assertEquals(emptyList<String>(), moved)
        assertEquals("Contacts", out[1 * 6 + 4])
        assertEquals("Maps", out[3 * 6 + 0])
    }

    @Test fun fewerRowsMovesTheLastRows() {
        val (_, moved) = regrid(five, oldCols = 5, newCols = 5, newRows = 3)
        assertEquals(listOf("Maps", "Gmail"), moved)
    }
}
