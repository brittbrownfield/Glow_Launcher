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

/** Watches volume and Bluetooth audio, and works the volume when the island owns the buttons. */
class IslandAudio(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onVolume: (VolumeStream, Int) -> Unit,
    private val onDevice: (name: String, connected: Boolean, battery: Int?) -> Unit
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var deviceNames: Set<String> = emptySet()
    private var deviceJob: Job? = null
    private var batteryJob: Job? = null
    private var devicesChangedAt = -SETTLE_MS
    private var repeatJob: Job? = null
    private var heldKey = 0

    val inCall: Boolean get() = audio.mode != AudioManager.MODE_NORMAL

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            val stream = when (intent?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)) {
                AudioManager.STREAM_MUSIC -> VolumeStream.MEDIA
                AudioManager.STREAM_RING -> VolumeStream.RING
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
        // Already-connected devices are where we begin, not news.
        deviceNames = currentNames()
        audio.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        context.registerReceiver(
            volumeReceiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), Context.RECEIVER_NOT_EXPORTED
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

    /** Opens Android's own panel with every volume, or its slider if this phone has no panel. */
    fun openPanel() {
        runCatching {
            context.startActivity(Intent(Settings.Panel.ACTION_VOLUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI) }
        }
    }

    fun mediaPercent(): Int = percent(AudioManager.STREAM_MUSIC, audio.getStreamVolume(AudioManager.STREAM_MUSIC))

    private fun percent(stream: Int, level: Int): Int =
        IslandPolicy.volumePercent(level, audio.getStreamMinVolume(stream), audio.getStreamMaxVolume(stream))

    private fun systemStream(stream: VolumeStream) = when (stream) {
        VolumeStream.MEDIA -> AudioManager.STREAM_MUSIC
        VolumeStream.RING -> AudioManager.STREAM_RING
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
    }
}
