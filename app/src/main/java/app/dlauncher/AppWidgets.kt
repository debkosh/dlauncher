package app.dlauncher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Color
import android.graphics.Outline
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import android.os.UserManager
import android.util.SizeF
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * Home's one AppWidgetHost (widgets.md, "Android app widgets"). It listens while home is
 * started, and tells home when providers change (an app disabled, enabled or updated).
 */
class Host(context: Context) : AppWidgetHost(context, ID) {
    var onProvidersChanged: (() -> Unit)? = null

    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView = HostView(context)

    override fun onProvidersChanged() { onProvidersChanged?.invoke() }

    companion object {
        const val ID = 1024

        /**
         * A widget's setup screen is started by the system from a PendingIntent on our behalf;
         * from Android 14 that start is blocked unless we let it use our being in front.
         */
        @Suppress("DEPRECATION")
        fun startOptions(): Bundle? = if (Build.VERSION.SDK_INT >= 34) android.app.ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
    }
}

/** A hosted widget's view; reports when the provider failed, so our "Can't load" card shows. */
class HostView(context: Context) : AppWidgetHostView(context) {
    var onFailed: (() -> Unit)? = null

    override fun getErrorView(): View {
        post { onFailed?.invoke() }
        return View(context)
    }
}

/**
 * Activity results for home, by request code. A plain Activity has only onActivityResult, so
 * whoever starts one registers what to do with its result here.
 */
object Results {
    private var next = 4000
    private val waiting = HashMap<Int, (Int, Intent?) -> Unit>()

    fun expect(done: (Int, Intent?) -> Unit): Int = next++.also { waiting[it] = done }

    fun deliver(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        val done = waiting.remove(requestCode) ?: return false
        done(resultCode, data); return true
    }
}

/** Where a cell is now, in dp, set as home lays out its pages; app widget sizes are read in it. */
object CellPitch {
    var wDp = 80f; var hDp = 110f; var columns = 5; var rows = 6
}

/**
 * An Android app widget on his pages, the second kind behind [Widget]. State: {appWidgetId,
 * provider (a flattened ComponentName), user (its serial), label, app}.
 */
class AppWidget(private val wid: String, private val model: Layout, private val l: Launcher) : Widget {
    override val kind = KIND
    private val mgr get() = AppWidgetManager.getInstance(l)
    private fun state(): JSONObject? = model.widget(wid)?.state
    val appWidgetId get() = state()?.optInt("appWidgetId", -1) ?: -1
    val info: AppWidgetProviderInfo? get() = appWidgetId.takeIf { it >= 0 }?.let { mgr.getAppWidgetInfo(it) }
    private val sizing get() = info?.let { sizingOf(it, l) }

    override val minSize get() = sizing?.min ?: Size(1, 1)
    override val defaultSize get() = sizing?.default ?: Size(2, 2)
    override val sizes get() = listOf(defaultSize)
    override val canFill get() = sizing?.canFill ?: false
    override val resizeW get() = sizing?.resizeW ?: false
    override val resizeH get() = sizing?.resizeH ?: false
    override val settingsLabel get() = if (reconfigurable()) "Settings" else null

    private fun reconfigurable() = Build.VERSION.SDK_INT >= 28 &&
        info?.let { it.configure != null && it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0 } == true

    private var box: FrameLayout? = null
    private var hosted: HostView? = null
    private var failed = false
    private var lastDp: Pair<Int, Int>? = null

    override fun view(context: Context): View = box ?: FrameLayout(context).also { box = it; show() }

    /** Its provider may have come or gone (disabled, storage, updated): show what is true now. */
    override fun changed() {
        if (info == null && rebind()) return
        val available = info != null
        if (available && (hosted == null || failed)) show()
        else if (!available && hosted != null) show()
    }

