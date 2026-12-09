package app.dlauncher

import android.content.Context
import android.view.ViewGroup

/**
 * Children in [columns] equal columns. With [rows] set, a page: the height is split into exactly
 * that many rows and every child gets a full cell (home-spacing.md), whatever the child count.
 * Without, a list: rows of the children's own measured height.
 */
class Grid(context: Context, var columns: Int, var rows: Int = 0) : ViewGroup(context) {
    /** Slots drawn with a landing outline while an app is dragged (principles.md §5). */
    val outlined = HashSet<Int>()
    private val d = resources.displayMetrics.density
    private val outlinePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeWidth = 2 * d; color = 0x66FFFFFF
    }

    /** Empty slots drawn as dashed squares of [placeholderPx] (the dock row, home-quick.md). */
    val placeholders = HashSet<Int>()
    var placeholderPx = 0
    private val dashPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeWidth = 1.5f * d; color = 0x80A0A4AC.toInt()
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f)
    }

    init { setWillNotDraw(false) }

    fun placeholders(slots: Collection<Int>, px: Int) {
        if (placeholders != slots.toSet() || placeholderPx != px) { placeholders.clear(); placeholders.addAll(slots); placeholderPx = px; invalidate() }
    }

    fun outline(slots: Collection<Int>) { if (outlined != slots.toSet()) { outlined.clear(); outlined.addAll(slots); invalidate() } }

    override fun onDraw(canvas: android.graphics.Canvas) {
        if ((outlined.isEmpty() && placeholders.isEmpty()) || childCount == 0) return
        val cw = (width - paddingLeft - paddingRight) / columns
        val rh = if (rows > 0) (height - paddingTop - paddingBottom) / rows else getChildAt(0).height
        val p = placeholderPx.toFloat()
        for (i in placeholders) {
            val cx = paddingLeft + (i % columns) * cw + cw / 2f; val cy = paddingTop + (i / columns) * rh + rh / 2f
            canvas.drawRoundRect(cx - p / 2, cy - p / 2, cx + p / 2, cy + p / 2, p * 0.3f, p * 0.3f, dashPaint)
        }
        for (i in outlined) {
            val x = paddingLeft + (i % columns) * cw; val y = paddingTop + (i / columns) * rh
            canvas.drawRoundRect(x + 6 * d, y + 4 * d, x + cw - 6 * d, y + rh - 4 * d, 16 * d, 16 * d, outlinePaint)
        }
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (rows > 0) {
            val w = MeasureSpec.getSize(widthMeasureSpec); val h = MeasureSpec.getSize(heightMeasureSpec)
            val cw = (w - paddingLeft - paddingRight) / columns
            val ch = (h - paddingTop - paddingBottom) / rows
            for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY))
            setMeasuredDimension(w, h)
            return
        }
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
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(want, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (childCount == 0) return
        val w = r - l - paddingLeft - paddingRight
        val cw = w / columns
        val rowH = getChildAt(0).measuredHeight
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val x = paddingLeft + (i % columns) * cw
            val y = paddingTop + (i / columns) * rowH
            c.layout(x, y, x + cw, y + c.measuredHeight)
        }
    }

    /** How many rows of [rowH] fit in [height] px. */
    companion object {
        fun rowsThatFit(height: Int, rowH: Int) = (height / rowH).coerceAtLeast(1)
    }
}
