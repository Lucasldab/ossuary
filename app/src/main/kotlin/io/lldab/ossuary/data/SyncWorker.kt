package io.lldab.ossuary.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.lldab.ossuary.OssuaryApp
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Flushes the outbox once there is a network, after every change and also when the
 * app is closed: a Card scanned offline reaches hearth without opening the app again.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val collection = (applicationContext as OssuaryApp).container.collection
        return when (collection.sync()) {
            HearthStatus.OK -> if (collection.state.first().waiting > 0 || collection.heldDue) Result.retry() else Result.success()
            HearthStatus.UNREACHABLE -> Result.retry()
            // a wrong token or a missing address stays so until Settings changes it; Settings syncs then
            HearthStatus.UNAUTHORIZED, HearthStatus.NO_ADDRESS, HearthStatus.UNKNOWN -> Result.success()
        }
    }

    companion object {
        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("sync", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
