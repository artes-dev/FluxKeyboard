package com.flux.foldakey.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.flux.foldakey.data.SetupRepository
import com.flux.foldakey.model.SyncConflictState
import com.flux.foldakey.model.SyncDeviceInfo
import com.flux.foldakey.model.SyncRevisionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class SyncUiState(
    val isSyncing: Boolean = false,
    val statusMessage: String = "Not synced yet",
    val lastError: String? = null,
    val conflict: SyncConflictState? = null,
    val revisions: List<SyncRevisionInfo> = emptyList(),
    val devices: List<SyncDeviceInfo> = emptyList(),
)

class SyncManager(
    private val context: Context,
    private val repository: SetupRepository,
    private val client: CloudflareSyncClient = CloudflareSyncClient(repository.json),
) {
    private val _uiState = MutableStateFlow(SyncUiState())
    val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()

    fun configureBackgroundSync(enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (enabled) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        } else {
            workManager.cancelUniqueWork(WORK_NAME)
        }
    }

    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        val url = repository.syncConfig.value.workerUrl
        if (url.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Enter your Cloudflare Worker URL first."))
        }
        client.checkHealth(url).map { health ->
            "Connected: ${health.service} v${health.version} (${health.status})"
        }
    }

    suspend fun syncNow(summary: String = "Manual sync"): Boolean = withContext(Dispatchers.IO) {
        val cfg = repository.syncConfig.value
        if (cfg.workerUrl.isBlank() || cfg.syncKey.length < 8) {
            _uiState.value = _uiState.value.copy(
                lastError = "Configure Worker URL and an 8+ char Sync Key first.",
            )
            return@withContext false
        }

        _uiState.value = _uiState.value.copy(isSyncing = true, lastError = null, statusMessage = "Checking Cloudflare Worker...")

        val statusResult = client.getStatus(cfg)
        if (statusResult.isFailure) {
            val msg = statusResult.exceptionOrNull()?.message ?: "Unable to reach Worker"
            _uiState.value = _uiState.value.copy(isSyncing = false, lastError = msg, statusMessage = "Sync failed")
            return@withContext false
        }

        val remoteStatus = statusResult.getOrThrow()
        val localBundle = repository.exportBundle()

        // First-time pull if local has never synced and server already has data
        if (remoteStatus.exists && cfg.lastSyncedRevision == 0 && remoteStatus.revision > 0) {
            val pulled = client.downloadLatestBundle(cfg)
            if (pulled.isSuccess) {
                val (rev, remoteBundle) = pulled.getOrThrow()
                val merged = SetupRepository.smartMergeBundles(localBundle, remoteBundle)
                repository.importBundle(merged)
                return@withContext pushResolved(merged, baseRevision = rev, force = false, summary = "Initial merge sync")
            }
        }

        return@withContext pushResolved(
            bundle = localBundle,
            baseRevision = cfg.lastSyncedRevision,
            force = false,
            summary = summary,
        )
    }

    suspend fun pullFromServer(): Boolean = withContext(Dispatchers.IO) {
        val cfg = repository.syncConfig.value
        _uiState.value = _uiState.value.copy(isSyncing = true, lastError = null)
        val result = client.downloadLatestBundle(cfg)
        if (result.isSuccess) {
            val (rev, bundle) = result.getOrThrow()
            repository.importBundle(bundle)
            repository.updateSyncConfig {
                it.copy(lastSyncedRevision = rev, lastSyncedAt = System.currentTimeMillis())
            }
            refreshMetadataInternal()
            _uiState.value = _uiState.value.copy(
                isSyncing = false,
                conflict = null,
                statusMessage = "Pulled revision #$rev from Cloudflare",
            )
            true
        } else {
            _uiState.value = _uiState.value.copy(
                isSyncing = false,
                lastError = result.exceptionOrNull()?.message ?: "Pull failed",
            )
            false
        }
    }

    suspend fun resolveConflictSmartMerge(): Boolean = withContext(Dispatchers.IO) {
        val conflict = _uiState.value.conflict ?: return@withContext false
        val remote = conflict.remoteBundle ?: return@withContext resolveConflictKeepLocal()
        val merged = SetupRepository.smartMergeBundles(conflict.localBundle, remote)
        repository.importBundle(merged)
        pushResolved(merged, baseRevision = conflict.serverRevision, force = false, summary = "Smart merged setups")
    }

    suspend fun resolveConflictKeepLocal(): Boolean = withContext(Dispatchers.IO) {
        val conflict = _uiState.value.conflict ?: return@withContext false
        pushResolved(conflict.localBundle, baseRevision = conflict.serverRevision, force = true, summary = "Force kept local setups")
    }

    suspend fun resolveConflictTakeRemote(): Boolean = withContext(Dispatchers.IO) {
        val conflict = _uiState.value.conflict ?: return@withContext false
        val remote = conflict.remoteBundle
        if (remote != null) {
            repository.importBundle(remote)
            repository.updateSyncConfig {
                it.copy(lastSyncedRevision = conflict.serverRevision, lastSyncedAt = System.currentTimeMillis())
            }
            _uiState.value = _uiState.value.copy(
                conflict = null,
                statusMessage = "Applied remote revision #${conflict.serverRevision}",
            )
            refreshMetadataInternal()
            true
        } else {
            pullFromServer()
        }
    }

    suspend fun restoreRevision(revision: Int): Boolean = withContext(Dispatchers.IO) {
        val cfg = repository.syncConfig.value
        _uiState.value = _uiState.value.copy(isSyncing = true, lastError = null)
        val restored = client.restoreRevision(cfg, revision)
        if (restored.isFailure) {
            _uiState.value = _uiState.value.copy(
                isSyncing = false,
                lastError = restored.exceptionOrNull()?.message ?: "Restore failed",
            )
            return@withContext false
        }
        return@withContext pullFromServer()
    }

    suspend fun refreshMetadata() = withContext(Dispatchers.IO) {
        refreshMetadataInternal()
    }

    private fun refreshMetadataInternal() {
        val cfg = repository.syncConfig.value
        if (cfg.workerUrl.isBlank() || cfg.syncKey.length < 8) return
        val revisions = client.listRevisions(cfg).getOrNull()?.revisions ?: _uiState.value.revisions
        val devices = client.listDevices(cfg).getOrNull() ?: _uiState.value.devices
        _uiState.value = _uiState.value.copy(revisions = revisions, devices = devices)
    }

    private fun pushResolved(
        bundle: com.flux.foldakey.model.SyncBundle,
        baseRevision: Int,
        force: Boolean,
        summary: String,
    ): Boolean {
        val cfg = repository.syncConfig.value
        return when (val result = client.pushBundle(cfg, bundle, baseRevision, force, summary)) {
            is PushResult.Success -> {
                repository.updateSyncConfig {
                    it.copy(
                        lastSyncedRevision = result.response.revision,
                        lastSyncedAt = result.response.updatedAt,
                        lastChecksum = result.response.checksum,
                    )
                }
                refreshMetadataInternal()
                _uiState.value = _uiState.value.copy(
                    isSyncing = false,
                    conflict = null,
                    lastError = null,
                    statusMessage = if (result.response.unchanged) {
                        "Up to date (rev #${result.response.revision})"
                    } else {
                        "Synced revision #${result.response.revision}"
                    },
                )
                true
            }
            is PushResult.Conflict -> {
                _uiState.value = _uiState.value.copy(
                    isSyncing = false,
                    conflict = SyncConflictState(
                        localBundle = bundle,
                        remoteBundle = result.remoteBundle,
                        serverRevision = result.serverRevision,
                        serverUpdatedAt = result.serverUpdatedAt,
                        message = result.message,
                    ),
                    statusMessage = "Conflict at server rev #${result.serverRevision}",
                )
                false
            }
            is PushResult.Error -> {
                _uiState.value = _uiState.value.copy(
                    isSyncing = false,
                    lastError = result.message,
                    statusMessage = "Sync failed",
                )
                false
            }
        }
    }

    companion object {
        private const val WORK_NAME = "flux_foldable_keyboard_periodic_sync"
    }
}
