package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidTest {
    private val allowed = Regex("[A-Za-z0-9._:~-]{1,128}")

    @Test fun ourNamesRoundTripAsValidGuids() {
        for (n in listOf("dock/0", "prefs", "com.android.chrome/com.google.android.apps.chrome.Main",
                "com.example/.Outer\$Inner@10", "sc:com.android.chrome:new tab", "w1a2b3", "café/ü")) {
            val g = Guid.encode(n)
            assertTrue(g, allowed.matches(g))
            assertEquals(n, Guid.decode(g, null))
        }
    }

    @Test fun aTildeInANameIsEscapedToo() = assertEquals("a~7eb", Guid.encode("a~b"))

    @Test fun tooLongIsHashedAndCarriesItsName() {
        val n = "com.example/" + "x".repeat(200)
        val g = Guid.encode(n)
        assertTrue(g.startsWith("h~") && allowed.matches(g))
        assertEquals(n, Guid.decode(g, org.json.JSONObject().put("_name", n).toString()))
    }
}
