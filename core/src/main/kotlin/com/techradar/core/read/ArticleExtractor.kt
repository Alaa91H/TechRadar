package com.techradar.core.read

import com.techradar.core.text.Text
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI

/**
 * One piece of a story in the order the publisher laid it out. Text and images share a
 * list so the reader can rebuild the original flow instead of stacking every image at
 * the end of the page.
 */
@Serializable
data class ArticleBlock(
    val type: String,
    val text: String = "",
    val imageUrl: String = "",
) {
    companion object {
        const val TEXT = "text"
        const val IMAGE = "image"
    }
}

/** The readable body of a story page, plus its images in document order. */
data class ArticleText(
    val text: String,
    val imageUrl: String?,
    val wordCount: Int,
    val blocks: List<ArticleBlock> = emptyList(),
) {
    val readingMinutes: Int get() = (wordCount / 200).coerceAtLeast(1)
}

/** Compact JSON storage for cached blocks; unknown fields survive an app downgrade. */
object ArticleBlocks {

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(blocks: List<ArticleBlock>): String = json.encodeToString(blocks)

    fun decode(raw: String?): List<ArticleBlock> =
        raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { json.decodeFromString<List<ArticleBlock>>(it) }.getOrNull() }
            .orEmpty()
}

/**
 * Extracts the article body from a publisher page without shipping a full readability
 * port.
 *
 * Real pages are messy in a few recurring ways: prose lives in `.markdown-body` or a
 * release-notes container, a story is split across several sibling `<article>` blocks,
 * and the wrapper around the prose is full of navigation links. Choosing a container by
 * raw text length alone therefore rejects good pages (or keeps the navigation). This
 * extractor scores candidates by their readable paragraph/list text, accepts high link
 * density at the wrapper as long as the individual blocks are clean, and keeps text,
 * headings, lists and images in document order.
 *
 * Deliberately conservative: a page that yields less than [MIN_CHARS] of real prose is
 * rejected, so the reader keeps the feed summary instead of showing boilerplate.
 */
object ArticleExtractor {

    private const val MIN_CHARS = 400
    private const val MAX_CHARS = 26_000
    private const val MIN_PARAGRAPH = 40
    private const val MIN_LIST_ITEM = 18
    private const val MAX_IMAGES = 24

    /** Above this share of link text a single block is navigation, not prose. */
    private const val MAX_BLOCK_LINK_DENSITY = 0.5

    private const val JUNK_TAGS =
        "script, style, noscript, iframe, form, button, input, select, textarea, svg, canvas, " +
            "nav, aside, header, footer"

    private const val CONTENT_SELECTOR =
        "article, main, [role=main], [itemprop=articleBody], " +
            ".markdown-body, [data-testid=markdown-body], .post-content, .entry-content, " +
            ".article-body, .article-content, .article__body, .story-body, .story-content, " +
            ".content-body, .post-body, .c-entry-content, .prose, .rich-text, .release-body, " +
            ".release-notes, .changelog, .blog-post-content, .post__content, " +
            "[id=article-body], [id=post-content]"

    private val CONTENT_CLASS_MARKERS = listOf(
        "markdown-body", "post-content", "entry-content", "article-body", "article-content",
        "article__body", "story-body", "story-content", "content-body", "post-body",
        "c-entry-content", "prose", "rich-text", "release-body", "release-notes", "changelog",
        "blog-post-content", "post__content",
    )

    /** Containers whose short, link-heavy bullets are still the actual release notes. */
    private val RELEASE_MARKERS = listOf("markdown-body", "release-body", "release-notes", "changelog")

    private val JUNK_MARKERS = Regex(
        """(?i)(^|[-_ ])(nav|navbar|menu|sidebar|share|sharing|social|comment|comments|promo|newsletter|subscribe|signup|cookie|consent|related|recommend|outbrain|taboola|advert|ads?|banner|footer|masthead|breadcrumb|paywall|popup|modal)([-_ ]|$)""",
    )

    private val BOILERPLATE = listOf(
        "sign up for", "subscribe to", "advertisement", "share this", "follow us on",
        "all rights reserved", "cookie policy", "privacy policy", "terms of service",
        "read more:", "click here", "watch the video", "listen to this article",
        "this article was originally published", "there was an error while loading",
        "please reload this page", "enable javascript", "javascript is disabled",
        "sign in to continue", "create a free account", "subscribe to continue",
        "404 not found", "page not found", "access denied", "content is not available",
    )

