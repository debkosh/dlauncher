package app.dlauncher

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/**
 * The drawer (docs/ux/drawer.md): search at the top, the recent row, then A to Z with a
 * letter strip; names only in Calm. Opens with the keyboard down unless the setting says up.
 */
@SuppressLint("ViewConstructor")
class DrawerView(private val home: HomeActivity) : LinearLayout(home) {
    private val l = home.l
    private val d = resources.displayMetrics.density
    var calm = false
        set(v) { field = v; rebuild() }
    private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val fg = if (dark) Color.WHITE else 0xFF1B1B1D.toInt()

    // A light drawer needs dark status and navigation icons while it shows; Quick's home keeps
    // light ones (light Calm sets its own, so closing over Calm leaves them dark).
    override fun setVisibility(v: Int) {
        super.setVisibility(v)
        if (dark || !isAttachedToWindow) return
        val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        @Suppress("DEPRECATION")
        rootView.systemUiVisibility = if (v == VISIBLE) rootView.systemUiVisibility or flags
            else if (!calm) rootView.systemUiVisibility and flags.inv() else rootView.systemUiVisibility
    }
    private val dim = if (dark) 0x99FFFFFF.toInt() else 0x99000000.toInt()

    private val bar = LinearLayout(home)
    private val query = EditText(home)
    private val clear = TextView(home)
    // Phone settings (the system's gear) and ours (sliders), so the two never get mixed up.
    private fun barIcon(res: Int, what: String, open: () -> Unit) = android.widget.ImageView(home).apply {
        setImageResource(res); setColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN)
        scaleType = android.widget.ImageView.ScaleType.CENTER; contentDescription = what; tooltipText = what
        background = with(android.util.TypedValue()) { home.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, this, true); home.getDrawable(resourceId) }
        setOnClickListener { open() }
    }
    private val phoneSettings = barIcon(R.drawable.ic_gear, "Phone settings") {
        try { home.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
    }
    private val launcherSettings = barIcon(R.drawable.ic_tune, "Launcher settings") { home.openSettings() }
    private val listWrap = FrameLayout(home)
    private val navBand = View(home)
    private val list = ListView(home)
    private val strip = LetterStrip(home, fg, dim)
    private val swipe = Swipe(home)
    private var closing = false
    private var listAtTopOnDown = false

    private var rows: List<Row> = emptyList()
    private var letterRow = IntArray(28) { -1 }
    private var topMatch: String? = null

    /** One list row: a run of apps (a grid row, or one name in Calm) or a line of text. */
    private class Row(val kind: Int, val keys: List<String> = emptyList(), val text: String = "", val dimmed: Boolean = false)

    init {
        orientation = VERTICAL
        setBackgroundColor(if (dark) 0xFF121214.toInt() else 0xFFF7F7F5.toInt())
        isClickable = true

        bar.orientation = HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.background = roundRect(if (dark) 0xFF2B2C30.toInt() else 0xFFE9EBF0.toInt(), 24 * d)
        bar.gravity = Gravity.CENTER_VERTICAL
        query.apply {
            hint = "Search apps"; setHintTextColor(dim); setTextColor(fg); textSize = 16f
            background = null; isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setPadding((12 * d).toInt(), 0, 0, 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    // While typing, the two settings buttons give way to one clear button.
                    val typing = !s.isNullOrEmpty()
                    clear.visibility = if (typing) VISIBLE else GONE
                    phoneSettings.visibility = if (typing) GONE else VISIBLE
                    launcherSettings.visibility = phoneSettings.visibility
                    rebuild()
                }
            })
            setOnEditorActionListener { v, action, ev ->
                val enter = action == EditorInfo.IME_ACTION_GO || (ev?.keyCode == KeyEvent.KEYCODE_ENTER && ev.action == KeyEvent.ACTION_DOWN)
                if (enter) topMatch?.let { home.launch(v, it) }
                enter
            }
        }
        clear.apply { text = "✕"; setTextColor(dim); textSize = 16f; gravity = Gravity.CENTER; visibility = GONE
            contentDescription = "Clear"; tooltipText = "Clear"; setOnClickListener { query.setText("") } }
        bar.addView(android.widget.ImageView(home).apply {
            setImageResource(R.drawable.ic_search); setColorFilter(dim, android.graphics.PorterDuff.Mode.SRC_IN)
        }, LayoutParams((24 * d).toInt(), (24 * d).toInt()).apply { marginStart = (12 * d).toInt() })
        bar.addView(query, LayoutParams(0, (48 * d).toInt(), 1f))
        bar.addView(clear, LayoutParams((40 * d).toInt(), (40 * d).toInt()))
        bar.addView(phoneSettings, LayoutParams((40 * d).toInt(), (40 * d).toInt()))
        bar.addView(launcherSettings, LayoutParams((40 * d).toInt(), (40 * d).toInt()).apply { marginEnd = (4 * d).toInt() })
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, (48 * d).toInt()).apply {
            val m = (16 * d).toInt(); setMargins(m, (12 * d).toInt(), m, (8 * d).toInt())
        })

        list.divider = null
        list.selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        list.isVerticalScrollBarEnabled = false
        list.overScrollMode = OVER_SCROLL_NEVER
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: AbsListView, s: Int) {
                if (s == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) hideKeyboard()
                state = s; if (s == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) flingToClose = false
            }
            private var state = 0
            override fun onScroll(v: AbsListView, a: Int, b: Int, c: Int) { flingReachedTop(state) }
        })
        listWrap.addView(list, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        listWrap.clipChildren = false // the letter bubble draws to the left of the strip
        listWrap.addView(strip, FrameLayout.LayoutParams((48 * d).toInt(), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END))
        strip.onLetter = { i -> jump(i) }
        addView(listWrap, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        // A solid band under the list, so the navigation buttons never sit on top of icons.
        addView(navBand, LayoutParams(LayoutParams.MATCH_PARENT, 0))
    }


    fun setInsets(top: Int, bottom: Int) {
        setPadding(0, top, 0, 0)
        navBand.layoutParams.height = bottom
        navBand.requestLayout()
    }

    fun refresh() = rebuild()

    /** About to be dragged open: start from the top with an empty query. */
    fun prepare() {
        if (query.text.isNotEmpty()) query.setText("")
        list.setSelection(0)
    }

    fun opened() {
        if (l.layout.pref("keyboardOnOpen", false)) showKeyboard()
    }

    fun reset() {
        hideKeyboard()
        query.setText("")
        query.clearFocus()
        list.setSelection(0)
    }

    /** Back closes the drawer at once. The keyboard, when up, takes the first back by itself
     *  (the system does that), so the drawer never asks for a second or third press. */
    fun back(): Boolean = false

    private fun showKeyboard() {
        query.requestFocus()
        context.getSystemService(InputMethodManager::class.java).showSoftInput(query, 0)
    }

    private fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(query.windowToken, 0)
    }

    // Content

    private fun cols() = if (calm) 1 else l.layout.columns

    private fun rebuild() {
        val q = query.text?.toString() ?: ""
        val hidden = l.layout.hiddenKeys()
        val apps = l.catalog.apps
        val out = ArrayList<Row>()
        letterRow.fill(-1)
        topMatch = null
        val c = cols()
        if (q.isBlank()) {
            if (!calm) {
                // One row of the apps opened most recently, whatever else shows them (his ask).
                val recent = l.recent.filter { it !in hidden && l.catalog.byKey.containsKey(it) }.take(c)
                if (recent.isNotEmpty()) { out += Row(ROW_APPS, recent); out += Row(ROW_DIVIDER) }
            }
            letterRow[0] = 0
            // A to Z, then names that start with a digit or symbol under #.
            val visible = apps.filter { it.key !in hidden }
            val (letters, other) = visible.partition { section(shown(it)) in 1..26 }
            val ordered = letters + other
            // One continuous grid, as his drawer is; a letter jumps to the row holding its first app.
            ordered.chunked(c).forEach { chunk ->
                for (a in chunk) { val sec = section(shown(a)); if (letterRow[sec] < 0) letterRow[sec] = out.size }
                out += Row(ROW_APPS, chunk.map { it.key })
            }
            strip.present = BooleanArray(28) { letterRow[it] >= 0 }
            strip.visibility = if (l.layout.pref(if (calm) "stripCalm" else "strip", !calm) && ordered.size > c * 8) VISIBLE else GONE
        } else {
            strip.visibility = GONE
            val byScore = apps.sortedByDescending { l.score(it.key) } // stable: A to Z within equal scores
            val ranked = Search.rank(q, byScore) { it.search }
            val shownApps = ranked.filter { it.key !in hidden }
            val hiddenApps = ranked.filter { it.key in hidden }
            topMatch = shownApps.firstOrNull()?.key
            shownApps.map { it.key }.chunked(c).forEach { out += Row(ROW_APPS, it) }
            hiddenApps.map { it.key }.chunked(c).forEach { out += Row(ROW_APPS, it, dimmed = true) }
            if (ranked.isEmpty()) {
                out += Row(ROW_TEXT, text = "No apps named '$q'")
                out += Row(ROW_PLAY, text = "Search Play Store for '$q'")
            }
        }
        rows = out
        adapter.notifyDataSetChanged()
    }

    private fun shown(a: App) = l.layout.label(a.key) ?: a.label

    /** 0 is recent (the top), 1..26 are A..Z, 27 is #. */
    private fun section(label: String): Int {
        val f = Search.fold(label.take(2)).firstOrNull() ?: return 27
        return if (f in 'a'..'z') f - 'a' + 1 else 27
    }

    private fun jump(i: Int) {
        hideKeyboard()
        val r = letterRow[i]
        if (r >= 0) list.setSelectionFromTop(r, 0)
    }


    // Closing: a swipe down that starts with the list at its top drags the drawer down.

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipe.down(e); closing = false; flingToClose = false
                listAtTopOnDown = !list.canScrollVertically(-1) && !inStrip(e)
            }
            // A flick down on a scrolled list scrolls it; if the fling is still moving when it
            // reaches the top, it carries on into closing the drawer.
            MotionEvent.ACTION_UP -> {
                flingToClose = swipe.axis == Swipe.VERTICAL && swipe.dy > 0 && !inStrip(e) &&
                    swipe.velocityY(e) > Swipe.CLOSE_FLING_DP
                swipe.end()
            }
            MotionEvent.ACTION_MOVE -> {
                swipe.move(e)
                // A pull down with the list at its top closes the drawer, also when the list
                // reaches its top during the same swipe: the drawer then follows from that point.
                if (swipe.axis == Swipe.VERTICAL && swipe.dy > 0 && !inStrip(e) &&
                    (listAtTopOnDown || !list.canScrollVertically(-1))) {
                    closing = true; closeBase = if (listAtTopOnDown) 0f else swipe.dy
                    hideKeyboard(); return true
                }
            }
        }
        return false
    }

    private var closeBase = 0f
    private var flingToClose = false

    /** Called as the list scrolls: a downward fling that hits the top closes the drawer. */
    private fun flingReachedTop(state: Int) {
        if (flingToClose && state == AbsListView.OnScrollListener.SCROLL_STATE_FLING && !list.canScrollVertically(-1)) {
            flingToClose = false
            home.root.drawerReleased(0f, Swipe.CLOSE_FLING_DP + 1)
        }
    }

    private fun inStrip(e: MotionEvent) = strip.visibility == VISIBLE && e.x >= width - strip.width

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!closing) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { swipe.down(e); listAtTopOnDown = true }
            if (e.actionMasked == MotionEvent.ACTION_MOVE && swipe.move(e) && swipe.axis == Swipe.VERTICAL && swipe.dy > 0) closing = true
            if (!closing) return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { swipe.move(e); home.root.drawerDragged(swipe.dy - closeBase) }
            MotionEvent.ACTION_UP -> { home.root.drawerReleased(swipe.dy - closeBase, swipe.velocityY(e)); swipe.end(); closing = false; closeBase = 0f }
            MotionEvent.ACTION_CANCEL -> { home.root.drawerReleased(0f, 0f); swipe.end(); closing = false }
        }
        return true
    }

    // The list

    private val adapter: BaseAdapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(p: Int) = rows[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getViewTypeCount() = 5
        override fun getItemViewType(p: Int) = rows[p].kind + if (calm && rows[p].kind == ROW_APPS) 4 - ROW_APPS else 0
        override fun areAllItemsEnabled() = false
        override fun isEnabled(p: Int) = false

        override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
            val r = rows[p]
            return when (r.kind) {
                ROW_APPS -> if (calm) nameRow(convert as? TextView, r) else gridRow(convert as? Grid, r)
                ROW_DIVIDER -> convert ?: View(home).apply {
                    setBackgroundColor(dim and 0x33FFFFFF)
                    layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, (1 * d).toInt().coerceAtLeast(1))
                }
                else -> ((convert as? TextView) ?: TextView(home).apply {
                    textSize = 15f; minHeight = (52 * d).toInt(); gravity = Gravity.CENTER_VERTICAL
                    setPadding((24 * d).toInt(), 0, (24 * d).toInt(), 0)
                }).apply {
                    text = r.text
                    setTextColor(if (r.kind == ROW_PLAY) fg else dim)
                    setOnClickListener(if (r.kind == ROW_PLAY) View.OnClickListener {
                        val q = Uri.encode(query.text.toString())
                        try { home.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$q"))) } catch (_: Exception) {}
                    } else null)
                }
            }
        }
    }

    init { list.adapter = adapter }

    private fun gridRow(convert: Grid?, r: Row): Grid {
        val g = convert ?: Grid(home, cols()).apply { setPadding(0, 0, (20 * d).toInt(), 0) }
        g.columns = cols()
        while (g.childCount < cols()) g.addView(Cell(home, true, fg).apply {
            setOnClickListener { v -> key?.let { home.launch(v, it) } }
            setOnLongClickListener { v -> key?.let { Actions.show(home, v as Cell, Place.DRAWER, -1) }; true }
        })
        for (i in 0 until g.childCount) {
            val c = g.getChildAt(i) as Cell
            val k = r.keys.getOrNull(i)
            c.bind(k?.let { l.catalog.byKey[it] }, k, k?.let { l.layout.label(it) })
            c.highlight = k != null && k == topMatch
            c.alpha = if (r.dimmed) 0.5f else 1f
        }
        return g
    }

    private fun nameRow(convert: TextView?, r: Row): TextView {
        val t = convert ?: TextView(home).apply {
            textSize = 18f; setTextColor(fg); minHeight = (52 * d).toInt(); gravity = Gravity.CENTER_VERTICAL
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding((28 * d).toInt(), 0, (56 * d).toInt(), 0)
            setOnClickListener { v -> (v.tag as? String)?.let { home.launch(v, it) } }
            setOnLongClickListener { v -> (v.tag as? String)?.let { Actions.showFor(home, v, it, Place.DRAWER, -1) }; true }
        }
        val k = r.keys.first()
        val app = l.catalog.byKey[k]
        val name = l.layout.label(k) ?: app?.label ?: k
        t.text = buildString { append(name); if (app?.work == true) append("  work"); if (r.dimmed) append("  hidden") }
        t.tag = k
        t.paint.isFakeBoldText = k == topMatch
        t.alpha = if (r.dimmed) 0.5f else 1f
        return t
    }

    companion object {
        const val ROW_APPS = 0
        const val ROW_DIVIDER = 1
        const val ROW_TEXT = 2
        const val ROW_PLAY = 3
    }
}

