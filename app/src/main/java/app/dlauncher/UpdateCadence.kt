package app.dlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.sudiptadeb.amarit.Updater

/**
 * How often updates are looked for (settings.md, About): Dev every 5 minutes and Stable every
 * 30 while the screen is on, and on Dev also whenever home comes to the front a minute or more
 * after the last look. The system's scheduled job cannot run under 15 minutes, so this is a
 * timer of our own, set for exactly when the next look is due and dropped while the screen is off.
 */
class UpdateCadence(private val context: Context, private val updater: Updater) {
    private val main = Handler(Looper.getMainLooper())
    private var last = SystemClock.elapsedRealtime()
    private val tick = Runnable { look(); arm() }

    fun start() {
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == Intent.ACTION_SCREEN_ON) arm() else main.removeCallbacks(tick)
            }
        }, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        arm()
    }

    /** Home came to the front. */
    fun homeShown() {
        if (dueOnHome(updater.channel, SystemClock.elapsedRealtime() - last)) { look(); arm() }
    }

    private fun arm() {
        main.removeCallbacks(tick)
        if (!updater.autoUpdate) return
        main.postDelayed(tick, (every(updater.channel) - (SystemClock.elapsedRealtime() - last)).coerceAtLeast(0))
    }

    private fun look() {
        last = SystemClock.elapsedRealtime()
        if (updater.autoUpdate) updater.notifyIfAvailable()
    }

    companion object {
        private const val MINUTE = 60_000L
        fun every(channel: String): Long = if (channel == "stable") 30 * MINUTE else 5 * MINUTE
        fun dueOnHome(channel: String, sinceLast: Long): Boolean = channel != "stable" && sinceLast >= MINUTE
    }
}
