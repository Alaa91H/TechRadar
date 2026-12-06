package com.techradar.app

import android.content.Context
import com.techradar.app.data.local.TechRadarDatabase
import com.techradar.app.data.network.OkHttpFetcher
import com.techradar.app.data.read.ArticleService
import com.techradar.app.data.notify.Notifier
import com.techradar.app.data.repo.CompanyRepository
import com.techradar.app.data.repo.ItemRepository
import com.techradar.app.data.repo.OfferRepository
import com.techradar.app.data.repo.Seeder
import com.techradar.app.data.repo.SourceRepository
import com.techradar.app.data.repo.TopicRepository
import com.techradar.app.data.settings.SettingsRepository
import com.techradar.app.data.sync.Collector
import com.techradar.app.data.translate.TranslationService
import com.techradar.app.work.SyncScheduler

data class StorageStats(
    val items: Int = 0,
    val favorites: Int = 0,
    val offers: Int = 0,
    val sources: Int = 0,
    val companies: Int = 0,
    val topics: Int = 0,
    val databaseBytes: Long = 0,
) {
    val databaseLabel: String
        get() = when {
            databaseBytes >= 1024 * 1024 -> "%.1f م.ب".format(databaseBytes / (1024.0 * 1024.0))
            databaseBytes >= 1024 -> "%.0f ك.ب".format(databaseBytes / 1024.0)
            else -> "$databaseBytes بايت"
        }
}

/**
 * Manual dependency container. A single graph keeps the app easy to reason about and
 * avoids annotation-processor overhead on top of Room's own KSP step.
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext
    val database: TechRadarDatabase = TechRadarDatabase.build(appContext)
    val fetcher: OkHttpFetcher = OkHttpFetcher(appContext.cacheDir)
    val settings: SettingsRepository = SettingsRepository(appContext)
    val seeder: Seeder = Seeder(database)
    val items: ItemRepository = ItemRepository(database)
    val sources: SourceRepository = SourceRepository(database, fetcher)
    val companies: CompanyRepository = CompanyRepository(database)
    val topics: TopicRepository = TopicRepository(database)
    val offers: OfferRepository = OfferRepository(database)
    val collector: Collector = Collector(fetcher, database, { settings.snapshot() }, seeder)
    val translationService: TranslationService = TranslationService(database, fetcher, settings)
    val articles: ArticleService = ArticleService(database, fetcher)
    val notifier: Notifier = Notifier(appContext, database, settings)
    val scheduler: SyncScheduler = SyncScheduler(appContext)

    fun syncLogFlow() = database.syncLog().latest()

    suspend fun storageStats(): StorageStats {
        val (items, favorites) = items.counts()
        return StorageStats(
            items = items,
            favorites = favorites,
            offers = offers.count(),
            sources = database.sources().count(),
            companies = database.companies().count(),
            topics = database.topics().count(),
            databaseBytes = appContext.getDatabasePath("techradar.db")?.length() ?: 0L,
        )
    }
}
