package app.dlauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.File
import java.util.concurrent.Executor

/**
 * Icons as bitmaps at one size: memory first, then a PNG on disk keyed by the app and its
 * last update, then the system (slow, background only). Badged for work apps by the system.
 */
class Icons(private val context: Context, private val executor: Executor) {
    private val sizePx = (64 * context.resources.displayMetrics.density).toInt() // the largest icon size, drawn down for the others
    private val memory = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val dir = File(context.cacheDir, "icons").also { it.mkdirs() }
    private val main = Handler(Looper.getMainLooper())
    private val pending = HashMap<String, MutableList<(Bitmap) -> Unit>>()

    /** The shape the icons in memory were drawn in; a new one in settings drops them all. */
    @Volatile private var shape = IconShape.current()

    private fun stamp(app: App, shape: String): String {
        val t = try { context.packageManager.getPackageInfo(app.component.packageName, 0).lastUpdateTime } catch (_: Exception) { 0L }
        return Integer.toHexString((app.key + t + shape).hashCode())
    }

    /** Main thread: the shape setting moved on since these were drawn. */
    private fun checkShape() {
        val now = IconShape.current()
        if (now != shape) { shape = now; memory.evictAll() }
    }

    /** An app update can bring a new icon: drop the package's icons from memory, so the next get reads them again. */
    fun forget(pkg: String) {
        memory.snapshot().keys.filter { it.startsWith("$pkg/") }.forEach { memory.remove(it) }
    }

    fun cached(app: App): Bitmap? { checkShape(); return memory.get(app.key) }

    /** Calls [done] on the main thread; at once when in memory. */
    fun get(app: App, done: (Bitmap) -> Unit) {
        checkShape()
        memory.get(app.key)?.let { done(it); return }
        synchronized(pending) {
            pending[app.key]?.let { it += done; return }
            pending[app.key] = mutableListOf(done)
        }
        executor.execute {
            val bmp = loadNow(app)
            main.post {
                val waiters = synchronized(pending) { pending.remove(app.key) } ?: return@post
                waiters.forEach { it(bmp) }
            }
        }
    }

    /** Background thread: disk, else the system, then saved to disk. */
    fun loadNow(app: App): Bitmap {
        memory.get(app.key)?.let { return it }
        val sh = shape
        val f = File(dir, stamp(app, sh) + ".png")
        val bmp = (if (f.isFile) BitmapFactory.decodeFile(f.path) else null) ?: render(app, sh).also { b ->
            try { f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (_: Exception) {}
        }
        memory.put(app.key, bmp)
        return bmp
    }

    /** The app's own icon in [shape], then the work badge on top for a work app. */
    private fun render(app: App, shape: String): Bitmap {
        val b = IconShape.render(app.info.getIcon(0), sizePx, shape)
        if (!app.work) return b
        val badged: Drawable = context.packageManager.getUserBadgedIcon(BitmapDrawable(context.resources, b), app.user)
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        badged.setBounds(0, 0, sizePx, sizePx)
        badged.draw(Canvas(out))
        return out
    }
}
