package com.flux.foldakey.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.flux.foldakey.FluxApplication

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FluxApplication ?: return Result.failure()
        val cfg = app.repository.syncConfig.value
        if (!cfg.autoSyncEnabled || cfg.workerUrl.isBlank() || cfg.syncKey.length < 8) {
            return Result.success()
        }
        val ok = app.syncManager.syncNow(summary = "Background auto-sync")
        return if (ok) Result.success() else Result.retry()
    }
}
