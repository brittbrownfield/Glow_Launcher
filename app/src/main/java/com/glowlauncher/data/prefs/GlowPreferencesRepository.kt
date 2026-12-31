package com.glowlauncher.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.LaunchRecord
import com.glowlauncher.model.plusHour
import com.glowlauncher.model.LauncherLayoutState
import com.glowlauncher.model.WeatherSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.glowDataStore: DataStore<Preferences> by preferencesDataStore(name = "glow_launcher_prefs")

object GlowPreferencesSerializer {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeSettings(settings: GlowSettings): String = json.encodeToString(settings)

    fun decodeSettings(raw: String?): GlowSettings {
        if (raw.isNullOrBlank()) return GlowSettings()
        return runCatching { json.decodeFromString<GlowSettings>(raw) }.getOrDefault(GlowSettings())
    }

    fun encodeLayout(layout: LauncherLayoutState): String = json.encodeToString(layout)

    fun decodeLayout(raw: String?): LauncherLayoutState {
        if (raw.isNullOrBlank()) return LauncherLayoutState()
        return runCatching { json.decodeFromString<LauncherLayoutState>(raw) }
            .getOrDefault(LauncherLayoutState())
    }

    fun encodeLaunchRecords(records: Map<String, LaunchRecord>): String = json.encodeToString(records)

    fun decodeLaunchRecords(raw: String?): Map<String, LaunchRecord> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, LaunchRecord>>(raw) }
            .getOrDefault(emptyMap())
    }

    fun encodeWeather(snapshot: WeatherSnapshot): String = json.encodeToString(snapshot)

    fun decodeWeather(raw: String?): WeatherSnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<WeatherSnapshot>(raw) }.getOrNull()
    }
}

interface GlowPreferencesStore {
    val settingsFlow: Flow<GlowSettings>
    val layoutFlow: Flow<LauncherLayoutState>
    val launchRecordsFlow: Flow<Map<String, LaunchRecord>>
    suspend fun updateSettings(transform: (GlowSettings) -> GlowSettings): GlowSettings
    suspend fun updateLayout(transform: (LauncherLayoutState) -> LauncherLayoutState): LauncherLayoutState
    suspend fun saveLayout(layout: LauncherLayoutState)
    suspend fun recordLaunch(appKey: String, nowMs: Long)
    suspend fun hasCompletedInitialSeed(): Boolean
    suspend fun markInitialSeedComplete()
    suspend fun loadCachedWeather(): WeatherSnapshot?
    suspend fun saveCachedWeather(snapshot: WeatherSnapshot)

    /** True until someone finishes or skips the walkthrough. */
    val setupNeededFlow: Flow<Boolean> get() = flowOf(false)
    suspend fun markSetupDone() = Unit

    /** Swaps in a whole setup at once, so no one sees half of it. */
    suspend fun replaceSetup(settings: GlowSettings, layout: LauncherLayoutState)
}

class GlowPreferencesRepository(context: Context) : GlowPreferencesStore {

    private val dataStore = context.applicationContext.glowDataStore

    private object Keys {
        val SETTINGS = stringPreferencesKey("glow_settings_json")
        val LAYOUT = stringPreferencesKey("glow_layout_json")
        val LAUNCH_RECORDS = stringPreferencesKey("glow_launch_records_json")
        val INITIAL_SEED_DONE = booleanPreferencesKey("glow_initial_seed_done")
        val SETUP_DONE = booleanPreferencesKey("glow_setup_done")
        val CACHED_WEATHER = stringPreferencesKey("glow_cached_weather_json")
    }

    override val settingsFlow: Flow<GlowSettings> = dataStore.data.map { prefs ->
        GlowPreferencesSerializer.decodeSettings(prefs[Keys.SETTINGS])
    }

    override val layoutFlow: Flow<LauncherLayoutState> = dataStore.data.map { prefs ->
        GlowPreferencesSerializer.decodeLayout(prefs[Keys.LAYOUT])
    }

