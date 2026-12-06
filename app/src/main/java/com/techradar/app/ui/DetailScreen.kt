package com.techradar.app.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.core.net.toUri
import com.techradar.app.ui.components.Badge
import com.techradar.app.ui.components.EmptyState
import com.techradar.app.ui.components.NetworkImage
import com.techradar.app.ui.model.RadarUiState
import com.techradar.core.read.ArticleBlock
import kotlin.math.roundToInt

@Composable
fun DetailScreen(state: RadarUiState, actions: RadarActions, strings: AppStrings) {
    val item = state.detail
    val context = LocalContext.current
    var viewerUrl by remember(item?.id) { mutableStateOf<String?>(null) }
    when {
        item == null && state.detailLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        item == null -> EmptyState(
            title = strings.p("الخبر غير متاح", "Story unavailable"),
            subtitle = strings.p(
                "قد يكون العنصر خارج فترة الاحتفاظ المحلي.",
                "The item may be outside the local retention window.",
            ),
        )
        else -> Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            val articleBlocks = state.article?.blocks.orEmpty()
            val inlineImages = articleBlocks
                .asSequence()
                .filter { it.type == ArticleBlock.IMAGE }
                .map { it.imageUrl }
                .toSet()
            // The lead image is often the first inline image; render it at its source
            // position instead of showing the same picture twice.
            val heroUrl = (state.article?.imageUrl ?: item.imageUrl)?.takeIf { it !in inlineImages }
            if (heroUrl != null) {
                NetworkImage(
                    url = heroUrl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { viewerUrl = heroUrl },
                    contentDescription = strings.p("صورة الخبر", "Story image"),
                    maxPx = 1400,
                )
                Spacer(Modifier.height(16.dp))
            }
            Text(item.title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${item.sourceName} · ${strings.shortDate(item.publishedAt)} · ${strings.timeAgo(item.publishedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Badge(
                    text = strings.reliabilityLabel(item.reliability),
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Badge(
                    text = strings.kindLabel(item.kind),
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (item.translated || state.articleTranslation != null) {
                    Badge(
                        text = strings.p("مترجم", "translated"),
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                item.badge?.let { badge ->
                    Badge(
                        text = badge,
                        container = MaterialTheme.colorScheme.surfaceVariant,
                        content = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.articleTranslationBusy) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = strings.p(
                            "جارٍ ترجمة الخبر تلقائياً…",
                            "Translating this story automatically…",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            val article = state.article
            val translatedBody = state.articleTranslation
            val summary = item.summary
            val articleText = translatedBody ?: article?.text
            if (articleText != null) {
                Text(
                    text = if (translatedBody != null) {
                        strings.p(
                            "النص الكامل مترجم · ${article?.readingMinutes ?: 1} د قراءة",
                            "Full text translated · ${article?.readingMinutes ?: 1} min read",
                        )
                    } else {
                        strings.p(
                            "النص الكامل من المصدر · ${article?.readingMinutes ?: 1} د قراءة",
                            "Full text from the source · ${article?.readingMinutes ?: 1} min read",
                        )
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(12.dp))
                ArticleBody(
                    text = articleText,
                    blocks = articleBlocks,
                    translated = translatedBody != null,
                    imageDescription = strings.p("صورة الخبر", "Story image"),
                    onImageClick = { viewerUrl = it },
                )
            } else {
                Text(
                    text = summary?.takeIf { it.isNotBlank() }
                        ?: strings.p("لا يوجد وصف في المصدر؛ افتح الخبر الأصلي للتفاصيل.", "No summary in the feed; open the original for details."),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (state.articleLoading) {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.p("جارٍ جلب النص الكامل من المصدر…", "Fetching the full text…"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = strings.p(
                            "تعذّر استخراج نص هذه الصفحة؛ استخدم زر المصدر الأصلي.",
                            "Could not extract this page; use the original source button.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = actions.reloadArticle,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(strings.p("إعادة المحاولة", "Try again"))
                    }
                }
            }
            if (state.articleTranslationFailed && !state.articleTranslationBusy) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = strings.p(
                        "تعذّرت الترجمة التلقائية لهذا الخبر. النص الأصلي معروض، ويمكنك إعادة المحاولة.",
                        "Automatic translation failed. The original text is shown; you can retry.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (item.topics.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item.topics.mapNotNull { topicId -> topicDisplay(topicId, state, strings) }
                        .distinct()
                        .take(3)
                        .forEach { label ->
                            AssistChip(
                                onClick = {},
                                enabled = false,
                                label = { Text(label) },
                            )
                        }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, item.url.toUri()))
                    }
                }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.p("المصدر الأصلي", "Original"))
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "${item.title}\n${item.url}")
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(share, item.title))
                    }
                }) {
                    Icon(Icons.Outlined.Share, contentDescription = null)
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { actions.toggleFavorite(item.id) }) {
                    Icon(
                        imageVector = if (item.favorite) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = strings.p("حفظ", "Save"),
                        tint = if (item.favorite) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.settings.translationEnabled &&
                    !state.articleTranslationBusy &&
                    (state.articleTranslationFailed ||
                        (state.articleTranslation == null &&
                            !item.translated &&
                            item.language != state.settings.targetLanguage))
                ) {
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = actions.translateDetail) {
                        Text(
                            if (state.articleTranslationFailed) {
                                strings.p("إعادة الترجمة", "Retry translation")
                            } else {
                                strings.p("ترجمة", "Translate")
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = strings.p(
                    "درجة الأهمية ${(item.importance * 100).toInt()}٪ · عدد المصادر المتطابقة ${item.corroboration}",
                    "Importance ${(item.importance * 100).toInt()}% · corroborating sources ${item.corroboration}",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            viewerUrl?.let { url ->
                ImageViewerDialog(
                    url = url,
                    strings = strings,
                    onDismiss = { viewerUrl = null },
                )
            }
        }
    }
}

/**
 * Rebuilds the publisher's flow. The original-language body uses the stored blocks
 * verbatim; a translated body is split into paragraphs and the images are placed at the
 * same relative position they had in the source, so translation cannot hide them.
 */
@Composable
private fun ArticleBody(
    text: String,
    blocks: List<ArticleBlock>,
    translated: Boolean,
    imageDescription: String,
    onImageClick: (String) -> Unit,
) {
    if (!translated && blocks.isNotEmpty()) {
        blocks.forEach { block ->
            when {
                block.type == ArticleBlock.IMAGE && block.imageUrl.isNotBlank() ->
                    ArticleImage(block.imageUrl, imageDescription, onImageClick)
                block.text.isNotBlank() -> ArticleParagraph(block.text)
            }
        }
        return
    }

    val paragraphs = text.split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }
    if (translated && blocks.any { it.type == ArticleBlock.IMAGE }) {
        val anchors = imageAnchors(blocks, paragraphs.size)
        anchors[0]?.forEach { ArticleImage(it, imageDescription, onImageClick) }
        paragraphs.forEachIndexed { index, paragraph ->
            ArticleParagraph(paragraph)
            anchors[index + 1]?.forEach { ArticleImage(it, imageDescription, onImageClick) }
        }
        return
    }
    paragraphs.forEach { ArticleParagraph(it) }
}

private fun imageAnchors(
    blocks: List<ArticleBlock>,
    paragraphCount: Int,
): Map<Int, List<String>> {
    val totalChars = blocks
        .filter { it.type == ArticleBlock.TEXT }
        .sumOf { it.text.length }
        .coerceAtLeast(1)
    var consumed = 0
    val anchors = linkedMapOf<Int, MutableList<String>>()
    blocks.forEach { block ->
        when {
            block.type == ArticleBlock.TEXT -> consumed += block.text.length
            block.type == ArticleBlock.IMAGE && block.imageUrl.isNotBlank() -> {
                val index = (consumed.toFloat() / totalChars * paragraphCount)
                    .roundToInt()
                    .coerceIn(0, paragraphCount)
                anchors.getOrPut(index) { mutableListOf() } += block.imageUrl
            }
        }
    }
    return anchors
}

@Composable
private fun ArticleParagraph(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ArticleImage(
    url: String,
    contentDescription: String,
    onImageClick: (String) -> Unit,
) {
    NetworkImage(
        url = url,
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable { onImageClick(url) },
        contentDescription = contentDescription,
        maxPx = 1400,
        contentScale = ContentScale.Fit,
    )
    Spacer(Modifier.height(16.dp))
}

private fun topicDisplay(topicId: String, state: RadarUiState, strings: AppStrings): String? {
    state.topics.firstOrNull { it.id == topicId }?.let { return it.display(strings.isArabic) }
    // Discovered terms are labelled from the trend card data instead of showing a raw id.
    state.trending.firstOrNull { it.id == topicId }?.let { return it.display(strings.isArabic) }
    return null
}
