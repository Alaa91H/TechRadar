package com.techradar.core

import com.techradar.core.discovery.FeedAutodiscovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedAutodiscoveryTest {

    @Test
    fun `finds a relative rss alternate link`() {
        val html = """
            <html><head>
              <link rel="stylesheet" href="/style.css">
              <link rel="alternate" type="application/rss+xml" title="Feed" href="/feed.xml">
            </head><body></body></html>
        """.trimIndent()
        assertEquals(
            "https://example.com/feed.xml",
            FeedAutodiscovery.feedUrl(html, "https://example.com/blog/"),
        )
    }

    @Test
    fun `finds an absolute atom link and ignores non-feed alternates`() {
        val html = """
            <html><head>
              <link rel="alternate" type="application/json" href="/api.json">
              <link rel="alternate" type="application/atom+xml" href="https://feeds.example.org/atom.xml">
            </head></html>
        """.trimIndent()
        assertEquals(
            "https://feeds.example.org/atom.xml",
            FeedAutodiscovery.feedUrl(html, "https://example.org/"),
        )
    }

    @Test
    fun `returns null when the page advertises no feed`() {
        val html = """<html><head><title>Shop</title></head><body>No feed here</body></html>"""
        assertNull(FeedAutodiscovery.feedUrl(html, "https://example.com/"))
        assertNull(FeedAutodiscovery.feedUrl("not html at all", "https://example.com/"))
    }

    @Test
    fun `proposal keeps the page as homepage and marks it unverified`() {
        val html = """<html><head><link rel="alternate" type="application/rss+xml" href="/rss"></head></html>"""
        val source = FeedAutodiscovery.proposal(html, "https://newlab.example/blog/", "New Lab")
        requireNotNull(source)
        assertEquals("https://newlab.example/blog/", source.homepage)
        assertEquals("https://newlab.example/rss", source.endpoint)
        assertEquals("discovered-newlab-example", source.id)
        assertEquals(com.techradar.core.model.Reliability.UNVERIFIED, source.reliability)
        assertTrue(source.notes!!.contains("اكتُشف"))
    }
}
