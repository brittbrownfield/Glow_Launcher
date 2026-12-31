package com.glowlauncher.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.glowlauncher.data.apps.IconArt
import com.glowlauncher.data.apps.IconPack
import com.glowlauncher.data.apps.IconPackInfo
import com.glowlauncher.data.apps.IconPacks
import com.glowlauncher.domain.IconNames
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.IconChoice
import com.glowlauncher.model.IconRef
import com.glowlauncher.model.IconStyle
import com.glowlauncher.model.iconStyle
import com.glowlauncher.ui.components.GlowOverlayPanel
import com.glowlauncher.ui.home.GlowGlyph
import com.glowlauncher.ui.home.LauncherUiState
import com.glowlauncher.ui.theme.GlowTheme
import com.glowlauncher.ui.theme.GlowTokens
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val ICON_PACKS = "look/icons"
private const val PREVIEW_ICONS = 5

@Composable
internal fun iconPackSummary(packageName: String): String {
    val context = LocalContext.current
    when (packageName) {
        IconStyle.AUTO -> return "Automatic"
        IconStyle.NORMAL -> return "Normal"
        IconStyle.DARK -> return "Dark"
    }
    return remember(packageName) {
        runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault("Not installed")
    }
}

/** Installed packs, read again on return from the Play Store. Null until known. */
@Composable
private fun rememberIconPacks(): List<IconPackInfo>? {
    val context = LocalContext.current
    var visits by remember { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) {
        visits++
        onPauseOrDispose {}
    }
    val packs by produceState<List<IconPackInfo>?>(null, visits) { value = withContext(Dispatchers.IO) { IconPacks.installed(context) } }
    return packs
}

private fun findIconPacks(context: Context) {
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    open("market://search?q=icon%20pack&c=apps").onFailure { open("https://play.google.com/store/search?q=icon%20pack&c=apps") }
}

private class PackPreview(val icons: List<ImageBitmap>, val covered: Int)

/** [style] is an [IconStyle] or a pack; Automatic shows what it is right now. */
private fun preview(context: Context, style: String, night: Boolean, apps: List<AppEntry>, sample: List<AppEntry>): PackPreview {
    val pm = context.packageManager
    val dark = style == IconStyle.DARK || (style == IconStyle.AUTO && night)
    val opened = style.takeIf(IconStyle::isPack)?.let { IconPacks.open(context, it, apps.mapTo(HashSet()) { a -> a.packageName }) }
    val perPackage = apps.groupingBy { it.packageName }.eachCount()
    val day = LocalDate.now().dayOfMonth
    val icons = sample.mapNotNull { app ->
        fun own() = runCatching { pm.getActivityIcon(ComponentName(app.packageName, app.activityName)) }.getOrNull()
        runCatching {
            if (dark) own()?.let { IconArt.dark(it) }
            else opened?.iconFor(app.key, perPackage[app.packageName] == 1, day, ::own)?.icon ?: own()?.let { IconArt.raster(it, IconArt.SIZE) }
        }.getOrNull()?.asImageBitmap()
    }
    val covered = opened?.let { p -> apps.count { p.filter.picturesFor(it.key, perPackage[it.packageName] == 1, day).isNotEmpty() } } ?: 0
    return PackPreview(icons, covered)
}

