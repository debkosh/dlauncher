package app.dlauncher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64

/** An app an import brought that isn't installed here yet. */
class WantedApp(private val app: PhoneApp) {
    val key get() = app.key
    val pkg get() = app.pkg
    val name get() = app.name
    val onPlay get() = app.kind == PhoneApp.Kind.PLAY
    val search: Search.Key = Search.key(app.name)
    val icon: Bitmap? by lazy {
        try { Base64.decode(app.icon, Base64.NO_WRAP).let { BitmapFactory.decodeByteArray(it, 0, it.size) } } catch (_: Exception) { null }
    }
    /** As an export passes it on, with how much it counts now. */
    fun export(score: Double) = PhoneApp(app.key, app.name, score, app.kind, app.roles, app.icon)
}

/**
 * The apps to install (docs/design.md, "Export and import"): they stand greyed in the drawer, on
 * Frequent and in their slots, and leave this list for good once installed or removed. Main thread.
 */
class Wanted(private val l: Launcher) {
    @Volatile var byKey: Map<String, WantedApp> = emptyMap(); private set

    init { reload() }

    /** Reads the list again after an import, or its Undo. */
    fun reload() {
        byKey = l.store.all(Layout.C, PhoneCopy.WANTED).map { WantedApp(PhoneApp.from(it.private!!)) }.associateBy { it.key }
    }

    /** Takes the app off the list and out of every slot. */
    fun remove(key: String) {
        forget(key)
        l.store.all(Layout.C, "slot").filter { it.private?.optString("app") == key }.forEach { l.store.delete(Layout.C, "slot", it.guid) }
        l.layout.reloaded()
    }

    /** The catalog changed: what is installed now is no longer wanted. */
    fun prune() {
        if (byKey.isEmpty()) return
        val here = l.keysByPackage()
        for (w in byKey.values.toList()) {
            val keys = here[w.pkg] ?: continue
            forget(w.key)
            // Another version can open by another activity: its slots follow.
            if (w.key !in keys) l.store.all(Layout.C, "slot").filter { it.private?.optString("app") == w.key }
                .forEach { l.store.put(Layout.C, "slot", it.guid, org.json.JSONObject().put("app", keys.first())) }
        }
    }

    private fun forget(key: String) {
        byKey = byKey - key
        l.store.delete(Layout.C, PhoneCopy.WANTED, guid(key))
    }

    companion object {
        private fun guid(key: String) = "${PhoneCopy.WANTED}/$key"
        fun item(a: PhoneApp) = Item(Layout.C, PhoneCopy.WANTED, guid(a.key), a.toJson())
    }
}
