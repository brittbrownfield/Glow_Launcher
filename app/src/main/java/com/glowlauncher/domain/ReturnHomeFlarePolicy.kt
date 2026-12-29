package com.glowlauncher.domain

object ReturnHomeFlarePolicy {

    private const val MAX_FLARE_AGE_MS = 30 * 60_000L

    private val ignoredPackages = setOf(
        "com.android.systemui",
        "com.google.android.permissioncontroller",
        "com.android.settings"
    )

    sealed interface FlareOutcome {
        data object None : FlareOutcome
        data class EdgeTintOnly(val packageName: String) : FlareOutcome
        data class IconAndEdge(val appKey: String, val packageName: String) : FlareOutcome
    }

    fun evaluateOnResume(
        lastLaunchedAppKey: String?,
        lastLaunchedAtMs: Long,
        nowMs: Long,
        screenTurnedOffSinceLaunch: Boolean,
        currentPageAppKeys: Set<String>,
        launcherPackageName: String = "com.glowlauncher"
    ): FlareOutcome {
        if (screenTurnedOffSinceLaunch) return FlareOutcome.None
        if (lastLaunchedAppKey.isNullOrBlank()) return FlareOutcome.None

        val ageMs = nowMs - lastLaunchedAtMs
        if (ageMs < 0L || ageMs > MAX_FLARE_AGE_MS) return FlareOutcome.None

        val packageName = lastLaunchedAppKey.substringBefore('/')
        if (packageName == launcherPackageName || packageName in ignoredPackages) {
            return FlareOutcome.None
        }

        return if (lastLaunchedAppKey in currentPageAppKeys) {
            FlareOutcome.IconAndEdge(appKey = lastLaunchedAppKey, packageName = packageName)
        } else {
            FlareOutcome.EdgeTintOnly(packageName = packageName)
        }
    }
}
