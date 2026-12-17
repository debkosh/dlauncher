package app.dlauncher

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneCopyTest {
    private fun app(key: String, kind: PhoneApp.Kind = PhoneApp.Kind.PLAY, score: Double = 1.0, vararg roles: String) =
        PhoneApp(key, key.substringBefore('/'), score, kind, roles.toList(), "")
    private fun slot(at: String, key: String) = Item(Layout.C, "slot", at, JSONObject().put("app", key))
    private fun prefs(o: JSONObject = JSONObject()) = Item(Layout.C, "prefs", "prefs", o)
    private fun copy(home: List<Item>, apps: List<PhoneApp> = emptyList()) = PhoneCopy("Galaxy", 1, 5, 6, true, apps, home)
    private fun slots(l: List<Item>) = l.filter { it.datatype == "slot" }.associate { it.guid to it.private!!.getString("app") }

    @Test fun aFileGivesBackWhatWentIn() {
        val c = copy(listOf(slot("dock/0", "a.b/.C"), prefs(JSONObject().put("wallpaperLook", "x"))), listOf(app("a.b/.C", PhoneApp.Kind.OTHER, 2.5, "dialer")))
        val back = PhoneCopy.from(Store.parse(Store.write(c.items())))!!
        assertEquals("Galaxy", back.name); assertTrue(back.scene); assertEquals(5 to 6, back.columns to back.rows)
        assertEquals(c.apps.map { it.toJson().toString() }, back.apps.map { it.toJson().toString() })
        assertEquals(mapOf("dock/0" to "a.b/.C"), slots(back.home))
        assertEquals("x", back.home.first { it.datatype == "prefs" }.private!!.getString("wallpaperLook"))
    }

    @Test fun aBackupFromBeforeHasNoPhone() {
        assertNull(PhoneCopy.from(Store.parse(Store.write(listOf(slot("dock/0", "a/.A"))))))
    }

    @Test fun wantedIsWhatIsMissingAndCanBeInstalled() {
        val c = copy(emptyList(), listOf(app("here/.A"), app("play/.A"), app("file/.A", PhoneApp.Kind.OTHER), app("samsung/.A", PhoneApp.Kind.SYSTEM)))
        assertEquals(listOf("play", "file"), c.wanted(mapOf("here" to listOf("here/.A"))).map { it.pkg })
    }

    @Test fun aKeyFindsItsPlaceHere() {
        val c = copy(emptyList(), listOf(app("play/.A"), app("sec.phone/.D", PhoneApp.Kind.SYSTEM, 1.0, "dialer"), app("sec.notes/.N", PhoneApp.Kind.SYSTEM)))
        val here = mapOf("chrome" to listOf("chrome/.New"), "g.phone" to listOf("g.phone/.D"))
        fun k(key: String) = c.keyHere(key, here, mapOf("dialer" to "g.phone/.D"))
        assertEquals("play/.A", k("play/.A"))               // to install: a placeholder
        assertEquals("chrome/.New", k("chrome/.Old"))       // here, opening by another activity
        assertEquals("g.phone/.D", k("sec.phone/.D"))       // the dialer for the dialer
        assertNull(k("sec.notes/.N"))                       // nothing here does its job
        assertNull(k("play/.A@10"))                         // the work profile stays behind
        assertEquals("sc:play:scan", k("sc:play:scan"))
        assertNull(k("sc:sec.phone:call"))
    }

    @Test fun aNarrowerGridKeepsPlacesAndMovesTheRestToANewPage() {
        val home = listOf(slot("page1/0", "a/.A"), slot("page1/9", "b/.B"), slot("page1/10", "c/.C"), slot("dock/4", "d/.D"),
            slot("frequent/4", "e/.E"), prefs(JSONObject().put("pageOrder", "page1,frequent").put("spacing", "compact")))
        val out = copy(home).homeFor(4, 6, emptySet()) { it }
        assertEquals(mapOf("page1/0" to "a/.A", "page1/8" to "c/.C", "page2/0" to "b/.B", "dock/4" to "d/.D"), slots(out))
        val p = out.first { it.datatype == "prefs" }.private!!
        assertEquals("page1,frequent,page2", p.getString("pageOrder"))
        assertEquals("compact", p.getString("spacing"))
        assertEquals(24 to 20, p.getInt("pageCells") to p.getInt("frequentCells"))
    }

    @Test fun widgetsLeaveWhatBelongsToTheOtherPhone() {
        fun w(id: String, kind: String, state: JSONObject) = Item(Layout.C, "widget", id, Placed(id, kind, "page1", Span(3, 0, 2, 2), state = state).toJson())
        val home = listOf(
            w("w1", "app", JSONObject().put("appWidgetId", 7).put("provider", "cal/.W")),
            w("w2", "app", JSONObject().put("appWidgetId", 8).put("provider", "gone/.W")),
            w("w3", "photos", JSONObject().put("uris", org.json.JSONArray(listOf("content://x"))).put("order", "inorder")))
        val out = copy(home).homeFor(4, 6, setOf("cal")) { it }.filter { it.datatype == "widget" }.associate { it.guid to Placed.from(it.guid, it.private!!)!! }
        assertEquals(setOf("w1", "w3"), out.keys)
        assertEquals(-1, out.getValue("w1").state.getInt("appWidgetId"))
        assertEquals(Span(3, 0, 1, 2), out.getValue("w1").span)
        assertEquals("""{"order":"inorder"}""", out.getValue("w3").state.toString())
    }

    @Test fun aSeedFades() {
        assertEquals(1.0, Usage.faded(0), 1e-9)
        assertEquals(0.5, Usage.faded(3L * 24 * 3600 * 1000), 1e-9)
    }
}
