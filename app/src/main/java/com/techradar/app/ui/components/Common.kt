package com.techradar.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import com.techradar.app.ui.AppStrings
import com.techradar.app.ui.model.FeedItemUi
import com.techradar.app.ui.model.TopicUi
import com.techradar.core.text.Hash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Decoded bitmaps are shared across cards; the disk cache below survives restarts. */
private val imageCache = LruCache<String, Bitmap>(24 * 1024 * 1024)

private val imageClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
}

/** At most five image downloads at once, so a long feed never saturates the connection. */
private val imageSlots = Semaphore(5)

/**
 * Images and source icons with a disk cache, size-bounded decoding and single-flight
 * downloads. Favicon.ico alone is missing on many sites, so icons fall back to the
 * Apple touch icon a site publishes for its own logo.
 */
private object ImageStore {

    private const val ICON_PX = 96
    private const val MAX_FILES = 240

    private val flights = ConcurrentHashMap<String, Mutex>()
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    suspend fun load(context: Context, url: String, maxPx: Int, folder: String): Bitmap? {
        if (!url.startsWith("http")) return null
        val key = "$folder|$maxPx|$url"
        if (key in failed) return null
        return withContext(Dispatchers.IO) {
            val file = fileFor(context, folder, key)
            read(file)?.let { return@withContext it }
            imageSlots.withPermit {
                val lock = flights.getOrPut(key) { Mutex() }
                lock.withLock {
                    read(file)?.let { return@withLock it }
                    val bitmap = runCatching { download(url) }.getOrNull()?.let { decode(it, maxPx) }
                    if (bitmap == null) {
                        failed += key
                        return@withLock null
                    }
                    runCatching {
                        file.writeBytes(encode(bitmap))
                        trim(File(context.cacheDir, folder))
                    }
                    bitmap
                }
            }
        }
    }

    suspend fun loadIcon(context: Context, faviconUrl: String): Bitmap? {
        val host = runCatching { URI(faviconUrl).host }.getOrNull() ?: return null
        val candidates = listOf(
            faviconUrl,
            "https://$host/apple-touch-icon.png",
            "https://$host/apple-touch-icon-precomposed.png",
        )
        for (candidate in candidates) {
            load(context, candidate, ICON_PX, "site-icons")?.let { return it }
        }
        return null
    }

    private fun fileFor(context: Context, folder: String, key: String): File =
        File(File(context.cacheDir, folder).apply { mkdirs() }, Hash.sha1(key) + ".img")

    private fun read(file: File): Bitmap? =
        if (file.length() > 0) runCatching { decode(file.readBytes(), Int.MAX_VALUE) }.getOrNull() else null

    private fun download(url: String): ByteArray? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "TechRadar/1.0 (Android)")
            .build()
        return imageClient.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body.bytes() else null
        }
    }

    private fun encode(bitmap: Bitmap): ByteArray =
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }

    private fun decode(bytes: ByteArray, maxPx: Int): Bitmap? {
        if (bytes.size > 6 * 1024 * 1024) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxPx != Int.MAX_VALUE &&
            (bounds.outWidth / sample > maxPx * 2 || bounds.outHeight / sample > maxPx * 2)
        ) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        if (maxPx == Int.MAX_VALUE) return decoded
        val longest = maxOf(decoded.width, decoded.height)
        if (longest <= maxPx) return decoded
        val scale = maxPx.toFloat() / longest
        return decoded.scale(
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
        )
    }

    /** Keeps the image folder bounded without a background job. */
    private fun trim(folder: File) {
        val files = folder.listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES).forEach { it.delete() }
    }
}

/** Network image with a memory + disk cache, decoded to the size the surface needs. */
@Composable
fun NetworkImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    maxPx: Int = 1200,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val key = "$maxPx|$url"
    var bitmap by remember(key) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(key) {
        if (url.isNullOrBlank()) return@LaunchedEffect
        bitmap = imageCache.get(key)
            ?: ImageStore.load(context, url, maxPx, "images")?.also { imageCache.put(key, it) }
    }
    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Science,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            )
        }
    }
}

/** Deterministic accent per source so the same outlet always reads the same. */
fun sourceColor(name: String): Color {
    val palette = listOf(
        Color(0xFF4F6BFF), Color(0xFF00A7B5), Color(0xFFB05AFF), Color(0xFFE8590C),
        Color(0xFF2F9E44), Color(0xFFD6336C), Color(0xFF7048E8), Color(0xFF1098AD),
    )
    val index = (name.hashCode() and 0x7FFFFFFF) % palette.size
    return palette[index]
}

