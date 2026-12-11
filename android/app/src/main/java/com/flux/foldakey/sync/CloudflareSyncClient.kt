package com.flux.foldakey.sync

import com.flux.foldakey.model.SyncBundle
import com.flux.foldakey.model.SyncConfig
import com.flux.foldakey.model.SyncDeviceInfo
import com.flux.foldakey.model.SyncRevisionInfo
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Serializable
data class WorkerHealthResponse(
    val status: String = "",
    val service: String = "",
    val version: String = "",
)

@Serializable
data class WorkerStatusResponse(
    val exists: Boolean = false,
    val workspaceId: String = "",
    val revision: Int = 0,
    val checksum: String = "",
    val activeSetupId: String? = null,
    val encrypted: Boolean = false,
    val updatedAt: Long = 0L,
    val deviceCount: Int = 0,
)

@Serializable
data class WorkerPutRequest(
    val baseRevision: Int,
    val force: Boolean = false,
    val encrypted: Boolean,
    val activeSetupId: String? = null,
    val summary: String = "Profile sync",
    val bundle: JsonElement,
)

@Serializable
data class WorkerPutResponse(
    val revision: Int,
    val checksum: String,
    val updatedAt: Long,
    val unchanged: Boolean = false,
    val etag: String = "",
)

@Serializable
data class WorkerSnapshotResponse(
    val revision: Int,
    val checksum: String,
    val encrypted: Boolean,
    val activeSetupId: String? = null,
    val updatedAt: Long,
    val deviceId: String = "",
    val deviceName: String = "",
    val summary: String = "",
    val bundle: JsonElement,
)

@Serializable
data class WorkerConflictResponse(
    val error: String = "",
    val message: String = "",
    val serverRevision: Int = 0,
    val serverChecksum: String = "",
    val serverUpdatedAt: Long = 0L,
    val serverEncrypted: Boolean = false,
    val serverSnapshot: WorkerSnapshotResponse? = null,
)

@Serializable
data class WorkerRevisionsResponse(
    val currentRevision: Int = 0,
    val revisions: List<SyncRevisionInfo> = emptyList(),
)

@Serializable
data class WorkerDevicesResponse(
    val devices: List<SyncDeviceInfo> = emptyList(),
)

sealed class PushResult {
    data class Success(val response: WorkerPutResponse) : PushResult()
    data class Conflict(
        val serverRevision: Int,
        val serverUpdatedAt: Long,
        val remoteBundle: SyncBundle?,
        val message: String,
    ) : PushResult()
    data class Error(val message: String) : PushResult()
}

