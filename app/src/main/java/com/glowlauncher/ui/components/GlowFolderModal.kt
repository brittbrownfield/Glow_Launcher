package com.glowlauncher.ui.components

import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Check
import com.glowlauncher.ui.theme.GlowTokens
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowlauncher.data.search.ShortcutResult
import com.glowlauncher.domain.BrandGlowColors
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.AppFolder
import com.glowlauncher.ui.home.LauncherUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlowFolderModal(
    folder: AppFolder,
    uiState: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    onLaunchApp: (String) -> Unit,
    onRenameFolder: (String) -> Unit,
    onSetGlow: (Int?) -> Unit = {},
    onSetShape: (String) -> Unit = {},
    onRemoveAppFromFolder: (String, Boolean) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onShortcut: (AppEntry, ShortcutResult) -> Unit = { _, _ -> },
    onChangeIcon: (AppEntry) -> Unit = {},
    onDismiss: () -> Unit
) {
    val folderApps = remember(folder.appKeys, uiState.appsByKey) {
        folder.appKeys.mapNotNull { uiState.appsByKey[it] }
    }
    var editing by remember { mutableStateOf(false) }
    val glowColor = remember(folder.appKeys, uiState.glowColorsByKey, folder.glowColor) {
        val firstKey = folder.appKeys.firstOrNull()
        Color(folder.glowColor ?: firstKey?.let { uiState.glowColorsByKey[it] } ?: BrandGlowColors.DEFAULT_GLOW_ARGB)
    }

    var titleDraft by remember(folder.id, folder.name) { mutableStateOf(folder.name) }
    var selectedAppForAction by remember { mutableStateOf<AppEntry?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (titleDraft.trim() != folder.name) {
                        onRenameFolder(titleDraft)
                    }
                    onDismiss()
                }
            )
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        GlowOverlayPanel(
            glowColor = glowColor,
            cornerRadius = 28.dp,
            contentPadding = PaddingValues(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            // Title, with a pencil that reveals rename + glow + shape.
            Box(
                modifier = Modifier.fillMaxWidth().height(44.dp),
                contentAlignment = Alignment.Center
            ) {
                if (editing) {
                    BasicTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it.take(24) },
                        singleLine = true,
                        cursorBrush = SolidColor(glowColor),
                        textStyle = TextStyle(
                            color = GlowTokens.Ink,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = { onRenameFolder(titleDraft); editing = false }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 48.dp, start = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(GlowTokens.Ink.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                } else {
                    Text(
                        folder.name,
                        color = GlowTokens.Ink,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 48.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (editing) glowColor.copy(alpha = 0.35f) else GlowTokens.Ink.copy(alpha = 0.08f))
                        .clickable {
                            if (editing && titleDraft.isNotBlank() && titleDraft != folder.name) onRenameFolder(titleDraft)
                            editing = !editing
                        },
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = if (editing) androidx.compose.material.icons.Icons.Rounded.Check
                            else androidx.compose.material.icons.Icons.Rounded.Edit,
                        contentDescription = if (editing) "Done" else "Edit folder",
                        tint = GlowTokens.Ink.copy(alpha = 0.8f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(visible = editing) {
            Column {
            Spacer(Modifier.height(10.dp))

            // Folder glow: Auto follows the first app; or pick a neon.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val auto = folder.glowColor == null
                Text(
                    "Auto",
                    color = if (auto) GlowTokens.InkInverse else GlowTokens.Ink,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (auto) GlowTokens.Ink else GlowTokens.Ink.copy(alpha = 0.12f))
                        .clickable { onSetGlow(null) }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                )
                FolderGlowChoices.forEach { argb ->
                    val selected = folder.glowColor == argb
                    Box(
                        modifier = Modifier
                            .size(if (selected) 24.dp else 20.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(if (selected) 2.dp else 0.dp, GlowTokens.Ink, CircleShape)
                            .clickable { onSetGlow(argb) }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            // Folder shape
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("rounded", "squircle", "circle", "square").forEach { shape ->
                    val selected = folder.shape == shape
                    val sShape = RoundedCornerShape(percent = (folderCornerFraction(shape) * 100).toInt())
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(sShape)
                            .background(if (selected) glowColor.copy(alpha = 0.45f) else GlowTokens.Ink.copy(alpha = 0.10f))
                            .border(if (selected) 2.dp else 1.dp, if (selected) GlowTokens.Ink else GlowTokens.Ink.copy(alpha = 0.3f), sShape)
                            .clickable { onSetShape(shape) }
                    )
                }
            }

            }
            }

            // The grid clips its children, so give the icon halos room inside it
            // instead of letting the top row's glow get sliced off.
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(top = 16.dp, bottom = 12.dp, start = 2.dp, end = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 90.dp, max = 350.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = folderApps,
                    key = { "folder_app_${it.key}" }
                ) { app ->
                    val appGlow = Color(
                        uiState.glowColorsByKey[app.key] ?: BrandGlowColors.DEFAULT_GLOW_ARGB
                    )
                    GlowAppTile(
                        app = app,
                        iconBitmap = iconProvider(app.key),
                        glowColor = appGlow,
                        intensity = uiState.settings.haloIntensity,
                        unreadCount = uiState.unreadCountsByPackage[app.packageName] ?: 0,
                        unreadBoostEnabled = uiState.settings.unreadBoostEnabled,
                        isFlaring = selectedAppForAction?.key == app.key,
                        showLabel = true,
                        showPinDot = false,
                        iconSize = 54.dp,
                        onClick = {
                            onDismiss()
                            onLaunchApp(app.key)
                        },
                        onLongClick = { selectedAppForAction = app }
                    )
                }
            }

            selectedAppForAction?.let { chosen ->
                val shortcuts = rememberAppShortcuts(chosen)
                Spacer(Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(GlowTokens.Ink.copy(alpha = 0.10f))
                        .border(1.dp, GlowTokens.Ink.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = chosen.label,
                        color = GlowTokens.Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!shortcuts.isNullOrEmpty()) {
                        AppShortcutRows(shortcuts, accent = glowColor, onOpen = { onShortcut(chosen, it) })
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Move to Home",
                            color = GlowTokens.Ink,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(glowColor.copy(alpha = 0.32f))
                                .clickable {
                                    onRemoveAppFromFolder(chosen.key, true)
                                    selectedAppForAction = null
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        Text(
                            text = "Remove",
                            color = GlowTokens.Ink,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GlowTokens.Ink.copy(alpha = 0.14f))
                                .clickable {
                                    onRemoveAppFromFolder(chosen.key, false)
                                    selectedAppForAction = null
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        Text(
                            text = "Change icon",
                            color = GlowTokens.Ink,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GlowTokens.Ink.copy(alpha = 0.14f))
                                .clickable { onChangeIcon(chosen) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        Text(
                            text = "App Info",
                            color = GlowTokens.Ink.copy(alpha = 0.85f),
                            fontSize = 11.5.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GlowTokens.Ink.copy(alpha = 0.10f))
                                .clickable {
                                    onDismiss()
                                    onOpenAppInfo(chosen.packageName)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

private val FolderGlowChoices: List<Int> = listOf(
    0xFF38BDF8.toInt(), // sky
    0xFF818CF8.toInt(), // indigo
    0xFFC084FC.toInt(), // violet
    0xFFF472B6.toInt(), // pink
    0xFFF43F5E.toInt(), // red
    0xFFFB923C.toInt(), // orange
    0xFFFACC15.toInt(), // gold
    0xFF4ADE80.toInt(), // green
    0xFF2DD4BF.toInt()  // teal
)