fun topicIcon(topicId: String): ImageVector = when {
    topicId.startsWith("ai") -> Icons.Outlined.Bolt
    topicId.startsWith("hardware-cpu") || topicId.startsWith("hardware-gpu") -> Icons.Outlined.Memory
    topicId.startsWith("hardware-mobile") -> Icons.Outlined.Smartphone
    topicId.startsWith("hardware-network") || topicId.startsWith("protocols") -> Icons.Outlined.Wifi
    topicId.startsWith("security") -> Icons.Outlined.Security
    topicId.startsWith("cloud") -> Icons.Outlined.Cloud
    topicId.startsWith("gaming") || topicId.startsWith("games") -> Icons.Outlined.SportsEsports
    topicId.startsWith("os-") -> Icons.Outlined.Terminal
    topicId.startsWith("oss") || topicId.startsWith("dev") -> Icons.Outlined.Code
    topicId.startsWith("science") -> Icons.Outlined.Science
    topicId.startsWith("products") -> Icons.Outlined.NewReleases
    else -> Icons.Outlined.NewReleases
}

@Composable
fun TopicChips(
    topics: List<TopicUi>,
    selectedTopic: String,
    allLabel: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
    ) {
        item {
            FilterChip(
                selected = selectedTopic.isEmpty(),
                onClick = { onSelect("") },
                label = { Text(allLabel) },
            )
        }
        items(topics, key = { it.id }) { topic ->
            FilterChip(
                selected = selectedTopic == topic.id,
                onClick = { onSelect(if (selectedTopic == topic.id) "" else topic.id) },
                label = { Text(topic.label, maxLines = 1) },
                leadingIcon = {
                    val icon = if (topic.origin == "DISCOVERED") {
                        Icons.AutoMirrored.Outlined.TrendingUp
                    } else {
                        topicIcon(topic.id)
                    }
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                },
            )
        }
    }
}

@Composable
fun ItemCard(
    item: FeedItemUi,
    strings: AppStrings,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceMark(item.sourceName, sourceColor(item.sourceName), item.faviconUrl)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.sourceName,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${strings.timeAgo(item.publishedAt)} · ${strings.kindLabel(item.kind)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (item.favorite) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = strings.p("حفظ", "Save"),
                        tint = if (item.favorite) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val summary = item.summary
                    if (!summary.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val imageUrl = item.imageUrl
                if (!imageUrl.isNullOrBlank()) {
                    NetworkImage(
                        url = imageUrl,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(16.dp)),
                        contentDescription = null,
                        maxPx = 320,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Badge(
                    text = strings.p("ثقة: ", "trust: ") + strings.reliabilityLabel(item.reliability),
                    container = when (item.reliability) {
                        "OFFICIAL" -> MaterialTheme.colorScheme.primaryContainer
                        "ESTABLISHED" -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    content = MaterialTheme.colorScheme.onSurface,
                )
                if (item.translated) {
                    Badge(
                        text = strings.p("مترجم", "translated"),
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                if (item.corroboration > 1) {
                    Badge(
                        text = "×${item.corroboration}",
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

/**
 * Source mark: the outlet's own icon, fitted inside the circle rather than cropped, so
 * wordmarks and non-square logos stay readable at the size the card gives them.
 */
@Composable
private fun SourceMark(name: String, color: Color, faviconUrl: String?) {
    val context = LocalContext.current
    var bitmap by remember(faviconUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(faviconUrl) {
        if (faviconUrl.isNullOrBlank()) return@LaunchedEffect
        bitmap = imageCache.get("icon|$faviconUrl")
            ?: ImageStore.loadIcon(context, faviconUrl)?.also { imageCache.put("icon|$faviconUrl", it) }
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        val icon = bitmap
        if (icon != null) {
            Image(
                bitmap = icon.asImageBitmap(),
                contentDescription = name,
                modifier = Modifier.fillMaxSize().padding(6.dp),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(
                text = name.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = color,
            )
        }
    }
}

/**
 * Compact label. A disabled chip reserved a 48dp touch target for text that is never
 * tapped; three of those per card cost real layout work.
 */
@Composable
fun Badge(text: String, container: Color, content: Color) {
    Surface(color = container, contentColor = content, shape = RoundedCornerShape(50)) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun EmptyState(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.Bolt,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
