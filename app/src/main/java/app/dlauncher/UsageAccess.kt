package app.dlauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Asks for Usage Access. Android 13+ locks it for an app installed from a browser download or
 * a file ("restricted settings") until the person allows restricted settings in its app info,
 * and the switch only says "Controlled by restricted setting". So such an install first gets
 * the two steps and its app info page; any other install goes straight to the switch.
 */
object UsageAccess {
    fun open(a: Activity) {
        if (restricted(a)) {
            AlertDialog.Builder(a)
                .setTitle("Allow usage access")
                .setMessage("Android blocks this for apps installed from a download, once.\n\n" +
                    "1. In dlauncher's app info, tap ⋮ at the top right, then Allow restricted settings.\n" +
                    "2. Come back and turn on usage access.")
                .setPositiveButton("Open app info") { _, _ ->
                    a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
                }
                .setNeutralButton("Usage access") { _, _ -> switch(a) }
                .setNegativeButton("Later", null)
                .show()
        } else switch(a)
    }

    private fun switch(a: Activity) {
        val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setData(Uri.parse("package:${a.packageName}"))
        a.startActivity(if (direct.resolveActivity(a.packageManager) != null) direct else Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    private fun restricted(a: Activity): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        return try {
            val src = a.packageManager.getInstallSourceInfo(a.packageName).packageSource
            src == PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE || src == PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE ||
                src == PackageInstaller.PACKAGE_SOURCE_UNSPECIFIED
        } catch (_: Exception) {
            true
        }
    }
}
