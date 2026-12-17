package app.dlauncher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings

/** The everyday jobs every phone has an app for, though each maker ships its own. */
object Roles {
    private fun main(category: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category)

    /** The first run's dock, in order. */
    val DOCK = listOf("dialer", "messages", "browser", "camera", "settings")

    private val intents: Map<String, Intent> = linkedMapOf(
        "dialer" to Intent(Intent.ACTION_DIAL),
        "messages" to Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
        "browser" to Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
        "camera" to Intent(MediaStore.ACTION_IMAGE_CAPTURE),
        "settings" to Intent(Settings.ACTION_SETTINGS),
        "clock" to Intent(AlarmClock.ACTION_SHOW_ALARMS),
        "calculator" to main(Intent.CATEGORY_APP_CALCULATOR),
        "calendar" to main(Intent.CATEGORY_APP_CALENDAR),
        "contacts" to main(Intent.CATEGORY_APP_CONTACTS),
        "gallery" to main(Intent.CATEGORY_APP_GALLERY),
        "files" to main("android.intent.category.APP_FILES"),
    )

    /** The package that does [role] on this phone: the person's default, or the only one; null when there is none. */
    fun default(c: Context, role: String): String? =
        c.packageManager.resolveActivity(intents.getValue(role), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf { it != "android" }

    /** Every package that can do each role, the default first. */
    fun all(c: Context): Map<String, List<String>> = intents.keys.associateWith { role ->
        val able = c.packageManager.queryIntentActivities(intents.getValue(role), PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }
        (listOfNotNull(default(c, role)) + able).distinct()
    }
}
