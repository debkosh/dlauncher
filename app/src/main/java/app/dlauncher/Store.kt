package app.dlauncher

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Items in synckosh's shape (collection, datatype, guid, timestamp, deleted, public, private),
 * so export is these items written out and sync later carries them unchanged
 * (docs/design.md, "The layout model"). One JSON file, replaced atomically on every change.
 * This is the stand-in until synckosh's Kotlin Replica takes the same items.
 */
class Item(
    val collection: String,
    val datatype: String,
    val guid: String,
    val timestamp: Long,
    val deleted: Boolean,
    val private: JSONObject?,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("collection", collection); put("datatype", datatype); put("guid", guid)
        put("timestamp", timestamp)
        if (deleted) put("deleted", true)
        if (private != null) put("private", private)
    }

    companion object {
        fun from(o: JSONObject) = Item(
            o.getString("collection"), o.getString("datatype"), o.getString("guid"),
            o.getLong("timestamp"), o.optBoolean("deleted"), o.optJSONObject("private"),
        )
    }
}

class Store(file: File) {
    private val file = AtomicFile(file)
    private val items = LinkedHashMap<String, Item>()

    init {
        try {
            val arr = JSONArray(String(this.file.readFully(), Charsets.UTF_8))
            for (i in 0 until arr.length()) Item.from(arr.getJSONObject(i)).let { items[id(it.collection, it.guid)] = it }
        } catch (_: java.io.FileNotFoundException) {
        }
    }

    private fun id(collection: String, guid: String) = "$collection\u0000$guid"

    @Synchronized
    fun get(collection: String, guid: String): Item? = items[id(collection, guid)]?.takeIf { !it.deleted }

    @Synchronized
    fun all(collection: String, datatype: String): List<Item> =
        items.values.filter { it.collection == collection && it.datatype == datatype && !it.deleted }

    @Synchronized
    fun everything(): List<Item> = items.values.toList()

    /** Writes one item (a newer timestamp than the stored one) and saves the file. */
    @Synchronized
    fun put(collection: String, datatype: String, guid: String, private: JSONObject?) {
        val old = items[id(collection, guid)]
        val ts = maxOf(System.currentTimeMillis(), (old?.timestamp ?: 0) + 1)
        items[id(collection, guid)] = Item(collection, datatype, guid, ts, private == null, private)
        save()
    }

    @Synchronized
    fun delete(collection: String, datatype: String, guid: String) = put(collection, datatype, guid, null)

    /** Replaces everything with [incoming] (an import), newest timestamp winning per item. */
    @Synchronized
    fun merge(incoming: List<Item>) {
        for (it in incoming) {
            val k = id(it.collection, it.guid)
            val old = items[k]
            if (old == null || it.timestamp > old.timestamp) items[k] = it
        }
        save()
    }

    private fun save() {
        val arr = JSONArray()
        items.values.forEach { arr.put(it.toJson()) }
        val out = file.startWrite()
        try {
            out.write(arr.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
