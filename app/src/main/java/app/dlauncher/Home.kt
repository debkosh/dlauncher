package app.dlauncher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Home: one activity, one root view that owns the home gestures, a surface (Quick or Calm)
 * and the drawer above it. Nothing on the main thread waits on usage, icons or the disk
 * beyond the layout file.
 */
class HomeActivity : Activity() {
    lateinit var l: Launcher
    lateinit var root: HomeView
    private var ranked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        l = application as Launcher
        window.setDecorFitsSystemWindowsCompat()
        l.darkInk = Ink.darkFor(this)
        if (android.os.Build.VERSION.SDK_INT >= 27) android.app.WallpaperManager.getInstance(this).addOnColorsChangedListener({ c, which ->
            if (which and android.app.WallpaperManager.FLAG_SYSTEM != 0 && c != null) {
                val dark = Ink.darkFor(c)
                if (dark != l.darkInk) { l.darkInk = dark; inkStatusBar(); root.refresh() }
                backdrop()
            }
        }, android.os.Handler(mainLooper))
        root = HomeView(this)
        setContentView(root)
        inkStatusBar()
        l.onCatalog {
            l.seedDock()
            root.refresh()
            // The first catalog of this process: rank once so Frequent and recent are not empty.
            if (!ranked) { ranked = true; l.prepare { if (l.apply()) root.refresh() } }
        }
        l.layout.onChange { root.refresh(); backdrop() }
        backdrop()
    }

    /**
     * Dim (settings, Home screen) for any wallpaper but our scene, which dims and blurs itself
     * (SceneWallpaper): a black scrim in home's window. Blur stays the scene's alone: Android
     * blurs only behind translucent windows, and home is not one.
     */
    fun backdrop() {
        val wm = android.app.WallpaperManager.getInstance(this)
        val ours = try { wm.wallpaperInfo?.packageName == packageName } catch (_: Exception) { false }
        val dim = if (ours) 0.0 else l.layout.pref(WALLPAPER_DIM, 0.0)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.argb((dim * 255).toInt(), 0, 0, 0)))
    }

    companion object {
        const val WALLPAPER_DIM = "wallpaperDim"
        const val WALLPAPER_BLUR = "wallpaperBlur"
        const val MAX_DIM = 0.6
    }

    override fun onStart() {
        super.onStart()
        // Opened as an app while another launcher is home: a quiet offer, once per start.
        // The phone took our wallpaper away (a force stop does): one tap to Android's own confirm puts it back.
        when {
            !DefaultHome.held(this) -> root.offer("Use dlauncher as your home screen?", "Set") { DefaultHome.request(this) }
            SceneWallpaper.wasTaken(this) -> root.offer("Your phone removed the wallpaper", "Put back", { SceneWallpaper.answered(this) }) {
                root.hideOffer(answered = false) // offered again if he turns back at Android's confirm
                try { startActivity(Transfer.wallpaper(this)) } catch (_: Exception) { startActivity(Intent(android.app.WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
            }
            else -> root.hideOffer(answered = false)
        }
        // App widgets: updates flow while home is started; ids no widget holds are freed.
        l.widgetHost.onProvidersChanged = { root.refresh() }
        l.widgetHost.startListening()
        AppWidget.prune(l)
    }

    @Deprecated("RoleManager and the app widget screens answer through the activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (Results.deliver(requestCode, resultCode, data)) return
        if (requestCode == DefaultHome.REQUEST && DefaultHome.held(this)) root.hideOffer()
    }

    override fun onResume() {
        super.onResume()
        if (l.apply() or l.usageGrantedSince()) root.refresh()
        backdrop()
        l.cadence?.homeShown()
        root.shown()
    }


    override fun onStop() {
        super.onStop()
        l.widgetHost.stopListening()
        // Home has left the front: rank now, show it at the next return (never under his eyes).
        root.resetForReturn()
        l.prepare()
    }

    /** The home button while home is in front closes whatever is open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Android pauses home before delivering this, so a resumed check is always false. Like
        // Launcher3: the press was made on home if the window still has focus and home wasn't
        // just brought to the front from another app.
        val onHome = hasWindowFocus() && (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0
        if (onHome && intent.hasCategory(Intent.CATEGORY_HOME)) root.homePressed()
    }

    @Deprecated("Back closes what is open; it never leaves home")
    override fun onBackPressed() {
        root.backPressed()
    }

    /** Launches [key] from [from]; a placeholder opens its Play Store page. */
    fun launch(from: View, key: String) {
        if (Shortcuts.isKey(key)) {
            val r = android.graphics.Rect(); from.getGlobalVisibleRect(r)
            val opts = ActivityOptions.makeScaleUpAnimation(from, 0, 0, from.width, from.height).toBundle()
            if (!Shortcuts.launch(this, key, r, opts)) android.widget.Toast.makeText(this, "This shortcut isn't available", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val app = l.catalog.byKey[key]
        if (app == null) {
            // One that came from elsewhere may still be on the Play Store, under another name or not at all: search.
            val w = l.wanted.byKey[key]
            val search = w?.onPlay == false
            val q = if (search) "search?q=${Uri.encode(w!!.name)}&c=apps" else "details?id=${key.substringBefore('/')}"
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://$q")))
            } catch (_: Exception) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/${if (search) "" else "apps/"}$q")))
            }
            return
        }
        val r = android.graphics.Rect()
        from.getGlobalVisibleRect(r)
        val opts = ActivityOptions.makeScaleUpAnimation(from, 0, 0, from.width, from.height).toBundle()
        try {
            l.catalog.launch(app, r, opts)
            if (!l.usage.granted()) l.executor.execute { l.usage.launched(app.component.packageName) }
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, e.message ?: "Can't open ${app.label}", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    /** The hidden platform call behind swipe down; does nothing where the phone refuses it. */
    @SuppressLint("WrongConstant")
    fun pullNotifications() {
        try {
            val sb = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
        } catch (_: Exception) {
        }
    }

    fun openUsageAccess() = UsageAccess.open(this)

    /** Home's bar flags: dark status bar icons with dark ink, light ones otherwise; light navigation icons. */
    @Suppress("DEPRECATION")
    fun inkBars(): Int {
        val f = window.decorView.systemUiVisibility and (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()
        return if (l.darkInk) f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else f
    }

    @Suppress("DEPRECATION")
    private fun inkStatusBar() { if (root.drawerClosedOnQuick()) window.decorView.systemUiVisibility = inkBars() }
}

private fun android.view.Window.setDecorFitsSystemWindowsCompat() {
    @Suppress("DEPRECATION")
    decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    statusBarColor = Color.TRANSPARENT
    navigationBarColor = Color.TRANSPARENT
}

/**
 * The root. Owns every home gesture (docs/ux/home-quick.md): a swipe up opens the drawer,
 * except one that starts in the dock band, which opens the dock row; swipe down pulls the
 * notifications; the drawer and row follow the finger and settle in at most 200 ms.
 */
@SuppressLint("ViewConstructor")
class HomeView(val home: HomeActivity) : FrameLayout(home) {
    private val l = home.l
    private val d = resources.displayMetrics.density
    private val swipe = Swipe(home)
    private var surface: Surface? = null
    val drawer = DrawerView(home)
    var insetTop = 0; private set
    var insetBottom = 0; private set

    private enum class Mode { NONE, DRAWER, ROW, NOTIFY, ROW_CLOSE_TAP, IGNORE, PAGES, PINCH }
    private var pinchStart = 0f
    private var pinchP = 0f
    private fun span(e: MotionEvent) = kotlin.math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
    private var mode = Mode.NONE

    init {
        setBackgroundColor(Color.TRANSPARENT)
        addView(drawer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        drawer.visibility = INVISIBLE
        setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            insetTop = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            insetBottom = insets.systemWindowInsetBottom
            drawer.setInsets(insetTop, insetBottom)
            surface?.setInsets(insetTop, insetBottom)
            insets
        }
        buildSurface()
    }

    private fun buildSurface() {
        surface?.let { removeView(it.view) }
        val s: Surface = if (l.layout.surface == "calm") CalmView(home) else QuickView(home)
        surface = s
        addView(s.view, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        s.setInsets(insetTop, insetBottom)
        drawer.calm = l.layout.surface == "calm"
    }

    fun refresh() {
        val switched = (l.layout.surface == "calm") != (surface is CalmView)
        // Size, grid and style are read when views are made, and cells are reused, so a change to
        // any of them rebuilds the surface and the drawer's cells. Only settings change them.
        val k = lookKey()
        if (look.isEmpty()) look = k // the first refresh: the surface was just made with these
        if (switched || k != look) {
            look = k
            buildSurface()
            drawer.restyle()
            // A hand switch between Quick and Calm: the only motion is a 180 ms crossfade (docs/ux/calm.md).
            if (switched) {
                surface?.view?.alpha = 0f
                surface?.view?.animate()?.alpha(1f)?.setDuration(180)?.start()
            }
        }
        surface?.refresh()
        drawer.refresh()
    }

    /** Every pref that changes how home is drawn, as one string. */
    private fun lookKey() = LOOK.joinToString("|") { l.layout.pref(it, "") } + "|ink=" + l.darkInk
    private var look = ""
    private companion object { val LOOK = listOf("surface", "iconSize", "rows", "columns", "iconShape", "iconNames", "pageDots", "wallpaperScroll", "spacing", Ink.SHADOW) }

    /** Home came to the front: the page in view is shown again (its widgets hear it). */
    fun shown() { surface?.shown() }

    /** The pages' widget picker, filtered to one app (its popup's Widgets); only Quick has pages. */
    fun widgetsOf(pkg: String) { (surface as? QuickView)?.widgets?.sheet(pkg) }

    /** Binds an app widget that came with an import, on its tap. */
    fun fillWidget(id: String, i: android.appwidget.AppWidgetProviderInfo) { (surface as? QuickView)?.widgets?.fillApp(id, i) }

    fun switchSurface() = l.layout.setPref("surface", if (l.layout.surface == "calm") "quick" else "calm")

    // Drawer

    /** Home's own bars show: no drawer over it and not Calm, which sets its own. */
    fun drawerClosedOnQuick() = drawer.visibility != VISIBLE && surface !is CalmView

    fun closeDrawer(animate: Boolean = true) {
        if (drawer.visibility != VISIBLE) return
        if (animate) settleDrawer(false, 0f) else { drawer.visibility = INVISIBLE; drawer.reset() }
    }

    private fun settleDrawer(open: Boolean, velocityDp: Float) {
        drawer.visibility = VISIBLE
        val target = if (open) 0f else height.toFloat()
        val dist = kotlin.math.abs(drawer.translationY - target)
        val ms = if (velocityDp != 0f) (dist / d / kotlin.math.abs(velocityDp) * 1000).toLong().coerceIn(80, Swipe.SETTLE_MS)
        else Swipe.SETTLE_MS
        drawer.animate().translationY(target).setDuration(ms).setInterpolator(DecelerateInterpolator()).withEndAction {
            if (!open) { drawer.visibility = INVISIBLE; drawer.reset() } else drawer.opened()
        }.start()
    }

    /** The drawer drags itself down to close; it reports here. */
    fun drawerDragged(dy: Float) { drawer.translationY = dy.coerceAtLeast(0f) }
    fun drawerReleased(dy: Float, vDp: Float) {
        // Closing is cheap to undo (one swipe up), so it takes little: a short pull or a light
        // flick down. A flick back up keeps it open whatever the distance.
        val close = when {
            vDp < -Swipe.CLOSE_FLING_DP -> false
            vDp > Swipe.CLOSE_FLING_DP -> true
            else -> dy > Swipe.CLOSE_DP * d
        }
        settleDrawer(!close, vDp)
    }

    fun homePressed() {
        hideOffer(answered = false) // a habit, not an answer
        Actions.dismiss()
        if (drawer.visibility == VISIBLE) closeDrawer()
        surface?.home()
    }

    fun backPressed() {
        // Back closes the top layer only (principles.md §9): the popup, then the drawer, then the row.
        if (Actions.isOpen) { Actions.dismiss(); return }
        if (offer != null) { hideOffer(); return }
        // The drawer closes at once. The keyboard, when up, takes the first back by itself (the
        // system does that), so the drawer never asks for a second or third press.
        if (drawer.visibility == VISIBLE) { closeDrawer(); return }
        // Not the home app: back with nothing open leaves, like any app.
        if (surface?.rowOpen != true && !DefaultHome.held(home)) { home.moveTaskToBack(true); return }
        surface?.back()
    }

    // An offer (to become home, or to put the wallpaper back): a small sheet at the bottom, gone with back or a tap outside.

    private var offer: View? = null
    private var onAnswer: () -> Unit = {}

    fun offer(text: String, button: String, answered: () -> Unit = {}, act: () -> Unit) {
        if (offer != null) return
        onAnswer = answered
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val fg = if (dark) Color.WHITE else 0xFF1B1B1D.toInt()
        val scrim = FrameLayout(home).apply {
            isClickable = true
            setOnClickListener { hideOffer() }
        }
        val card = android.widget.LinearLayout(home).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundRect(if (dark) 0xFF2A2A2E.toInt() else Color.WHITE, 20 * d)
            elevation = 6 * d
            isClickable = true // taps on the card don't dismiss it
            val p = (16 * d).toInt(); setPadding((20 * d).toInt(), p, (8 * d).toInt(), p)
            addView(TextView(home).apply { this.text = text; textSize = 15f; setTextColor(fg) },
                android.widget.LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(home).apply {
                this.text = button; textSize = 15f; setTextColor(0xFF3A8DDE.toInt()); gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                minWidth = (64 * d).toInt(); setPadding((12 * d).toInt(), 0, (12 * d).toInt(), 0); minHeight = (48 * d).toInt()
                setOnClickListener { act() }
            })
        }
        scrim.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            val m = (12 * d).toInt(); setMargins(m, 0, m, insetBottom + (96 * d).toInt())
        })
        addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        card.translationY = 48 * d; card.alpha = 0f
        card.animate().translationY(0f).alpha(1f).setDuration(200).setInterpolator(DecelerateInterpolator()).start()
        offer = scrim
    }

    /** Closed by him ([answered]), or because it no longer holds. */
    fun hideOffer(answered: Boolean = true) {
        val o = offer ?: return
        offer = null
        if (answered) onAnswer()
        o.animate().alpha(0f).setDuration(150).withEndAction { removeView(o) }.start()
    }

    /** Home has left the front: the next return starts closed, on the first page. */
    fun resetForReturn() {
        Actions.dismiss()
        closeDrawer(animate = false)
        surface?.reset()
    }

    // Drag and drop (docs/ux/app-actions.md): the app follows the finger over home; the drop
    // lands it on one of his pages, the dock or the dock's row, or on a target in the top bar.

    private class Drag(val key: String, val from: Place, val fromC: String?, val fromIndex: Int, val ghost: android.widget.ImageView, val bar: android.widget.LinearLayout)
    private var drag: Drag? = null
    private var hoverDockSince = 0L
    private var edgeDir = 0
    private var travelled = false
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var barLit: String? = null
    private val edgeFlip: Runnable = object : Runnable {
        override fun run() {
            if (drag == null || edgeDir == 0) return
            surface?.flipForDrag(edgeDir)
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            postDelayed(this, 800)
        }
    }
    private var hoverTarget: Pair<String, Int>? = null

    fun startDrag(cell: Cell, rawX: Float, rawY: Float) {
        val key = cell.key ?: return
        startDrag(key, cell.place, cell.container, cell.slot, cell.iconBitmap, cell.iconSizePx, rawX, rawY)
        // Moving from a place leaves a gap; copying from a list leaves the original.
        cell.alpha = if (cell.place == Place.PAGE || cell.place == Place.DOCK || cell.place == Place.ROW) 0f else 1f
    }

    /** Starts dragging [key] from [from], drawn as [bitmap]; a shortcut from a popup comes in here. */
    fun startDrag(key: String, from: Place, fromC: String?, fromIndex: Int, bitmap: android.graphics.Bitmap?, sizePx: Int, rawX: Float, rawY: Float) {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        if (drawer.visibility == VISIBLE) {
            // The drawer and its keyboard go at once. While the keyboard is up the window is
            // squeezed above it, and the pages and dock would be laid out in that short space.
            // The drawer goes out of layout (GONE), because the window growing back would lay its
            // list out again and recycle the cell under the finger, which cancels the drag.
            drawer.animate().cancel()
            drawer.visibility = GONE; drawer.alpha = 1f; drawer.translationY = height.toFloat()
            drawer.hideKeyboard()
        }
        val size = (sizePx * 1.1f).toInt()
        val ghost = android.widget.ImageView(home).apply {
            setImageBitmap(bitmap); elevation = 12 * d
            layoutParams = LayoutParams(size, size)
        }
        addView(ghost)
        val bar = dropBar(from, key)
        addView(bar)
        drag = Drag(key, from, if (from == Place.DOCK || from == Place.ROW || from == Place.PAGE) fromC else null, fromIndex, ghost, bar)
        surface?.dragging(true)
        travelled = false; barLit = null; dragStartX = rawX; dragStartY = rawY
        drag?.let { surface?.markOrigin(it.fromC, it.fromIndex) }
        dragMove(rawX, rawY)
    }

    private fun dropBar(from: Place, key: String): android.widget.LinearLayout {
        val bar = android.widget.LinearLayout(home).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            setPadding(0, insetTop, 0, 0)
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xCC000000.toInt(), 0x66000000))
        }
        val targets = buildList {
            if (from != Place.DRAWER && from != Place.CALM) add("Remove")
            if (l.catalog.byKey[key] != null) { add("App info"); add("Uninstall") }
        }
        targets.forEach { t ->
            bar.addView(TextView(home).apply {
                text = t; tag = t; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            }, android.widget.LinearLayout.LayoutParams(0, (56 * d).toInt(), 1f))
        }
        // A 56 dp strip right under the status bar (principles.md §3), clear of the shrunk page.
        bar.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, insetTop + (56 * d).toInt(), Gravity.TOP)
        // A drag with nothing to drop on up there (a shortcut out of its popup) shows no bar.
        if (targets.isEmpty()) { bar.visibility = GONE; return bar }
        bar.alpha = 0f
        bar.animate().alpha(1f).setDuration(150).start()
        return bar
    }

    /** The bar target under the finger. Only once the drag has gone 30 dp, so a drag that
     *  starts near the top can't drop onto one by accident. */
    private fun barTarget(rawX: Float, rawY: Float): String? {
        val dr = drag ?: return null
        if (!travelled || rawY > insetTop + 56 * d) return null
        for (i in 0 until dr.bar.childCount) {
            val c = dr.bar.getChildAt(i); val loc = IntArray(2); c.getLocationOnScreen(loc)
            if (rawX >= loc[0] && rawX < loc[0] + c.width) return c.tag as String
        }
        return null
    }

    fun dragMove(rawX: Float, rawY: Float) {
        val dr = drag ?: return
        val loc = IntArray(2); getLocationOnScreen(loc)
        val size = dr.ghost.layoutParams.width
        dr.ghost.translationX = rawX - loc[0] - size / 2f
        dr.ghost.translationY = rawY - loc[1] - size / 2f
        if (!travelled && kotlin.math.hypot(rawX - dragStartX, rawY - dragStartY) > 30 * d) travelled = true
        // The target under the finger lights up, with a tick, before it will take the drop.
        val lit = barTarget(rawX, rawY)
        if (lit != barLit) { barLit = lit; if (lit != null) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        for (i in 0 until dr.bar.childCount) {
            val c = dr.bar.getChildAt(i) as TextView
            val on = c.tag == lit
            c.setTextColor(if (on && c.tag != "App info") 0xFFFF8A80.toInt() else Color.WHITE)
            c.background = if (on) roundRect(0x33FFFFFF, 20 * d) else null
        }
        val t = surface?.dropTarget(rawX, rawY)
        if (t != hoverTarget) {
            hoverTarget = t
            removeCallbacks(previewNow)
            surface?.clearPreview()
            drag?.let { surface?.markOrigin(it.fromC, it.fromIndex) }
            // 150 ms on one slot before the others move aside, so passing over does nothing.
            if (t != null) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); postDelayed(previewNow, 150) }
        }
        // Holding at a screen edge turns the page: after 500 ms, then every 800 ms (principles.md §3), also while
        // the finger rests still (a timer, not the next move, turns it).
        val edge = 24 * d
        val dir = if (rawX - loc[0] < edge) -1 else if (rawX - loc[0] > width - edge) 1 else 0
        if (dir != edgeDir) {
            edgeDir = dir; removeCallbacks(edgeFlip)
            if (dir != 0) postDelayed(edgeFlip, 500)
        }
        // Holding over the dock for 400 ms opens its row, like holding at an edge.
        if (t?.first == Layout.DOCK) {
            if (hoverDockSince == 0L) hoverDockSince = android.os.SystemClock.uptimeMillis()
            else if (android.os.SystemClock.uptimeMillis() - hoverDockSince > 400) surface?.openRowForDrag()
        } else hoverDockSince = 0L
    }

    private val previewNow = Runnable {
        val dr = drag; val t = hoverTarget
        if (dr != null && t != null) surface?.preview(t.first, t.second, dr.key, dr.fromC, dr.fromIndex)
    }

    fun drop(rawX: Float, rawY: Float) {
        val dr = drag ?: return
        val bar = barTarget(rawX, rawY)
        val app = l.catalog.byKey[dr.key]
        when {
            bar == "Remove" -> remove(dr.key, dr.from, dr.fromC, dr.fromIndex)
            bar == "App info" && app != null -> l.catalog.appInfo(app)
            bar == "Uninstall" -> home.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + dr.key.substringBefore('/'))))
            else -> surface?.dropTarget(rawX, rawY)?.let { (to, i) -> place(dr.key, dr.fromC, dr.fromIndex, to, i) }
        }
        endDrag()
    }

    fun cancelDrag() = endDrag()

    private fun endDrag() {
        val dr = drag ?: return
        drag = null; hoverTarget = null; hoverDockSince = 0L
        removeCallbacks(previewNow); removeCallbacks(edgeFlip); edgeDir = 0
        surface?.clearPreview()
        surface?.dragging(false)
        removeView(dr.ghost); removeView(dr.bar)
        if (drawer.visibility != VISIBLE) { drawer.reset(); drawer.visibility = INVISIBLE }
        l.prepare { l.apply(); refresh() }
        refresh()
    }

    private fun columnsOf(c: String) = if (c == Layout.DOCK || c == Layout.ROW) Layout.DOCK_SLOTS else l.layout.columns
    private fun slotsOf(c: String) = if (c == Layout.FREQUENT) l.cells() else if (Layout.isPage(c)) l.pageCells() else Layout.DOCK_SLOTS

    /** One placement rule: from a place it moves ([fromC] set), from a list it copies; occupants make room. */
    private fun place(key: String, fromC: String?, fromIndex: Int, toC: String, toIndex: Int) {
        val lay = l.layout
        val same = fromC == toC
        val blocked = if (Layout.isPage(toC)) lay.covered(toC, lay.columns) else emptySet()
        if (toIndex in blocked) return
        val after = arrange(lay.slots(toC, slotsOf(toC)), if (same) fromIndex else null, toIndex, key, columnsOf(toC), blocked)
            ?: return makeWay(key, fromC, fromIndex, toC, toIndex)
        if (fromC != null && !same) lay.setSlot(fromC, fromIndex, null)
        after.forEachIndexed { i, k -> if (lay.slot(toC, i) != k) lay.setSlot(toC, i, k) }
        // A drop on the waiting blank page makes it a page.
        if (Layout.isPage(toC) && toC !in lay.pageOrder()) lay.setPageOrder(lay.pageOrder() + toC)
        // A docked app is one tap away already: it leaves Frequent's pins.
        if (toC == Layout.DOCK || toC == Layout.ROW) lay.removeFrom(Layout.FREQUENT, l.cells(), key)
        if (Shortcuts.isKey(key)) Shortcuts.syncPins(home, key, placed())
    }

    /** A drop on a full container still lands; the app it lands on goes to the overflow
     *  (app-actions.md, the collision rule), and Undo puts both back. */
    private fun makeWay(key: String, fromC: String?, fromIndex: Int, toC: String, toIndex: Int) {
        val lay = l.layout
        val occupant = lay.slot(toC, toIndex) ?: return
        val order = lay.pageOrder()
        val landed = surface?.liftOccupant(toC, toIndex)
        if (fromC != null) lay.setSlot(fromC, fromIndex, null)
        // A slot under a widget is not free: it reads as taken here.
        val pages = order.filter { Layout.isPage(it) }.map { p -> val b = lay.covered(p, lay.columns); p to lay.slots(p, l.pageCells()).mapIndexed { i, k -> if (i in b) "" else k } }
        val dest = overflow(toC == Layout.DOCK, lay.slots(Layout.ROW, Layout.DOCK_SLOTS), pages, surface?.currentPage() ?: lay.homePage())
            ?: (lay.newPageName() to 0).also { lay.setPageOrder(order + it.first) }
        lay.setSlot(toC, toIndex, key)
        lay.setSlot(dest.first, dest.second, occupant)
        if (toC == Layout.DOCK || toC == Layout.ROW) lay.removeFrom(Layout.FREQUENT, l.cells(), key)
        if (dest.first == Layout.ROW) lay.removeFrom(Layout.FREQUENT, l.cells(), occupant)
        if (Shortcuts.isKey(key) || Shortcuts.isKey(occupant)) Shortcuts.syncPins(home, if (Shortcuts.isKey(key)) key else occupant, placed())
        landed?.invoke(dest.first, dest.second) {
            lay.setSlot(dest.first, dest.second, null)
            lay.setSlot(toC, toIndex, occupant)
            if (fromC != null) lay.setSlot(fromC, fromIndex, key)
            lay.setPageOrder(order)
        }
    }

    /** Everything placed by hand: the dock, its row and his pages. */
    private fun placed(): List<String?> = l.layout.slots(Layout.DOCK, Layout.DOCK_SLOTS) +
        l.layout.slots(Layout.ROW, Layout.DOCK_SLOTS) + l.layout.ownPageNames().flatMap { l.layout.slots(it, l.pageCells()) }

    /** Takes [key] off slot [i] of [container]; a shortcut no longer anywhere is unpinned. */
    fun clearSlot(container: String, i: Int, key: String) {
        l.layout.setSlot(container, i, null)
        if (Shortcuts.isKey(key)) Shortcuts.syncPins(home, key, placed())
    }

    private fun remove(key: String, from: Place, fromC: String?, fromIndex: Int) {
        when {
            fromC != null -> clearSlot(fromC, fromIndex, key)
            from == Place.FREQUENT -> if (l.layout.pins()[fromIndex] == key) l.layout.setSlot(Layout.FREQUENT, fromIndex, null) else l.layout.setFlag(key, "exclude", true)
        }
    }

    // Gestures

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        // A drag owns its touch to the end, whichever view started it (a cell, a popup shortcut).
        if (drag != null) return false
        if (drawer.visibility == VISIBLE) return false
        val s = surface ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipe.down(e)
                mode = Mode.NONE
                if (s.rowOpen && e.y < s.rowTop()) mode = Mode.ROW_CLOSE_TAP
                if (s.busy()) mode = Mode.IGNORE
                return mode == Mode.ROW_CLOSE_TAP
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2 && (mode == Mode.NONE || mode == Mode.PAGES) && !s.rowOpen && drag == null) {
                if (mode == Mode.PAGES) s.releasePages(0f, 0f)
                mode = Mode.PINCH; pinchStart = span(e); pinchP = 0f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (mode == Mode.IGNORE || mode == Mode.PINCH) return false
                if (swipe.move(e)) {
                    mode = when {
                        swipe.axis == Swipe.HORIZONTAL -> if (s.rowOpen) Mode.ROW else Mode.PAGES
                        swipe.dy < 0 && s.rowOpen -> Mode.DRAWER
                        swipe.dy < 0 && s.inDockBand(swipe.downY) -> Mode.ROW
                        swipe.dy < 0 -> Mode.DRAWER
                        s.rowOpen -> Mode.ROW
                        else -> Mode.NOTIFY
                    }
                    if (mode == Mode.DRAWER) {
                        if (s.rowOpen) s.closeRow()
                        drawer.visibility = VISIBLE
                        drawer.translationY = height.toFloat()
                        drawer.prepare()
                    }
                    return mode != Mode.NONE
                }
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = surface ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { swipe.down(e); return true }
            MotionEvent.ACTION_MOVE -> {
                if (mode == Mode.PINCH) {
                    // Closing the fingers to 60 % of where they started is all the way.
                    if (e.pointerCount >= 2 && pinchStart > 0f) { pinchP = ((1f - span(e) / pinchStart) / 0.4f).coerceIn(0f, 1f); s.pinch(pinchP) }
                    return true
                }
                swipe.move(e)
                when (mode) {
                    Mode.DRAWER -> drawer.translationY = (height + swipe.dy).coerceIn(0f, height.toFloat())
                    Mode.ROW -> if (swipe.axis == Swipe.VERTICAL) s.dragRow(swipe.dy)
                    Mode.PAGES -> s.dragPages(swipe.dx)
                    else -> {}
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (mode == Mode.PINCH) { s.pinchEnd(pinchP > 0.5f); mode = Mode.IGNORE }
            MotionEvent.ACTION_UP -> {
                if (mode == Mode.PINCH || mode == Mode.IGNORE) { if (mode == Mode.PINCH) s.pinchEnd(pinchP > 0.5f); swipe.end(); mode = Mode.NONE; return true }
                val vy = swipe.velocityY(e)
                when (mode) {
                    Mode.DRAWER -> settleDrawer(-swipe.dy > height * Swipe.DRAWER_COMMIT || -vy > Swipe.DRAWER_FLING_DP, vy)
                    Mode.ROW -> if (swipe.axis == Swipe.HORIZONTAL) s.closeRow() else s.releaseRow(swipe.dy, vy)
                    Mode.NOTIFY -> if (swipe.dy > 48 * d || vy > Swipe.PANEL_FLING_DP) home.pullNotifications()
                    Mode.ROW_CLOSE_TAP -> s.closeRow()
                    Mode.PAGES -> s.releasePages(swipe.dx, swipe.velocityX(e))
                    else -> {}
                }
                swipe.end(); mode = Mode.NONE
            }
            MotionEvent.ACTION_CANCEL -> {
                when (mode) {
                    Mode.PINCH -> s.pinchEnd(pinchP > 0.5f)
                    Mode.DRAWER -> settleDrawer(false, 0f)
                    Mode.ROW -> s.releaseRow(0f, 0f)
                    Mode.PAGES -> s.releasePages(0f, 0f)
                    else -> {}
                }
                swipe.end(); mode = Mode.NONE
            }
        }
        return true
    }
}

