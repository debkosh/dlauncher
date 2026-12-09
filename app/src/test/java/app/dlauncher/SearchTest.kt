package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private val names = listOf("Google Maps", "Gmail", "WhatsApp", "YouTube", "Google", "Calculator", "Zoom Cloud", "Amazon")
    private fun find(q: String) = Search.rank(q, names) { Search.key(it) }

    @Test fun splitsWordsAtCaseAndSpaces() {
        assertEquals(listOf("whats", "app"), Search.words("WhatsApp"))
        assertEquals(listOf("google", "maps"), Search.words("Google Maps"))
        assertEquals(listOf("cafe"), Search.words("Café"))
    }

    @Test fun namePrefixComesFirst() = assertEquals(listOf("Google Maps", "Google"), find("goo"))

    @Test fun wordPrefix() {
        assertEquals(listOf("Google Maps"), find("maps"))
        assertEquals(listOf("WhatsApp"), find("app"))
    }

    @Test fun initials() {
        assertEquals(listOf("Gmail", "Google Maps"), find("gm")) // name prefix beats initials
        assertEquals(listOf("WhatsApp"), find("wa"))
    }

    @Test fun substringNeedsThreeLetters() {
        assertEquals(listOf("YouTube"), find("ube"))
        assertTrue(find("ub").isEmpty())
    }

    @Test fun oneTypoOnlyWhenNothingElse() {
        assertEquals(listOf("WhatsApp"), find("whatapp"))
        assertEquals(listOf("Calculator"), find("calcu1ator"))
        assertTrue(find("wht").isEmpty())
    }

    @Test fun swapCountsAsOne() = assertTrue(Search.within1("gmali", "gmail"))
}
