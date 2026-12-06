package com.techradar.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.techradar.app.data.local.Mappers
import com.techradar.app.data.local.TechRadarDatabase
import com.techradar.app.data.local.TranslationEntity
import com.techradar.app.data.read.ArticleService
import com.techradar.app.data.repo.FeedSort
import com.techradar.app.data.repo.ItemRepository
import com.techradar.app.data.repo.Seeder
import com.techradar.app.data.settings.AppSettings
import com.techradar.app.data.sync.Collector
import com.techradar.core.model.Reliability
import com.techradar.core.model.Source
import com.techradar.core.model.SourceEngine
import com.techradar.core.model.SourceKind
import com.techradar.core.translate.HttpFetcher
import com.techradar.core.translate.HttpResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * End-to-end check of the collection pipeline against real Room queries: ingestion,
 * event merging, classification, offer extraction, translation join and favourites.
 * Runs on a device or emulator (`connectedDebugAndroidTest`).
 */
@RunWith(AndroidJUnit4::class)
class CollectorIntegrationTest {

    private lateinit var db: TechRadarDatabase
    private val now = Instant.parse("2026-12-06T12:00:00Z").toEpochMilli()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TechRadarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private class FakeFetcher(private val bodies: Map<String, String>) : HttpFetcher {
        override suspend fun get(url: String, headers: Map<String, String>): HttpResult =
            bodies[url]?.let { HttpResult(200, it) } ?: HttpResult(404, "", "missing")

        override suspend fun post(
            url: String,
            body: String,
            contentType: String,
            headers: Map<String, String>,
        ): HttpResult = HttpResult(404, "", "missing")
    }

    private suspend fun collector(feeds: Map<String, String>): Collector {
        val seeder = Seeder(db)
        seeder.seedCatalogue(now)
        db.sources().allNow().forEach { db.sources().setEnabled(it.id, false) }
        val alpha = Source(
            id = "alpha",
            name = "Alpha Labs",
            homepage = "https://alpha.test",
            engine = SourceEngine.RSS,
            endpoint = "https://alpha.test/feed",
            kind = SourceKind.OFFICIAL,
            reliability = Reliability.OFFICIAL,
            language = "en",
            topics = listOf("ai-models"),
        )
        val beta = Source(
            id = "beta",
            name = "Beta Wire",
            homepage = "https://beta.test",
            engine = SourceEngine.RSS,
            endpoint = "https://beta.test/feed",
            kind = SourceKind.NEWS,
            reliability = Reliability.ESTABLISHED,
            language = "en",
        )
        db.sources().upsert(Mappers.sourceEntity(alpha, origin = "USER"))
        db.sources().upsert(Mappers.sourceEntity(beta, origin = "USER"))
        return Collector(
            fetcher = FakeFetcher(feeds),
            db = db,
            settingsProvider = { AppSettings() },
            seeder = seeder,
            now = { now },
        )
    }

