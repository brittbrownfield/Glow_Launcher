package com.glowlauncher.data.weather

import com.glowlauncher.model.TempUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoClientTest {

    @Test
    fun parsesValidForecastJsonWithCurrentHourlyIsDayAndDaily() {
        val sampleJson = """
            {
              "current": {
                "time": "2026-12-28T21:15",
                "temperature_2m": 6.1,
                "weather_code": 0,
                "is_day": 0
              },
              "hourly": {
                "time": [
                  "2026-12-28T21:00",
                  "2026-12-28T22:00",
                  "2026-12-28T23:00",
                  "2026-12-29T00:00",
                  "2026-12-29T08:00",
                  "2026-12-29T09:00"
                ],
                "temperature_2m": [6.1, 5.5, 4.8, 4.1, 7.0, 8.2],
                "weather_code": [0, 0, 1, 2, 0, 0],
                "is_day": [0, 0, 0, 0, 1, 1]
              },
              "daily": {
                "time": ["2026-12-28", "2026-12-29", "2026-12-30"],
                "weather_code": [1, 0, 61],
                "temperature_2m_max": [10.5, 11.2, 9.4],
                "temperature_2m_min": [3.3, 4.0, 2.8]
              }
            }
        """.trimIndent()

        val snapshot = OpenMeteoClient.parseForecastJson(sampleJson, "Seattle", 12345L)
        assertEquals("Seattle", snapshot.locationLabel)
        assertEquals(6.1, snapshot.tempC, 0.01)
        assertEquals(10.5, snapshot.highC, 0.01)
        assertEquals(3.3, snapshot.lowC, 0.01)
        assertTrue(snapshot.isNight)
        assertEquals(5, snapshot.hourly.size)
        assertTrue(snapshot.hourly[0].isNight)
        assertFalse(snapshot.hourly[3].isNight)
        assertEquals(3, snapshot.daily.size)
        assertEquals(43, OpenMeteoClient.formatTemp(snapshot.tempC, TempUnit.FAHRENHEIT))
        assertEquals(32, OpenMeteoClient.formatTemp(0.0, TempUnit.FAHRENHEIT))
        assertEquals(6, OpenMeteoClient.formatTemp(snapshot.tempC, TempUnit.CELSIUS))
    }

    @Test
    fun emptyCurrentTimeDoesNotSkipFirstHourlyEntry() {
        val sampleJson = """
            {
              "current": {
                "time": "",
                "temperature_2m": 10.0,
                "weather_code": 0,
                "is_day": 1
              },
              "hourly": {
                "time": ["2026-12-28T10:00", "2026-12-28T11:00"],
                "temperature_2m": [10.0, 11.0],
                "weather_code": [0, 1],
                "is_day": [1, 1]
              }
            }
        """.trimIndent()

        val snapshot = OpenMeteoClient.parseForecastJson(sampleJson, "Seattle", 100L)
        assertEquals(2, snapshot.hourly.size)
        assertEquals("10a", snapshot.hourly[0].label)
    }

    @Test
    fun parsesGeocodingCityResults() {
        val geoJson = """
            {
              "results": [
                {
                  "name": "Seattle",
                  "admin1": "Washington",
                  "country": "United States",
                  "latitude": 47.6062,
                  "longitude": -122.3321
                }
              ]
            }
        """.trimIndent()

        val matches = OpenMeteoClient.parseGeocodingJson(geoJson)
        assertEquals(1, matches.size)
        assertEquals("Seattle", matches[0].name)
        assertEquals("Washington", matches[0].admin1)
        assertEquals(47.6062, matches[0].latitude, 0.0001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun malformedForecastJsonThrowsCleanIllegalArgumentException() {
        OpenMeteoClient.parseForecastJson("{not json", "Seattle", 0L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingCurrentBlockThrowsCleanIllegalArgumentException() {
        OpenMeteoClient.parseForecastJson("""{"hourly":{}}""", "Seattle", 0L)
    }
}
