package app.dlauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * Wallpaper settings' "Made for you" (wallpapers.md): every scene as a tile showing home as it
 * would look now, in his colours, light or dark with the phone. A tap opens Customise.
 */
object MadeForYou {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    /** Thumbnails by what they show, so coming back to the page is instant. */
    private val cache = HashMap<String, Bitmap>()

    /** The whole picture of `look` as it is now, small, for the Now card; `done` on the main thread. */
    fun picture(a: Activity, look: Look, done: (Bitmap) -> Unit) {
        val dm = a.resources.displayMetrics
        val file = SceneLibrary.get(a, look.scene) ?: return
        worker.execute {
            val sky = look.sky(System.currentTimeMillis(), TimeZone.getDefault())
            val bmp = SceneWallpaper.render(file, look, dm.widthPixels, dm.heightPixels, look.dark(SceneWallpaper.phoneDark(a), sky), sky, budget = 4e5)
            main.post { done(bmp) }
        }
    }

    fun view(a: Activity, k: Kit): LinearLayout {
        val l = a.application as Launcher
        val p = k.p
        val saved = SceneWallpaper.current(l)
        val ours = SceneWallpaper.isCurrent(a)
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        col.addView(k.header("Made for you"))
        val files = SceneLibrary.all(a)
        val perRow = 3
        val dm = a.resources.displayMetrics
        val gap = k.px(12)
        val tw = (dm.widthPixels - 2 * k.px(16) - (perRow - 1) * gap) / perRow
        val th = tw * dm.heightPixels / dm.widthPixels
        var row: LinearLayout? = null
        files.forEachIndexed { i, f ->
            if (i % perRow == 0) row = LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(k.px(16), 0, k.px(16), k.px(12))
                col.addView(this)
            }
            val chosen = ours && saved?.scene == f.id
            val look = saved?.takeIf { it.scene == f.id } ?: Look(f.id, saved?.seed ?: "dlauncher", picks = f.picks.ifEmpty { saved?.picks.orEmpty() },
                values = f.options.associate { it.id to it.value })
            val img = ImageView(a).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = 14 * k.d; setColor(p.card) }
                if (chosen) foreground = GradientDrawable().apply { cornerRadius = 14 * k.d; setStroke(k.px(3), p.primary) }
            }
            val tile = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                addView(img, LinearLayout.LayoutParams(tw, th))
                addView(k.text(f.name, 13f, if (chosen) p.primary else p.onSurface, bold = chosen).apply { setPadding(0, k.px(6), 0, 0) })
                foreground = k.ripple(14f)
                setOnClickListener { a.startActivity(Intent(a, CustomiseActivity::class.java).putExtra(CustomiseActivity.SCENE, f.id)) }
            }
            row!!.addView(tile, LinearLayout.LayoutParams(tw, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (i % perRow != perRow - 1) marginEnd = gap })
            val sky = look.sky(System.currentTimeMillis(), TimeZone.getDefault())
            val dark = look.dark(SceneWallpaper.phoneDark(a), sky)
            val key = listOf(look.toJson(), dark, tw, sky.sun?.let { (it * 50).toInt() }, sky.moon?.let { (it * 50).toInt() }).joinToString("|")
            cache[key]?.let { img.setImageBitmap(it); return@forEachIndexed }
            worker.execute {
                val pic = SceneWallpaper.render(f, look, tw, th, dark, sky, budget = 3.0 * tw * th)
                val w = Placement.window(pic.width, pic.height, tw, th, look, 0f)
                val bmp = Bitmap.createBitmap(pic, w.left, w.top, w.width(), w.height())
                main.post { cache[key] = bmp; img.setImageBitmap(bmp) }
            }
        }
        return col
    }
}
