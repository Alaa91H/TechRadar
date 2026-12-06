package com.techradar.core

import com.techradar.core.translate.CachedTranslation
import com.techradar.core.translate.HttpFetcher
import com.techradar.core.translate.HttpResult
import com.techradar.core.translate.ApertiumProvider
import com.techradar.core.translate.FreeTranslationInstances
import com.techradar.core.translate.LanguageDetector
import com.techradar.core.translate.MozhiProvider
import com.techradar.core.translate.ProviderResult
import com.techradar.core.translate.TranslationCache
import com.techradar.core.translate.TranslationEngine
import com.techradar.core.translate.TranslationProvider
import com.techradar.core.translate.TranslationStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationEngineTest {

    private class FakeProvider(
        override val id: String,
        private val respond: (String) -> ProviderResult,
        override val label: String = id,
    ) : TranslationProvider {
        var calls = 0
        override suspend fun translate(text: String, from: String, to: String): ProviderResult {
            calls++
            return respond(text)
        }

        override suspend fun healthCheck(): Boolean = true
    }

    private class MemoryCache : TranslationCache {
        val entries = mutableMapOf<String, CachedTranslation>()
        override suspend fun read(key: String): CachedTranslation? = entries[key]
        override suspend fun write(key: String, value: CachedTranslation) {
            entries[key] = value
        }
    }

    private class NoopFetcher : HttpFetcher {
        override suspend fun get(url: String, headers: Map<String, String>): HttpResult =
            HttpResult(200, "{}")

        override suspend fun post(
            url: String,
            body: String,
            contentType: String,
            headers: Map<String, String>,
        ): HttpResult = HttpResult(200, "{}")
    }

    @Test
    fun `falls back to the next provider when the first fails`() = runTest {
        val broken = FakeProvider("broken", { ProviderResult.Failure("HTTP 503") })
        val working = FakeProvider("working", { ProviderResult.Success("مرحبا") })
        val engine = TranslationEngine(
            providers = listOf(broken, working),
            interRequestDelayMs = 0,
        )
        val result = engine.translate("Hello world, this is a test sentence.", "en", "ar")
        assertEquals(TranslationStatus.TRANSLATED, result.status)
        assertEquals("working", result.provider)
        assertEquals("مرحبا", result.text)
        assertEquals(1, broken.calls)
        assertEquals(1, working.calls)
    }

    @Test
    fun `skips a provider while it is cooling down`() = runTest {
        val broken = FakeProvider("broken", { ProviderResult.Failure("quota", quotaExhausted = true) })
        val working = FakeProvider("working", { ProviderResult.Success("ok") })
        val engine = TranslationEngine(listOf(broken, working), interRequestDelayMs = 0)

        engine.translate("Some text to translate", "en", "ar")
        engine.translate("Different text to translate", "en", "ar")
        assertEquals(1, broken.calls)
        assertEquals(2, working.calls)
    }

    @Test
    fun `caches translations and reports cached status`() = runTest {
        val cache = MemoryCache()
        val provider = FakeProvider("p", { ProviderResult.Success("نص") })
        val engine = TranslationEngine(listOf(provider), cache = cache, interRequestDelayMs = 0)

        val first = engine.translate("Text", "en", "ar")
        val second = engine.translate("Text", "en", "ar")
        assertEquals(TranslationStatus.TRANSLATED, first.status)
        assertEquals(TranslationStatus.CACHED, second.status)
        assertEquals(1, provider.calls)
        assertEquals(1, cache.entries.size)
    }

    @Test
    fun `does not translate text already in the target language`() = runTest {
        val provider = FakeProvider("p", { ProviderResult.Success("x") })
        val engine = TranslationEngine(listOf(provider), interRequestDelayMs = 0)
        val result = engine.translate("مرحبا بالعالم، هذا خبر تقني جديد", null, "ar")
        assertEquals(TranslationStatus.NOT_NEEDED, result.status)
        assertEquals(0, provider.calls)
    }

    @Test
    fun `returns failure without inventing text when every provider fails`() = runTest {
        val engine = TranslationEngine(
            providers = listOf(FakeProvider("a", { ProviderResult.Failure("down") })),
            interRequestDelayMs = 0,
        )
        val result = engine.translate("Hello", "en", "ar")
        assertEquals(TranslationStatus.FAILED, result.status)
        assertNull(result.text)
        assertTrue(result.error!!.contains("a: down"))
    }

    @Test
    fun `long text is split into provider sized chunks`() {
        val sentence = "This is a sentence about technology news. "
        val text = sentence.repeat(60)
        val chunks = TranslationEngine.chunk(text, 420)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 420 })
        assertEquals(text.trim(), chunks.joinToString(" ").trim())
    }

    @Test
    fun `engine translates every chunk of a long article`() = runTest {
        val provider = FakeProvider("p", { text -> ProviderResult.Success("[$text]") })
        val engine = TranslationEngine(listOf(provider), interRequestDelayMs = 0, maxChunkChars = 80)
        val article = (1..8).joinToString(" ") { "Sentence number $it is here and carries technology details." }
        val result = engine.translate(article, "en", "ar")
        assertEquals(TranslationStatus.TRANSLATED, result.status)
        assertTrue(provider.calls >= 2)
        assertTrue(result.text!!.contains("Sentence number 8"))
    }

    @Test
    fun `keeps paragraph boundaries in a translated article`() = runTest {
        val provider = FakeProvider("p", { text -> ProviderResult.Success("[$text]") })
        val engine = TranslationEngine(listOf(provider), interRequestDelayMs = 0)
        val first = "The first paragraph explains the new packaging and why it lowers the power budget for thin laptops."
        val second = "The second paragraph compares the memory subsystem with the previous generation and its bandwidth gain."
        val result = engine.translate("$first\n\n$second", "en", "ar")
        assertEquals(TranslationStatus.TRANSLATED, result.status)
        assertEquals("[$first]\n\n[$second]", result.text)
    }

    @Test
    fun `rejects a truncated provider answer and tries the next provider`() = runTest {
        val broken = FakeProvider("broken", { text -> ProviderResult.Success(text.take(5)) })
        val working = FakeProvider("working", { text -> ProviderResult.Success("ترجمة كاملة: $text") })
        val engine = TranslationEngine(listOf(broken, working), interRequestDelayMs = 0, maxChunkChars = 200)
        val article = (1..4).joinToString(" ") {
            "This sentence number $it contains enough words to make a complete translated paragraph."
        }
        val result = engine.translate(article, "en", "ar")
        assertEquals(TranslationStatus.TRANSLATED, result.status)
        assertEquals("working", result.provider)
        assertTrue(result.text!!.contains("sentence number 4"))
        assertEquals(1, broken.calls)
    }

    @Test
    fun `mozhi provider encodes the engine and parses translated-text`() = runTest {
        var requested = ""
        val fetcher = object : HttpFetcher {
            override suspend fun get(url: String, headers: Map<String, String>): HttpResult {
                requested = url
                return HttpResult(200, """{"translated-text":"مرحبا"}""")
            }

            override suspend fun post(
                url: String,
                body: String,
                contentType: String,
                headers: Map<String, String>,
            ): HttpResult = HttpResult(200, "{}")
        }
        val provider = MozhiProvider(fetcher, "https://mozhi.example", "duckduckgo")
        val result = provider.translate("hello world", "en", "ar")
        assertEquals(ProviderResult.Success("مرحبا"), result)
        assertTrue(requested.contains("engine=duckduckgo"))
        assertTrue(requested.contains("text=hello+world"))
        assertEquals("mozhi:duckduckgo:https://mozhi.example", provider.id)
    }

    @Test
    fun `apertium parses responseData and reports its pair`() = runTest {
        val fetcher = object : HttpFetcher {
            override suspend fun get(url: String, headers: Map<String, String>): HttpResult =
                HttpResult(
                    200,
                    """{"responseData":{"translatedText":"hola"},"responseStatus":200}""",
                )

            override suspend fun post(
                url: String,
                body: String,
                contentType: String,
                headers: Map<String, String>,
            ): HttpResult = HttpResult(200, "{}")
        }
        val provider = ApertiumProvider(fetcher, "https://apertium.example/apy")
        assertEquals(
            ProviderResult.Success("hola"),
            provider.translate("hello", "en", "es"),
        )
    }

    @Test
    fun `shipped free translation endpoints are https`() {
        assertTrue(FreeTranslationInstances.mozhi.isNotEmpty())
        FreeTranslationInstances.mozhi.forEach { spec ->
            assertTrue(spec.baseUrl.startsWith("https://"))
        }
    }

    @Test
    fun `detects language by script and function words`() {
        assertEquals("ar", LanguageDetector.detect("أعلنت جوجل عن نموذج جديد للذكاء الاصطناعي اليوم"))
        assertEquals("en", LanguageDetector.detect("Google announced a new artificial intelligence model today"))
        assertEquals("es", LanguageDetector.detect("Google anunció para los usuarios una nueva función con la app"))
        assertEquals("de", LanguageDetector.detect("Die Firma hat für die Nutzer eine neue Funktion mit dem Update"))
        assertEquals("ja", LanguageDetector.detect("グーグルは新しいモデルを発表しました"))
        assertEquals("ru", LanguageDetector.detect("Компания объявила о новой модели для разработчиков"))
    }
}
