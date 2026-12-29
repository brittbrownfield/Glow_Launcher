package com.glowlauncher.domain

import com.glowlauncher.model.CatchUpCategory
import com.glowlauncher.model.CatchUpItem
import com.glowlauncher.model.CatchUpSummary

object CatchUpClassifier {

    const val DEFAULT_RETENTION_MS: Long = 24L * 60L * 60L * 1000L
    const val DEFAULT_MAX_ITEMS: Int = 80

    private val workPackages: Set<String> = setOf(
        "com.microsoft.teams",
        "com.microsoft.office.outlook",
        "com.google.android.gm",
        "com.slack",
        "com.Slack",
        "us.zoom.videomeetings",
        "com.cisco.wx2.android",
        "com.cisco.webex.meetings",
        "com.google.android.calendar",
        "com.google.android.apps.dynamite",
        "ch.protonmail.android",
        "com.readdle.spark",
        "com.workday.workdroidapp",
        "com.yahoo.mobile.client.android.mail",
        "com.samsung.android.email.provider"
    )

    private val socialPackages: Set<String> = setOf(
        "com.instagram.android",
        "com.twitter.android",
        "com.reddit.frontpage",
        "com.facebook.katana",
        "com.facebook.orca",
        "com.google.android.apps.messaging",
        "com.whatsapp",
        "com.discord",
        "com.snapchat.android",
        "xyz.blueskyweb.app",
        "com.instagram.barcelona",
        "com.zhiliaoapp.musically",
        "com.linkedin.android",
        "org.thoughtcrime.securesms",
        "org.telegram.messenger",
        "com.ringapp"
    )

    fun classify(
        packageName: String,
        overrides: Map<String, CatchUpCategory> = emptyMap()
    ): CatchUpCategory {
        overrides[packageName]?.let { override ->
            if (override != CatchUpCategory.ALL) return override
        }
        if (packageName in workPackages) return CatchUpCategory.WORK
        if (packageName in socialPackages) return CatchUpCategory.SOCIAL
        val lower = packageName.lowercase()
        return when {
            lower.contains("mail") || lower.contains("teams") || lower.contains("slack") || lower.contains("webex") ->
                CatchUpCategory.WORK
            lower.contains("messaging") || lower.contains("sms") || lower.contains("chat") ->
                CatchUpCategory.SOCIAL
            else -> CatchUpCategory.OTHER
        }
    }

    fun pruneExpired(
        items: List<CatchUpItem>,
        nowMs: Long,
        retentionMs: Long = DEFAULT_RETENTION_MS
    ): List<CatchUpItem> {
        val cutoff = nowMs - retentionMs
        return items.filter { it.timestampMs >= cutoff }
    }

    fun upsertAndPrune(
        existing: List<CatchUpItem>,
        incoming: CatchUpItem,
        nowMs: Long,
        retentionMs: Long = DEFAULT_RETENTION_MS,
        maxItems: Int = DEFAULT_MAX_ITEMS
    ): List<CatchUpItem> {
        val pruned = pruneExpired(existing, nowMs, retentionMs)
        val prior = pruned.firstOrNull {
            it.id == incoming.id || it.notificationKey == incoming.notificationKey
        }
        val effectiveIncoming = if (prior != null && incoming.timestampMs <= prior.timestampMs) {
            // Re-ingesting the same notification on listener reconnect must NOT resurrect a caught-up item
            incoming.copy(isCaughtUp = prior.isCaughtUp || incoming.isCaughtUp)
        } else {
            incoming
        }
        val withoutDuplicate = pruned.filterNot {
            it.notificationKey == effectiveIncoming.notificationKey || it.id == effectiveIncoming.id
        }
        return (withoutDuplicate + effectiveIncoming)
            .sortedByDescending { it.timestampMs }
            .take(maxItems)
    }

    fun markCaughtUp(items: List<CatchUpItem>, itemId: String): List<CatchUpItem> {
        return items.map { item ->
            if (item.id == itemId) item.copy(isCaughtUp = true) else item
        }
    }

    fun markAllCaughtUp(
        items: List<CatchUpItem>,
        category: CatchUpCategory = CatchUpCategory.ALL
    ): List<CatchUpItem> {
        return items.map { item ->
            if (category == CatchUpCategory.ALL || item.category == category) {
                item.copy(isCaughtUp = true)
            } else {
                item
            }
        }
    }

    fun summarizeUnread(items: List<CatchUpItem>): CatchUpSummary {
        var work = 0
        var social = 0
        var other = 0
        var latestPkg: String? = null
        var latestTs = 0L

        for (item in items) {
            if (item.isCaughtUp) continue
            when (item.category) {
                CatchUpCategory.WORK -> work++
                CatchUpCategory.SOCIAL -> social++
                CatchUpCategory.OTHER -> other++
                CatchUpCategory.ALL, CatchUpCategory.NEWS -> Unit
            }
            if (item.timestampMs > latestTs) {
                latestTs = item.timestampMs
                latestPkg = item.packageName
            }
        }

        return CatchUpSummary(
            workUnread = work,
            socialUnread = social,
            otherUnread = other,
            latestPackageName = latestPkg,
            latestTimestampMs = latestTs
        )
    }

    fun formatRelativeTime(timestampMs: Long, nowMs: Long): String {
        if (timestampMs <= 0L) return ""
        val deltaSec = ((nowMs - timestampMs) / 1_000L).coerceAtLeast(0L)
        return when {
            deltaSec < 60L -> "Just now"
            deltaSec < 3_600L -> "${deltaSec / 60L}m ago"
            deltaSec < 86_400L -> "${deltaSec / 3_600L}h ago"
            else -> "${deltaSec / 86_400L}d ago"
        }
    }
}
