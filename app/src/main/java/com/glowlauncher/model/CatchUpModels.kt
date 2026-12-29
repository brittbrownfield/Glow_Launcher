package com.glowlauncher.model

import kotlinx.serialization.Serializable

@Serializable
enum class CatchUpCategory {
    ALL,
    WORK,
    SOCIAL,
    NEWS,
    OTHER
}

@Serializable
data class CatchUpItem(
    val id: String,
    val notificationKey: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val body: String,
    val timestampMs: Long,
    val category: CatchUpCategory,
    val isCaughtUp: Boolean = false,
    val isNoise: Boolean = false
)

@Serializable
data class NewsArticle(
    val id: String,
    val title: String,
    val summary: String,
    val linkUrl: String,
    val sourceName: String,
    val publishedAtMs: Long,
    /** The feed or topic it came from ("Tech", "Dallas Cowboys"); sourceName is the publisher. */
    val feedName: String = ""
)

@Serializable
data class RssFeedSource(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true
)

data class CatchUpSummary(
    val workUnread: Int = 0,
    val socialUnread: Int = 0,
    val otherUnread: Int = 0,
    val latestPackageName: String? = null,
    val latestTimestampMs: Long = 0L
) {
    val totalUnread: Int get() = workUnread + socialUnread + otherUnread
}

data class NewsUiState(
    val articles: List<NewsArticle> = emptyList(),
    val isLoading: Boolean = false,
    val lastUpdatedMs: Long = 0L,
    val errorMessage: String? = null
)

object DefaultRssFeeds {
    val defaults: List<RssFeedSource> = listOf(
        RssFeedSource(
            id = "npr",
            name = "NPR News",
            url = "https://feeds.npr.org/1001/rss.xml",
            enabled = true
        ),
        RssFeedSource(
            id = "verge",
            name = "The Verge",
            url = "https://www.theverge.com/rss/index.xml",
            enabled = true
        ),
        RssFeedSource(
            id = "ars",
            name = "Ars Technica",
            url = "https://feeds.arstechnica.com/arstechnica/index",
            enabled = true
        ),
        RssFeedSource(
            id = "bbc",
            name = "BBC Top Stories",
            url = "https://feeds.bbci.co.uk/news/rss.xml",
            enabled = false
        )
    )
}
