package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCadenceTest {
    @Test fun devEveryFiveMinutes() = assertEquals(5 * 60_000L, UpdateCadence.every("dev"))
    @Test fun stableEveryThirty() = assertEquals(30 * 60_000L, UpdateCadence.every("stable"))
    @Test fun devLooksOnHomeAfterAMinute() { assertTrue(UpdateCadence.dueOnHome("dev", 61_000)); assertFalse(UpdateCadence.dueOnHome("dev", 30_000)) }
    @Test fun stableNeverLooksOnHome() = assertFalse(UpdateCadence.dueOnHome("stable", 3_600_000))
}