@Composable
internal fun IconPackPage(uiState: LauncherUiState, onUpdateSettings: ((GlowSettings) -> GlowSettings) -> Unit) {
    val context = LocalContext.current
    val settings = uiState.settings
    val packs = rememberIconPacks()
    // What's on Home shows best what a pack would change.
    val sample = remember(uiState.allApps, uiState.layout) {
        val keys = uiState.layout.dockSlots.sortedBy { it.index }.map { it.appKey } + uiState.layout.gridSlots.map { it.appKey }
        (keys.mapNotNull { uiState.appsByKey[it] } + uiState.allApps).distinctBy { it.key }.take(PREVIEW_ICONS)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Changes the icons everywhere in Glow. Dark puts each app's logo on black.",
            color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 12.sp
        )
        val styles = listOf(
            Triple(IconStyle.AUTO, "Automatic", "Dark in dark mode, normal in light mode"),
            Triple(IconStyle.NORMAL, "Normal", null),
            Triple(IconStyle.DARK, "Dark", null)
        ) + packs.orEmpty().map { Triple(it.packageName, it.label, null) }
        styles.forEach { (style, title, note) ->
            PackCard(title, style, note, settings.iconStyle == style, uiState.allApps, sample) { onUpdateSettings { it.copy(iconPack = style) } }
        }
        if (packs != null && IconStyle.isPack(settings.iconStyle) && packs.none { it.packageName == settings.iconStyle }) {
            Text(
                "The pack you picked isn't installed, so apps show their own icons. Install it again and it comes back.",
                color = GlowTokens.Ink.copy(alpha = 0.75f), fontSize = 12.5.sp
            )
        }
        PageRow(GlowGlyph.Save, Color(0xFF34D399), "Get icon packs", "Look for them in the Play Store") { findIconPacks(context) }

        val own = settings.iconOverrides.keys.count { it in uiState.appsByKey }
        if (own > 0) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(GlowTokens.Ink.copy(alpha = 0.08f)).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (own == 1) "1 app has its own choice" else "$own apps have their own choice", color = GlowTokens.Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(
                    "Reset", color = GlowTokens.accentText(Color(0xFF38BDF8)), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).clickable { onUpdateSettings { it.copy(iconOverrides = emptyMap()) } }.padding(8.dp)
                )
            }
        }
        Text("To change one app, hold its icon and tap Change icon.", color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 12.sp)
    }
}

@Composable
private fun PackCard(title: String, style: String, note: String?, selected: Boolean, apps: List<AppEntry>, sample: List<AppEntry>, onClick: () -> Unit) {
    val context = LocalContext.current
    val night = !GlowTheme.isDay
    val shown by produceState<PackPreview?>(null, style, night, apps, sample) { value = withContext(Dispatchers.Default) { preview(context, style, night, apps, sample) } }
    val edge = RoundedCornerShape(16.dp)
    val accent = Color(0xFF38BDF8)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(edge)
            .background(if (selected) accent.copy(alpha = 0.18f) else GlowTokens.Ink.copy(alpha = 0.06f))
            .border(if (selected) 1.5.dp else 1.dp, if (selected) accent else GlowTokens.Ink.copy(alpha = 0.10f), edge)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = GlowTokens.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (selected) Text("✓", color = GlowTokens.accentText(accent), fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            shown?.icons?.forEach { Image(it, contentDescription = null, modifier = Modifier.size(44.dp).clip(CircleShape)) }
        }
        val line = if (IconStyle.isPack(style)) shown?.let { "Has icons for ${it.covered} of your ${apps.size} apps" } ?: "Checking your apps…" else note
        if (line != null) Text(
            line,
            color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 12.sp
        )
    }
}

