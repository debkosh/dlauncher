package app.dlauncher

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Home: one activity, one root view that owns the home gestures, a surface (Quick or Calm)
 * and the drawer above it. Nothing on the main thread waits on usage, icons or the disk
 * beyond the layout file.
 */
class HomeActivity : Activity() {
    lateinit var l: Launcher
    lateinit var root: HomeView
    private var resumed = false
    private var ranked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        l = application as Launcher
        window.setDecorFitsSystemWindowsCompat()
        root = HomeView(this)
        setContentView(root)
        l.onCatalog {
            l.seedDock()
            root.refresh()
            // The first catalog of this process: rank once so Frequent and recent are not empty.
            if (!ranked) { ranked = true; l.prepare { if (l.apply()) root.refresh() } }
        }
        l.layout.onChange { root.refresh() }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (l.apply()) root.refresh()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
    }

    override fun onStop() {
        super.onStop()
        // Home has left the front: rank now, show it at the next return (never under his eyes).
        root.resetForReturn()
        l.prepare()
    }

    /** The home button while home is in front closes whatever is open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (resumed && intent.hasCategory(Intent.CATEGORY_HOME)) root.homePressed()
    }

    @Deprecated("Back closes what is open; it never leaves home")
    override fun onBackPressed() {
        root.backPressed()
    }

    /** Launches [key] from [from]; a placeholder opens its Play Store page. */
    fun launch(from: View, key: String) {
        val app = l.catalog.byKey[key]
        if (app == null) {
            val pkg = key.substringBefore('/')
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
            } catch (_: Exception) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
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

    fun openUsageAccess() {
        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setData(Uri.parse("package:$packageName")).let {
            if (it.resolveActivity(packageManager) != null) it else Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        })
    }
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

    private enum class Mode { NONE, DRAWER, ROW, NOTIFY, ROW_CLOSE_TAP, IGNORE }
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
        val want = l.layout.surface
        if ((want == "calm") != (surface is CalmView)) {
            // A hand switch: the only motion is a 180 ms crossfade (docs/ux/calm.md).
            buildSurface()
            surface?.view?.alpha = 0f
            surface?.view?.animate()?.alpha(1f)?.setDuration(180)?.start()
        }
        surface?.refresh()
        drawer.refresh()
    }

    fun switchSurface() = l.layout.setPref("surface", if (l.layout.surface == "calm") "quick" else "calm")

    // Drawer

    val drawerOpen get() = drawer.visibility == VISIBLE && drawer.translationY == 0f

    fun openDrawer() = settleDrawer(true, 0f)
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
        val close = dy > height * Swipe.DRAWER_COMMIT || vDp > Swipe.DRAWER_FLING_DP
        settleDrawer(!close, vDp)
    }

    fun homePressed() {
        if (drawer.visibility == VISIBLE) closeDrawer()
        surface?.home()
    }

    fun backPressed() {
        if (drawer.visibility == VISIBLE) { if (!drawer.back()) closeDrawer() ; return }
        surface?.back()
    }

    /** Home has left the front: the next return starts closed, on the first page. */
    fun resetForReturn() {
        closeDrawer(animate = false)
        surface?.reset()
    }

    // Gestures

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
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
            MotionEvent.ACTION_MOVE -> {
                if (mode == Mode.IGNORE) return false
                if (swipe.move(e)) {
                    mode = when {
                        swipe.axis == Swipe.HORIZONTAL -> if (s.rowOpen) Mode.ROW else Mode.NONE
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
                swipe.move(e)
                when (mode) {
                    Mode.DRAWER -> drawer.translationY = (height + swipe.dy).coerceIn(0f, height.toFloat())
                    Mode.ROW -> if (swipe.axis == Swipe.VERTICAL) s.dragRow(swipe.dy)
                    else -> {}
                }
            }
            MotionEvent.ACTION_UP -> {
                val vy = swipe.velocityY(e)
                when (mode) {
                    Mode.DRAWER -> settleDrawer(-swipe.dy > height * Swipe.DRAWER_COMMIT || -vy > Swipe.DRAWER_FLING_DP, vy)
                    Mode.ROW -> if (swipe.axis == Swipe.HORIZONTAL) s.closeRow() else s.releaseRow(swipe.dy, vy)
                    Mode.NOTIFY -> if (swipe.dy > 48 * d || vy > Swipe.PANEL_FLING_DP) home.pullNotifications()
                    Mode.ROW_CLOSE_TAP -> s.closeRow()
                    else -> {}
                }
                swipe.end(); mode = Mode.NONE
            }
            MotionEvent.ACTION_CANCEL -> {
                when (mode) {
                    Mode.DRAWER -> settleDrawer(false, 0f)
                    Mode.ROW -> s.releaseRow(0f, 0f)
                    else -> {}
                }
                swipe.end(); mode = Mode.NONE
            }
        }
        return true
    }

    /** Long press on empty space: the home menu (docs/ux/home-quick.md). */
    fun homeMenu(anchor: View, x: Float, y: Float) {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val calm = l.layout.surface == "calm"
        Menu.show(anchor, x, y, listOf(
            Menu.Item(if (calm) "Quick" else "Calm") { switchSurface() },
            Menu.Item("Wallpaper") {
                try { home.startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper")) } catch (_: Exception) {}
            },
            Menu.Item("Settings") { home.openSettings() },
        ))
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
    fun refresh()
    fun home() {}
    fun back() {}
    fun reset() {}
}

/** Long press on empty space anywhere in a surface opens the home menu. */
@SuppressLint("ClickableViewAccessibility")
fun View.homeMenuOnLongPress(root: () -> HomeView) {
    var x = 0f; var y = 0f
    setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) { x = e.x; y = e.y }; false }
    setOnLongClickListener { root().homeMenu(it, x, y); true }
}

fun roundRect(color: Int, radiusPx: Float, topOnly: Boolean = false) = GradientDrawable().apply {
    setColor(color)
    if (topOnly) cornerRadii = floatArrayOf(radiusPx, radiusPx, radiusPx, radiusPx, 0f, 0f, 0f, 0f)
    else cornerRadius = radiusPx
}

fun label(context: android.content.Context, text: String, sp: Float, color: Int) = TextView(context).apply {
    this.text = text; textSize = sp; setTextColor(color); gravity = Gravity.CENTER_VERTICAL
}
