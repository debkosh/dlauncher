package app.dlauncher

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The long-press popup (docs/ux/popup.md), drawn in home's own window as the top layer: above
 * the app with an arrow when there is room, else below; shortcuts nearest the icon, the action
 * row at the far end. The finger that opened it can slide onto a row and release to run it.
 * A tap outside only closes it; back and home close it first.
 */
@SuppressLint("ViewConstructor")
internal class PopupLayer(
    private val home: HomeActivity,
    private val anchor: View,
    shortcuts: List<ShortcutInfo>,
    acts: List<Actions.Act>,
) : FrameLayout(home) {
    private val d = resources.displayMetrics.density
    private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val surface = if (dark) 0xFF2B2C30.toInt() else 0xFFF3F3F6.toInt()
    private val fg = if (dark) 0xFFE6E6EA.toInt() else 0xFF1B1B1F.toInt()
    private val variant = if (dark) 0xFFC4C6CF.toInt() else 0xFF5A5D66.toInt()
    private val la = home.getSystemService(LauncherApps::class.java)

    private val box = FrameLayout(home)           // the card and its arrow, animated together
    private val card = LinearLayout(home)
    private val arrow = Arrow()
    /** Every row or button the finger can slide onto, with what it does. */
    private val targets = ArrayList<Pair<View, () -> Unit>>()
    private var lit: View? = null
    private var everLit = false
    private var above = true
    private var closing = false

    init {
        card.orientation = LinearLayout.VERTICAL
        card.background = roundRect(surface, 20 * d)
        card.clipToOutline = true
        card.elevation = 8 * d
        box.clipChildren = false; clipChildren = false

        val shortcutRows = shortcuts.map { shortcutRow(it) }
        // Every action shows, at 52 dp or more each (popup.md): 280 dp holds five with its
        // 4 dp sides; six widen it to 312 dp, edge to edge.
        val roomy = acts.size * 52 + 8 <= 280
        val side = if (roomy) (8 * d) else 0f
        // A label never cuts off (a clipped "Uninstall" is a guess): at a large font it shrinks
        // from 11 sp to 9 sp; if it still won't fit the popup widens, up to the screen less 16 dp;
        // and if even that is short (a 2x font), the actions wrap into two rows.
        val measure = android.text.TextPaint()
        fun widest(sp: Float): Float { measure.textSize = sp * resources.displayMetrics.scaledDensity; return acts.maxOf { measure.measureText(it.label) } }
        val room = ((if (roomy) 280 else acts.size * 52) * d - side) / acts.size.coerceAtLeast(1) - 4 * d
        val labelSp = listOf(11f, 10.5f, 10f, 9.5f, 9f).firstOrNull { widest(it) <= room } ?: 9f
        val maxW = resources.displayMetrics.widthPixels - (16 * d).toInt()
        val need = ((widest(9f) + 4 * d) * acts.size + side).toInt()
        val w = if (widest(labelSp) <= room) ((if (roomy) 280 else acts.size * 52) * d).toInt() else need.coerceAtMost(maxW)
        val perRow = if (need <= maxW || widest(labelSp) <= room) acts.size else (acts.size + 1) / 2
        val actionRows = (acts.size + perRow - 1) / perRow.coerceAtLeast(1)
        val actionRow = LinearLayout(home).apply { orientation = LinearLayout.VERTICAL }
        acts.chunked(perRow.coerceAtLeast(1)).forEach { chunk -> actionRow.addView(LinearLayout(home).apply {
            orientation = LinearLayout.HORIZONTAL
            if (roomy) setPadding((4 * d).toInt(), 0, (4 * d).toInt(), 0)
            chunk.forEach { a ->
                val b = LinearLayout(home).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    background = stateLayer(); contentDescription = a.label
                    addView(ImageView(home).apply { setImageResource(a.icon); setColorFilter(fg, PorterDuff.Mode.SRC_IN) },
                        LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt()))
                    addView(TextView(home).apply {
                        text = a.label; textSize = labelSp; setTextColor(variant); maxLines = 1; gravity = Gravity.CENTER
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (4 * d).toInt() })
                    setOnClickListener { Actions.dismiss(); a.run() }
                }
                targets += b to { Actions.dismiss(); a.run() }
                addView(b, LinearLayout.LayoutParams(0, (64 * d).toInt(), 1f))
            }
            // A short last row keeps the same button width as the full ones.
            repeat(perRow - chunk.size) { addView(View(home), LinearLayout.LayoutParams(0, (64 * d).toInt(), 1f)) }
        }) }
        val divider = View(home).apply { setBackgroundColor(if (dark) 0x1FFFFFFF else 0x1F000000) }

        // Where it goes decides the order, so measure one way first.
        val cardH = ((shortcutRows.size * 52 + 64 * actionRows) * d).toInt() + if (shortcutRows.isEmpty()) 0 else d.toInt().coerceAtLeast(1)
        val icon = iconRect()
        val content = contentRect()
        val insetTop = home.root.rootWindowInsets?.systemWindowInsetTop ?: (24 * d).toInt()
        val arrowH = (10 * d).toInt()
        above = icon.top - 8 * d - arrowH - cardH >= insetTop + 8 * d
        val fitsBelow = content.bottom + 8 * d + arrowH + cardH <= resources.displayMetrics.heightPixels - 8 * d
        if (!above && !fitsBelow) above = true // a very large font: above, clamped, over the label but not the icon

        val divLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, d.toInt().coerceAtLeast(1))
        if (above) {
            card.addView(actionRow)
            if (shortcutRows.isNotEmpty()) card.addView(divider, divLp)
            shortcutRows.reversed().forEach { card.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (52 * d).toInt())) }
        } else {
            shortcutRows.forEach { card.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (52 * d).toInt())) }
            if (shortcutRows.isNotEmpty()) card.addView(divider, divLp)
            card.addView(actionRow)
        }

        // Horizontal: hug the cell's outer edge on its side of the screen, 8 dp from the screen edges.
        val screenW = resources.displayMetrics.widthPixels
        val cell = Rect(); anchor.getGlobalVisibleRect(cell)
        // In the drawer the letter strip on the right stays clear (popup.md).
        val inDrawer = generateSequence(anchor.parent) { it.parent }.any { it is DrawerView }
        val right = screenW - (8 * d).toInt() - if (inDrawer) (48 * d).toInt() else 0
        val left = (if (cell.centerX() < screenW / 2) cell.left - (8 * d).toInt() else cell.right + (8 * d).toInt() - w)
            .coerceIn((8 * d).toInt(), right - w)
        val top = if (above) (icon.top - 8 * d - arrowH - cardH).toInt().coerceAtLeast(insetTop + (8 * d).toInt())
            else (content.bottom + 8 * d).toInt()

        box.addView(card, LayoutParams(w, cardH, Gravity.TOP).apply { topMargin = if (above) 0 else arrowH })
        arrow.tipX = (icon.centerX() - left).toFloat()
        arrow.elevation = 8 * d
        box.addView(arrow, LayoutParams(w, arrowH, Gravity.TOP).apply { topMargin = if (above) cardH else 0 })
        addView(box, LayoutParams(w, cardH + arrowH).apply { leftMargin = left; topMargin = top })

        // Opens from the arrow: 150 ms, 0.9 to 1 and a fade, emphasized decelerate.
        box.pivotX = arrow.tipX; box.pivotY = if (above) (cardH + arrowH).toFloat() else 0f
        box.scaleX = 0.9f; box.scaleY = 0.9f; box.alpha = 0f
        box.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150).setInterpolator(PathInterpolator(0.05f, 0.7f, 0.1f, 1f)).start()
        // The pressed icon lifts while its popup is open.
        anchor.animate().scaleX(1.06f).scaleY(1.06f).setDuration(150).start()
    }

    private fun iconRect(): Rect = (anchor as? Cell)?.iconRectOnScreen() ?: Rect().also { anchor.getGlobalVisibleRect(it) }
    private fun contentRect(): Rect = (anchor as? Cell)?.contentRectOnScreen() ?: Rect().also { anchor.getGlobalVisibleRect(it) }

    private fun stateLayer() = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable((fg and 0x00FFFFFF) or 0x1A000000))
        addState(intArrayOf(), ColorDrawable(0))
    }

    private fun shortcutRow(s: ShortcutInfo): View = LinearLayout(home).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding((16 * d).toInt(), 0, (8 * d).toInt(), 0)
        background = stateLayer()
        addView(ImageView(home).apply {
            try { setImageDrawable(la.getShortcutIconDrawable(s, resources.displayMetrics.densityDpi)) } catch (_: Exception) {}
        }, LinearLayout.LayoutParams((32 * d).toInt(), (32 * d).toInt()).apply { marginEnd = (16 * d).toInt() })
        addView(TextView(home).apply {
            text = s.shortLabel ?: s.id; textSize = 16f; setTextColor(fg)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(ImageView(home).apply { setImageResource(R.drawable.ic_grip); setColorFilter(variant, PorterDuff.Mode.SRC_IN) },
            LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt()))
        val open = {
            Actions.dismiss()
            try {
                val r = Rect(); anchor.getGlobalVisibleRect(r)
                la.startShortcut(s, r, ActivityOptions.makeScaleUpAnimation(anchor, 0, 0, anchor.width, anchor.height).toBundle())
            } catch (_: Exception) {}
        }
        targets += this to open
        setOnClickListener { open() }
        // Long press a shortcut: it lifts out of the popup and is dragged like an app.
        var dragging = false
        val lift = Runnable {
            dragging = true; isPressed = false
            box.animate().alpha(0f).setDuration(100).start()
            val px = (Cell.iconDp() * d).toInt()
            home.root.startDrag(Shortcuts.key(home, s), Place.DRAWER, null, -1, Shortcuts.icon(home, s, px), px, lastX, lastY)
        }
        setOnTouchListener { _, e ->
            lastX = e.rawX; lastY = e.rawY
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dragging = false; postDelayed(lift, (ViewConfiguration.getLongPressTimeout() * 0.75).toLong()); false }
                MotionEvent.ACTION_MOVE -> { if (dragging) home.root.dragMove(e.rawX, e.rawY); dragging }
                MotionEvent.ACTION_UP -> { removeCallbacks(lift); if (dragging) { home.root.drop(e.rawX, e.rawY); Actions.dismiss(); true } else false }
                MotionEvent.ACTION_CANCEL -> { removeCallbacks(lift); if (dragging) { home.root.cancelDrag(); Actions.dismiss(); true } else false }
                else -> dragging
            }
        }
    }
    private var lastX = 0f
    private var lastY = 0f

    // The finger that opened it

    private fun boxRect(): RectF {
        val loc = IntArray(2); box.getLocationOnScreen(loc)
        return RectF(loc[0].toFloat(), loc[1].toFloat(), loc[0] + box.width.toFloat(), loc[1] + box.height.toFloat())
    }

    private fun targetAt(x: Float, y: Float): View? = targets.firstOrNull { (v, _) ->
        val r = Rect(); v.getGlobalVisibleRect(r) && r.contains(x.toInt(), y.toInt())
    }?.first

    fun track(x: Float, y: Float): Boolean {
        val r = boxRect()
        val icon = iconRect()
        // The popup, plus the gap between it and the icon, counts as selecting.
        val zone = RectF(r).apply { if (above) bottom = maxOf(bottom, icon.top.toFloat()) else top = minOf(top, icon.bottom.toFloat()) }
        val inZone = zone.contains(x, y)
        val t = if (r.contains(x, y)) targetAt(x, y) else null
        if (t !== lit) {
            lit?.isPressed = false
            lit = t
            t?.let { it.isPressed = true; everLit = true; it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        }
        if (inZone) return true
        // Once a row was lit, leaving by more than 24 dp turns it into a drag of the app.
        val far = 24 * d
        return everLit && RectF(r).apply { inset(-far, -far) }.contains(x, y)
    }

    fun release(x: Float, y: Float) {
        val t = lit
        lit?.isPressed = false; lit = null
        anchor.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        if (t != null) targets.firstOrNull { it.first === t }?.second?.invoke()
    }

    // A touch outside closes it, and nothing under it fires.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN && !boxRect().contains(e.rawX, e.rawY)) Actions.dismiss()
        return true
    }

    fun close() {
        if (closing) return
        closing = true
        anchor.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
        lit?.isPressed = false
        animate().alpha(0f).setDuration(100).withEndAction { (parent as? ViewGroup)?.removeView(this); Actions.closed(this) }.start()
    }

    /** The 12 × 10 dp arrow, pointing at the icon's centre. */
    private inner class Arrow : View(home) {
        var tipX = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = surface }
        private val path = Path()
        override fun onDraw(c: Canvas) {
            val hw = 6 * d
            val x = tipX.coerceIn(20 * d + hw, width - 20 * d - hw)
            path.reset()
            if (above) { path.moveTo(x - hw, 0f); path.lineTo(x + hw, 0f); path.lineTo(x, height.toFloat()) }
            else { path.moveTo(x - hw, height.toFloat()); path.lineTo(x + hw, height.toFloat()); path.lineTo(x, 0f) }
            path.close(); c.drawPath(path, paint)
        }
    }
}