    private val BLOCK_CHILDREN = setOf("p", "div", "section", "article", "ul", "ol", "li", "table", "blockquote")

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun extract(html: String, baseUrl: String): ArticleText? {
        if (html.isBlank()) return null
        val document = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull() ?: return null
        // JSON-LD is sometimes the only copy of the body on client-rendered pages, and
        // scripts are removed below before the DOM is scored.
        val structuredBody = jsonLdBody(document)

        document.select(JUNK_TAGS).remove()
        document.select("[role=banner], [role=contentinfo], [role=navigation], [role=complementary]").remove()
        document.select("[class], [id]").forEach { element ->
            // Layout classes on <body> ("has-navbar-fixed-top", "footer-visible") are not
            // page chrome themselves; removing the body would delete the whole story.
            if (element.tagName() == "html" || element.tagName() == "body") return@forEach
            val marker = element.className() + " " + element.id()
            if (JUNK_MARKERS.containsMatchIn(marker)) element.remove()
        }

        val image = leadImage(document)
        val best = chooseBest(candidates(document))
        if (best != null) {
            val result = contentBlocks(best)
            val text = textOf(result.blocks)
            if (isValid(result, text, best)) {
                return finish(result.blocks, image)
            }
        }

        // A structured body is a clean fallback for pages whose visible DOM was only a
        // shell (or whose content container was removed with a cookie/paywall overlay).
        val body = structuredBody?.takeIf { it.length >= MIN_CHARS } ?: return null
        val blocks = structuredBlocks(body)
        val text = textOf(blocks)
        if (text.length < MIN_CHARS) return null
        val extras = inlineImages(document.selectFirst("article") ?: document.body())
            .filter { it != image }
            .take(MAX_IMAGES)
            .map { ArticleBlock(ArticleBlock.IMAGE, imageUrl = it) }
        return finish(blocks + extras, image)
    }

    /**
     * GitHub release pages sometimes contain only a link to the real notes (VS Code does
     * this on every release). The reader follows that one link only when the page itself
     * produced no article text, so it never wanders away from an ordinary story.
     */
    fun followUpUrl(html: String, baseUrl: String): String? {
        val host = runCatching { URI(baseUrl).host }.getOrNull() ?: return null
        if (!host.equals("github.com", ignoreCase = true) && !host.endsWith(".github.com", ignoreCase = true)) {
            return null
        }
        val document = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull() ?: return null
        val scope = document.selectFirst(".markdown-body, [data-testid=markdown-body]")
            ?: return null
        val anchor = scope.select("a[href]").firstOrNull { link ->
            val text = link.text().trim()
            text.startsWith("http", ignoreCase = true) ||
                text.contains("release notes", ignoreCase = true) ||
                text.contains("changelog", ignoreCase = true) ||
                text.contains("what's new", ignoreCase = true)
        } ?: return null
        return anchor.absUrl("href")
            .takeIf { it.startsWith("http") && it != baseUrl }
    }

