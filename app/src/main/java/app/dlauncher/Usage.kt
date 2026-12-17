package app.dlauncher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.ln

/**
 * What the person uses, for the Frequent page and the recent row. From Usage Access when
 * granted (every app opened, from anywhere), else from launches made in dlauncher. Read on
 * the background executor when home leaves the front (docs/ux/home-quick.md).
 */
class Usage(private val context: Context) {
    class Snapshot(
        /** Per package: a score that halves every [HALF_LIFE_DAYS] days. */
        val scores: Map<String, Double>,
        /** Packages, most recently opened first. */
        val recent: List<String>,
        val partial: Boolean,
    )

    private val prefs = context.getSharedPreferences("usage", Context.MODE_PRIVATE)

    fun granted(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Records a launch made from dlauncher, the fallback when Usage Access is off. */
    fun launched(pkg: String) {
        val log = JSONObject(prefs.getString("log", "{}")!!)
        val arr = log.optJSONArray(pkg) ?: org.json.JSONArray()
        arr.put(System.currentTimeMillis())
        while (arr.length() > 200) arr.remove(0)
        log.put(pkg, arr)
        prefs.edit().putString("log", log.toString()).apply()
    }

    /** What was used on the phone an import came from, so Frequent starts there and fades into this phone's own use. */
    class Seed(val at: Long, val scores: Map<String, Double>)

    var seed: Seed?
        get() = prefs.getString("seed", null)?.let(::JSONObject)?.let { o ->
            val s = o.getJSONObject("scores")
            Seed(o.getLong("at"), s.keys().asSequence().associateWith { s.getDouble(it) })
        }
        set(v) {
            prefs.edit().putString("seed", v?.let { JSONObject().put("at", it.at).put("scores", JSONObject(it.scores)).toString() }).apply()
        }

    /** [scores], plus the seed's as they have faded since. */
    fun withSeed(scores: Map<String, Double>, now: Long = System.currentTimeMillis()): Map<String, Double> {
        val s = seed ?: return scores
        val f = faded(now - s.at)
        return HashMap(scores).apply { s.scores.forEach { (pkg, v) -> this[pkg] = (this[pkg] ?: 0.0) + v * f } }
    }

    fun read(now: Long = System.currentTimeMillis()): Snapshot {
        val opens = HashMap<String, MutableList<Long>>()
        val partial = !granted()
        if (!partial) {
            val usm = context.getSystemService(UsageStatsManager::class.java)
            val events = usm.queryEvents(now - WINDOW_MS, now)
            val e = UsageEvents.Event()
            var lastPkg: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                @Suppress("DEPRECATION")
                if (e.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND) continue
                // Moving between activities of one app is one open.
                if (e.packageName == lastPkg) continue
                lastPkg = e.packageName
                opens.getOrPut(e.packageName) { ArrayList() } += e.timeStamp
            }
        } else {
            val log = JSONObject(prefs.getString("log", "{}")!!)
            for (pkg in log.keys()) {
                val arr = log.getJSONArray(pkg)
                opens[pkg] = (0 until arr.length()).map { arr.getLong(it) }.toMutableList()
            }
        }
        return snapshot(opens, now, partial)
    }

    companion object {
        const val HALF_LIFE_DAYS = 3.0
        const val WINDOW_MS = 21L * 24 * 3600 * 1000

        /** What one use counts [age] ms later. */
        fun faded(age: Long): Double = exp(-ln(2.0) * age.coerceAtLeast(0) / (HALF_LIFE_DAYS * 24 * 3600 * 1000))

        fun snapshot(opens: Map<String, List<Long>>, now: Long, partial: Boolean): Snapshot {
            val scores = opens.mapValues { (_, ts) -> ts.sumOf { faded(now - it) } }
            val recent = opens.entries.sortedByDescending { it.value.maxOrNull() ?: 0 }.map { it.key }
            return Snapshot(scores, recent, partial)
        }
    }
}
