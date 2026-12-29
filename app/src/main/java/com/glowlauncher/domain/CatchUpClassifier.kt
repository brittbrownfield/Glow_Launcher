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


    // Notification.CATEGORY_* values, kept as plain strings so this stays testable on the JVM.
    private val noiseAndroidCategories: Set<String> = setOf(
        "promo", "recommendation", "status", "sys", "service", "progress",
        "navigation", "stopwatch", "workout", "location_sharing", "transport"
    )

    /** Apps whose notifications are almost always ads, tips or point boosts. */
    private val promoPackages: Set<String> = setOf(
        "com.android.vending",
        // System housekeeping: Wi-Fi prompts, permission reviews, setup tips
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.google.android.apps.wellbeing",
        "com.google.android.apps.turbo",
        "com.google.android.apps.tips",
        "com.android.providers.downloads",
        "com.google.android.setupwizard"
    )

    /** Shopping apps: hide deals, keep order and delivery updates. */
    private val shoppingPackages: Set<String> = setOf(
        "com.amazon.mShop.android.shopping",
        "com.einnovation.temu",
        "com.zzkko",
        "com.alibaba.aliexpresshd",
        "com.contextlogic.wish",
        "com.walmart.android",
        "com.target.ui",
        "com.ebay.mobile",
        "com.etsy.android",
        "com.dominos",
        "com.mcdonalds.app",
        "com.starbucks.mobilecard"
    )

    private val orderWords = Regex(
        "\\b(deliver(ed|y|ing)|shipped|shipping|arriv(ing|ed|es)|out for delivery|order(ed)?|refund|return|package|pick ?up|ready|outbid|bid|sold|payment)\\b",
        RegexOption.IGNORE_CASE
    )
    private val promoWords = Regex(
        "\\b(deals?|sale|% off|save \\$|discount|coupon|promo|offer|limited time|points boost|recommended for you|you might like|don.t miss|shop now|under \\$\\d+)",
        RegexOption.IGNORE_CASE
    )
    private val promoChannelWords = Regex("promo|marketing|deal|offer|recommend|advert", RegexOption.IGNORE_CASE)
    private val weatherTitle = Regex("^-?\\d{1,3}\\s?°")

    /** Previews that say nothing useful (Teams adaptive cards, presence, hidden content). */
    private val fillerBodies: Set<String> = setOf(
        "card", "preview unavailable", "online", "offline", "away", "busy",
        "new message", "new messages", "1 new message", "message", "notification",
        "sensitive notification content hidden", "contents hidden", "tap to view"
    )

    /**
     * True when a notification is an ad, a status line or weather, not something to catch up on.
     * [androidCategory] and [channelId] are only known when the notification first arrives.
     */
    fun isNoise(
        packageName: String,
        title: String,
        body: String,
        androidCategory: String? = null,
        channelId: String? = null
    ): Boolean {
        if (androidCategory != null && androidCategory in noiseAndroidCategories) return true
        if (packageName in promoPackages) return true
        if (weatherTitle.containsMatchIn(title.trim())) return true
        if (packageName.contains("weather", ignoreCase = true)) return true
        val text = "$title $body"
        if (channelId != null && promoChannelWords.containsMatchIn(channelId) && !orderWords.containsMatchIn(text)) return true
        if (packageName in shoppingPackages) return !orderWords.containsMatchIn(text)
        // Generic promo wording only counts outside work and messaging apps ("job offer" stays).
        val kind = classify(packageName)
        if (kind == CatchUpCategory.WORK || kind == CatchUpCategory.SOCIAL) return false
        return promoWords.containsMatchIn(text) && !orderWords.containsMatchIn(text)
    }

    fun isNoise(item: CatchUpItem): Boolean =
        item.isNoise || isNoise(item.packageName, item.title, item.body)

    /** The preview line to show, or "" when the app only sent filler such as "Card" or "Online". */
    fun cleanBody(body: String): String {
        val trimmed = body.trim()
        val normalized = trimmed.lowercase().trimEnd('.', '!', ' ')
        return if (normalized in fillerBodies) "" else trimmed
    }

    /**
     * Groups items by app for stacked cards. Inside a group: unread first, newest first.
     * Groups are ordered by whether they have anything unread, then by their newest unread item.
     */
    fun groupByApp(items: List<CatchUpItem>): List<List<CatchUpItem>> =
        items.groupBy { it.packageName }.values
            .map { group -> group.sortedWith(compareBy<CatchUpItem> { it.isCaughtUp }.thenByDescending { it.timestampMs }) }
            .sortedWith(
                compareBy<List<CatchUpItem>> { g -> g.all { it.isCaughtUp } }
                    .thenByDescending { g -> (g.filter { !it.isCaughtUp }.ifEmpty { g }).maxOf { it.timestampMs } }
            )

    fun visibleItems(items: List<CatchUpItem>, hideNoise: Boolean): List<CatchUpItem> =
        if (hideNoise) items.filterNot { isNoise(it) } else items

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
