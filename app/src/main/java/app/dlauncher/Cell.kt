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
    var label: String = ""; private set
    private var placeholder = false
    /** An app that isn't installed shows greyed, at 40 % (home-quick.md). */
    private val restAlpha get() = if (placeholder) 0.4f else 1f
    var highlight = false
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    // One of five sizes (settings); the label under it is 13 sp at every size.
    private val iconDp = Cell.iconDp()
    private val iconPx = (iconDp * d).toInt()
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13 * resources.displayMetrics.scaledDensity
        color = labelColor
        textAlign = Paint.Align.CENTER
        // Light ink: a soft black shadow; dark ink: a soft white glow (home-quick.md, home ink).
        if (Color.luminance(labelColor) > 0.5f) with(Ink) { shaded(false, d) }
        else if (labelColor == Ink.DARK_LABEL) with(Ink) { shaded(true, d) }
    }
    private val iconPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val grey = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    private val hl = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val tile = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val dst = Rect()

    fun bind(app: App?, key: String?, label: String?) {
        this.app = app; this.key = key
        val shortcut = Shortcuts.isKey(key)
        placeholder = app == null && key != null && !shortcut
        val sc = if (shortcut) Shortcuts.cached(key!!) else null
        val w = if (placeholder) Launcher.instance.wanted.byKey[key] else null
        this.label = label ?: app?.label ?: sc?.label ?: if (placeholder) Launcher.instance.nameOf(key!!) else ""
        contentDescription = when {
            app == null && key == null -> null
            placeholder -> "${this.label}, not installed, " + if (w?.onPlay == false) "searches Play Store" else "opens Play Store"
            app?.work == true -> "${this.label}, work"
            else -> this.label
        }
        icon = sc?.icon ?: w?.icon
        alpha = restAlpha
        if (shortcut && sc == null) Shortcuts.load(context, key!!, iconPx) { v ->
            if (this.key == key) { icon = v.icon; this.label = label ?: v.label; contentDescription = this.label; invalidate() }
        }
        val a = app
        if (a != null) {
            val l = Launcher.instance
            l.icons.cached(a)?.let { icon = it } ?: l.icons.get(a) { b -> if (this.app === a) { icon = b; invalidate() } }
        }
        isClickable = key != null
        isLongClickable = false // our own, quicker long press calls performLongClick
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = blockH() + 16 * d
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

    /** The icon and the whole content block (icon and label), in screen pixels. */
    fun iconRectOnScreen(): Rect {
        val loc = IntArray(2); getLocationOnScreen(loc)
        val l = loc[0] + (width - iconPx) / 2; val t = loc[1] + blockTop().toInt()
        return Rect(l, t, l + iconPx, t + iconPx)
    }
    fun contentRectOnScreen(): Rect = iconRectOnScreen().also { it.bottom = it.top + blockH().toInt() }

    /** Called by the long-press handler: keep this touch, it may become a drag. */
    fun arm() {
        animate().scaleX(1f).scaleY(1f).alpha(restAlpha).setDuration(100).start()
        armed = true; dragging = false; armX = lastX; armY = lastY
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    // The content block: the icon, 4 dp, then one line of label; centred in the cell both ways.
    private fun labelH() = if (showLabel) 4 * d + (text.fontMetrics.descent - text.fontMetrics.ascent) else 0f
    private fun blockH() = iconPx + labelH()
    private fun blockTop() = (height - blockH()) / 2

    /** An app's touch target: its content block padded 4 dp (principles.md §4). The rest of the
     *  cell is empty space, so a press there reaches home (long press: the pages view). */
    private fun inTarget(x: Float, y: Float): Boolean {
        val half = maxOf(iconPx.toFloat(), if (showLabel) minOf(width - 8 * d, text.measureText(label)) else 0f) / 2 + 4 * d
        val top = blockTop() - 4 * d
        return x >= width / 2f - half && x <= width / 2f + half && y >= top && y <= top + blockH() + 8 * d
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !armed && (key == null || !inTarget(event.x, event.y))) return false
        lastX = event.rawX; lastY = event.rawY
        // Long press at 0.75 of the system's timeout (principles.md §3), so a longer setting
        // for accessibility still lengthens it.
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { longPressed = false; downX = event.x; downY = event.y; postDelayed(longPress, (android.view.ViewConfiguration.getLongPressTimeout() * 0.75).toLong()) }
            MotionEvent.ACTION_MOVE -> if (kotlin.math.hypot(event.x - downX, event.y - downY) > slop) removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
        }
        if (longPressed && event.actionMasked == MotionEvent.ACTION_UP && !armed) { longPressed = false; isPressed = false; return true }
        if (armed) {
            val root = (context as HomeActivity).root
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    // Sliding into the popup selects a row; moving 12 dp anywhere else drags the app.
                    if (dragging) root.dragMove(lastX, lastY)
                    else if (!Actions.track(lastX, lastY) && kotlin.math.hypot(lastX - armX, lastY - armY) > 12 * d) {
                        dragging = true
                        Actions.dismiss()
                        root.startDrag(this, lastX, lastY)
                    }
                }
                MotionEvent.ACTION_UP -> { if (dragging) root.drop(lastX, lastY) else Actions.release(lastX, lastY); disarm(keepScale = !dragging) }
                MotionEvent.ACTION_CANCEL -> { if (dragging) root.cancelDrag(); disarm() }
            }
            return true
        }
        // Press feedback: the icon sinks a little the instant the finger lands, and springs back.
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (key != null) animate().scaleX(0.92f).scaleY(0.92f).alpha(0.8f).setDuration(80).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                animate().scaleX(1f).scaleY(1f).alpha(restAlpha).setDuration(120).start()
        }
        return super.onTouchEvent(event)
    }

    private var downX = 0f
    private var downY = 0f
    private var longPressed = false
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private val longPress = Runnable { longPressed = true; cancelPendingInputEvents(); performLongClick() }

    private fun disarm(keepScale: Boolean = false) {
        armed = false; dragging = false
        if (!keepScale) { animate().cancel(); scaleX = 1f; scaleY = 1f }
        alpha = restAlpha
        isPressed = false
    }

    override fun onDraw(canvas: Canvas) {
        if (key == null) return
        val cx = width / 2
        val top = blockTop().toInt()
        if (highlight) canvas.drawRoundRect(cx - iconPx * 0.8f, top - 6 * d, cx + iconPx * 0.8f, top + iconPx + 26 * d, 14 * d, 14 * d, hl)
        iconPaint.colorFilter = if (placeholder) grey else null
        icon?.let {
            dst.set(cx - iconPx / 2, top, cx + iconPx / 2, top + iconPx)
            canvas.drawBitmap(it, null, dst, iconPaint)
        }
        if (icon == null && placeholder) {
            // No icon is known for it: its initial on a tile, so the slot never looks empty.
            tile.color = 0xFF8E9099.toInt()
            canvas.drawRoundRect(cx - iconPx / 2f, top.toFloat(), cx + iconPx / 2f, top + iconPx.toFloat(), iconPx * 0.25f, iconPx * 0.25f, tile)
            tile.color = Color.WHITE; tile.textSize = iconPx * 0.5f
            canvas.drawText(label.take(1).uppercase(), cx.toFloat(), top + iconPx / 2f - (tile.fontMetrics.ascent + tile.fontMetrics.descent) / 2, tile)
        }
        if (showLabel) {
            val t = TextUtils.ellipsize(label, text, width - 8 * d, TextUtils.TruncateAt.END)
            canvas.drawText(t, 0, t.length, cx.toFloat(), top + iconPx + 4 * d - text.fontMetrics.ascent, text)
        }
    }

    companion object {
        /** The five icon sizes in dp (home-spacing.md); 52 is the default. */
        val SIZES = listOf(40, 46, 52, 58, 64)

        /** The label's height under an icon when names show, else 0: what each row adds below the icon. */
        fun labelPx(): Float {
            val l = Launcher.instance
            if (!l.layout.pref("iconNames", true)) return 0f
            val m = TextPaint().apply { textSize = 13 * l.resources.displayMetrics.scaledDensity }.fontMetrics
            return 4 * l.resources.displayMetrics.density + (m.descent - m.ascent)
        }

        /** His icon size; anything else stored, the old "small", "medium" and "large" included, means 52. */
        fun iconDp(): Int = Launcher.instance.layout.pref("iconSize", 52).takeIf { it in SIZES } ?: 52
    }
}