    private fun rss(vararg items: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>
           <rss version="2.0"><channel><title>feed</title>${items.joinToString("")}</channel></rss>"""

    private fun item(title: String, link: String, description: String, date: String): String =
        """<item><title>$title</title><link>$link</link>
           <description>$description</description><pubDate>$date</pubDate></item>"""

    @Test
    fun collectsClassifiesAndMergesTheSameEventAcrossSources() = runBlocking {
        val collector = collector(
            mapOf(
                "https://alpha.test/feed" to rss(
                    item(
                        "OpenAI launches GPT-5 reasoning model",
                        "https://alpha.test/gpt5",
                        "A new model with strong benchmarks.",
                        "Sat, 05 Dec 2026 10:00:00 GMT",
                    ),
                    item(
                        "Mistral offers a free tier until 2026-12-31",
                        "https://alpha.test/offer",
                        "Free tier for developers, no key required.",
                        "Sat, 05 Dec 2026 09:00:00 GMT",
                    ),
                ),
                "https://beta.test/feed" to rss(
                    item(
                        "OpenAI's GPT-5 launch brings a new reasoning model",
                        "https://beta.test/gpt5",
                        "Another take on the launch.",
                        "Sat, 05 Dec 2026 11:00:00 GMT",
                    ),
                    item(
                        "Critical CVE-2026-9999 in OpenSSH",
                        "https://beta.test/cve",
                        "Remote code execution flaw, patch available.",
                        "Sat, 05 Dec 2026 12:00:00 GMT",
                    ),
                ),
            ),
        )

        val result = collector.collect()

        assertEquals(3, result.inserted)
        assertEquals(1, result.duplicates)
        assertEquals(2, result.sourcesOk)
        assertEquals(0, result.sourcesFailed)
        // The UI bar is driven by this flow: every source must be accounted for.
        assertEquals(2, collector.progress.value.done)
        assertEquals(2, collector.progress.value.total)
        assertEquals(3, collector.progress.value.inserted)
        assertEquals(false, collector.progress.value.active)

        val stored = db.items().recent(0, 100)
        assertEquals(3, stored.size)

        val gpt = stored.first { it.title.contains("GPT-5") }
        // A "reasoning model" headline is legitimately both; the strongest phrase wins.
        assertTrue(gpt.topics.contains("ai-models"))
        assertTrue(gpt.topics.contains("ai-reasoning"))
        assertEquals("ai-reasoning", gpt.primaryTopic)
        assertEquals(2, gpt.corroboration)

        val cve = stored.first { it.tags.contains("CVE-2026-9999") }
        assertEquals("VULNERABILITY", cve.kind)

        val offers = db.offers().active(now)
        assertEquals(1, offers.size)
        assertNotNull(offers.first().endsAt)
        assertNotNull(offers.first().verifiedAt)

        // Companies are discovered from coverage, not seeded: OpenAI appears twice, and
        // unrelated words never become companies.
        val companies = db.companies().allNow()
        val openai = companies.firstOrNull { it.id == "openai" }
        assertNotNull("expected a discovered OpenAI company", openai)
        // Two OpenAI stories collapsed into one card, so the company is mentioned once.
        assertEquals(1, openai!!.mentions)
        assertTrue(companies.none { it.id == "cve-2026-9999" })

        // Re-running the same feeds must not inflate the counter: duplicates are old
        // coverage, and only newly stored rows count as mentions.
        collector.collect()
        assertEquals(1, db.companies().allNow().first { it.id == "openai" }.mentions)
        assertEquals(3, db.items().count())
    }

    @Test
    fun feedJoinsReaderTranslationAndFavouritesSurvive() = runBlocking {
        val collector = collector(
            mapOf(
                "https://alpha.test/feed" to rss(
                    item(
                        "OpenAI launches GPT-5 reasoning model",
                        "https://alpha.test/gpt5",
                        "A new model with strong benchmarks.",
                        "Sat, 05 Dec 2026 10:00:00 GMT",
                    ),
                ),
                "https://beta.test/feed" to rss(
                    item(
                        "Critical CVE-2026-9999 in OpenSSH",
                        "https://beta.test/cve",
                        "Remote code execution flaw, patch available.",
                        "Sat, 05 Dec 2026 12:00:00 GMT",
                    ),
                ),
            ),
        )
        collector.collect()

        val repository = ItemRepository(db)
        val stored = db.items().recent(0, 10).first { it.title.contains("GPT-5") }
        db.translations().upsert(
            TranslationEntity(
                itemId = stored.id,
                language = "ar",
                title = "أطلق OpenAI نموذج GPT-5 للاستدلال",
                summary = "ملخص عربي",
                provider = "mymemory",
                createdAt = now,
            ),
        )

        val feed = repository.feed("", "ar", FeedSort.SMART).first()
        val translated = feed.first { it.item.id == stored.id }
        assertEquals("أطلق OpenAI نموذج GPT-5 للاستدلال", translated.item.title)
        assertTrue(translated.translated)

        val security = repository.feed("security-vulns", "ar", FeedSort.LATEST).first()
        assertEquals(1, security.size)
        assertTrue(security.first().item.tags.contains("CVE-2026-9999"))

        assertTrue(repository.toggleFavorite(stored.id))
        assertEquals(1, repository.favorites("ar").first().size)
        assertEquals(2 to 1, repository.counts())

        // The single-screen toolbar filters through the same query: search matches the
        // translated title, and the bookmark toggle narrows the feed to saved rows.
        val search = repository.feed("", "ar", FeedSort.SMART, search = "GPT-5").first()
        assertEquals(1, search.size)
        assertEquals(stored.id, search.first().item.id)
        assertTrue(repository.feed("", "ar", FeedSort.SMART, search = "no-such-story").first().isEmpty())
        val saved = repository.feed("", "ar", FeedSort.SMART, favoritesOnly = true).first()
        assertEquals(1, saved.size)
        assertEquals(stored.id, saved.first().item.id)

        // Paging window: a small limit returns fewer rows, a larger one returns the rest.
        assertEquals(1, repository.feed("", "ar", FeedSort.SMART, limit = 1).first().size)
        assertEquals(2, repository.feed("", "ar", FeedSort.SMART, limit = 60).first().size)
    }

    @Test
    fun articleBodyIsExtractedAndCachedForTheOpenStory() = runBlocking {
        val page = """
            <html><head><meta property="og:image" content="https://alpha.test/lead.jpg"></head>
            <body><nav>Home</nav><article>
              <p>The first paragraph explains the architecture of the new reasoning model and
                 the trade-offs its authors made while training it at scale, including the
                 mixture-of-experts routing and the much longer reinforcement phase.</p>
              <p>The second paragraph covers evaluation, safety work and the release schedule
                 that the lab described to developers during the briefing, with benchmark
                 numbers for mathematics, coding and long-context retrieval tasks.</p>
              <p>The third paragraph looks at pricing, availability through the API and the
                 open weights that the company said would follow once the hosted rollout is
                 complete and the safety evaluations have been published in full.</p>
            </article></body></html>
        """.trimIndent()
        val collector = collector(
            mapOf(
                "https://alpha.test/feed" to rss(
                    item(
                        "OpenAI launches GPT-5 reasoning model",
                        "https://alpha.test/gpt5",
                        "A new model with strong benchmarks.",
                        "Sat, 05 Dec 2026 10:00:00 GMT",
                    ),
                ),
            ),
        )
        collector.collect()
        val stored = db.items().recent(0, 10).first()

        val service = ArticleService(db, FakeFetcher(mapOf(stored.url to page)), now = { now })
        val article = service.load(stored.id)
        assertNotNull(article)
        assertTrue(article!!.text.contains("first paragraph"))
        assertEquals("https://alpha.test/lead.jpg", article.imageUrl)
        // The second read comes from Room, not the network.
        val cached = service.load(stored.id)
        assertEquals(article.text, cached?.text)
    }

    @Test
    fun newsSourcesDoNotCreateOffers() = runBlocking {
        val collector = collector(
            mapOf(
                "https://beta.test/feed" to rss(
                    item(
                        "Your AI free tier is being farmed",
                        "https://beta.test/free-tier-analysis",
                        "A look at how signup flows are abused, with a free tier mentioned.",
                        "Sat, 05 Dec 2026 10:00:00 GMT",
                    ),
                ),
            ),
        )

        val result = collector.collect()

        assertEquals(1, result.inserted)
        // An analysis piece from a news outlet is not a vendor offer.
        assertEquals(0, db.offers().count())
    }

    @Test
    fun failingSourceIsRecordedWithoutAbortingTheRun() = runBlocking {
        val collector = collector(
            mapOf(
                "https://alpha.test/feed" to rss(
                    item(
                        "OpenAI launches GPT-5 reasoning model",
                        "https://alpha.test/gpt5",
                        "A new model with strong benchmarks.",
                        "Sat, 05 Dec 2026 10:00:00 GMT",
                    ),
                ),
            ),
        )

        val result = collector.collect()

        assertEquals(1, result.inserted)
        assertEquals(1, result.sourcesOk)
        assertEquals(1, result.sourcesFailed)
        val beta = db.sources().byId("beta")
        assertEquals("FAIL", beta?.lastStatus)
        assertNotNull(beta?.lastError)
    }
}