    /**
     * Android deletes a widget's id when its app is disabled, so when the app is back the widget
     * is bound again under a new id, as Launcher3 does (allowed once he said "always allow").
     * The new record redraws it.
     */
    private fun rebind(): Boolean {
        val p = model.widget(wid) ?: return false
        val want = provider() ?: return false
        val u = user() ?: return false
        val i = installed(u, want) ?: return false
        val id = l.widgetHost.allocateAppWidgetId()
        if (!mgr.bindAppWidgetIdIfAllowed(id, u, want, null)) { l.widgetHost.deleteAppWidgetId(id); return false }
        val old = appWidgetId
        if (old >= 0 && mgr.getAppWidgetInfo(old) == null) l.widgetHost.deleteAppWidgetId(old)
        model.putWidget(p.copy(state = JSONObject(p.state.toString()).put("appWidgetId", id).put("label", i.loadLabel(l.packageManager))))
        return true
    }

    private fun installed(u: UserHandle, want: ComponentName) =
        try { mgr.getInstalledProvidersForProfile(u).firstOrNull { it.provider == want } } catch (_: Exception) { null }

    /** Its provider, when the widget came with an import and was never bound on this phone. */
    private fun toAllow(): AppWidgetProviderInfo? {
        if (appWidgetId >= 0) return null
        return installed(user() ?: return null, provider() ?: return null)
    }

