package com.techradar.app.data.sync

import com.techradar.core.feed.CisaKevParser
import com.techradar.core.feed.FeedParser
import com.techradar.core.feed.GitHubParser
import com.techradar.core.feed.GitLabParser
import com.techradar.core.feed.HackerNewsParser
import com.techradar.core.feed.NvdParser
import com.techradar.core.model.RawEntry
import com.techradar.core.model.Source
import com.techradar.core.model.SourceEngine
import com.techradar.core.translate.HttpFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class ConnectorResult(
    val entries: List<RawEntry>,
    val error: String? = null,
    /** The server answered 304: nothing changed since the last sync. */
    val notModified: Boolean = false,
    val etag: String? = null,
    val lastModified: String? = null,
) {
    val isSuccess: Boolean get() = error == null
}

/**
 * One place that knows how to talk to each kind of source. Everything it returns is a
 * normalised [RawEntry]; classification and storage happen later, so a new connector only
 * has to produce entries.
 */
class Connectors(private val fetcher: HttpFetcher) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val isoMillis: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX").withZone(ZoneOffset.UTC)

    suspend fun fetch(source: Source, now: Long = System.currentTimeMillis(), limit: Int = 15): ConnectorResult =
        when (source.engine) {
            SourceEngine.RSS -> fetchRss(source, now, limit)
            SourceEngine.HACKER_NEWS -> fetchHackerNews(source, now, limit)
            SourceEngine.GITHUB_SEARCH -> fetchGitHub(now, limit)
            SourceEngine.GITLAB_SEARCH -> fetchGitLab(source, now, limit)
            SourceEngine.NVD -> fetchNvd(now, limit)
            SourceEngine.CISA_KEV -> fetchKev(now, limit)
        }

    private suspend fun fetchRss(source: Source, now: Long, limit: Int): ConnectorResult {
        val headers = buildMap {
            put("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            source.etag?.let { put("If-None-Match", it) }
            source.lastModified?.let { put("If-Modified-Since", it) }
        }
        val response = fetcher.get(source.endpoint, headers)
        if (response.status == 304) {
            return ConnectorResult(
                emptyList(),
                notModified = true,
                etag = source.etag,
                lastModified = source.lastModified,
            )
        }
        if (!response.isSuccess) {
            return ConnectorResult(
                emptyList(),
                "HTTP ${response.status} ${response.error ?: ""}".trim(),
            )
        }
        val entries = FeedParser.parse(response.body, source.language, now)
        if (entries.isEmpty()) return ConnectorResult(emptyList(), "لا عناصر في التغذية")
        return ConnectorResult(
            entries = entries.sortedByDescending { it.publishedAt }.take(limit),
            etag = response.header("etag"),
            lastModified = response.header("last-modified"),
        )
    }

    private suspend fun fetchHackerNews(source: Source, now: Long, limit: Int): ConnectorResult {
        val idsResponse = fetcher.get("${source.endpoint}/topstories.json")
        if (!idsResponse.isSuccess) return ConnectorResult(emptyList(), "HTTP ${idsResponse.status}")
        val ids = runCatching {
            json.parseToJsonElement(idsResponse.body).jsonArray.mapNotNull { it.jsonPrimitive.content.toIntOrNull() }
        }.getOrDefault(emptyList()).take(limit.coerceAtMost(20))
        if (ids.isEmpty()) return ConnectorResult(emptyList(), "لا قصص")
        // Story details used to be fetched one by one with a fixed delay, which alone cost
        // several seconds per run. Four requests at a time is gentle on Firebase and fast.
        val entries = coroutineScope {
            val gate = Semaphore(4)
            ids.map { id ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val item = fetcher.get("${source.endpoint}/item/$id.json")
                        if (!item.isSuccess) null else HackerNewsParser.parseItem(item.body, now)
                    }
                }
            }.awaitAll().filterNotNull()
        }
        return if (entries.isEmpty()) {
            ConnectorResult(emptyList(), "تعذّر جلب قصص Hacker News")
        } else {
            ConnectorResult(entries)
        }
    }

    private suspend fun fetchGitHub(now: Long, limit: Int): ConnectorResult {
        val since = Instant.ofEpochMilli(now - 14L * 24 * 60 * 60 * 1000)
            .atZone(ZoneOffset.UTC).toLocalDate()
        val query = "created:>$since stars:>25"
        val url = "https://api.github.com/search/repositories" +
            "?q=${encode(query)}&sort=stars&order=desc&per_page=${limit.coerceIn(5, 30)}"
        val response = fetcher.get(
            url,
            mapOf("Accept" to "application/vnd.github+json", "X-GitHub-Api-Version" to "2022-11-28"),
        )
        if (!response.isSuccess) {
            return ConnectorResult(emptyList(), "GitHub HTTP ${response.status}")
        }
        val entries = GitHubParser.parse(response.body, now)
        return if (entries.isEmpty()) ConnectorResult(emptyList(), "لا مشاريع جديدة")
        else ConnectorResult(entries)
    }

    private suspend fun fetchGitLab(source: Source, now: Long, limit: Int): ConnectorResult {
        // Newest public projects, filtered in [GitLabParser] for anything with substance;
        // GitLab has no "trending" endpoint and its star ordering is all-time, not recent.
        val separator = if (source.endpoint.contains('?')) "&" else "?"
        val url = source.endpoint + separator +
            "order_by=created_at&sort=desc&visibility=public" +
            "&per_page=${limit.coerceIn(5, 40)}"
        val response = fetcher.get(url, mapOf("Accept" to "application/json"))
        if (!response.isSuccess) return ConnectorResult(emptyList(), "GitLab HTTP ${response.status}")
        val entries = GitLabParser.parse(response.body, now)
        return if (entries.isEmpty()) ConnectorResult(emptyList(), "لا مشاريع جديدة")
        else ConnectorResult(entries)
    }

    private suspend fun fetchNvd(now: Long, limit: Int): ConnectorResult {
        val start = isoMillis.format(Instant.ofEpochMilli(now - 3L * 24 * 60 * 60 * 1000))
        val end = isoMillis.format(Instant.ofEpochMilli(now))
        val url = "https://services.nvd.nist.gov/rest/json/cves/2.0" +
            "?pubStartDate=${encode(start)}&pubEndDate=${encode(end)}" +
            "&resultsPerPage=${limit.coerceIn(5, 50)}"
        val response = fetcher.get(url, mapOf("Accept" to "application/json"))
        if (!response.isSuccess) return ConnectorResult(emptyList(), "NVD HTTP ${response.status}")
        val entries = NvdParser.parse(response.body, now)
        return if (entries.isEmpty()) ConnectorResult(emptyList(), "لا ثغرات جديدة")
        else ConnectorResult(entries)
    }

    private suspend fun fetchKev(now: Long, limit: Int): ConnectorResult {
        val response = fetcher.get(
            "https://www.cisa.gov/sites/default/files/feeds/known_exploited_vulnerabilities.json",
            mapOf("Accept" to "application/json"),
        )
        if (!response.isSuccess) return ConnectorResult(emptyList(), "KEV HTTP ${response.status}")
        val entries = CisaKevParser.parse(response.body, now, limit)
        return if (entries.isEmpty()) ConnectorResult(emptyList(), "لا بيانات KEV")
        else ConnectorResult(entries)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}

