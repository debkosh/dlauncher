package app.dlauncher

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The parts settings pages are made of (settings.md, "Sub-page frame"): the colours for the
 * system theme, rows, segmented controls, switches, section headers, the snackbar, and the
 * backdrop that leaves windows onto the real wallpaper for the previews.
 */
class Palette(val dark: Boolean) {
    val bg = if (dark) 0xFF111318.toInt() else 0xFFF8F9FC.toInt()
    val card = if (dark) 0xFF1D2024.toInt() else 0xFFECEEF4.toInt()
    val onSurface = if (dark) 0xFFE2E2E6.toInt() else 0xFF1A1C1E.toInt()
    val variant = if (dark) 0xFFC4C6CF.toInt() else 0xFF44474E.toInt()
    val outline = if (dark) 0xFF8E9099.toInt() else 0xFF74777F.toInt()
    val outlineVariant = if (dark) 0xFF44474E.toInt() else 0xFFC4C6CF.toInt()
    val primary = if (dark) 0xFFA8C7FA.toInt() else 0xFF2F5FB5.toInt()
    val onPrimary = if (dark) 0xFF062E6F.toInt() else Color.WHITE
    val primaryContainer = if (dark) 0xFF2D4469.toInt() else 0xFFD8E2FF.toInt()
    val onPrimaryContainer = if (dark) 0xFFD8E2FF.toInt() else 0xFF001A41.toInt()
    val secondaryContainer = if (dark) 0xFF3E4759.toInt() else 0xFFD9E3F8.toInt()
    val onSecondaryContainer = if (dark) 0xFFD9E3F8.toInt() else 0xFF121C2B.toInt()
    val inverseSurface = if (dark) 0xFFE2E2E6.toInt() else 0xFF2F3033.toInt()
    val inverseOn = if (dark) 0xFF2F3033.toInt() else 0xFFF1F0F4.toInt()
    val inversePrimary = if (dark) 0xFF2F5FB5.toInt() else 0xFFA8C7FA.toInt()

    companion object {
        fun of(c: Context) = Palette((c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
    }
}

class Kit(val c: Context, val p: Palette) {
    val d = c.resources.displayMetrics.density
    fun px(dp: Float) = (dp * d).toInt()
    fun px(dp: Int) = (dp * d).toInt()

    fun ripple(radiusDp: Float = 0f): RippleDrawable {
        val mask = if (radiusDp > 0) roundRect(Color.WHITE, radiusDp * d) else ColorDrawable(Color.WHITE)
        return RippleDrawable(ColorStateList.valueOf((p.onSurface and 0x00FFFFFF) or 0x1F000000), null, mask)
    }

    fun text(s: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = sp; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    fun glyph(res: Int, color: Int, sizeDp: Int = 24) = ImageView(c).apply {
        setImageResource(res); imageTintList = ColorStateList.valueOf(color)
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(px(sizeDp), px(sizeDp))
    }

    /** 12 sp caps in the primary colour, for pages with two or more groups. */
    fun header(s: String) = text(s.uppercase(), 12f, p.primary, bold = true).apply {
        letterSpacing = 0.06f
        setPadding(px(56), px(20), px(16), px(8))
    }

    /**
     * A row: an optional 24 dp glyph at 16 dp, the title and subtitle from 56 dp, and a control at
     * the end. When the title and the control don't fit side by side (a large font), the control
     * drops under the title, right-aligned.
     */
    fun row(glyph: Int?, title: String, subtitle: (() -> String?)? = null, control: View? = null, onTap: (() -> Unit)? = null): Row =
        Row(this, glyph, title, subtitle, control, onTap)

    fun switch(on: Boolean, set: (Boolean) -> Unit) = Toggle(this, on, set)

    /** A filled button with 20 dp corners. */
    fun filledButton(label: String, glyph: Int? = null, onTap: () -> Unit) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), roundRect(p.primary, 24 * d), null)
        setPadding(px(20), 0, px(20), 0)
        if (glyph != null) addView(glyph(glyph, p.onPrimary, 18), LinearLayout.LayoutParams(px(18), px(18)).apply { marginEnd = px(8) })
        addView(text(label, 14f, p.onPrimary, bold = true))
        setOnClickListener { onTap() }
    }

