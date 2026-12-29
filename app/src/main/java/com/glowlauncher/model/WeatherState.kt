package com.glowlauncher.model

import kotlinx.serialization.Serializable

@Serializable
data class HourlyForecast(
    val label: String,
    val weatherCode: Int,
    val tempC: Double,
    val isNight: Boolean = false
)

@Serializable
data class DailyForecast(
    val label: String,
    val weatherCode: Int,
    val maxTempC: Double,
    val minTempC: Double
)

@Serializable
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
