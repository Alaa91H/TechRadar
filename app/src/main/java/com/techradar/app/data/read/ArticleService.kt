package com.techradar.app.data.read

import com.techradar.app.data.local.ArticleContentEntity
import com.techradar.app.data.local.TechRadarDatabase
import com.techradar.core.read.ArticleBlocks
import com.techradar.core.read.ArticleExtractor
import com.techradar.core.translate.HttpFetcher
import kotlinx.coroutines.flow.Flow

/**
 * Full story text, fetched when a story is actually opened and cached in Room.
 *
 * Collection only ever sees headlines and summaries; downloading every article during a
 * sync would multiply traffic and battery for text most readers never open. This service
 * fetches once per story, keeps the result for [TTL_MS], and degrades to the feed summary
 * whenever the page cannot be read (paywall, JS-only page, network failure).
 */
class ArticleService(
    private val db: TechRadarDatabase,
    private val fetcher: HttpFetcher,
    private val now: () -> Long = System::currentTimeMillis,
) {

    fun observe(itemId: String): Flow<ArticleContentEntity?> = db.articles().observe(itemId)

    suspend fun load(itemId: String, force: Boolean = false): ArticleContentEntity? {
        val cached = db.articles().get(itemId)
        // Caches written before schema v5 have no ordered blocks; refetch once so older
        // stories gain their inline images instead of waiting for the two-week TTL.
        val needsBlocks = cached != null && cached.blocksJson.isBlank()
        if (!force && cached != null && !needsBlocks && now() - cached.fetchedAt < TTL_MS) {
            return cached
        }

        val item = db.items().rawById(itemId) ?: return cached
        if (!item.url.startsWith("http")) return cached

        val headers = mapOf(
            "Accept" to "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en,ar;q=0.8",
        )
        val response = runCatching { fetcher.get(item.url, headers) }.getOrNull() ?: return cached
        if (!response.isSuccess) return cached

        val contentType = response.header("content-type").orEmpty().lowercase()
        if (contentType.isNotEmpty() && !contentType.contains("html") && !contentType.contains("text/plain")) {
            return cached
        }

        var extracted = ArticleExtractor.extract(response.body, item.url)
        if (extracted == null) {
            // GitHub release pages (notably VS Code) can contain only a link to the real
            // notes on the product site. Follow that one link when the page had no body.
            val followUp = ArticleExtractor.followUpUrl(response.body, item.url)
            if (followUp != null) {
                val notes = runCatching { fetcher.get(followUp, headers) }.getOrNull()
                if (notes?.isSuccess == true) {
                    extracted = ArticleExtractor.extract(notes.body, followUp)
                }
            }
        }
        val content = extracted ?: return cached
        val article = ArticleContentEntity(
            itemId = itemId,
            text = content.text,
            blocksJson = ArticleBlocks.encode(content.blocks),
            imageUrl = content.imageUrl ?: item.imageUrl,
            wordCount = content.wordCount,
            fetchedAt = now(),
        )
        db.articles().upsert(article)
        return article
    }

    private companion object {
        /** Two weeks: article bodies rarely change, but a page redesign should be re-read. */
        const val TTL_MS = 14L * 24 * 60 * 60 * 1000
    }
}
