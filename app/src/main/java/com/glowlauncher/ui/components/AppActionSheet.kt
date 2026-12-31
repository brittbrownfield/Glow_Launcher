package com.glowlauncher.ui.components

import com.glowlauncher.data.search.ShortcutResult
import com.glowlauncher.ui.theme.GlowTheme
import com.glowlauncher.ui.theme.GlowTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.model.AppEntry

@Composable
fun AppActionSheet(
    app: AppEntry,
    glowColor: Color,
    isPinnedHome: Boolean,
    isPinnedDock: Boolean,
    currentHomePage: Int?,
    rightPageCount: Int,
    onShortcut: (ShortcutResult) -> Unit,
    onPinHome: () -> Unit,
    onPinDock: () -> Unit,
    onMoveToPage: (Int) -> Unit,
    onChangeIcon: () -> Unit,
    onAppInfo: () -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val shortcuts = rememberAppShortcuts(app)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        // Wait for the shortcuts, so rows don't move under a finger.
        if (shortcuts != null) GlowOverlayPanel(
            glowColor = glowColor,
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(18.dp),
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .safeDrawingPadding()
                .padding(vertical = 16.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Text(
                text = app.label,
                color = GlowTokens.Ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            if (isPinnedHome || isPinnedDock) {
                Text(
                    text = "Tip: Hold and drag any icon to move it directly",
                    color = GlowTokens.Ink.copy(alpha = 0.62f),
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = GlowTokens.Ink.copy(alpha = 0.16f))
            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (shortcuts.isNotEmpty()) {
                    AppShortcutRows(shortcuts, accent = glowColor, onOpen = { onShortcut(it); onDismiss() })
                    HorizontalDivider(
                        color = GlowTokens.Ink.copy(alpha = 0.14f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                ActionMenuRow(
                    label = if (isPinnedHome) "Remove from Home" else "Pin to Home",
                    accent = glowColor,
                    onClick = { onPinHome(); onDismiss() }
                )
                ActionMenuRow(
                    label = if (isPinnedDock) "Remove from Dock" else "Pin to Dock",
                    accent = glowColor,
                    onClick = { onPinDock(); onDismiss() }
                )
                val totalPages = 1 + rightPageCount
                if (totalPages > 1) {
                    for (page in 0 until totalPages) {
                        if (page == currentHomePage) continue
                        val targetLabel = if (page == 0) "Move to Home (Page 1)" else "Move to Page ${page + 1}"
                        ActionMenuRow(
                            label = targetLabel,
                            accent = glowColor,
                            onClick = { onMoveToPage(page); onDismiss() }
                        )
                    }
                }
                HorizontalDivider(
                    color = GlowTokens.Ink.copy(alpha = 0.14f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                ActionMenuRow(
                    label = "Change icon",
                    accent = GlowTokens.Ink,
                    onClick = { onChangeIcon(); onDismiss() }
                )
                ActionMenuRow(
                    label = "App info",
                    accent = GlowTokens.Ink,
                    onClick = { onAppInfo(); onDismiss() }
                )
                ActionMenuRow(
                    label = "Uninstall",
                    accent = Color(0xFFF87171),
                    textColor = if (GlowTheme.isDay) Color(0xFFB91C1C) else Color(0xFFFCA5A5),
                    onClick = { onUninstall(); onDismiss() }
                )
            }
        }
    }
}

@Composable
private fun ActionMenuRow(
    label: String,
    accent: Color,
    textColor: Color = GlowTokens.Ink,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GlowTokens.Ink.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = "›",
            color = accent.copy(alpha = 0.85f),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
