package app.dlauncher

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * One page's widgets, laid over its grid by span (docs/ux/widgets.md). A full-page widget is laid
 * out edge to edge, under the status bar, the dots and the dock. The layer follows its grid's
 * moves and zoom, so the page and its widgets travel as one.
 */
@SuppressLint("ViewConstructor")
class WidgetLayer(context: Context, val grid: Grid) : ViewGroup(context) {
    private val d = resources.displayMetrics.density

    fun cellW() = (grid.measuredWidth - grid.paddingLeft - grid.paddingRight) / grid.columns.toFloat()
    fun cellH() = (grid.measuredHeight - grid.paddingTop - grid.paddingBottom) / grid.rows.coerceAtLeast(1).toFloat()

    /** Where [span] is drawn, a little in from its cells' edges so neighbours never touch. */
    fun spanRect(span: Span): Rect {
        val cw = cellW(); val ch = cellH()
        return Rect((grid.paddingLeft + span.col * cw + 6 * d).toInt(), (grid.paddingTop + span.row * ch + 4 * d).toInt(),
            (grid.paddingLeft + span.right * cw - 6 * d).toInt(), (grid.paddingTop + span.bottom * ch - 4 * d).toInt())
    }

    fun rectOf(p: Placed): Rect = if (p.full) Rect(0, 0, measuredWidth, measuredHeight) else spanRect(p.span)

    /** The cell under a point of this layer, clamped to the page. */
    fun cellAt(x: Float, y: Float): Pair<Int, Int> =
        ((x - grid.paddingLeft) / cellW()).toInt().coerceIn(0, grid.columns - 1) to ((y - grid.paddingTop) / cellH()).toInt().coerceIn(0, grid.rows - 1)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
        if (grid.measuredWidth > 0) CellPitch.apply { wDp = cellW() / d; hDp = cellH() / d; columns = grid.columns; rows = grid.rows }
        for (i in 0 until childCount) {
            val c = getChildAt(i) as WidgetFrame
            val r = rectOf(c.placed)
            c.measure(MeasureSpec.makeMeasureSpec(r.width().coerceAtLeast(0), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(r.height().coerceAtLeast(0), MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i) as WidgetFrame
            val rc = rectOf(c.placed)
            c.layout(rc.left, rc.top, rc.right, rc.bottom)
        }
    }

    /** Takes the grid's place, zoom and lift; both sit at the top left of the same parent. */
    fun follow() {
        pivotX = grid.pivotX; pivotY = grid.pivotY
        translationX = grid.translationX; translationY = grid.translationY
        scaleX = grid.scaleX; scaleY = grid.scaleY
        elevation = grid.elevation
        visibility = grid.visibility
    }
}

/**
 * Holds one widget's view on a page. A tap goes to the widget; a long press lifts it: released in
 * place it is selected, moved 12 dp it is dragged, as an app is (app-actions.md).
 */
@SuppressLint("ViewConstructor")
class WidgetFrame(context: Context, private val host: WidgetHost, var placed: Placed, val widget: Widget) : FrameLayout(context) {
    private val d = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lifted = false
    private var dragging = false
    private val lift = Runnable {
        lifted = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        parent?.requestDisallowInterceptTouchEvent(true)
        animate().scaleX(1.03f).scaleY(1.03f).setDuration(100).start()
    }

    init {
        val v = widget.view(context)
        (v.parent as? ViewGroup)?.removeView(v)
        addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) widget.sized((w / d).toInt(), (h / d).toInt())
    }

    /** A full-page widget is drawn under the dots and the dock, but leaves their touches to home:
     *  a long press on the dots opens the pages view (widgets.md, Full page). */
    /**
     * Taps and scrolls go to the widget; our long press selects it (widgets.md, Touch). The timer
     * is kept here rather than in onInterceptTouchEvent: an app widget's list that scrolls stops
     * our intercept, yet its moves must still cancel the long press. Once the long press fires,
     * the widget's own views get a cancel and the rest of the gesture is ours.
     */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val grid = (parent as? WidgetLayer)?.grid
        if (placed.full && grid != null && e.actionMasked == MotionEvent.ACTION_DOWN && e.y > grid.height) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; settle(); taken = false; postDelayed(lift, ViewConfiguration.getLongPressTimeout().toLong()) }
            MotionEvent.ACTION_MOVE -> if (!lifted && hypot(e.rawX - downX, e.rawY - downY) > slop) removeCallbacks(lift)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(lift)
        }
        if (!lifted) return super.dispatchTouchEvent(e)
        if (!taken) {
            taken = true
            val c = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
            super.dispatchTouchEvent(c); c.recycle()
        }
        return onTouchEvent(e)
    }

    private var taken = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (lifted) {
                if (!dragging && hypot(e.rawX - downX, e.rawY - downY) > 12 * d) {
                    dragging = true
                    animate().scaleX(1f).scaleY(1f).setDuration(80).start()
                    host.startDrag(this, downX, downY)
                }
                if (dragging) host.dragMove(e.rawX, e.rawY)
            }
            MotionEvent.ACTION_UP -> { removeCallbacks(lift); if (dragging) host.drop(e.rawX, e.rawY) else if (lifted) host.select(placed.id); settle() }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(lift); if (dragging) host.cancelDrag(); settle() }
        }
        return true
    }

    private fun settle() {
        lifted = false; dragging = false
        animate().scaleX(1f).scaleY(1f).setDuration(100).start()
    }
}

