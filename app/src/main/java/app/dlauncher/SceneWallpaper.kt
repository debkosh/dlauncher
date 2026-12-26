package app.dlauncher

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import java.util.TimeZone
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The scenes were a live wallpaper up to 0.0.3, and Android still starts it where it was set, or
 * where he picks it among the phone's live wallpapers. It only hands over: it sets the scene as a
 * still picture ([StillPicture]), and home does the rest ([SceneView]).
 */
class SceneWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Handover()

    inner class Handover : Engine() {
        private val l get() = application as Launcher
        private val look by lazy { current(l) ?: Look.of(SceneLibrary.get(l, SceneLibrary.NAMES.keys.first())!!) }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            if (isPreview) return
            l.layout.setPref("wallpaperLook", look.toJson())
            StillPicture.set(l, look, lock = StillPicture.lockIsHomes(l))
        }

        /** The picture, for the phone's own preview and the moment before the still one is set. */
        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            val c = holder.lockCanvas() ?: return
            try {
                val now = StillPicture.now(l, look, c.width, c.height)
                c.drawBitmap(now.home(c.width, c.height), 0f, 0f, null)
            } finally {
                holder.unlockCanvasAndPost(c)
            }
        }
    }

    companion object {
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
