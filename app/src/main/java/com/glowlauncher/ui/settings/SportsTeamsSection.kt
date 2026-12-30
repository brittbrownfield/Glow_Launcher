package com.glowlauncher.ui.settings

import com.glowlauncher.ui.theme.GlowTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.glowlauncher.data.sports.EspnScores
import com.glowlauncher.model.FavoriteTeam
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.SportsLeagues

/** Favorite teams for the home ticker pill: pick a league, search, tap to add. */
@Composable
fun SportsTeamsSection(
    settings: GlowSettings,
    onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit
) {
    var adding by remember { mutableStateOf(false) }
    var league by remember { mutableStateOf(SportsLeagues.all.first().path) }
    var query by remember { mutableStateOf("") }
    var teams by remember { mutableStateOf<List<FavoriteTeam>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(adding, league) {
        if (!adding) return@LaunchedEffect
        loading = true
        teams = EspnScores.loadTeams(league)
        loading = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Scores for your teams rotate in the pill under the weather. Live games show first.",
            color = GlowTokens.Ink.copy(alpha = 0.62f),
            fontSize = 11.5.sp
        )

        settings.favoriteTeams.forEach { team ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(GlowTokens.Ink.copy(alpha = 0.07f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(hexColor(team.colorHex)))
                Column(Modifier.weight(1f)) {
                    Text(team.name, color = GlowTokens.Ink, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Text(SportsLeagues.labelFor(team.league), color = GlowTokens.Ink.copy(alpha = 0.5f), fontSize = 10.5.sp)
                }
                Text(
                    "Remove",
                    color = GlowTokens.accentText(Color(0xFFFCA5A5)),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            onUpdateSettings { s ->
                                s.copy(favoriteTeams = s.favoriteTeams.filterNot { it.league == team.league && it.teamId == team.teamId })
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Text(
            text = if (adding) "Done adding teams" else "+ Add a team",
            color = GlowTokens.Ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(Color(0xFF38BDF8).copy(alpha = 0.30f))
                .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.7f), CircleShape)
                .clickable { adding = !adding; query = "" }
                .padding(horizontal = 14.dp, vertical = 7.dp)
        )

        if (adding) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SportsLeagues.all.forEach { l ->
                    val selected = l.path == league
                    Text(
                        l.label,
                        color = if (selected) GlowTokens.InkInverse else GlowTokens.Ink.copy(alpha = 0.88f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) GlowTokens.Ink else GlowTokens.Ink.copy(alpha = 0.12f))
                            .clickable { league = l.path; query = "" }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                cursorBrush = SolidColor(Color(0xFF38BDF8)),
                textStyle = TextStyle(color = GlowTokens.Ink, fontSize = 12.5.sp),
                decorationBox = { inner ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GlowTokens.Ink.copy(alpha = 0.08f))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        if (query.isEmpty()) {
                            Text("Search teams", color = GlowTokens.Ink.copy(alpha = 0.45f), fontSize = 12.5.sp)
                        }
                        inner()
                    }
                }
            )

            val chosen = settings.favoriteTeams.map { it.league to it.teamId }.toSet()
            val matches = teams
                .filter { (it.league to it.teamId) !in chosen }
                .filter {
                    query.isBlank() ||
                        it.name.contains(query, ignoreCase = true) ||
                        it.abbreviation.equals(query.trim(), ignoreCase = true)
                }
                .take(40)

            when {
                loading -> Text("Loading teams…", color = GlowTokens.Ink.copy(alpha = 0.6f), fontSize = 12.sp)
                teams.isEmpty() -> Text("Couldn't load teams. Check your connection.", color = GlowTokens.accentText(Color(0xFFFCA5A5)), fontSize = 12.sp)
                else -> matches.forEach { team ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onUpdateSettings { s -> s.copy(favoriteTeams = s.favoriteTeams + team) } }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(hexColor(team.colorHex)))
                        Text(team.name, color = GlowTokens.Ink, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                        Text("+ Add", color = GlowTokens.accentText(Color(0xFF7DD3FC)), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private fun hexColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor("#" + hex.removePrefix("#")))
}.getOrDefault(Color(0xFF818CF8))
