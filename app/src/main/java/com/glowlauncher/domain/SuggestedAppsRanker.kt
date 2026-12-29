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
        requireUsageHistory: Boolean = false,
        hourOfDay: Int? = null,
        onHomeKeys: Set<String> = emptySet()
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
                    val base = scoreFor(launchRecords[app.key], nowMs) +
                        timeOfDayScore(launchRecords[app.key], hourOfDay)
                    // Apps already on the home screen or dock are one tap away; favor the rest.
                    if (app.key in onHomeKeys) base * 0.55 else base
                }.thenBy { it.label.lowercase() }
                    .thenBy { it.packageName }
            )
            .take(limit)
    }

    /**
     * How strongly this app belongs to the current hour: its share of opens in this hour and
     * the hours either side, scaled by how much it's used overall.
     */
    fun timeOfDayScore(record: LaunchRecord?, hourOfDay: Int?): Double {
        if (record == null || hourOfDay == null) return 0.0
        val counts = record.hourCounts
        if (counts.size != 24) return 0.0
        val total = counts.sum()
        if (total < 3) return 0.0
        val near = counts[hourOfDay] * 2 + counts[(hourOfDay + 23) % 24] + counts[(hourOfDay + 1) % 24]
        val share = near.toDouble() / (total * 2.0)
        return 2.4 * share * ln(1.0 + total.toDouble())
    }

    private fun scoreFor(record: LaunchRecord?, nowMs: Long): Double {
        if (record == null || record.launchCount <= 0) return 0.0
        val ageHours = max(0.0, (nowMs - record.lastLaunchedMs) / MS_PER_HOUR)
        val recency = 1.0 / (1.0 + ageHours / 12.0)
        val frequency = ln(1.0 + record.launchCount.toDouble())
        return recency * (1.0 + 0.65 * frequency) + 0.15 * frequency
    }
}
