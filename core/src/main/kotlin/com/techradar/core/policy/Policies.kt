package com.techradar.core.policy

import com.techradar.core.model.TechItem

/** Background scheduling rules shared by the app and its workers. */
object SyncPolicy {

    const val MIN_INTERVAL_MINUTES = 15L
    const val DEFAULT_INTERVAL_MINUTES = 180L
    const val MAX_INTERVAL_MINUTES = 1440L

    fun clampInterval(requestedMinutes: Long): Long =
        requestedMinutes.coerceIn(MIN_INTERVAL_MINUTES, MAX_INTERVAL_MINUTES)

    fun shouldRun(lastRunAt: Long?, now: Long, intervalMinutes: Long): Boolean {
        if (lastRunAt == null) return true
        return now - lastRunAt >= clampInterval(intervalMinutes) * 60_000
    }

    /** Exponential backoff, capped, for retryable network failures. */
    fun retryDelaySeconds(attempt: Int): Long {
        val base = 30L
        val exponential = base * (1L shl attempt.coerceIn(0, 8))
        return exponential.coerceAtMost(6 * 60 * 60L)
    }

    fun itemPageSize(requested: Int): Int = requested.coerceIn(10, 120)
}

object QuietHours {

    /** Overnight ranges (22 → 7) wrap around midnight; equal bounds mean disabled. */
    fun isQuiet(hourOfDay: Int, startHour: Int, endHour: Int): Boolean {
        if (startHour == endHour) return false
        val hour = hourOfDay.coerceIn(0, 23)
        return if (startHour < endHour) {
            hour in startHour until endHour
        } else {
            hour >= startHour || hour < endHour
        }
    }
}

/**
 * Decides which new items deserve a notification. Deliberately conservative: only the
 * few highest-importance unseen items per run, never more than a small burst per hour.
 */
class NotificationPolicy(
    private val maxPerRun: Int = 4,
    private val minImportance: Double = 0.62,
    private val maxPerHour: Int = 5,
) {

    fun select(
        items: List<TechItem>,
        alreadyNotified: Set<String>,
        recentHourlyCount: Int = 0,
    ): List<TechItem> {
        if (items.isEmpty()) return emptyList()
        val remainingHourBudget = (maxPerHour - recentHourlyCount).coerceAtLeast(0)
        val budget = minOf(maxPerRun, remainingHourBudget)
        if (budget == 0) return emptyList()
        return items
            .asSequence()
            .filter { it.importance >= minImportance }
            .filter { it.id !in alreadyNotified && it.clusterId !in alreadyNotified }
            .sortedByDescending { it.importance }
            .distinctBy { it.clusterId }
            .take(budget)
            .toList()
    }
}

object RetentionPolicy {

    /** Keeps favourites forever; everything else ages out of the local cache. */
    fun cutoff(now: Long, retentionDays: Int): Long =
        now - retentionDays.coerceIn(1, 365) * 24L * 60 * 60 * 1000

    fun shouldKeep(favorite: Boolean, publishedAt: Long, cutoff: Long): Boolean =
        favorite || publishedAt >= cutoff
}
