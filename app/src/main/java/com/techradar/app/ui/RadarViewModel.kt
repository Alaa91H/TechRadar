package com.techradar.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.techradar.app.AppContainer
import com.techradar.app.data.repo.DisplayItem
import com.techradar.app.data.repo.FeedSort
import com.techradar.app.data.settings.AppSettings
import com.techradar.app.ui.model.ArticleUi
import com.techradar.app.ui.model.ProviderHealthUi
import com.techradar.app.ui.model.RadarUiState
import com.techradar.app.ui.model.SourceUi
import com.techradar.app.ui.model.SyncLogUi
import com.techradar.app.ui.model.TopicUi
import com.techradar.app.ui.model.TrendingTopicUi
import com.techradar.core.discovery.TopicDiscovery
import com.techradar.app.ui.model.toUi
import com.techradar.core.model.TopicOrigin
import com.techradar.core.read.ArticleBlocks
import com.techradar.core.translate.LanguageDetector
import com.techradar.core.translate.TranslationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** All UI callbacks in one bundle so screens stay stateless. */
data class RadarActions(
    val selectTopic: (String) -> Unit = {},
    val setSort: (FeedSort) -> Unit = {},
    val syncNow: () -> Unit = {},
    val toggleFavorite: (String) -> Unit = {},
    val open: (String) -> Unit = {},
    val closeDetail: () -> Unit = {},
    val dismissNotice: () -> Unit = {},
    val setTargetLanguage: (String) -> Unit = {},
    val setUiLanguage: (String) -> Unit = {},
    val setTranslationEnabled: (Boolean) -> Unit = {},
    val addInstance: (String) -> Unit = {},
    val removeInstance: (String) -> Unit = {},
    val checkProviders: () -> Unit = {},
    val setSyncInterval: (Int) -> Unit = {},
    val setWifiOnly: (Boolean) -> Unit = {},
    val setNotifications: (Boolean) -> Unit = {},
    val setQuietStart: (Int) -> Unit = {},
    val setQuietEnd: (Int) -> Unit = {},
    val setTheme: (String) -> Unit = {},
    val setDynamicColor: (Boolean) -> Unit = {},
    val setRetentionDays: (Int) -> Unit = {},
    val setAutoTopics: (Boolean) -> Unit = {},
    val toggleSource: (String, Boolean) -> Unit = { _, _ -> },
    val addSource: (String, String) -> Unit = { _, _ -> },
    val deleteSource: (String) -> Unit = {},
    val toggleTopic: (String, Boolean) -> Unit = { _, _ -> },
    val translateDetail: () -> Unit = {},
    val clearCache: () -> Unit = {},
    val refreshStorage: () -> Unit = {},
    val loadMoreFeed: () -> Unit = {},
    val setSearch: (String) -> Unit = {},
    val toggleFavoritesOnly: () -> Unit = {},
    val reloadArticle: () -> Unit = {},
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class RadarViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(RadarUiState())
    val state: StateFlow<RadarUiState> = _state.asStateFlow()

    /** Everything the feed query depends on, so one flow drives the whole list. */
    private data class FeedFilters(
        val topic: String = "",
        val favoritesOnly: Boolean = false,
        val sort: FeedSort = FeedSort.LATEST,
        val limit: Int = FEED_PAGE,
    )

    private val filters = MutableStateFlow(FeedFilters())

    /** Raw text field value; the query itself waits for a pause so typing never queues queries. */
    private val searchInput = MutableStateFlow("")

    private val debouncedSearch = searchInput.debounce { query ->
        if (query.isBlank()) 0L else SEARCH_DEBOUNCE_MS
    }

    /** Items already handed to the translator; retrying a failing item on every emission loops. */
    private val translationAttempts: MutableSet<String> =
        java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())

    private var translationLanguage: String? = null

    /** Guards the automatic detail translation so a Room emission cannot restart it. */
    private var detailTranslationKey: String? = null
    private var detailTranslationJob: Job? = null

    private val detailId = MutableStateFlow<String?>(null)
    private val syncRequestedAt = MutableStateFlow(0L)

    private val settingsFlow: Flow<AppSettings> = container.settings.flow
    private val languageFlow = settingsFlow.map { it.targetLanguage }.distinctUntilChanged()

    val actions: RadarActions = RadarActions(
        selectTopic = { topic ->
            filters.update { it.copy(topic = topic, limit = FEED_PAGE) }
            _state.update { it.copy(selectedTopic = topic, feedLimit = FEED_PAGE) }
        },
        setSort = { value ->
            filters.update { it.copy(sort = value, limit = FEED_PAGE) }
            _state.update { it.copy(sort = value) }
        },
        syncNow = ::syncNow,
        toggleFavorite = ::toggleFavorite,
        open = { id ->
            detailTranslationJob?.cancel()
            detailTranslationKey = null
            detailId.value = id
            _state.update {
                it.copy(
                    detailLoading = true,
                    article = null,
                    articleTranslation = null,
                    articleTranslationBusy = false,
                    articleTranslationFailed = false,
                )
            }
            loadArticle(id)
        },
        closeDetail = {
            detailTranslationJob?.cancel()
            detailTranslationKey = null
            detailId.value = null
            _state.update {
                it.copy(
                    detail = null,
                    article = null,
                    articleLoading = false,
                    articleTranslation = null,
                    articleTranslationBusy = false,
                    articleTranslationFailed = false,
                )
            }
        },
        reloadArticle = { _state.value.detail?.let { loadArticle(it.id, force = true) } },
        dismissNotice = { _state.update { it.copy(notice = null) } },
        setTargetLanguage = { language -> launch { container.settings.setTargetLanguage(language) } },
        setUiLanguage = { language -> launch { container.settings.setUiLanguage(language) } },
        setTranslationEnabled = { enabled -> launch { container.settings.setTranslationEnabled(enabled) } },
        addInstance = ::addInstance,
        removeInstance = ::removeInstance,
        checkProviders = ::checkProviders,
        setSyncInterval = { minutes ->
            launch {
                container.settings.setSyncInterval(minutes)
                container.scheduler.reschedule(container.settings.snapshot())
            }
        },
        setWifiOnly = { enabled ->
            launch {
                container.settings.setWifiOnly(enabled)
                container.scheduler.reschedule(container.settings.snapshot())
            }
        },
        setNotifications = { enabled -> launch { container.settings.setNotifications(enabled) } },
        setQuietStart = { hour ->
            launch {
                val current = container.settings.snapshot()
                container.settings.setQuietHours(hour, current.quietEndHour)
            }
        },
        setQuietEnd = { hour ->
            launch {
                val current = container.settings.snapshot()
                container.settings.setQuietHours(current.quietStartHour, hour)
            }
        },
        setTheme = { theme -> launch { container.settings.setTheme(theme) } },
        setDynamicColor = { enabled -> launch { container.settings.setDynamicColor(enabled) } },
        setRetentionDays = { days -> launch { container.settings.setRetentionDays(days) } },
        setAutoTopics = { enabled -> launch { container.settings.setAutoTopics(enabled) } },
        toggleSource = { id, enabled -> launch { container.sources.setEnabled(id, enabled) } },
        addSource = { name, url -> addSource(name, url) },
        deleteSource = { id ->
            launch {
                val removed = container.sources.delete(id)
                notify(if (removed) "حُذف المصدر" else "لا يمكن حذف مصدر أساسي")
            }
        },
        toggleTopic = { id, enabled -> launch { container.topics.setEnabled(id, enabled) } },
        translateDetail = ::translateDetail,
        clearCache = { launch { clearCache() } },
        refreshStorage = { launch { refreshStorage() } },
        loadMoreFeed = {
            filters.update { it.copy(limit = (it.limit + FEED_PAGE).coerceAtMost(FEED_MAX)) }
        },
        setSearch = { query ->
            filters.update { it.copy(limit = FEED_PAGE) }
            searchInput.value = query
            _state.update { it.copy(searchQuery = query) }
        },
        toggleFavoritesOnly = {
            filters.update { it.copy(favoritesOnly = !it.favoritesOnly, limit = FEED_PAGE) }
            _state.update { it.copy(favoritesOnly = filters.value.favoritesOnly) }
        },
    )

    init {
        observeSettings()
        observeFeed()
        observeTopics()
        observeSources()
        observeSyncProgress()
        observeSyncLog()
        observeDetail()
        viewModelScope.launch {
            container.seeder.seedCatalogue()
            refreshStorage()
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsFlow.collect { settings ->
                val languageChanged = translationLanguage != settings.targetLanguage
                if (languageChanged) {
                    translationLanguage = settings.targetLanguage
                    translationAttempts.clear()
                    detailTranslationJob?.cancel()
                    detailTranslationKey = null
                }
                _state.update {
                    if (languageChanged) {
                        it.copy(
                            settings = settings,
                            articleTranslation = null,
                            articleTranslationBusy = false,
                            articleTranslationFailed = false,
                        )
                    } else {
                        it.copy(settings = settings)
                    }
                }
                // The open story must switch language with the setting, not wait for a reopen.
                if (languageChanged) _state.value.detail?.let { maybeAutoTranslate(it.id) }
            }
        }
    }

    private fun observeSyncProgress() {
        viewModelScope.launch {
            container.collector.progress.collect { progress ->
                _state.update { it.copy(syncProgress = progress) }
            }
        }
    }

    private fun observeFeed() {
        viewModelScope.launch {
            combine(filters, debouncedSearch, languageFlow) { current, search, language ->
                Triple(current, search.trim(), language)
            }
                .flatMapLatest { (current, search, language) ->
                    // Ask for one extra row so "load more" appears only when another page exists.
                    container.items.feed(
                        topic = current.topic,
                        language = language,
                        sort = current.sort,
                        limit = current.limit + 1,
                        search = search,
                        favoritesOnly = current.favoritesOnly,
                    ).map { rows -> Triple(rows, current.limit, language) }
                        // A translation landing elsewhere in the feed must not redraw the list.
                        .distinctUntilChanged()
                }.catch { _state.update { it.copy(loading = false) } }
                .collect { (rows, limit, language) ->
                    _state.update { current ->
                        current.copy(
                            feed = rows.take(limit).map { it.toUi() },
                            loading = false,
                            feedLimit = limit,
                            feedHasMore = rows.size > limit && limit < FEED_MAX,
                        )
                    }
                    translateVisible(rows, language)
                }
        }
    }

    /**
     * Translates the cards the reader can actually see, a few at a time. The background
     * worker keeps working through the backlog; this makes the open screen switch to the
     * target language without waiting for the next scheduled run.
     */
    private fun translateVisible(rows: List<DisplayItem>, language: String) {
        if (!_state.value.settings.translationEnabled) return
        val ids = rows.asSequence()
            .filter { !it.translated && it.item.language != language }
            .map { it.item.id }
            .filter { translationAttempts.add(it) }
            .take(VISIBLE_TRANSLATIONS)
            .toList()
        if (ids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            // Three at a time: the visible screen switches language in a third of the time
            // without bursting the free provider quotas.
            val gate = Semaphore(VISIBLE_TRANSLATION_PARALLELISM)
            coroutineScope {
                ids.map { id ->
                    async {
                        gate.withPermit {
                            runCatching { container.translationService.translateItemNow(id, language) }
                        }
                    }
                }.awaitAll()
            }
        }
    }

    private fun observeTopics() {
        viewModelScope.launch {
            combine(
                container.topics.all(),
                container.topics.trending(TRENDING_FETCH),
            ) { entries, trending -> entries to trending }
                .catch { }
                .collect { (entries, trending) ->
                    _state.update { current ->
                        current.copy(
                            // The chip strip stays curated; discovered terms live in the trend
                            // card, where they are presented as news rather than as categories.
                            topics = entries
                                .filter {
                                    it.topic.id != "general" &&
                                        it.topic.origin != TopicOrigin.DISCOVERED
                                }
                                .map { entry ->
                                    TopicUi(
                                        id = entry.topic.id,
                                        label = entry.topic.label,
                                        labelAr = entry.topic.labelAr,
                                        origin = entry.topic.origin.name,
                                        enabled = entry.enabled,
                                    )
                                },
                            // Only trends with stories behind them: a row that opens an
                            // empty feed is worse than no row at all.
                            trending = trending
                                .filter { it.stories > 0 }
                                .filterNot { TopicDiscovery.isNoiseWord(it.label) }
                                .take(TRENDING_VISIBLE)
                                .map { row ->
                                    TrendingTopicUi(
                                        id = row.id,
                                        label = row.label,
                                        labelAr = row.labelAr,
                                        firstSeenAt = row.firstSeenAt,
                                        stories = row.stories,
                                    )
                                },
                        )
                    }
                }
        }
    }

    private fun observeSources() {
        viewModelScope.launch {
            container.sources.all().catch { }.collect { entries ->
                _state.update { current ->
                    current.copy(
                        sources = entries.map { entry ->
                            val source = entry.source
                            SourceUi(
                                id = source.id,
                                name = source.name,
                                endpoint = source.endpoint,
                                kind = source.kind.name,
                                reliability = source.reliability.name,
                                language = source.language,
                                enabled = entry.enabled,
                                origin = entry.origin,
                                lastStatus = entry.lastStatus,
                                lastError = entry.lastError,
                                itemCount = entry.itemCount,
                                engine = entry.engine,
                            )
                        },
                    )
                }
            }
        }
    }

    private fun observeSyncLog() {
        viewModelScope.launch {
            container.syncLogFlow().catch { }.collect { log ->
                if (log == null) return@collect
                val finished = log.startedAt >= syncRequestedAt.value
                _state.update { current ->
                    current.copy(
                        syncLog = SyncLogUi(log.finishedAt, log.message.orEmpty(), log.inserted, log.duplicates, log.errors),
                        refreshing = if (finished) false else current.refreshing,
                    )
                }
                if (finished && syncRequestedAt.value > 0) {
                    notify(log.message ?: "اكتملت المزامنة")
                    syncRequestedAt.value = 0
                }
            }
        }
    }

    private fun observeDetail() {
        viewModelScope.launch {
            combine(detailId, languageFlow) { id, language -> id to language }
                .flatMapLatest { (id, language) ->
                    if (id == null) kotlinx.coroutines.flow.flowOf(null)
                    else container.items.detail(id, language)
                }
                .catch { }
                .collect { display ->
                    _state.update {
                        it.copy(detail = display?.toUi(), detailLoading = false)
                    }
                    // Opening a story translates title, summary and body automatically.
                    display?.let { maybeAutoTranslate(it.item.id) }
                }
        }
    }

    private fun syncNow() {
        if (_state.value.refreshing) return
        syncRequestedAt.value = System.currentTimeMillis()
        _state.update { it.copy(refreshing = true) }
        launch {
            val settings = container.settings.snapshot()
            container.scheduler.syncNow(settings)
        }
    }

    private fun toggleFavorite(id: String) {
        launch {
            val favorite = container.items.toggleFavorite(id)
            notify(if (favorite) "حُفظ في المفضلة" else "أُزيل من المفضلة")
        }
    }

    /**
     * Full text is fetched only for the story that is open, then cached in Room. Failures\n     * are silent: the detail screen keeps the feed summary.
     */
    private fun loadArticle(id: String, force: Boolean = false) {
        _state.update { it.copy(articleLoading = true) }
        viewModelScope.launch {
            val article = runCatching { container.articles.load(id, force) }.getOrNull()
            if (detailId.value != id) return@launch
            _state.update {
                it.copy(
                    articleLoading = false,
                    article = article?.let { content ->
                        ArticleUi(
                            text = content.text,
                            blocks = ArticleBlocks.decode(content.blocksJson),
                            imageUrl = content.imageUrl,
                            wordCount = content.wordCount,
                            fetchedAt = content.fetchedAt,
                        )
                    },
                )
            }
            // The body arrived after the detail row: translate it now.
            maybeAutoTranslate(id)
        }
    }

    private fun translateDetail() {
        val item = _state.value.detail ?: return
        // The button is the retry path: bypass the "already attempted" guard.
        detailTranslationKey = null
        maybeAutoTranslate(item.id, force = true)
    }

    /**
     * Translate the open story into the content language.
     *
     * The title/summary path reuses the list translation, and the full body goes through
     * [TranslationService.translateText] so it shares the persistent cache. A Room emission
     * caused by our own write must not restart the work, hence the key check. Nothing is
     * invented on failure: the original body stays visible and the button becomes a retry.
     */
    private fun maybeAutoTranslate(itemId: String, force: Boolean = false) {
        val settings = _state.value.settings
        val detail = _state.value.detail
        if (!settings.translationEnabled || detail == null || detail.id != itemId) return

        val target = settings.targetLanguage
        val body = _state.value.article?.text
        val key = "$itemId|$target|${body?.length ?: 0}|${body?.hashCode() ?: 0}"
        if (!force && (key == detailTranslationKey || _state.value.articleTranslation != null)) return

        val headText = detail.title + " " + detail.summary.orEmpty()
        val headNeeds = !detail.translated && LanguageDetector.detect(headText, detail.language) != target
        val bodyNeeds = !body.isNullOrBlank() && LanguageDetector.detect(body, detail.language) != target
        if (!headNeeds && !bodyNeeds) {
            detailTranslationKey = key
            _state.update { it.copy(articleTranslationBusy = false, articleTranslationFailed = false) }
            return
        }

        detailTranslationKey = key
        detailTranslationJob?.cancel()
        detailTranslationJob = viewModelScope.launch {
            _state.update { it.copy(articleTranslationBusy = true, articleTranslationFailed = false) }

            var headFailed = false
            if (headNeeds) {
                headFailed = !runCatching {
                    container.translationService.translateItemNow(itemId, target)
                }.getOrDefault(false)
            }

            var bodyFailed: Boolean? = null
            if (bodyNeeds && !body.isNullOrBlank()) {
                val result = runCatching {
                    container.translationService.translateText(body, target, detail.language)
                }.getOrNull()
                bodyFailed = when {
                    result == null -> true
                    result.status == TranslationStatus.TRANSLATED ||
                        result.status == TranslationStatus.CACHED -> {
                        val translated = result.text
                        if (translated.isNullOrBlank()) {
                            true
                        } else {
                            _state.update { it.copy(articleTranslation = translated) }
                            false
                        }
                    }
                    result.status == TranslationStatus.NOT_NEEDED -> false
                    else -> true
                }
            }

            _state.update {
                it.copy(
                    articleTranslationBusy = false,
                    articleTranslationFailed = bodyFailed ?: headFailed,
                )
            }
        }
    }

    private fun addSource(name: String, url: String) {
        launch {
            val error = container.sources.addCustom(name, url)
            notify(error ?: "أُضيف المصدر")
        }
    }

    private fun addInstance(url: String) {
        launch {
            val clean = url.trim().trimEnd('/')
            if (!clean.startsWith("https://") && !clean.startsWith("http://")) {
                notify("أضف رابط خدمة يبدأ بـ https://")
                return@launch
            }
            val current = container.settings.snapshot().customInstances
            if (current.contains(clean)) {
                notify("المزوّد مضاف مسبقاً")
                return@launch
            }
            container.settings.setCustomInstances(current + clean)
            notify("أُضيف مزوّد الترجمة")
        }
    }

    private fun removeInstance(url: String) {
        launch {
            val current = container.settings.snapshot().customInstances
            container.settings.setCustomInstances(current - url)
        }
    }

    private fun checkProviders() {
        if (_state.value.checkingProviders) return
        _state.update { it.copy(checkingProviders = true) }
        launch {
            val results = container.translationService.healthCheck()
            _state.update { current ->
                current.copy(
                    checkingProviders = false,
                    translationHealth = results.map {
                        ProviderHealthUi(it.id, it.label, it.available, it.cooldownUntil, it.lastError)
                    },
                )
            }
        }
    }

    private fun clearCache() {
        launch {
            val removed = container.items.clearCache()
            refreshStorage()
            notify("حُذف $removed عنصراً من الذاكرة المحلية (المفضلة محفوظة)")
        }
    }

    private suspend fun refreshStorage() {
        _state.update { it.copy(storage = container.storageStats()) }
    }

    private fun notify(message: String) {
        _state.update { it.copy(notice = message) }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { runCatching { block() } }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            RadarViewModel(container) as T
    }

    private companion object {
        /** One screenful is 60 cards; the reader grows the window instead of paginating SQL. */
        const val FEED_PAGE = 60
        const val FEED_MAX = 300

        /** Small batches keep free translation quotas from being burned in one burst. */
        const val VISIBLE_TRANSLATIONS = 6
        const val VISIBLE_TRANSLATION_PARALLELISM = 3

        /** Typing pause before the feed query runs. */
        const val SEARCH_DEBOUNCE_MS = 180L

        /** Rows fetched from the topic table, then filtered down to what the card shows. */
        const val TRENDING_FETCH = 12
        const val TRENDING_VISIBLE = 5
    }
}
