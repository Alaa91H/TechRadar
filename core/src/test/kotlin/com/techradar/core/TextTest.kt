package com.techradar.core

import com.techradar.core.text.Text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTest {

    @Test
    fun `canonical urls drop tracking parameters and trailing slashes`() {
        assertEquals(
            "https://example.com/article/1",
            Text.canonicalUrl("https://www.example.com/article/1/?utm_source=rss&utm_medium=feed"),
        )
        assertEquals(
            "https://example.com/a?id=7",
            Text.canonicalUrl("https://example.com/a?id=7&fbclid=abc"),
        )
    }

    @Test
    fun `publisher suffix is stripped from aggregated headlines`() {
        assertEquals(
            "OpenAI launches GPT-5",
            Text.stripPublisherSuffix("OpenAI launches GPT-5 - The Verge"),
        )
        assertEquals(
            "OpenAI - a research lab ships a model today",
            Text.stripPublisherSuffix("OpenAI - a research lab ships a model today"),
        )
    }

    @Test
    fun `html is stripped including entities`() {
        val html = "<p>Rust 2027 &amp; the async runtime&nbsp;story</p><script>alert(1)</script>"
        val text = Text.stripHtml(html)
        assertEquals("Rust 2027 & the async runtime story", text)
        assertFalse(text.contains("alert"))
    }

    @Test
    fun `truncation happens on word boundaries`() {
        val text = Text.truncate("one two three four five", 12)
        assertEquals("one two…", text)
        assertEquals("short", Text.truncate("short", 20))
    }

    @Test
    fun `domain extraction handles subdomains`() {
        assertEquals("example.com", Text.host("https://www.example.com/path"))
        assertTrue(Text.stableId("a", "b") == Text.stableId("a", "b"))
        assertFalse(Text.stableId("a", "b") == Text.stableId("a", "c"))
    }
}
