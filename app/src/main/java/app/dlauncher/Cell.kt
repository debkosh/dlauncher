package app.dlauncher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View

/**
 * One app: an icon and an optional one-line label, drawn directly (no child views), so a
 * page of 40 costs 40 draws. Touch down dims it at once (docs/ux/home-quick.md).
 */
@SuppressLint("ViewConstructor")
class Cell(context: Context, private val showLabel: Boolean, private val labelColor: Int) : View(context) {
    var app: App? = null; private set
    var key: String? = null; private set
    private var icon: Bitmap? = null
    private var label: String = ""
    private var placeholder = false
    var highlight = false
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val iconPx = (52 * d).toInt()
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * resources.displayMetrics.scaledDensity
        color = labelColor
        textAlign = Paint.Align.CENTER
        if (Color.luminance(labelColor) > 0.5f) setShadowLayer(3 * d, 0f, d, 0x99000000.toInt())
    }
    private val iconPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val grey = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    private val hl = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val dst = Rect()

    fun bind(app: App?, key: String?, label: String?) {
        this.app = app; this.key = key
        placeholder = app == null && key != null
        this.label = label ?: app?.label ?: ""
        contentDescription = when {
            app == null && key == null -> null
            placeholder -> "${this.label}, not installed, opens Play Store"
            app?.work == true -> "${this.label}, work"
            else -> this.label
        }
        icon = null
        val a = app
        if (a != null) {
            val l = Launcher.instance
            l.icons.cached(a)?.let { icon = it } ?: l.icons.get(a) { b -> if (this.app === a) { icon = b; invalidate() } }
        }
        isClickable = key != null
        isLongClickable = key != null
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = (if (showLabel) 88 else 72) * d
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(h.toInt(), heightMeasureSpec))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (key != null) { alpha = 0.85f }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> alpha = if (placeholder) 0.4f else 1f
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        if (key == null) return
        val cx = width / 2
        val top = if (showLabel) ((height - iconPx - 20 * d) / 2).toInt() else (height - iconPx) / 2
        if (highlight) canvas.drawRoundRect(cx - iconPx * 0.8f, top - 6 * d, cx + iconPx * 0.8f, top + iconPx + 26 * d, 14 * d, 14 * d, hl)
        iconPaint.colorFilter = if (placeholder) grey else null
        iconPaint.alpha = if (placeholder) 102 else 255
        icon?.let {
            dst.set(cx - iconPx / 2, top, cx + iconPx / 2, top + iconPx)
            canvas.drawBitmap(it, null, dst, iconPaint)
        }
        if (showLabel) {
            text.alpha = if (placeholder) 102 else 255
            val t = TextUtils.ellipsize(label, text, width - 8 * d, TextUtils.TruncateAt.END)
            canvas.drawText(t, 0, t.length, cx.toFloat(), top + iconPx + 16 * d, text)
        }
    }
}
