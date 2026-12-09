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
    // Small, medium or large (settings); labels follow the icon so a row keeps its rhythm.
    private val iconDp = Cell.iconDp()
    private val iconPx = (iconDp * d).toInt()
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = (if (iconDp < 48) 11 else 12) * resources.displayMetrics.scaledDensity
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
        val shortcut = Shortcuts.isKey(key)
        placeholder = app == null && key != null && !shortcut
        val sc = if (shortcut) Shortcuts.cached(key!!) else null
        this.label = label ?: app?.label ?: sc?.label ?: ""
        contentDescription = when {
            app == null && key == null -> null
            placeholder -> "${this.label}, not installed, opens Play Store"
            app?.work == true -> "${this.label}, work"
            else -> this.label
        }
        icon = sc?.icon
        if (shortcut && sc == null) Shortcuts.load(context, key!!, iconPx) { v ->
            if (this.key == key) { icon = v.icon; this.label = label ?: v.label; contentDescription = this.label; invalidate() }
        }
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
        val h = (if (showLabel) iconDp + 36 else iconDp + 20) * d
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(h.toInt(), heightMeasureSpec))
    }

    /** Where this cell sits, for drag and drop. */
    var place = Place.DRAWER
    var slot = -1
    /** The layout container it sits in ("dock", "row", "page2"); null in a list. */
    var container: String? = null
    val iconBitmap: Bitmap? get() = icon
    val iconSizePx get() = iconPx

    // After a long press the same touch can turn into a drag (docs/ux/app-actions.md): past
    // 12 dp from where the press was recognised the popup closes and the app follows the finger.
    private var armed = false
    private var dragging = false
    private var lastX = 0f
    private var lastY = 0f
    private var armX = 0f
    private var armY = 0f

    /** Called by the long-press handler: keep this touch, it may become a drag. */
    fun arm() {
        animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(100).start()
        armed = true; dragging = false; armX = lastX; armY = lastY
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        lastX = event.rawX; lastY = event.rawY
        if (armed) {
            val root = (context as HomeActivity).root
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && kotlin.math.hypot(lastX - armX, lastY - armY) > 12 * d) {
                        dragging = true
                        Actions.dismiss()
                        alpha = 0.3f
                        root.startDrag(this, lastX, lastY)
                    } else if (dragging) root.dragMove(lastX, lastY)
                }
                MotionEvent.ACTION_UP -> { if (dragging) root.drop(lastX, lastY); disarm() }
                MotionEvent.ACTION_CANCEL -> { if (dragging) root.cancelDrag(); disarm() }
            }
            return true
        }
        // Press feedback: the icon sinks a little the instant the finger lands, and springs back.
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (key != null) animate().scaleX(0.92f).scaleY(0.92f).alpha(0.8f).setDuration(80).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                animate().scaleX(1f).scaleY(1f).alpha(if (placeholder) 0.4f else 1f).setDuration(120).start()
        }
        return super.onTouchEvent(event)
    }

    private fun disarm() {
        armed = false; dragging = false
        animate().cancel(); scaleX = 1f; scaleY = 1f
        alpha = if (placeholder) 0.4f else 1f
        isPressed = false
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

    companion object {
        fun iconDp(): Int = when (Launcher.instance.layout.pref("iconSize", "medium")) {
            "small" -> 44; "large" -> 60; else -> 52
        }
    }
}