/** What a surface gives the root. */
interface Surface {
    val view: View
    val rowOpen: Boolean get() = false
    fun rowTop(): Float = 0f
    fun inDockBand(rawY: Float): Boolean = false
    fun dragRow(dy: Float) {}
    fun releaseRow(dy: Float, vDp: Float) {}
    fun closeRow() {}
    /** True while a gesture of the surface's own (a press on a cell) must not become a home swipe. */
    fun busy(): Boolean = false
    fun setInsets(top: Int, bottom: Int)
    /** The container and slot under a dragged app, or null. */
    fun dropTarget(rawX: Float, rawY: Float): Pair<String, Int>? = null
    fun openRowForDrag() {}
    fun dragPages(dx: Float) {}
    fun releasePages(dx: Float, vDp: Float) {}
    /** While dragging an app, holding at a screen edge turns the page. */
    fun flipForDrag(dir: Int) {}
    fun preview(toC: String, toIndex: Int, key: String, fromC: String?, fromIndex: Int) {}
    fun clearPreview() {}
    fun markOrigin(fromC: String?, fromIndex: Int) {}
    /** The own page he is on, or null on Frequent. */
    fun currentPage(): String? = null
    /** A drop is about to land on the app at [toC] [toIndex] in a full container. Called before
     *  the layout changes; the returned call, made after, shows the app going to its new place. */
    fun liftOccupant(toC: String, toIndex: Int): (dest: String, destIndex: Int, undo: () -> Unit) -> Unit = { _, _, _ -> }
    /** A two-finger pinch in, as a fraction of the way to the pages view. */
    fun pinch(p: Float) {}
    fun pinchEnd(open: Boolean) {}
    fun dragging(on: Boolean) {}
    /** Home came to the front on the page in view. */
    fun shown() {}
    fun refresh()
    fun home() {}
    fun back() {}
    fun reset() {}
}

