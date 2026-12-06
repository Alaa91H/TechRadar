package com.techradar.core.translate

import com.techradar.core.text.Hash
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

/** Minimal HTTP surface so providers stay testable without a real network. */
interface HttpFetcher {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResult
    suspend fun post(
        url: String,
        body: String,
        contentType: String = "application/json",
        headers: Map<String, String> = emptyMap(),
    ): HttpResult
}

data class HttpResult(
    val status: Int,
    val body: String,
    val error: String? = null,
    /** Lower-cased response headers worth keeping across requests (ETag, Last-Modified…). */
    val headers: Map<String, String> = emptyMap(),
) {
    val isSuccess: Boolean get() = status in 200..299 && error == null

    fun header(name: String): String? = headers[name.lowercase()]
}

data class CachedTranslation(val text: String, val provider: String, val createdAt: Long)

interface TranslationCache {
    suspend fun read(key: String): CachedTranslation?
    suspend fun write(key: String, value: CachedTranslation)
}

interface TranslationProvider {
    val id: String
    val label: String

    /** True when the provider needs a self-hosted or user-supplied instance URL. */
    val requiresInstance: Boolean get() = false

    suspend fun translate(text: String, from: String, to: String): ProviderResult
    suspend fun healthCheck(): Boolean
}

sealed interface ProviderResult {
    data class Success(val text: String) : ProviderResult
    data class Failure(val reason: String, val quotaExhausted: Boolean = false) : ProviderResult
}

enum class TranslationStatus { TRANSLATED, CACHED, NOT_NEEDED, FAILED }

data class TranslationResult(
    val text: String?,
    val provider: String?,
    val status: TranslationStatus,
    val error: String? = null,
)

data class ProviderHealth(
    val id: String,
    val label: String,
    val available: Boolean,
    val cooldownUntil: Long?,
    val lastError: String?,
)

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

/** Bumped when chunk joining changes, so a cached one-paragraph body is never reused. */
private const val TRANSLATION_CACHE_VERSION = "v2"

/**
 * Multi-provider translation without API keys.
 *
 * Provider order comes from settings, every provider is probed for reachability, and a
 * failing provider is short-circuited (10 minutes for transient errors, 6 hours for quota)
 * so the engine does not hammer services or burn free quotas. If no provider answers, the
 * caller keeps the original text and the item is retried on the next sync.
 */
