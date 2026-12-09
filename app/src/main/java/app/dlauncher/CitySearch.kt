package app.dlauncher

/**
 * Finding a city for the world clock (docs/ux/widgets.md): city names from the time-zone
 * database, and country names too, so "india" finds Kolkata. Pure, so it is tested on the JVM;
 * [WorldClock.cities] builds the list from ICU on the phone.
 */
data class City(val zone: String, val name: String, val country: String)

/** A search result: the city, and the name to show and keep for it. */
data class CityHit(val city: City, val label: String)

object CitySearch {
    fun search(query: String, cities: List<City>, limit: Int = 30): List<CityHit> {
        val q = Search.fold(query)
        if (q.isEmpty()) return emptyList()
        val perCountry = cities.groupingBy { it.country }.eachCount()
        return cities.mapNotNull { c ->
            val name = Search.fold(c.name)
            val country = Search.fold(c.country)
            val words = c.name.split(' ', '-', '_').map { Search.fold(it) }
            // A whole country name comes right after a city's own name, before "Knox, Indiana" for "india".
            val tier = when {
                name.startsWith(q) -> 0
                country == q -> 1
                words.any { it.startsWith(q) } -> 2
                q.length >= 3 && name.contains(q) -> 3
                country.startsWith(q) -> 4
                q.length >= 3 && country.contains(q) -> 5
                else -> return@mapNotNull null
            }
            // Found by its country: a country with one zone is named by the country ("India").
            val byCountry = tier == 1 || tier >= 4
            val label = if (byCountry && perCountry[c.country] == 1) c.country
                else if (byCountry) "${c.name}, ${c.country}" else c.name
            Triple(tier, c, label)
        }.sortedWith(compareBy({ it.first }, { it.third.length }, { it.third })).take(limit).map { CityHit(it.second, it.third) }
    }

    /** "+3:30", "−10:30" or "0:00": a city's offset from here, in minutes. */
    fun difference(minutes: Int): String {
        val sign = if (minutes > 0) "+" else if (minutes < 0) "−" else ""
        val m = kotlin.math.abs(minutes)
        return "$sign${m / 60}:${"%02d".format(m % 60)}"
    }

    /** "5 h 30 m behind", "3 h ahead", or "same time". */
    fun spoken(minutes: Int): String {
        if (minutes == 0) return "same time"
        val m = kotlin.math.abs(minutes)
        val h = m / 60; val r = m % 60
        val amount = listOfNotNull(if (h > 0) "$h h" else null, if (r > 0) "$r m" else null).joinToString(" ")
        return "$amount ${if (minutes > 0) "ahead" else "behind"}"
    }
}
