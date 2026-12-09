package app.dlauncher

import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * The shared thresholds and the axis lock (docs/ux/home-quick.md, "Gestures"): touch slop from
 * the system, the axis decided once when movement first passes slop and never changed within
 * the gesture, and velocity in dp per second.
 */
class Swipe(context: Context) {
    val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = context.resources.displayMetrics.density
    var downX = 0f; private set
    var downY = 0f; private set
    var dx = 0f; private set
    var dy = 0f; private set
    /** 0 until locked, then HORIZONTAL or VERTICAL. */
    var axis = 0; private set
    private var vt: VelocityTracker? = null

    fun down(e: MotionEvent) {
        downX = e.rawX; downY = e.rawY; dx = 0f; dy = 0f; axis = 0
        vt?.recycle(); vt = VelocityTracker.obtain().also { track(it, e) }
    }

    /** Feeds a move; returns true on the move that locks the axis. */
    fun move(e: MotionEvent): Boolean {
        vt?.let { track(it, e) }
        dx = e.rawX - downX; dy = e.rawY - downY
        if (axis == 0 && (abs(dx) > slop || abs(dy) > slop)) {
            axis = if (abs(dx) > abs(dy)) HORIZONTAL else VERTICAL
            return true
        }
        return false
    }

    /** Release velocity along y, in dp per second (positive is down). */
    fun velocityY(e: MotionEvent): Float {
        val t = vt ?: return 0f
        track(t, e); t.computeCurrentVelocity(1000)
        return t.yVelocity / density
    }

    fun velocityX(e: MotionEvent): Float {
        val t = vt ?: return 0f
        track(t, e); t.computeCurrentVelocity(1000)
        return t.xVelocity / density
    }

    /** Velocity is measured on the screen, not in the view: a view that moves with the finger
     *  (the drawer being pulled down) would otherwise read a flick down as one up. */
    private fun track(t: VelocityTracker, e: MotionEvent) {
        val c = MotionEvent.obtain(e); c.setLocation(e.rawX, e.rawY); t.addMovement(c); c.recycle()
    }

    fun end() { vt?.recycle(); vt = null; axis = 0 }

    companion object {
        const val HORIZONTAL = 1
        const val VERTICAL = 2
        /** Drawer open and close (principles.md §3): one flick speed both ways. */
        const val DRAWER_FLING_DP = 500f
        const val DRAWER_COMMIT = 0.25f
        /** Closing the drawer: a pull of 72 dp, or a flick of 500 dp/s. */
        const val CLOSE_DP = 72f
        const val CLOSE_FLING_DP = 500f
        /** Dock row and other short panels (docs/ux/home-quick.md). */
        const val PANEL_FLING_DP = 500f
        const val SETTLE_MS = 200L
    }
}
