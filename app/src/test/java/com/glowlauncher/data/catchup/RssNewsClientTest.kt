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
}
