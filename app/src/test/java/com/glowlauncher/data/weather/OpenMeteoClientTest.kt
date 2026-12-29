package com.glowlauncher.data.weather

import com.glowlauncher.model.TempUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoClientTest {

    @Test
    fun parsesValidForecastJsonWithCurrentHourlyAndDaily() {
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
                  "2026-12-29T01:00",
                  "2026-12-29T02:00"
                ],
                "temperature_2m": [6.1, 5.5, 4.8, 4.1, 3.9, 3.5],
                "weather_code": [0, 0, 1, 2, 3, 3]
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
        assertEquals(3, snapshot.daily.size)
        assertEquals(43, OpenMeteoClient.formatTemp(snapshot.tempC, TempUnit.FAHRENHEIT))
        assertEquals(32, OpenMeteoClient.formatTemp(0.0, TempUnit.FAHRENHEIT))
        assertEquals(6, OpenMeteoClient.formatTemp(snapshot.tempC, TempUnit.CELSIUS))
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
