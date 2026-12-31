package com.glowlauncher.island

import com.glowlauncher.domain.IslandScene
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class IslandPreview { MESSAGE, SCORE, CHARGING, MUSIC, VOLUME, BLUETOOTH, LIGHT, CALL, NAVIGATION, TIMER, PROGRESS, RIDE }

/** Where the launcher and the island (which lives in the accessibility service) meet. */
object IslandHost {
    /** Silent was picked on the volume card, so the Do Not Disturb that came with it isn't a wish for no alerts. */
    @Volatile
    var silencedHere = false

    private val _scene = MutableStateFlow(IslandScene())
    val scene: StateFlow<IslandScene> = _scene.asStateFlow()

    /** Why the island looks the way it does right now, for its settings page. */
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    fun setStatus(status: String) {
        _status.value = status
    }

    private val _previews = MutableSharedFlow<IslandPreview>(extraBufferCapacity = 4)
    val previews: SharedFlow<IslandPreview> = _previews.asSharedFlow()

    fun setLauncher(visible: Boolean, homeVisible: Boolean) =
        _scene.update { it.copy(launcherVisible = visible, homeVisible = visible && homeVisible) }

    fun setForeground(packageName: String) = _scene.update { it.copy(foregroundPackage = packageName) }

    fun preview(kind: IslandPreview) {
        _previews.tryEmit(kind)
    }
}