class TranslationEngine(
    private val providers: List<TranslationProvider>,
    private val cache: TranslationCache? = null,
    private val now: () -> Long = System::currentTimeMillis,
    private val transientCooldownMs: Long = 10 * 60 * 1000,
    private val quotaCooldownMs: Long = 6 * 60 * 60 * 1000,
    private val interRequestDelayMs: Long = 150,
    private val maxChunkChars: Int = 420,
) {

    private val lock = Mutex()
    private val cooldownUntil = mutableMapOf<String, Long>()
    private val lastError = mutableMapOf<String, String>()
    private val lastHealth = mutableMapOf<String, Boolean>()

    suspend fun translate(text: String, from: String?, to: String): TranslationResult {
        val source = from?.takeIf { it.isNotBlank() && it != "und" } ?: LanguageDetector.detect(text)
        if (text.isBlank()) {
            return TranslationResult(text = text, provider = null, status = TranslationStatus.NOT_NEEDED)
        }
        if (source == to) {
            return TranslationResult(text = text, provider = null, status = TranslationStatus.NOT_NEEDED)
        }

        val cacheKey = Hash.sha1("$TRANSLATION_CACHE_VERSION|$source|$to|$text")
        cache?.read(cacheKey)?.let { cached ->
            return TranslationResult(cached.text, cached.provider, TranslationStatus.CACHED)
        }

        val pieces = textPieces(text, maxChunkChars)
        val failures = mutableListOf<String>()
        for (provider in providers) {
            if (isCoolingDown(provider.id)) {
                failures += "${provider.id}: cooling down"
                continue
            }
            val translatedPieces = mutableListOf<String>()
            var failure: ProviderResult.Failure? = null
            for (piece in pieces) {
                when (val result = runCatching { provider.translate(piece.text, source, to) }.getOrElse { error ->
                    ProviderResult.Failure(error.message ?: "exception")
                }) {
                    is ProviderResult.Success -> {
                        val incomplete = incompletePiece(piece.text, result.text)
                        if (incomplete != null) {
                            failure = ProviderResult.Failure(incomplete)
                            break
                        }
                        translatedPieces += result.text
                    }
                    is ProviderResult.Failure -> {
                        failure = result
                        break
                    }
                }
                if (interRequestDelayMs > 0) delay(interRequestDelayMs)
            }
            if (failure == null && translatedPieces.size == pieces.size) {
                val translated = joinPieces(pieces, translatedPieces)
                val incomplete = incompleteReason(pieces, translatedPieces, translated)
                if (incomplete == null) {
                    cache?.write(cacheKey, CachedTranslation(translated, provider.id, now()))
                    markHealthy(provider.id)
                    return TranslationResult(translated, provider.id, TranslationStatus.TRANSLATED)
                }
                failure = ProviderResult.Failure(incomplete)
            }
            val reason = failure?.reason ?: "empty response"
            failures += "${provider.id}: $reason"
            markFailed(provider.id, reason, failure?.quotaExhausted == true)
        }
        return TranslationResult(
            text = null,
            provider = null,
            status = TranslationStatus.FAILED,
            error = if (failures.isEmpty()) "no providers configured" else failures.joinToString(" | "),
        )
    }

    suspend fun healthCheck(): List<ProviderHealth> = lock.withLock {
        providers.map { provider ->
            val reachable = runCatching { provider.healthCheck() }.getOrDefault(false)
            lastHealth[provider.id] = reachable
            if (!reachable) {
                cooldownUntil[provider.id] = now() + transientCooldownMs
                lastError[provider.id] = "health check failed"
            }
            ProviderHealth(
                id = provider.id,
                label = provider.label,
                available = reachable,
                cooldownUntil = cooldownUntil[provider.id],
                lastError = lastError[provider.id],
            )
        }
    }

    suspend fun status(): List<ProviderHealth> = lock.withLock {
        providers.map { provider ->
            ProviderHealth(
                id = provider.id,
                label = provider.label,
                available = lastHealth[provider.id] != false,
                cooldownUntil = cooldownUntil[provider.id]?.takeIf { it > now() },
                lastError = lastError[provider.id],
            )
        }
    }

    private suspend fun isCoolingDown(id: String): Boolean = lock.withLock {
        val until = cooldownUntil[id] ?: return@withLock false
        if (until <= now()) {
            cooldownUntil.remove(id)
            false
        } else {
            true
        }
    }

    private suspend fun markFailed(id: String, reason: String, quota: Boolean) {
        lock.withLock {
            lastError[id] = reason
            cooldownUntil[id] = now() + if (quota) quotaCooldownMs else transientCooldownMs
        }
    }

    private suspend fun markHealthy(id: String) {
        lock.withLock {
            cooldownUntil.remove(id)
            lastError.remove(id)
            lastHealth[id] = true
        }
    }

    private data class Piece(val text: String, val separator: String)

    /**
     * Splits by paragraph first, then by sentence. The separator is carried alongside the
     * piece so a translated article keeps its original paragraph breaks (and the reader
     * can keep images anchored to the right paragraphs).
     */
    private fun textPieces(text: String, maxChars: Int): List<Piece> {
        val paragraphs = text.split(Regex("\\n\\s*\\n")).filter { it.isNotBlank() }
        if (paragraphs.size <= 1) {
            val chunks = chunk(text, maxChars)
            return chunks.mapIndexed { index, value ->
                Piece(value, if (index == chunks.lastIndex) "" else " ")
            }
        }
        val pieces = mutableListOf<Piece>()
        paragraphs.forEachIndexed { paragraphIndex, paragraph ->
            val chunks = chunk(paragraph, maxChars)
            chunks.forEachIndexed { chunkIndex, value ->
                val separator = when {
                    chunkIndex < chunks.lastIndex -> " "
                    paragraphIndex < paragraphs.lastIndex -> "\n\n"
                    else -> ""
                }
                pieces += Piece(value, separator)
            }
        }
        return pieces
    }

    private fun joinPieces(pieces: List<Piece>, translated: List<String>): String = buildString {
        pieces.forEachIndexed { index, piece ->
            append(translated[index].trim())
            append(piece.separator)
        }
    }.trim()

    /**
     * Free endpoints occasionally answer 200 with a cut-off body. A translation that is
     * blank, unchanged, or implausibly shorter than its source is not accepted as whole;
     * the engine tries the next provider instead of caching a partial article.
     */
    private fun incompletePiece(source: String, translated: String): String? {
        val value = translated.trim()
        if (value.isBlank()) return "empty chunk"
        if (source.length >= 80) {
            if (value.equals(source, ignoreCase = true)) return "untranslated chunk"
            if (value.length < source.length * 0.12) return "truncated translation"
        }
        return null
    }

    private fun incompleteReason(
        pieces: List<Piece>,
        translated: List<String>,
        joined: String,
    ): String? {
        if (joined.isBlank()) return "empty translation"
        pieces.forEachIndexed { index, piece ->
            incompletePiece(piece.text, translated[index])?.let { return it }
        }
        return null
    }

    companion object {
        /** Splits long text on sentence boundaries so free providers with short limits still work. */
        fun chunk(text: String, maxChars: Int): List<String> {
            if (text.length <= maxChars) return listOf(text)
            val sentences = text.split(Regex("(?<=[.!?؟。！])\\s+"))
            val chunks = mutableListOf<String>()
            val builder = StringBuilder()
            for (sentence in sentences) {
                if (sentence.length > maxChars) {
                    if (builder.isNotEmpty()) {
                        chunks += builder.toString().trim()
                        builder.clear()
                    }
                    sentence.chunked(maxChars).forEach { chunks += it.trim() }
                    continue
                }
                if (builder.length + sentence.length + 1 > maxChars) {
                    chunks += builder.toString().trim()
                    builder.clear()
                }
                builder.append(sentence).append(' ')
            }
            if (builder.isNotBlank()) chunks += builder.toString().trim()
            return chunks.filter { it.isNotBlank() }
        }
    }
}

