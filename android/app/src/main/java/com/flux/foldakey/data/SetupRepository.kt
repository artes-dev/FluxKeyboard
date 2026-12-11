package com.flux.foldakey.data

import android.content.Context
import android.os.Build
import com.flux.foldakey.BuildConfig
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.SyncBundle
import com.flux.foldakey.model.SyncConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class SetupRepository(private val appContext: Context) {

    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val storageDir: File
        get() = File(appContext.filesDir, "flux_store").apply { mkdirs() }

    private val bundleFile: File get() = File(storageDir, "bundle.json")
    private val syncConfigFile: File get() = File(storageDir, "sync_config.json")

    private val _setups = MutableStateFlow<List<FluxSetup>>(emptyList())
    val setups: StateFlow<List<FluxSetup>> = _setups.asStateFlow()

    private val _activeSetupId = MutableStateFlow("")
    val activeSetupId: StateFlow<String> = _activeSetupId.asStateFlow()

    private val _activeSetup = MutableStateFlow(DefaultPresets.createDefaultSetups().first())
    val activeSetup: StateFlow<FluxSetup> = _activeSetup.asStateFlow()

    private val _personalDictionary = MutableStateFlow<Map<String, Int>>(emptyMap())
    val personalDictionary: StateFlow<Map<String, Int>> = _personalDictionary.asStateFlow()

    private val _syncConfig = MutableStateFlow(defaultSyncConfig())
    val syncConfig: StateFlow<SyncConfig> = _syncConfig.asStateFlow()

    init {
        loadFromDisk()
    }

    private fun defaultSyncConfig(): SyncConfig {
        val modelName = listOfNotNull(Build.MANUFACTURER, Build.MODEL)
            .joinToString(" ")
            .trim()
            .ifBlank { "Android Device" }
        return SyncConfig(
            deviceId = "dev-${UUID.randomUUID().toString().take(12)}",
            deviceName = modelName,
        )
    }

    @Synchronized
    fun loadFromDisk() {
        val loadedBundle = runCatching {
            if (bundleFile.exists()) {
                json.decodeFromString<SyncBundle>(bundleFile.readText())
            } else {
                null
            }
        }.getOrNull()

        val rawSetups = loadedBundle?.setups?.takeIf { it.isNotEmpty() }
            ?: DefaultPresets.createDefaultSetups()
        var migrated = false
        val initialSetups = rawSetups.map { setup ->
            if (setup.schemaVersion < 4) {
                migrated = true
                val u = setup.unfoldedConfig
                val f = setup.foldedConfig
                val t = setup.typingConfig
                val updatedU = if (setup.schemaVersion < 3) {
                    u.copy(
                        verticalAnchorRatio = if (u.verticalAnchorRatio >= 0.68f) 0.56f else u.verticalAnchorRatio,
                        startAngleDeg = if (u.startAngleDeg == -64f) -80f else u.startAngleDeg,
                        sweepAngleDeg = if (u.sweepAngleDeg == 106f || u.sweepAngleDeg == 88f) 90f else u.sweepAngleDeg,
                        innerRadiusDp = if (u.innerRadiusDp >= 70f) 68f else u.innerRadiusDp,
                        ringThicknessDp = if (u.ringThicknessDp >= 44f) 38f else u.ringThicknessDp,
                        ringGapDp = if (u.ringGapDp <= 6f) 9f else u.ringGapDp,
                        angularGapDeg = if (u.angularGapDeg <= 3.0f) 4.2f else u.angularGapDeg,
                        padScale = if (u.padScale == 1.0f) 0.94f else u.padScale,
                        fontSizeSp = if (u.fontSizeSp >= 16f) 14.5f else u.fontSizeSp,
                    )
                } else {
                    u
                }
                val updatedF = if (setup.schemaVersion < 3) {
                    f.copy(
                        keyHeightDp = if (f.keyHeightDp >= 48f) 44f else f.keyHeightDp,
                        horizontalGapDp = if (f.horizontalGapDp <= 5f) 7f else f.horizontalGapDp,
                        verticalGapDp = if (f.verticalGapDp <= 7f) 9f else f.verticalGapDp,
                        sidePaddingDp = if (f.sidePaddingDp <= 5f) 8f else f.sidePaddingDp,
                        fontSizeSp = if (f.fontSizeSp >= 18f) 16f else f.fontSizeSp,
                    )
                } else {
                    f
                }
                val updatedT = t.copy(
                    hapticDurationMs = if (t.hapticDurationMs == 14) 8 else t.hapticDurationMs,
                    soundEnabled = true,
                )
                setup.copy(
                    schemaVersion = 4,
                    foldedConfig = updatedF,
                    unfoldedConfig = updatedU,
                    typingConfig = updatedT,
                )
            } else {
                setup
            }
        }
        val initialActiveId = loadedBundle?.activeSetupId?.takeIf { id ->
            initialSetups.any { it.id == id }
        } ?: initialSetups.first().id

        _setups.value = initialSetups
        _activeSetupId.value = initialActiveId
        _activeSetup.value = initialSetups.first { it.id == initialActiveId }
        _personalDictionary.value = loadedBundle?.personalDictionary ?: emptyMap()

        val loadedSync = runCatching {
            if (syncConfigFile.exists()) {
                json.decodeFromString<SyncConfig>(syncConfigFile.readText())
            } else {
                null
            }
        }.getOrNull()

        _syncConfig.value = if (loadedSync != null && loadedSync.deviceId.isNotBlank()) {
            if (loadedSync.workerUrl.isBlank() && BuildConfig.DEFAULT_WORKER_URL.isNotBlank()) {
                loadedSync.copy(workerUrl = BuildConfig.DEFAULT_WORKER_URL).also { persistSyncConfig(it) }
            } else {
                loadedSync
            }
        } else {
            defaultSyncConfig().also { persistSyncConfig(it) }
        }

        if (!bundleFile.exists() || migrated) {
            persistBundle()
        }
    }

    @Synchronized
    private fun persistBundle() {
        val bundle = exportBundle()
        val tmp = File(storageDir, "bundle.json.tmp")
        tmp.writeText(json.encodeToString(bundle))
        tmp.renameTo(bundleFile)
    }

    @Synchronized
    private fun persistSyncConfig(config: SyncConfig) {
        val tmp = File(storageDir, "sync_config.json.tmp")
        tmp.writeText(json.encodeToString(config))
        tmp.renameTo(syncConfigFile)
    }

    fun exportBundle(): SyncBundle = SyncBundle(
        schemaVersion = 1,
        exportedAt = System.currentTimeMillis(),
        activeSetupId = _activeSetupId.value,
        setups = _setups.value,
        personalDictionary = _personalDictionary.value,
    )

    fun exportBundleJson(): String = json.encodeToString(exportBundle())

    @Synchronized
    fun importBundle(bundle: SyncBundle) {
        if (bundle.setups.isEmpty()) return
        val activeId = bundle.activeSetupId.takeIf { id -> bundle.setups.any { it.id == id } }
            ?: bundle.setups.first().id
        _setups.value = bundle.setups
        _activeSetupId.value = activeId
        _activeSetup.value = bundle.setups.first { it.id == activeId }
        _personalDictionary.value = bundle.personalDictionary
        persistBundle()
    }

    fun importBundleJson(rawJson: String): Result<SyncBundle> = runCatching {
        val parsed = json.decodeFromString<SyncBundle>(rawJson)
        require(parsed.setups.isNotEmpty()) { "Imported bundle contains no setups" }
        importBundle(parsed)
        parsed
    }

    @Synchronized
    fun setActiveSetup(setupId: String) {
        val match = _setups.value.firstOrNull { it.id == setupId } ?: return
        _activeSetupId.value = match.id
        _activeSetup.value = match
        persistBundle()
    }

    @Synchronized
    fun updateActiveSetup(transform: (FluxSetup) -> FluxSetup) {
        val current = _activeSetup.value
        val updated = transform(current).copy(updatedAt = System.currentTimeMillis())
        val nextList = _setups.value.map { if (it.id == updated.id) updated else it }
        _setups.value = nextList
        _activeSetup.value = updated
        persistBundle()
    }

    @Synchronized
    fun saveSetup(setup: FluxSetup) {
        val stamped = setup.copy(updatedAt = System.currentTimeMillis())
        val exists = _setups.value.any { it.id == stamped.id }
        val nextList = if (exists) {
            _setups.value.map { if (it.id == stamped.id) stamped else it }
        } else {
            _setups.value + stamped
        }
        _setups.value = nextList
        if (_activeSetupId.value == stamped.id) {
            _activeSetup.value = stamped
        }
        persistBundle()
    }

    @Synchronized
    fun duplicateSetup(sourceId: String, newName: String): FluxSetup? {
        val source = _setups.value.firstOrNull { it.id == sourceId } ?: return null
        val copy = source.copy(
            id = "setup-${UUID.randomUUID().toString().take(8)}",
            name = newName.ifBlank { "${source.name} Copy" },
            updatedAt = System.currentTimeMillis(),
        )
        _setups.value = _setups.value + copy
        _activeSetupId.value = copy.id
        _activeSetup.value = copy
        persistBundle()
        return copy
    }

    @Synchronized
    fun createNewSetup(name: String, description: String = ""): FluxSetup {
        val base = DefaultPresets.createDefaultSetups().first()
        val created = base.copy(
            id = "setup-${UUID.randomUUID().toString().take(8)}",
            name = name.ifBlank { "Custom Setup" },
            description = description,
            updatedAt = System.currentTimeMillis(),
        )
        _setups.value = _setups.value + created
        _activeSetupId.value = created.id
        _activeSetup.value = created
        persistBundle()
        return created
    }

    @Synchronized
    fun deleteSetup(setupId: String): Boolean {
        if (_setups.value.size <= 1) return false
        val remaining = _setups.value.filterNot { it.id == setupId }
        if (remaining.size == _setups.value.size) return false
        _setups.value = remaining
        if (_activeSetupId.value == setupId) {
            _activeSetupId.value = remaining.first().id
            _activeSetup.value = remaining.first()
        }
        persistBundle()
        return true
    }

    @Synchronized
    fun recordUserWord(word: String, weightDelta: Int = 5) {
        val clean = word.trim()
        if (clean.length < 2 || clean.length > 40) return
        if (!clean.all { it.isLetter() || it == '\'' || it == '-' }) return
        val lower = clean.lowercase()
        val next = _personalDictionary.value.toMutableMap()
        next[lower] = (next[lower] ?: 100) + weightDelta
        _personalDictionary.value = next
        persistBundle()
    }

    @Synchronized
    fun removeUserWord(word: String) {
        val next = _personalDictionary.value.toMutableMap()
        if (next.remove(word.lowercase()) != null) {
            _personalDictionary.value = next
            persistBundle()
        }
    }

    @Synchronized
    fun updateSyncConfig(transform: (SyncConfig) -> SyncConfig) {
        val updated = transform(_syncConfig.value)
        _syncConfig.value = updated
        persistSyncConfig(updated)
    }

    companion object {
        /**
         * Smart three-way-style merge for resolving Cloudflare sync conflicts:
         * - Union of setups by ID, picking the newest `updatedAt` per setup
         * - Union of personal dictionary words, picking max frequency
         */
        fun smartMergeBundles(local: SyncBundle, remote: SyncBundle): SyncBundle {
            val mergedSetups = LinkedHashMap<String, FluxSetup>()
            for (setup in remote.setups) {
                mergedSetups[setup.id] = setup
            }
            for (setup in local.setups) {
                val existing = mergedSetups[setup.id]
                if (existing == null || setup.updatedAt >= existing.updatedAt) {
                    mergedSetups[setup.id] = setup
                }
            }

            val mergedDict = HashMap<String, Int>(remote.personalDictionary)
            for ((word, freq) in local.personalDictionary) {
                mergedDict[word] = maxOf(mergedDict[word] ?: 0, freq)
            }

            val activeId = if (local.exportedAt >= remote.exportedAt) {
                local.activeSetupId
            } else {
                remote.activeSetupId
            }.takeIf { mergedSetups.containsKey(it) } ?: mergedSetups.keys.first()

            return SyncBundle(
                schemaVersion = maxOf(local.schemaVersion, remote.schemaVersion),
                exportedAt = System.currentTimeMillis(),
                activeSetupId = activeId,
                setups = mergedSetups.values.toList(),
                personalDictionary = mergedDict,
            )
        }
    }
}
