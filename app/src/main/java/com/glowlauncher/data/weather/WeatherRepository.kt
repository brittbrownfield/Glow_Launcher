package com.glowlauncher.data.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.glowlauncher.data.prefs.GlowPreferencesStore
import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.WeatherUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

interface WeatherSource {
    val weatherFlow: StateFlow<WeatherUiState>
    suspend fun refreshIfStale(settings: GlowSettings, force: Boolean = false)
    suspend fun searchCity(query: String): Result<List<CityMatch>>
}

class WeatherRepository(
    context: Context,
    private val prefsStore: GlowPreferencesStore
) : WeatherSource {

    private val appContext = context.applicationContext
    private val _weatherFlow = MutableStateFlow(WeatherUiState())
    override val weatherFlow: StateFlow<WeatherUiState> = _weatherFlow.asStateFlow()

    private val generation = AtomicLong(0L)
    private var loadedFromDisk = false

    override suspend fun refreshIfStale(settings: GlowSettings, force: Boolean) {
        if (!loadedFromDisk) {
            loadedFromDisk = true
            prefsStore.loadCachedWeather()?.let { persisted ->
                if (_weatherFlow.value.snapshot == null) {
                    _weatherFlow.value = WeatherUiState(snapshot = persisted)
                }
            }
        }

        val current = _weatherFlow.value
        val now = System.currentTimeMillis()
        val cached = current.snapshot
        if (!force && cached != null && (now - cached.fetchedAtMs) < CACHE_TTL_MS) {
            return
        }

        val requestGen = generation.incrementAndGet()
        val coords = resolveCoordinates(settings)
        if (requestGen != generation.get()) return

        if (coords == null) {
            _weatherFlow.value = current.copy(
                isLoading = false,
                errorMessage = if (cached == null) "Set city or allow location" else null
            )
            return
        }

        _weatherFlow.value = current.copy(isLoading = true, errorMessage = null)
        val result = OpenMeteoClient.fetchForecast(coords.lat, coords.lon, coords.label)
        if (requestGen != generation.get()) return

        result.fold(
            onSuccess = { snapshot ->
                prefsStore.saveCachedWeather(snapshot)
                _weatherFlow.value = WeatherUiState(snapshot = snapshot, isLoading = false, errorMessage = null)
            },
            onFailure = { err ->
                _weatherFlow.value = current.copy(
                    isLoading = false,
                    errorMessage = if (cached == null) (err.message ?: "Weather unavailable") else null
                )
            }
        )
    }

    override suspend fun searchCity(query: String): Result<List<CityMatch>> {
        return OpenMeteoClient.searchCity(query)
    }

    private data class ResolvedLocation(val lat: Double, val lon: Double, val label: String)

    @SuppressLint("MissingPermission")
    private suspend fun resolveCoordinates(settings: GlowSettings): ResolvedLocation? {
        if (!settings.useAutoLocation && settings.manualLat != null && settings.manualLon != null) {
            return ResolvedLocation(
                lat = settings.manualLat,
                lon = settings.manualLon,
                label = settings.manualCity.ifBlank { "Weather" }
            )
        }

        val hasCoarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCoarse) {
            val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val providers = lm?.getProviders(true).orEmpty()
            var best: Location? = null
            for (provider in providers) {
                val loc = runCatching { lm?.getLastKnownLocation(provider) }.getOrNull() ?: continue
                if (best == null || loc.time > best.time) {
                    best = loc
                }
            }
            if (best == null && lm != null) {
                val activeProvider = when {
                    lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                    else -> providers.firstOrNull()
                }
                if (activeProvider != null) {
                    best = requestSingleLocation(lm, activeProvider)
                }
            }
            if (best != null) {
                return ResolvedLocation(best.latitude, best.longitude, "Local")
            }
        }

        if (settings.manualLat != null && settings.manualLon != null) {
            return ResolvedLocation(
                lat = settings.manualLat,
                lon = settings.manualLon,
                label = settings.manualCity.ifBlank { "Weather" }
            )
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleLocation(lm: LocationManager, provider: String): Location? {
        return withTimeoutOrNull(4_000L) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                runCatching {
                    lm.getCurrentLocation(
                        provider,
                        signal,
                        Executors.newSingleThreadExecutor()
                    ) { location ->
                        if (cont.isActive) cont.resume(location)
                    }
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    companion object {
        private const val CACHE_TTL_MS = 30 * 60_000L
    }
}
