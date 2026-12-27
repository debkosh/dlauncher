package app.dlauncher

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The scene behind home's pages, over the phone's wallpaper, which is a still of the same picture
 * ([StillPicture]): until this has something to draw, that shows. The picture is drawn once, three
 * screens wide, and slides as pages turn. It is drawn again only when something it shows changes:
 * his look, the light or dark scheme, the screen's size, or the sun and moon moving (checked
 * every five minutes while home shows).
 *
 * The one movement: when home shows again and the sun or moon has moved a visible way since he
 * last saw it, they travel to where they are now over a second or three, pausing while pages
 * slide. Where the lock screen shows the scene too, it has been kept near the time meanwhile
 * ([LockScreen]), and they travel from there. Nothing here with any other wallpaper.
 */
@SuppressLint("ViewConstructor")
class SceneView(private val home: HomeActivity) : View(home) {
    /** The sun and moon travelling over a picture in parts; `pic` is its back. */
    private class Anim(val file: Drawing, val pic: StillPicture.Pic, val front: Bitmap, val sprites: List<Mover>, val dur: Long) {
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

    private val l = home.l
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var w = 0
    private var h = 0
    private var pic: StillPicture.Pic? = null
    private var anim: Anim? = null
    private var drawnFor: String? = null
    private var busyFor: String? = null
    /** Home is in view. */
    private var showing = false
    private var closed = false
    /** Pages are sliding until then (uptime ms): the sun and moon wait. */
    private var quietUntil = 0L
    /** Pages from the home page, and how many there are. */
    private var page = 0f
    private var pages = 1
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val spritePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private val tick = Runnable { refresh(); schedule() }
    private val keep = Runnable { pic?.let { StillPicture.follow(l, it) } }
    private val step = Runnable { stepAnim() }

    /** Whether the wallpaper is our scene; read again whenever home shows. */
    var on = StillPicture.isCurrent(home); private set

    fun shown() {
        showing = true
        on = StillPicture.isCurrent(home)
        if (!on) clear()
        main.removeCallbacks(keep)
        main.removeCallbacks(tick)
        refresh(back = true)
        schedule()
    }

    init { StillPicture.onSet = { if (showing) { shown(); home.backdrop() } } }

    init {
        StillPicture.onRefresh = { p ->
            if (!showing && on && !closed) {
                pic = p; anim = null; drawnFor = null; busyFor = null
                home.ink(p.darkText)
                invalidate()
            }
        }
    }

    fun hidden() {
        showing = false
        main.removeCallbacks(tick)
        anim?.let { arrive(it) }
        keepSoon()
    }

    /** The app's own, which hears the phone turn dark while home is out of view too. */
    private val config = object : android.content.ComponentCallbacks {
        override fun onConfigurationChanged(c: android.content.res.Configuration) = refresh()
        @Deprecated("Android's own") override fun onLowMemory() {}
    }.also { l.registerComponentCallbacks(it) }

    fun close() {
        closed = true
        l.unregisterComponentCallbacks(config)
        StillPicture.onSet = null
        StillPicture.onRefresh = null
        main.removeCallbacks(tick)
        worker.shutdownNow()
    }

    private fun schedule() { if (on) main.postDelayed(tick, 5 * 60_000L) }

    /** The wallpaper follows the picture once home is out of view, and once a dragged slider rests. */
    private fun keepSoon() {
        main.removeCallbacks(keep)
        main.postDelayed(keep, 400)
    }

    private fun clear() {
        pic = null; anim = null; drawnFor = null; busyFor = null
        invalidate()
    }

    /** Pages slid: `from` pages from the home page, of `n`. */
    fun slide(from: Float, n: Int) {
        if (from == page && n == pages) return
        page = from; pages = n
        quietUntil = SystemClock.uptimeMillis() + 400
        invalidate()
    }

    /**
     * Draws the picture again in the background if what it shows has changed. While home is out
     * of view the sun and moon stay where he last saw them; when it shows again (`back`) and they
     * have moved a visible way, they travel to where they are now.
     */
    fun refresh(back: Boolean = false) {
        if (!on || closed) return
        val look = SceneWallpaper.current(l) ?: return
        // read off the main thread, which is home's
        val file = SceneLibrary.ready(look.scene) ?: return worker.execute {
            SceneLibrary.get(l, look.scene)
            main.post { refresh(back) }
        }
        StillPicture.screen(home).let { (a, b) ->
            if (a != w || b != h) { w = a; h = b; dst.set(0f, 0f, w.toFloat(), h.toFloat()) }
        }
        val zone = TimeZone.getDefault()
        val now = System.currentTimeMillis()
        val sky = look.sky(now, zone)
        val dark = look.dark(SceneWallpaper.phoneDark(l), sky)
        val fin = Finish.of(l)
        val json = StillPicture.key(look, fin)
        val drawn = pic
        // when the sun and moon he sees were placed for: this picture's, else the wallpaper's
        val was = if (look.hour != null) null else if (drawn?.key == json) drawn.at else StillPicture.at(l, json)
        val at = if (showing || was == null) now else was
        val bodies = if (at == now) sky else Sky(at, zone)
        // the sun and moon are placed to the nearest 1/200 of their path, the phase to 1/100
        val key = listOf(json, dark, w, h, bodies.sun?.let { (it * 200).roundToInt() }, bodies.moon?.let { (it * 200).roundToInt() },
            (sky.moonPhase * 100).roundToInt(), sky.day).joinToString("|")
        if (key == drawnFor || key == busyFor) return
        // light to dark (sunset, or the phone's theme) is a hard cut: not while home shows
        if (showing && !back && drawn != null && dark != drawn.dark && json == drawn.key) return
        val travel = showing && was != null && fin.blur == 0.0 && file.bodies.isNotEmpty() && StillPicture.moved(look, was, now)
        busyFor = key
        val (w, h) = w to h
        worker.execute {
            if (travel) {
                val a = renderTravel(file, look, json, w, h, dark, sky, Sky(was!!, zone), fin, now)
                main.post { if (installed(key)) { anim = a; show(a.pic, still = true); a.last = SystemClock.uptimeMillis(); removeCallbacks(step); postOnAnimation(step) } }
            } else {
                val p = StillPicture.Pic(SceneWallpaper.render(file, look, w, h, dark, sky, bodies = bodies, fin = fin), look, json, dark, at, fin)
                main.post { if (installed(key)) { anim = null; show(p, still = false); if (!showing) keepSoon() } }
            }
        }
    }

