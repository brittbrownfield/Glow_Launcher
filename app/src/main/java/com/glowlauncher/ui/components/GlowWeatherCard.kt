package com.glowlauncher.ui.components

import com.glowlauncher.ui.theme.GlowTokens
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.data.weather.OpenMeteoClient
import com.glowlauncher.model.TempUnit
import com.glowlauncher.model.WeatherSnapshot

/**
 * Glow color that matches the sky: gold for sun, soft silver for clouds and fog, blue for rain,
 * icy cyan for snow, violet for storms, indigo at night.
 */
fun weatherGlowColor(weather: WeatherSnapshot?): Color {
    if (weather == null) return Color(0xFF38BDF8)
    val code = weather.weatherCode
    return when {
        code in 95..99 -> Color(0xFFA78BFA)
        code in 71..77 || code in 85..86 -> (if (com.glowlauncher.ui.theme.GlowTheme.isDay) Color(0xFF0369A1) else Color(0xFFBAE6FD))
        code in 51..67 || code in 80..82 -> Color(0xFF38BDF8)
        weather.isNight -> Color(0xFF6366F1)
        code == 3 || code in 45..48 -> Color(0xFFB4C2D6)
        code == 2 -> Color(0xFFFCD98B)
        else -> Color(0xFFFBBF24)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlowWeatherCard(
    weather: WeatherSnapshot?,
    unit: TempUnit,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onLongPress: (() -> Unit)? = null
) {
    val accent = weatherGlowColor(weather)

    GlowOverlayPanel(
        glowColor = accent,
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(16.dp),
        // Soft enough to fade out fully inside the page's scroll area (no straight cut-off).
        glowBlur = 18.dp,
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onRefresh, onLongClick = onLongPress)
    ) {
        if (weather == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "WEATHER",
                        color = GlowTokens.Ink.copy(alpha = 0.65f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isLoading) "Updating forecast…" else "Tap to refresh or set city in Settings",
                        color = GlowTokens.Ink.copy(alpha = 0.90f),
                        fontSize = 13.sp
                    )
                }
                Text(text = "☾", fontSize = 24.sp, color = (if (com.glowlauncher.ui.theme.GlowTheme.isDay) Color(0xFFD97706) else Color(0xFFFDE68A)))
            }
            return@GlowOverlayPanel
        }

        val currentTemp = OpenMeteoClient.formatTemp(weather.tempC, unit)
        val highTemp = OpenMeteoClient.formatTemp(weather.highC, unit)
        val lowTemp = OpenMeteoClient.formatTemp(weather.lowC, unit)
        val symbol = OpenMeteoClient.weatherSymbol(weather.weatherCode, weather.isNight)
        val condition = OpenMeteoClient.weatherConditionLabel(weather.weatherCode)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column {
                Text(
                    text = "${weather.locationLabel.uppercase()} · ${if (weather.isNight) "TONIGHT" else "TODAY"}",
                    color = (if (com.glowlauncher.ui.theme.GlowTheme.isDay) Color(0xFF0369A1) else Color(0xFFBAE6FD)),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${currentTemp}°",
                        color = GlowTokens.Ink,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Light
                    )
                    Text(
                        text = "$condition · H ${highTemp}° L ${lowTemp}°",
                        color = GlowTokens.Ink.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(GlowTokens.Ink.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = symbol, fontSize = 20.sp, color = (if (com.glowlauncher.ui.theme.GlowTheme.isDay) Color(0xFFD97706) else Color(0xFFFDE68A)))
            }
        }

        if (weather.hourly.isNotEmpty() && !compact) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = GlowTokens.Ink.copy(alpha = 0.16f))
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                weather.hourly.take(5).forEach { slot ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(GlowTokens.Ink.copy(alpha = 0.09f))
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = slot.label,
                            color = GlowTokens.Ink.copy(alpha = 0.65f),
                            fontSize = 11.sp
                        )
                        Text(
                            text = OpenMeteoClient.weatherSymbol(slot.weatherCode, slot.isNight),
                            fontSize = 14.sp,
                            color = GlowTokens.Ink
                        )
                        Text(
                            text = "${OpenMeteoClient.formatTemp(slot.tempC, unit)}°",
                            color = GlowTokens.Ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
