package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gulal.kt against gulal's shared vectors (resources/gulal-vectors.json, trimmed from
 * debkosh/gulal vectors/vectors.json to what dlauncher ports: fromText, fluent and scene colours,
 * shade, sceneShade and mix). dlauncher's port leaves out hue bands and avoid lists, so in the
 * environments that have them only the calls that ignore them (scene, shade, sceneShade) are checked.
 */
class GulalTest {
    private val vectors = Json(javaClass.getResource("/gulal-vectors.json")!!.readText()).parse() as Map<*, *>

    private fun envOf(e: Map<*, *>, at: Int = 0) = Gulal(
        seed = e["seed"] as String,
        scheme = e["scheme"] as String?,
        background = e["background"] as String?,
        accent = e["accent"] as String?,
        contrast = (e["contrast"] as String?) ?: "apca",
        text = (e["text"] as Double?),
        inks = (e["inks"] as List<*>?)?.map { it as String } ?: emptyList(),
    ).also { it.at = at }

    @Test
    fun matchesGulalVectors() {
        var checked = 0
        for (case in vectors["cases"] as List<*>) {
            val e = (case as Map<*, *>)["env"] as Map<*, *>
            val bands = e.containsKey("hues") || e.containsKey("avoid")
            // where the case's shared stream stands after the last replayed call, for sceneShade's radiant draws
            var next = 0
            for (call in case["calls"] as List<*>) {
                call as Map<*, *>
                val args = call["args"] as List<*>
                // hue(), shade() and scene() with picks ignore hue bands, so they hold in every environment
                if (bands && call["call"] != "shade" && call["call"] != "scene" && call["call"] != "sceneShade") continue
                when (call["call"]) {
                    "scene" -> {
                        val at = (call["replay"] as String?)?.substringAfter(";at=")?.toInt() ?: next
                        val o = args[1] as Map<*, *>
                        val picks = (o["picks"] as List<*>?).orEmpty().map { it!! }
                                val env = envOf(e, at)
                        val p = env.scene((args[0] as Double).toInt(), picks, o["shuffle"] == true, o["radiant"] == true, o["soft"] == true)
                        next = env.at
                        assertEquals("$e scene $args hex", call["hex"], p.map { it.hex })
                        assertEquals("$e scene $args css", call["css"], p.map { it.css })
                        checked++
                    }
                    "sceneShade" -> {
                        // scene(n, opts)[index].shade(steps, shadeOpts), in a fresh environment
                        val o = args[1] as Map<*, *>
                        val picks = (o["picks"] as List<*>?).orEmpty().map { it!! }
                        val env = envOf(e, next)
                        val c = env.scene((args[0] as Double).toInt(), picks, o["shuffle"] == true, o["radiant"] == true, o["soft"] == true)[(args[2] as Double).toInt()]
                        val so = args[4] as Map<*, *>
                        val out = Gulal.hexOf(c.shade(args[3] as Double, (so["from"] as String?)?.let { Gulal.parse(it) } ?: env.pageRgb, so["up"] == true))
                        assertEquals("$e sceneShade $args", call["out"], out)
                        next = env.at
                        checked++
                    }
                    "shade" -> {
                        val o = args[2] as Map<*, *>
                        val c = envOf(e).hue(args[0] as Double)
                        val out = Gulal.hexOf(c.shade(args[1] as Double, (o["from"] as String?)?.let { Gulal.parse(it) } ?: envOf(e).pageRgb, o["up"] == true))
                        assertEquals("$e shade $args", call["out"], out)
                        checked++
                    }
                    "fromText" -> {
                        val c = envOf(e).fromText(args[0] as String)
                        assertEquals("$e fromText $args", call["hex"], c.hex)
                        assertEquals("$e fromText $args", call["css"], c.css)
                        checked++
                    }
                    "fluent" -> {
                        val at = (call["replay"] as String?)?.substringAfter(";at=")?.toInt() ?: 0
                        val o = args.getOrNull(1) as Map<*, *>?
                        val p = envOf(e, at).fluent((args[0] as Double).toInt(), o?.get("arc") as Double?, o?.get("from") as String?)
                        assertEquals("$e fluent hex", call["hex"], p.map { it.hex })
                        assertEquals("$e fluent css", call["css"], p.map { it.css })
                        checked++
                    }
                }
            }
        }
        for (m in vectors["mix"] as List<*>) {
            val args = (m as Map<*, *>)["args"] as List<*>
            assertEquals("mix $args", m["out"], Gulal.hexOf(Gulal.mix(Gulal.parse(args[0] as String), Gulal.parse(args[1] as String), args[2] as Double)))
            checked++
        }
        assertTrue("checked $checked", checked >= 2000)
    }

    @Test
    fun streamIsSplitMix32OverTheSeedHash() {
        val a = Gulal("abc")
        val b = Gulal("abc")
        assertEquals(List(5) { a.draw() }, List(5) { b.draw() })
        assertEquals(5, a.at)
    }
}

/** Just enough JSON for the vectors file: objects, arrays, strings, numbers, true/false/null. */
private class Json(private val s: String) {
    private var i = 0
    fun parse(): Any? {
        ws()
        return when (val c = s[i]) {
            '{' -> {
                i++; val m = LinkedHashMap<String, Any?>(); ws()
                if (s[i] == '}') { i++; return m }
                while (true) {
                    ws(); val k = parse() as String; ws(); i++ // ':'
                    m[k] = parse(); ws()
                    if (s[i++] == '}') return m
                }
                @Suppress("UNREACHABLE_CODE") m
            }
            '[' -> {
                i++; val l = ArrayList<Any?>(); ws()
                if (s[i] == ']') { i++; return l }
                while (true) {
                    l.add(parse()); ws()
                    if (s[i++] == ']') return l
                }
                @Suppress("UNREACHABLE_CODE") l
            }
            '"' -> {
                i++; val b = StringBuilder()
                while (s[i] != '"') {
                    if (s[i] == '\\') {
                        i++
                        when (val e = s[i]) {
                            'n' -> b.append('\n'); 't' -> b.append('\t')
                            'u' -> { b.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                            else -> b.append(e)
                        }
                    } else b.append(s[i])
                    i++
                }
                i++; b.toString()
            }
            't' -> { i += 4; true }
            'f' -> { i += 5; false }
            'n' -> { i += 4; null }
            else -> {
                val start = i
                while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
                if (start == i) error("bad json at $i: $c")
                s.substring(start, i).toDouble()
            }
        }
    }

    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
}
