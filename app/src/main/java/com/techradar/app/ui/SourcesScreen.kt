package com.techradar.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.techradar.app.ui.model.RadarUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcesScreen(state: RadarUiState, actions: RadarActions, strings: AppStrings) {
    var tab by remember { mutableIntStateOf(0) }
    var showDialog by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(
                selected = tab == 0,
                onClick = { tab = 0 },
                text = { Text(strings.p("المصادر (${state.sources.size})", "Sources (${state.sources.size})")) },
            )
            Tab(
                selected = tab == 1,
                onClick = { tab = 1 },
                text = { Text(strings.p("التصنيفات (${state.topics.size})", "Topics (${state.topics.size})")) },
            )
        }
        if (tab == 0) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        strings.p(
                            "المعطّل يتوقف عن الجمع فوراً، وأخباره القديمة تبقى.",
                            "Disabled sources stop collecting immediately; old items remain.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { showDialog = true }) {
                        Text(strings.p("إضافة", "Add"))
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    items(state.sources, key = { it.id }) { source ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(source.name, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        text = buildString {
                                            append(strings.reliabilityLabel(source.reliability))
                                            append(" · ")
                                            append(source.engine)
                                            if (source.itemCount > 0) append(" · ${source.itemCount} عنصر")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = source.endpoint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (source.lastStatus == "FAIL") {
                                        Text(
                                            text = strings.p("آخر فحص فشل: ", "Last check failed: ") +
                                                (source.lastError ?: ""),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 2,
                                        )
                                    }
                                }
                                if (source.origin != "SEED") {
                                    IconButton(onClick = { actions.deleteSource(source.id) }) {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = strings.p("حذف", "Delete"),
                                        )
                                    }
                                }
                                Switch(
                                    checked = source.enabled,
                                    onCheckedChange = { enabled -> actions.toggleSource(source.id, enabled) },
                                )
                            }
                            HorizontalDivider(Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    Text(
                        strings.p(
                            "التصنيفات مصدرها بيانات قابلة للتوسع: الأولية ثابتة، والمكتشفة تُضاف تلقائياً من التغطية الفعلية.",
                            "Topics are data: seeds are fixed, discovered ones are added automatically from real coverage.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                items(state.topics, key = { it.id }) { topic ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(topic.display(strings.isArabic), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = if (topic.origin == "DISCOVERED") {
                                    strings.p("مكتشف تلقائياً", "auto-discovered")
                                } else {
                                    strings.p("تصنيف أساسي", "seed topic")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = topic.enabled,
                            onCheckedChange = { enabled -> actions.toggleTopic(topic.id, enabled) },
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    if (showDialog) {
        AddSourceDialog(
            strings = strings,
            onDismiss = { showDialog = false },
            onAdd = { name, url ->
                actions.addSource(name, url)
                showDialog = false
            },
        )
    }
}

@Composable
private fun AddSourceDialog(strings: AppStrings, onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.p("إضافة مصدر", "Add source")) },
        text = {
            Column {
                Text(
                    strings.p(
                        "أضف رابط تغذية RSS/Atom، أو رابط صفحة موقع وسيكتشف التطبيق تغذيتها. سيُختبر المصدر في أول مزامنة ويُعطّل تلقائياً إذا فشل.",
                        "Add a feed URL, or a site page and the app will discover its feed. The source is probed on the next sync and disabled if it fails.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.p("اسم المصدر", "Source name")) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(strings.p("رابط التغذية", "Feed URL")) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(name, url) }, enabled = name.isNotBlank() && url.isNotBlank()) {
                Text(strings.p("إضافة", "Add"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.p("إلغاء", "Cancel")) }
        },
    )
}