    private fun finish(blocks: List<ArticleBlock>, image: String?): ArticleText {
        val kept = trimBlocks(blocks, MAX_CHARS)
        val text = textOf(kept)
        return ArticleText(
            text = text,
            imageUrl = image,
            wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() },
            blocks = kept,
        )
    }

    private fun candidates(document: Document): List<Element> {
        val found = mutableListOf<Element>()
        found += document.select(CONTENT_SELECTOR)
        found += document.body()
        return found.distinct()
    }

    /**
     * Prefer an article-shaped container when it carries a substantial share of the
     * page's prose, but fall back to the densest wrapper when a page splits its story
     * into several sibling articles (Discord, some CMSes) and no single article is large
     * enough on its own.
     */
    private fun chooseBest(candidates: List<Element>): Element? {
        val withText = candidates.filter { it.text().length >= 80 }
        if (withText.isEmpty()) return null
        // A release-notes container is the body even when the whole release is only a few
        // bullets, and even when the surrounding GitHub page is much larger.
        val release = withText.filter(::isReleaseContainer)
        if (release.isNotEmpty()) return release.maxByOrNull(::candidateScore)
        val topText = withText.maxOf { it.text().length }
        val semantic = withText.filter { isSemantic(it) && it.text().length >= topText * 0.45 }
        val pool = semantic.ifEmpty { withText }
        return pool.maxByOrNull(::candidateScore)
    }

    private fun candidateScore(element: Element): Double {
        val total = element.text().length
        val readable = readableTextLength(element)
        val base = if (readable >= MIN_CHARS) readable.toDouble() else total * 0.55
        val bonus = when {
            element.attr("itemprop") == "articleBody" -> 1.55
            element.tagName() == "article" -> 1.45
            CONTENT_CLASS_MARKERS.any { element.className().contains(it, ignoreCase = true) } -> 1.5
            element.tagName() == "main" || element.attr("role") == "main" -> 1.2
            else -> 1.0
        }
        return base * bonus * (1.0 - linkDensity(element).coerceIn(0.0, 0.7))
    }

    private fun isSemantic(element: Element): Boolean =
        element.tagName() == "article" ||
            element.tagName() == "main" ||
            element.attr("role") == "main" ||
            element.attr("itemprop") == "articleBody" ||
            CONTENT_CLASS_MARKERS.any { element.className().contains(it, ignoreCase = true) }

    private fun readableTextLength(root: Element): Int =
        root.select("p, li, blockquote, h2, h3, h4")
            .asSequence()
            .filter { linkDensity(it) <= MAX_BLOCK_LINK_DENSITY }
            .sumOf { it.text().length }

    private data class BlockResult(val blocks: List<ArticleBlock>, val structured: Boolean)

    /**
     * Walks the chosen container once, so a paragraph and the figure that follows it keep
     * their relative order. Lazy-loading attributes and srcset are accepted because most
     * publishers no longer put the real URL in `src`.
     */
    private fun contentBlocks(root: Element): BlockResult {
        val blocks = mutableListOf<ArticleBlock>()
        val seenImages = HashSet<String>()
        val relaxed = isReleaseContainer(root)

        fun addImage(url: String?) {
            if (url == null || seenImages.size >= MAX_IMAGES) return
            if (seenImages.add(url)) blocks += ArticleBlock(ArticleBlock.IMAGE, imageUrl = url)
        }

        fun addText(value: String?) {
            if (value == null) return
            val previous = blocks.lastOrNull()
            if (previous?.type == ArticleBlock.TEXT && previous.text == value) return
            blocks += ArticleBlock(ArticleBlock.TEXT, text = value)
        }

        root.select("p, h2, h3, h4, blockquote, li, figure, img").forEach { node ->
            when (node.tagName()) {
                "img" -> {
                    // A figure is handled as a unit below, so its nested img is not repeated.
                    if (node.parents().any { it.tagName() == "figure" }) return@forEach
                    addImage(node.imageSource())
                }
                "figure" -> addImage(node.figureSource())
                "blockquote" -> {
                    // When the quote contains paragraphs those are walked individually;
                    // otherwise keep its full text.
                    if (node.selectFirst("p") == null) addText(node.readableText(relaxed = relaxed))
                }
                "li" -> {
                    // Leaf list items are release-note bullets, changelog entries and article
                    // lists. A parent li with nested lis would duplicate its children.
                    // `select` includes the node itself, so exclude it explicitly.
                    val hasNestedBlock = node.select("li, p").any { it !== node }
                    if (!hasNestedBlock) addText(node.readableText(MIN_LIST_ITEM, relaxed))
                }
                else -> addText(node.readableText(relaxed = relaxed))
            }
        }
        val structured = blocks.count { it.type == ArticleBlock.TEXT }
        if (structured >= 2) return BlockResult(blocks, true)
        if (structured == 1 && blocks.first { it.type == ArticleBlock.TEXT }.text.length >= MIN_CHARS) {
            return BlockResult(blocks, true)
        }

        // Some sites put every sentence in a div. Use leaf divs/sections rather than the
        // whole page text, which would also swallow the header and related cards.
        val leaf = root.select("div, section")
            .asSequence()
            .filter { element ->
                element.children().none { child -> child.tagName() in BLOCK_CHILDREN }
            }
            .mapNotNull { it.readableText() }
            .take(120)
            .toList()
        if (leaf.size >= 2) {
            return BlockResult(withImages(leaf, root, blocks, seenImages), false)
        }

        val fallback = root.wholeText()
            .split('\n')
            .map { Text.collapse(it) }
            .filter { it.length >= MIN_PARAGRAPH && !isNoise(it) }
            .take(120)
        if (fallback.isEmpty()) return BlockResult(emptyList(), false)
        return BlockResult(withImages(fallback, root, blocks, seenImages), false)
    }

    private fun withImages(
        lines: List<String>,
        root: Element,
        alreadyFound: List<ArticleBlock>,
        seenImages: Set<String>,
    ): List<ArticleBlock> {
        val text = lines.map { ArticleBlock(ArticleBlock.TEXT, text = it) }
        val existing = alreadyFound.filter { it.type == ArticleBlock.IMAGE }.map { it.imageUrl }.toSet()
        val extras = inlineImages(root)
            .filter { it !in existing && it !in seenImages }
            .take(MAX_IMAGES)
            .map { ArticleBlock(ArticleBlock.IMAGE, imageUrl = it) }
        return text + extras
    }

    private fun isValid(result: BlockResult, text: String, root: Element): Boolean {
        val relaxed = isReleaseContainer(root)
        val minimum = if (relaxed) 80 else MIN_CHARS
        if (text.length < minimum) return false
        val textBlocks = result.blocks.filter { it.type == ArticleBlock.TEXT }
        if (textBlocks.isEmpty()) return false
        if (result.structured) {
            // Blocks already passed the per-paragraph link-density filter, so one long
            // paragraph or a release-note list is enough. Error shells stay below the floor.
            return textBlocks.any { it.text.length >= if (relaxed) 10 else MIN_PARAGRAPH }
        }
        // Fallback text has no original element to inspect, so require sentence-like lines.
        val prose = textBlocks.count { endsSentence(it.text) }
        return prose > 0 && prose * 2 >= textBlocks.size
    }

    private fun isReleaseContainer(root: Element): Boolean =
        RELEASE_MARKERS.any { marker -> root.className().contains(marker, ignoreCase = true) } ||
            root.id().contains("release", ignoreCase = true)

    /** Open Graph first, then the first real inline image of the story. */
    private fun leadImage(document: Document): String? {
        val selectors = listOf(
            "meta[property=og:image]",
            "meta[property=og:image:secure_url]",
            "meta[name=twitter:image]",
            "meta[name=twitter:image:src]",
            "meta[itemprop=image]",
        )
        for (selector in selectors) {
            val content = document.selectFirst(selector)?.attr("content").orEmpty().trim()
            if (content.startsWith("http") && usableImage(content)) return content
        }
        val scope = document.selectFirst("article") ?: document.body()
        return inlineImages(scope).firstOrNull()
    }

    private fun inlineImages(scope: Element): List<String> =
        scope.select("img")
            .asSequence()
            .mapNotNull { it.imageSource() }
            .distinct()
            .take(MAX_IMAGES)
            .toList()

    private fun Element.imageSource(): String? {
        val width = attr("width").toIntOrNull()
        val height = attr("height").toIntOrNull()
        if ((width != null && width < 160) || (height != null && height < 120)) return null
        val attributes = listOf(
            "src", "data-src", "data-lazy-src", "data-original", "data-url", "data-lazy",
        )
        for (attribute in attributes) {
            val url = absUrl(attribute).trim()
            if (url.isNotEmpty() && usableImage(url)) return url
        }
        val srcset = attr("srcset").ifBlank { attr("data-srcset") }
        return srcsetCandidate(srcset, baseUri())?.takeIf { usableImage(it) }
    }

    private fun Element.figureSource(): String? {
        selectFirst("img")?.imageSource()?.let { return it }
        val srcset = selectFirst("source[srcset]")?.attr("srcset").orEmpty()
            .ifBlank { selectFirst("source[data-srcset]")?.attr("data-srcset").orEmpty() }
        return srcsetCandidate(srcset, baseUri())?.takeIf { usableImage(it) }
    }

    private fun srcsetCandidate(srcset: String, baseUri: String): String? {
        // srcset lists low-to-high density/width candidates; the largest one is the
        // closest to what the publisher showed on the original page.
        val best = srcset.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .maxByOrNull { entry ->
                entry.substringAfterLast(' ', "")
                    .removeSuffix("w")
                    .removeSuffix("x")
                    .toFloatOrNull() ?: 0f
            } ?: return null
        val raw = best.substringBefore(' ').trim()
        if (raw.isBlank()) return null
        return when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http") -> raw
            else -> runCatching { URI(baseUri).resolve(raw).toString() }.getOrNull()
        }
    }

    private fun usableImage(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http") &&
            !lower.contains("data:image") &&
            !lower.endsWith(".svg") &&
            !lower.contains("pixel") &&
            !lower.contains("/1x1") &&
            !lower.contains("spacer")
    }

    private fun Element.readableText(minChars: Int = MIN_PARAGRAPH, relaxed: Boolean = false): String? {
        val value = Text.collapse(text())
        if (isNoise(value)) return null
        // A paragraph that is mostly a link is navigation or a related-story teaser. In a
        // release-notes container, however, bullets often link to their commit or issue.
        val maxDensity = if (relaxed) 1.0 else MAX_BLOCK_LINK_DENSITY
        if (linkDensity(this) > maxDensity) return null
        val heading = tagName() in setOf("h2", "h3", "h4")
        val minLength = when {
            heading -> 12
            relaxed -> minOf(minChars, 10)
            else -> minChars
        }
        if (value.length < minLength) return null
        val words = value.count { it == ' ' } + 1
        val minWords = if (relaxed) 4 else 12
        if (!heading && words < minWords && !endsSentence(value)) return null
        return value
    }

    private fun trimBlocks(blocks: List<ArticleBlock>, maxChars: Int): List<ArticleBlock> {
        val kept = mutableListOf<ArticleBlock>()
        var used = 0
        for (block in blocks) {
            if (block.type == ArticleBlock.IMAGE) {
                kept += block
                continue
            }
            if (used + block.text.length > maxChars) {
                val room = maxChars - used
                if (room > 120) {
                    kept += block.copy(text = block.text.take(room).substringBeforeLast(' ') + "…")
                }
                break
            }
            kept += block
            used += block.text.length + 2
        }
        return kept
    }

    private fun linkDensity(element: Element): Double {
        val total = element.text().length
        if (total == 0) return 1.0
        val linked = element.select("a").sumOf { it.text().length }
        return linked.toDouble() / total
    }

    private fun endsSentence(text: String): Boolean {
        val trimmed = text.trimEnd()
            .trimEnd('"', '\'', '”', '’', '»', ')', ']', '}')
        return trimmed.endsWith('.') || trimmed.endsWith('!') || trimmed.endsWith('?') ||
            trimmed.endsWith('…') || trimmed.endsWith('。') || trimmed.endsWith('؟')
    }

    private fun isNoise(text: String): Boolean {
        if (text.isBlank()) return true
        val lower = text.lowercase()
        return BOILERPLATE.any { phrase -> lower.startsWith(phrase) || (lower.length < 120 && lower.contains(phrase)) }
    }

    private fun textOf(blocks: List<ArticleBlock>): String =
        blocks.filter { it.type == ArticleBlock.TEXT }
            .joinToString("\n\n") { it.text }
            .trim()

    private fun jsonLdBody(document: Document): String? {
        var best: String? = null
        document.select("script[type=application/ld+json]").forEach { script ->
            val root = runCatching { json.parseToJsonElement(script.data()) }.getOrNull()
                ?: return@forEach
            val bodies = mutableListOf<String>()
            collectArticleBodies(root, bodies)
            bodies.maxByOrNull { it.length }?.let { candidate ->
                if (candidate.length > (best?.length ?: 0)) best = candidate
            }
        }
        return best?.let(::normaliseStructuredBody)?.takeIf { it.length >= MIN_CHARS }
    }

    private fun collectArticleBodies(element: JsonElement, output: MutableList<String>) {
        when (element) {
            is JsonObject -> element.forEach { (key, value) ->
                if (key == "articleBody" && value is JsonPrimitive && value.isString) {
                    output += value.content
                } else {
                    collectArticleBodies(value, output)
                }
            }
            is JsonArray -> element.forEach { collectArticleBodies(it, output) }
            else -> Unit
        }
    }

    private fun normaliseStructuredBody(raw: String): String {
        val value = raw.trim()
        if (value.contains("<p", ignoreCase = true) || value.contains("<br", ignoreCase = true)) {
            val fragment = Jsoup.parseBodyFragment(value).body()
            return fragment.select("p, li, h2, h3, h4, blockquote")
                .map { Text.collapse(it.text()) }
                .filter { it.isNotBlank() && !isNoise(it) }
                .joinToString("\n\n")
        }
        return value
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("[\\t ]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun structuredBlocks(body: String): List<ArticleBlock> =
        body.split(Regex("\\n\\s*\\n"))
            .map { Text.collapse(it) }
            .filter { it.length >= 20 && !isNoise(it) }
            .map { ArticleBlock(ArticleBlock.TEXT, text = it) }
}