/**
 * Our widgets on the Quick pages (docs/ux/widgets.md): one live widget per placed one, adding
 * from the pages view, selecting with frame, handles and bar, resizing in whole cells, Fill page
 * and Shrink, and dragging between pages.
 */
class WidgetHost(private val q: QuickView, private val home: HomeActivity) {
    private val l = home.l
    private val d = home.resources.displayMetrics.density
    private val live = HashMap<String, WidgetFrame>()

    private fun cols() = l.layout.columns
    private fun rows(page: String) = q.gridOfPage(page)?.rows?.takeIf { it > 0 } ?: (l.pageCells() / cols())

    /** One frame per placed widget, each in its page's layer; gone ones leave. */
    fun sync() {
        val placed = l.layout.widgets().filter { q.gridOfPage(it.page) != null }
        val ids = placed.map { it.id }.toSet()
        for (id in live.keys - ids) live.remove(id)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        for (p in placed) {
            val f = live[p.id] ?: (Widgets.make(p, l.layout)?.let { WidgetFrame(home, this, p, it) } ?: continue).also { live[p.id] = it }
            f.placed = p
            // An app widget whose app is gone goes too, with a notice and no Undo (the app is gone).
            val w = f.widget
            if (w is AppWidget && w.uninstalled()) {
                val name = p.state.optString("app").ifEmpty { p.state.optString("label") }
                l.layout.removeWidget(p.id); l.widgetHost.deleteAppWidgetId(w.appWidgetId)
                q.post { q.snack("Removed the $name widget", null) }
                return
            }
            val layer = q.layerOf(q.gridOfPage(p.page)!!) ?: continue
            if (f.parent !== layer) { (f.parent as? ViewGroup)?.removeView(f); layer.addView(f) }
            f.requestLayout()
            w.changed()
            f.getChildAt(0)?.invalidate()
        }
        selection?.let { s -> if (l.layout.widget(s.id) == null) deselect() else s.update() }
    }

    /** Every widget on [page] has come into view, and every other has left it. */
    fun shown(page: String?) {
        for (f in live.values) if (f.placed.page == page) f.widget.onShown() else f.widget.onHidden()
        reselect?.let { id -> reselect = null; q.post { select(id) } }
    }

    /** The cells on [page] that an app or another widget takes. */
    fun taken(page: String, except: String?): Set<Int> {
        val apps = l.layout.slots(page, l.pageCells()).withIndex().filter { it.value != null }.map { it.index }
        return (apps + l.layout.widgets().filter { it.page == page && it.id != except }.flatMap { it.span.cells(cols()) }).toSet()
    }

    // Adding

    private class Group(val name: String, val icon: android.graphics.drawable.Drawable?, val infos: List<android.appwidget.AppWidgetProviderInfo>)

    /** Every app's widgets, for every profile, grouped by app, A to Z. */
    private fun groups(only: String?): List<Group> {
        val mgr = android.appwidget.AppWidgetManager.getInstance(home)
        val pm = home.packageManager
        val users = (home.getSystemService(Context.USER_SERVICE) as android.os.UserManager).userProfiles
        return users.flatMap { u -> try { mgr.getInstalledProvidersForProfile(u) } catch (_: Exception) { emptyList() } }
            .filter { only == null || it.provider.packageName == only }
            .groupBy { it.provider.packageName to it.profile }
            .map { (k, infos) ->
                val ai = try { pm.getApplicationInfo(k.first, 0) } catch (_: Exception) { null }
                Group(ai?.loadLabel(pm)?.toString() ?: k.first, ai?.loadIcon(pm), infos.sortedBy { it.loadLabel(pm) })
            }
            .sortedBy { it.name.lowercase() }
    }

