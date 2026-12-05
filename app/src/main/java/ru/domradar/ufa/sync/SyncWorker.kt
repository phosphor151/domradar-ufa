package ru.domradar.ufa.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ru.domradar.ufa.data.FeedRepository
import ru.domradar.ufa.data.RefreshResult
import java.util.concurrent.TimeUnit

/** Фоновое обновление списка ЖК раз в несколько часов, когда есть интернет. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repo = FeedRepository.get(applicationContext)
        repo.load()
        return when (val r = repo.refresh()) {
            is RefreshResult.Updated -> {
                Notifier.notifyDiff(applicationContext, r.diff)
                Result.success()
            }
            RefreshResult.NoSource -> Result.success()
            is RefreshResult.Failed -> if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val NAME = "domradar-sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
