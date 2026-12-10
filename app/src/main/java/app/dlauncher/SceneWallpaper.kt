package app.dlauncher

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * dlauncher's scenes as the phone's wallpaper (docs/ux/wallpapers.md, "The wallpaper service").
 * Never animated: the picture is drawn once into a bitmap and only slid as pages turn. It is
 * drawn again only when something it shows changes: his look, the light or dark scheme, the
 * screen's size, or the sun and moon moving (checked every five minutes while it shows).
 * It reports its own colours, so Android (and our label ink) knows when it wants dark text.
 */
class SceneWallpaper : WallpaperService() {
    private val engines = ArrayList<Eng>()

    override fun onCreateEngine(): Engine = Eng().also { engines += it }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        engines.forEach { it.refresh() }
    }

    inner class Eng : Engine() {
        private val l get() = application as Launcher
        private val main = Handler(Looper.getMainLooper())
        private val worker = Executors.newSingleThreadExecutor()
        /**
         * Frames are drawn here, not on the main thread: home shares that thread, and posting a
         * frame waits for a free buffer (about a frame long), which stalled home's page slide.
         * Only the latest offset is drawn; older ones still queued are dropped.
         */
        private val drawThread = android.os.HandlerThread("wallpaper-frames").apply { start() }
        private val drawer = Handler(drawThread.looper)
        private val drawFrame = Runnable { drawNow() }
        @Volatile private var w = 0
        @Volatile private var h = 0
        @Volatile private var bmp: Bitmap? = null
        private var drawnFor: String? = null
        /** The scheme and look last drawn: a scheme change alone waits until home isn't showing. */
        private var drawnDark: Boolean? = null
        private var drawnLook: String? = null
        private var visible = false
        private var busyFor: String? = null
        @Volatile private var x = 0.5f
        @Volatile private var xStep = 0f
        private var colours: WallpaperColors? = null
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val tick = Runnable { refresh(); schedule() }
        private val onLayout: () -> Unit = { main.post { refresh() } }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(true)
            l.layout.onChange(onLayout)
        }

        override fun onDestroy() {
            l.layout.removeOnChange(onLayout)
            main.removeCallbacks(tick)
            worker.shutdownNow()
            drawer.removeCallbacks(drawFrame)
            drawer.post { bmp?.recycle(); bmp = null }
            drawThread.quitSafely()
            engines -= this
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            w = width; h = height
            refresh()
            frame()
        }

        /** Android wants the frame on the surface before this returns. */
        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) = onDrawThread { drawNow() }

        /** No frame may touch the surface once it is gone. */
        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            drawer.removeCallbacks(drawFrame)
            onDrawThread {}
            super.onSurfaceDestroyed(holder)
        }

        /** Runs [f] on the draw thread and waits for it (briefly), so it follows any frame in flight. */
        private fun onDrawThread(f: () -> Unit) {
            val done = java.util.concurrent.CountDownLatch(1)
            if (drawer.post { try { f() } finally { done.countDown() } }) done.await(500, java.util.concurrent.TimeUnit.MILLISECONDS)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            main.removeCallbacks(tick)
            // hidden: catch up on a scheme change held back while it showed
            refresh()
            if (visible) schedule()
        }

        private fun schedule(): Boolean = main.postDelayed(tick, 5 * 60_000L)

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xOffsetStep: Float, yOffsetStep: Float, xPixels: Int, yPixels: Int) {
            x = xOffset; xStep = xOffsetStep
            frame()
        }

        override fun onComputeColors(): WallpaperColors? = colours

        /** Draws the picture again in the background if what it shows has changed. */
        fun refresh() {
            if (w == 0) return
            val look = current(l) ?: return
            val file = SceneLibrary.get(this@SceneWallpaper, look.scene) ?: return
            val now = System.currentTimeMillis()
            val sky = look.sky(now, TimeZone.getDefault())
            val dark = look.dark(phoneDark(this@SceneWallpaper), sky)
            // the sun and moon are placed to the nearest 1/200 of their path, the phase to 1/100
            val key = listOf(look.toJson(), dark, w, h, sky.sun?.let { (it * 200).roundToInt() }, sky.moon?.let { (it * 200).roundToInt() },
                (sky.moonPhase * 100).roundToInt(), sky.day).joinToString("|")
            if (key == drawnFor || key == busyFor) return
            // light to dark (sunset, or the phone's theme) is a hard cut: not while home shows
            if (visible && drawnDark != null && dark != drawnDark && look.toJson() == drawnLook) return
            busyFor = key
            worker.execute {
                val pic = render(file, look, w, h, dark, sky)
                main.post {
                    if (busyFor != key) return@post
                    busyFor = null
                    val old = bmp
                    bmp = pic
                    // after any frame still drawing the old picture
                    drawer.post { old?.recycle() }
                    drawnFor = key
                    drawnDark = dark
                    drawnLook = look.toJson()
                    frame()
                    colours = homeColours(pic, dark, look)
                    if (Build.VERSION.SDK_INT >= 27) notifyColorsChanged()
                }
            }
        }

        /** Asks for a frame at the current offset; only the latest asked for is drawn. */
        private fun frame() {
            drawer.removeCallbacks(drawFrame)
            drawer.post(drawFrame)
        }

        /** Where the screen's window sits on the picture, and draws it there (draw thread only). */
        private fun drawNow() {
            val b = bmp ?: return
            if (b.isRecycled || w == 0) return
            val holder = surfaceHolder
            val c: Canvas = try { holder.lockHardwareCanvas() } catch (_: Exception) { null } ?: return
            try {
                c.drawBitmap(b, window(b, l.layout.pref("wallpaperScroll", true)), RectF(0f, 0f, w.toFloat(), h.toFloat()), paint)
            } finally {
                holder.unlockCanvasAndPost(c)
            }
        }

        /** The part of the picture the screen shows at the current offset, in bitmap pixels. */
        private fun window(b: Bitmap, moves: Boolean): Rect {
            val look = current(l) ?: Look("", "")
            val pages = l.layout.pageOrder()
            val n = if (xStep > 0f) (1f / xStep).roundToInt() + 1 else pages.size.coerceAtLeast(1)
            val home = pages.indexOf(l.layout.homePage()).coerceAtLeast(0).toFloat()
            val at = if (moves && n > 1) x * (n - 1) else home
            return Placement.window(b.width, b.height, w, h, look, at - home, n).rect()
        }

        /**
         * Home's colours, as Android's picker would find them; from Android 12 with our own hint,
         * since we know the scheme: dark text on the light scheme (home-quick.md's ink rule), a
         * dark theme on the dark one.
         */
        private fun homeColours(b: Bitmap, dark: Boolean, look: Look): WallpaperColors? {
            if (Build.VERSION.SDK_INT < 27) return null
            val r = Placement.window(b.width, b.height, w, h, look, 0f)
            val crop = Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height())
            val small = Bitmap.createScaledBitmap(crop, 112, (112f * r.height() / r.width()).toInt().coerceAtLeast(1), true)
            val found = WallpaperColors.fromBitmap(small)
            if (Build.VERSION.SDK_INT < 31) return found
            // dimmed by a quarter or more, the light scheme is no longer light enough for dark text
            val hints = when {
                dark -> WallpaperColors.HINT_SUPPORTS_DARK_THEME
                look.dim < 0.25 -> WallpaperColors.HINT_SUPPORTS_DARK_TEXT
                else -> 0
            }
            return WallpaperColors(found.primaryColor, found.secondaryColor, found.tertiaryColor, hints)
        }
    }

    companion object {
        fun component(c: Context) = ComponentName(c, SceneWallpaper::class.java)

        /** Whether our scenes are the phone's wallpaper now. */
        fun isCurrent(c: Context) = try {
            WallpaperManager.getInstance(c).wallpaperInfo?.component == component(c)
        } catch (_: Exception) {
            false
        }

        fun current(l: Launcher): Look? = Look.parse(l.layout.pref("wallpaperLook", ""))

        fun phoneDark(c: Context) = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        /**
         * The picture for a w × h screen: [Painter.SCREENS] screens wide, times the zoom, drawn
         * at up to about 3.5 million pixels and scaled up when shown (scenes are soft, and the
         * grain hides the scaling).
         */
        fun render(file: SceneFile, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky, budget: Double = 3.5e6): Bitmap {
            val pw = w * Painter.SCREENS * look.zoom
            val ph = h * look.zoom
            val s = minOf(1.0, sqrt(budget / (pw * ph)))
            val bw = (pw * s).roundToInt()
            val bh = (ph * s).roundToInt()
            val px = Painter.paint(file, look, bw, bh, dark, sky)
            return Bitmap.createBitmap(px, bw, bh, Bitmap.Config.ARGB_8888)
        }
    }
}

/** Where a screen sits on a picture: shared by the wallpaper and the customise preview. */
object Placement {
    /** Each page turned moves the window half a screen, less when many pages would run off the picture. */
    const val STEP = 0.5f

    /**
     * The window, in a bw × bh picture, of a sw × sh screen `pages` pages from home (fractions
     * while a page turns). Home's window is at `look.start` across the picture; zoom crops
     * around the middle of the height.
     */
    fun window(bw: Int, bh: Int, sw: Int, sh: Int, look: Look, pages: Float, n: Int = 1): Win {
        val wh = bh / look.zoom.toFloat()
        val ww = wh * sw / sh
        val top = (bh - wh) / 2
        val span = bw - ww
        val step = if (n > 1) min(STEP * ww, span / (n - 1)) else STEP * ww
        val left = (look.start.toFloat() * span + pages * step).coerceIn(0f, span)
        return Win(left.roundToInt(), top.roundToInt(), (left + ww).roundToInt().coerceAtMost(bw), (top + wh).roundToInt().coerceAtMost(bh))
    }

    /** A window in picture pixels (android.graphics.Rect would not run in JVM tests). */
    data class Win(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun width() = right - left
        fun height() = bottom - top
        fun rect() = Rect(left, top, right, bottom)
    }
}
