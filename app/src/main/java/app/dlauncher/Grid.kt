package app.dlauncher

import android.content.Context
import android.view.ViewGroup

/** Children in [columns] equal columns, rows of the children's own measured height, gaps shared. */
class Grid(context: Context, var columns: Int, private val spreadRows: Boolean = false) : ViewGroup(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val cw = w / columns
        var rowH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            c.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            rowH = maxOf(rowH, c.measuredHeight)
        }
        val rows = (childCount + columns - 1) / columns
        val want = rows * rowH + paddingTop + paddingBottom
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), if (spreadRows) MeasureSpec.getSize(heightMeasureSpec) else resolveSize(want, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (childCount == 0) return
        val w = r - l - paddingLeft - paddingRight
        val cw = w / columns
        val rowH = getChildAt(0).measuredHeight
        val rows = (childCount + columns - 1) / columns
        val gap = if (spreadRows && rows > 1) ((b - t - paddingTop - paddingBottom - rows * rowH) / (rows)).coerceAtLeast(0) else 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val x = paddingLeft + (i % columns) * cw
            val y = paddingTop + (i / columns) * (rowH + gap) + gap / 2
            c.layout(x, y, x + cw, y + c.measuredHeight)
        }
    }

    /** How many rows of [rowH] fit in [height] px. */
    companion object {
        fun rowsThatFit(height: Int, rowH: Int) = (height / rowH).coerceAtLeast(1)
    }
}
