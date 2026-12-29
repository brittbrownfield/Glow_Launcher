package com.glowlauncher.data.catchup

import kotlinx.coroutines.sync.withPermit
import com.glowlauncher.model.NewsArticle
import com.glowlauncher.model.NewsUiState
import com.glowlauncher.model.RssFeedSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.EntityResolver
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URI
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

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_RESPONSE_BYTES = 1_048_576 // 1 MB cap to prevent OOM
    private const val MAX_ARTICLES_PER_FEED = 12
    private const val MAX_TOTAL_ARTICLES = 240

    private val scriptStyleRegex = Regex("<(script|style)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("</?[a-zA-Z!][^>]*>")
    private val entityRegex = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")
    private val whitespaceRegex = Regex("\\s+")

    private val namedEntities = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "mdash" to "—",
        "ndash" to "–",
        "rsquo" to "’",
        "lsquo" to "‘",
        "rdquo" to "”",
        "ldquo" to "“",
        "hellip" to "…"
    )

    fun isValidFeedUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        return runCatching {
            val uri = URI(trimmed)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun isValidArticleLink(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun fetchFeedXml(feedUrl: String): Result<String> {
        if (!isValidFeedUrl(feedUrl)) {
            return Result.failure(IllegalArgumentException("Feed URL must be a valid https:// address"))
        }
        return runCatching {
            var currentUrl = feedUrl.trim()
            var redirects = 0
            while (true) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "GlowLauncher/0.2 (Android)")
                    setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
                }
                try {
                    val code = conn.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val location = conn.getHeaderField("Location").orEmpty().trim()
                        if (location.isEmpty() || redirects >= MAX_REDIRECTS) {
                            throw IllegalStateException("Too many or empty redirects ($code)")
                        }
                        val resolved = URI(currentUrl).resolve(location).toString()
                        if (!isValidFeedUrl(resolved)) {
                            throw IllegalStateException("Redirect target must be https://")
                        }
                        currentUrl = resolved
                        redirects++
                        continue
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("HTTP $code")
                    }
                    return@runCatching readBoundedUtf8(conn)
                } finally {
                    conn.disconnect()
                }
            }
            @Suppress("UNREACHABLE_CODE")
            ""
        }
    }

    private fun readBoundedUtf8(conn: HttpURLConnection): String {
        conn.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (total < MAX_RESPONSE_BYTES) {
                val maxRead = minOf(buffer.size, MAX_RESPONSE_BYTES - total)
                val read = input.read(buffer, 0, maxRead)
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    fun parseFeedXml(
        xml: String,
        sourceName: String,
        nowMs: Long = System.currentTimeMillis()
    ): List<NewsArticle> {
        val cleanedXml = xml.trimStart('\uFEFF').trim()
        if (cleanedXml.isBlank()) return emptyList()
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                isExpandEntityReferences = false
            }
            val builder = factory.newDocumentBuilder().apply {
                // Always block external entity resolution even on Android libcore DOM implementations
                setEntityResolver(EntityResolver { _, _ -> InputSource(StringReader("")) })
            }
            val doc = builder.parse(InputSource(StringReader(cleanedXml)))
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
            var title = cleanText(childText(elem, "title"))
            val link = childText(elem, "link").trim()
            if (title.isEmpty() || !isValidArticleLink(link)) continue
            var desc = cleanText(childText(elem, "description")).take(220)
            var publisher = sourceName
            if (NewsFeeds.isGoogleNews(link)) {
                // Google News: "Headline - Publisher", <source> names the publisher, and the
                // description only repeats the headline.
                val src = cleanText(childText(elem, "source"))
                val cut = title.lastIndexOf(" - ")
                if (src.isNotEmpty()) publisher = src else if (cut > 0) publisher = title.substring(cut + 3)
                if (cut > 0 && title.substring(cut + 3).equals(publisher, ignoreCase = true)) title = title.substring(0, cut)
                // "Dallas Cowboys | Official Site of the Dallas Cowboys" -> "Dallas Cowboys"
                publisher = publisher.substringBefore(" | ").trim()
                desc = ""
            }
            val pubRaw = childText(elem, "pubDate").ifBlank { childText(elem, "dc:date") }
            val publishedMs = parseTimestampMs(pubRaw, fallbackMs = nowMs - i * 60_000L)
            result += NewsArticle(
                id = "${sourceName}|${link}",
                title = title,
                summary = desc,
                linkUrl = link,
                sourceName = publisher,
                publishedAtMs = publishedMs,
                feedName = sourceName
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
            if (title.isEmpty() || !isValidArticleLink(link)) continue
            val summaryRaw = childText(elem, "summary").ifBlank { childText(elem, "content") }
            val summary = cleanText(summaryRaw).take(220)
            val dateRaw = childText(elem, "published").ifBlank { childText(elem, "updated") }
            val publishedMs = parseTimestampMs(dateRaw, fallbackMs = nowMs - i * 60_000L)
            result += NewsArticle(
                id = "${sourceName}|${link}",
                title = title,
                summary = summary,
                linkUrl = link,
                sourceName = sourceName,
                publishedAtMs = publishedMs,
                feedName = sourceName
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

    /**
     * Strips <script>/<style> blocks and HTML tags FIRST, then decodes named and numeric HTML
     * entities in a single pass so literal `<` / `&` characters are never corrupted.
     */
    fun cleanText(raw: String): String {
        if (raw.isBlank()) return ""
        val withoutScripts = scriptStyleRegex.replace(raw, " ")
        val withoutTags = htmlTagRegex.replace(withoutScripts, " ")
        val decoded = entityRegex.replace(withoutTags) { match ->
            val token = match.groupValues[1]
            when {
                token.startsWith("#x", ignoreCase = true) -> {
                    token.drop(2).toIntOrNull(16)?.let { code ->
                        runCatching { String(Character.toChars(code)) }.getOrNull()
                    } ?: match.value
                }
                token.startsWith("#") -> {
                    token.drop(1).toIntOrNull(10)?.let { code ->
                        runCatching { String(Character.toChars(code)) }.getOrNull()
                    } ?: match.value
                }
                else -> namedEntities[token.lowercase()] ?: match.value
            }
        }
        return whitespaceRegex.replace(decoded, " ").trim()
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

    suspend fun fetchEnabledFeedsConcurrent(
        feeds: List<RssFeedSource>,
        nowMs: Long = System.currentTimeMillis(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ): List<NewsArticle> = coroutineScope {
        val enabled = feeds.filter { it.enabled }
        // At most 4 downloads at a time (a dozen at once times out on mobile data),
        // and one retry for a feed that fails.
        val gate = kotlinx.coroutines.sync.Semaphore(4)
        val perFeedLists = enabled.map { feed ->
            async(ioDispatcher) {
                gate.withPermit {
                    val xml = fetchFeedXml(feed.url).getOrNull()
                        ?: run { kotlinx.coroutines.delay(1_500); fetchFeedXml(feed.url).getOrNull() }
                        ?: return@withPermit emptyList<NewsArticle>()
                    parseFeedXml(xml, feed.name, nowMs)
                }
            }
        }.awaitAll()

        // The same story often shows up in several topics; keep its first copy.
        val seenLinks = HashSet<String>()
        val seenTitles = HashSet<String>()
        val collected = mutableListOf<NewsArticle>()
        for (list in perFeedLists) {
            for (article in list) {
                val titleKey = article.title.lowercase().filter { it.isLetterOrDigit() }.take(80)
                if (seenLinks.add(article.linkUrl) && seenTitles.add(titleKey)) {
                    collected += article
                }
            }
        }
        // Every feed keeps its newest 6 even when busy topics would push it past the cap.
        val guaranteed = collected.groupBy { it.feedName }.values.flatMap { list ->
            list.sortedByDescending { it.publishedAtMs }.take(6)
        }.toSet()
        val rest = collected.filter { it !in guaranteed }.sortedByDescending { it.publishedAtMs }
        (guaranteed.toList() + rest.take((MAX_TOTAL_ARTICLES - guaranteed.size).coerceAtLeast(0)))
            .sortedByDescending { it.publishedAtMs }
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
    private var activeFetchJob: Job? = null

    override suspend fun refreshIfStale(feeds: List<RssFeedSource>, force: Boolean) {
        val now = clockMs()
        val current = _newsFlow.value
        val enabled = feeds.filter { it.enabled }
        if (enabled.isEmpty()) {
            activeFetchJob?.cancel()
            _newsFlow.value = NewsUiState(articles = emptyList(), isLoading = false, lastUpdatedMs = now)
            return
        }
        if (!force && current.articles.isNotEmpty() && (now - current.lastUpdatedMs) < CACHE_TTL_MS) {
            return
        }
        if (!force && current.isLoading) return
        if (force) {
            activeFetchJob?.cancel()
        }

        _newsFlow.value = current.copy(isLoading = true, errorMessage = null)
        val enabledNames = enabled.map { it.name }.toSet()
        coroutineScope {
            val job = async(ioDispatcher) {
                runCatching { RssNewsClient.fetchEnabledFeedsConcurrent(enabled, now, ioDispatcher) }
            }
            activeFetchJob = job
            val fetched = job.await()
            fetched.fold(
                onSuccess = { articles ->
                    val filteredPrev = current.articles.filter { it.feedName.ifEmpty { it.sourceName } in enabledNames }
                    // A feed that failed this time (timeout, rate limit) keeps its last headlines.
                    val freshFeeds = articles.map { it.feedName.ifEmpty { it.sourceName } }.toSet()
                    val carried = filteredPrev.filter { it.feedName.ifEmpty { it.sourceName } !in freshFeeds }
                        .filter { prev -> articles.none { it.linkUrl == prev.linkUrl } }
                    val finalArticles = if (articles.isNotEmpty()) (articles + carried).sortedByDescending { it.publishedAtMs } else filteredPrev
                    _newsFlow.value = NewsUiState(
                        articles = finalArticles,
                        isLoading = false,
                        lastUpdatedMs = if (articles.isNotEmpty()) now else current.lastUpdatedMs,
                        errorMessage = if (finalArticles.isEmpty()) "No headlines available right now" else null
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
}
