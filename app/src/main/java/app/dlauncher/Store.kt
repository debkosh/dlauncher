package app.dlauncher

import android.content.Context
import android.util.AtomicFile
import com.debkosh.synckosh.Config
import com.debkosh.synckosh.Replica
import com.debkosh.synckosh.itemFromJson
import com.debkosh.synckosh.toJson
import com.debkosh.synckosh.android.SqliteLocal
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import com.debkosh.synckosh.Item as SkItem

/** One node of the layout: a synckosh item of the launcher collection, as Layout reads it. */
class Item(val collection: String, val datatype: String, val guid: String, val private: JSONObject?)

/**
 * The layout's items, kept by synckosh's Replica in its own SQLite file (docs/design.md, "Sync"):
 * no server and no key yet, so they stay on the phone, and turning sync on later pushes them as
 * they are. Reads come from memory; writes go to the replica in order on one background thread,
 * so home never waits on the disk.
 */
class Store(context: Context) {
    private val replica = Replica.open(Config(SqliteLocal(context, "launcher.db")))
    private val writer = Executors.newSingleThreadExecutor()
    private val items = LinkedHashMap<String, Item>()

    init {
        importOldFile(File(context.filesDir, "layout.json"))
        for (it in replica.items(Layout.C)) items[it.guid] = fromSk(it)
    }

    @Synchronized
    fun get(collection: String, guid: String): Item? = items[Guid.encode(guid)]

    @Synchronized
    fun all(collection: String, datatype: String): List<Item> = items.values.filter { it.datatype == datatype }

    @Synchronized
    fun everything(): List<Item> = items.values.toList()

    /** Writes one item, or deletes it when [private] is null. */
    @Synchronized
    fun put(collection: String, datatype: String, guid: String, private: JSONObject?) {
        val g = Guid.encode(guid)
        if (private == null) {
            if (items.remove(g) != null) writer.execute { replica.delete(collection, g) }
            return
        }
        val it = Item(collection, datatype, guid, JSONObject(private.toString()))
        items[g] = it
        val sk = toSk(it)
        writer.execute { replica.put(sk) }
    }

    @Synchronized
    fun delete(collection: String, datatype: String, guid: String) = put(collection, datatype, guid, null)

    /** Makes the launcher's items exactly [next] (a restore, or its Undo): the rest are deleted. */
    @Synchronized
    fun replaceAll(next: List<Item>) {
        val keep = next.associateBy { Guid.encode(it.guid) }
        val gone = items.keys - keep.keys
        items.clear(); items.putAll(keep)
        val puts = next.map { toSk(it) }
        writer.execute {
            gone.forEach { replica.delete(Layout.C, it) }
            if (puts.isNotEmpty()) replica.put(puts)
        }
    }

    private fun fromSk(it: SkItem) = Item(it.collection, it.datatype, Guid.decode(it.guid, it.private), it.private?.let(::JSONObject))

    /** Builds before the Replica, stable v0.0.1 among them, kept the layout in layout.json: copy it in once, then remove it. */
    private fun importOldFile(f: File) {
        if (!f.exists()) return
        val arr = JSONArray(String(AtomicFile(f).readFully(), Charsets.UTF_8))
        val old = (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { !it.optBoolean("deleted") && it.optJSONObject("private") != null }
            .map { Item(it.getString("collection"), it.getString("datatype"), it.getString("guid"), it.getJSONObject("private")) }
        if (old.isNotEmpty()) replica.put(old.map { toSk(it) })
        f.delete()
    }

    companion object {
        /** A name too long for a guid travels inside the item as "_name" (Guid). */
        private fun toSk(it: Item): SkItem {
            val g = Guid.encode(it.guid)
            val p = if (g.startsWith("h~")) JSONObject(it.private.toString()).put("_name", it.guid) else it.private
            return SkItem(it.collection, it.datatype, g, private = p?.toString())
        }

        /** An export: one synckosh item per line, as Item.toJson writes it. */
        fun write(items: List<Item>): String {
            val now = System.currentTimeMillis()
            return items.joinToString("\n") { toSk(it).copy(timestamp = now).toJson() } + "\n"
        }

        /** Reads an export back into items; lines that aren't launcher items are skipped. */
        fun parse(text: String): List<Item> = text.lineSequence().filter { it.isNotBlank() }.mapNotNull { line ->
            val sk = try { itemFromJson(line) } catch (_: Exception) { return@mapNotNull null }
            if (sk.collection != Layout.C || sk.deleted || sk.private == null) null
            else Item(sk.collection, sk.datatype, Guid.decode(sk.guid, sk.private), JSONObject(sk.private))
        }.toList()
    }
}

/**
 * Our names ("dock/0", an app's "package/activity") as synckosh guids, which allow only letters,
 * digits and ._:~- up to 128: any other character becomes ~ and its two hex digits. A name that
 * would still be too long is stored by its hash, with the name itself kept in the item as "_name".
 */
object Guid {
    private val ok = Regex("[A-Za-z0-9._:-]")

    fun encode(name: String): String {
        val sb = StringBuilder()
        for (b in name.toByteArray(Charsets.UTF_8)) {
            val c = (b.toInt() and 0xFF).toChar()
            if (b >= 0 && ok.matches(c.toString())) sb.append(c) else sb.append('~').append("%02x".format(b.toInt() and 0xFF))
        }
        if (sb.length <= 128) return sb.toString()
        val h = java.security.MessageDigest.getInstance("SHA-256").digest(name.toByteArray(Charsets.UTF_8))
        return "h~" + h.joinToString("") { "%02x".format(it) }
    }

    fun decode(guid: String, private: String?): String {
        if (guid.startsWith("h~")) return private?.let { JSONObject(it).optString("_name") } ?: guid
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < guid.length) {
            if (guid[i] == '~' && i + 2 < guid.length) {
                out.write(guid.substring(i + 1, i + 3).toInt(16)); i += 3
            } else { out.write(guid[i].code); i++ }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}