    fun textButton(label: String, onTap: () -> Unit) = text(label, 14f, p.primary, bold = true).apply {
        gravity = Gravity.CENTER; minWidth = px(48); minHeight = px(40)
        setPadding(px(12), 0, px(12), 0)
        background = ripple(20f)
        setOnClickListener { onTap() }
    }
}

/** See [Kit.row]. */
@SuppressLint("ViewConstructor")
class Row(private val k: Kit, glyph: Int?, title: String, private val subtitle: (() -> String?)?, private val control: View?, onTap: (() -> Unit)?) : ViewGroup(k.c) {
    private val icon = glyph?.let { k.glyph(it, k.p.variant) }
    private val titleView = k.text(title, 16f, k.p.onSurface)
    private val subView = k.text("", 14f, k.p.variant)
    private val textLeft = k.px(56)
    private val side = k.px(16)
    private var stacked = false

    init {
        icon?.let { addView(it) }
        addView(titleView); addView(subView)
        control?.let { addView(it) }
        if (onTap != null) { background = k.ripple(); setOnClickListener { onTap() } }
        else if (control is Toggle) { background = k.ripple(); setOnClickListener { control.toggle() } }
        update()
    }

    /** Re-reads the subtitle (the current state). */
    fun update() {
        val s = subtitle?.invoke()
        subView.text = s ?: ""
        subView.visibility = if (s.isNullOrEmpty()) GONE else VISIBLE
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val unspec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        icon?.measure(MeasureSpec.makeMeasureSpec(k.px(24), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(k.px(24), MeasureSpec.EXACTLY))
        control?.measure(unspec, unspec)
        val cw = control?.measuredWidth ?: 0
        val textMax = w - textLeft - side
        // Side by side needs room for the control and at least 96 dp of title.
        stacked = control != null && textMax - cw - k.px(16) < k.px(96).coerceAtMost(titleView.paint.measureText(titleView.text.toString()).toInt() + 1)
        val textW = if (stacked || control == null) textMax else textMax - cw - k.px(16)
        val spec = MeasureSpec.makeMeasureSpec(textW, MeasureSpec.AT_MOST)
        titleView.measure(spec, unspec)
        if (subView.visibility != GONE) subView.measure(spec, unspec)
        val textH = titleView.measuredHeight + (if (subView.visibility != GONE) subView.measuredHeight else 0)
        val minH = k.px(if (subView.visibility != GONE) 72 else 56)
        val h = if (stacked) textH + (control?.measuredHeight ?: 0) + k.px(28) else maxOf(minH, textH + k.px(16), (control?.measuredHeight ?: 0) + k.px(16))
        setMeasuredDimension(w, maxOf(h, minH))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; val h = b - t
        val textH = titleView.measuredHeight + (if (subView.visibility != GONE) subView.measuredHeight else 0)
        val textTop = if (stacked) k.px(12) else (h - textH) / 2
        icon?.let { val it2 = if (stacked) textTop + (titleView.measuredHeight - k.px(24)) / 2 else (h - k.px(24)) / 2; it.layout(side, it2, side + k.px(24), it2 + k.px(24)) }
        titleView.layout(textLeft, textTop, textLeft + titleView.measuredWidth, textTop + titleView.measuredHeight)
        if (subView.visibility != GONE) {
            val st = textTop + titleView.measuredHeight
            subView.layout(textLeft, st, textLeft + subView.measuredWidth, st + subView.measuredHeight)
        }
        control?.let {
            val cl = w - side - it.measuredWidth
            val ct = if (stacked) textTop + textH + k.px(8) else (h - it.measuredHeight) / 2
            it.layout(cl, ct, cl + it.measuredWidth, ct + it.measuredHeight)
        }
    }
}

/**
 * Segmented buttons (settings.md): 36 dp tall, 20 dp corners, an outline, the chosen one filled.
 * One tap selects and applies. Each choice draws itself: a word, or a small picture.
 */
@SuppressLint("ViewConstructor")
class Segmented<T>(private val k: Kit, private val choices: List<T>, selected: T, private val widthDp: Int = 44,
                   private val draw: ((Canvas, RectF, T, Int) -> Unit)? = null, private val label: (T) -> String = { it.toString() },
                   private val pick: (T) -> Unit) : LinearLayout(k.c) {
    var selected: T = selected
        private set
    private val cells = ArrayList<View>()

    init {
        orientation = HORIZONTAL
        background = GradientDrawable().apply { cornerRadius = 20 * k.d; setStroke(k.px(1), k.p.outline) }
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) { o.setRoundRect(0, 0, view.width, view.height, 20 * k.d) }
        }
        clipToOutline = true
        choices.forEachIndexed { i, ch ->
            if (i > 0) addView(View(k.c).apply { setBackgroundColor(k.p.outline) }, LayoutParams(k.px(1), LayoutParams.MATCH_PARENT))
            val v = if (draw != null) object : View(k.c) {
                override fun onDraw(canvas: Canvas) {
                    val on = ch == this@Segmented.selected
                    draw.invoke(canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()), ch, if (on) k.p.onSecondaryContainer else k.p.onSurface)
                }
            } else k.text(label(ch), 14f, k.p.onSurface, bold = true).apply { gravity = Gravity.CENTER; setPadding(k.px(12), 0, k.px(12), 0); minWidth = k.px(widthDp) }
            v.contentDescription = label(ch)
            v.setOnClickListener { if (this.selected != ch) { this.selected = ch; paint(); pick(ch) } }
            cells += v
            addView(v, LayoutParams(if (draw != null) k.px(widthDp) else LayoutParams.WRAP_CONTENT, k.px(36)))
        }
        paint()
    }

    private fun paint() {
        cells.forEachIndexed { i, v ->
            val on = choices[i] == selected
            v.background = android.graphics.drawable.LayerDrawable(arrayOf(ColorDrawable(if (on) k.p.secondaryContainer else Color.TRANSPARENT), k.ripple()))
            (v as? TextView)?.setTextColor(if (on) k.p.onSecondaryContainer else k.p.onSurface)
            v.isSelected = on
            v.invalidate()
        }
    }
}

