package app.dlauncher

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import java.text.Collator

/**
 * Every launchable activity of every profile, kept current from LauncherApps callbacks.
 * An app's key is "package/class", with "@<profile serial>" for a non-main profile, so
 * it survives restarts; on another phone only main-profile keys mean the same app.
 */
class App(
    val key: String,
    val component: ComponentName,
    val user: UserHandle,
    val label: String,
    val work: Boolean,
    val info: LauncherActivityInfo,
) {
    val search: Search.Key = Search.key(label)
}

/** [onUpdated] runs on the main thread for a package that was installed again or changed, before the reload. */
class Catalog(private val context: Context, private val onUpdated: (String) -> Unit, private val onChange: () -> Unit) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    /** Sorted A to Z by label (locale collation), read on the main thread. */
    @Volatile var apps: List<App> = emptyList(); private set
    @Volatile var byKey: Map<String, App> = emptyMap(); private set

    fun keyOf(component: ComponentName, user: UserHandle): String =
        if (user == Process.myUserHandle()) component.flattenToShortString()
        else component.flattenToShortString() + "@" + users.getSerialNumberForUser(user)

    /** Reloads on the calling (background) thread, then publishes on the main thread. */
    fun load() {
        val me = context.packageName
        val list = ArrayList<App>()
        for (user in launcherApps.profiles) {
            val work = user != Process.myUserHandle()
            for (info in launcherApps.getActivityList(null, user)) {
                if (info.componentName.packageName == me) continue
                list += App(keyOf(info.componentName, user), info.componentName, user, info.label.toString(), work, info)
            }
        }
        val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
        list.sortWith { a, b -> collator.compare(a.label, b.label).let { if (it != 0) it else a.work.compareTo(b.work) } }
        val map = list.associateBy { it.key }
        main.post { apps = list; byKey = map; onChange() }
    }

    fun register(executor: java.util.concurrent.Executor) {
        launcherApps.registerCallback(object : LauncherApps.Callback() {
            override fun onPackageRemoved(p: String, u: UserHandle) = reload()
            override fun onPackageAdded(p: String, u: UserHandle) { onUpdated(p); reload() }
            override fun onPackageChanged(p: String, u: UserHandle) { onUpdated(p); reload() }
            override fun onPackagesAvailable(p: Array<out String>, u: UserHandle, r: Boolean) = reload()
            override fun onPackagesUnavailable(p: Array<out String>, u: UserHandle, r: Boolean) = reload()
            override fun onPackagesSuspended(p: Array<out String>, u: UserHandle) = reload()
            override fun onPackagesUnsuspended(p: Array<out String>, u: UserHandle) = reload()
            private fun reload() { executor.execute { load() } }
        }, main)
    }

    fun launch(app: App, bounds: android.graphics.Rect?, opts: android.os.Bundle?) {
        launcherApps.startMainActivity(app.component, app.user, bounds, opts)
    }

    fun appInfo(app: App) = launcherApps.startAppDetailsActivity(app.component, app.user, null, null)
}