    override val launchRecordsFlow: Flow<Map<String, LaunchRecord>> = dataStore.data.map { prefs ->
        GlowPreferencesSerializer.decodeLaunchRecords(prefs[Keys.LAUNCH_RECORDS])
    }

    override suspend fun updateSettings(transform: (GlowSettings) -> GlowSettings): GlowSettings {
        var result = GlowSettings()
        dataStore.edit { prefs ->
            val current = GlowPreferencesSerializer.decodeSettings(prefs[Keys.SETTINGS])
            result = transform(current)
            prefs[Keys.SETTINGS] = GlowPreferencesSerializer.encodeSettings(result)
        }
        return result
    }

    override suspend fun updateLayout(
        transform: (LauncherLayoutState) -> LauncherLayoutState
    ): LauncherLayoutState {
        var result = LauncherLayoutState()
        dataStore.edit { prefs ->
            val current = GlowPreferencesSerializer.decodeLayout(prefs[Keys.LAYOUT])
            result = transform(current)
            prefs[Keys.LAYOUT] = GlowPreferencesSerializer.encodeLayout(result)
        }
        return result
    }

    override suspend fun saveLayout(layout: LauncherLayoutState) {
        dataStore.edit { prefs ->
            prefs[Keys.LAYOUT] = GlowPreferencesSerializer.encodeLayout(layout)
        }
    }

    override suspend fun recordLaunch(appKey: String, nowMs: Long) {
        dataStore.edit { prefs ->
            val current = GlowPreferencesSerializer.decodeLaunchRecords(prefs[Keys.LAUNCH_RECORDS]).toMutableMap()
            val prev = current[appKey]
            val hour = java.time.Instant.ofEpochMilli(nowMs).atZone(java.time.ZoneId.systemDefault()).hour
            current[appKey] = LaunchRecord(
                lastLaunchedMs = nowMs,
                launchCount = (prev?.launchCount ?: 0) + 1,
                hourCounts = (prev?.hourCounts ?: emptyList()).plusHour(hour)
            )
            prefs[Keys.LAUNCH_RECORDS] = GlowPreferencesSerializer.encodeLaunchRecords(current)
        }
    }

    override suspend fun hasCompletedInitialSeed(): Boolean {
        return dataStore.data.first()[Keys.INITIAL_SEED_DONE] ?: false
    }

    override suspend fun markInitialSeedComplete() {
        dataStore.edit { prefs ->
            prefs[Keys.INITIAL_SEED_DONE] = true
            if (prefs[Keys.SETUP_DONE] == null) prefs[Keys.SETUP_DONE] = false
        }
    }

    // Installs from before the walkthrough have their home screen but no mark, and don't need it.
    override val setupNeededFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        !(prefs[Keys.SETUP_DONE] ?: prefs[Keys.INITIAL_SEED_DONE] ?: false)
    }

    override suspend fun markSetupDone() {
        dataStore.edit { prefs -> prefs[Keys.SETUP_DONE] = true }
    }

    override suspend fun replaceSetup(settings: GlowSettings, layout: LauncherLayoutState) {
        dataStore.edit { prefs ->
            prefs[Keys.SETTINGS] = GlowPreferencesSerializer.encodeSettings(settings)
            prefs[Keys.LAYOUT] = GlowPreferencesSerializer.encodeLayout(layout)
            prefs[Keys.INITIAL_SEED_DONE] = true
        }
    }

    override suspend fun loadCachedWeather(): WeatherSnapshot? {
        return GlowPreferencesSerializer.decodeWeather(dataStore.data.first()[Keys.CACHED_WEATHER])
    }

    override suspend fun saveCachedWeather(snapshot: WeatherSnapshot) {
        dataStore.edit { prefs ->
            prefs[Keys.CACHED_WEATHER] = GlowPreferencesSerializer.encodeWeather(snapshot)
        }
    }
}
