package app.dlauncher

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager

/**
 * An app's shortcut placed on home (docs/ux/app-actions.md, "The popup"). Its slot key is
 * "sc:<package>:<id>", plus "@<user serial>" for a work profile. Placed shortcuts are pinned
 * with the system, so they last even when the app drops them from its own list.
 */
object Shortcuts {
    class Shown(val label: String, val icon: Bitmap?)

    private val shown = HashMap<String, Shown>()

    fun isKey(key: String?) = key?.startsWith("sc:") == true

    fun key(c: Context, s: ShortcutInfo): String {
        val k = "sc:${s.`package`}:${s.id}"
        return if (s.userHandle == Process.myUserHandle()) k
        else k + "@" + c.getSystemService(UserManager::class.java).getSerialNumberForUser(s.userHandle)
    }

    private class Ref(val pkg: String, val id: String, val user: UserHandle)

    private fun parse(c: Context, key: String): Ref? {
        val body = key.removePrefix("sc:")
        val at = body.lastIndexOf('@')
        val user = if (at < 0) Process.myUserHandle()
            else c.getSystemService(UserManager::class.java).getUserForSerialNumber(body.substring(at + 1).toLongOrNull() ?: return null) ?: return null
        val main = if (at < 0) body else body.substring(0, at)
        val i = main.indexOf(':'); if (i < 0) return null
        return Ref(main.substring(0, i), main.substring(i + 1), user)
    }

    private fun find(c: Context, key: String): ShortcutInfo? {
        val r = parse(c, key) ?: return null
        val la = c.getSystemService(LauncherApps::class.java)
        if (!la.hasShortcutHostPermission()) return null
        return try {
            la.getShortcuts(LauncherApps.ShortcutQuery().setPackage(r.pkg).setShortcutIds(listOf(r.id))
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST), r.user)?.firstOrNull()
        } catch (_: Exception) { null }
    }

    fun icon(c: Context, s: ShortcutInfo, px: Int): Bitmap? = try {
        c.getSystemService(LauncherApps::class.java).getShortcutIconDrawable(s, c.resources.displayMetrics.densityDpi)?.let { d ->
            IconShape.render(d, px, IconShape.current())
        }
    } catch (_: Exception) { null }

    /**
     * A placed shortcut wears its app's icon, 16 dp at the bottom right, so a lone "+" still
     * says whose it is (as Launcher3 does).
     */
    private fun badged(c: Context, key: String, icon: Bitmap): Bitmap {
        val r = parse(c, key) ?: return icon
        val px = (16 * c.resources.displayMetrics.density).toInt()
        val app = try {
            c.getSystemService(LauncherApps::class.java).getActivityList(r.pkg, r.user).firstOrNull()
                ?.getIcon(c.resources.displayMetrics.densityDpi)
        } catch (_: Exception) { null } ?: return icon
        val badge = IconShape.render(app, px, IconShape.current())
        val out = icon.copy(Bitmap.Config.ARGB_8888, true)
        android.graphics.Canvas(out).drawBitmap(badge, (out.width - px).toFloat(), (out.height - px).toFloat(),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** The icon shape the shown icons were drawn in; a new one in settings drops them. */
    private var shownShape = ""

    fun cached(key: String): Shown? {
        val now = IconShape.current()
        if (now != shownShape) { shownShape = now; shown.clear() }
        return shown[key]
    }

    /** [pkg] was installed or updated: its shortcuts may be there now, or look different. */
    fun forget(pkg: String) { shown.keys.removeAll { it.startsWith("sc:$pkg:") } }

    /** Label and icon off the main thread, then [done] on it. */
    fun load(c: Context, key: String, px: Int, done: (Shown) -> Unit) {
        val l = Launcher.instance
        l.executor.execute {
            val s = find(c, key)
            val v = Shown(s?.shortLabel?.toString() ?: "Shortcut", s?.let { icon(c, it, px)?.let { b -> badged(c, key, b) } })
            l.main.post { shown[key] = v; done(v) }
        }
    }

    fun launch(c: Context, key: String, bounds: Rect, opts: Bundle?): Boolean {
        val r = parse(c, key) ?: return false
        return try { c.getSystemService(LauncherApps::class.java).startShortcut(r.pkg, r.id, bounds, opts, r.user); true }
        catch (_: Exception) { false }
    }

    /** Pins with the system exactly the shortcuts of [key]'s app that sit somewhere on home. */
    fun syncPins(c: Context, key: String, placed: Collection<String?>) {
        val r = parse(c, key) ?: return
        val la = c.getSystemService(LauncherApps::class.java)
        if (!la.hasShortcutHostPermission()) return
        val ids = placed.filterNotNull().filter { isKey(it) }.mapNotNull { parse(c, it) }
            .filter { it.pkg == r.pkg && it.user == r.user }.map { it.id }.distinct()
        try { la.pinShortcuts(r.pkg, ids, r.user) } catch (_: Exception) {}
    }
}