/** Draws a small rounded square, centred, [sizeDp] on a side: the icon size choices. */
fun drawSquare(k: Kit, c: Canvas, r: RectF, sizeDp: Float, color: Int) {
    val s = sizeDp * k.d
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    c.drawRoundRect(r.centerX() - s / 2, r.centerY() - s / 2, r.centerX() + s / 2, r.centerY() + s / 2, s * 0.25f, s * 0.25f, p)
}

/**
 * The page background, drawn everywhere except the windows registered in [holes], where the real
 * wallpaper (the window shows it) comes through, so a preview sits on his own picture.
 */
class Backdrop(c: Context, private val color: Int) : FrameLayout(c) {
    class Hole(val view: View, val radius: Float)
    val holes = ArrayList<Hole>()
    private val path = Path()
    private val loc = IntArray(2)
    private val base = IntArray(2)
    private val rect = RectF()
    private val coverPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    init { setWillNotDraw(false) }

    override fun dispatchDraw(canvas: Canvas) {
        canvas.save()
        getLocationInWindow(base)
        path.reset()
        for (h in holes) {
            val v = h.view
            if (!v.isAttachedToWindow || !v.isShown || v.width == 0) continue
            v.getLocationInWindow(loc)
            rect.set((loc[0] - base[0]).toFloat(), (loc[1] - base[1]).toFloat(), (loc[0] - base[0] + v.width).toFloat(), (loc[1] - base[1] + v.height).toFloat())
            path.addRoundRect(rect, h.radius, h.radius, Path.Direction.CW)
        }
        if (!path.isEmpty) canvas.clipOutPath(path)
        canvas.drawColor(color)
        canvas.restore()
        // A hole fades with its page: while the page is see-through, the backdrop covers the hole
        // as much, so the wallpaper never shows ahead of the page around it.
        for (h in holes) {
            var a = 1f; var v: View? = h.view
            while (v != null && v !== this) { a *= v.alpha; v = v.parent as? View }
            if (a >= 1f || !h.view.isShown || h.view.width == 0) continue
            h.view.getLocationInWindow(loc)
            rect.set((loc[0] - base[0]).toFloat(), (loc[1] - base[1]).toFloat(), (loc[0] - base[0] + h.view.width).toFloat(), (loc[1] - base[1] + h.view.height).toFloat())
            coverPaint.color = color; coverPaint.alpha = ((1f - a) * android.graphics.Color.alpha(color)).toInt()
            canvas.drawRoundRect(rect, h.radius, h.radius, coverPaint)
        }
        super.dispatchDraw(canvas)
    }
}

