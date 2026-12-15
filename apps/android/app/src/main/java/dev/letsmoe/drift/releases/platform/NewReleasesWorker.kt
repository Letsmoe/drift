package dev.letsmoe.drift.releases.platform

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.letsmoe.drift.DriftApplication
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

private const val TAG = "DriftReleases"
private const val WORK_NAME = "new-releases"
private const val REPEAT_HOURS = 12L

/**
 * The periodic background check behind the new releases notification: reads the artists' pages
 * (the core serves cached pages younger than 11 hours), then announces the releases no
 * notification announced yet. It does nothing once the setting is off or the notification
 * permission is gone, and it leaves releases unannounced while it cannot show them.
 */
class NewReleasesWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as DriftApplication).container
        if (!container.settings.newReleaseNotifications.value) {
            return Result.success()
        }
        val notifier = NewReleaseNotifier(applicationContext, container.notificationPermission)
        try {
            refreshQuietly(container.core::refreshNewReleases)
            if (notifier.canNotify()) {
                notifier.announce(container.core.takeReleaseAnnouncements())
            }
            container.releasesState.reload()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.w(TAG, "the background check failed", error)
            return Result.retry()
        }
        return Result.success()
    }

    // Being offline only means nothing new was found; what was found earlier is still announced.
    private suspend fun refreshQuietly(refresh: suspend () -> Any) {
        try {
            refresh()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.i(TAG, "refresh failed: ${error.message}")
        }
    }
}

/** Starts and stops the periodic [NewReleasesWorker]. */
class NewReleasesSchedule(context: Context) {
    private val workManager = WorkManager.getInstance(context)

    /** Keeps a running schedule as it is, so turning the setting on twice does not push the next check back. */
    fun start() {
        val request = PeriodicWorkRequestBuilder<NewReleasesWorker>(REPEAT_HOURS, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun stop() {
        workManager.cancelUniqueWork(WORK_NAME)
    }
}
