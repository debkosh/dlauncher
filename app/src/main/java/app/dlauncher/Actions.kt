package app.dlauncher

import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.EditText

/**
 * Long press on an app anywhere (docs/ux/app-actions.md): the app's own shortcuts first, then
 * what this place allows. Dragging to place comes with edit mode; until then "Add to dock"
 * and "Pin here" do the placing.
 */
object Actions {
    fun show(home: HomeActivity, cell: Cell, place: Place, index: Int) {
        val key = cell.key ?: return
        showFor(home, cell, key, place, index)
    }

    fun showFor(home: HomeActivity, anchor: View, key: String, place: Place, index: Int) {
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val l = home.l
        val layout = l.layout
        val app = l.catalog.byKey[key]
        val pkg = key.substringBefore('/')
        val items = ArrayList<Menu.Item>()

        if (app != null) for (s in shortcuts(home, app)) {
            items += Menu.Item(s.shortLabel?.toString() ?: s.id) {
                try {
                    val r = android.graphics.Rect(); anchor.getGlobalVisibleRect(r)
                    home.getSystemService(LauncherApps::class.java).startShortcut(s, r,
                        ActivityOptions.makeScaleUpAnimation(anchor, 0, 0, anchor.width, anchor.height).toBundle())
                } catch (_: Exception) {}
            }
        }

        val dock = layout.slots(Layout.DOCK, Layout.DOCK_SLOTS)
        val row = layout.slots(Layout.ROW, Layout.DOCK_SLOTS)
        when (place) {
            Place.FREQUENT -> {
                if (layout.pins()[index] == key) items += Menu.Item("Unpin") { layout.setSlot(Layout.FREQUENT, index, null); l.prepare { l.apply(); home.root.refresh() } }
                else items += Menu.Item("Pin here") { layout.setSlot(Layout.FREQUENT, index, key) }
                items += Menu.Item("Don't show in Frequent") { layout.setFlag(key, "exclude", true); l.prepare { l.apply(); home.root.refresh() } }
            }
            Place.DOCK -> items += Menu.Item("Remove from dock") { layout.removeFrom(Layout.DOCK, Layout.DOCK_SLOTS, key); l.prepare { l.apply(); home.root.refresh() } }
            Place.ROW -> items += Menu.Item("Remove from row") { layout.removeFrom(Layout.ROW, Layout.DOCK_SLOTS, key) }
            else -> {}
        }
        if (place != Place.DOCK && key !in dock && dock.any { it == null })
            items += Menu.Item("Add to dock") { layout.addTo(Layout.DOCK, Layout.DOCK_SLOTS, key); l.prepare { l.apply(); home.root.refresh() } }
        if (place != Place.ROW && key !in row && row.any { it == null })
            items += Menu.Item("Add to the dock's row") { layout.addTo(Layout.ROW, Layout.DOCK_SLOTS, key) }

        items += Menu.Item("Rename") { rename(home, key, app?.label ?: pkg) }
        items += if (layout.hidden(key)) Menu.Item("Unhide") { layout.setFlag(key, "hidden", null) }
        else Menu.Item("Hide") { layout.setFlag(key, "hidden", true); l.prepare { l.apply(); home.root.refresh() } }
        items += Menu.Item(if (layout.paused(key)) "Pause before opening: on" else "Pause before opening: off") {
            layout.setFlag(key, "pause", !layout.paused(key))
        }
        if (app != null) {
            items += Menu.Item("App info") { l.catalog.appInfo(app) }
            items += Menu.Item("Uninstall") {
                home.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
            }
        }
        Menu.show(anchor, anchor.width / 2f, anchor.height / 2f, items)
    }

    /** Up to four of the app's own shortcuts; none unless dlauncher is the default home. */
    private fun shortcuts(home: HomeActivity, app: App): List<ShortcutInfo> {
        val la = home.getSystemService(LauncherApps::class.java)
        if (!la.hasShortcutHostPermission()) return emptyList()
        return try {
            val q = LauncherApps.ShortcutQuery().setPackage(app.component.packageName).setActivity(app.component)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
            (la.getShortcuts(q, app.user) ?: emptyList()).filter { it.isEnabled }.sortedBy { it.rank }.take(4)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun rename(home: HomeActivity, key: String, original: String) {
        val l = home.l
        val edit = EditText(home).apply { setText(l.layout.label(key) ?: original); selectAll() }
        AlertDialog.Builder(home)
            .setTitle("Rename")
            .setView(edit)
            .setPositiveButton("Save") { _, _ ->
                val t = edit.text.toString().trim()
                l.layout.setFlag(key, "label", if (t.isEmpty() || t == original) null else t)
            }
            .setNeutralButton("Original") { _, _ -> l.layout.setFlag(key, "label", null) }
            .setNegativeButton("Cancel", null)
            .show()
        edit.requestFocus()
    }
}
