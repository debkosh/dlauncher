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
 * The picture is drawn once into a bitmap and only slid as pages turn. It is drawn again only
 * when something it shows changes: his look, the light or dark scheme, the screen's size, or
 * the sun and moon moving (checked every five minutes while it shows).
 *
 * The one movement: when home shows again and the sun or moon has moved a visible way since he
 * last saw it (say overnight), they travel from where he saw them to where they are now, over
 * a second or three, pausing while pages slide. Otherwise nothing moves.
 *
 * It reports its own colours, so Android (and our label ink) knows when it wants dark text.
 */
class SceneWallpaper : WallpaperService() {
    private val engines = ArrayList<Eng>()

    override fun onCreateEngine(): Engine = Eng().also { engines += it }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        engines.forEach { it.refresh() }
    }

    /** The sun and moon travelling over a picture in parts (draw thread only). */
    private class Anim(val file: Drawing, val back: Bitmap, val front: Bitmap, val sprites: List<Mover>, val dur: Long, val dark: Boolean, val look: Look, val fin: Finish) {
        var t = 0L
        var last = 0L
        fun progress(): Float {
            val p = (t.toFloat() / dur).coerceIn(0f, 1f)
            return if (p < 0.5f) 4 * p * p * p else 1 - (-2 * p + 2).let { it * it * it } / 2
        }
    }

    /**
     * One body on its way: from `from` along its arc by `length` (past 1 it sets and rises again
     * at 0). A body not up at the start rises from the horizon and fades in; one not up at the
     * end sets and fades out.
     */
    private class Mover(val s: Painter.Sprite, val from: Double, val length: Double, val rises: Boolean, val sets: Boolean) {
        fun at(p: Float): Double = (from + length * p).let { it - kotlin.math.floor(it) }
        fun alpha(p: Float): Float = when {
            rises && p < 0.3f -> p / 0.3f
            sets && p > 0.7f -> (1 - p) / 0.3f
            else -> 1f
        }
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
        /** The sun and moon on their way (draw thread only). */
        private var anim: Anim? = null
        private val choreo by lazy { android.view.Choreographer.getInstance() } // the draw thread's
        private val animFrame = android.view.Choreographer.FrameCallback { stepAnim() }
        /** Pages are sliding until then (uptime ms): the sun and moon wait. */
        @Volatile private var quietUntil = 0L
        private var drawnFor: String? = null
        /** The scheme and look last drawn: a scheme change alone waits until home isn't showing. */
        private var drawnDark: Boolean? = null
        private var drawnLook: String? = null
        /** The time the sun and moon in the picture are placed for. */
        private var drawnAt = 0L
        @Volatile private var visible = false
        /** Gone: a refresh still queued has no worker to draw it. */
        private var closed = false
        private var busyFor: String? = null
        @Volatile private var x = 0.5f
        @Volatile private var xStep = 0f
        @Volatile private var colours: WallpaperColors? = null
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val spritePaint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val tick = Runnable { refresh(); schedule() }
        private val onLayout: () -> Unit = { main.post { refresh() } }
        /** Where he last saw the sun and moon: the time they were placed for, and the look, kept across restarts. */
        private val seen get() = getSharedPreferences("scene-wallpaper", MODE_PRIVATE)

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(true)
            l.layout.onChange(onLayout)
            if (!isPreview) lost(this@SceneWallpaper).edit().putBoolean("ours", true).apply()
        }

        override fun onDestroy() {
            closed = true
            // closed in good order: he chose another. When the phone kills us this never runs, and home offers to put it back
            if (!isPreview && engines.none { it !== this && !it.isPreview }) lost(this@SceneWallpaper).edit().putBoolean("ours", false).apply()
            l.layout.removeOnChange(onLayout)
            main.removeCallbacks(tick)
            worker.shutdownNow()
            drawer.removeCallbacks(drawFrame)
            drawer.post { anim?.let { drop(it) }; anim = null; bmp?.recycle(); bmp = null }
            drawThread.quitSafely()
            engines -= this
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            w = width; h = height
            // a new process has nothing drawn yet: his last picture shows meanwhile, not black
            current(l)?.let { look ->
                val key = savedKey(look)
                drawer.post { if (bmp == null && anim == null) bmp = SavedPicture.read(saved, key) }
            }
            frame()
            refresh()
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
            if (!visible) {
                // he has seen the sun and moon here: they wait here for him
                drawnLook?.let { seen.edit().putLong("at", drawnAt).putString("look", it).apply() }
                drawer.post { anim?.let { endAnim(it) } }
            }
            // hidden: catch up on a scheme change held back while it showed; shown: on the sun and moon
            refresh(showing = visible)
            if (visible) schedule()
        }

        private fun schedule(): Boolean = main.postDelayed(tick, 5 * 60_000L)

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xOffsetStep: Float, yOffsetStep: Float, xPixels: Int, yPixels: Int) {
            x = xOffset; xStep = xOffsetStep
            quietUntil = android.os.SystemClock.uptimeMillis() + 400
            frame()
        }

        private val saved get() = java.io.File(filesDir, "wallpaper.pic")
        private fun savedKey(look: Look) = look.toJson() + Finish.of(l) + "|$w|$h"

        /** Keeps the picture for the next process to start with (any thread). */
        private fun save(b: Bitmap, key: String) {
            if (isPreview) return
            try { worker.execute { SavedPicture.write(saved, key, b) } } catch (_: java.util.concurrent.RejectedExecutionException) {} // closed
        }

        override fun onComputeColors(): WallpaperColors? = colours

        /**
         * Draws the picture again in the background if what it shows has changed. While hidden,
         * the sun and moon stay where he last saw them; when home shows again (`showing`) and they
         * have moved a visible way, they travel to where they are now.
         */
        fun refresh(showing: Boolean = false) {
            if (w == 0 || closed) return
            val look = current(l) ?: return
            if (look.scene !in SceneLibrary.NAMES) return
            // read off the main thread, which has the first frame to show
            val file = SceneLibrary.ready(look.scene) ?: return worker.execute {
                SceneLibrary.get(this@SceneWallpaper, look.scene)
                main.post { refresh(showing) }
            }
            val zone = TimeZone.getDefault()
            val now = System.currentTimeMillis()
            val sky = look.sky(now, zone)
            val dark = look.dark(phoneDark(this@SceneWallpaper), sky)
            val fin = Finish.of(l)
            // dim and blur are the launcher's, not the look's, but a change to them is a new picture too
            val json = look.toJson() + fin
            // when the sun and moon in the picture were placed for: the drawn picture's, else where he last saw them
            val was = when {
                look.hour != null -> null
                drawnLook == json -> drawnAt
                seen.getString("look", null) == json -> seen.getLong("at", 0L).takeIf { it > 0 }
                else -> null
            }
            val bodiesAt = if (visible || was == null) now else was
            val bodies = if (bodiesAt == now) sky else Sky(bodiesAt, zone)
            // the sun and moon are placed to the nearest 1/200 of their path, the phase to 1/100
            val key = listOf(json, dark, w, h, bodies.sun?.let { (it * 200).roundToInt() }, bodies.moon?.let { (it * 200).roundToInt() },
                (sky.moonPhase * 100).roundToInt(), sky.day).joinToString("|")
            if (key == drawnFor || key == busyFor) return
            // light to dark (sunset, or the phone's theme) is a hard cut: not while home shows
            if (visible && !showing && drawnDark != null && dark != drawnDark && json == drawnLook) return
            val from = was?.let { Sky(it, zone) }
            val travel = visible && from != null && fin.blur == 0.0 && file.bodies.isNotEmpty() &&
                (travelled(from.sun, sky.sun) >= 0.02 || travelled(from.moon, sky.moon) >= 0.02)
            busyFor = key
            worker.execute {
                if (travel) {
                    val a = renderTravel(file, look, w, h, dark, sky, from!!, fin)
                    main.post { if (installed(key, dark, json, now)) drawer.post { startAnim(a) } else drop(a) }
                } else {
                    val pic = render(file, look, w, h, dark, sky, bodies = bodies, fin = fin)
                    val c = homeColours(pic, dark, look, fin)
                    main.post {
                        if (!installed(key, dark, json, bodiesAt)) { pic.recycle(); return@post }
                        drawer.post {
                            anim?.let { choreo.removeFrameCallback(animFrame); drop(it) }; anim = null
                            val old = bmp
                            bmp = pic
                            old?.recycle()
                            drawNow()
                            save(pic, savedKey(look))
                        }
                        report(c)
                    }
                }
            }
        }

        /** The new picture is the latest asked for: notes what it shows. */
        private fun installed(key: String, dark: Boolean, json: String, at: Long): Boolean {
            if (busyFor != key) return false
            busyFor = null
            drawnFor = key
            drawnDark = dark
            drawnLook = json
            drawnAt = at
            return true
        }

        private fun report(c: WallpaperColors?) {
            colours = c
            if (Build.VERSION.SDK_INT >= 27) notifyColorsChanged()
        }

        /** How far along its arc a body travels from `a` to `b` (a body not up rises at 0 or sets at 1). */
        private fun travelled(a: Double?, b: Double?): Double {
            if (a == null && b == null) return 0.0
            val f = a ?: 0.0
            val t = b ?: 1.0
            return if (t >= f) t - f else 1 - f + t
        }

        /** The picture now, in parts, with each body set to travel from where it was at `from`. */
        private fun renderTravel(file: Drawing, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky, from: Sky, fin: Finish): Anim {
            val (bw, bh) = size(look, w, h)
            val p = Painter.paintParts(file, look, bw, bh, dark, sky, fin)
            val movers = p.sprites.mapNotNull { s ->
                val a = s.body.on(from)
                val b = s.body.on(sky)
                if (a == null && b == null) return@mapNotNull null
                Mover(s, a ?: 0.0, travelled(a, b), a == null, b == null)
            }
            val longest = movers.maxOfOrNull { it.length } ?: 0.0
            return Anim(file, p.back, p.front, movers, (900 + 2100 * min(1.0, longest / 0.5)).toLong(), dark, look, fin)
        }

        private fun drop(a: Anim) {
            a.back.recycle(); a.front.recycle(); a.sprites.forEach { it.s.bmp.recycle() }
        }

        /** Swaps the old picture for the travelling one and starts it (draw thread). */
        private fun startAnim(a: Anim) {
            this.anim?.let { drop(it) }
            anim = a
            bmp?.recycle(); bmp = null
            a.last = android.os.SystemClock.uptimeMillis()
            drawNow()
            choreo.removeFrameCallback(animFrame)
            choreo.postFrameCallback(animFrame)
        }

        /** One frame of the journey; time stands still while pages slide (draw thread). */
        private fun stepAnim() {
            val a = anim ?: return
            val now = android.os.SystemClock.uptimeMillis()
            val still = now < quietUntil
            if (!still) a.t += (now - a.last).coerceAtMost(50)
            a.last = now
            if (a.t >= a.dur || !visible) { endAnim(a); return }
            if (!still) drawNow()
            choreo.postFrameCallback(animFrame)
        }

        /** Arrived: the bodies and the front go into the back, which is the picture from now on (draw thread). */
        private fun endAnim(a: Anim) {
            choreo.removeFrameCallback(animFrame)
            val c = Canvas(a.back)
            for (m in a.sprites) if (!m.sets) drawSprite(c, a, m, m.at(1f), 1f)
            c.drawBitmap(a.front, 0f, 0f, null)
            a.front.recycle(); a.sprites.forEach { it.s.bmp.recycle() }
            anim = null
            bmp = a.back
            drawNow()
            save(a.back, savedKey(a.look))
            val colours = homeColours(a.back, a.dark, a.look, a.fin)
            main.post { report(colours) }
        }

        /** A body's sprite at `at` on its way, on a canvas in the picture's pixels; in the water too, where there is some. */
        private fun drawSprite(c: Canvas, a: Anim, m: Mover, at: Double, alpha: Float) {
            val u = a.back.height / 100f
            val (px, py) = m.s.body.at(at)
            val half = m.s.bmp.width / 2f
            val x = a.back.width / 2f + px * u - half
            val y = py * u - half
            spritePaint.alpha = (alpha * 255).roundToInt()
            val water = a.file.water ?: return c.drawBitmap(m.s.bmp, x, y, spritePaint)
            val wide = a.back.width.toFloat()
            val top = water.top * u
            c.save()
            c.clipRect(0f, 0f, wide, top)
            c.drawBitmap(m.s.bmp, x, y, spritePaint)
            c.restore()
            water.strips.forEachIndexed { i, (sy, from, shift) ->
                val y0 = kotlin.math.floor(sy * u)
                val y1 = water.strips.getOrNull(i + 1)?.let { kotlin.math.floor(it[0] * u) } ?: a.back.height.toFloat()
                val shows = min(top, from * u)
                if (shows < y || shows - (y1 - y0) > y + 2 * half) return@forEachIndexed
                c.save()
                c.clipRect(0f, y0, wide, y1)
                // upside down: the height it shows at the strip's top
                c.translate(-(shift * u).roundToInt().toFloat(), y0 + shows)
                c.scale(1f, -1f)
                c.drawBitmap(m.s.bmp, x, y, spritePaint)
                c.restore()
            }
        }

        /** Asks for a frame at the current offset; only the latest asked for is drawn. */
        private fun frame() {
            drawer.removeCallbacks(drawFrame)
            drawer.post(drawFrame)
        }

        /** Where the screen's window sits on the picture, and draws it there (draw thread only). */
        private fun drawNow() {
            val a = anim
            val b = a?.back ?: bmp ?: return
            if (b.isRecycled || w == 0) return
            val holder = surfaceHolder
            val c: Canvas = try { holder.lockHardwareCanvas() } catch (_: Exception) { null } ?: return
            try {
                val r = window(b, l.layout.pref("wallpaperScroll", true))
                val dst = RectF(0f, 0f, w.toFloat(), h.toFloat())
                c.drawBitmap(b, r, dst, paint)
                if (a != null) {
                    val p = a.progress()
                    c.save()
                    c.scale(w.toFloat() / r.width(), h.toFloat() / r.height())
                    c.translate(-r.left.toFloat(), -r.top.toFloat())
                    for (m in a.sprites) drawSprite(c, a, m, m.at(p), m.alpha(p))
                    c.restore()
                    c.drawBitmap(a.front, r, dst, paint)
                }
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
            // until home has said where its pages are, it is on its home page
            val at = if (moves && n > 1 && xStep > 0f) x * (n - 1) else home
            return Placement.window(b.width, b.height, w, h, look, at - home, n).rect()
        }

        /**
         * Home's colours, as Android's picker would find them; from Android 12 with our own hint,
         * since we know the scheme: dark text on the light scheme (home-quick.md's ink rule), a
         * dark theme on the dark one.
         */
        private fun homeColours(b: Bitmap, dark: Boolean, look: Look, fin: Finish): WallpaperColors? {
            if (Build.VERSION.SDK_INT < 27) return null
            val r = Placement.window(b.width, b.height, w, h, look, 0f)
            val crop = Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height())
            val small = Bitmap.createScaledBitmap(crop, 112, (112f * r.height() / r.width()).toInt().coerceAtLeast(1), true)
            val found = WallpaperColors.fromBitmap(small)
            if (Build.VERSION.SDK_INT < 31) return found
            // turned down or dimmed by a quarter or more, the light scheme is no longer light enough for dark text
            val hints = when {
                dark -> WallpaperColors.HINT_SUPPORTS_DARK_THEME
                look.lightLevel * (1 - fin.dim) > 0.75 -> WallpaperColors.HINT_SUPPORTS_DARK_TEXT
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

        private fun lost(c: Context) = c.getSharedPreferences("scene-wallpaper", MODE_PRIVATE)

        /**
         * Whether the phone took our wallpaper away: it was ours when our process last ended, and
         * isn't now. Android does that to a live wallpaper when the app is force-stopped, as
         * battery cleaners do, or can't be started again in time.
         */
        fun wasTaken(c: Context) = lost(c).getBoolean("ours", false) && !isCurrent(c)

        /** He has answered the offer to put it back. */
        fun answered(c: Context) = lost(c).edit().putBoolean("ours", false).apply()

        fun current(l: Launcher): Look? = Look.parse(l.layout.pref("wallpaperLook", "")) { SceneLibrary.get(l, it) }

        /**
         * Each scene's look as he last left it (`wallpaperLooks`, by scene), so a scene he comes
         * back to keeps his colours and choices; the wallpaper itself is `wallpaperLook`.
         */
        fun remembered(l: Launcher, scene: String): Look? =
            Look.parse(org.json.JSONObject(l.layout.pref("wallpaperLooks", "{}")).optString(scene)) { SceneLibrary.get(l, it) } ?: current(l)?.takeIf { it.scene == scene }

        fun remember(l: Launcher, look: Look) {
            val all = org.json.JSONObject(l.layout.pref("wallpaperLooks", "{}"))
            if (all.optString(look.scene) == look.toJson()) return
            all.put(look.scene, look.toJson())
            l.layout.setPref("wallpaperLooks", all.toString())
        }

        fun phoneDark(c: Context) = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        /**
         * The picture for a w × h screen: [Painter.SCREENS] screens wide (fewer on a screen wider
         * than a page of the scene, such as a tablet's), times the zoom, drawn
         * at up to about 3.5 million pixels and scaled up when shown (scenes are soft, and the
         * grain hides the scaling).
         */
        fun render(file: Drawing, look: Look, w: Int, h: Int, dark: Boolean, sky: Sky, budget: Double = 3.5e6, bodies: Sky = sky, fin: Finish = Finish.NONE): Bitmap {
            val (bw, bh) = size(look, w, h, budget)
            return Painter.paint(file, look, bw, bh, dark, sky, bodies, fin)
        }

        /** The picture's size in pixels for a w × h screen. */
        fun size(look: Look, w: Int, h: Int, budget: Double = 3.5e6): Pair<Int, Int> {
            val pw = min(w.toDouble() * Painter.SCREENS, h * Drawing.WIDE / 100) * look.zoom
            val ph = h * look.zoom
            val s = minOf(1.0, sqrt(budget / (pw * ph)))
            return (pw * s).roundToInt() to (ph * s).roundToInt()
        }
    }
}

/** The wallpaper's last picture on disk, with what it shows (its key), for a new process to show at once. */
object SavedPicture {
    fun write(f: java.io.File, key: String, b: Bitmap) = try {
        val t = java.io.File(f.path + ".new")
        java.io.DataOutputStream(t.outputStream().buffered()).use { it.writeUTF(key); b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        t.renameTo(f)
    } catch (_: Exception) { // a full disk, or the picture replaced already
        false
    }

    /** The picture, if it is the one [key] names. */
    fun read(f: java.io.File, key: String): Bitmap? = try {
        java.io.DataInputStream(f.inputStream().buffered()).use { if (it.readUTF() == key) android.graphics.BitmapFactory.decodeStream(it) else null }
    } catch (_: Exception) {
        null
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
