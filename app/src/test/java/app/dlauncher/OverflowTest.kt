package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OverflowTest {
    private val full = List(4) { "x$it" }
    private fun page(vararg s: String?) = s.toList()

    @Test fun dockGoesToTheRowFirst() =
        assertEquals(Layout.ROW to 2, overflow(true, page("a", "b", null, null), listOf("page1" to page(null)), "page1"))

    @Test fun fullRowFallsToThePageHeIsOn() =
        assertEquals("page2" to 1, overflow(true, full, listOf("page1" to page(null), "page2" to page("a", null)), "page2"))

    @Test fun aPageOccupantSkipsTheRow() =
        assertEquals("page1" to 0, overflow(false, page(null), listOf("page1" to page(null, "a")), "page1"))

    @Test fun nextPageWithRoom() =
        assertEquals("page3" to 0, overflow(false, full, listOf("page1" to full, "page2" to full, "page3" to page(null)), "page2"))

    @Test fun earlierPagesAreNotUsed() =
        assertNull(overflow(false, full, listOf("page1" to page(null), "page2" to full), "page2"))

    @Test fun unknownCurrentStartsAtTheFirstPage() =
        assertEquals("page1" to 1, overflow(false, full, listOf("page1" to page("a", null)), "frequent"))
}
