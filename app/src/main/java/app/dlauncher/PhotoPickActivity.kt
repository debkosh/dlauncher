package app.dlauncher

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * Picks photos for a Photos widget with Android's photo picker (no storage permission), keeps
 * each pick across restarts, adds them to the photos it has, and closes. Invisible.
 */
class PhotoPickActivity : Activity() {
    private lateinit var id: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getStringExtra(EXTRA_ID) ?: return finish()
        if (savedInstanceState != null) return
        val pick = if (photoPicker()) Intent(MediaStore.ACTION_PICK_IMAGES).apply {
            type = "image/*"; putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MediaStore.getPickImagesMaxLimit())
        } else Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try { startActivityForResult(pick, REQUEST) } catch (_: Exception) { finish() }
    }

    /** The system photo picker: Android 13, or 11 and 12 with the picker module. */
    private fun photoPicker() = Build.VERSION.SDK_INT >= 33 || (Build.VERSION.SDK_INT >= 30 && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2)

    @Deprecated("A plain Activity has no result API besides this")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST && resultCode == RESULT_OK && data != null) {
            val picked = buildList {
                data.clipData?.let { c -> for (i in 0 until c.itemCount) add(c.getItemAt(i).uri) }
                if (isEmpty()) data.data?.let { add(it) }
            }
            picked.forEach { keep(it) }
            val l = Launcher.instance.layout
            l.widget(id)?.let { w ->
                val old = w.state.optJSONArray("uris")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
                val all = (old + picked.map { it.toString() }).distinct()
                l.putWidget(w.copy(state = JSONObject(w.state.toString()).put("uris", JSONArray(all)).put("deal", JSONArray()).put("pos", 0)))
            }
        }
        finish()
    }

    private fun keep(u: Uri) {
        try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
    }

    companion object {
        const val EXTRA_ID = "widget"
        private const val REQUEST = 7
    }
}
