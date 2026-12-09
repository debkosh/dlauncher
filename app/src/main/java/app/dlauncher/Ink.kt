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
        if (Build.VERSION.SDK_INT < 27) return false
        val c = try { WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) } catch (_: Exception) { null } ?: return false
        return darkFor(c)
    }

    fun darkFor(c: WallpaperColors): Boolean =
        if (Build.VERSION.SDK_INT >= 31) c.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        // Before 12 the hint is not public: a pale main colour stands for it.
        else Color.luminance(c.primaryColor.toArgb()) > 0.6f
}
