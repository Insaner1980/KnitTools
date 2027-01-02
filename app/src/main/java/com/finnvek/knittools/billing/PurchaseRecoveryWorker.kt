package com.finnvek.knittools.billing

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.finnvek.knittools.App
import com.finnvek.knittools.di.AppDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject

class PurchaseRecoveryScheduler
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        fun schedule() {
            // Persist only the retry. Play supplies the current purchase and token on each run.
            val request =
                OneTimeWorkRequestBuilder<PurchaseRecoveryWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setInitialDelay(1, TimeUnit.MINUTES)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork("pro-acknowledgement", ExistingWorkPolicy.KEEP, request)
        }
    }

class PurchaseRecoveryWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        withContext(AppDispatchers.Main) {
            val billing = (applicationContext as App).billingManager.get()
            when {
                billing.recoverAcknowledgement() -> Result.success()
                runAttemptCount >= MAX_RETRIES -> Result.failure()
                else -> Result.retry()
            }
        }

    private companion object {
        const val MAX_RETRIES = 22
    }
}
