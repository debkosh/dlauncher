package app.dlauncher

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.tan

/**
 * Where the sun and moon are, from the time alone (no location): what scenes bind to.
 *
 * - Sunrise and sunset come from the date's solar declination at a latitude of 25° (the phone's
 *   own latitude is not asked for), around a solar noon at 12:00 local standard time.
 * - The moon crosses the sky by night, from sunset to sunrise, as the sun does by day: simple,
 *   so there is never a moon beside the sun. Its phase is the real one, counting synodic months
 *   from the new moon of 2000-01-06 18:14 UTC.
 *
 * Positions are a fraction of the way across the sky, 0 rising in the east (left) to 1 setting
 * in the west (right), or null while below the horizon.
 */
class Sky(millis: Long, zone: TimeZone, lat: Double = 25.0) {
    /** Local time of day in hours, 0..24. */
    val hour: Double
    val sunrise: Double
    val sunset: Double
    /** 0 new, 0.25 first quarter, 0.5 full, 0.75 last quarter. */
    val moonPhase: Double
    val sun: Double?
    val moon: Double?

    init {
        val cal = Calendar.getInstance(zone).apply { timeInMillis = millis }
        hour = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0 + cal.get(Calendar.SECOND) / 3600.0
        val n = cal.get(Calendar.DAY_OF_YEAR) - 1
        val decl = -23.44 * cos(2 * PI / 365.24 * (n + 10))
        val cosH = (-tan(Math.toRadians(lat)) * tan(Math.toRadians(decl))).coerceIn(-1.0, 1.0)
        val half = Math.toDegrees(acos(cosH)) / 15
        val noon = 12.0 + cal.get(Calendar.DST_OFFSET) / 3_600_000.0 // summer time moves it an hour
        sunrise = noon - half
        sunset = noon + half
        sun = ((hour - sunrise) / (sunset - sunrise)).takeIf { it in 0.0..1.0 }
        val synodic = (millis - NEW_MOON) / (DAY * 29.530588853)
        moonPhase = synodic - floor(synodic)
        val night = 24 - (sunset - sunrise)
        moon = if (sun != null) null else ((if (hour >= sunset) hour - sunset else hour + 24 - sunset) / night).coerceIn(0.0, 1.0)
    }

    /** True while the sun is up: the "Day and night" scheme is light then. */
    val day get() = sun != null

    companion object {
        private const val DAY = 86_400_000L
        private const val NEW_MOON = 947_182_440_000L // 2000-01-06 18:14 UTC
    }
}
