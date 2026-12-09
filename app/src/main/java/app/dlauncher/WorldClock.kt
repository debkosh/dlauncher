package app.dlauncher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The world clock (docs/ux/widgets.md): his time and his cities, drawn by hand on a Canvas.
 * State: {"cities": [{"zone", "name"}]}. It redraws on each minute tick, only while home shows.
 */
class WorldClock(private val wid: String, private val model: Layout) : Widget {
    override val kind = KIND
    override val minSize = Size(2, 1)
    override val defaultSize = Size(5, 2)
    override val sizes = listOf(Size(2, 1), Size(4, 1), Size(5, 2), Size.PAGE)
    override val settingsLabel = "Cities"

    private var view: ClockView? = null

    override fun view(context: Context): View = view ?: ClockView(context).also { view = it }

    override fun onShown() { view?.invalidate() }

    override fun settings(activity: Activity) {
        activity.startActivity(Intent(activity, CitiesActivity::class.java).putExtra(CitiesActivity.EXTRA_ID, wid))
    }

    /** His chosen cities, in his order. */
    private fun chosen(): List<Pair<ZoneId, String>> {
        val a = model.widget(wid)?.state?.optJSONArray("cities") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            try { ZoneId.of(o.optString("zone")) to o.optString("name") } catch (_: Exception) { null }
        }
    }

    inner class ClockView(context: Context) : View(context) {
        private val d = resources.displayMetrics.density
        private val sp = resources.displayMetrics.scaledDensity
        private val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2E000000 }
        private val big = text(44f, Typeface.create("sans-serif-light", Typeface.NORMAL))
        private val time = text(22f, Typeface.create("sans-serif", Typeface.NORMAL))
        private val name = text(13f, Typeface.DEFAULT).apply { alpha = 0xCC }
        private val pageTime = text(46f, Typeface.create("sans-serif-light", Typeface.NORMAL))
        private val pageName = text(20f, Typeface.create("sans-serif-medium", Typeface.NORMAL))

        private fun text(size: Float, face: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = size * sp; typeface = face }

        private val tick = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = invalidate() }
        private var listening = false

        init {
            setOnClickListener {
                try { context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
            }
        }

        // Ticks only while the window shows, so the clock costs nothing behind an app or in a pocket.
        override fun onWindowVisibilityChanged(visibility: Int) {
            super.onWindowVisibilityChanged(visibility)
            if (visibility == VISIBLE && !listening) {
                context.registerReceiver(tick, IntentFilter(Intent.ACTION_TIME_TICK).apply {
                    addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
                })
                listening = true; invalidate()
            } else if (visibility != VISIBLE && listening) {
                context.unregisterReceiver(tick); listening = false
            }
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            if (listening) { context.unregisterReceiver(tick); listening = false }
        }

        private fun fmt(t: ZonedDateTime) = t.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"))
        private val half = Paint(Paint.ANTI_ALIAS_FLAG)

        /**
         * A time, with a small AM or PM after it (60 %) when the phone keeps 12-hour time. Drawn from
         * [x], or ending at [right] when that is set.
         */
        private fun drawTime(c: Canvas, t: ZonedDateTime, x: Float, y: Float, p: Paint, right: Float? = null) {
            val main = fmt(t)
            val mark = if (DateFormat.is24HourFormat(context)) "" else t.format(DateTimeFormatter.ofPattern("a", Locale.getDefault()))
            half.set(p); half.textSize = p.textSize * 0.6f
            val gap = if (mark.isEmpty()) 0f else p.textSize * 0.12f
            val w = p.measureText(main) + gap + half.measureText(mark)
            val left = if (right != null) right - w else x
            c.drawText(main, left, y, p)
            if (mark.isNotEmpty()) c.drawText(mark, left + p.measureText(main) + gap, y, half)
        }

        override fun onDraw(c: Canvas) {
            val p = model.widget(wid) ?: return
            val here = ZoneId.systemDefault()
            val now = ZonedDateTime.now(here)
            val cities = chosen()
            // On its card the text is white. Full page, it sits on the wallpaper and takes home's ink
            // (Ink.kt, Cell.kt): dark with a faint white glow on pale wallpapers, else white with a shadow.
            val dark = p.full && Launcher.instance.darkInk
            listOf(big, time, name, pageTime, pageName).forEach {
                it.color = if (dark) Ink.DARK_LABEL else Color.WHITE
                when {
                    !p.full -> it.clearShadowLayer()
                    dark -> it.setShadowLayer(2 * d, 0f, 0f, 0x59FFFFFF)
                    else -> it.setShadowLayer(4 * d, 0f, d, 0x80000000.toInt())
                }
            }
            name.alpha = 0xCC
            if (!p.full) c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 24 * d, 24 * d, card)
            val pad = 16 * d
            when {
                p.full -> drawPage(c, now, here, cities, pad)
                p.span.w >= 4 && p.span.h >= 2 -> drawLarge(c, now, here, cities, pad)
                p.span.w >= 3 -> drawRow(c, now, (cities.ifEmpty { listOf(here to localName(here)) }).take(3), pad)
                else -> drawRow(c, now, (cities.ifEmpty { listOf(here to localName(here)) }).take(1), pad)
            }
        }

        private fun offsetMinutes(z: ZoneId, now: ZonedDateTime) = (now.withZoneSameInstant(z).offset.totalSeconds - now.offset.totalSeconds) / 60

        /** 2×1 and 4×1: each city's time over its name, side by side. */
        private fun drawRow(c: Canvas, now: ZonedDateTime, cities: List<Pair<ZoneId, String>>, pad: Float) {
            val colW = (width - 2 * pad) / cities.size
            val top = (height - (time.textSize + 6 * d + name.textSize)) / 2 - time.ascent() - time.textSize * 0.1f
            cities.forEachIndexed { i, (z, n) ->
                val x = pad + i * colW
                c.drawText(fmt(now.withZoneSameInstant(z)), x, top, time)
                c.drawText(ellipsize(n, name, colW - 8 * d), x, top + 6 * d + name.textSize, name)
            }
        }

        /** 5×2: his time large, his place and date, then up to four cities with their difference. */
        private fun drawLarge(c: Canvas, now: ZonedDateTime, here: ZoneId, cities: List<Pair<ZoneId, String>>, pad: Float) {
            var y = pad - big.ascent() - 4 * d
            drawTime(c, now, pad, y, big)
            val date = now.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
            y += 8 * d + name.textSize
            c.drawText("${localName(here)} · $date", pad, y, name)
            val shown = cities.take(4)
            if (shown.isEmpty()) return
            val colW = (width - 2 * pad) / shown.size
            val base = height - pad
            shown.forEachIndexed { i, (z, n) ->
                val x = pad + i * colW
                val t = now.withZoneSameInstant(z)
                drawTime(c, t, x, base - name.textSize * 2 - 8 * d, time)
                c.drawText(ellipsize(n, name, colW - 8 * d), x, base - name.textSize - 4 * d, name)
                // Another day there: its weekday after the difference, "+3:30 · Thu".
                val diff = CitySearch.difference(offsetMinutes(z, now))
                val other = t.toLocalDate() != now.toLocalDate()
                c.drawText(ellipsize(if (other) "$diff · ${t.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))}" else diff, name, colW - 4 * d), x, base, name)
            }
        }

        /** Page: up to six rows, his own first and marked "here", each with its day and difference. */
        private fun drawPage(c: Canvas, now: ZonedDateTime, here: ZoneId, cities: List<Pair<ZoneId, String>>, pad: Float) {
            val rows = (listOf(here to localName(here)) + cities).take(6)
            // Edge to edge: the rows start below the status bar.
            @Suppress("DEPRECATION") val top = (rootWindowInsets?.systemWindowInsetTop ?: 0) + 32 * d
            @Suppress("DEPRECATION") val bottom = height - (rootWindowInsets?.systemWindowInsetBottom ?: 0) - QuickView.dockBand(d) - QuickView.DOTS_DP * d
            val rowH = ((bottom - top) / 6).coerceAtMost(112 * d)
            val today = LocalDate.now(here)
            rows.forEachIndexed { i, (z, n) ->
                val t = now.withZoneSameInstant(z)
                val y = top + i * rowH + rowH / 2
                c.drawText(ellipsize(n, pageName, width * 0.5f), 24 * d, y - 2 * d, pageName)
                val day = when (t.toLocalDate().compareTo(today).coerceIn(-1, 1)) { -1 -> "Yesterday"; 1 -> "Tomorrow"; else -> "Today" }
                val line = if (i == 0) "here" else "$day · ${CitySearch.spoken(offsetMinutes(z, now))}"
                c.drawText(line, 24 * d, y + name.textSize + 4 * d, name)
                drawTime(c, t, 0f, y + pageTime.textSize * 0.35f, pageTime, right = width - 24 * d)
            }
        }

        private fun ellipsize(s: String, p: Paint, w: Float): String {
            if (p.measureText(s) <= w) return s
            var n = s.length
            while (n > 1 && p.measureText(s, 0, n) + p.measureText("…") > w) n--
            return s.take(n) + "…"
        }
    }

    companion object {
        const val KIND = "clock"

        /** A zone's city as ICU names it for this language: "Kolkata", "New York". */
        fun cityName(z: ZoneId): String =
            try { android.icu.text.TimeZoneNames.getInstance(Locale.getDefault()).getExemplarLocationName(z.id) } catch (_: Exception) { null }
                ?: z.id.substringAfterLast('/').replace('_', ' ')

        private val local = HashMap<String, String>()

        /**
         * His own place: the country when his zone is its only one ("India", not "Kolkata", for
         * anyone in India), else the zone's city ("New York").
         */
        fun localName(z: ZoneId): String = local.getOrPut(z.id) {
            val region = try { android.icu.util.TimeZone.getRegion(z.id) } catch (_: Exception) { null }
            val zones = if (region == null || region == "001") 0 else try {
                android.icu.util.TimeZone.getAvailableIDs(android.icu.util.TimeZone.SystemTimeZoneType.CANONICAL_LOCATION, region, null).size
            } catch (_: Exception) { 0 }
            if (zones == 1) Locale("", region!!).displayCountry else cityName(z)
        }

        private var all: List<City>? = null

        /** Every city in the time-zone database with its country, from ICU; made once. */
        fun cities(): List<City> = all ?: run {
            val names = android.icu.text.TimeZoneNames.getInstance(Locale.getDefault())
            ZoneId.getAvailableZoneIds().asSequence()
                .filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }
                .mapNotNull { id ->
                    val canonical = android.icu.util.TimeZone.getCanonicalID(id) ?: return@mapNotNull null
                    if (canonical != id) return@mapNotNull null
                    val city = names.getExemplarLocationName(id) ?: return@mapNotNull null
                    val region = android.icu.util.TimeZone.getRegion(id)
                    val country = if (region == null || region == "001") "" else Locale("", region).displayCountry
                    City(id, city, country)
                }
                .distinctBy { it.name to it.country }
                .sortedBy { it.name }
                .toList()
        }.also { all = it }

        /** A new clock's state: no cities yet; the list opens on first add. */
        fun emptyState(): JSONObject = JSONObject().put("cities", JSONArray())
    }
}
