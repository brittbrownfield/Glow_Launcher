package com.glowlauncher.data.apps

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import com.glowlauncher.model.AppEntry
import com.glowlauncher.model.LaunchRecord

data class ForegroundAppEvent(
    val packageName: String,
    val eventTimeMs: Long
)

object UsageStatsEnricher {

    fun hasPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun queryRecentRecords(
        context: Context,
        apps: List<AppEntry>,
        lookbackMs: Long = 14L * 24L * 3_600_000L
    ): Map<String, LaunchRecord> {
        if (!hasPermission(context)) return emptyMap()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()

        val now = System.currentTimeMillis()
        val stats = runCatching {
            manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - lookbackMs, now)
        }.getOrNull().orEmpty()

        val appKeyByPackage = apps.associateBy({ it.packageName }, { it.key })
        val result = mutableMapOf<String, LaunchRecord>()
        for (stat in stats) {
            val appKey = appKeyByPackage[stat.packageName] ?: continue
            val lastUsed = stat.lastTimeUsed
            if (lastUsed <= 0L) continue
            val weight = (stat.totalTimeInForeground / 60_000L).toInt().coerceIn(1, 50)
            val prev = result[appKey]
            result[appKey] = LaunchRecord(
                lastLaunchedMs = maxOf(prev?.lastLaunchedMs ?: 0L, lastUsed),
                launchCount = (prev?.launchCount ?: 0) + weight
            )
        }

        // Hour-of-day pattern: each time an app comes to the front (ignoring quick returns
        // within 2 minutes) counts toward the hour it happened in.
        // Two weeks of events is a big read, so it's redone at most every 30 minutes.
        val cached = hourCache
        val hours: Map<String, IntArray> = if (cached != null && now - cached.first < 30 * 60_000L) {
            cached.second
        } else {
            readHourPattern(manager, appKeyByPackage, now - lookbackMs, now).also { hourCache = now to it }
        }
        for ((appKey, counts) in hours) {
            val rec = result[appKey] ?: LaunchRecord(lastLaunchedMs = 0L, launchCount = counts.sum())
            result[appKey] = rec.copy(hourCounts = counts.toList())
        }
        return result
    }

    @Volatile
    private var hourCache: Pair<Long, Map<String, IntArray>>? = null

    private fun readHourPattern(
        manager: UsageStatsManager,
        appKeyByPackage: Map<String, String>,
        from: Long,
        now: Long
    ): Map<String, IntArray> {
        val hours = mutableMapOf<String, IntArray>()
        val lastResume = mutableMapOf<String, Long>()
        val zone = java.time.ZoneId.systemDefault()
        runCatching {
            val events = manager.queryEvents(from, now)
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType != UsageEvents.Event.ACTIVITY_RESUMED) continue
                val pkg = event.packageName ?: continue
                val appKey = appKeyByPackage[pkg] ?: continue
                val prevTs = lastResume[pkg] ?: 0L
                lastResume[pkg] = event.timeStamp
                if (event.timeStamp - prevTs < 2 * 60_000L) continue
                val hour = java.time.Instant.ofEpochMilli(event.timeStamp).atZone(zone).hour
                hours.getOrPut(appKey) { IntArray(24) }[hour] += 1
            }
        }
        return hours
    }

    fun queryLastForegroundEvent(
        context: Context,
        windowMs: Long = 5 * 60_000L
    ): ForegroundAppEvent? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null

        val now = System.currentTimeMillis()
        val events = runCatching {
            manager.queryEvents(now - windowMs, now)
        }.getOrNull() ?: return null

        val event = UsageEvents.Event()
        var lastExternal: ForegroundAppEvent? = null
        var lastLauncherResumeMs = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                val pkg = event.packageName ?: continue
                if (pkg == context.packageName) {
                    lastLauncherResumeMs = event.timeStamp
                } else if (pkg != "com.android.systemui") {
                    lastExternal = ForegroundAppEvent(pkg, event.timeStamp)
                }
            }
        }
        // Only treat as a fresh return-to-home if the launcher wasn't already resumed long after
        val candidate = lastExternal ?: return null
        if (lastLauncherResumeMs > candidate.eventTimeMs + 3_000L) return null
        return candidate
    }
}