    /**
     * Add a widget (widgets.md, Picker): dlauncher's own first and open, then each app with
     * widgets, A to Z and closed, with a count. One app is open at a time; a search opens every
     * match. With [only], just that app, open (from its popup).
     */
    fun sheet(only: String? = null) {
        val dialog = Dialog(home)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = LinearLayout(home).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect(0xFF1E2025.toInt(), 28 * d, topOnly = true)
            setPadding((16 * d).toInt(), (20 * d).toInt(), (16 * d).toInt(), 0)
        }
        box.addView(TextView(home).apply { text = "Add a widget"; textSize = 22f; setTextColor(0xFFE3E2E6.toInt()); setPadding((8 * d).toInt(), 0, 0, (12 * d).toInt()) })
        val search = android.widget.EditText(home).apply {
            hint = "Search widgets"; setHintTextColor(0xFFC4C7CE.toInt()); setTextColor(0xFFE3E2E6.toInt()); textSize = 16f; isSingleLine = true
            background = roundRect(0xFF2A2C31.toInt(), 24 * d); setPadding((20 * d).toInt(), 0, (20 * d).toInt(), 0)
        }
        box.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * d).toInt()).apply { bottomMargin = (12 * d).toInt() })
        val list = LinearLayout(home).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, (24 * d).toInt() + q.insetBottomPx)
            layoutTransition = android.animation.LayoutTransition().apply { setDuration(150) }
        }
        box.addView(android.widget.ScrollView(home).apply { addView(list) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // dlauncher's own, open.
        val ours = LinearLayout(home).apply { orientation = LinearLayout.VERTICAL }
        if (only == null) {
            ours.addView(header(home.applicationInfo.loadIcon(home.packageManager), "dlauncher", "${Widgets.kinds.size} widgets") {})
            for (kind in Widgets.kinds) ours.addView(ourCard(kind) { dialog.dismiss(); add(kind) })
            list.addView(ours)
        }
        // Each app: a header, and its cards made on first open.
        class Row(val g: Group, val head: View, val cards: LinearLayout)
        val rows = ArrayList<Row>()
        var open: Row? = null
        fun showCards(r: Row, on: Boolean) {
            if (on && r.cards.childCount == 0) r.g.infos.forEach { i -> r.cards.addView(appCard(i) { dialog.dismiss(); addApp(i) }) }
            r.cards.visibility = if (on) View.VISIBLE else View.GONE
        }
        for (g in groups(only)) {
            val cards = LinearLayout(home).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
            val holder = arrayOfNulls<Row>(1)
            val head = header(g.icon, g.name, "${g.infos.size} ${if (g.infos.size == 1) "widget" else "widgets"}") {
                val r = holder[0]!!
                val was = open
                was?.let { showCards(it, false) }
                open = if (was === r) null else r.also { showCards(it, true) }
            }
            val r = Row(g, head, cards)
            holder[0] = r
            rows += r
            list.addView(head); list.addView(cards)
        }
        if (only != null) rows.forEach { showCards(it, true) }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) {
                val t = e?.toString().orEmpty().trim().lowercase()
                ours.visibility = if (t.isEmpty() || "dlauncher world clock photos".contains(t)) View.VISIBLE else View.GONE
                for (r in rows) {
                    val match = t.isEmpty() || r.g.name.lowercase().contains(t) || r.g.infos.any { it.loadLabel(home.packageManager).lowercase().contains(t) }
                    r.head.visibility = if (match) View.VISIBLE else View.GONE
                    // While searching, every match is open; cleared, they close again.
                    showCards(r, match && (t.isNotEmpty() || r === open || only != null))
                }
            }
        })
        dialog.setContentView(box)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (home.resources.displayMetrics.heightPixels * 0.85f).toInt())
            setGravity(Gravity.BOTTOM)
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
    }

    /** An app's row: 40 dp icon, its name, and how many widgets it has. */
    private fun header(icon: android.graphics.drawable.Drawable?, name: String, count: String, tap: () -> Unit) = LinearLayout(home).apply {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = (56 * d).toInt()
        setPadding((8 * d).toInt(), (4 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
        addView(ImageView(home).apply { if (icon != null) setImageDrawable(icon) else setImageResource(R.drawable.ic_widgets) }, LinearLayout.LayoutParams((40 * d).toInt(), (40 * d).toInt()))
        addView(TextView(home).apply { text = name; textSize = 16f; setTextColor(0xFFE3E2E6.toInt()); setPadding((16 * d).toInt(), 0, 0, 0) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(home).apply { text = count; textSize = 13f; setTextColor(0xFFC4C7CE.toInt()) })
        setOnClickListener { tap() }
    }

    private fun chip(text: String) = TextView(home).apply {
        this.text = text; textSize = 12f; setTextColor(0xFFC4C7CE.toInt()); gravity = Gravity.CENTER
        background = roundRect(0, 8 * d).apply { setStroke(d.toInt().coerceAtLeast(1), 0xFF8E9099.toInt()) }
        setPadding((8 * d).toInt(), (2 * d).toInt(), (8 * d).toInt(), (2 * d).toInt())
    }

    private fun card(preview: View, name: String, line: String?, chips: List<String>, tap: () -> Unit) = LinearLayout(home).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = roundRect(0xFF2A2C31.toInt(), 20 * d)
        setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
        addView(preview, LinearLayout.LayoutParams((112 * d).toInt(), (84 * d).toInt()))
        addView(LinearLayout(home).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), 0, 0, 0)
            addView(TextView(home).apply { text = name; textSize = 16f; setTextColor(0xFFE3E2E6.toInt()) })
            if (!line.isNullOrBlank()) addView(TextView(home).apply { text = line; textSize = 13f; setTextColor(0xFFC4C7CE.toInt()); setPadding(0, (2 * d).toInt(), 0, 0) })
            addView(LinearLayout(home).apply {
                setPadding(0, (8 * d).toInt(), 0, 0)
                chips.forEach { addView(chip(it), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = (6 * d).toInt() }) }
            })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        setOnClickListener { tap() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = (8 * d).toInt() }
    }

    private fun ourCard(kind: String, tap: () -> Unit): View {
        val probe = Widgets.make(Placed("probe", kind, Layout.PAGE, Span(0, 0, 1, 1)), l.layout)!!
        val (name, line) = when (kind) {
            WorldClock.KIND -> "World clock" to "Your time and the cities you keep time with"
            else -> "Photos" to "One photo, or an album that changes each time you see its page"
        }
        return card(preview(kind), name, line, probe.sizes.map { it.toString() }, tap)
    }

    /** An app widget's card: its preview layout (Android 12 and up), else its preview image, else the app's icon. */
    private fun appCard(i: android.appwidget.AppWidgetProviderInfo, tap: () -> Unit): View {
        val pm = home.packageManager
        val box = android.widget.FrameLayout(home).apply { background = roundRect(0xFF33363C.toInt(), 12 * d); clipToOutline = true }
        val shown: View? = (if (android.os.Build.VERSION.SDK_INT >= 31 && i.previewLayout != 0) try {
            android.widget.RemoteViews(i.provider.packageName, i.previewLayout).apply(home, box)
        } catch (_: Exception) { null } else null)
            ?: i.loadPreviewImage(home, 0)?.let { ImageView(home).apply { setImageDrawable(it); scaleType = ImageView.ScaleType.FIT_CENTER } }
        box.addView(shown ?: ImageView(home).apply { setImageDrawable(i.loadIcon(home, 0)); scaleType = ImageView.ScaleType.CENTER_INSIDE },
            android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val line = if (android.os.Build.VERSION.SDK_INT >= 31) i.loadDescription(home)?.toString() else null
        return card(box, i.loadLabel(pm), line, listOf(AppWidget.sizingOf(i, home).default.toString()), tap)
    }

    /**
     * Places an app widget (widgets.md, Placing): the "Allow dlauncher to create widgets" screen
     * the first time for each provider, then its configure screen if it has one. A refusal or a
     * cancel places nothing and frees the id.
     */
    fun addApp(i: android.appwidget.AppWidgetProviderInfo) = bindApp(i) { id ->
        place(AppWidget.KIND, AppWidget.sizingOf(i, home).default, AppWidget.state(id, i, home)) { p -> select(p.id) }
    }

    /** An app widget an import placed: the same allow and configure screens, then it fills its place. */
    fun fillApp(id: String, i: android.appwidget.AppWidgetProviderInfo) = bindApp(i) { wid ->
        l.layout.widget(id)?.let { l.layout.putWidget(it.copy(state = AppWidget.state(wid, i, home))) }
    }

    private fun bindApp(i: android.appwidget.AppWidgetProviderInfo, use: (Int) -> Unit) {
        val host = l.widgetHost
        val id = host.allocateAppWidgetId()
        AppWidget.pending += id
        val give = { host.deleteAppWidgetId(id); AppWidget.pending -= id }
        val done = { AppWidget.pending -= id; use(id) }
        if (android.appwidget.AppWidgetManager.getInstance(home).bindAppWidgetIdIfAllowed(id, i.profile, i.provider, null)) return configure(id, i, done, give)
        val ask = android.content.Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, i.provider)
            .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, i.profile)
        try {
            @Suppress("DEPRECATION")
            home.startActivityForResult(ask, Results.expect { res, _ -> if (res == android.app.Activity.RESULT_OK) configure(id, i, done, give) else give() })
        } catch (_: Exception) { give() }
    }

    private fun configure(id: Int, i: android.appwidget.AppWidgetProviderInfo, done: () -> Unit, give: () -> Unit) {
        val optional = android.os.Build.VERSION.SDK_INT >= 31 &&
            i.widgetFeatures and android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (i.configure == null || optional) return done()
        try {
            // Works across profiles, unlike starting the configure activity ourselves.
            l.widgetHost.startAppWidgetConfigureActivityForResult(home, id, 0,
                Results.expect { res, _ -> if (res == android.app.Activity.RESULT_OK) done() else give() }, Host.startOptions())
        } catch (_: Exception) { give() }
    }

    /** A small picture of the widget for its card: the clock with the time now, Photos with its glyph. */
    private fun preview(kind: String): View = if (kind == WorldClock.KIND) TextView(home).apply {
        text = LocalTime.now().format(DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(home)) "H:mm" else "h:mm"))
        textSize = 24f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
        background = roundRect(0xFF3A4A63.toInt(), 16 * d)
    } else ImageView(home).apply {
        setImageResource(R.drawable.ic_image); setColorFilter(Color.WHITE); scaleType = ImageView.ScaleType.CENTER
        background = roundRect(0xFF4A3A63.toInt(), 16 * d)
    }

    /** Adds one of ours; a widget that needs a choice asks for it once it is placed. */
    fun add(kind: String) {
        val probe = Widgets.make(Placed("probe", kind, Layout.PAGE, Span(0, 0, 1, 1)), l.layout) ?: return
        val state = if (kind == WorldClock.KIND) WorldClock.emptyState() else Photos.emptyState()
        // Its choice opens over home, which deselects it; it is selected again on the way back.
        place(kind, probe.defaultSize, state) { p -> select(p.id); reselect = p.id; live[p.id]?.widget?.settings(home) }
    }

    /**
     * Puts a widget of [size] on the centred page, in the first free area, top left first; if none
     * fits, on a new page after it. Then that page comes into view and [then] runs.
     */
    private fun place(kind: String, size: Size, state: org.json.JSONObject, then: (Placed) -> Unit) {
        val cur = q.currentPage()
        val w = size.w.coerceAtMost(cols())
        var page = cur
        var span = cur?.let { WidgetGeometry.firstFit(taken(it, null), cols(), rows(it), w, size.h) }
        if (page == null || span == null) {
            val order = l.layout.pageOrder()
            val n = l.layout.newPageName()
            val at = cur?.let { order.indexOf(it) + 1 } ?: order.size
            l.layout.setPageOrder(order.toMutableList().apply { add(at, n) })
            page = n
            span = Span(0, 0, w, size.h.coerceAtMost(rows(n)))
        }
        val p = Placed(Placed.newId(), kind, page, span, state = state)
        l.layout.putWidget(p)
        q.showPageNamed(page)
        q.postDelayed({ then(p) }, 320)
    }

    private var reselect: String? = null

    // Selected

    private var selection: SelectionView? = null

    val selected get() = selection != null

    fun select(id: String) {
        val f = live[id] ?: return
        deselect()
        val s = SelectionView(f)
        selection = s
        q.addView(s, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        s.alpha = 0f; s.animate().alpha(1f).setDuration(150).start()
    }

    fun deselect() {
        val s = selection ?: return
        selection = null
        s.animate().alpha(0f).setDuration(100).withEndAction { q.removeView(s) }.start()
    }


    /**
     * Fill page: the widget takes the whole page. Apps and widgets in the way go, in order, to a new
     * page right after this one at the places they had; Undo puts it all back.
     */
    private fun fill(p: Placed) {
        val lay = l.layout
        val slots = lay.slots(p.page, l.pageCells())
        val others = lay.widgets().filter { it.page == p.page && it.id != p.id }
        val moved = WidgetGeometry.displaced(slots, others.map { it.id to it.span }, p.id, cols())
        val order = lay.pageOrder()
        var to: String? = null
        if (moved.isNotEmpty()) {
            to = lay.newPageName()
            lay.setPageOrder(order.toMutableList().apply { add(indexOf(p.page) + 1, to) })
            slots.forEachIndexed { i, k -> if (k != null) { lay.setSlot(to, i, k); lay.setSlot(p.page, i, null) } }
            others.forEach { lay.putWidget(it.copy(page = to)) }
        }
        val spill = to?.let { Spill(it, slots.withIndex().filter { s -> s.value != null }.map { s -> s.index to s.value!! }, others.map { o -> o.id }) }
        lay.putWidget(p.copy(full = true, was = p.span, span = Span(0, 0, cols(), rows(p.page)), spill = spill))
        if (to != null) {
            val apps = slots.count { it != null }
            val what = listOfNotNull(
                if (apps > 0) "$apps ${if (apps == 1) "app" else "apps"}" else null,
                if (others.isNotEmpty()) "${others.size} ${if (others.size == 1) "widget" else "widgets"}" else null,
            ).joinToString(" and ")
            q.snack("$what moved to a new page") {
                slots.forEachIndexed { i, k -> if (k != null) { lay.setSlot(to, i, null); lay.setSlot(p.page, i, k) } }
                others.forEach { lay.putWidget(it) }
                lay.putWidget(p)
                lay.setPageOrder(order)
            }
        }
    }

    /**
     * Shrink: back to the size it had before Fill page, and what Fill page moved comes back, each
     * app or widget still untouched on the new page and with its old place here free. A new page
     * left empty goes.
     */
    private fun shrink(p: Placed) {
        val lay = l.layout
        val w = live[p.id]?.widget
        val back = p.was ?: WidgetGeometry.firstFit(taken(p.page, p.id), cols(), rows(p.page), (w?.defaultSize?.w ?: 2).coerceAtMost(cols()), w?.defaultSize?.h ?: 2) ?: return
        lay.putWidget(p.copy(full = false, was = null, span = back, spill = null))
        val s = p.spill ?: return
        if (s.page !in lay.pageOrder()) return
        WidgetGeometry.comeBack(s.apps, lay.slots(s.page, l.pageCells()), lay.slots(p.page, l.pageCells()), back.cells(cols()).toSet())
            .forEach { (i, k) -> lay.setSlot(s.page, i, null); lay.setSlot(p.page, i, k) }
        for (id in s.widgets) {
            val o = lay.widget(id) ?: continue
            if (o.page == s.page && o.span.cells(cols()).none { it in taken(p.page, o.id) }) lay.putWidget(o.copy(page = p.page))
        }
        if (lay.slots(s.page, l.pageCells()).all { it == null } && lay.widgets().none { it.page == s.page })
            lay.setPageOrder(lay.pageOrder() - s.page)
    }

    private fun remove(p: Placed) {
        deselect()
        l.layout.removeWidget(p.id)
        q.snack("Widget removed") { l.layout.putWidget(p) }
        // An app widget's id is freed once Undo has passed and it is still gone.
        if (p.kind == AppWidget.KIND) q.postDelayed({
            if (l.layout.widget(p.id) == null) l.widgetHost.deleteAppWidgetId(p.state.optInt("appWidgetId", -1))
        }, 6000)
    }

    /** The frame, its four handles and the bar of a selected widget. Takes every touch while shown. */
    @SuppressLint("ViewConstructor")
    inner class SelectionView(private val frame: WidgetFrame) : FrameLayout(home) {
        val id = frame.placed.id
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d; color = Color.WHITE }
        private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(3 * d, 0f, d, 0x66000000) }
        private val box = RectF()
        private var corner: WidgetGeometry.Corner? = null
        private var startX = 0f
        private var startY = 0f
        private var start: Span? = null
        private var showing: Span? = null
        private var boxAnim: android.animation.ValueAnimator? = null
        private val bar = LinearLayout(home).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = roundRect(0xF2202124.toInt(), 24 * d); elevation = 6 * d
            setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
        }

        init {
            setWillNotDraw(false)
            setLayerType(LAYER_TYPE_SOFTWARE, null) // the handles' shadow
            addView(bar, LayoutParams(LayoutParams.WRAP_CONTENT, (52 * d).toInt()))
            update()
        }

        private fun placed() = l.layout.widget(id)
        private fun layer() = frame.parent as? WidgetLayer

        private fun button(text: String, filled: Boolean, act: () -> Unit) = TextView(home).apply {
            this.text = text; textSize = 14f; gravity = Gravity.CENTER
            setTextColor(if (filled) 0xFF0A305F.toInt() else Color.WHITE)
            background = if (filled) roundRect(0xFFA8C7FA.toInt(), 20 * d) else null
            setPadding((16 * d).toInt(), 0, (16 * d).toInt(), 0)
            setOnClickListener { act() }
        }

        /** Rebuilds the bar and puts the frame where the widget is now. */
        fun update() {
            val p = placed() ?: return
            bar.removeAllViews()
            val w = frame.widget
            if (p.full || w.canFill) bar.addView(button(if (p.full) "Shrink" else "Fill page", true) { placed()?.let { if (it.full) shrink(it) else fill(it) } }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (40 * d).toInt()))
            w.settingsLabel?.let { bar.addView(button(it, false) { w.settings(home) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (40 * d).toInt())) }
            bar.addView(button("Remove", false) { placed()?.let { remove(it) } }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (40 * d).toInt()))
            post { place(p, p.span, animate = false) }
        }

        private fun rectFor(p: Placed, span: Span): RectF {
            val layer = layer() ?: return RectF()
            if (p.full) return RectF(2 * d, q.insetTopPx.toFloat(), width - 2 * d, layer.grid.measuredHeight.toFloat())
            val r = layer.spanRect(span)
            return RectF(r).apply { offset(layer.translationX, layer.translationY) }
        }

        /** The frame at [span], and the bar above it, or below when the widget is in the top rows. */
        private fun place(p: Placed, span: Span, animate: Boolean) {
            val to = rectFor(p, span)
            boxAnim?.cancel()
            if (!animate || box.isEmpty) { box.set(to); placeBar(p); invalidate(); return }
            val from = RectF(box)
            boxAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 100
                addUpdateListener {
                    val f = it.animatedValue as Float
                    box.set(from.left + (to.left - from.left) * f, from.top + (to.top - from.top) * f, from.right + (to.right - from.right) * f, from.bottom + (to.bottom - from.bottom) * f)
                    placeBar(p); invalidate()
                }
                start()
            }
        }

        private fun placeBar(p: Placed) {
            bar.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
            val bw = bar.measuredWidth; val bh = (52 * d)
            bar.translationX = (box.centerX() - bw / 2f).coerceIn(8 * d, (width - bw - 8 * d).coerceAtLeast(8 * d))
            val above = box.top - bh - 12 * d
            bar.translationY = when {
                p.full -> box.bottom - bh - 96 * d // low on a full page, clear of its top rows and of the Undo bar
                above > q.insetTopPx -> above
                else -> box.bottom + 12 * d
            }
        }

        /** Handles at the screen's sides sit in the back-gesture zones: those spots are kept for the handles. */
        private fun keepHandles() {
            if (android.os.Build.VERSION.SDK_INT < 29) return
            val r = (24 * d).toInt()
            systemGestureExclusionRects = if (placed()?.let { handles(it) } != true) emptyList()
                else corners().map { Rect(it.x.toInt() - r, it.y.toInt() - r, it.x.toInt() + r, it.y.toInt() + r) }
        }

        override fun onDraw(c: Canvas) {
            keepHandles()
            val p = placed() ?: return
            c.drawRoundRect(box, 26 * d, 26 * d, stroke)
            if (!handles(p)) return
            for (pt in corners()) c.drawCircle(pt.x, pt.y, 9 * d, knob)
        }

        /** Handles only where it can be resized: not full page, and resizable at least one way. */
        private fun handles(p: Placed) = !p.full && (frame.widget.resizeW || frame.widget.resizeH)

        private fun corners() = listOf(
            android.graphics.PointF(box.left, box.top), android.graphics.PointF(box.right, box.top),
            android.graphics.PointF(box.left, box.bottom), android.graphics.PointF(box.right, box.bottom))

        private fun cornerAt(x: Float, y: Float): WidgetGeometry.Corner? {
            if (placed()?.let { handles(it) } != true) return null
            val i = corners().indexOfFirst { hypot(it.x - x, it.y - y) < 28 * d }
            return if (i < 0) null else WidgetGeometry.Corner.entries[i]
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val p = placed() ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    corner = cornerAt(e.x, e.y)
                    if (corner != null) { startX = e.x; startY = e.y; start = p.span; showing = p.span; parent?.requestDisallowInterceptTouchEvent(true) }
                    else if (!box.contains(e.x, e.y)) deselect() // a tap outside only deselects
                }
                MotionEvent.ACTION_MOVE -> {
                    val k = corner ?: return true
                    val layer = layer() ?: return true
                    // Only along the ways it resizes (an app widget's resizeMode).
                    val dc = if (frame.widget.resizeW) ((e.x - startX) / layer.cellW()).roundToInt() else 0
                    val dr = if (frame.widget.resizeH) ((e.y - startY) / layer.cellH()).roundToInt() else 0
                    val s = WidgetGeometry.resize(start!!, k, dc, dr,
                        frame.widget.minSize, cols(), rows(p.page), taken(p.page, p.id))
                    if (s != showing) { showing = s; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); place(p, s, animate = true) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val s = showing
                    if (corner != null && s != null && s != p.span) l.layout.putWidget(p.copy(span = s))
                    corner = null; start = null; showing = null
                }
            }
            return true
        }
    }

    // Dragging, as an app: the widget's picture follows the finger, a held screen edge turns the
    // page, and a drop on the bar's Remove removes it. A drop on free cells moves it there.

    private var ghost: ImageView? = null
    private var dragBar: TextView? = null
    private var dragged: WidgetFrame? = null
    private var grabX = 0f
    private var grabY = 0f
    private var edgeDir = 0
    private val edgeFlip: Runnable = object : Runnable {
        override fun run() {
            if (dragged == null || edgeDir == 0) return
            q.flipForDrag(edgeDir)
            q.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            q.postDelayed(this, 800)
        }
    }

    fun startDrag(f: WidgetFrame, rawX: Float, rawY: Float) {
        deselect()
        val b = Bitmap.createBitmap(f.width.coerceAtLeast(1), f.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        f.draw(Canvas(b))
        val loc = IntArray(2); f.getLocationOnScreen(loc)
        grabX = rawX - loc[0]; grabY = rawY - loc[1]
        val g = ImageView(home).apply { setImageBitmap(b); elevation = 12 * d; alpha = 0.9f }
        q.addView(g, FrameLayout.LayoutParams(f.width, f.height))
        ghost = g; dragged = f
        f.alpha = 0f
        val bar = TextView(home).apply {
            text = "Remove"; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, q.insetTopPx, 0, 0)
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xCC000000.toInt(), 0x66000000))
            alpha = 0f
        }
        q.addView(bar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, q.insetTopPx + (56 * d).toInt(), Gravity.TOP))
        bar.animate().alpha(1f).setDuration(150).start()
        dragBar = bar
        dragMove(rawX, rawY)
    }

    private fun overRemove(rawY: Float): Boolean {
        val loc = IntArray(2); q.getLocationOnScreen(loc)
        return rawY - loc[1] < q.insetTopPx + 56 * d
    }

    /** Where the dragged widget would land on the page in view: its top-left cell from the picture's top left. */
    private fun landing(rawX: Float, rawY: Float): Pair<String, Span>? {
        val f = dragged ?: return null
        val page = q.currentPage() ?: return null
        val layer = q.layerOf(q.gridOfPage(page) ?: return null) ?: return null
        val p = f.placed
        if (p.full) return if (page == p.page || (taken(page, p.id).isEmpty())) page to Span(0, 0, cols(), rows(page)) else null
        val loc = IntArray(2); layer.getLocationOnScreen(loc)
        val (c, r) = layer.cellAt(rawX - grabX - loc[0] + layer.cellW() / 2, rawY - grabY - loc[1] + layer.cellH() / 2)
        val s = Span(c.coerceAtMost(cols() - p.span.w).coerceAtLeast(0), r.coerceAtMost(rows(page) - p.span.h).coerceAtLeast(0), p.span.w, p.span.h)
        if (s.right > cols() || s.bottom > rows(page) || s.cells(cols()).any { it in taken(page, p.id) }) return null
        return page to s
    }

    fun dragMove(rawX: Float, rawY: Float) {
        val g = ghost ?: return
        val loc = IntArray(2); q.getLocationOnScreen(loc)
        g.translationX = rawX - loc[0] - grabX; g.translationY = rawY - loc[1] - grabY
        val remove = overRemove(rawY)
        dragBar?.apply { setTextColor(if (remove) 0xFFFF8A80.toInt() else Color.WHITE) }
        // The cells it would take are outlined on the page.
        q.allGrids().forEach { it.outline(emptyList()) }
        if (!remove) landing(rawX, rawY)?.let { (page, s) -> if (dragged?.placed?.full != true) q.gridOfPage(page)?.outline(s.cells(cols())) }
        val edge = 24 * d
        val dir = if (rawX - loc[0] < edge) -1 else if (rawX - loc[0] > q.width - edge) 1 else 0
        if (dir != edgeDir) { edgeDir = dir; q.removeCallbacks(edgeFlip); if (dir != 0) q.postDelayed(edgeFlip, 500) }
    }

    fun drop(rawX: Float, rawY: Float) {
        val f = dragged ?: return
        val p = f.placed
        when {
            overRemove(rawY) -> remove(p)
            else -> landing(rawX, rawY)?.let { (page, s) -> if (page != p.page || s != p.span) l.layout.putWidget(p.copy(page = page, span = s)) }
        }
        endDrag()
    }

    fun cancelDrag() = endDrag()

    private fun endDrag() {
        q.removeCallbacks(edgeFlip); edgeDir = 0
        q.allGrids().forEach { it.outline(emptyList()) }
        ghost?.let { q.removeView(it) }; ghost = null
        dragBar?.let { b -> b.animate().alpha(0f).setDuration(100).withEndAction { q.removeView(b) }.start() }; dragBar = null
        dragged?.alpha = 1f; dragged = null
    }
}
