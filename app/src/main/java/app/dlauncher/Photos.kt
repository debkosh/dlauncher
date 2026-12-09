package app.dlauncher

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Photos (docs/ux/widgets.md): one photo, or an album that moves to the next photo each time
 * its page comes into view. The change is made while the page is out of view, from a photo
 * decoded ahead, so he never watches it switch.
 * State: {"uris": [...], "order": "shuffle" | "inorder", "deal": [...], "pos": n}.
 */
class Photos(private val wid: String, private val model: Layout) : Widget {
    override val kind = KIND
    override val minSize = Size(1, 1)
    override val defaultSize = Size(2, 2)
    override val sizes = listOf(Size(2, 2), Size(5, 3), Size.PAGE)
    override val settingsLabel = "Photos"

    private var view: PhotoView? = null
    /** Shown since the last change: the next time the page leaves the view, it moves on. */
    private var seen = false

    override fun view(context: Context): View = view ?: PhotoView(context).also { view = it }

    override fun onShown() { seen = true; view?.refresh() }

    override fun onHidden() {
        if (!seen) return
        seen = false
        advance()
    }

    override fun settings(activity: Activity) {
        val uris = uris()
        if (uris.size <= 1) pick(activity) else albumSheet(activity, uris.size)
    }

    private fun placed() = model.widget(wid)
    private fun uris(): List<String> = placed()?.state?.optJSONArray("uris")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
    private fun shuffle() = placed()?.state?.optString("order", "shuffle") != "inorder"

    private fun rotation(): Rotation {
        val s = placed()?.state ?: return Rotation(emptyList(), 0)
        val deal = s.optJSONArray("deal")?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList()
        return Rotation(deal, s.optInt("pos"))
    }

    /** The photo on show: the rotation's current one, if the album still has it. */
    private fun currentIndex(): Int {
        val n = uris().size
        val r = rotation()
        return if (r.order.size == n && n > 0) r.current else 0
    }

    private fun advance() {
        val p = placed() ?: return
        val n = uris().size
        if (n < 2) return
        val next = rotation().next(n, shuffle(), java.util.Random())
        model.saveWidgetQuietly(p.copy(state = JSONObject(p.state.toString()).put("deal", JSONArray(next.order)).put("pos", next.pos)))
        view?.refresh() // the photo decoded ahead, swapped in while out of view
    }

    /** The photo after the current one, to decode ahead; a guess for shuffle, right for In order. */
    private fun peek(): Int {
        val n = uris().size
        if (n < 2) return -1
        val r = rotation()
        return if (!shuffle()) (r.current + 1) % n else r.order.getOrNull(r.pos + 1) ?: -1
    }

    /** A photo that no longer opens (deleted from the phone) leaves the album silently. */
    private fun drop(uri: String) {
        val p = placed() ?: return
        val left = uris() - uri
        model.saveWidgetQuietly(p.copy(state = JSONObject(p.state.toString()).put("uris", JSONArray(left)).put("deal", JSONArray()).put("pos", 0)))
    }

    private fun pick(activity: Activity) {
        activity.startActivity(Intent(activity, PhotoPickActivity::class.java).putExtra(PhotoPickActivity.EXTRA_ID, wid))
    }

