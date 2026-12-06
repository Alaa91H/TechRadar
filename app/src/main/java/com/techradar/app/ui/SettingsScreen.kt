package com.techradar.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.techradar.app.ui.model.RadarUiState
import kotlin.math.roundToInt

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: RadarUiState,
    actions: RadarActions,
    strings: AppStrings,
    onOpenSources: () -> Unit,
) {
    val settings = state.settings
    var instanceInput by remember { mutableStateOf("") }
    val syncState = rememberSliderState(
        value = settings.syncIntervalMinutes.toFloat(),
        steps = SYNC_STEPS,
        trackRange = SYNC_MIN_MINUTES.toFloat()..SYNC_MAX_MINUTES.toFloat(),
    )
    // The settings flow can emit later than the first frame; keep the thumb and the
    // label on the stored value unless the reader is actively dragging.
    LaunchedEffect(settings.syncIntervalMinutes) {
        if (!syncState.isDragging &&
            snappedSyncMinutes(syncState.value) != settings.syncIntervalMinutes
        ) {
            syncState.value = settings.syncIntervalMinutes.toFloat()
        }
    }
    val syncMinutes = snappedSyncMinutes(syncState.value)
    var retentionDraft by remember(settings.retentionDays) {
        mutableFloatStateOf(settings.retentionDays.toFloat())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsCard(strings.p("لغة المحتوى", "Content language")) {
                Text(
                    strings.p(
                        "تُترجم الأخبار إلى هذه اللغة ويبقى النص الأصلي محفوظاً.",
                        "News is translated into this language; the original is always kept.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AppStrings.languages) { code ->
                        FilterChip(
                            selected = settings.targetLanguage == code,
                            onClick = { actions.setTargetLanguage(code) },
                            label = { Text(strings.languageName(code)) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(strings.p("لغة الواجهة", "Interface language"), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.uiLanguage == "ar",
                        onClick = { actions.setUiLanguage("ar") },
                        label = { Text("العربية") },
                    )
                    FilterChip(
                        selected = settings.uiLanguage == "en",
                        onClick = { actions.setUiLanguage("en") },
                        label = { Text("English") },
                    )
                }
            }
        }

        item {
            SettingsCard(strings.p("الترجمة", "Translation")) {
                SwitchRow(
                    title = strings.p("تفعيل الترجمة التلقائية", "Automatic translation"),
                    subtitle = strings.p(
                        "مزوّدون مجانيون دون مفاتيح API، مع تبديل تلقائي عند الفشل.",
                        "Free key-less providers with automatic failover.",
                    ),
                    checked = settings.translationEnabled,
                    onChange = actions.setTranslationEnabled,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    strings.p(
                        "مزوّدون مضافون: ${settings.customInstances.size}. يعمل MyMemory وMozhi تلقائياً دون مفاتيح (Google وDuckDuckGo وYandex)، وApertium للأزواج التي يدعمها، ويُجرَّب التالي عند تعطل أي خدمة. أضف نسخة Lingva أو LibreTranslate تثق بها.",
                        "Custom providers: ${settings.customInstances.size}. MyMemory and Mozhi work out of the box with Google, DuckDuckGo and Yandex, plus Apertium for its installed pairs, failing over automatically. Add a Lingva or LibreTranslate instance you trust.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = instanceInput,
                        onValueChange = { instanceInput = it },
                        label = { Text(strings.p("رابط المزوّد", "Provider URL")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = {
                        actions.addInstance(instanceInput)
                        instanceInput = ""
                    }) {
                        Icon(Icons.Outlined.Add, contentDescription = strings.p("إضافة", "Add"))
                    }
                }
                settings.customInstances.forEach { instance ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            instance,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { actions.removeInstance(instance) }) {
                            Icon(Icons.Outlined.Close, contentDescription = strings.p("إزالة", "Remove"))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = actions.checkProviders,
                        enabled = !state.checkingProviders,
                    ) {
                        Text(strings.p("فحص المزوّدين", "Check providers"))
                    }
                    Spacer(Modifier.width(12.dp))
                    if (state.checkingProviders) CircularProgressIndicator(Modifier.height(20.dp).width(20.dp))
                }
                state.translationHealth.forEach { provider ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (provider.available) "●" else "○",
                            color = if (provider.available) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(provider.label, style = MaterialTheme.typography.bodySmall)
                            provider.error?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    strings.p(
                        "لا يُستخدم أي واجهة غير مصرّح بها: Google Translate الرسمي يتطلب مفتاحاً مدفوعاً، لذلك يعتمد التطبيق على MyMemory والبدائل الحرة التي تضيفها، مع احترام حدود كل خدمة.",
                        "No unauthorised endpoints: official Google Translate needs a paid key, so the app uses MyMemory and the free alternatives you add, respecting each service's limits.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SettingsCard(strings.p("المزامنة", "Sync")) {
                Text(
                    strings.p("كل $syncMinutes دقيقة", "Every $syncMinutes minutes"),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    strings.p(
                        "من 15 دقيقة إلى 12 ساعة، بخطوات 15 دقيقة.",
                        "From 15 minutes to 12 hours, in 15-minute steps.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val next = (syncMinutes - SYNC_STEP_MINUTES)
                                .coerceAtLeast(SYNC_MIN_MINUTES)
                            syncState.value = next.toFloat()
                            actions.setSyncInterval(next)
                        },
                        enabled = syncMinutes > SYNC_MIN_MINUTES,
                    ) {
                        Icon(
                            Icons.Outlined.Remove,
                            contentDescription = strings.p("إنقاص وقت المزامنة", "Decrease sync interval"),
                        )
                    }
                    Slider(
                        state = syncState,
                        onValueChange = { value -> syncState.value = value },
                        onValueChangeFinished = {
                            actions.setSyncInterval(snappedSyncMinutes(syncState.value))
                        },
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            val next = (syncMinutes + SYNC_STEP_MINUTES)
                                .coerceAtMost(SYNC_MAX_MINUTES)
                            syncState.value = next.toFloat()
                            actions.setSyncInterval(next)
                        },
                        enabled = syncMinutes < SYNC_MAX_MINUTES,
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = strings.p("زيادة وقت المزامنة", "Increase sync interval"),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        strings.p("15 دقيقة", "15 min"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        strings.p("12 ساعة", "12 hours"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SwitchRow(
                    title = strings.p("المزامنة عبر Wi-Fi فقط", "Wi-Fi only"),
                    subtitle = strings.p(
                        "توفير بيانات الجوال؛ ينتظر WorkManager توفر الشبكة المناسبة.",
                        "Saves mobile data; WorkManager waits for the right network.",
                    ),
                    checked = settings.wifiOnly,
                    onChange = actions.setWifiOnly,
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = actions.syncNow, enabled = !state.refreshing) {
                    Text(
                        if (state.refreshing) strings.p("جارٍ التحديث…", "Syncing…")
                        else strings.p("مزامنة الآن", "Sync now"),
                    )
                }
                state.syncLog?.let { log ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${strings.timeAgo(log.finishedAt)} · ${log.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SettingsCard(strings.p("الإشعارات", "Notifications")) {
                SwitchRow(
                    title = strings.p("تنبيهات الأخبار المهمة", "Important story alerts"),
                    subtitle = strings.p(
                        "ثغرات حرجة، إصدارات نماذج، عروض تنتهي قريباً — بلا تكرار.",
                        "Critical CVEs, model releases, expiring offers — de-duplicated.",
                    ),
                    checked = settings.notificationsEnabled,
                    onChange = actions.setNotifications,
                )
                HourRow(
                    label = strings.p("بداية الهدوء", "Quiet from"),
                    hour = settings.quietStartHour,
                    onChange = actions.setQuietStart,
                )
                HourRow(
                    label = strings.p("نهاية الهدوء", "Quiet until"),
                    hour = settings.quietEndHour,
                    onChange = actions.setQuietEnd,
                )
                SwitchRow(
                    title = strings.p("اكتشاف تصنيفات جديدة تلقائياً", "Auto-discover new topics"),
                    subtitle = strings.p(
                        "مصطلحات متكررة عبر مصادر مستقلة تُقترح كمجالات جديدة.",
                        "Terms repeated across independent sources become proposed topics.",
                    ),
                    checked = settings.autoTopics,
                    onChange = actions.setAutoTopics,
                )
            }
        }

        item {
            SettingsCard(strings.p("المظهر", "Appearance")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeChip("system", strings.p("النظام", "System"), settings.theme, actions.setTheme)
                    ThemeChip("light", strings.p("فاتح", "Light"), settings.theme, actions.setTheme)
                    ThemeChip("dark", strings.p("داكن", "Dark"), settings.theme, actions.setTheme)
                }
                SwitchRow(
                    title = strings.p("ألوان النظام الديناميكية", "Dynamic system colours"),
                    subtitle = strings.p("أندرويد 12 فأحدث", "Android 12 and newer"),
                    checked = settings.dynamicColor,
                    onChange = actions.setDynamicColor,
                )
            }
        }

        item {
            SettingsCard(strings.p("التخزين", "Storage")) {
                Text(
                    strings.p(
                        "${state.storage.items} عنصراً · ${state.storage.favorites} مفضلة · ${state.storage.offers} عرضاً · ${state.storage.databaseLabel}",
                        "${state.storage.items} items · ${state.storage.favorites} saved · ${state.storage.offers} offers · ${state.storage.databaseLabel}",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    strings.p(
                        "الاحتفاظ لمدة ${retentionDraft.roundToInt()} يوماً (المفضلة لا تُحذف)",
                        "Keep for ${retentionDraft.roundToInt()} days (saved items are never deleted)",
                    ),
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    state = rememberSliderState(value = retentionDraft, trackRange = 7f..180f),
                    onValueChange = { value -> retentionDraft = value },
                    onValueChangeFinished = {
                        actions.setRetentionDays(retentionDraft.roundToInt().coerceIn(7, 180))
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenSources) {
                        Text(strings.p("المصادر والتصنيفات", "Sources & topics"))
                    }
                    OutlinedButton(onClick = actions.clearCache) {
                        Text(strings.p("تفريغ الذاكرة", "Clear cache"))
                    }
                }
            }
        }

        item {
            SettingsCard(strings.p("عن التطبيق", "About")) {
                Text(
                    strings.p(
                        "TECH RADAR منصة استخبارات تقنية تجمع الأخبار والمشاريع والثغرات والعروض من مصادر رسمية ومجتمعية وبحثية، وتصنّفها وتزيل تكرارها وتترجمها. لا حساب، لا مفاتيح API، ولا جمع لبيانات شخصية.",
                        "TECH RADAR is a technology intelligence reader that aggregates news, repositories, CVEs and offers from official, community and research sources, then classifies, de-duplicates and translates them. No account, no API keys, no personal data collection.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    strings.p(
                        "المستويات: رسمي (بيانات الشركات) · موثوق (صحافة تقنية) · مجتمع (نقاشات) · غير مؤكد. كل خبر يعرض مصدره وتاريخه ورابطه الأصلي.",
                        "Tiers: official (vendor statements) · established press · community · unverified. Every item shows its source, date and original link.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun HourRow(label: String, hour: Int, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange((hour + 23) % 24) }) {
            Icon(Icons.Outlined.Remove, contentDescription = null)
        }
        Text("%02d:00".format(hour), style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onChange((hour + 1) % 24) }) {
            Icon(Icons.Outlined.Add, contentDescription = null)
        }
    }
}

private const val SYNC_MIN_MINUTES = 15
private const val SYNC_MAX_MINUTES = 720
private const val SYNC_STEP_MINUTES = 15
private const val SYNC_STEPS = (SYNC_MAX_MINUTES - SYNC_MIN_MINUTES) / SYNC_STEP_MINUTES - 1

private fun snappedSyncMinutes(value: Float): Int =
    ((value / SYNC_STEP_MINUTES).roundToInt() * SYNC_STEP_MINUTES)
        .coerceIn(SYNC_MIN_MINUTES, SYNC_MAX_MINUTES)

@Composable
private fun ThemeChip(value: String, label: String, selected: String, onSelect: (String) -> Unit) {
    FilterChip(
        selected = selected == value,
        onClick = { onSelect(value) },
        label = { Text(label) },
    )
}
