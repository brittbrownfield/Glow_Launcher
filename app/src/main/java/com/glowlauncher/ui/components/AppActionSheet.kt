package com.glowlauncher.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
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
    onPinHome: () -> Unit,
    onPinDock: () -> Unit,
    onStartSwap: (() -> Unit)?,
    onMoveToPage: (Int) -> Unit,
    onAppInfo: () -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        GlowOverlayPanel(
            glowColor = glowColor,
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(18.dp),
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Text(
                text = app.label,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = app.packageName,
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 11.sp
            )
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
            Spacer(Modifier.height(8.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                if (onStartSwap != null) {
                    ActionMenuRow(
                        label = "Swap position on grid",
                        accent = glowColor,
                        onClick = { onStartSwap(); onDismiss() }
                    )
                }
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
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                ActionMenuRow(
                    label = "App info",
                    accent = Color.White,
                    onClick = { onAppInfo(); onDismiss() }
                )
                ActionMenuRow(
                    label = "Uninstall",
                    accent = Color(0xFFF87171),
                    textColor = Color(0xFFFCA5A5),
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
    textColor: Color = Color.White,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.08f))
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
