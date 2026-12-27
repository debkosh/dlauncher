package app.dlauncher

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.util.TimeZone

/**
 * Keeps the time of day in the lock screen's picture right to about an hour, when it is our scene
 * (docs/ux/wallpapers.md). The picture changes only while the screen is off, so never before his
 * eyes: as the screen goes off, then within every hour and just after sunrise and sunset. The alarm may
 * be late in Doze, or not come where the phone holds us back; the next screen off catches up.
 */
class LockScreen : BroadcastReceiver() {
    /** The alarm. With the screen on it only sets the next one, for a process that ends before the screen goes off. */
    override fun onReceive(c: Context, i: Intent) {
        val l = c.applicationContext as Launcher
        if (awake(l)) return arm(l)
        // Android keeps the phone awake until finish()
        val r = goAsync()
        StillPicture.refresh(l) { arm(l); r.finish() }
    }

    companion object {
        private const val MINUTE = 60_000L
        /** Android may bring an alarm up to three quarters of its wait late, which makes this an hour at most. */
        const val WAIT = 35 * MINUTE
        private const val DAY = 24 * 60 * MINUTE

        fun awake(c: Context) = (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive

        /** Listens for the screen going off, which only a running process hears; the alarm is for the rest. */
        fun start(l: Launcher) {
            val main = Handler(Looper.getMainLooper())
            val lock = (l.getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dlauncher:lock-screen").apply { setReferenceCounted(false) }
            // once home has gone from view and its own picture is set
            val refresh = Runnable { StillPicture.refresh(l) { arm(l); lock.release() } }
            l.registerReceiver(object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    if (!StillPicture.onLock(l)) return
                    lock.acquire(20_000)
                    main.removeCallbacks(refresh)
                    main.postDelayed(refresh, 1500)
                }
            }, IntentFilter(Intent.ACTION_SCREEN_OFF))
            l.executor.execute { arm(l) }
        }

        /** Sets the next alarm, or none when the lock screen isn't ours or nothing in it changes. */
        fun arm(l: Launcher) {
            val alarms = l.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val alarm = PendingIntent.getBroadcast(l, 0, Intent(l, LockScreen::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val look = if (StillPicture.onLock(l)) SceneWallpaper.current(l) else null
            val at = look?.let { next(it, SceneLibrary.get(l, it.scene)?.bodies?.isNotEmpty() == true, System.currentTimeMillis(), TimeZone.getDefault()) }
            if (at == null) alarms.cancel(alarm) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        }

        /**
         * When the picture is next due: in [WAIT], or just after the sun rises or sets if that is
         * sooner. A scene without a sun and moon waits for that alone, unless it follows the
         * phone's theme, which can turn at any time. Null when the hour and scheme are fixed.
         */
        fun next(look: Look, bodies: Boolean, now: Long, zone: TimeZone): Long? {
            val follows = look.scheme == "auto"
            if (look.hour != null) return if (follows) now + WAIT else null
            val within = if (bodies || follows) WAIT else DAY
            val day = Sky(now, zone).day
            return (now + MINUTE..now + within step MINUTE).firstOrNull { Sky(it, zone).day != day } ?: (now + within)
        }
    }
}
