package app.dlauncher

import android.content.res.Configuration
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView

/** A small popup list near the finger: shortcuts and actions. */
object Menu {
    class Item(val text: String, val dim: Boolean = false, val run: () -> Unit)

    fun show(anchor: View, x: Float, y: Float, items: List<Item>): PopupWindow? {
        if (items.isEmpty()) return null
        val c = anchor.context
        val d = c.resources.displayMetrics.density
        val dark = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val fg = if (dark) Color.WHITE else 0xFF1B1B1D.toInt()
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect(if (dark) 0xFF2A2A2E.toInt() else Color.WHITE, 16 * d)
            elevation = 8 * d
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
        }
        val pop = PopupWindow(ScrollView(c).apply { addView(box) }, (240 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT, true)
        pop.elevation = 8 * d
        pop.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        pop.isOutsideTouchable = true
        items.forEach { item ->
            box.addView(TextView(c).apply {
                text = item.text; textSize = 15f; setTextColor(fg); alpha = if (item.dim) 0.6f else 1f
                gravity = Gravity.CENTER_VERTICAL; minHeight = (48 * d).toInt()
                setPadding((20 * d).toInt(), 0, (20 * d).toInt(), 0)
                setOnClickListener { pop.dismiss(); item.run() }
            })
        }
        val loc = IntArray(2); anchor.getLocationOnScreen(loc)
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val screenH = c.resources.displayMetrics.heightPixels
        val screenW = c.resources.displayMetrics.widthPixels
        var px = (loc[0] + x - 120 * d).toInt().coerceIn((8 * d).toInt(), screenW - (248 * d).toInt())
        var py = (loc[1] + y).toInt()
        // Open upward when the finger is in the lower half, so the list stays near it.
        if (py > screenH / 2) py = (py - box.measuredHeight - 16 * d).toInt().coerceAtLeast((24 * d).toInt())
        else py += (16 * d).toInt()
        pop.showAtLocation(anchor, Gravity.NO_GRAVITY, px, py)
        return pop
    }
}
