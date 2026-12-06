package com.techradar.core

import com.techradar.core.feed.CisaKevParser
import com.techradar.core.feed.FeedParser
import com.techradar.core.feed.GitHubParser
import com.techradar.core.feed.GitLabParser
import com.techradar.core.feed.HackerNewsParser
import com.techradar.core.feed.NvdParser
import com.techradar.core.model.SourceEngine
import com.techradar.core.taxonomy.SeedSources
import com.techradar.core.translate.HttpFetcher
import com.techradar.core.translate.HttpResult
import com.techradar.core.translate.MozhiProvider
import com.techradar.core.translate.MyMemoryProvider
import com.techradar.core.translate.ProviderResult
import com.techradar.core.translate.TranslationEngine
import com.techradar.core.translate.TranslationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Opt-in verification against the real internet. Run with:
 *
 *     TECHRADAR_LIVE=1 ./gradlew :core:test --tests '*LiveNetworkSmokeTest*'
 *
 * It exercises the exact endpoints and parsers the app ships, so a silently changed feed
 * or API contract is caught before release.
 */
class LiveNetworkSmokeTest {

    private val live: Boolean =
        System.getenv("TECHRADAR_LIVE") == "1" || System.getProperty("techradar.live") == "true"

    @Before
    fun requireNetworkOptIn() {
        assumeTrue("set TECHRADAR_LIVE=1 to run live network checks", live)
    }

    private class UrlFetcher : HttpFetcher {
        override suspend fun get(url: String, headers: Map<String, String>): HttpResult =
            withContext(Dispatchers.IO) {
                runCatching {
                    val connection = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                        connectTimeout = 20_000
                        readTimeout = 30_000
                        instanceFollowRedirects = true
                        // Same identity the app uses: several vendors serve 403 or a
                        // redirect to bot-looking clients, so the test must match OkHttp.
                        setRequestProperty("User-Agent", "TechRadar/1.0 (Android; offline tech intelligence reader)")
                        setRequestProperty("Accept-Language", "en,ar;q=0.8")
                        if (headers.keys.none { it.equals("Accept", ignoreCase = true) }) {
                            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
                        }
                        headers.forEach { (key, value) -> setRequestProperty(key, value) }
                    }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    connection.disconnect()
                    HttpResult(code, body)
                }.getOrElse { error -> HttpResult(0, "", error.message) }
            }

