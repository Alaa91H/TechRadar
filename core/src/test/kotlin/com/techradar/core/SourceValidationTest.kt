package com.techradar.core

import com.techradar.core.taxonomy.SourceValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class SourceValidationTest {

    private fun invalid(url: String): String {
        val verdict = SourceValidation.check(url)
        assertTrue("expected invalid: $url (got $verdict)", verdict is SourceValidation.Verdict.Invalid)
        return (verdict as SourceValidation.Verdict.Invalid).reason
    }

    private fun valid(url: String) {
        assertEquals(url, SourceValidation.Verdict.Valid, SourceValidation.check(url))
    }

    @Test
    fun `accepts public https feeds`() {
        valid("https://blog.cloudflare.com/rss/")
        valid("https://example.com/feed")
        valid("https://feeds.feedburner.com/TheHackersNews")
        valid("https://news.example.co.uk/rss.xml?lang=en")
    }

    @Test
    fun `rejects plaintext and non http schemes`() {
        invalid("http://example.com/feed")
        invalid("javascript:alert(1)")
        invalid("file:///etc/passwd")
        invalid("ftp://example.com/feed")
        invalid("tg://resolve?domain=x")
    }

    @Test
    fun `rejects loopback and private network hosts`() {
        listOf(
            "https://localhost/feed",
            "https://127.0.0.1/feed",
            "https://192.168.1.10/feed",
            "https://10.0.0.5/rss.xml",
            "https://172.16.4.4/feed",
            "https://169.254.1.1/feed",
            "https://nas.local/feed",
            "https://[::1]/feed",
        ).forEach { invalid(it) }
    }

    @Test
    fun `rejects embedded credentials and unusable urls`() {
        invalid("https://user:pass@example.com/feed")
        invalid("")
        invalid("   ")
        invalid("not a url")
        invalid("https://" + "a".repeat(SourceValidation.MAX_LENGTH) + "/feed")
    }

    @Test
    fun `normalizes host case and trailing slashes`() {
        assertEquals(
            "https://example.com/feed.xml",
            SourceValidation.normalize("  HTTPS://Example.COM/feed.xml/  "),
        )
        assertEquals(
            "https://example.com/feed?x=1",
            SourceValidation.normalize("https://example.com/feed?x=1#section"),
        )
        assertNull(SourceValidation.normalize("::not a url::"))
        assertTrue(SourceValidation.normalize("https://example.com/feed/")!!.let { URI(it).host == "example.com" })
    }

    @Test
    fun `feed shape check separates feeds from web pages`() {
        listOf(
            "https://example.com/feed",
            "https://example.com/blog/feed/",
            "https://example.com/rss",
            "https://example.com/index.xml",
            "https://example.com/news.atom",
            "https://feeds.feedburner.com/TheHackersNews",
            "https://example.com/blog?format=rss",
        ).forEach { assertTrue("should look like a feed: $it", SourceValidation.looksLikeFeed(it)) }
        listOf(
            "https://example.com/",
            "https://example.com/news/2026/12/06/story",
            "https://example.com/about",
        ).forEach { assertFalse("should not look like a feed: $it", SourceValidation.looksLikeFeed(it)) }
    }
}
