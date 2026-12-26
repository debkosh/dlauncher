package app.dlauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * The scene as the phone's wallpaper: a still picture of the part home shows, set as any photo is
 * (docs/ux/wallpapers.md). It is Android's from then on, so it is there whatever becomes of our
 * process; home draws the moving scene over the same picture ([SceneView]).
 */
object StillPicture {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private fun prefs(c: Context) = c.getSharedPreferences("scene-wallpaper", Context.MODE_PRIVATE)
    private fun id(c: Context, which: Int) = try { WallpaperManager.getInstance(c).getWallpaperId(which) } catch (_: Exception) { -1 }

    /** Home, told that the wallpaper is now our scene, for when it is in view already. */
    var onSet: (() -> Unit)? = null

    /** A whole picture and what it shows: its look with dim and blur, the scheme, and the time its sun and moon are placed for. */
    class Pic(val bmp: Bitmap, val look: Look, val key: String, val dark: Boolean, val at: Long, val fin: Finish) {
        /** Home's labels are dark on the light scheme, unless it is turned down or dimmed by a quarter or more (home-quick.md). */
        val darkText get() = !dark && look.lightLevel * (1 - fin.dim) > 0.75

        /** The part home's own page shows, as large as the screen. */
        fun home(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(bmp, Placement.window(bmp.width, bmp.height, w, h, look, 0f).rect(), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    /**
     * Whether the phone's wallpaper is the one we set: any other has another id. While we set one
     * ("setting"), and after a process that ended doing so, its id isn't known yet: it is ours.
     */
    fun isCurrent(c: Context): Boolean {
        val s = prefs(c)
        return s.getBoolean("setting", false) || s.getInt("id", 0).let { it > 0 && it == id(c, WallpaperManager.FLAG_SYSTEM) }
    }

    /** Whether the lock screen has no wallpaper of its own. */
    fun lockIsHomes(c: Context) = id(c, WallpaperManager.FLAG_LOCK) < 0

    /** When the sun and moon in the wallpaper are placed for, if it shows this look. */
    fun at(c: Context, key: String): Long? = prefs(c).takeIf { it.getString("look", null) == key }?.getLong("at", 0L)?.takeIf { it > 0 }

    fun darkText(c: Context) = prefs(c).getBoolean("darkText", false)

    /** The screen upright, the bars counted, as home and the wallpaper see it. */
    fun screen(c: Context): Pair<Int, Int> {
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        (c.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.getRealMetrics(m)
        return minOf(m.widthPixels, m.heightPixels) to maxOf(m.widthPixels, m.heightPixels)
    }

    fun key(look: Look, fin: Finish) = look.toJson() + fin

    fun now(l: Launcher, look: Look, w: Int, h: Int): Pic {
        val at = System.currentTimeMillis()
        val sky = look.sky(at, TimeZone.getDefault())
        val dark = look.dark(SceneWallpaper.phoneDark(l), sky)
        val fin = Finish.of(l)
        return Pic(SceneWallpaper.render(SceneLibrary.get(l, look.scene)!!, look, w, h, dark, sky, fin = fin), look, key(look, fin), dark, at, fin)
    }

    /** Makes `look` the wallpaper of home, and of the lock screen with `lock`; `done` on the main thread says whether it is. */
    fun set(l: Launcher, look: Look, lock: Boolean, done: (Boolean) -> Unit = {}) {
        val (w, h) = screen(l)
        worker.execute {
            val ok = put(l, now(l, look, w, h), lock)
            main.post { if (ok) onSet?.invoke(); done(ok) }
        }
    }

    /**
     * Home has gone from view showing `p`: the wallpaper becomes the same, so he comes back to
     * what he left. Not for a sun or moon that has hardly moved, since each change makes Android
     * work its colours out again.
     */
    fun follow(l: Launcher, p: Pic) = worker.execute {
        val s = prefs(l)
        val (w, h) = screen(l)
        if (!isCurrent(l) || (!s.getBoolean("setting", false) && at(l, p.key) != null && s.getBoolean("dark", false) == p.dark && s.getString("size", "") == "$w|$h" && !moved(p.look, at(l, p.key)!!, p.at))) return@execute
        put(l, p, lock = s.getBoolean("lock", false) && lockIsHomes(l))
    }

    /** Whether the sun or moon has moved a visible way (2 % of its arc) between two times. */
    fun moved(look: Look, from: Long, to: Long): Boolean {
        if (look.hour != null) return false
        val a = Sky(from, TimeZone.getDefault())
        val b = Sky(to, TimeZone.getDefault())
        return travelled(a.sun, b.sun) >= 0.02 || travelled(a.moon, b.moon) >= 0.02
    }

    /** How far along its arc a body travels from `a` to `b` (a body not up rises at 0 or sets at 1). */
    fun travelled(a: Double?, b: Double?): Double {
        if (a == null && b == null) return 0.0
        val f = a ?: 0.0
        val t = b ?: 1.0
        return if (t >= f) t - f else 1 - f + t
    }

    private fun put(l: Launcher, p: Pic, lock: Boolean): Boolean {
        val (w, h) = screen(l)
        val which = WallpaperManager.FLAG_SYSTEM or (if (lock) WallpaperManager.FLAG_LOCK else 0)
        prefs(l).edit().putBoolean("setting", true).commit()
        val id = try { WallpaperManager.getInstance(l).setBitmap(p.home(w, h), null, true, which) } catch (e: Exception) {
            android.util.Log.w("dlauncher", "wallpaper", e); 0
        }
        if (id <= 0) { prefs(l).edit().putBoolean("setting", false).commit(); return false }
        prefs(l).edit().putBoolean("setting", false).putInt("id", id).putString("look", p.key).putLong("at", p.at).putBoolean("dark", p.dark).putBoolean("darkText", p.darkText)
            .putBoolean("lock", lock).putString("size", "$w|$h").commit()
        return true
    }
}
