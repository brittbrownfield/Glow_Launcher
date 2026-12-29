package com.glowlauncher.data.catchup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RssNewsClientTest {

    @Test
    fun parsesRss2AndStripsHtmlEntitiesAndUnsafeLinks() {
        val rssXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>Tech Feed</title>
                <item>
                  <title>Pixel &amp; Android 16 Launch</title>
                  <link>https://example.com/pixel-16</link>
                  <description>&lt;p&gt;New &lt;b&gt;OLED&lt;/b&gt; features &amp;amp; updates.&lt;/p&gt;</description>
                  <pubDate>Tue, 29 Dec 2026 14:00:00 GMT</pubDate>
                </item>
                <item>
                  <title>Bad Scheme</title>
                  <link>javascript:alert(1)</link>
                  <description>Ignored</description>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val articles = RssNewsClient.parseFeedXml(rssXml, sourceName = "The Verge", nowMs = 2_000_000_000L)
        assertEquals(1, articles.size)
        val first = articles.first()
        assertEquals("Pixel & Android 16 Launch", first.title)
        assertEquals("https://example.com/pixel-16", first.linkUrl)
        assertEquals("The Verge", first.sourceName)
        assertFalse(first.summary.contains("<p>"))
        assertTrue(first.summary.contains("OLED"))
    }

    @Test
    fun parsesAtomEntriesAndHandlesMalformedXmlGracefully() {
        val atomXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Atom News</title>
              <entry>
                <title>Breaking Space Update</title>
                <link rel="alternate" href="https://example.org/space" />
                <updated>2026-12-29T15:30:00Z</updated>
                <summary>Rocket launched cleanly.</summary>
              </entry>
            </feed>
        """.trimIndent()

        val articles = RssNewsClient.parseFeedXml(atomXml, sourceName = "Ars Technica", nowMs = 2_000_000_000L)
        assertEquals(1, articles.size)
        assertEquals("Breaking Space Update", articles.first().title)
        assertEquals("https://example.org/space", articles.first().linkUrl)

        val broken = RssNewsClient.parseFeedXml("<rss><broken", sourceName = "Broken", nowMs = 2_000_000_000L)
        assertTrue(broken.isEmpty())
    }

    @Test
    fun handlesBomScriptStrippingNumericEntitiesAndHttpsOnlyUrls() {
        val bomXml = "\uFEFF" + """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <item>
                  <title>Don&#8217;t Miss &amp;mdash; 2 &lt; 5 &amp; 8 &gt; 3</title>
                  <link>https://example.com/article</link>
                  <description>&lt;script&gt;alert('xss')&lt;/script&gt;&lt;p&gt;Clean summary &amp;amp; details &#x2014; ready.&lt;/p&gt;</description>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val articles = RssNewsClient.parseFeedXml(bomXml, sourceName = "Tech", nowMs = 2_000_000_000L)
        assertEquals(1, articles.size)
        val first = articles.first()
        assertEquals("Don\u2019t Miss \u2014 2 < 5 & 8 > 3", first.title)
        assertFalse(first.summary.contains("alert"))
        assertFalse(first.summary.contains("<p>"))
        assertTrue(first.summary.contains("Clean summary & details \u2014 ready."))

        assertTrue(RssNewsClient.isValidFeedUrl("https://feeds.arstechnica.com/arstechnica/index"))
        assertFalse(RssNewsClient.isValidFeedUrl("http://example.com/rss.xml"))
        assertFalse(RssNewsClient.isValidFeedUrl("https://"))
        assertFalse(RssNewsClient.isValidFeedUrl("https://example.com/my feed.xml"))
    }

    @Test
    fun googleNewsSplitsPublisherAndDropsRepeatedDescription() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"><channel><title>Tech</title>
            <item><title>Pixel 11 leak shows new camera bar - The Verge</title>
            <link>https://news.google.com/rss/articles/CBMiabc?oc=5</link>
            <pubDate>Tue, 29 Dec 2026 18:00:00 GMT</pubDate>
            <description>&lt;a href="https://news.google.com/rss/articles/CBMiabc"&gt;Pixel 11 leak shows new camera bar&lt;/a&gt;&amp;nbsp;&amp;nbsp;&lt;font color="#6f6f6f"&gt;The Verge&lt;/font&gt;</description>
            <source url="https://www.theverge.com">The Verge</source></item>
            </channel></rss>"""
        val a = RssNewsClient.parseFeedXml(xml, sourceName = "Tech", nowMs = 2_000_000_000_000L).single()
        assertEquals("Pixel 11 leak shows new camera bar", a.title)
        assertEquals("The Verge", a.sourceName)
        assertEquals("Tech", a.feedName)
        assertEquals("", a.summary)
    }
}