class CloudflareSyncClient(
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build(),
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun normalizedBaseUrl(url: String): String =
        url.trim().removeSuffix("/")

    private fun authedBuilder(
        config: SyncConfig,
        creds: DerivedSyncCredentials,
        path: String,
    ): Request.Builder {
        val base = normalizedBaseUrl(config.workerUrl)
        require(base.startsWith("http://") || base.startsWith("https://")) {
            "Worker URL must start with https:// or http://"
        }
        return Request.Builder()
            .url("$base$path")
            .addHeader("X-Flux-Workspace-Id", creds.workspaceId)
            .addHeader("Authorization", "Bearer ${creds.authToken}")
            .addHeader("X-Flux-Device-Id", config.deviceId.ifBlank { "android-device" })
            .addHeader("X-Flux-Device-Name", config.deviceName.ifBlank { "Android Foldable" })
            .addHeader("X-Flux-Platform", "android")
    }

    fun checkHealth(workerUrl: String): Result<WorkerHealthResponse> = runCatching {
        val base = normalizedBaseUrl(workerUrl)
        val req = Request.Builder().url("$base/health").get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "Health check failed (${resp.code}): $body" }
            json.decodeFromString<WorkerHealthResponse>(body)
        }
    }

    fun getStatus(config: SyncConfig): Result<WorkerStatusResponse> = runCatching {
        val creds = SyncCrypto.deriveCredentials(config.syncKey)
        val req = authedBuilder(config, creds, "/v1/sync/status").get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "Status error (${resp.code}): $body" }
            json.decodeFromString<WorkerStatusResponse>(body)
        }
    }

    fun downloadLatestBundle(config: SyncConfig): Result<Pair<Int, SyncBundle>> = runCatching {
        val creds = SyncCrypto.deriveCredentials(config.syncKey)
        val req = authedBuilder(config, creds, "/v1/sync/bundle").get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "Download failed (${resp.code}): $body" }
            val snapshot = json.decodeFromString<WorkerSnapshotResponse>(body)
            val bundle = decodeBundleElement(snapshot.bundle, snapshot.encrypted, creds)
            snapshot.revision to bundle
        }
    }

    fun pushBundle(
        config: SyncConfig,
        bundle: SyncBundle,
        baseRevision: Int,
        force: Boolean = false,
        summary: String = "Android setup sync",
    ): PushResult {
        return try {
            val creds = SyncCrypto.deriveCredentials(config.syncKey)
            val bundleElement = encodeBundleElement(bundle, config.e2eEncrypted, creds)
            val payload = WorkerPutRequest(
                baseRevision = baseRevision,
                force = force,
                encrypted = config.e2eEncrypted,
                activeSetupId = bundle.activeSetupId,
                summary = summary,
                bundle = bundleElement,
            )
            val req = authedBuilder(config, creds, "/v1/sync/bundle")
                .put(json.encodeToString(payload).toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                when (resp.code) {
                    200 -> PushResult.Success(json.decodeFromString<WorkerPutResponse>(body))
                    409 -> {
                        val conflict = json.decodeFromString<WorkerConflictResponse>(body)
                        val remoteBundle = conflict.serverSnapshot?.let { snap ->
                            runCatching { decodeBundleElement(snap.bundle, snap.encrypted, creds) }.getOrNull()
                        }
                        PushResult.Conflict(
                            serverRevision = conflict.serverRevision,
                            serverUpdatedAt = conflict.serverUpdatedAt,
                            remoteBundle = remoteBundle,
                            message = conflict.message.ifBlank { "Sync revision conflict detected." },
                        )
                    }
                    else -> PushResult.Error("Sync failed (${resp.code}): $body")
                }
            }
        } catch (e: Exception) {
            PushResult.Error(e.message ?: "Unexpected sync error")
        }
    }

    fun listRevisions(config: SyncConfig): Result<WorkerRevisionsResponse> = runCatching {
        val creds = SyncCrypto.deriveCredentials(config.syncKey)
        val req = authedBuilder(config, creds, "/v1/sync/revisions").get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "Revisions error (${resp.code}): $body" }
            json.decodeFromString<WorkerRevisionsResponse>(body)
        }
    }

    fun restoreRevision(config: SyncConfig, revision: Int): Result<WorkerPutResponse> = runCatching {
        val creds = SyncCrypto.deriveCredentials(config.syncKey)
        val req = authedBuilder(config, creds, "/v1/sync/revisions/$revision/restore")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "Restore failed (${resp.code}): $body" }
            json.decodeFromString<WorkerPutResponse>(body)
        }
    }

    fun listDevices(config: SyncConfig): Result<List<SyncDeviceInfo>> = runCatching {
        val creds = SyncCrypto.deriveCredentials(config.syncKey)
        val req = authedBuilder(config, creds, "/v1/sync/devices").get().build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            check(resp.isSuccessful) { "Devices error (${resp.code}): $body" }
            json.decodeFromString<WorkerDevicesResponse>(body).devices
        }
    }

    private fun encodeBundleElement(
        bundle: SyncBundle,
        encrypt: Boolean,
        creds: DerivedSyncCredentials,
    ): JsonElement {
        return if (encrypt) {
            val plainJson = json.encodeToString(bundle)
            val envelope = SyncCrypto.encrypt(plainJson, creds.encryptionKey)
            json.encodeToJsonElement(envelope)
        } else {
            json.encodeToJsonElement(bundle)
        }
    }

    private fun decodeBundleElement(
        element: JsonElement,
        encrypted: Boolean,
        creds: DerivedSyncCredentials,
    ): SyncBundle {
        return if (encrypted) {
            val envelope = json.decodeFromJsonElement<EncryptedEnvelope>(element)
            val plain = SyncCrypto.decrypt(envelope, creds.encryptionKey)
            json.decodeFromString<SyncBundle>(plain)
        } else {
            json.decodeFromJsonElement<SyncBundle>(element)
        }
    }
}