    private fun show() {
        val b = box ?: return
        b.removeAllViews(); hosted = null
        val i = info
        if (i == null || failed) { b.addView(card(b.context, failed)); b.outlineProvider = ViewOutlineProvider.BACKGROUND; b.clipToOutline = false; return }
        val v = l.widgetHost.createView(b.context, appWidgetId, i) as HostView
        v.onFailed = { failed = true; show() }
        hosted = v
        // Before Android 12 a widget draws as it is, 8 dp inside its cells (ours are 6 and 4 in).
        if (Build.VERSION.SDK_INT < 31) { val d = b.resources.displayMetrics.density; b.setPadding((2 * d).toInt(), (4 * d).toInt(), (2 * d).toInt(), (4 * d).toInt()) }
        b.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        lastDp?.let { (w, h) -> report(w, h) }
        if (Build.VERSION.SDK_INT >= 31) v.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> clip(b, v) }
    }

    /** On Android 12 and up, a widget that marks its background is clipped to the system's widget radius. */
    private fun clip(b: FrameLayout, v: View) {
        if (Build.VERSION.SDK_INT < 31) return
        val marked = v.findViewById<View>(android.R.id.background) != null
        if (marked == b.clipToOutline) return
        val r = b.resources.getDimension(android.R.dimen.system_app_widget_background_radius)
        b.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) = o.setRoundRect(0, 0, view.width, view.height, r)
        }
        b.clipToOutline = marked
    }

    /** "Can't load X widget / Tap to try again", or greyed "Not available": our clock-card look, with the app's icon. */
    private fun card(c: Context, cantLoad: Boolean): View {
        val d = c.resources.displayMetrics.density
        val s = state()
        val allow = if (cantLoad) null else toAllow()
        val label = s?.optString("label").orEmpty().ifEmpty { s?.optString("app").orEmpty() }
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = roundRect(0x8C1E2025.toInt(), 24 * d)
            setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
            addView(ImageView(c).apply { setImageDrawable(appIcon(c)) }, LinearLayout.LayoutParams((32 * d).toInt(), (32 * d).toInt()))
            addView(TextView(c).apply {
                text = if (cantLoad) "Can't load $label widget" else if (allow != null) label else "Not available"
                textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(0, (6 * d).toInt(), 0, 0)
            })
            if (cantLoad) {
                addView(TextView(c).apply { text = "Tap to try again"; textSize = 12f; setTextColor(0xCCFFFFFF.toInt()); gravity = Gravity.CENTER })
                setOnClickListener { failed = false; show() }
            } else if (allow != null) {
                addView(TextView(c).apply { text = "Tap to show it here"; textSize = 12f; setTextColor(0xCCFFFFFF.toInt()); gravity = Gravity.CENTER })
                setOnClickListener { (c as HomeActivity).root.fillWidget(wid, allow) }
            } else alpha = 0.7f
        }
    }

    private fun provider(): ComponentName? = state()?.optString("provider")?.let { ComponentName.unflattenFromString(it) }
    private fun user(): UserHandle? = state()?.optLong("user", -1)?.takeIf { it >= 0 }?.let { (l.getSystemService(Context.USER_SERVICE) as UserManager).getUserForSerialNumber(it) }

    private fun appIcon(c: Context) = try {
        val pkg = provider()?.packageName ?: ""
        val apps = c.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        apps.getApplicationInfo(pkg, 0, user() ?: android.os.Process.myUserHandle()).loadIcon(c.packageManager)
    } catch (_: Exception) { c.packageManager.defaultActivityIcon }

    /** Its app is no longer installed for its user: the widget goes (with no Undo). */
    fun uninstalled(): Boolean {
        if (info != null) return false
        val pkg = provider()?.packageName ?: return true
        return try {
            (l.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps).getApplicationInfo(pkg, 0, user() ?: android.os.Process.myUserHandle())
            false
        } catch (_: Exception) { true }
    }

    /** Every size change goes to the widget, a list of sizes on Android 12 and up, so it picks its layout. */
    override fun sized(widthDp: Int, heightDp: Int) {
        lastDp = widthDp to heightDp
        report(widthDp, heightDp)
    }

    @Suppress("DEPRECATION")
    private fun report(w: Int, h: Int) {
        val v = hosted ?: return
        if (Build.VERSION.SDK_INT >= 31) v.updateAppWidgetSize(Bundle(), listOf(SizeF(w.toFloat(), h.toFloat())))
        else v.updateAppWidgetSize(null, w, h, w, h)
    }

    override fun settings(activity: Activity) {
        if (!reconfigurable()) return
        l.widgetHost.startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, Results.expect { _, _ -> }, Host.startOptions())
    }

    companion object {
        const val KIND = "app"

        /** Its sizes in our cells now, from the provider's dp sizes (WidgetModel: AppWidgetCells). */
        fun sizingOf(i: AppWidgetProviderInfo, c: Context): AppSizing {
            val d = c.resources.displayMetrics.density
            fun dp(px: Int) = (px / d).toInt()
            val old = Build.VERSION.SDK_INT < 31
            val target = if (old) 0 to 0 else i.targetCellWidth to i.targetCellHeight
            val max = if (old) 0 to 0 else dp(i.maxResizeWidth) to dp(i.maxResizeHeight)
            return AppWidgetCells.sizing(dp(i.minWidth), dp(i.minHeight), dp(i.minResizeWidth), dp(i.minResizeHeight), max.first, max.second,
                target.first, target.second, i.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0, i.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0,
                CellPitch.wDp, CellPitch.hDp, if (old) 16f else 12f, if (old) 16f else 8f, CellPitch.columns, CellPitch.rows)
        }

        /** A new app widget's state. */
        fun state(id: Int, i: AppWidgetProviderInfo, c: Context): JSONObject {
            val um = c.getSystemService(Context.USER_SERVICE) as UserManager
            return JSONObject().put("appWidgetId", id).put("provider", i.provider.flattenToString())
                .put("user", um.getSerialNumberForUser(i.profile)).put("label", i.loadLabel(c.packageManager))
                .put("app", try { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(i.provider.packageName, 0)).toString() } catch (_: Exception) { "" })
        }

        /**
         * On start: ids the host holds that no placed widget uses are freed, and a placed widget
         * whose id is bound to another provider is dropped. One whose id is gone stays while its
         * app is installed (disabled, say), to be bound again when it is back.
         */
        fun prune(l: Launcher) {
            val host = l.widgetHost
            val mgr = AppWidgetManager.getInstance(l)
            val ids = host.appWidgetIds.toSet()
            val placed = l.layout.widgets().filter { it.kind == KIND }
            for (p in placed) {
                val id = p.state.optInt("appWidgetId", -1)
                val bound = mgr.getAppWidgetInfo(id)?.provider?.flattenToString()
                if (bound != null && bound != p.state.optString("provider")) l.layout.removeWidget(p.id)
            }
            val held = l.layout.widgets().filter { it.kind == KIND }.map { it.state.optInt("appWidgetId", -1) }.toSet()
            for (id in ids) if (id !in held && id !in pending) host.deleteAppWidgetId(id)
        }

        /** Ids being added (the allow and configure screens are open over home), kept from [prune]. */
        val pending = HashSet<Int>()
    }
}
