package com.glowlauncher.data.weather

import com.glowlauncher.model.DailyForecast
import com.glowlauncher.model.HourlyForecast
import com.glowlauncher.model.TempUnit
import com.glowlauncher.model.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

data class CityMatch(
    val name: String,
    val admin1: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double
) {
    val displayName: String
        get() = listOfNotNull(name, admin1, country).filter { it.isNotBlank() }.joinToString(", ")
}

object OpenMeteoClient {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class ForecastResponse(
        val current: CurrentBlock? = null,
        val hourly: HourlyBlock? = null,
        val daily: DailyBlock? = null,
        @SerialName("minutely_15") val minutely15: Minutely15Block? = null,
        @SerialName("utc_offset_seconds") val utcOffsetSeconds: Int = 0
    )

    @Serializable
    private data class Minutely15Block(
        val time: List<String> = emptyList(),
        val precipitation: List<Double?> = emptyList()
    )

    @Serializable
    private data class CurrentBlock(
        val time: String = "",
        @SerialName("temperature_2m") val temperature2m: Double? = null,
        @SerialName("weather_code") val weatherCode: Int = 0,
        @SerialName("is_day") val isDay: Int = 1
    )

    @Serializable
    private data class HourlyBlock(
        val time: List<String> = emptyList(),
        @SerialName("temperature_2m") val temperature2m: List<Double> = emptyList(),
        @SerialName("weather_code") val weatherCode: List<Int> = emptyList(),
        @SerialName("is_day") val isDay: List<Int> = emptyList()
    )

    @Serializable
    private data class DailyBlock(
        val time: List<String> = emptyList(),
        @SerialName("weather_code") val weatherCode: List<Int> = emptyList(),
        @SerialName("temperature_2m_max") val maxTemps: List<Double> = emptyList(),
        @SerialName("temperature_2m_min") val minTemps: List<Double> = emptyList()
    )

    @Serializable
    private data class GeocodingResponse(
        val results: List<GeoItem> = emptyList()
    )

    @Serializable
    private data class GeoItem(
        val name: String = "",
        val admin1: String? = null,
        val country: String? = null,
        val latitude: Double? = null,
        val longitude: Double? = null
    )

    fun parseForecastJson(
        rawJson: String,
        locationLabel: String,
        fetchedAtMs: Long
    ): WeatherSnapshot {
        val parsed = runCatching { json.decodeFromString<ForecastResponse>(rawJson) }
            .getOrElse { throw IllegalArgumentException("Malformed Open-Meteo forecast JSON", it) }

        val current = parsed.current
            ?: throw IllegalArgumentException("Missing current weather block")
        val currentTemp = current.temperature2m
            ?: throw IllegalArgumentException("Missing current temperature")
        val currentIsNight = current.isDay == 0

        val hourlyBlock = parsed.hourly
        val hourlyList = mutableListOf<HourlyForecast>()
        if (hourlyBlock != null) {
            val count = minOf(hourlyBlock.time.size, hourlyBlock.temperature2m.size, hourlyBlock.weatherCode.size)
            val currentHourPrefix = current.time.trim().take(13) // "YYYY-MM-DDTHH"
            val startIndex = if (currentHourPrefix.isNotEmpty()) {
                hourlyBlock.time.indexOfFirst { it.startsWith(currentHourPrefix) }
                    .let { if (it >= 0) it + 1 else 0 }
            } else {
                0
            }
            val endIndex = minOf(count, startIndex + 5)
            for (i in startIndex until endIndex) {
                val hourIsNight = hourlyBlock.isDay.getOrNull(i)?.let { it == 0 } ?: currentIsNight
                hourlyList += HourlyForecast(
                    label = formatHourLabel(hourlyBlock.time[i]),
                    weatherCode = hourlyBlock.weatherCode[i],
                    tempC = hourlyBlock.temperature2m[i],
                    isNight = hourIsNight
                )
            }
        }

        val dailyBlock = parsed.daily
        val dailyList = mutableListOf<DailyForecast>()
        if (dailyBlock != null) {
            val count = minOf(
                dailyBlock.time.size,
                dailyBlock.weatherCode.size,
                dailyBlock.maxTemps.size,
                dailyBlock.minTemps.size
            )
            for (i in 0 until minOf(count, 5)) {
                dailyList += DailyForecast(
                    label = formatDayLabel(dailyBlock.time[i], i == 0),
                    weatherCode = dailyBlock.weatherCode[i],
                    maxTempC = dailyBlock.maxTemps[i],
                    minTempC = dailyBlock.minTemps[i]
                )
            }
        }

        val highC = dailyList.firstOrNull()?.maxTempC ?: currentTemp
        val lowC = dailyList.firstOrNull()?.minTempC ?: currentTemp

        // Rain heads-up from 15-minute precipitation: when it starts, or when it stops.
        var rainStartMs: Long? = null
        var rainEndMs: Long? = null
        parsed.minutely15?.let { m ->
            val offset = java.time.ZoneOffset.ofTotalSeconds(parsed.utcOffsetSeconds)
            val slots = m.time.indices.mapNotNull { i ->
                val t = runCatching { java.time.LocalDateTime.parse(m.time[i]).toEpochSecond(offset) * 1000L }.getOrNull()
                t?.let { it to ((m.precipitation.getOrNull(i) ?: 0.0) >= 0.1) }
            }.filter { (t, _) -> t >= fetchedAtMs - 15 * 60_000L && t <= fetchedAtMs + 2 * 3_600_000L }
            if (slots.isNotEmpty()) {
                if (slots.first().second) rainEndMs = slots.firstOrNull { !it.second }?.first
                else rainStartMs = slots.firstOrNull { it.second }?.first
            }
        }

        return WeatherSnapshot(
            rainStartMs = rainStartMs,
            rainEndMs = rainEndMs,
            locationLabel = locationLabel,
            tempC = currentTemp,
            highC = highC,
            lowC = lowC,
            weatherCode = current.weatherCode,
            isNight = currentIsNight,
            hourly = hourlyList,
            daily = dailyList,
            fetchedAtMs = fetchedAtMs
        )
    }

