package com.techradar.core

import com.techradar.core.feed.FeedParser
import com.techradar.core.model.ItemKind
import com.techradar.core.classify.Classifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class FeedParserTest {

    private val expectedPublished = Instant.parse("2026-12-01T10:00:00Z").toEpochMilli()

    @Test
    fun `strips repeated headline and wordpress footer from summaries`() {
        val xml = """
            <rss><channel><item>
              <title>Invincible VS: Agent Spider joins the roster</title>
              <link>https://xbox.example/agent-spider</link>
              <description>&lt;p&gt;Invincible VS: Agent Spider joins the roster&lt;/p&gt;&lt;p&gt;The new fighter arrives in December.&lt;/p&gt;The post &lt;a href="x"&gt;Invincible VS: Agent Spider joins the roster&lt;/a&gt; appeared first on XBOX Wire.&lt;/p&gt;</description>
              <pubDate>Sat, 05 Dec 2026 10:00:00 GMT</pubDate>
            </item></channel></rss>
        """.trimIndent()
        val entry = FeedParser.parse(xml, "en", Instant.parse("2026-12-06T00:00:00Z").toEpochMilli()).single()
        val summary = entry.summary.orEmpty()
        assertTrue(summary, summary.startsWith("The new fighter"))
        assertFalse("footer survived: $summary", summary.contains("appeared first on"))
        assertFalse("headline repeated: $summary", summary.contains("joins the roster"))
    }

    @Test
    fun `parses an RSS item with image and html summary`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
              <channel>
                <title>Example</title>
                <item>
                  <title>OpenAI launches GPT-5 reasoning model</title>
                  <link>https://example.com/gpt5?utm_source=rss</link>
                  <description>&lt;p&gt;A new model with &lt;b&gt;benchmarks&lt;/b&gt;.&lt;/p&gt;</description>
                  <pubDate>Mon, 01 Dec 2026 10:00:00 GMT</pubDate>
                  <enclosure url="https://example.com/cover.jpg" type="image/jpeg" />
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val entries = FeedParser.parse(xml, "en")
        assertEquals(1, entries.size)
        val entry = entries.first()
        assertEquals("OpenAI launches GPT-5 reasoning model", entry.title)
        assertEquals("https://example.com/gpt5?utm_source=rss", entry.link)
        assertEquals("A new model with benchmarks .", entry.summary)
        assertEquals("https://example.com/cover.jpg", entry.imageUrl)
        assertEquals(expectedPublished, entry.publishedAt)
        assertEquals("en", entry.language)
    }

    @Test
    fun `parses an Atom entry`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Blog</title>
              <entry>
                <title>CVE-2026-9999 critical flaw patched</title>
                <link rel="alternate" href="https://example.org/security/cve" />
                <summary>Patched in version 2.4.1</summary>
                <updated>2026-11-30T08:30:00Z</updated>
              </entry>
            </feed>
        """.trimIndent()

        val entries = FeedParser.parse(xml, null)
        assertEquals(1, entries.size)
        assertEquals("https://example.org/security/cve", entries[0].link)
        assertEquals(Instant.parse("2026-11-30T08:30:00Z").toEpochMilli(), entries[0].publishedAt)
        assertEquals("CVE-2026-9999 critical flaw patched", entries[0].title)
    }

    @Test
    fun `classifies a parsed item end to end`() {
        val xml = """
            <rss version="2.0"><channel><item>
              <title>CVE-2026-1234 exploited in the wild</title>
              <link>https://example.com/advisory</link>
              <description>Critical remote code execution in a VPN appliance.</description>
              <pubDate>Mon, 01 Dec 2026 10:00:00 GMT</pubDate>
            </item></channel></rss>
        """.trimIndent()
        val entry = FeedParser.parse(xml, "en").first()
        val classification = Classifier().classify(entry.title, entry.summary)
        assertEquals(ItemKind.VULNERABILITY, classification.kind)
        assertTrue(classification.topics.contains("security-vulns"))
    }

    @Test
    fun `missing dates fall back instead of dropping the entry`() {
        val xml = """
            <rss version="2.0"><channel><item>
              <title>No date here</title>
              <link>https://example.com/no-date</link>
            </item></channel></rss>
        """.trimIndent()
        val entries = FeedParser.parse(xml, "en", now = 42L)
        assertEquals(1, entries.size)
        assertNotNull(entries.first().link)
        assertEquals(42L, entries.first().publishedAt)
    }

    @Test
    fun `empty or broken input yields no entries`() {
        assertTrue(FeedParser.parse("", "en").isEmpty())
        assertTrue(FeedParser.parse("<html><body>not a feed</body></html>", "en").isEmpty())
    }

    @Test
    fun `html in the summary is stripped for display`() {
        val xml = """
            <rss version="2.0"><channel><item>
              <title>Kernel update</title>
              <link>https://example.com/k</link>
              <description>&lt;div&gt;&lt;p&gt;Version 6.18 ships&lt;/p&gt;&lt;/div&gt;</description>
            </item></channel></rss>
        """.trimIndent()
        val summary = FeedParser.parse(xml, "en").first().summary
        assertEquals("Version 6.18 ships", summary)
    }
}
