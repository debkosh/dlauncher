package app.dlauncher

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.util.Base64
import java.io.ByteArrayOutputStream

/** Export and import between this phone and the [PhoneCopy] in a file (docs/design.md). */
object Transfer {
    private const val PLAY_STORE = "com.android.vending"
    /** An exported icon's side in pixels: an app to install is drawn small and greyed. */
    private const val ICON_PX = 96

    /** This phone, as it is named in Android's settings. */
    fun phoneName(c: Context): String = Settings.Global.getString(c.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL

    /** Everything this phone's export holds. Off the main thread: it draws every app's icon. */
    fun read(l: Launcher): PhoneCopy {
        val scores = l.usage.withSeed(l.usage.read().scores)
        val roles = HashMap<String, MutableList<String>>()
        for ((role, pkgs) in Roles.all(l)) pkgs.forEach { roles.getOrPut(it) { ArrayList() } += role }
        val apps = l.catalog.apps.filter { !it.work }.map { a ->
            val pkg = a.component.packageName
            PhoneApp(a.key, a.label, scores[pkg] ?: 0.0, kind(l, pkg), roles[pkg].orEmpty(), encode(l.icons.loadNow(a)))
        }
        // What this phone was still to install, the next one is too.
        val wanted = l.wanted.byKey.values.map { it.export(scores[it.pkg] ?: 0.0) }
        val cols = l.layout.columns
        return PhoneCopy(phoneName(l), System.currentTimeMillis(), cols, l.pageCells() / cols, SceneWallpaper.isCurrent(l),
            apps + wanted, l.store.everything().filter { it.datatype != PhoneCopy.WANTED })
    }

    private fun encode(b: Bitmap): String {
        val out = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        Bitmap.createScaledBitmap(b, ICON_PX, ICON_PX, true).compress(Bitmap.CompressFormat.WEBP, 80, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    @Suppress("DEPRECATION")
    private fun kind(c: Context, pkg: String): PhoneApp.Kind {
        val pm = c.packageManager
        val from = if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName else pm.getInstallerPackageName(pkg)
        return when {
            from == PLAY_STORE -> PhoneApp.Kind.PLAY
            pm.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 -> PhoneApp.Kind.SYSTEM
            else -> PhoneApp.Kind.OTHER
        }
    }

    /**
     * Makes this phone's home, settings and Frequent [from]'s, with the apps it lacks as ones to
     * install. [grid] gives this phone's columns and rows under the settings just imported.
     * Returns the way back.
     */
    fun apply(l: Launcher, from: PhoneCopy, grid: () -> Pair<Int, Int>): () -> Unit {
        val before = l.store.everything()
        val seedBefore = l.usage.seed
        val here = l.keysByPackage()
        val roles = Roles.all(l).mapNotNull { (role, pkgs) -> pkgs.firstNotNullOfOrNull { here[it]?.first() }?.let { role to it } }.toMap()
        l.store.replaceAll(from.home)
        val (cols, rows) = grid()
        l.store.replaceAll(from.homeFor(cols, rows, here.keys) { from.keyHere(it, here, roles) } + from.wanted(here).map(Wanted::item))
        l.usage.seed = Usage.Seed(from.at, from.apps.associate { it.pkg to it.score }.filterValues { it > 0 })
        show(l)
        return { l.store.replaceAll(before); l.usage.seed = seedBefore; show(l) }
    }

    private fun show(l: Launcher) {
        // Placed shortcuts are pinned with the system, or an app may drop them.
        val placed = l.store.all(Layout.C, "slot").map { it.private?.optString("app") }
        placed.filterNotNull().filter { Shortcuts.isKey(it) }.forEach { Shortcuts.syncPins(l, it, placed) }
        l.wanted.reload()
        l.layout.reloaded()
        l.prepare { if (l.apply()) l.layout.reloaded() }
    }

    /** Android's screen that sets our scene as the wallpaper: only the person can confirm one. */
    fun wallpaper(c: Context): Intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, SceneWallpaper.component(c))
}
