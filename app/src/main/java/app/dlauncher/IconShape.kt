package app.dlauncher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable

/**
 * Icon shape (settings.md, Icons): every icon on home shares one outline. An adaptive icon's
 * layers are drawn through the shape; a legacy icon is shrunk to 80 % on a white plate of the
 * same shape. Auto is the phone's own mask.
 */
object IconShape {
    const val AUTO = "auto"
    val ALL = listOf(AUTO, "circle", "squircle", "rounded", "square")

    fun current(): String = Launcher.instance.layout.pref("iconShape", AUTO).takeIf { it in ALL } ?: AUTO

    /** The outline at [size] px, from 0,0. */
    fun path(shape: String, size: Float): Path = when (shape) {
        "circle" -> Path().apply { addCircle(size / 2, size / 2, size / 2, Path.Direction.CW) }
        "squircle" -> superellipse(size)
        "rounded" -> Path().apply { addRoundRect(0f, 0f, size, size, size * 0.22f, size * 0.22f, Path.Direction.CW) }
        "square" -> Path().apply { addRoundRect(0f, 0f, size, size, size * 0.06f, size * 0.06f, Path.Direction.CW) }
        else -> {
            // The system mask is given in a 100 × 100 box.
            val m = AdaptiveIconDrawable(ColorDrawable(0), ColorDrawable(0)).iconMask
            Path(m).apply { transform(Matrix().apply { setScale(size / 100f, size / 100f) }) }
        }
    }

    /** |x|⁴ + |y|⁴ = 1, the squircle. */
    private fun superellipse(size: Float): Path {
        val r = size / 2
        val p = Path()
        val n = 64
        for (i in 0..n) {
            val t = 2 * Math.PI * i / n
            val c = Math.cos(t); val s = Math.sin(t)
            val x = r + r * Math.signum(c) * Math.sqrt(Math.abs(c))
            val y = r + r * Math.signum(s) * Math.sqrt(Math.abs(s))
            if (i == 0) p.moveTo(x.toFloat(), y.toFloat()) else p.lineTo(x.toFloat(), y.toFloat())
        }
        p.close()
        return p
    }

    fun render(d: Drawable, size: Int, shape: String): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val outline = path(shape, size.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (d is AdaptiveIconDrawable) {
            if (shape == AUTO) { d.setBounds(0, 0, size, size); d.draw(c); return out }
            // The layers as the system lays them out (bigger than the icon), cut by the outline.
            val layers = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val lc = Canvas(layers)
            d.setBounds(0, 0, size, size)
            d.background?.draw(lc); d.foreground?.draw(lc)
            paint.shader = BitmapShader(layers, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            c.drawPath(outline, paint)
            layers.recycle()
        } else {
            paint.color = Color.WHITE
            c.drawPath(outline, paint)
            val inset = (size * 0.1f).toInt()
            d.setBounds(inset, inset, size - inset, size - inset)
            d.draw(c)
        }
        return out
    }
}
