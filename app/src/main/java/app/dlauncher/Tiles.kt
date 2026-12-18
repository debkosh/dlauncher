package app.dlauncher

import android.app.PendingIntent
import android.content.Intent
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Auto brightness, a tile for the quick settings panel (docs/ux/tiles.md): some phones, such as
 * ASUS's ROG, have none of their own. Changing it needs "Modify system settings"; until that is
 * allowed, a tap opens Android's page for it.
 */
class AutoBrightnessTile : TileService() {
    private val mode = Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE)
    // Changed from Android's own settings while the panel is open: the tile follows.
    private val watch = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = show()
    }

    override fun onStartListening() {
        contentResolver.registerContentObserver(mode, false, watch)
        show()
    }

    override fun onStopListening() = contentResolver.unregisterContentObserver(watch)

    override fun onClick() {
        if (!Settings.System.canWrite(this)) return allow()
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
            if (isAuto()) Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL else Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
        show()
    }

    private fun isAuto() = try {
        Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    } catch (_: Settings.SettingNotFoundException) { false }

    private fun show() {
        val t = qsTile ?: return
        val allowed = Settings.System.canWrite(this)
        t.icon = Icon.createWithResource(this, R.drawable.ic_brightness_auto)
        t.label = "Auto brightness"
        t.state = if (allowed && isAuto()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = if (allowed) (if (isAuto()) "On" else "Off") else "Tap to allow"
        t.updateTile()
    }

    /** Android's "Modify system settings" page for dlauncher, with the panel closed. */
    private fun allow() {
        val i = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val open = {
            if (Build.VERSION.SDK_INT >= 34)
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
            else @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") startActivityAndCollapse(i)
        }
        if (isLocked) unlockAndRun(open) else open()
    }
}
