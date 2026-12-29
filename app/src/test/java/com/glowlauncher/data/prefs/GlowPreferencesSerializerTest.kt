package com.glowlauncher.data.prefs

import com.glowlauncher.model.DockSlot
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.GridSlot
import com.glowlauncher.model.HaloIntensity
import com.glowlauncher.model.LaunchRecord
import com.glowlauncher.model.LauncherLayoutState
import com.glowlauncher.model.TempUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class GlowPreferencesSerializerTest {

    @Test
    fun roundTripsSettingsLayoutAndLaunchRecords() {
        val settings = GlowSettings(
            haloIntensity = HaloIntensity.MEDIUM,
            unreadBoostEnabled = false,
            frostedDockPill = false,
            frostedGridTray = true,
            dockSlotCount = 5,
            showDockLabels = true,
            rightPageCount = 2,
            showPage2WeatherCard = false,
            useAutoLocation = false,
            manualCity = "Seattle",
            manualLat = 47.6062,
            manualLon = -122.3321,
            tempUnit = TempUnit.CELSIUS
        )
        val decodedSettings = GlowPreferencesSerializer.decodeSettings(
            GlowPreferencesSerializer.encodeSettings(settings)
        )
        assertEquals(settings, decodedSettings)

        val layout = LauncherLayoutState(
            gridSlots = listOf(
                GridSlot(page = 0, col = 2, row = 3, spanX = 1, spanY = 1, appKey = "com.spotify.music/Main"),
                GridSlot(page = 1, col = 0, row = 1, spanX = 2, spanY = 2, appKey = "com.hulu.plus/Main")
            ),
            dockSlots = listOf(DockSlot(index = 0, appKey = "com.google.android.dialer/Main"))
        )
        val decodedLayout = GlowPreferencesSerializer.decodeLayout(
            GlowPreferencesSerializer.encodeLayout(layout)
        )
        assertEquals(layout, decodedLayout)

        val records = mapOf(
            "com.spotify.music/Main" to LaunchRecord(lastLaunchedMs = 123456789L, launchCount = 12)
        )
        val decodedRecords = GlowPreferencesSerializer.decodeLaunchRecords(
            GlowPreferencesSerializer.encodeLaunchRecords(records)
        )
        assertEquals(records, decodedRecords)
    }

    @Test
    fun corruptOrBlankJsonFallsBackSafelyToDefaults() {
        assertEquals(GlowSettings(), GlowPreferencesSerializer.decodeSettings(""))
        assertEquals(GlowSettings(), GlowPreferencesSerializer.decodeSettings("{not valid json"))
        assertEquals(LauncherLayoutState(), GlowPreferencesSerializer.decodeLayout("{corrupt"))
        assertEquals(emptyMap<String, LaunchRecord>(), GlowPreferencesSerializer.decodeLaunchRecords("[]"))
    }

    @Test
    fun decodesWave1LegacyJsonWithWave2Defaults() {
        val legacySettingsJson = """
            {"haloIntensity":"SUBTLE","unreadBoostEnabled":true,"frostedDockPill":true,"frostedGridTray":false,"dockSlotCount":4,"showDockLabels":false,"rightPageCount":1,"showPage2WeatherCard":true}
        """.trimIndent()
        val decodedSettings = GlowPreferencesSerializer.decodeSettings(legacySettingsJson)
        assertEquals(true, decodedSettings.catchUpEnabled)
        assertEquals(true, decodedSettings.rssFeeds.isNotEmpty())
        assertEquals(1, decodedSettings.rightPageCount)

        val legacyLayoutJson = """
            {"gridSlots":[{"page":0,"col":0,"row":0,"appKey":"com.spotify.music/Main"}],"dockSlots":[{"index":0,"appKey":"com.google.android.dialer/Main"}]}
        """.trimIndent()
        val decodedLayout = GlowPreferencesSerializer.decodeLayout(legacyLayoutJson)
        assertEquals(1, decodedLayout.gridSlots.size)
        assertEquals(1, decodedLayout.dockSlots.size)
        assertEquals(emptyList<com.glowlauncher.model.AppFolder>(), decodedLayout.folders)
        assertEquals(emptyList<com.glowlauncher.model.WidgetSlot>(), decodedLayout.widgets)
    }
}
