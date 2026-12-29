package com.glowlauncher.domain

import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.LaunchRecord
import kotlin.math.ln
import kotlin.math.max

object SuggestedAppsRanker {

    private const val MS_PER_HOUR = 3_600_000.0

    fun rankSuggestedApps(
        apps: List<AppEntry>,
        launchRecords: Map<String, LaunchRecord>,
        nowMs: Long,
        limit: Int = 8,
        requireUsageHistory: Boolean = false
    ): List<AppEntry> {
        if (apps.isEmpty() || limit <= 0) return emptyList()

        val eligible = if (requireUsageHistory) {
            apps.filter { (launchRecords[it.key]?.launchCount ?: 0) > 0 }
        } else {
            apps
        }

        return eligible
            .sortedWith(
                compareByDescending<AppEntry> { app ->
                    scoreFor(launchRecords[app.key], nowMs)
                }.thenBy { it.label.lowercase() }
                    .thenBy { it.packageName }
            )
            .take(limit)
    }

    private fun scoreFor(record: LaunchRecord?, nowMs: Long): Double {
        if (record == null || record.launchCount <= 0) return 0.0
        val ageHours = max(0.0, (nowMs - record.lastLaunchedMs) / MS_PER_HOUR)
        val recency = 1.0 / (1.0 + ageHours / 12.0)
        val frequency = ln(1.0 + record.launchCount.toDouble())
        return recency * (1.0 + 0.65 * frequency) + 0.15 * frequency
    }
}
