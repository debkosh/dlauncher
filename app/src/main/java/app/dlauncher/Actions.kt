package app.dlauncher

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.EditText

/**
 * Long press on an app anywhere (docs/ux/app-actions.md, "The popup"): the app's own shortcuts
 * nearest the finger, then one row of launcher actions as icons at the far end. The actions
 * change with the place. Dragging does the placing; the Dock action is the one-tap way into the
 * dock, or into its row once the dock is full.
 */
object Actions {
    private var current: PopupLayer? = null

    /** Closes the open popup (100 ms), as on back, home, a tap outside, or a drag starting. */
    fun dismiss() { current?.close(); current = null }

    internal fun closed(p: PopupLayer) { if (current === p) current = null }

    class Act(val icon: Int, val label: String, val run: () -> Unit)

    fun show(home: HomeActivity, cell: Cell, place: Place, index: Int, container: String? = null) {
        val key = cell.key ?: return
        cell.arm()
        showFor(home, cell, key, place, index, container)
    }

    private fun hasWidgets(home: HomeActivity, pkg: String) = try {
        android.appwidget.AppWidgetManager.getInstance(home).getInstalledProvidersForPackage(pkg, null).isNotEmpty()
    } catch (_: Exception) { false }

    fun showFor(home: HomeActivity, anchor: View, key: String, place: Place, index: Int, container: String? = null) {
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val l = home.l
        val layout = l.layout
        val app = l.catalog.byKey[key]
        val pkg = key.substringBefore('/')
        val reRank = { l.prepare { l.apply(); home.root.refresh() } }

        val acts = ArrayList<Act>()
        if (Shortcuts.isKey(key)) {
            // A placed shortcut: it can only be taken off, or dragged elsewhere.
            container?.let { c -> acts += Act(R.drawable.ic_remove, "Remove") { home.root.clearSlot(c, index, key) } }
            popup(home, anchor, emptyList(), acts)
            return
        }
        if (app == null) {
            // Not installed: get it, or let it go.
            val w = l.wanted.byKey[key]
            acts += Act(R.drawable.ic_open_new, "Play Store") { home.launch(anchor, key) }
            acts += Act(R.drawable.ic_search, "Web search") {
                val q = Uri.encode("${l.nameOf(key)} Android app")
                try { home.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$q"))) } catch (_: Exception) {}
            }
            acts += Act(R.drawable.ic_remove, "Remove") {
                if (w != null && (place == Place.DRAWER || place == Place.FREQUENT || place == Place.CALM)) { l.wanted.remove(key); reRank() }
                else if (container != null) home.root.clearSlot(container, index, key)
                else if (layout.pins()[index] == key) { layout.setSlot(Layout.FREQUENT, index, null); reRank() }
            }
            popup(home, anchor, emptyList(), acts)
            return
        }
        val dock = layout.slots(Layout.DOCK, Layout.DOCK_SLOTS)
        val row = layout.slots(Layout.ROW, Layout.DOCK_SLOTS)
        when (place) {
            Place.FREQUENT -> {
                // Frequent is ranked, never arranged; an old pin can still be let go.
                if (layout.pins()[index] == key) acts += Act(R.drawable.ic_pin, "Unpin") { layout.setSlot(Layout.FREQUENT, index, null); reRank() }
                acts += Act(R.drawable.ic_remove, "Not here") { layout.setFlag(key, "exclude", true); reRank() }
            }
            Place.PAGE -> acts += Act(R.drawable.ic_remove, "Remove") { home.root.clearSlot(container ?: Layout.PAGE, index, key) }
            Place.DOCK -> acts += Act(R.drawable.ic_remove, "Remove") { layout.removeFrom(Layout.DOCK, Layout.DOCK_SLOTS, key); reRank() }
            Place.ROW -> acts += Act(R.drawable.ic_remove, "Remove") { layout.removeFrom(Layout.ROW, Layout.DOCK_SLOTS, key) }
            else -> {}
        }
        if (place != Place.DOCK && key !in dock) {
            if (dock.any { it == null }) acts += Act(R.drawable.ic_dock, "Dock") { layout.addTo(Layout.DOCK, Layout.DOCK_SLOTS, key); reRank() }
            else if (place != Place.ROW && key !in row && row.any { it == null })
                acts += Act(R.drawable.ic_dock, "Dock row") { layout.addTo(Layout.ROW, Layout.DOCK_SLOTS, key) }
        }
        acts += if (layout.hidden(key)) Act(R.drawable.ic_show, "Unhide") { layout.setFlag(key, "hidden", null) }
        else Act(R.drawable.ic_hide, "Hide") { layout.setFlag(key, "hidden", true); reRank() }
        acts += Act(R.drawable.ic_edit, "Rename") { rename(home, key, app.label) }
        if (layout.surface == "calm" || layout.paused(key))
            acts += Act(R.drawable.ic_pause, if (layout.paused(key)) "No pause" else "Pause") { layout.setFlag(key, "pause", !layout.paused(key)) }
        if (layout.surface != "calm" && hasWidgets(home, pkg)) acts += Act(R.drawable.ic_widgets, "Widgets") { home.root.widgetsOf(pkg) }
        acts += Act(R.drawable.ic_info, "Info") { l.catalog.appInfo(app) }
        acts += Act(R.drawable.ic_delete, "Uninstall") { home.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) }

        popup(home, anchor, shortcuts(home, app), acts)
    }

    private fun popup(home: HomeActivity, anchor: View, shortcuts: List<ShortcutInfo>, acts: List<Act>) {
        dismiss()
        val layer = PopupLayer(home, anchor, shortcuts, acts)
        home.root.addView(layer, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        current = layer
    }

    val isOpen get() = current != null

    /** The finger that opened the popup moved to ([x], [y]) on screen: highlight what is under it.
     *  True while it is in the popup or the gap to the icon, so the move is a selection, not a drag. */
    fun track(x: Float, y: Float): Boolean = current?.track(x, y) ?: false

    /** That finger lifted at ([x], [y]): run what it was on, if anything. */
    fun release(x: Float, y: Float) { current?.release(x, y) }

    /** Up to four of the app's own shortcuts, in its rank order; none unless dlauncher is home. */
    private fun shortcuts(home: HomeActivity, app: App): List<ShortcutInfo> {
        val la = home.getSystemService(LauncherApps::class.java)
        if (!la.hasShortcutHostPermission()) return emptyList()
        return try {
            val q = LauncherApps.ShortcutQuery().setPackage(app.component.packageName).setActivity(app.component)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
            (la.getShortcuts(q, app.user) ?: emptyList()).filter { it.isEnabled }
                .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank })).take(4)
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
