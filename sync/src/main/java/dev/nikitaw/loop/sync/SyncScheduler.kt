package dev.nikitaw.loop.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

internal class SyncScheduler(context: Context) {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)
    private val prefix = appContext.packageName
    private val networkConstraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun configure(enabled: Boolean) {
        if (!enabled) {
            cancel()
            return
        }
        val request = PeriodicWorkRequest.Builder(
            PullWorker::class.java,
            PULL_INTERVAL_MINUTES,
            TimeUnit.MINUTES
        )
            .setConstraints(networkConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniquePeriodicWork(
            periodicPullName,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
        enqueuePull()
    }

    fun enqueuePush() {
        val request = OneTimeWorkRequest.Builder(PushWorker::class.java)
            .setConstraints(networkConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        workManager.enqueueUniqueWork(pushName, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun enqueuePull() {
        val request = OneTimeWorkRequest.Builder(PullWorker::class.java)
            .setConstraints(networkConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(pullName, ExistingWorkPolicy.KEEP, request)
    }

    private fun cancel() {
        workManager.cancelUniqueWork(pushName)
        workManager.cancelUniqueWork(pullName)
        workManager.cancelUniqueWork(periodicPullName)
    }

    private val pushName get() = "$prefix.sync.push"
    private val pullName get() = "$prefix.sync.pull"
    private val periodicPullName get() = "$prefix.sync.pull.periodic"

    companion object {
        private const val PULL_INTERVAL_MINUTES = 30L
        private const val BACKOFF_SECONDS = 10L
    }
}
