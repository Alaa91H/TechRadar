package com.techradar.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.techradar.app.data.repo.FeedSort
import com.techradar.app.data.sync.CollectPhase
import com.techradar.app.data.sync.CollectProgress
import com.techradar.app.ui.components.EmptyState
import com.techradar.app.ui.components.ItemCard
import com.techradar.app.ui.components.TopicChips
import com.techradar.app.ui.model.RadarUiState
import com.techradar.app.ui.model.TopicUi
import com.techradar.app.ui.model.TrendingTopicUi
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    state: RadarUiState,
    actions: RadarActions,
    strings: AppStrings,
    onOpen: (String) -> Unit,
) {
    val progress = state.syncProgress
    val syncing = progress.active || state.refreshing
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val chips = remember(state.topics, state.trending, state.selectedTopic) {
        // A trend is not a curated chip, so while it is the active filter it is added to the
        // strip: that keeps the selection visible and removable after the jump to the top.
        val selected = state.trending.firstOrNull { it.id == state.selectedTopic }
        if (selected != null && state.topics.none { it.id == selected.id }) {
            listOf(
                TopicUi(
                    id = selected.id,
                    label = selected.label,
                    labelAr = selected.labelAr,
                    origin = "DISCOVERED",
                    enabled = true,
                ),
            ) + state.topics
        } else {
            state.topics
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopicChips(
            topics = chips,
            selectedTopic = state.selectedTopic,
            allLabel = strings.p("الكل", "All"),
            onSelect = actions.selectTopic,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = state.sort == FeedSort.SMART,
                onClick = { actions.setSort(FeedSort.SMART) },
                label = { Text(strings.p("ذكي", "Smart")) },
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = state.sort == FeedSort.LATEST,
                onClick = { actions.setSort(FeedSort.LATEST) },
                label = { Text(strings.p("الأحدث", "Latest")) },
            )
            if (!syncing) {
                Spacer(Modifier.weight(1f))
                val log = state.syncLog
                Text(
                    text = log?.message ?: strings.p("لم تُجرَ مزامنة بعد", "No sync yet"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (state.searchQuery.isNotBlank() && !state.loading) {
            Text(
                text = if (state.feed.isEmpty()) {
                    strings.p(
                        "لا نتائج لـ «${state.searchQuery}»",
                        "No results for “${state.searchQuery}”",
                    )
                } else {
                    strings.p(
                        "نتائج البحث: ${state.feed.size} · مرتبة حسب الصلة",
                        "${state.feed.size} results · ranked by relevance",
                    )
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
        if (syncing) {
            SyncProgressBar(progress, strings, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        when {
            // The first frame is a story-shaped placeholder, not a spinner: the layout is
            // already in place when the query returns, so the feed appears without a jump.
            state.loading -> FeedSkeleton()
            state.feed.isEmpty() -> EmptyState(
                title = when {
                    state.favoritesOnly -> strings.p("لا مفضلة بعد", "Nothing saved yet")
                    state.searchQuery.isNotBlank() -> strings.p("لا نتائج", "No results")
                    state.selectedTopic.isNotEmpty() -> strings.p(
                        "لا أخبار في هذا الموضوع بعد",
                        "No stories in this topic yet",
                    )
                    else -> strings.p("لا أخبار بعد", "No news yet")
                },
                subtitle = when {
                    state.favoritesOnly -> strings.p(
                        "اضغط أيقونة الحفظ على أي خبر للاحتفاظ به هنا.",
                        "Tap the bookmark icon on any story to keep it here.",
                    )
                    state.searchQuery.isNotBlank() -> strings.p(
                        "جرّب كلمة أقصر أو امسح البحث لعرض كل الأخبار.",
                        "Try a shorter word or clear the search to see the full feed.",
                    )
                    state.selectedTopic.isNotEmpty() -> strings.p(
                        "اختر موضوعاً آخر أو اضغط «الكل» لعرض كل الأخبار.",
                        "Pick another topic or tap All to see every story.",
                    )
                    else -> strings.p(
                        "اسحب للأسفل أو اضغط تحديث لبدء جمع الأخبار من المصادر المفعّلة.",
                        "Pull down or hit refresh to start collecting from enabled sources.",
                    )
                },
            )
            else -> PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = actions.syncNow,
                modifier = Modifier.fillMaxSize(),
            ) {
                val showTrends = state.trending.isNotEmpty() &&
                    !state.favoritesOnly &&
                    state.searchQuery.isBlank() &&
                    state.selectedTopic.isEmpty()
                // X puts what is rising inside the timeline, a few posts down.
                val lead = if (showTrends) minOf(TRENDS_AFTER_STORIES, state.feed.size) else state.feed.size
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = state.feed.take(lead),
                        key = { it.id },
                        // One content type lets Compose reuse the same slot for every story.
                        contentType = { "story" },
                    ) { item ->
                        ItemCard(
                            item = item,
                            strings = strings,
                            onOpen = { onOpen(item.id) },
                            onToggleFavorite = { actions.toggleFavorite(item.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    if (showTrends) {
                        item(key = "trending", contentType = "trending") {
                            NewTopicsCard(
                                topics = state.trending,
                                strings = strings,
                                onOpen = { topic ->
                                    // Filter to the topic, then return to the top where the
                                    // chosen topic is shown as a selected chip.
                                    actions.selectTopic(topic.id)
                                    scope.launch { listState.scrollToItem(0) }
                                },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    items(
                        items = state.feed.drop(lead),
                        key = { it.id },
                        contentType = { "story" },
                    ) { item ->
                        ItemCard(
                            item = item,
                            strings = strings,
                            onOpen = { onOpen(item.id) },
                            onToggleFavorite = { actions.toggleFavorite(item.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    if (state.feedHasMore) {
                        item(key = "load-more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                TextButton(onClick = actions.loadMoreFeed) {
                                    Text(strings.p("عرض المزيد", "Load more"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How many stories sit above the trend card, so it is met while browsing. */
private const val TRENDS_AFTER_STORIES = 3

/**
 * What is rising, in the shape X uses: a compact card inside the timeline. Rows are the
 * topics the collector discovered, newest and best-covered first.
 */
@Composable
private fun NewTopicsCard(
    topics: List<TrendingTopicUi>,
    strings: AppStrings,
    onOpen: (TrendingTopicUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.TrendingUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = strings.p("مواضيع جديدة", "New topics"),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = strings.p(
                            "تُكتشف من عناوين الأخبار الجارية",
                            "Discovered from live headlines",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            topics.forEachIndexed { index, topic ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(topic) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            // Force LTR so the hash stays in front of the name in an RTL layout.
                            text = "\u202A#${topic.display(strings.isArabic)}\u202C",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = topicSubtitle(topic, strings),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun topicSubtitle(topic: TrendingTopicUi, strings: AppStrings): String {
    val age = strings.timeAgo(topic.firstSeenAt)
    return if (topic.stories > 0) {
        strings.p("${topic.stories} من الأخبار · $age", "${topic.stories} stories · $age")
    } else {
        strings.p("موضوع جديد · $age", "New topic · $age")
    }
}

/** Placeholder feed shown until the first query returns. */
@Composable
private fun FeedSkeleton() {
    val transition = rememberInfiniteTransition(label = "feed-skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeleton-alpha",
    )
    val bar = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(6) { SkeletonCard(bar) }
    }
}

@Composable
private fun SkeletonCard(bar: Color) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(bar),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    SkeletonBar(bar, 0.42f, 11.dp)
                    Spacer(Modifier.height(6.dp))
                    SkeletonBar(bar, 0.28f, 9.dp)
                }
            }
            Spacer(Modifier.height(14.dp))
            SkeletonBar(bar, 0.95f, 15.dp)
            Spacer(Modifier.height(7.dp))
            SkeletonBar(bar, 0.72f, 15.dp)
        }
    }
}

@Composable
private fun SkeletonBar(color: Color, widthFraction: Float, height: Dp) {
    Box(
        Modifier
            .fillMaxWidth(widthFraction)
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(color),
    )
}

/** Determinate bar fed by the collector: it counts sources as their fetch settles. */
@Composable
private fun SyncProgressBar(progress: CollectProgress, strings: AppStrings, modifier: Modifier = Modifier) {
    val fetching = progress.phase == CollectPhase.FETCHING && progress.total > 0
    Column(modifier.fillMaxWidth()) {
        if (fetching) {
            LinearProgressIndicator(
                progress = { progress.fraction },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            // Saving has no per-item counter exposed yet, so it must not look finished.
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = when {
                fetching -> strings.p(
                    "${progress.done} من ${progress.total} مصدراً · ${progress.inserted} جديد",
                    "${progress.done} of ${progress.total} sources · ${progress.inserted} new",
                )
                progress.active -> strings.p(
                    "تحليل وحفظ الأخبار… ${progress.inserted} جديد",
                    "Classifying and saving… ${progress.inserted} new",
                )
                else -> strings.p("جارٍ بدء المزامنة…", "Starting sync…")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