/** Picks one app's icon. [onPick] gets an [IconRef], [IconRef.OWN], [IconChoice.DARK], or null to follow the rest. */
@Composable
fun IconPickerOverlay(
    app: AppEntry,
    glowColor: Color,
    settings: GlowSettings,
    currentIcon: ImageBitmap?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val packs = rememberIconPacks()
    val override = settings.iconOverrides[app.key]
    var browsing by remember { mutableStateOf(override?.let(IconRef::parse)?.pack ?: settings.iconStyle) }
    val shownPack = packs?.let { all -> all.firstOrNull { it.packageName == browsing } ?: all.firstOrNull() }?.packageName
    var query by remember { mutableStateOf("") }
    val pack by produceState<Pair<IconPack, List<String>>?>(null, shownPack) {
        value = null
        value = shownPack?.let { name -> withContext(Dispatchers.IO) { IconPacks.open(context, name, emptySet())?.let { it to it.pictures() } } }
    }
    val names = remember(pack, query) { pack?.let { IconNames.arrange(it.second, query, app.label) } }
    val drawn = remember { LruCache<String, ImageBitmap>(300) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .pointerInput(Unit) { detectTapGestures {} }
            .systemBarsPadding()
            .imePadding()
            .padding(GlowTokens.OverlayInset)
    ) {
        GlowOverlayPanel(glowColor = glowColor, contentPadding = PaddingValues(18.dp), modifier = Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (currentIcon != null) Image(currentIcon, contentDescription = null, modifier = Modifier.size(40.dp).clip(CircleShape))
                Text(app.label, color = GlowTokens.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    "Done", color = GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(GlowTokens.Ink.copy(alpha = 0.16f)).clickable(onClick = onDismiss).padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val style = settings.iconStyle
                // The style everything uses is "no choice of its own", so it isn't offered twice.
                if (style == IconStyle.AUTO || IconStyle.isPack(style)) {
                    Choice(if (style == IconStyle.AUTO) "Automatic" else "Match pack", override == null, Modifier.weight(1f)) { onPick(null) }
                }
                Choice("Normal", override == IconRef.OWN || (override == null && style == IconStyle.NORMAL), Modifier.weight(1f)) { onPick(IconRef.OWN.takeIf { style != IconStyle.NORMAL }) }
                Choice("Dark", override == IconChoice.DARK || (override == null && style == IconStyle.DARK), Modifier.weight(1f)) { onPick(IconChoice.DARK.takeIf { style != IconStyle.DARK }) }
            }
            Spacer(Modifier.height(12.dp))
            if (packs != null && packs.isEmpty()) {
                Text("You don't have any icon packs yet. Get one from the Play Store, then come back and pick any icon in it.", color = GlowTokens.Ink.copy(alpha = 0.75f), fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                PageRow(GlowGlyph.Save, Color(0xFF34D399), "Get icon packs", "Look for them in the Play Store") { findIconPacks(context) }
                return@GlowOverlayPanel
            }
            if (packs != null && packs.size > 1) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    packs.forEach { Choice(it.label, it.packageName == shownPack) { browsing = it.packageName } }
                }
                Spacer(Modifier.height(12.dp))
            }
            val edge = RoundedCornerShape(14.dp)
            Box(
                Modifier.fillMaxWidth().clip(edge).background(GlowTokens.Ink.copy(alpha = 0.12f))
                    .border(1.dp, GlowTokens.Ink.copy(alpha = 0.3f), edge).padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (query.isEmpty()) Text("Search icons…", color = GlowTokens.Ink.copy(alpha = 0.5f), fontSize = 14.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    cursorBrush = SolidColor(Color(0xFF38BDF8)),
                    textStyle = TextStyle(color = GlowTokens.Ink, fontSize = 14.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(12.dp))
            if (names?.isEmpty() == true) Text("No icons found", color = GlowTokens.Ink.copy(alpha = 0.62f), fontSize = 13.sp)
            LazyVerticalGrid(
                GridCells.Fixed(5),
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val source = pack?.first ?: return@LazyVerticalGrid
                items(names.orEmpty(), key = { it }) { name ->
                    val ref = IconRef(source.packageName, name).toString()
                    val icon by produceState(drawn.get(ref), ref) {
                        if (value == null) value = withContext(Dispatchers.Default) {
                            runCatching { source.picture(name)?.let { IconArt.fit(it, 132) }?.asImageBitmap() }.getOrNull()
                        }?.also { drawn.put(ref, it) }
                    }
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .clickable { onPick(ref) }
                            .semantics { contentDescription = IconNames.words(name) }
                            .then(if (override == ref) Modifier.border(2.dp, glowColor, CircleShape) else Modifier)
                            .padding(5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val shown = icon
                        if (shown != null) Image(shown, contentDescription = null, modifier = Modifier.size(48.dp))
                        else Box(Modifier.size(48.dp).background(GlowTokens.Ink.copy(alpha = 0.08f), CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(CircleShape)
            .background(if (selected) GlowTokens.Ink else GlowTokens.Ink.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) GlowTokens.InkInverse else GlowTokens.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
