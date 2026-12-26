package app.dlauncher

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import android.os.Build

/**
 * Home ink (home-quick.md): one choice for the whole home screen, dark on a wallpaper that asks
 * for dark text, light otherwise. Read once and again on onColorsChanged, never per frame.
 */
object Ink {
    const val DARK_LABEL = 0xFF1F1F1F.toInt()

    fun darkFor(context: Context): Boolean {
        if (StillPicture.isCurrent(context)) return StillPicture.darkText(context)
        if (Build.VERSION.SDK_INT < 27) return false
        val c = try { WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) } catch (_: Exception) { null } ?: return false
        return darkFor(c)
    }

    /** A shadow under light ink, a glow under dark: radius, dy and colour. */
    class Shade(val radius: Float, val dy: Float, val color: Int)

    /**
     * Label shadows (settings, Home screen): "off", "soft" (the default) or "strong", for every
     * text that sits on the wallpaper. Null when off.
     */
    fun shade(dark: Boolean, d: Float, level: String = Launcher.instance.layout.pref(SHADOW, "soft")): Shade? = when (level) {
        "off" -> null
        "strong" -> if (dark) Shade(3 * d, 0f, 0xA6FFFFFF.toInt()) else Shade(4 * d, d, 0xE6000000.toInt())
        else -> if (dark) Shade(2 * d, 0f, 0x59FFFFFF) else Shade(3 * d, d, 0x99000000.toInt())
    }

    const val SHADOW = "labelShadow"

    fun android.graphics.Paint.shaded(dark: Boolean, d: Float) {
        val s = shade(dark, d)
        if (s == null) clearShadowLayer() else setShadowLayer(s.radius, 0f, s.dy, s.color)
    }

    fun android.widget.TextView.shaded(dark: Boolean, d: Float) {
        val s = shade(dark, d)
        setShadowLayer(s?.radius ?: 0f, 0f, s?.dy ?: 0f, s?.color ?: 0)
    }

    fun darkFor(c: WallpaperColors): Boolean =
        if (Build.VERSION.SDK_INT >= 31) c.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        // Before 12 the hint is not public: a pale main colour stands for it.
        else Color.luminance(c.primaryColor.toArgb()) > 0.6f
}
