package app.dlauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class CitySearchTest {
    private val cities = listOf(
        City("Asia/Kolkata", "Kolkata", "India"),
        City("America/New_York", "New York", "United States"),
        City("America/Los_Angeles", "Los Angeles", "United States"),
        City("Europe/London", "London", "United Kingdom"),
        City("America/Argentina/Buenos_Aires", "Buenos Aires", "Argentina"),
        City("Europe/Zurich", "Zurich", "Switzerland"),
        City("Asia/Tokyo", "Tokyo", "Japan"),
        City("America/Indiana/Indianapolis", "Indianapolis", "United States"),
    )

    private fun labels(q: String) = CitySearch.search(q, cities).map { it.label }

    @Test fun cityNamePrefix() = assertEquals("London", labels("lon").first())
    @Test fun aSecondWord() = assertEquals(listOf("New York"), labels("york"))
    @Test fun countryFindsItsOnlyCityByTheCountryName() = assertEquals("India", labels("india").last())
    @Test fun aCityNameBeforeACountry() = assertEquals(listOf("Indianapolis", "India"), labels("india"))
    @Test fun countryWithSeveralCitiesNamesEach() =
        assertEquals(setOf("New York, United States", "Los Angeles, United States", "Indianapolis, United States"), labels("united s").toSet())
    @Test fun aWholeCountryBeforeAWordOfACity() = assertEquals(listOf("India", "Knox, Indiana"),
        CitySearch.search("india", listOf(City("America/Indiana/Knox", "Knox, Indiana", "United States"), City("Asia/Kolkata", "Kolkata", "India"))).map { it.label })
    @Test fun accentsAndCaseFold() = assertEquals(listOf("Zurich"), labels("ZÜRICH"))
    @Test fun nothingForEmpty() = assertEquals(emptyList<String>(), labels("  "))

    @Test fun differences() {
        assertEquals("+3:30", CitySearch.difference(210))
        assertEquals("−10:30", CitySearch.difference(-630))
        assertEquals("0:00", CitySearch.difference(0))
    }

    @Test fun spokenDifferences() {
        assertEquals("5 h 30 m behind", CitySearch.spoken(-330))
        assertEquals("3 h ahead", CitySearch.spoken(180))
        assertEquals("30 m ahead", CitySearch.spoken(30))
    }
}
