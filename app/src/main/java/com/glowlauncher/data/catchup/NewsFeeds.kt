package com.glowlauncher.data.catchup

import com.glowlauncher.model.GlowSettings
import com.glowlauncher.model.RssFeedSource
import java.net.URLEncoder

/** A Google News section the user can switch on in Settings. */
data class NewsTopic(val id: String, val label: String, val url: String)

/**
 * Google News RSS: free, no key, covers every major publisher. It is the closest thing to the
 * Discover feed that apps can read.
 */
object NewsFeeds {

    private const val LOCALE = "hl=en-US&gl=US&ceid=US:en"

    private fun section(name: String) =
        "https://news.google.com/rss/headlines/section/topic/$name?$LOCALE"

    /** Final topic address (the section URL redirects here), saving a request per refresh. */
    private fun topic(id: String) = "https://news.google.com/rss/topics/$id?$LOCALE"

    fun searchUrl(query: String): String =
        "https://news.google.com/rss/search?q=${URLEncoder.encode(query.trim(), "UTF-8")}+when:3d&$LOCALE"

    val topics: List<NewsTopic> = listOf(
        NewsTopic("top", "Top stories", "https://news.google.com/rss?$LOCALE"),
        NewsTopic("nation", "U.S.", topic("CAAqJggKIiBDQkFTRWdvSkwyMHZNRGxqTjNjd0VnVmxiaTFWVXlnQVAB")),
        NewsTopic("world", "World", section("WORLD")),
        NewsTopic("business", "Business", topic("CAAqKggKIiRDQkFTRlFvSUwyMHZNRGx6TVdZU0JXVnVMVlZUR2dKVlV5Z0FQAQ")),
        NewsTopic("technology", "Tech", topic("CAAqKggKIiRDQkFTRlFvSUwyMHZNRGRqTVhZU0JXVnVMVlZUR2dKVlV5Z0FQAQ")),
        NewsTopic("science", "Science", topic("CAAqKggKIiRDQkFTRlFvSUwyMHZNRFp0Y1RjU0JXVnVMVlZUR2dKVlV5Z0FQAQ")),
        NewsTopic("health", "Health", topic("CAAqJQgKIh9DQkFTRVFvSUwyMHZNR3QwTlRFU0JXVnVMVlZUS0FBUAE")),
        NewsTopic("sports", "Sports", topic("CAAqKggKIiRDQkFTRlFvSUwyMHZNRFp1ZEdvU0JXVnVMVlZUR2dKVlV5Z0FQAQ")),
        NewsTopic("entertainment", "Entertainment", topic("CAAqKggKIiRDQkFTRlFvSUwyMHZNREpxYW5RU0JXVnVMVlZUR2dKVlV5Z0FQAQ"))
    )

    fun isGoogleNews(url: String): Boolean = url.contains("news.google.com", ignoreCase = true)

    /** Everything Catch Up should read: the user's own RSS feeds plus the topics they picked. */
    fun effective(settings: GlowSettings): List<RssFeedSource> = buildList {
        addAll(settings.rssFeeds)
        topics.filter { it.id in settings.newsTopics }.forEach {
            add(RssFeedSource(id = "gn_${it.id}", name = it.label, url = it.url))
        }
        settings.localNewsCity.trim().takeIf { it.isNotEmpty() }?.let { city ->
            add(RssFeedSource(id = "gn_local", name = "Local", url = searchUrl(city)))
        }
        settings.customNewsTopics.filter { it.isNotBlank() }.forEach { q ->
            add(RssFeedSource(id = "gn_q_${q.lowercase()}", name = q.trim(), url = searchUrl(q)))
        }
        if (settings.teamNews) {
            settings.favoriteTeams.forEach { team ->
                add(RssFeedSource(id = "gn_team_${team.league}_${team.teamId}", name = team.name, url = searchUrl("\"${team.name}\"")))
            }
        }
    }.distinctBy { it.url }
}
