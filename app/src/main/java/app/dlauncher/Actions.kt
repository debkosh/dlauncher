package app.dlauncher

import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PorterDuff
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

/**
 * Long press on an app anywhere (docs/ux/app-actions.md, "The popup"): the app's own shortcuts
 * nearest the finger, then one row of launcher actions as icons at the far end. The actions
 * change with the place. Dragging to place comes with edit mode; until then the dock action
 * and "Pin here" do the placing.
 */
object Actions {
    private var current: PopupWindow? = null

    /** Closes the open popup, as when its long press turns into a drag. */
    fun dismiss() { current?.dismiss(); current = null }

    private class Act(val icon: Int, val label: String, val run: () -> Unit)

    fun show(home: HomeActivity, cell: Cell, place: Place, index: Int, container: String? = null) {
        val key = cell.key ?: return
        cell.arm()
        showFor(home, cell, key, place, index, container)
    }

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
        acts += Act(R.drawable.ic_edit, "Rename") { rename(home, key, app?.label ?: pkg) }
        if (layout.surface == "calm" || layout.paused(key))
            acts += Act(R.drawable.ic_pause, if (layout.paused(key)) "No pause" else "Pause") { layout.setFlag(key, "pause", !layout.paused(key)) }
        if (app != null) {
            acts += Act(R.drawable.ic_info, "Info") { l.catalog.appInfo(app) }
            acts += Act(R.drawable.ic_delete, "Uninstall") { home.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) }
        }

        popup(home, anchor, if (app != null) shortcuts(home, app) else emptyList(), acts)
    }

    private fun popup(home: HomeActivity, anchor: View, shortcuts: List<ShortcutInfo>, acts: List<Act>) {
        val d = home.resources.displayMetrics.density
        val dark = (home.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val fg = if (dark) 0xFFECECEE.toInt() else 0xFF1B1B1D.toInt()
        val sub = if (dark) 0xB3ECECEE.toInt() else 0xB31B1B1D.toInt()
        val la = home.getSystemService(LauncherApps::class.java)

        val card = LinearLayout(home).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect(if (dark) 0xFF26262A.toInt() else 0xFFFFFFFF.toInt(), 20 * d)
            elevation = 10 * d
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
        }
        val width = (280 * d).toInt()
        val pop = PopupWindow(card, width, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        pop.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        pop.elevation = 10 * d
        pop.isOutsideTouchable = true
        pop.animationStyle = android.R.style.Animation_Dialog

        val shortcutRows = shortcuts.map { s ->
            LinearLayout(home).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (44 * d).toInt()
                setPadding((16 * d).toInt(), 0, (16 * d).toInt(), 0)
                background = ripple(home)
                addView(ImageView(home).apply {
                    try { setImageDrawable(la.getShortcutIconDrawable(s, home.resources.displayMetrics.densityDpi)) } catch (_: Exception) {}
                }, LinearLayout.LayoutParams((22 * d).toInt(), (22 * d).toInt()).apply { marginEnd = (14 * d).toInt() })
                addView(TextView(home).apply {
                    text = s.shortLabel ?: s.id; textSize = 14f; setTextColor(fg)
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                })
                // Touch a shortcut and move 12 dp: the popup fades and the shortcut follows the
                // finger, to be dropped on home like an app. The popup keeps the gesture until lift.
                var downX = 0f; var downY = 0f; var dragging = false
                setOnTouchListener { v, e ->
                    when (e.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; dragging = false; false }
                        android.view.MotionEvent.ACTION_MOVE -> {
                            if (!dragging && kotlin.math.hypot(e.rawX - downX, e.rawY - downY) > 12 * d) {
                                dragging = true
                                v.isPressed = false; v.cancelLongPress()
                                card.animate().alpha(0f).setDuration(120).start()
                                val px = (Cell.iconDp() * d).toInt()
                                home.root.startDrag(Shortcuts.key(home, s), Place.DRAWER, null, -1, Shortcuts.icon(home, s, px), px, e.rawX, e.rawY)
                            } else if (dragging) home.root.dragMove(e.rawX, e.rawY)
                            dragging
                        }
                        android.view.MotionEvent.ACTION_UP -> if (dragging) { home.root.drop(e.rawX, e.rawY); pop.dismiss(); true } else false
                        android.view.MotionEvent.ACTION_CANCEL -> if (dragging) { home.root.cancelDrag(); pop.dismiss(); true } else false
                        else -> dragging
                    }
                }
                setOnClickListener {
                    pop.dismiss()
                    try {
                        val r = android.graphics.Rect(); anchor.getGlobalVisibleRect(r)
                        la.startShortcut(s, r, ActivityOptions.makeScaleUpAnimation(anchor, 0, 0, anchor.width, anchor.height).toBundle())
                    } catch (_: Exception) {}
                }
            }
        }

        val actionRow = LinearLayout(home).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((4 * d).toInt(), 0, (4 * d).toInt(), 0)
            acts.forEach { a ->
                addView(LinearLayout(home).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    minimumHeight = (56 * d).toInt()
                    background = ripple(home)
                    contentDescription = a.label
                    addView(ImageView(home).apply {
                        setImageResource(a.icon); setColorFilter(fg, PorterDuff.Mode.SRC_IN)
                    }, LinearLayout.LayoutParams((20 * d).toInt(), (20 * d).toInt()))
                    addView(TextView(home).apply {
                        text = a.label; textSize = 10f; setTextColor(sub); maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
                        setPadding(0, (4 * d).toInt(), 0, 0)
                    })
                    setOnClickListener { pop.dismiss(); a.run() }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        val divider = View(home).apply { setBackgroundColor(if (dark) 0x1FFFFFFF else 0x14000000) }

        // Above the app when there is room: actions at the top (far end), shortcuts nearest the finger.
        card.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val loc = IntArray(2); anchor.getLocationOnScreen(loc)
        val estimate = ((shortcutRows.size * 44 + 56 + 14 + if (shortcutRows.isEmpty()) 0 else 1) * d).toInt()
        val above = loc[1] - estimate - 8 * d > 48 * d
        val dividerLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, d.toInt().coerceAtLeast(1)).apply {
            topMargin = (4 * d).toInt(); bottomMargin = (4 * d).toInt()
        }
        if (above) {
            card.addView(actionRow)
            if (shortcutRows.isNotEmpty()) card.addView(divider, dividerLp)
            shortcutRows.reversed().forEach { card.addView(it) }
        } else {
            shortcutRows.forEach { card.addView(it) }
            if (shortcutRows.isNotEmpty()) card.addView(divider, dividerLp)
            card.addView(actionRow)
        }

        val screenW = home.resources.displayMetrics.widthPixels
        val x = (loc[0] + anchor.width / 2 - width / 2).coerceIn((8 * d).toInt(), screenW - width - (8 * d).toInt())
        val y = if (above) (loc[1] - estimate - 4 * d).toInt() else loc[1] + anchor.height + (4 * d).toInt()
        // Not focusable, so the finger that opened it can keep moving into a drag.
        pop.isFocusable = false
        pop.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
        current = pop
    }

    private fun ripple(home: HomeActivity) = with(android.util.TypedValue()) {
        home.theme.resolveAttribute(android.R.attr.selectableItemBackground, this, true)
        home.getDrawable(resourceId)
    }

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
