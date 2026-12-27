package io.github.aliasgprime.palettelive.live

import android.content.Context
import androidx.work.*
import io.github.aliasgprime.palettelive.container
import java.util.concurrent.TimeUnit

/** Entretien toutes les six heures : calendrier, alarmes, widget et recherche d'une mise à jour. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = applicationContext.container
        val schedule = container.repository.schedule().refresh()
        container.repository.standings().refresh()
        container.alerts.replan()
        container.widget.refresh()
        container.checkForUpdate()
        container.repository.prune()
        return if (schedule.error != null && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "entretien",
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }
    }
}
