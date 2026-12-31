package com.glowlauncher.island

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.glowlauncher.domain.IslandPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Watches volume and Bluetooth audio, and works the volume when the island owns the buttons. */
class IslandAudio(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onVolume: (VolumeStream, Int) -> Unit,
    private val onRinger: () -> Unit,
    private val onDevice: (name: String, connected: Boolean, battery: Int?) -> Unit
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val prefs = context.getSharedPreferences("glow_island", Context.MODE_PRIVATE)
    private var deviceNames: Set<String> = emptySet()
    private var deviceJob: Job? = null
    private var batteryJob: Job? = null
    private var devicesChangedAt = -SETTLE_MS
    private var repeatJob: Job? = null
    private var heldKey = 0
    private val beforeMute = mutableMapOf<VolumeStream, Int>()

    val inCall: Boolean get() = audio.mode != AudioManager.MODE_NORMAL

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.RINGER_MODE_CHANGED_ACTION) {
                forgetEndedSilence()
                onRinger()
                return
            }
            val stream = when (intent?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)) {
                AudioManager.STREAM_MUSIC -> VolumeStream.MEDIA
                AudioManager.STREAM_RING -> VolumeStream.RING
                AudioManager.STREAM_NOTIFICATION -> VolumeStream.NOTIFICATION
                AudioManager.STREAM_ALARM -> VolumeStream.ALARM
                AudioManager.STREAM_VOICE_CALL -> VolumeStream.CALL
                else -> return
            }
            val now = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
            val before = intent.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1)
            if (now < 0 || now == before) return
            // Each headset remembers its own volume; that switch isn't someone turning it up.
            if (SystemClock.elapsedRealtime() - devicesChangedAt < SETTLE_MS) return
            onVolume(stream, percent(systemStream(stream), now))
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = devicesChanged(added)
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = devicesChanged(removed)
    }

    fun start() {
        IslandHost.silencedHere = prefs.getBoolean(SILENCED_HERE, false)
        forgetEndedSilence()
        // Already-connected devices are where we begin, not news.
        deviceNames = currentNames()
        audio.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        context.registerReceiver(
            volumeReceiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION").apply { addAction(AudioManager.RINGER_MODE_CHANGED_ACTION) },
            Context.RECEIVER_NOT_EXPORTED
        )
    }

    fun stop() {
        runCatching { context.unregisterReceiver(volumeReceiver) }
        audio.unregisterAudioDeviceCallback(deviceCallback)
        releaseKey()
    }

    // ---------- volume buttons ----------

    /**
     * Handles a volume button when [mayTake] says so, and returns true if Android should ignore
     * it. A press that began here also ends here, whatever changes in between.
     */
    fun onKey(event: KeyEvent, mayTake: () -> Boolean): Boolean {
        val direction = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
            KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            else -> return false
        }
        if (event.action == KeyEvent.ACTION_UP) {
            if (heldKey != event.keyCode) return false
            releaseKey()
            return true
        }
        if (heldKey == event.keyCode) return true
        if (!mayTake()) return false
        releaseKey()
        heldKey = event.keyCode
        adjust(direction)
        repeatJob = scope.launch {
            delay(400L)
            // Held down: keep going, but never past a full sweep if the release gets lost.
            repeat(60) {
                adjust(direction)
                delay(60L)
            }
        }
        return true
    }

    private fun releaseKey() {
        repeatJob?.cancel()
        repeatJob = null
        heldKey = 0
    }

    private fun adjust(direction: Int) {
        val stream = AudioManager.STREAM_MUSIC
        val before = audio.getStreamVolume(stream)
        runCatching { audio.adjustStreamVolume(stream, direction, 0) }
        val after = audio.getStreamVolume(stream)
        val blocked = direction == AudioManager.ADJUST_RAISE && after == before && after < audio.getStreamMaxVolume(stream)
        if (blocked) {
            // Android wants to warn about loud headphones: let it show its own prompt.
            runCatching { audio.adjustStreamVolume(stream, direction, AudioManager.FLAG_SHOW_UI) }
        }
        onVolume(VolumeStream.MEDIA, percent(stream, after))
    }

    // ---------- the open card's sliders ----------

    fun levels(): List<VolumeLevel> {
        val ringMuted = audio.getStreamVolume(AudioManager.STREAM_RING) == 0
        // Android won't let notifications be changed while the ringer is off, so there's no row for them.
        return VolumeStream.entries.filter { it != VolumeStream.NOTIFICATION || !ringMuted }.map { stream ->
            val system = systemStream(stream)
            val level = audio.getStreamVolume(system)
            VolumeLevel(stream, percent(system, level), silent = level == 0)
        }
    }

    /** Sets a slider to [fraction] of its range. Android may refuse; [levels] always tells the truth. */
    fun setLevel(stream: VolumeStream, fraction: Float, finished: Boolean) {
        val system = systemStream(stream)
        val min = audio.getStreamMinVolume(system)
        val wanted = min + ((audio.getStreamMaxVolume(system) - min) * fraction.coerceIn(0f, 1f)).roundToInt()
        if (audio.getStreamVolume(system) == wanted) return
        runCatching { audio.setStreamVolume(system, wanted, 0) }
        if (finished && stream == VolumeStream.MEDIA && audio.getStreamVolume(system) < wanted) {
            // Android wants to warn about loud headphones: let it show its own prompt.
            runCatching { audio.setStreamVolume(system, wanted, AudioManager.FLAG_SHOW_UI) }
        }
    }

    /** Down to nothing, or back to where it was. */
    fun toggleMute(stream: VolumeStream) {
        if (!stream.canMute) return
        val system = systemStream(stream)
        val now = audio.getStreamVolume(system)
        val min = audio.getStreamMinVolume(system)
        val to = if (now > min) {
            beforeMute[stream] = now
            min
        } else beforeMute[stream] ?: ((min + audio.getStreamMaxVolume(system)) / 2)
        runCatching { audio.setStreamVolume(system, to, 0) }
    }

    fun ringer(): Ringer = when (audio.ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> Ringer.SILENT
        AudioManager.RINGER_MODE_VIBRATE -> Ringer.VIBRATE
        else -> Ringer.RING
    }

    /**
     * Switches the ringer; false if Android wouldn't have it. When an app asks for silent, Android
     * also turns on Do Not Disturb, and turns it off again on the way back to ring or vibrate. We
     * remember that this one was ours, so alerts and the message light carry on.
     */
    fun setRinger(to: Ringer): Boolean {
        if (to == Ringer.SILENT) markSilence(true)
        val done = runCatching {
            if (to == Ringer.SILENT && audio.ringerMode == AudioManager.RINGER_MODE_VIBRATE) {
                // Straight from vibrate, Android would say silent but keep buzzing.
                audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
            }
            audio.ringerMode = when (to) {
                Ringer.RING -> AudioManager.RINGER_MODE_NORMAL
                Ringer.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                Ringer.SILENT -> AudioManager.RINGER_MODE_SILENT
            }
        }.isSuccess && ringer() == to
        forgetEndedSilence()
        return done
    }

    private fun markSilence(ours: Boolean) {
        if (IslandHost.silencedHere == ours) return
        IslandHost.silencedHere = ours
        prefs.edit().putBoolean(SILENCED_HERE, ours).apply()
    }

    /** However silent ended (our switch, Android's, a phone restart), it stops being ours. */
    private fun forgetEndedSilence() {
        if (ringer() != Ringer.SILENT) markSilence(false)
    }

    /** Android's own slider, for when it won't let us switch the ringer. */
    fun showSystemSlider() {
        runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI) }
    }

    fun openSoundSettings() {
        runCatching { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun mediaPercent(): Int = percent(AudioManager.STREAM_MUSIC, audio.getStreamVolume(AudioManager.STREAM_MUSIC))

    private fun percent(stream: Int, level: Int): Int =
        IslandPolicy.volumePercent(level, audio.getStreamMinVolume(stream), audio.getStreamMaxVolume(stream))

    private fun systemStream(stream: VolumeStream) = when (stream) {
        VolumeStream.MEDIA -> AudioManager.STREAM_MUSIC
        VolumeStream.RING -> AudioManager.STREAM_RING
        VolumeStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
        VolumeStream.ALARM -> AudioManager.STREAM_ALARM
        VolumeStream.CALL -> AudioManager.STREAM_VOICE_CALL
    }

    // ---------- Bluetooth ----------

    private fun isBluetooth(device: AudioDeviceInfo) = when (device.type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_HEARING_AID -> true
        else -> false
    }

    private fun currentNames(): Set<String> = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .filter(::isBluetooth)
        .map { device ->
            // Android falls back to the phone's own name when it doesn't know the device's.
            device.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != Build.MODEL } ?: "Bluetooth audio"
        }.toSet()

    private fun devicesChanged(changed: Array<out AudioDeviceInfo>) {
        if (changed.none(::isBluetooth)) return
        if (currentNames() == deviceNames && deviceJob?.isActive != true) return
        devicesChangedAt = SystemClock.elapsedRealtime()
        deviceJob?.cancel()
        deviceJob = scope.launch {
            // One headset can drop and rejoin while it settles on a profile.
            delay(700L)
            val now = currentNames()
            val gone = deviceNames - now
            val added = now - deviceNames
            deviceNames = now
            batteryJob?.cancel()
            gone.forEach { onDevice(it, false, null) }
            added.forEach { name ->
                onDevice(name, true, battery(name))
                if (battery(name) == null) batteryJob = scope.launch {
                    // The charge level usually follows a second or two later.
                    repeat(4) {
                        delay(700L)
                        battery(name)?.let { level -> onDevice(name, true, level); return@launch }
                    }
                }
            }
        }
    }

    /** The device's own battery, when Nearby devices access is granted and it reports one. */
    private fun battery(name: String): Int? {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return null
        return runCatching {
            val device = context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices
                ?.firstOrNull { it.name == name || it.alias == name } ?: return null
            // No public call for this yet; if Android ever closes it off, there's just no percent.
            (BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as Int).takeIf { it in 0..100 }
        }.getOrNull()
    }

    private companion object {
        const val SETTLE_MS = 2_500L
        const val SILENCED_HERE = "silenced_here"
    }
}
