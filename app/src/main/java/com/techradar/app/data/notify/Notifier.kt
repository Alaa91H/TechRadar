package com.techradar.app.data.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.techradar.app.MainActivity
import com.techradar.app.data.local.Mappers
import com.techradar.app.data.local.NotificationLogEntity
import com.techradar.app.data.local.TechRadarDatabase
import com.techradar.app.data.settings.SettingsRepository
import com.techradar.core.policy.NotificationPolicy
import com.techradar.core.policy.QuietHours
import java.util.Calendar

/**
 * Posts at most a handful of high-value alerts per run, never during quiet hours, never
 * twice for the same item or cluster.
 */
class Notifier(
    private val context: Context,
    private val db: TechRadarDatabase,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {

    fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ALERTS,
            "تنبيهات TECH RADAR",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "أخبار مهمة، ثغرات حرجة، إصدارات نماذج وعروض تنتهي قريباً"
            enableLights(true)
        }
        manager.createNotificationChannel(channel)
    }

    suspend fun notifyImportant(): Int {
        val appSettings = settings.snapshot()
        if (!appSettings.notificationsEnabled) return 0
        if (!canPost()) return 0
        val hour = Calendar.getInstance().apply { timeInMillis = now() }.get(Calendar.HOUR_OF_DAY)
        if (QuietHours.isQuiet(hour, appSettings.quietStartHour, appSettings.quietEndHour)) return 0

        val currentTime = now()
        val since = currentTime - 12 * HOUR_MS
        val alreadyNotified = db.notifications().keysSince(currentTime - 7 * DAY_MS).toSet()
        val hourlyCount = db.notifications().countSince(currentTime - HOUR_MS)
        val candidates = db.items()
            .recentWithTranslation(since, appSettings.targetLanguage, 80)
            .map { row -> Mappers.techItem(row) }
        val selected = NotificationPolicy(maxPerRun = 3, minImportance = 0.62, maxPerHour = 5)
            .select(candidates, alreadyNotified, hourlyCount)
        if (selected.isEmpty()) return 0

        var posted = 0
        selected.forEach { item ->
            val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle(item.sourceName)
                .setContentText(item.title)
                .setStyle(NotificationCompat.BigTextStyle().bigText(item.summary ?: item.title))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(openItemIntent(item.id))
                .setGroup(GROUP)
                .build()
            val delivered = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    false
                } else {
                    NotificationManagerCompat.from(context).notify(item.id.hashCode(), notification)
                    true
                }
            }.getOrDefault(false)
            // Do not record an alert that the system refused to post; it would suppress a
            // later retry even though the reader never saw it.
            if (!delivered) return@forEach
            db.notifications().insert(NotificationLogEntity(item.id, currentTime))
            db.notifications().insert(NotificationLogEntity(item.clusterId, currentTime))
            posted++
        }
        return posted
    }

    private fun openItemIntent(itemId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ITEM_ID, itemId)
        }
        return PendingIntent.getActivity(
            context,
            itemId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    companion object {
        const val CHANNEL_ALERTS = "radar_alerts"
        const val GROUP = "radar_group"
        const val EXTRA_ITEM_ID = "techradar.item_id"
        private const val HOUR_MS = 60L * 60 * 1000
        private const val DAY_MS = 24 * HOUR_MS
    }
}