/** A one-line snackbar at the bottom with an optional Undo, gone after [ms] (4 s; Restore gives 10). */
fun Kit.snackbar(host: FrameLayout, bottomInset: Int, message: String, ms: Long = 4000, undo: (() -> Unit)?) {
    host.findViewWithTag<View>("snackbar")?.let { host.removeView(it) }
    val bar = LinearLayout(c).apply {
        tag = "snackbar"
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = roundRect(p.inverseSurface, 8 * d)
        elevation = 6 * d
        setPadding(px(16), 0, px(8), 0)
        addView(text(message, 14f, p.inverseOn).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    var done = false
    val remove = { if (!done) { done = true; bar.animate().alpha(0f).setDuration(150).withEndAction { host.removeView(bar) }.start() } }
    if (undo != null) bar.addView(text("Undo", 14f, p.inversePrimary, bold = true).apply {
        gravity = Gravity.CENTER; setPadding(px(12), 0, px(12), 0); minHeight = px(48)
        setOnClickListener { undo(); remove() }
    })
    host.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48), Gravity.BOTTOM).apply {
        val m = px(16); setMargins(m, 0, m, bottomInset + m)
    })
    bar.alpha = 0f; bar.animate().alpha(1f).setDuration(150).start()
    bar.postDelayed({ remove() }, ms)
}

/** A Material 3 switch, drawn: a 52 × 32 dp track, filled when on and outlined when off; the thumb grows from 16 to 24 dp as it slides. */
@SuppressLint("ViewConstructor")
class Toggle(private val k: Kit, on: Boolean, private val set: (Boolean) -> Unit) : View(k.c) {
    var isChecked = on
        private set
    private var f = if (on) 1f else 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    init {
        isClickable = true
        setOnClickListener { toggle() }
        contentDescription = null
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun toggle() {
        isChecked = !isChecked
        android.animation.ValueAnimator.ofFloat(f, if (isChecked) 1f else 0f).apply {
            duration = 150
            addUpdateListener { f = it.animatedValue as Float; invalidate() }
        }.start()
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED)
        set(isChecked)
    }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"; info.isCheckable = true; info.isChecked = isChecked
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(k.px(52), k.px(32))

    override fun onDraw(c: Canvas) {
        val d = k.d
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        val on = f > 0.5f
        paint.style = Paint.Style.FILL
        paint.color = if (on) k.p.primary else k.p.card
        c.drawRoundRect(r, 16 * d, 16 * d, paint)
        if (!on) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = k.p.outline
            r.inset(d, d); c.drawRoundRect(r, 15 * d, 15 * d, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = if (on) k.p.onPrimary else k.p.outline
        val radius = (8 + 4 * f) * d
        val cx = 16 * d + f * 20 * d
        c.drawCircle(cx, height / 2f, radius, paint)
    }
}