    /** The new picture is the latest asked for. */
    private fun installed(key: String): Boolean {
        if (busyFor != key || !on || closed) return false
        busyFor = null
        drawnFor = key
        return true
    }

    /** `still`: it starts as the picture before it, so there is nothing to fade. */
    private fun show(p: StillPicture.Pic, still: Boolean) {
        val first = pic == null
        pic = p
        home.ink(p.darkText)
        invalidate()
        if (first && !still) { alpha = 0f; animate().alpha(1f).setDuration(200).start() }
    }

    /** The picture now, in parts, with each body set to travel from where it was at `from`. */
    private fun renderTravel(file: Drawing, look: Look, key: String, w: Int, h: Int, dark: Boolean, sky: Sky, from: Sky, fin: Finish, at: Long): Anim {
        val (bw, bh) = SceneWallpaper.size(look, w, h)
        val p = Painter.paintParts(file, look, bw, bh, dark, sky, fin)
        val movers = p.sprites.mapNotNull { s ->
            val a = s.body.on(from)
            val b = s.body.on(sky)
            if (a == null && b == null) return@mapNotNull null
            Mover(s, a ?: 0.0, StillPicture.travelled(a, b), a == null, b == null)
        }
        val longest = movers.maxOfOrNull { it.length } ?: 0.0
        return Anim(file, StillPicture.Pic(p.back, look, key, dark, at, fin), p.front, movers, (900 + 2100 * min(1.0, longest / 0.5)).toLong())
    }

    /** One frame of the journey; time stands still while pages slide. */
    private fun stepAnim() {
        val a = anim ?: return
        val now = SystemClock.uptimeMillis()
        if (now >= quietUntil) { a.t += (now - a.last).coerceAtMost(50); invalidate() }
        a.last = now
        if (a.t >= a.dur) arrive(a) else postOnAnimation(step)
    }

    /** Arrived: the bodies and the front go into the back, which is the picture from now on. */
    private fun arrive(a: Anim) {
        removeCallbacks(step)
        val c = Canvas(a.pic.bmp)
        for (m in a.sprites) if (!m.sets) drawSprite(c, a, m, m.at(1f), 1f)
        c.drawBitmap(a.front, 0f, 0f, null)
        anim = null
        invalidate()
    }

    /** A body's sprite at `at` on its way, on a canvas in the picture's pixels; in the water too, where there is some. */
    private fun drawSprite(c: Canvas, a: Anim, m: Mover, at: Double, alpha: Float) {
        val u = a.pic.bmp.height / 100f
        val (px, py) = m.s.body.at(at)
        val half = m.s.bmp.width / 2f
        val x = a.pic.bmp.width / 2f + px * u - half
        val y = py * u - half
        spritePaint.alpha = (alpha * 255).roundToInt()
        val water = a.file.water ?: return c.drawBitmap(m.s.bmp, x, y, spritePaint)
        val wide = a.pic.bmp.width.toFloat()
        val top = water.top * u
        c.save()
        c.clipRect(0f, 0f, wide, top)
        c.drawBitmap(m.s.bmp, x, y, spritePaint)
        c.restore()
        water.strips.forEachIndexed { i, (sy, from, shift) ->
            val y0 = kotlin.math.floor(sy * u)
            val y1 = water.strips.getOrNull(i + 1)?.let { kotlin.math.floor(it[0] * u) } ?: a.pic.bmp.height.toFloat()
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

    override fun onDraw(c: Canvas) {
        val p = pic ?: return
        val b = p.bmp
        val r = Placement.window(b.width, b.height, w, h, p.look, page, pages).rect()
        c.drawBitmap(b, r, dst, paint)
        val a = anim ?: return
        val t = a.progress()
        c.save()
        c.clipRect(dst)
        c.scale(w.toFloat() / r.width(), h.toFloat() / r.height())
        c.translate(-r.left.toFloat(), -r.top.toFloat())
        for (m in a.sprites) drawSprite(c, a, m, m.at(t), m.alpha(t))
        c.restore()
        c.drawBitmap(a.front, r, dst, paint)
    }
}
