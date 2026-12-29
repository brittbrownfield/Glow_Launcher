package com.glowlauncher.data.catchup

import com.glowlauncher.model.NewsArticle
import com.glowlauncher.model.NewsUiState
import com.glowlauncher.model.RssFeedSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.DocumentBuilderFactory

interface NewsSource {
    val newsFlow: StateFlow<NewsUiState>
    suspend fun refreshIfStale(feeds: List<RssFeedSource>, force: Boolean = false)
}

object RssNewsClient {

    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 6_000
    private const val MAX_ARTICLES_PER_FEED = 10
    private const val MAX_TOTAL_ARTICLES = 36

    private val htmlTagRegex = Regex("<[^>]*>")
    private val whitespaceRegex = Regex("\\s+")

    fun isValidFeedUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }

    fun fetchFeedXml(feedUrl: String): Result<String> {
        if (!isValidFeedUrl(feedUrl)) {
            return Result.failure(IllegalArgumentException("Feed URL must start with http:// or https://"))
        }
        return runCatching {
            val conn = (URL(feedUrl.trim()).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "GlowLauncher/0.2 (Android)")
                setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }

    fun parseFeedXml(
        xml: String,
        sourceName: String,
        nowMs: Long = System.currentTimeMillis()
    ): List<NewsArticle> {
        if (xml.isBlank()) return emptyList()
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                isExpandEntityReferences = false
            }
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml.trim())))
            val root = doc.documentElement ?: return emptyList()

            val items = root.getElementsByTagName("item")
            if (items.length > 0) {
                parseRssItems(items, sourceName, nowMs)
            } else {
                val entries = root.getElementsByTagName("entry")
                parseAtomEntries(entries, sourceName, nowMs)
            }
        }.getOrDefault(emptyList())
    }

    private fun parseRssItems(
        nodes: org.w3c.dom.NodeList,
        sourceName: String,
        nowMs: Long
    ): List<NewsArticle> {
        val result = mutableListOf<NewsArticle>()
        for (i in 0 until nodes.length) {
            if (result.size >= MAX_ARTICLES_PER_FEED) break
            val elem = nodes.item(i) as? Element ?: continue
            val title = cleanText(childText(elem, "title"))
            val link = childText(elem, "link").trim()
            if (title.isEmpty() || !isValidFeedUrl(link)) continue
            val desc = cleanText(childText(elem, "description")).take(220)
            val pubRaw = childText(elem, "pubDate").ifBlank { childText(elem, "dc:date") }
            val publishedMs = parseTimestampMs(pubRaw, fallbackMs = nowMs - i * 60_000L)
            result += NewsArticle(
                id = "${sourceName}_${link.hashCode()}",
                title = title,
                summary = desc,
                linkUrl = link,
                sourceName = sourceName,
                publishedAtMs = publishedMs
            )
        }
        return result
    }

    private fun parseAtomEntries(
        nodes: org.w3c.dom.NodeList,
        sourceName: String,
        nowMs: Long
    ): List<NewsArticle> {
        val result = mutableListOf<NewsArticle>()
        for (i in 0 until nodes.length) {
            if (result.size >= MAX_ARTICLES_PER_FEED) break
            val elem = nodes.item(i) as? Element ?: continue
            val title = cleanText(childText(elem, "title"))
            val link = findAtomLink(elem).trim()
            if (title.isEmpty() || !isValidFeedUrl(link)) continue
            val summaryRaw = childText(elem, "summary").ifBlank { childText(elem, "content") }
            val summary = cleanText(summaryRaw).take(220)
            val dateRaw = childText(elem, "published").ifBlank { childText(elem, "updated") }
            val publishedMs = parseTimestampMs(dateRaw, fallbackMs = nowMs - i * 60_000L)
            result += NewsArticle(
                id = "${sourceName}_${link.hashCode()}",
                title = title,
                summary = summary,
                linkUrl = link,
                sourceName = sourceName,
                publishedAtMs = publishedMs
            )
        }
        return result
    }

    private fun childText(parent: Element, tagName: String): String {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && node.nodeName.equals(tagName, ignoreCase = true)) {
                return node.textContent.orEmpty()
            }
        }
        return ""
    }

    private fun findAtomLink(entry: Element): String {
        val children = entry.childNodes
        var fallback = ""
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            if (!node.nodeName.equals("link", ignoreCase = true)) continue
            val href = node.getAttribute("href").orEmpty().ifBlank { node.textContent.orEmpty() }
            if (href.isBlank()) continue
            val rel = node.getAttribute("rel").orEmpty()
            if (rel.isBlank() || rel.equals("alternate", ignoreCase = true)) {
                return href
            }
            if (fallback.isBlank()) fallback = href
        }
        return fallback
    }

    fun cleanText(raw: String): String {
        if (raw.isBlank()) return ""
        val decoded = raw
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
        val stripped = htmlTagRegex.replace(decoded, " ")
        return whitespaceRegex.replace(stripped, " ").trim()
    }

    fun parseTimestampMs(raw: String, fallbackMs: Long): Long {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fallbackMs
        runCatching { return Instant.parse(trimmed).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }
        runCatching {
            return ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }
        return fallbackMs
    }

    fun fetchEnabledFeeds(
        feeds: List<RssFeedSource>,
        nowMs: Long = System.currentTimeMillis()
    ): List<NewsArticle> {
        val seenLinks = HashSet<String>()
        val collected = mutableListOf<NewsArticle>()
        for (feed in feeds) {
            if (!feed.enabled) continue
            val xml = fetchFeedXml(feed.url).getOrNull() ?: continue
            val parsed = parseFeedXml(xml, feed.name, nowMs)
            for (article in parsed) {
                if (seenLinks.add(article.linkUrl)) {
                    collected += article
                }
            }
        }
        return collected
            .sortedByDescending { it.publishedAtMs }
            .take(MAX_TOTAL_ARTICLES)
    }
}

class RssNewsRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = System::currentTimeMillis
) : NewsSource {

    companion object {
        private const val CACHE_TTL_MS = 15L * 60L * 1000L
    }

    private val _newsFlow = MutableStateFlow(NewsUiState())
    override val newsFlow: StateFlow<NewsUiState> = _newsFlow.asStateFlow()

    override suspend fun refreshIfStale(feeds: List<RssFeedSource>, force: Boolean) {
        val now = clockMs()
        val current = _newsFlow.value
        val enabled = feeds.filter { it.enabled }
        if (enabled.isEmpty()) {
            _newsFlow.value = NewsUiState(articles = emptyList(), isLoading = false, lastUpdatedMs = now)
            return
        }
        if (!force && current.articles.isNotEmpty() && (now - current.lastUpdatedMs) < CACHE_TTL_MS) {
            return
        }
        if (current.isLoading) return

        _newsFlow.value = current.copy(isLoading = true, errorMessage = null)
        val fetched = withContext(ioDispatcher) {
            runCatching { RssNewsClient.fetchEnabledFeeds(enabled, now) }
        }
        fetched.fold(
            onSuccess = { articles ->
                _newsFlow.value = NewsUiState(
                    articles = if (articles.isNotEmpty()) articles else current.articles,
                    isLoading = false,
                    lastUpdatedMs = now,
                    errorMessage = if (articles.isEmpty() && current.articles.isEmpty()) "No headlines available right now" else null
                )
            },
            onFailure = { err ->
                _newsFlow.value = current.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Unable to refresh headlines"
                )
            }
        )
    }
}
