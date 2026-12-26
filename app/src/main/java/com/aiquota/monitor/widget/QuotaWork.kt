package com.aiquota.monitor.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.*
import com.aiquota.monitor.data.QuotaRepository
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class QuotaWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    override suspend fun doWork(): Result {
        val result = try {
            QuotaRepository.get(applicationContext).refresh()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
        try { QuotaWidget().updateAll(applicationContext) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { return if (runAttemptCount < 3) Result.retry() else Result.failure() }
        return result
    }
}
object QuotaWork {
    fun schedule(context: Context) {
        // No network constraint: offline/mock ticks must still render cached data.
        val work = PeriodicWorkRequestBuilder<QuotaWorker>(30,TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("quota-periodic",ExistingPeriodicWorkPolicy.KEEP,work)
    }
    fun refresh(context: Context) {
        val work = OneTimeWorkRequestBuilder<QuotaWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork("quota-manual",ExistingWorkPolicy.KEEP,work)
    }
}
