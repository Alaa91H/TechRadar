package com.techradar.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.techradar.app.TechRadarApplication
import com.techradar.app.data.settings.AppSettings
import com.techradar.core.policy.SyncPolicy
import java.util.concurrent.TimeUnit

/**
 * One pipeline, three independent jobs: collect → translate → notify. Periodic work only
 * schedules collection; each stage enqueues the next one when it finishes, so a slow or
 * failing stage never blocks the others and nothing runs concurrently by accident.
 */
class SyncScheduler(private val context: Context) {

    private val workManager: WorkManager = WorkManager.getInstance(context)

    fun reschedule(appSettings: AppSettings) {
        val interval = SyncPolicy.clampInterval(appSettings.syncIntervalMinutes.toLong())
        val request = PeriodicWorkRequestBuilder<CollectWorker>(interval, TimeUnit.MINUTES)
            .setConstraints(constraints(appSettings))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC_COLLECT, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun syncNow(appSettings: AppSettings) {
        val request = OneTimeWorkRequestBuilder<CollectWorker>()
            .setConstraints(constraints(appSettings))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(MANUAL_COLLECT, ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueTranslation() {
        val request = OneTimeWorkRequestBuilder<TranslateWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 60, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(TRANSLATE, ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueNotification() {
        val request = OneTimeWorkRequestBuilder<NotifyWorker>().build()
        workManager.enqueueUniqueWork(NOTIFY, ExistingWorkPolicy.KEEP, request)
    }

    private fun constraints(appSettings: AppSettings): Constraints = Constraints.Builder()
        .setRequiredNetworkType(if (appSettings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    companion object {
        const val PERIODIC_COLLECT = "techradar-periodic-collect"
        const val MANUAL_COLLECT = "techradar-collect"
        const val TRANSLATE = "techradar-translate"
        const val NOTIFY = "techradar-notify"
    }
}

class CollectWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as TechRadarApplication).container
        val result = runCatching { container.collector.collect() }.getOrElse {
            return if (runAttemptCount < 4) Result.retry() else Result.failure()
        }
        container.scheduler.enqueueTranslation()
        return if (result.allSourcesFailed && runAttemptCount < 3) Result.retry() else Result.success()
    }
}

class TranslateWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as TechRadarApplication).container
        // Wider catalogue means more untranslated headlines per run; keep the per-run
        // budget small enough to respect provider quotas but large enough to keep up.
        val report = runCatching { container.translationService.translatePending(limit = 20) }
            .getOrElse { return if (runAttemptCount < 3) Result.retry() else Result.failure() }
        container.scheduler.enqueueNotification()
        return when {
            report.failed > 0 && report.translated == 0 && runAttemptCount < 3 -> Result.retry()
            else -> Result.success()
        }
    }
}

class NotifyWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as TechRadarApplication).container
        runCatching { container.notifier.notifyImportant() }
        return Result.success()
    }
}
