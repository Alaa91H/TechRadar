package com.techradar.core

import com.techradar.core.read.ArticleBlock
import com.techradar.core.read.ArticleBlocks
import com.techradar.core.read.ArticleExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleExtractorTest {

    private val page = """
        <!doctype html><html><head>
          <title>Story</title>
          <meta property="og:image" content="https://cdn.example.com/lead.jpg">
          <meta name="twitter:image" content="https://cdn.example.com/other.jpg">
        </head><body>
          <nav class="site-nav"><a href="/">Home</a><a href="/tech">Tech</a></nav>
          <aside class="newsletter"><p>Subscribe to our newsletter for a weekly digest.</p></aside>
          <div class="share-bar"><p>Share this article</p></div>
          <article>
            <h1>Why open silicon matters</h1>
            <p>The first paragraph explains the shift toward open instruction sets and why
               it changes the economics of building chips for small teams.</p>
            <p>The second paragraph looks at the tooling that made this practical, including
               open standard cell libraries and a mature compiler stack.</p>
            <p>The third paragraph covers the risks: verification cost, certification and the
               long tail of firmware that still assumes a single vendor stack.</p>
            <div class="advert"><p>Advertisement: buy our sponsors product today.</p></div>
          </article>
          <footer><p>All rights reserved. Cookie policy.</p></footer>
        </body></html>
    """.trimIndent()

    @Test
    fun `extracts readable paragraphs and drops site chrome`() {
        val result = ArticleExtractor.extract(page, "https://example.com/story")
        assertNotNull(result)
        val text = result!!.text
        assertTrue(text.contains("open instruction sets"))
        assertTrue(text.contains("verification cost"))
        assertFalse(text.contains("Subscribe to our newsletter"))
        assertFalse(text.contains("Share this article"))
        assertFalse(text.contains("All rights reserved"))
        assertEquals("https://cdn.example.com/lead.jpg", result.imageUrl)
        assertTrue(result.wordCount > 30)
    }

    @Test
    fun `keeps inline images in article order and resolves lazy sources`() {
        val illustrated = """
            <html><head><meta property="og:image" content="https://cdn.example.com/lead.jpg"></head>
            <body><article>
              <h2>Inside the new chip</h2>
              <p>The first paragraph explains the new packaging and why it lowers the power
                 budget enough for thin laptops and handheld consoles alike.</p>
              <figure><img data-src="https://cdn.example.com/inside.jpg" width="900" height="600">
                <figcaption>Inside the package</figcaption></figure>
              <p>The second paragraph compares the memory subsystem with the previous generation
                 and explains the bandwidth gain that matters for local inference workloads.</p>
              <p><img src="/images/chart.png" width="800" height="450" alt="chart">
                 The third paragraph walks through the benchmark methodology, including the
                 thermal limits and the firmware revision used for every measured result.</p>
              <img src="https://cdn.example.com/tiny.gif" width="1" height="1">
            </article></body></html>
        """.trimIndent()

        val result = ArticleExtractor.extract(illustrated, "https://example.com/story")
        assertNotNull(result)
        val images = result!!.blocks
            .filter { it.type == ArticleBlock.IMAGE }
            .map { it.imageUrl }
        assertEquals(
            listOf(
                "https://cdn.example.com/inside.jpg",
                "https://example.com/images/chart.png",
            ),
            images,
        )
        assertEquals(
            listOf("text", "text", "image", "text", "text", "image"),
            result.blocks.map { it.type },
        )
        assertFalse(result.text.contains("inside.jpg"))
        assertEquals(
            result.blocks,
            ArticleBlocks.decode(ArticleBlocks.encode(result.blocks)),
        )
    }

    @Test
    fun `rejects headline lists and category pages`() {
        val links = (1..12).joinToString("\n") {
            "<li><a href='/story/$it'>Apple Watch Series 12 Starts from 56,900 rupees today</a></li>"
        }
        val listPage = "<html><body><main><ul>$links</ul></main></body></html>"
        assertNull(ArticleExtractor.extract(listPage, "https://example.com/tech"))
    }

    @Test
    fun `rejects pages with no real article body`() {
        val login = "<html><body><div class='nav'>Menu</div><p>Please sign in.</p></body></html>"
        assertNull(ArticleExtractor.extract(login, "https://example.com/login"))
        assertNull(ArticleExtractor.extract("", "https://example.com"))
    }

    @Test
    fun `keeps short release-note bullets from markdown containers`() {
        val release = """
            <html><body><div class="markdown-body">
              <h2>Changes</h2>
              <ul>
                <li>Added support for the new protocol and fixed the reconnect issue (#12345)</li>
                <li>Improved startup time on large workspaces and reduced memory use (#12346)</li>
                <li>Fixed a crash when opening settings from the tray menu (#12347)</li>
              </ul>
              <p>Full changelog: v2.4.0...v2.4.1</p>
            </div></body></html>
        """.trimIndent()

        val result = ArticleExtractor.extract(release, "https://github.com/example/app/releases/tag/v2.4.1")
        assertNotNull(result)
        assertTrue(result!!.text.contains("new protocol"))
        assertTrue(result.text.contains("tray menu"))
    }

    @Test
    fun `uses JSON-LD article body when the visible page is a shell`() {
        val body = (1..6).joinToString("\\n\\n") {
            "Paragraph $it explains the architecture, the measured results and the tradeoffs in enough detail for a reader."
        }
        val page = """
            <html><head><script type="application/ld+json">
            {"@graph":[{"@type":"NewsArticle","articleBody":"$body"}]}
            </script></head><body><div id="app"></div></body></html>
        """.trimIndent()

        val result = ArticleExtractor.extract(page, "https://example.com/story")
        assertNotNull(result)
        assertTrue(result!!.text.contains("Paragraph 1"))
        assertTrue(result.text.contains("Paragraph 6"))
        assertTrue(result.text.contains("\n\n"))
        assertFalse(result.text.contains("@graph"))
    }

    @Test
    fun `follows a github release notes link only when it is the whole body`() {
        val html = """
            <html><body><div class="markdown-body">
              <p><a href="https://code.visualstudio.com/updates/v1_149">
                https://code.visualstudio.com/updates/v1_149</a></p>
            </div></body></html>
        """.trimIndent()

        assertEquals(
            "https://code.visualstudio.com/updates/v1_149",
            ArticleExtractor.followUpUrl(html, "https://github.com/microsoft/vscode/releases/tag/1.149.0"),
        )
        assertNull(ArticleExtractor.followUpUrl(html, "https://example.com/story"))
    }
}