    fun parseGeocodingJson(rawJson: String): List<CityMatch> {
        val parsed = runCatching { json.decodeFromString<GeocodingResponse>(rawJson) }
            .getOrElse { throw IllegalArgumentException("Malformed Open-Meteo geocoding JSON", it) }
        return parsed.results.mapNotNull { item ->
            val lat = item.latitude ?: return@mapNotNull null
            val lon = item.longitude ?: return@mapNotNull null
            if (item.name.isBlank()) return@mapNotNull null
            CityMatch(
                name = item.name,
                admin1 = item.admin1,
                country = item.country,
                latitude = lat,
                longitude = lon
            )
        }
    }

    suspend fun fetchForecast(
        lat: Double,
        lon: Double,
        locationLabel: String
    ): Result<WeatherSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,is_day" +
                "&hourly=temperature_2m,weather_code,is_day" +
                "&minutely_15=precipitation&forecast_minutely_15=12" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min" +
                "&forecast_days=5&timezone=auto"
            val body = httpGet(url)
            parseForecastJson(body, locationLabel, System.currentTimeMillis())
        }
    }

    suspend fun searchCity(query: String): Result<List<CityMatch>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = query.trim()
            if (trimmed.length < 2) return@runCatching emptyList()
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=5&language=en&format=json"
            val body = httpGet(url)
            parseGeocodingJson(body)
        }
    }

    private fun httpGet(urlString: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code from Open-Meteo")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    fun formatTemp(tempC: Double, unit: TempUnit): Int {
        return when (unit) {
            TempUnit.FAHRENHEIT -> (tempC * 9.0 / 5.0 + 32.0).roundToInt()
            TempUnit.CELSIUS -> tempC.roundToInt()
        }
    }

    fun weatherSymbol(weatherCode: Int, isNight: Boolean): String = when (weatherCode) {
        0 -> if (isNight) "☾" else "☀"
        1, 2 -> if (isNight) "☾" else "⛅"
        3, 45, 48 -> "☁"
        in 51..67, in 80..82 -> "☂"
        in 71..77, 85, 86 -> "❄"
        in 95..99 -> "⚡"
        else -> if (isNight) "☾" else "☀"
    }

    fun weatherConditionLabel(weatherCode: Int): String = when (weatherCode) {
        0 -> "Clear"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        in 51..57 -> "Drizzle"
        in 61..67, in 80..82 -> "Rain"
        in 71..77, 85, 86 -> "Snow"
        in 95..99 -> "Storms"
        else -> "Clear"
    }

    private fun formatHourLabel(isoTime: String): String {
        val hour = isoTime.substringAfter('T', "").take(2).toIntOrNull() ?: return isoTime
        return when {
            hour == 0 -> "12a"
            hour < 12 -> "${hour}a"
            hour == 12 -> "12p"
            else -> "${hour - 12}p"
        }
    }

    private fun formatDayLabel(isoDate: String, isToday: Boolean): String {
        if (isToday) return "Today"
        return runCatching {
            LocalDate.parse(isoDate).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        }.getOrDefault(isoDate.takeLast(2))
    }
}
