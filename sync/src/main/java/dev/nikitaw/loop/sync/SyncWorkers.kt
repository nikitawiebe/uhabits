package dev.nikitaw.loop.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class PushWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val manager = SyncRuntime.managerOrNull() ?: return Result.retry()
        if (!manager.preferences.isConfigured()) return Result.success()
        return try {
            val hubUrl = manager.preferences.hubUrl
            val token = manager.preferences.token
            while (true) {
                val events = manager.queue.batch()
                if (events.isEmpty()) break
                manager.registerHabitMetadataForKeys(events.map(SyncEvent::habitKey))
                withContext(Dispatchers.IO) {
                    manager.hubClient.push(hubUrl, token, events)
                }
                manager.queue.acknowledge(events.map(SyncEvent::id))
            }
            manager.queue.lastSyncTimestamp = System.currentTimeMillis()
            Result.success()
        } catch (error: HubClient.HubHttpException) {
            if (error.statusCode in 400..499 && error.statusCode != 429) {
                Result.failure()
            } else {
                Result.retry()
            }
        } catch (error: IOException) {
            Result.retry()
        }
    }
}

class PullWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val manager = SyncRuntime.managerOrNull() ?: return Result.retry()
        if (!manager.preferences.isConfigured()) return Result.success()
        return try {
            manager.registerActiveHabitMetadataOnceDaily()
            manager.pullAllPages()
            Result.success()
        } catch (error: HubClient.HubHttpException) {
            if (error.statusCode in 400..499 && error.statusCode != 429) {
                Result.failure()
            } else {
                Result.retry()
            }
        } catch (error: IOException) {
            Result.retry()
        } catch (error: RuntimeException) {
            Result.retry()
        }
    }
}
