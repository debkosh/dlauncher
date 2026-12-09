package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class RankingTest {
    @Test fun ordersByScoreOnFirstRun() =
        assertEquals(listOf("b", "a", null), Ranking.frequent(3, mapOf("a" to 1.0, "b" to 2.0), emptyList(), emptyMap(), emptySet()))

    @Test fun keepsPreviousOrderWithinTheMargin() {
        // b is 10% ahead of a: not enough to overtake.
        assertEquals(listOf("a", "b"), Ranking.frequent(2, mapOf("a" to 1.0, "b" to 1.1), listOf("a", "b"), emptyMap(), emptySet()))
        // 20% ahead: it moves up.
        assertEquals(listOf("b", "a"), Ranking.frequent(2, mapOf("a" to 1.0, "b" to 1.2), listOf("a", "b"), emptyMap(), emptySet()))
    }

    @Test fun pinsHoldTheirCellAndOthersFlowAround() =
        assertEquals(listOf("b", "p", "a"),
            Ranking.frequent(3, mapOf("a" to 1.0, "b" to 2.0, "p" to 9.0), emptyList(), mapOf(1 to "p"), emptySet()))

    @Test fun excludedAppsAreLeftOut() =
        assertEquals(listOf("a", null), Ranking.frequent(2, mapOf("a" to 1.0, "dock" to 5.0), emptyList(), emptyMap(), setOf("dock")))
}