    private fun albumSheet(activity: Activity, count: Int) {
        val d = activity.resources.displayMetrics.density
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect(0xFF1E2025.toInt(), 28 * d, topOnly = true)
            setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt())
        }
        box.addView(TextView(activity).apply { text = "Photos"; textSize = 22f; setTextColor(0xFFE3E2E6.toInt()) })
        box.addView(TextView(activity).apply { text = "$count photos, a new one each time you see this page"; textSize = 14f; setTextColor(0xFFC4C7CE.toInt()); setPadding(0, (4 * d).toInt(), 0, (20 * d).toInt()) })
        box.addView(TextView(activity).apply { text = "Order"; textSize = 14f; setTextColor(0xFFC4C7CE.toInt()); setPadding(0, 0, 0, (8 * d).toInt()) })
        val seg = LinearLayout(activity)
        fun paint() {
            for (i in 0 until seg.childCount) {
                val t = seg.getChildAt(i) as TextView
                val on = (i == 0) == shuffle()
                t.background = if (on) roundRect(0xFF3A4A63.toInt(), 20 * d) else roundRect(0x00000000, 20 * d).apply { setStroke(d.toInt().coerceAtLeast(1), 0xFF8E9099.toInt()) }
            }
        }
        listOf("Shuffle" to "shuffle", "In order" to "inorder").forEach { (label, value) ->
            seg.addView(TextView(activity).apply {
                text = label; textSize = 14f; gravity = Gravity.CENTER; setTextColor(0xFFE3E2E6.toInt())
                setOnClickListener {
                    placed()?.let { p -> model.putWidget(p.copy(state = JSONObject(p.state.toString()).put("order", value).put("deal", JSONArray()).put("pos", 0))) }
                    paint()
                }
            }, LinearLayout.LayoutParams(0, (40 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        }
        paint()
        box.addView(seg)
        box.addView(TextView(activity).apply {
            text = "Change photos"; textSize = 15f; gravity = Gravity.CENTER; setTextColor(0xFF0A305F.toInt())
            background = roundRect(0xFFA8C7FA.toInt(), 24 * d)
            setOnClickListener { dialog.dismiss(); pick(activity) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * d).toInt()).apply { topMargin = (24 * d).toInt() })
        dialog.setContentView(box)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
        }
        dialog.show()
    }

    inner class PhotoView(context: Context) : View(context) {
        private val d = resources.displayMetrics.density
        private val main = Handler(Looper.getMainLooper())
        private var shown: Bitmap? = null
        /** The photo on show, and the one decoded ahead, by URI: the album can change under them. */
        private var shownUri: String? = null
        private var ahead: Pair<String, Bitmap>? = null
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2E000000 }
        private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 14 * resources.displayMetrics.scaledDensity; textAlign = Paint.Align.CENTER }
        private val clip = Path()
        private val m = Matrix()

        init {
            setOnClickListener {
                val u = shownUri?.takeIf { it in uris() }
                val a = context as? Activity
                if (u == null) { if (a != null) pick(a); return@setOnClickListener }
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(u), "image/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {}
            }
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            shown = null; ahead = null; shownUri = null
            load()
        }

        /** The album may have changed (the picker, the sheet): shows what is current, if it isn't already. */
        fun refresh() { if (shownUri == null || shownUri != uris().getOrNull(currentIndex())) load() }

        override fun onWindowVisibilityChanged(visibility: Int) {
            super.onWindowVisibilityChanged(visibility)
            if (visibility == VISIBLE) refresh()
            else onHidden() // home left the front: that counts as leaving the page
        }

        private fun load() {
            if (width == 0 || height == 0) return
            val list = uris()
            if (list.isEmpty()) { shown = null; shownUri = null; invalidate(); return }
            val u = list[currentIndex().coerceIn(0, list.size - 1)]
            val a = ahead
            if (a != null && a.first == u) { shown = a.second; shownUri = u; ahead = null; invalidate(); prefetch(); return }
            decode(u) { b -> if (b != null) { shown = b; shownUri = u; invalidate(); prefetch() } }
        }

        private fun prefetch() {
            val u = uris().getOrNull(peek()) ?: return
            if (ahead?.first == u || u == shownUri) return
            decode(u) { b -> if (b != null) ahead = u to b }
        }

        private fun decode(uri: String, done: (Bitmap?) -> Unit) {
            val w = width; val h = height
            decoder.execute {
                val b = try { Photos.decode(context, Uri.parse(uri), w, h) } catch (e: Exception) {
                    if (e is java.io.FileNotFoundException || e is SecurityException) main.post { drop(uri); load() }
                    null
                }
                main.post { done(b) }
            }
        }

        override fun onDraw(c: Canvas) {
            val full = placed()?.full == true
            val r = if (full) 0f else 24 * d
            clip.reset(); clip.addRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, Path.Direction.CW)
            val b = shown
            if (b == null) {
                c.drawPath(clip, empty)
                c.drawText(if (uris().isEmpty()) "Tap to pick photos" else "", width / 2f, height / 2f - (label.ascent() + label.descent()) / 2, label)
                return
            }
            // Cropped to fill.
            val s = maxOf(width / b.width.toFloat(), height / b.height.toFloat())
            m.setScale(s, s); m.postTranslate((width - b.width * s) / 2, (height - b.height * s) / 2)
            c.save(); c.clipPath(clip); c.drawBitmap(b, m, paint); c.restore()
        }
    }

    companion object {
        const val KIND = "photos"
        private val decoder = Executors.newSingleThreadExecutor { r -> Thread(r, "dlauncher-photos").apply { priority = Thread.NORM_PRIORITY - 1 } }

        fun emptyState(): JSONObject = JSONObject().put("uris", JSONArray()).put("order", "shuffle")

        /** Decodes at about the size it is drawn, never the full camera resolution. */
        fun decode(context: Context, uri: Uri, w: Int, h: Int): Bitmap? {
            if (Build.VERSION.SDK_INT >= 28) {
                val src = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                return android.graphics.ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                    val s = maxOf(w / info.size.width.toFloat(), h / info.size.height.toFloat()).coerceAtMost(1f)
                    dec.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
                }
            }
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var sample = 1
            while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2
            return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }
    }
}