/**
 * ◷ A..Z # down the right edge. Touching or sliding jumps to a letter at once, with a bubble
 * and a tick for each letter that has apps; dimmed letters keep their place.
 */
@SuppressLint("ViewConstructor")
/** Only the letters that have apps, spread evenly down the strip, the recent row's clock on top
 *  (docs/ux/README.md, "Calls on the launcher survey"): fewer letters, bigger targets. */
class LetterStrip(context: Context, private val fg: Int, @Suppress("unused") private val dim: Int) : View(context) {
    var onLetter: (Int) -> Unit = {}
    var present = BooleanArray(28) { true }
        set(v) { field = v; shown = v.indices.filter { v[it] }; invalidate() }
    /** Indices into [letters] that are drawn, in order. */
    private var shown: List<Int> = (0 until 28).toList()
    private val d = resources.displayMetrics.density
    private val letters = listOf("◷") + ('A'..'Z').map { it.toString() } + "#"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 11 * resources.displayMetrics.scaledDensity }
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A6EA5.toInt() }
    private val bubbleText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Color.WHITE; textSize = 28 * resources.displayMetrics.scaledDensity }
    private var current = -1
    private var fingerY = 0f

    init { contentDescription = "Letters" }

    override fun onDraw(canvas: Canvas) {
        if (shown.isEmpty()) return
        val step = height / shown.size.toFloat()
        val x = width - 14 * d
        paint.color = fg
        shown.forEachIndexed { slot, i -> canvas.drawText(letters[i], x, step * slot + step / 2 + paint.textSize / 3, paint) }
        if (current >= 0) {
            val cy = fingerY.coerceIn(32 * d, height - 32 * d)
            val cx = width - 14 * d - 72 * d
            canvas.drawCircle(cx, cy, 32 * d, bubble)
            canvas.drawText(letters[current], cx, cy + bubbleText.textSize / 3, bubbleText)
        }
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent.requestDisallowInterceptTouchEvent(true)
                fingerY = e.y
                if (shown.isEmpty()) return true
                val i = shown[(e.y / (height / shown.size.toFloat())).toInt().coerceIn(0, shown.size - 1)]
                if (i != current) {
                    current = i
                    onLetter(i); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { current = -1; invalidate() }
        }
        return true
    }
}
