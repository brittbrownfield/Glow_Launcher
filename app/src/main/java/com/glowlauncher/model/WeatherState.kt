package com.glowlauncher.model

data class HourlyForecast(
    val label: String,
    val weatherCode: Int,
    val tempC: Double
)

data class DailyForecast(
    val label: String,
    val weatherCode: Int,
    val maxTempC: Double,
    val minTempC: Double
)

data class WeatherSnapshot(
    val locationLabel: String,
    val tempC: Double,
    val highC: Double,
    val lowC: Double,
    val weatherCode: Int,
    val isNight: Boolean,
    val hourly: List<HourlyForecast>,
    val daily: List<DailyForecast>,
    val fetchedAtMs: Long
)

data class WeatherUiState(
    val snapshot: WeatherSnapshot? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)
