package com.glowlauncher.ui.drawer

import com.glowlauncher.ui.theme.GlowTokens
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.data.calendar.CalendarEvent
import com.glowlauncher.data.search.ContactResult
import com.glowlauncher.data.search.SettingsEntry
import com.glowlauncher.data.search.ShortcutResult
import com.glowlauncher.domain.QuickAnswers

/** Everything the drawer search found beyond app names. */
data class DeviceResults(
    val query: String = "",
    val answer: QuickAnswers.Answer? = null,
    val shortcuts: List<ShortcutResult> = emptyList(),
    val contacts: List<ContactResult> = emptyList(),
    val settings: List<SettingsEntry> = emptyList()
)

/** Quick match helper used for Catch Up, news and calendar titles. */
fun textMatches(text: String, query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.length < 3) return false
    val t = text.lowercase()
    return t.contains(q)
}

@Composable
internal fun SearchSectionLabel(text: String) {
    Text(
        text = text,
        color = GlowTokens.Ink.copy(alpha = 0.58f),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
internal fun AnswerCard(answer: QuickAnswers.Answer, accent: Color, context: Context) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .clickable {
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(ClipData.newPlainText("Answer", answer.result))
                Toast.makeText(context, "Copied ${answer.result}", Toast.LENGTH_SHORT).show()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(answer.expression, color = GlowTokens.Ink.copy(alpha = 0.65f), fontSize = 12.sp)
        Text("= ${answer.result}", color = GlowTokens.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Tap to copy", color = GlowTokens.Ink.copy(alpha = 0.45f), fontSize = 10.5.sp)
    }
}

/** One full-width result row: icon or glyph, title, subtitle, optional trailing buttons. */
@Composable
internal fun SearchRow(
    title: String,
    subtitle: String?,
    icon: ImageBitmap? = null,
    glyph: String? = null,
    glyphColor: Color = Color(0xFF38BDF8),
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GlowTokens.Ink.copy(alpha = 0.07f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (icon == null) glyphColor.copy(alpha = 0.22f) else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) {
                Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(36.dp).clip(CircleShape))
            } else {
                Text(glyph ?: "•", color = GlowTokens.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = GlowTokens.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = GlowTokens.Ink.copy(alpha = 0.58f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun RowButton(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = GlowTokens.Ink,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.30f))
            .border(1.dp, color.copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    )
}

internal fun initials(name: String): String =
    name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }

internal fun eventColor(e: CalendarEvent): Color =
    if (e.colorArgb != 0) Color(e.colorArgb or 0xFF000000.toInt()) else Color(0xFF38BDF8)
