package com.glowlauncher.ui.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.glowlauncher.domain.BackupCodec
import com.glowlauncher.domain.GlowBackup
import com.glowlauncher.domain.PrivacyPolicy
import com.glowlauncher.ui.home.GlowGlyph
import com.glowlauncher.ui.setup.GlowAsk
import com.glowlauncher.ui.setup.Note
import com.glowlauncher.ui.setup.PageHeading
import com.glowlauncher.ui.theme.GlowTokens
import java.text.DateFormat
import java.util.Date

@Composable
internal fun BackupPage(onSave: () -> Unit, onRestore: () -> Unit) {
    PageRow(GlowGlyph.Save, Color(0xFF34D399), "Save a backup", "Choose where to keep the file", onSave)
    PageRow(GlowGlyph.Restore, Color(0xFF38BDF8), "Restore a backup", "Pick a file you saved before", onRestore)
    Note("What's in it", "Your home screen, dock, folders and every Glow setting, including your city, teams and news topics.")
    Note(
        "What's not",
        "Notifications, contacts and calendar are never saved. Permissions have to be turned on again on a new phone, and some widgets may need adding again."
    )
    Note("Tip", "Save it to Google Drive and it'll be there if you change phones or reinstall Glow.")
}

/** Restoring replaces the whole setup, so it says what's in the file and asks first. */
@Composable
fun RestoreAsk(backup: GlowBackup, onRestore: () -> Unit, onDismiss: () -> Unit) {
    val glow = Color(0xFF38BDF8)
    GlowAsk(glow, "Restore", "Cancel", onRestore, onDismiss) {
        PageHeading(GlowGlyph.Restore, glow, "Restore this backup?")
        Note(
            "Saved " + DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT).format(Date(backup.savedAtMs)),
            BackupCodec.summary(backup.layout)
        )
        Text(
            "It replaces your home screen and Glow settings. If you want to keep the ones you have now, save a backup first.",
            color = GlowTokens.Ink.copy(alpha = 0.8f), fontSize = 14.sp, lineHeight = 19.sp
        )
    }
}

@Composable
internal fun PrivacyPage() {
    Text("Last updated ${PrivacyPolicy.UPDATED}", color = GlowTokens.Ink.copy(alpha = 0.6f), fontSize = 12.sp)
    PrivacyPolicy.sections.forEach { section ->
        Text(section.title, color = GlowTokens.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(section.body, color = GlowTokens.Ink.copy(alpha = 0.78f), fontSize = 13.sp, lineHeight = 19.sp)
    }
    Note("Credits", "Weather data by Open-Meteo.com. Glow isn't affiliated with ESPN, Google or the teams and apps it shows.")
}
