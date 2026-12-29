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
    val launchCount: Int,
    /** Opens per local hour of day (24 slots), used to suggest apps for the time of day. */
    val hourCounts: List<Int> = emptyList()
)

/** Adds one open at [hour] to a 24-slot histogram. */
fun List<Int>.plusHour(hour: Int): List<Int> {
    val base = if (size == 24) toMutableList() else MutableList(24) { 0 }
    base[hour.coerceIn(0, 23)] += 1
    return base
}

/** Element-wise sum of two hour histograms (either may be empty). */
fun List<Int>.plusHours(other: List<Int>): List<Int> {
    if (other.size != 24) return this
    if (size != 24) return other
    return List(24) { this[it] + other[it] }
}