/** The pages view's bottom bar (pages-view.md): round buttons with a glyph and a label under it. */
fun homeBar(c: android.content.Context, items: List<Triple<Int, String, () -> Unit>>): LinearLayout {
    val d = c.resources.displayMetrics.density
    return LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        for ((icon, label, run) in items) addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(android.widget.ImageView(c).apply {
                setImageResource(icon); scaleType = android.widget.ImageView.ScaleType.CENTER
                background = roundRect(0x22FFFFFF, 28 * d); contentDescription = label
            }, LinearLayout.LayoutParams((56 * d).toInt(), (56 * d).toInt()))
            addView(TextView(c).apply { text = label; textSize = 12f; setTextColor(Color.WHITE); gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (6 * d).toInt() })
            setOnClickListener { run() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { val m = (12 * d).toInt(); setMargins(m, 0, m, 0) })
    }
}

/** Home's Wallpaper button: our Wallpaper settings page, with the scenes and the way to Android's chooser (wallpapers.md). */
fun wallpaperPicker(a: android.app.Activity) {
    a.startActivity(Intent(a, SettingsActivity::class.java).putExtra(SettingsActivity.PAGE, "wallpaper"))
}

fun roundRect(color: Int, radiusPx: Float, topOnly: Boolean = false) = GradientDrawable().apply {
    setColor(color)
    if (topOnly) cornerRadii = floatArrayOf(radiusPx, radiusPx, radiusPx, radiusPx, 0f, 0f, 0f, 0f)
    else cornerRadius = radiusPx
}
