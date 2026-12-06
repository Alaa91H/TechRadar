package com.techradar.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "techradar_settings")

data class AppSettings(
    /** Language the reader wants the news in; original text is always kept. */
    val targetLanguage: String = "ar",
    val uiLanguage: String = "ar",
    val translationEnabled: Boolean = true,
    val providerOrder: List<String> = DEFAULT_PROVIDERS,
    /** Self-hosted LibreTranslate / Lingva instances, comma free list. */
    val customInstances: List<String> = emptyList(),
    val syncIntervalMinutes: Int = 180,
    val wifiOnly: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val theme: String = "system",
    val dynamicColor: Boolean = false,
    val retentionDays: Int = 30,
    val autoTopics: Boolean = true,
) {
    val providersConfigured: Boolean get() = providerOrder.isNotEmpty()

    companion object {
        /** Ordered failover chain; Mozhi supplies the key-less Google/DuckDuckGo/Yandex paths. */
        val DEFAULT_PROVIDERS = listOf(
            "mymemory", "mozhi", "apertium", "lingva", "libretranslate",
        )
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val targetLanguage = stringPreferencesKey("target_language")
        val uiLanguage = stringPreferencesKey("ui_language")
        val translationEnabled = booleanPreferencesKey("translation_enabled")
        val providerOrder = stringPreferencesKey("provider_order")
        val customInstances = stringPreferencesKey("custom_instances")
        val syncInterval = intPreferencesKey("sync_interval_minutes")
        val wifiOnly = booleanPreferencesKey("wifi_only")
        val notifications = booleanPreferencesKey("notifications_enabled")
        val quietStart = intPreferencesKey("quiet_start")
        val quietEnd = intPreferencesKey("quiet_end")
        val theme = stringPreferencesKey("theme")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val retentionDays = intPreferencesKey("retention_days")
        val autoTopics = booleanPreferencesKey("auto_topics")
    }

    val flow: Flow<AppSettings> = context.dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs -> prefs.toSettings() }

    suspend fun snapshot(): AppSettings = flow.first()

    suspend fun setTargetLanguage(language: String) = edit { it[Keys.targetLanguage] = language }
    suspend fun setUiLanguage(language: String) = edit { it[Keys.uiLanguage] = language }
    suspend fun setTranslationEnabled(enabled: Boolean) = edit { it[Keys.translationEnabled] = enabled }
    suspend fun setProviderOrder(providers: List<String>) =
        edit { it[Keys.providerOrder] = providers.joinToString(",") }

    suspend fun setCustomInstances(instances: List<String>) =
        edit { it[Keys.customInstances] = instances.joinToString(",") }

    suspend fun setSyncInterval(minutes: Int) = edit { it[Keys.syncInterval] = minutes.coerceIn(15, 1440) }
    suspend fun setWifiOnly(enabled: Boolean) = edit { it[Keys.wifiOnly] = enabled }
    suspend fun setNotifications(enabled: Boolean) = edit { it[Keys.notifications] = enabled }
    suspend fun setQuietHours(startHour: Int, endHour: Int) = edit {
        it[Keys.quietStart] = startHour.coerceIn(0, 23)
        it[Keys.quietEnd] = endHour.coerceIn(0, 23)
    }
    suspend fun setTheme(theme: String) = edit { it[Keys.theme] = theme }
    suspend fun setDynamicColor(enabled: Boolean) = edit { it[Keys.dynamicColor] = enabled }
    suspend fun setRetentionDays(days: Int) = edit { it[Keys.retentionDays] = days.coerceIn(1, 365) }
    suspend fun setAutoTopics(enabled: Boolean) = edit { it[Keys.autoTopics] = enabled }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        context.dataStore.edit { prefs -> block(prefs) }
    }

    private fun Preferences.toSettings(): AppSettings {
        val configured = this[Keys.providerOrder]
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }
            ?: AppSettings.DEFAULT_PROVIDERS
        // New key-less providers reach existing installs without discarding a saved order.
        val providers = (configured + AppSettings.DEFAULT_PROVIDERS).distinct()
        val instances = this[Keys.customInstances]
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.startsWith("http") }
            .orEmpty()
        return AppSettings(
            targetLanguage = this[Keys.targetLanguage] ?: "ar",
            uiLanguage = this[Keys.uiLanguage] ?: "ar",
            translationEnabled = this[Keys.translationEnabled] ?: true,
            providerOrder = providers,
            customInstances = instances,
            syncIntervalMinutes = this[Keys.syncInterval] ?: 180,
            wifiOnly = this[Keys.wifiOnly] ?: false,
            notificationsEnabled = this[Keys.notifications] ?: true,
            quietStartHour = this[Keys.quietStart] ?: 23,
            quietEndHour = this[Keys.quietEnd] ?: 7,
            theme = this[Keys.theme] ?: "system",
            dynamicColor = this[Keys.dynamicColor] ?: false,
            retentionDays = this[Keys.retentionDays] ?: 30,
            autoTopics = this[Keys.autoTopics] ?: true,
        )
    }
}