/** MyMemory: public translation memory, no account or key, hard limit on request size. */
class MyMemoryProvider(
    private val fetcher: HttpFetcher,
    override val id: String = "mymemory",
    override val label: String = "MyMemory",
) : TranslationProvider {

    override suspend fun translate(text: String, from: String, to: String): ProviderResult {
        val pair = "${languageCode(from)}|${languageCode(to)}"
        val url = "https://api.mymemory.translated.net/get?q=${encode(text)}&langpair=${encode(pair)}"
        val response = fetcher.get(url, mapOf("Accept" to "application/json"))
        if (!response.isSuccess) {
            return ProviderResult.Failure("HTTP ${response.status}", quotaExhausted = response.status == 429)
        }
        val root = runCatching { json.parseToJsonElement(response.body).jsonObject }.getOrNull()
            ?: return ProviderResult.Failure("unparseable response")
        val status = root["responseStatus"]?.jsonPrimitive?.content?.toIntOrNull() ?: 200
        val quotaFinished = root["quotaFinished"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
        val translated = root["responseData"]?.jsonObject?.get("translatedText")?.jsonPrimitive?.content
        if (status != 200 || quotaFinished) {
            val detail = root["responseDetails"]?.jsonPrimitive?.content.orEmpty()
            return ProviderResult.Failure(
                "status $status ${detail.take(80)}".trim(),
                quotaExhausted = quotaFinished || status == 429 || detail.contains("QUOTA", ignoreCase = true),
            )
        }
        if (translated.isNullOrBlank() || translated.equals(text, ignoreCase = true)) {
            return ProviderResult.Failure("no translation returned")
        }
        return ProviderResult.Success(translated)
    }

    override suspend fun healthCheck(): Boolean {
        val response = fetcher.get(
            "https://api.mymemory.translated.net/get?q=hello&langpair=${encode("en|ar")}",
            mapOf("Accept" to "application/json"),
        )
        if (!response.isSuccess) return false
        val root = runCatching { json.parseToJsonElement(response.body).jsonObject }.getOrNull() ?: return false
        val status = root["responseStatus"]?.jsonPrimitive?.content?.toIntOrNull() ?: 200
        return status == 200
    }

    private fun languageCode(code: String): String = if (code.length > 2) code.take(2) else code

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}

/** LibreTranslate, self-hosted or a public instance the user trusts. */
class LibreTranslateProvider(
    private val fetcher: HttpFetcher,
    private val baseUrl: String,
) : TranslationProvider {

    override val id: String = "libretranslate:${baseUrl.trimEnd('/')}"
    override val label: String = "LibreTranslate (${baseUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')})"
    override val requiresInstance: Boolean = true

    override suspend fun translate(text: String, from: String, to: String): ProviderResult {
        val body = buildString {
            append("{\"q\":\"").append(jsonEscape(text)).append("\",")
            append("\"source\":\"").append(jsonEscape(if (from == "auto") "auto" else from)).append("\",")
            append("\"target\":\"").append(jsonEscape(to)).append("\",")
            append("\"format\":\"text\"}")
        }
        val response = fetcher.post(
            "${baseUrl.trimEnd('/')}/translate",
            body,
            headers = mapOf("Accept" to "application/json"),
        )
        if (!response.isSuccess) {
            return ProviderResult.Failure("HTTP ${response.status}", quotaExhausted = response.status == 429)
        }
        val root = runCatching { json.parseToJsonElement(response.body).jsonObject }.getOrNull()
            ?: return ProviderResult.Failure("unparseable response")
        val translated = root["translatedText"]?.jsonPrimitive?.content
        if (translated.isNullOrBlank()) return ProviderResult.Failure("empty translation")
        return ProviderResult.Success(translated)
    }

    override suspend fun healthCheck(): Boolean {
        val response = fetcher.get("${baseUrl.trimEnd('/')}/languages")
        return response.isSuccess && response.body.trimStart().startsWith("[")
    }

    private fun jsonEscape(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", " ")
        .replace("\t", " ")
}

/**
 * Key-less public endpoints verified from this environment. Mozhi fronts several engines,
 * so Google, Bing-backed DuckDuckGo and Yandex are independent providers: a rate limit
 * on one still leaves the others usable.
 */
object FreeTranslationInstances {

    data class Mozhi(val baseUrl: String, val engine: String)

    val mozhi: List<Mozhi> = listOf(
        Mozhi("https://mozhi.ducks.party", "google"),
        Mozhi("https://mozhi.ducks.party", "duckduckgo"),
        Mozhi("https://mozhi.adminforge.de", "duckduckgo"),
        Mozhi("https://mozhi.pussthecat.org", "duckduckgo"),
        Mozhi("https://mozhi.ducks.party", "yandex"),
    )

    const val APERTIUM_BASE = "https://apertium.org/apy"
}

/** Mozhi: no account, no key; the engine is part of the provider identity. */
class MozhiProvider(
    private val fetcher: HttpFetcher,
    private val baseUrl: String,
    private val engine: String = "google",
) : TranslationProvider {

    override val id: String = "mozhi:$engine:${baseUrl.trimEnd('/')}"
    override val label: String =
        "Mozhi ${engineLabel(engine)} (${baseUrl.removePrefix("https://").trimEnd('/')})"

    override suspend fun translate(text: String, from: String, to: String): ProviderResult {
        val url = buildString {
            append(baseUrl.trimEnd('/')).append("/api/translate?engine=")
            append(URLEncoder.encode(engine, "UTF-8"))
            append("&from=").append(URLEncoder.encode(from, "UTF-8"))
            append("&to=").append(URLEncoder.encode(to, "UTF-8"))
            append("&text=").append(URLEncoder.encode(text, "UTF-8"))
        }
        val response = fetcher.get(url, mapOf("Accept" to "application/json"))
        if (!response.isSuccess) {
            // Mozhi wraps provider 429s in a 500, so inspect the body as well.
            val quota = response.status == 429 ||
                response.body.contains("429") ||
                response.body.contains("rate limit", ignoreCase = true)
            return ProviderResult.Failure("HTTP ${response.status}", quotaExhausted = quota)
        }
        val root = runCatching { json.parseToJsonElement(response.body).jsonObject }.getOrNull()
            ?: return ProviderResult.Failure("unparseable response")
        val translated = root["translated-text"]?.jsonPrimitive?.content
        if (translated.isNullOrBlank() || translated.equals(text, ignoreCase = true)) {
            return ProviderResult.Failure("no translation returned")
        }
        return ProviderResult.Success(translated)
    }

    override suspend fun healthCheck(): Boolean =
        translate("hello", "en", "ar") is ProviderResult.Success

    private fun engineLabel(value: String): String = when (value) {
        "google" -> "Google"
        "duckduckgo" -> "DuckDuckGo"
        "yandex" -> "Yandex"
        else -> value.replaceFirstChar { it.uppercase() }
    }
}

/**
 * Apertium: free and key-less, but only for language pairs installed on the server
 * (English↔Spanish/French and others). Arabic is not one of them, so that pair falls
 * through to the next provider instead of pretending to translate.
 */
class ApertiumProvider(
    private val fetcher: HttpFetcher,
    private val baseUrl: String = FreeTranslationInstances.APERTIUM_BASE,
) : TranslationProvider {

    override val id: String = "apertium"
    override val label: String = "Apertium"

    override suspend fun translate(text: String, from: String, to: String): ProviderResult {
        val pair = URLEncoder.encode("$from|$to", "UTF-8")
        val url = "${baseUrl.trimEnd('/')}/translate?langpair=$pair&q=${URLEncoder.encode(text, "UTF-8")}"
        val response = fetcher.get(url, mapOf("Accept" to "application/json"))
        if (!response.isSuccess) return ProviderResult.Failure("HTTP ${response.status}")
        val root = runCatching { json.parseToJsonElement(response.body).jsonObject }.getOrNull()
            ?: return ProviderResult.Failure("unparseable response")
        val status = root["responseStatus"]?.jsonPrimitive?.content?.toIntOrNull() ?: 200
        val translated = root["responseData"]?.jsonObject
            ?.get("translatedText")?.jsonPrimitive?.content
        if (status != 200 || translated.isNullOrBlank()) {
            return ProviderResult.Failure("language pair not installed")
        }
        return ProviderResult.Success(translated)
    }

    override suspend fun healthCheck(): Boolean =
        translate("hello", "en", "es") is ProviderResult.Success
}

/** Lingva (Google front-end alternative) public instance. */
class LingvaProvider(
    private val fetcher: HttpFetcher,
    private val baseUrl: String,
) : TranslationProvider {

    override val id: String = "lingva:${baseUrl.trimEnd('/')}"
    override val label: String = "Lingva (${baseUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')})"
    override val requiresInstance: Boolean = true

    override suspend fun translate(text: String, from: String, to: String): ProviderResult {
        val url = "${baseUrl.trimEnd('/')}/api/v1/$from/$to/${URLEncoder.encode(text, "UTF-8")}"
        val response = fetcher.get(url, mapOf("Accept" to "application/json"))
        if (!response.isSuccess) {
            return ProviderResult.Failure("HTTP ${response.status}", quotaExhausted = response.status == 429)
        }
        val root = runCatching { json.parseToJsonElement(response.body).jsonObject }.getOrNull()
            ?: return ProviderResult.Failure("unparseable response")
        val translated = root["translation"]?.jsonPrimitive?.content
        if (translated.isNullOrBlank()) return ProviderResult.Failure("empty translation")
        return ProviderResult.Success(translated)
    }

    override suspend fun healthCheck(): Boolean {
        val response = fetcher.get("${baseUrl.trimEnd('/')}/api/v1/en/ar/hello")
        return response.isSuccess && response.body.contains("translation")
    }
}
