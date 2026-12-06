package com.techradar.app.data.translate

import com.techradar.app.data.local.TechRadarDatabase
import com.techradar.app.data.local.TranslationCacheEntity
import com.techradar.app.data.local.TranslationEntity
import com.techradar.app.data.settings.AppSettings
import com.techradar.app.data.settings.SettingsRepository
import com.techradar.core.text.Text
import com.techradar.core.translate.ApertiumProvider
import com.techradar.core.translate.CachedTranslation
import com.techradar.core.translate.FreeTranslationInstances
import com.techradar.core.translate.HttpFetcher
import com.techradar.core.translate.LanguageDetector
import com.techradar.core.translate.LibreTranslateProvider
import com.techradar.core.translate.LingvaProvider
import com.techradar.core.translate.MozhiProvider
import com.techradar.core.translate.MyMemoryProvider
import com.techradar.core.translate.ProviderHealth
import com.techradar.core.translate.TranslationCache
import com.techradar.core.translate.TranslationEngine
import com.techradar.core.translate.TranslationProvider
import com.techradar.core.translate.TranslationResult
import com.techradar.core.translate.TranslationStatus
import java.util.concurrent.ConcurrentHashMap

data class TranslationReport(val translated: Int, val failed: Int, val message: String?)

/**
 * Wires the provider chain from settings, keeps a persistent translation cache, and
 * translates pending items in small batches so free quotas last.
 */
class TranslationService(
    private val db: TechRadarDatabase,
    private val fetcher: HttpFetcher,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val cache = object : TranslationCache {
        override suspend fun read(key: String): CachedTranslation? =
            db.translations().cacheGet(key)?.let { CachedTranslation(it.text, it.provider, it.createdAt) }

        override suspend fun write(key: String, value: CachedTranslation) {
            db.translations().cachePut(
                TranslationCacheEntity(key, value.text, value.provider, value.createdAt),
            )
        }
    }

    /**
     * One engine per settings shape. Rebuilding it per item threw away the provider
     * cooldowns, so a failing service was retried for every story; keeping it makes the
     * failover chain actually remember which provider is down.
     */
    private val engines = ConcurrentHashMap<String, TranslationEngine>()

    fun engineFor(appSettings: AppSettings): TranslationEngine {
        val key = appSettings.providerOrder.joinToString(",") + "|" +
            appSettings.customInstances.joinToString(",")
        return engines.computeIfAbsent(key) {
            TranslationEngine(
                providers = providersFor(appSettings),
                cache = cache,
                now = now,
            )
        }
    }

    fun providersFor(appSettings: AppSettings): List<TranslationProvider> {
        val providers = mutableListOf<TranslationProvider>()
        val order = appSettings.providerOrder.ifEmpty { AppSettings.DEFAULT_PROVIDERS }
        val custom = appSettings.customInstances
        order.distinct().forEach { id ->
            when (id) {
                "mymemory" -> providers += MyMemoryProvider(fetcher)
                "mozhi" -> {
                    FreeTranslationInstances.mozhi.forEach { spec ->
                        providers += MozhiProvider(fetcher, spec.baseUrl, spec.engine)
                    }
                    custom.filter { it.contains("mozhi", ignoreCase = true) }
                        .forEach { base -> providers += MozhiProvider(fetcher, base, "google") }
                }
                "apertium" -> providers += ApertiumProvider(fetcher)
                "libretranslate" -> custom
                    .filterNot {
                        it.contains("lingva", ignoreCase = true) ||
                            it.contains("mozhi", ignoreCase = true)
                    }
                    .forEach { base -> providers += LibreTranslateProvider(fetcher, base) }
                "lingva" -> custom
                    .filter { it.contains("lingva", ignoreCase = true) }
                    .forEach { base -> providers += LingvaProvider(fetcher, base) }
            }
        }
        return providers.distinctBy { it.id }
    }

    suspend fun translatePending(limit: Int = 10): TranslationReport {
        val appSettings = settings.snapshot()
        if (!appSettings.translationEnabled) return TranslationReport(0, 0, "الترجمة معطّلة")
        if (providersFor(appSettings).isEmpty()) return TranslationReport(0, 0, "لا مزوّد ترجمة متاح")
        val target = appSettings.targetLanguage
        val engine = engineFor(appSettings)
        val pending = db.items().pendingTranslation(target, limit)
        var translated = 0
        var failed = 0
        for (entity in pending) {
            val sourceLanguage = LanguageDetector.detect(
                entity.title + " " + entity.summary.orEmpty(),
                entity.language,
            )
            if (sourceLanguage == target) {
                // Nothing to translate: store the original so the query stops offering it.
                db.translations().upsert(
                    TranslationEntity(entity.id, target, entity.title, entity.summary, "source", now()),
                )
                continue
            }
            val titleResult = engine.translate(entity.title, sourceLanguage, target)
            val translatedTitle = titleResult.text
            if (titleResult.status == TranslationStatus.FAILED || translatedTitle == null) {
                failed++
                // Quota failures will not improve by immediately trying the next item.
                break
            }
            val summaryText = entity.summary
                ?.takeIf { it.length > 30 }
                ?.let { summary -> engine.translate(Text.truncate(summary, 1200), sourceLanguage, target) }
            db.translations().upsert(
                TranslationEntity(
                    itemId = entity.id,
                    language = target,
                    title = translatedTitle,
                    summary = summaryText?.text ?: entity.summary,
                    provider = titleResult.provider ?: "source",
                    createdAt = now(),
                ),
            )
            translated++
        }
        val message = when {
            translated > 0 -> "تُرجم $translated عنصراً"
            failed > 0 -> "فشلت الترجمة؛ ستُعاد المحاولة لاحقاً"
            else -> null
        }
        return TranslationReport(translated, failed, message)
    }

    suspend fun healthCheck(): List<ProviderHealth> =
        engineFor(settings.snapshot()).healthCheck()

    /**
     * Translate arbitrary text (the full story body) through the same provider chain and
     * persistent cache as the list. Returns the engine result so the caller can show
     * progress, keep the original on failure, and retry without inventing text.
     */
    suspend fun translateText(
        text: String,
        language: String,
        sourceHint: String? = null,
    ): TranslationResult {
        val appSettings = settings.snapshot()
        if (!appSettings.translationEnabled) {
            return TranslationResult(text = text, provider = null, status = TranslationStatus.NOT_NEEDED)
        }
        val source = LanguageDetector.detect(text, sourceHint)
        return engineFor(appSettings).translate(text, source, language)
    }

    suspend fun translateItemNow(itemId: String, language: String): Boolean {
        val entity = db.items().rawById(itemId) ?: return false
        val sourceLanguage = LanguageDetector.detect(
            entity.title + " " + entity.summary.orEmpty(),
            entity.language,
        )
        val engine = engineFor(settings.snapshot())
        val title = engine.translate(entity.title, sourceLanguage, language)
        // Already in the target language: do not write a fake "translation" row. A stored
        // source row would make the item look done forever, including after a wrong guess.
        if (title.status == TranslationStatus.NOT_NEEDED) return false
        val translatedTitle = title.text ?: return false
        val summary = entity.summary?.let { engine.translate(Text.truncate(it, 1200), sourceLanguage, language) }
        db.translations().upsert(
            TranslationEntity(
                itemId = entity.id,
                language = language,
                title = translatedTitle,
                summary = summary?.text ?: entity.summary,
                provider = title.provider ?: "source",
                createdAt = now(),
            ),
        )
        return true
    }
}
