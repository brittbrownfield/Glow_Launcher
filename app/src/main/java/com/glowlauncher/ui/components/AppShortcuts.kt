package com.glowlauncher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.data.search.DeviceSearch
import com.glowlauncher.data.search.ShortcutResult
import com.glowlauncher.model.AppEntry
import com.glowlauncher.ui.theme.GlowTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppShortcut(val shortcut: ShortcutResult, val icon: ImageBitmap?)

/** The shortcuts [app] offers, or null while they're being read. Empty unless Glow is the default Home. */
@Composable
fun rememberAppShortcuts(app: AppEntry): List<AppShortcut>? {
    val context = LocalContext.current
    return key(app.key) {
        val found by produceState<List<AppShortcut>?>(null) {
            value = withContext(Dispatchers.IO) {
                DeviceSearch.appShortcuts(context, app).map { AppShortcut(it, DeviceSearch.shortcutIcon(context, it)) }
            }
        }
        found
    }
}

@Composable
fun AppShortcutRows(shortcuts: List<AppShortcut>, accent: Color, onOpen: (ShortcutResult) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shortcuts.forEach { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.18f))
                    .clickable { onOpen(item.shortcut) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.icon != null) {
                    Image(item.icon, contentDescription = null, modifier = Modifier.size(28.dp).clip(CircleShape))
                } else {
                    Box(Modifier.size(28.dp).background(accent.copy(alpha = 0.4f), CircleShape))
                }
                Text(
                    text = item.shortcut.label,
                    color = GlowTokens.Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
