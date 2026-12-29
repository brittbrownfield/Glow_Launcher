package com.glowlauncher.model

import kotlinx.serialization.Serializable

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val versionCode: Long = 0L
) {
    val key: String get() = "$packageName/$activityName"
}

@Serializable
data class LaunchRecord(
    val lastLaunchedMs: Long,
    val launchCount: Int
)