        override suspend fun post(
            url: String,
            body: String,
            contentType: String,
            headers: Map<String, String>,
        ): HttpResult = get(url, headers)
    }

    @Test
    fun `seed rss feeds still parse`() {
        val fetcher = UrlFetcher()
        val now = System.currentTimeMillis()
        val samples = SeedSources.all.filter { it.engine == SourceEngine.RSS }.take(16)
        val parsed = mutableListOf<Pair<String, Int>>()
        val failures = mutableListOf<String>()
        samples.forEach { source ->
            val response = runBlocking { fetcher.get(source.endpoint) }
            if (!response.isSuccess) {
                failures += "${source.id}: HTTP ${response.status}"
                return@forEach
            }
            val entries = FeedParser.parse(response.body, source.language, now)
            if (entries.isEmpty()) failures += "${source.id}: no entries" else parsed += source.id to entries.size
        }
        println("live feeds parsed=${parsed.size}/${samples.size} failures=$failures")
        assertTrue("expected most seed feeds to parse, got ${parsed.size}/${samples.size}: $failures", parsed.size >= 12)
        assertTrue(parsed.all { (_, count) -> count > 0 })
    }

    @Test
    fun `expanded catalogue feeds parse`() {
        // The parity of the whole catalogue matters: a feed that returns HTML or an
        // unsupported date format silently contributes nothing.
        val ids = setOf(
            "msrc-blog", "google-sec-blog", "talos", "sans-isc", "ubuntu-security",
            "mozilla-blog",
            "the-record", "trailofbits", "osnews", "9to5linux", "distrowatch",
            "arch-news", "semianalysis", "blocksandfiles", "hackaday", "cnx-software",
            "liliputing", "cisco-blogs", "prusa-blog", "bambu-blog", "sammobile",
            "phonearena", "playstation-blog", "xbox-wire", "godot", "simonw",
            "the-decoder", "cncf", "quanta", "ieee-spectrum",
            "intel-news", "amd-news", "qualcomm-news", "samsung-news", "tsmc-news",
            "arm-riscv-news", "printer-news", "valve-news",
        )
        val fetcher = UrlFetcher()
        val now = System.currentTimeMillis()
        val sources = SeedSources.all.filter { it.id in ids }
        val parsed = mutableListOf<String>()
        val failures = mutableListOf<String>()
        sources.forEach { source ->
            val response = runBlocking { fetcher.get(source.endpoint) }
            if (!response.isSuccess) {
                failures += "${source.id}: HTTP ${response.status}"
                return@forEach
            }
            val entries = FeedParser.parse(response.body, source.language, now)
            if (entries.isEmpty()) failures += "${source.id}: no entries" else parsed += source.id
        }
        println("live expanded feeds parsed=${parsed.size}/${sources.size} failures=$failures")
        assertTrue(
            "expected the expanded catalogue to parse, got ${parsed.size}/${sources.size}: $failures",
            parsed.size >= sources.size - 2,
        )
    }

    @Test
    fun `github connector parses live repositories`() {
        val fetcher = UrlFetcher()
        val since = Instant.now().minusSeconds(14L * 24 * 3600).atZone(ZoneOffset.UTC).toLocalDate()
        val query = URLEncoder.encode("created:>$since stars:>25", "UTF-8")
        val response = runBlocking {
            fetcher.get(
                "https://api.github.com/search/repositories?q=$query&sort=stars&order=desc&per_page=5",
                mapOf("Accept" to "application/vnd.github+json"),
            )
        }
        assertTrue("GitHub HTTP ${response.status}", response.isSuccess)
        val entries = GitHubParser.parse(response.body, System.currentTimeMillis())
        assertTrue("expected repositories", entries.isNotEmpty())
        assertTrue(entries.all { it.link.startsWith("https://github.com/") })
    }

    @Test
    fun `gitlab connector parses live projects`() {
        val fetcher = UrlFetcher()
        val url = "https://gitlab.com/api/v4/projects" +
            "?order_by=created_at&sort=desc&visibility=public&per_page=10"
        val response = runBlocking { fetcher.get(url, mapOf("Accept" to "application/json")) }
        assertTrue("GitLab HTTP ${response.status}", response.isSuccess)
        val entries = GitLabParser.parse(response.body, System.currentTimeMillis())
        println("live gitlab projects=${entries.size}")
        assertTrue("expected GitLab projects", entries.isNotEmpty())
        assertTrue(entries.all { it.link.startsWith("https://gitlab.com/") })
    }

    @Test
    fun `hacker news connector parses a live story`() {
        val fetcher = UrlFetcher()
        val ids = runBlocking { fetcher.get("https://hacker-news.firebaseio.com/v0/topstories.json") }
        assertTrue("HN HTTP ${ids.status}", ids.isSuccess)
        val firstId = Regex("\\d+").find(ids.body)?.value ?: error("no ids")
        val item = runBlocking { fetcher.get("https://hacker-news.firebaseio.com/v0/item/$firstId.json") }
        val entry = HackerNewsParser.parseItem(item.body, System.currentTimeMillis())
        assertTrue("expected a parsed story", entry != null)
    }

    @Test
    fun `nvd and kev security feeds parse`() {
        val fetcher = UrlFetcher()
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX").withZone(ZoneOffset.UTC)
        val now = System.currentTimeMillis()
        val start = URLEncoder.encode(formatter.format(Instant.ofEpochMilli(now - 3L * 24 * 3600 * 1000)), "UTF-8")
        val end = URLEncoder.encode(formatter.format(Instant.ofEpochMilli(now)), "UTF-8")
        val nvd = runBlocking {
            fetcher.get("https://services.nvd.nist.gov/rest/json/cves/2.0?pubStartDate=$start&pubEndDate=$end&resultsPerPage=5")
        }
        assertTrue("NVD HTTP ${nvd.status}", nvd.isSuccess)
        val cves = NvdParser.parse(nvd.body, now)
        assertTrue("expected CVEs", cves.isNotEmpty())

        val kev = runBlocking { fetcher.get("https://www.cisa.gov/sites/default/files/feeds/known_exploited_vulnerabilities.json") }
        assertTrue("KEV HTTP ${kev.status}", kev.isSuccess)
        val entries = CisaKevParser.parse(kev.body, now, limit = 5)
        assertTrue("expected KEV entries", entries.isNotEmpty())
    }

    @Test
    fun `full article translation keeps both paragraphs and arrives complete`() = runBlocking {
        val fetcher = UrlFetcher()
        val engine = TranslationEngine(
            providers = listOf(
                MozhiProvider(fetcher, "https://mozhi.ducks.party", "google"),
                MyMemoryProvider(fetcher),
            ),
            interRequestDelayMs = 0,
        )
        val first = "Firefox 161 adds per-site VPN rules, read-aloud pages on Android and a Fire " +
            "button that clears browsing data. The release also brings Firefox to cars with Google built in."
        val second = "The browser keeps page text and audio on the device when reading aloud, so the " +
            "article and the generated speech do not have to leave the phone or laptop."
        val source = "$first\n\n$second"
        val result = engine.translate(source, "en", "ar")
        assertEquals(TranslationStatus.TRANSLATED, result.status)
        val translated = requireNotNull(result.text)
        assertTrue("translation lost paragraph breaks: $translated", translated.contains("\n\n"))
        assertTrue("translation is not Arabic: $translated", translated.any { it in '\u0600'..'\u06FF' })
        assertTrue("translation is suspiciously short: $translated", translated.length >= source.length / 2)
        println("live article translation provider=${result.provider} chars=${translated.length} paragraphs=2")
    }

    @Test
    fun `keyless translation provider responds`() {
        val provider = MyMemoryProvider(UrlFetcher())
        val result = runBlocking { provider.translate("OpenAI released a new model", "en", "ar") }
        assertTrue("unexpected provider result: $result", result is ProviderResult.Success)
        val text = (result as ProviderResult.Success).text
        assertTrue("translation looks untranslated: $text", text.any { it in '\u0600'..'\u06FF' })
        assertTrue(runBlocking { provider.healthCheck() })
    }
}
