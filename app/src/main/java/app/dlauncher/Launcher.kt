package app.dlauncher

import android.app.Application
import android.os.Handler
import android.os.Looper
import io.github.sudiptadeb.amarit.Amarit
import io.github.sudiptadeb.amarit.Updater
import java.util.concurrent.Executors

/**
 * The process-wide core: one background executor, the store and layout model, the catalog,
 * icons and usage. Surfaces read [frequent] and [recent], which change only when home is not
 * in front (see [prepare]).
 */
class Launcher : Application() {
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "dlauncher-bg").apply { priority = Thread.NORM_PRIORITY - 1 } }
    val main = Handler(Looper.getMainLooper())
    lateinit var store: Store; private set
    lateinit var layout: Layout; private set
    lateinit var catalog: Catalog; private set
    lateinit var icons: Icons; private set
    lateinit var usage: Usage; private set
    lateinit var wanted: Wanted; private set
    var updater: Updater? = null; private set
    var cadence: UpdateCadence? = null; private set
    /** Home's one AppWidgetHost, for Android app widgets on his pages (AppWidgets.kt). */
    val widgetHost by lazy { Host(this) }
    /** Home ink: dark labels on a wallpaper that asks for dark text (Ink). */
    var darkInk = false

    /** The Frequent page's cells, by app key (null = empty), as last prepared. */
    var frequent: List<String?> = emptyList(); private set
    /** Recently opened apps, most recent first, by app key. */
    var recent: List<String> = emptyList(); private set
    var usagePartial = true; private set
    private var scores: Map<String, Double> = emptyMap()

    private val catalogListeners = ArrayList<() -> Unit>()
    fun onCatalog(l: () -> Unit) { catalogListeners += l }

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = Store(this)
        layout = Layout(store)
        usage = Usage(this)
        icons = Icons(this, executor)
        wanted = Wanted(this)
        catalog = Catalog(this, { icons.forget(it); Shortcuts.forget(it) }) { wanted.prune(); catalogListeners.forEach { it() } }
        // The Frequent order last shown is on disk, so home's first frame needs no ranking.
        frequent = cellsFromSaved()
        executor.execute {
            catalog.load()
            catalog.register(executor)
        }
        LockScreen.start(this)
        try {
            // A notification rather than a dialog: an update prompt must never cover home.
            updater = Amarit.start(this, Amarit.channel(BuildConfig.CHANNEL), Amarit.interval(UpdateCadence.every(BuildConfig.CHANNEL)))
                .also { cadence = UpdateCadence(this, it).apply { start() } }
        } catch (e: Exception) {
            android.util.Log.w("dlauncher", "updates off: $e")
        }
    }

    fun cells(): Int = layout.pref("frequentCells", 25)
    /** Slots on each of his own pages: rows × columns. */
    fun pageCells(): Int = layout.pref("pageCells", 30)

    private fun cellsFromSaved(): List<String?> {
        val saved = layout.frequentOrder()
        val pins = layout.pins()
        val n = cells()
        val out = arrayOfNulls<String>(n)
        pins.forEach { (i, k) -> if (i < n) out[i] = k }
        val it = saved.filter { it !in pins.values }.iterator()
        for (i in 0 until n) if (out[i] == null && it.hasNext()) out[i] = it.next()
        return out.toList()
    }

    /**
     * Reads usage and ranks Frequent on the background executor; the result is applied by
     * [apply], which home calls when it next comes to the front.
     */
    fun prepare(done: () -> Unit = {}) {
        executor.execute {
            val snap = usage.read()
            val apps = catalog.apps
            if (apps.isEmpty()) return@execute
            // Usage is per package; the score goes to each launchable app of the main profile.
            val byPkg = apps.filter { !it.work }.groupBy { it.component.packageName }
            val s = HashMap<String, Double>()
            val used = usage.withSeed(snap.scores)
            for ((pkg, score) in used) byPkg[pkg]?.forEach { s[it.key] = score }
            // Apps to install stand where they belong, greyed, until they are.
            for (w in wanted.byKey.values) used[w.pkg]?.let { s[w.key] = it }
            val excluded = HashSet<String>().apply {
                addAll(layout.slots(Layout.DOCK, Layout.DOCK_SLOTS).filterNotNull())
                addAll(layout.hiddenKeys())
                addAll(layout.excludedKeys())
            }
            val cells = Ranking.frequent(cells(), s, layout.frequentOrder(), layout.pins(), excluded)
            val rec = snap.recent.flatMap { byPkg[it]?.take(1) ?: emptyList() }.map { it.key }
            layout.saveFrequentOrder(cells.filterNotNull().filter { it !in layout.pins().values })
            main.post {
                pending = Triple(cells, rec, snap.partial)
                scores = s
                done()
            }
        }
    }

    private var pending: Triple<List<String?>, List<String>, Boolean>? = null

    /** Applies the last prepared order; true when something changed. */
    fun apply(): Boolean {
        val p = pending ?: return false
        pending = null
        val changed = p.first != frequent || p.second != recent || p.third != usagePartial
        frequent = p.first; recent = p.second; usagePartial = p.third
        return changed
    }

    /** Usage Access was just turned on (he came back from its switch): the partial hint goes now,
     *  the full ranking waits for the next prepare, so nothing moves under his eyes. */
    fun usageGrantedSince(): Boolean {
        if (!usagePartial || !usage.granted()) return false
        usagePartial = false
        return true
    }

    fun score(key: String): Double = scores[key] ?: 0.0

    /** The first run's dock: the phone's dialer, messages, browser, camera and Settings. */
    fun seedDock() {
        if (layout.pref("seeded", false)) return
        fun pick(role: String): String? = Roles.default(this, role)
            ?.let { pkg -> catalog.apps.firstOrNull { !it.work && it.component.packageName == pkg }?.key }
        // By role, on a fresh install only (docs/ux/README.md): dialer, messages, browser,
        // camera and the system Settings app. An existing layout is never touched.
        val picks = Roles.DOCK.mapNotNull { pick(it) }.distinct()
        picks.take(Layout.DOCK_SLOTS).forEachIndexed { i, k -> layout.setSlot(Layout.DOCK, i, k) }
        layout.setPref("seeded", true)
    }

    /** This phone's apps, work profile aside: their keys by package. */
    fun keysByPackage(): Map<String, List<String>> = catalog.apps.filter { !it.work }.groupBy({ it.component.packageName }, { it.key })

    /** What [key]'s app is called, here or not. */
    fun nameOf(key: String): String = layout.label(key) ?: catalog.byKey[key]?.label ?: wanted.byKey[key]?.name ?: key.substringBefore('/')

    companion object {
        lateinit var instance: Launcher; private set
    }
}
