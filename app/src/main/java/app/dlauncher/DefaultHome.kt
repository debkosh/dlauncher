package app.dlauncher

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/** Whether dlauncher is the home app, and the system's one-tap request to become it. */
object DefaultHome {
    const val REQUEST = 1

    fun held(c: Context): Boolean =
        c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.packageName == c.packageName

    fun request(a: Activity) {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = a.getSystemService(RoleManager::class.java)
            if (rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                @Suppress("DEPRECATION")
                a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST)
                return
            }
        }
        a.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
    }
}
