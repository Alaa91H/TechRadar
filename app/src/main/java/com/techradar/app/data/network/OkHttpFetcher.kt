package com.techradar.app.data.network

import com.techradar.core.translate.HttpFetcher
import com.techradar.core.translate.HttpResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * OkHttp backed fetcher used by every connector, the article reader and translation providers.
 *
 * It applies per-host spacing, retries transient failures with jittered backoff, keeps a
 * disk cache, and captures ETag/Last-Modified so a repeat sync can ask "anything new?"
 * instead of downloading a feed it already has.
 */
class OkHttpFetcher(cacheDir: File) : HttpFetcher {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        // Two hundred feeds share a handful of hosts at most, so the pool and dispatcher
        // are sized for the batch rather than for a single request.
        .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 40
                maxRequestsPerHost = 8
            },
        )
        .cache(Cache(File(cacheDir, "http-cache"), 32L * 1024 * 1024))
        .followRedirects(true)
        .build()

    private val hostLocks = ConcurrentHashMap<String, Mutex>()
    private val lastCallAt = ConcurrentHashMap<String, Long>()
    private val minHostSpacingMs = 350L

    override suspend fun get(url: String, headers: Map<String, String>): HttpResult =
        execute(url, headers, body = null)

    override suspend fun post(
        url: String,
        body: String,
        contentType: String,
        headers: Map<String, String>,
    ): HttpResult = execute(url, headers, body = body, contentType = contentType)

    private suspend fun execute(
        url: String,
        headers: Map<String, String>,
        body: String?,
        contentType: String = "application/json",
    ): HttpResult = withContext(Dispatchers.IO) {
        val host = url.toHttpUrlOrNull()?.host ?: return@withContext HttpResult(0, "", "invalid url")
        var lastResult = HttpResult(0, "", "not attempted")
        for (attempt in 0..RETRIES) {
            if (attempt > 0) {
                // Jitter keeps a batch of failing hosts from retrying in lock-step.
                delay(RETRY_BASE_MS * attempt + Random.nextLong(0, 250))
            }
            throttle(host)
            val request = runCatching {
                Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Language", "en,ar;q=0.8")
                    .apply { headers.forEach { (key, value) -> header(key, value) } }
                    .apply {
                        if (body != null) {
                            post(body.toRequestBody(contentType.toMediaType()))
                        } else {
                            get()
                        }
                    }
                    .build()
            }.getOrElse { error -> return@withContext HttpResult(0, "", error.message ?: "bad request") }

            val result = runCatching {
                client.newCall(request).execute().use { response ->
                    if (response.code == 304) {
                        return@use HttpResult(304, "", null, keptHeaders(response))
                    }
                    val declared = response.body.contentLength()
                    if (declared > MAX_BODY_BYTES) {
                        return@use HttpResult(
                            response.code,
                            "",
                            "response too large ($declared bytes)",
                            keptHeaders(response),
                        )
                    }
                    val text = response.body.string()
                    if (text.length > MAX_BODY_BYTES) {
                        return@use HttpResult(
                            response.code,
                            "",
                            "response too large",
                            keptHeaders(response),
                        )
                    }
                    HttpResult(response.code, text, null, keptHeaders(response))
                }
            }.getOrElse { error ->
                HttpResult(0, "", error.message ?: error::class.java.simpleName)
            }
            lastResult = result
            val retryable = result.status == 0 || result.status == 408 || result.status == 425 ||
                result.status == 429 || result.status == 502 || result.status == 503 ||
                result.status == 504
            if (result.isSuccess || !retryable) return@withContext result
        }
        lastResult
    }

    private fun keptHeaders(response: okhttp3.Response): Map<String, String> {
        val kept = mutableMapOf<String, String>()
        for (name in KEPT_HEADERS) {
            response.header(name)?.let { kept[name] = it }
        }
        return kept
    }

    private suspend fun throttle(host: String) {
        val lock = hostLocks.getOrPut(host) { Mutex() }
        lock.withLock {
            // Google News answers 429 when its many query feeds arrive back to back, so
            // it gets a slower lane than ordinary hosts.
            val spacing = if (host.endsWith("news.google.com")) GOOGLE_NEWS_SPACING_MS else minHostSpacingMs
            val previous = lastCallAt[host] ?: 0L
            val elapsed = System.currentTimeMillis() - previous
            if (elapsed < spacing) delay(spacing - elapsed)
            lastCallAt[host] = System.currentTimeMillis()
        }
    }

    companion object {
        private const val RETRIES = 2
        private const val RETRY_BASE_MS = 700L
        private const val GOOGLE_NEWS_SPACING_MS = 1_000L
        private const val MAX_BODY_BYTES = 8 * 1024 * 1024

        private val KEPT_HEADERS = listOf("etag", "last-modified", "content-type")

        const val USER_AGENT = "TechRadar/1.0 (Android; offline tech intelligence reader)"
    }
}
