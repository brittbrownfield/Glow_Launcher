package com.glowlauncher.ui.settings

import com.glowlauncher.ui.theme.GlowTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.data.catchup.NewsFeeds
import com.glowlauncher.model.GlowSettings

private val NewsGreen = Color(0xFF22C55E)

/** Google News topics, local news, followed topics and team news for Catch Up. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewsTopicsSection(
    settings: GlowSettings,
    onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit
) {
    var cityInput by remember(settings.localNewsCity) { mutableStateOf(settings.localNewsCity) }
    var topicInput by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Headlines from Google News. Tap topics to add or remove them.",
            color = GlowTokens.Ink.copy(alpha = 0.62f),
            fontSize = 11.5.sp
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NewsFeeds.topics.forEach { topic ->
                val on = topic.id in settings.newsTopics
                Chip(topic.label, on) {
                    onUpdateSettings { s ->
                        s.copy(newsTopics = if (on) s.newsTopics - topic.id else s.newsTopics + topic.id)
                    }
                }
            }
        }

        Text("Local news", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        val savedCity = settings.localNewsCity
        val cityChanged = cityInput.trim() != savedCity
        InputRow(
            value = cityInput,
            placeholder = "Your city, e.g. Dallas",
            onValueChange = { cityInput = it },
            actionLabel = when {
                cityInput.isBlank() && savedCity.isEmpty() -> "Save"
                cityChanged -> "Save"
                else -> "Saved ✓"
            },
            actionEnabled = cityChanged && cityInput.isNotBlank(),
            onAction = { onUpdateSettings { it.copy(localNewsCity = cityInput.trim()) } }
        )
        if (savedCity.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Showing local news for $savedCity",
                    color = GlowTokens.Ink.copy(alpha = 0.62f),
                    fontSize = 11.5.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "Turn off",
                    color = GlowTokens.Ink.copy(alpha = 0.55f),
                    fontSize = 11.5.sp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            cityInput = ""
                            onUpdateSettings { it.copy(localNewsCity = "") }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Text("Follow a topic", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        InputRow(
            value = topicInput,
            placeholder = "e.g. Pixel, Taylor Swift, AI",
            onValueChange = { topicInput = it },
            actionLabel = "Add",
            onAction = {
                val q = topicInput.trim()
                if (q.isNotEmpty()) {
                    onUpdateSettings { s ->
                        if (s.customNewsTopics.any { it.equals(q, ignoreCase = true) }) s
                        else s.copy(customNewsTopics = s.customNewsTopics + q)
                    }
                    topicInput = ""
                }
            }
        )
        if (settings.customNewsTopics.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                settings.customNewsTopics.forEach { q ->
                    Chip("$q  ✕", true) {
                        onUpdateSettings { s -> s.copy(customNewsTopics = s.customNewsTopics - q) }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("News about my teams", color = GlowTokens.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (settings.favoriteTeams.isEmpty()) "Add teams under Sports scores first"
                    else settings.favoriteTeams.joinToString { it.name },
                    color = GlowTokens.Ink.copy(alpha = 0.62f),
                    fontSize = 11.5.sp
                )
            }
            Switch(
                checked = settings.teamNews,
                onCheckedChange = { on -> onUpdateSettings { it.copy(teamNews = on) } },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = GlowTokens.Ink,
                    checkedTrackColor = Color(0xFF38BDF8),
                    uncheckedThumbColor = GlowTokens.Ink.copy(alpha = 0.8f),
                    uncheckedTrackColor = GlowTokens.Ink.copy(alpha = 0.2f)
                )
            )
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (on) GlowTokens.Ink else GlowTokens.Ink.copy(alpha = 0.75f),
        fontSize = 12.sp,
        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (on) NewsGreen.copy(alpha = 0.32f) else GlowTokens.Ink.copy(alpha = 0.09f))
            .border(1.dp, if (on) NewsGreen.copy(alpha = 0.85f) else GlowTokens.Ink.copy(alpha = 0.18f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

@Composable
private fun InputRow(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    actionLabel: String,
    actionEnabled: Boolean = true,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            cursorBrush = SolidColor(NewsGreen),
            textStyle = TextStyle(color = GlowTokens.Ink, fontSize = 12.5.sp),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(GlowTokens.Ink.copy(alpha = 0.08f))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    if (value.isEmpty()) Text(placeholder, color = GlowTokens.Ink.copy(alpha = 0.45f), fontSize = 12.5.sp)
                    inner()
                }
            }
        )
        Text(
            actionLabel,
            color = if (actionEnabled) GlowTokens.Ink else Color(0xFF86EFAC),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(if (actionEnabled) NewsGreen.copy(alpha = 0.45f) else Color.Transparent)
                .border(1.dp, NewsGreen.copy(alpha = if (actionEnabled) 0f else 0.45f), CircleShape)
                .clickable(enabled = actionEnabled, onClick = onAction)
                .padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}
