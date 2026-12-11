package com.flux.foldakey.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flux.foldakey.data.SetupRepository
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.SyncConfig
import com.flux.foldakey.sync.SyncCrypto
import com.flux.foldakey.sync.SyncManager
import com.flux.foldakey.sync.SyncUiState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TypingAndSyncScreen(
    setup: FluxSetup,
    personalDict: Map<String, Int>,
    syncConfig: SyncConfig,
    syncState: SyncUiState,
    repository: SetupRepository,
    syncManager: SyncManager,
) {
    var section by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Cloudflare Sync & Typing Engine", style = MaterialTheme.typography.headlineSmall)

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = section == 0, onClick = { section = 0 }, label = { Text("Cloudflare Sync") })
            FilterChip(selected = section == 1, onClick = { section = 1 }, label = { Text("Typing & Dictionary") })
        }

        if (section == 0) {
            CloudflareSyncSection(syncConfig, syncState, repository, syncManager)
        } else {
            TypingAndDictionarySection(setup, personalDict, repository)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CloudflareSyncSection(
    syncConfig: SyncConfig,
    syncState: SyncUiState,
    repository: SetupRepository,
    syncManager: SyncManager,
) {
    val scope = rememberCoroutineScope()
    var healthStatus by remember { mutableStateOf<String?>(null) }

    // Conflict Resolution Banner
    syncState.conflict?.let { conflict ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sync Conflict Detected (Server rev #${conflict.serverRevision})", style = MaterialTheme.typography.titleMedium)
                Text(conflict.message, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { scope.launch { syncManager.resolveConflictSmartMerge() } },
                        modifier = Modifier.weight(1f),
                    ) { Text("Smart Merge") }
                    OutlinedButton(
                        onClick = { scope.launch { syncManager.resolveConflictKeepLocal() } },
                        modifier = Modifier.weight(1f),
                    ) { Text("Keep Local") }
                    OutlinedButton(
                        onClick = { scope.launch { syncManager.resolveConflictTakeRemote() } },
                        modifier = Modifier.weight(1f),
                    ) { Text("Take Remote") }
                }
            }
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Cloudflare Worker Endpoint", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = syncConfig.workerUrl,
                onValueChange = { url -> repository.updateSyncConfig { it.copy(workerUrl = url.trim()) } },
                label = { Text("Worker URL") },
                placeholder = { Text("https://flux-keyboard-sync.your-subdomain.workers.dev") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = syncConfig.syncKey,
                onValueChange = { key -> repository.updateSyncConfig { it.copy(syncKey = key) } },
                label = { Text("Personal Sync Key / Passphrase") },
                placeholder = { Text("flux-xxxx-xxxx-xxxx-xxxx") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val generated = SyncCrypto.generateSyncKey()
                        repository.updateSyncConfig { it.copy(syncKey = generated, lastSyncedRevision = 0) }
                    },
                ) { Text("Generate Key") }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            healthStatus = "Testing..."
                            val res = syncManager.testConnection()
                            healthStatus = res.getOrElse { "Error: ${it.message}" }
                        }
                    },
                ) { Text("Test Worker") }
            }

            healthStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            OutlinedTextField(
                value = syncConfig.deviceName,
                onValueChange = { name -> repository.updateSyncConfig { it.copy(deviceName = name) } },
                label = { Text("Device Display Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            LabeledSwitch(
                title = "End-to-End Encrypt Setups (AES-256-GCM)",
                subtitle = "Encrypts personal setups, scripts, and dictionary client-side before sending to Cloudflare KV",
                checked = syncConfig.e2eEncrypted,
                onCheckedChange = { enc -> repository.updateSyncConfig { it.copy(e2eEncrypted = enc) } },
            )

            LabeledSwitch(
                title = "Background Auto-Sync (WorkManager)",
                subtitle = "Automatically syncs setups every 30 minutes when online",
                checked = syncConfig.autoSyncEnabled,
                onCheckedChange = { en ->
                    repository.updateSyncConfig { it.copy(autoSyncEnabled = en) }
                    syncManager.configureBackgroundSync(en)
                },
            )
        }
    }

    // Sync Actions
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sync Status: ${syncState.statusMessage}", style = MaterialTheme.typography.titleMedium)
            if (syncConfig.lastSyncedRevision > 0) {
                Text(
                    "Local revision #${syncConfig.lastSyncedRevision} · Last sync ${formatTimestamp(syncConfig.lastSyncedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            syncState.lastError?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !syncState.isSyncing,
                    onClick = { scope.launch { syncManager.syncNow() } },
                    modifier = Modifier.weight(1f),
                ) { Text(if (syncState.isSyncing) "Syncing..." else "Sync Now") }

                FilledTonalButton(
                    enabled = !syncState.isSyncing,
                    onClick = { scope.launch { syncManager.pullFromServer() } },
                    modifier = Modifier.weight(1f),
                ) { Text("Pull Latest") }

                OutlinedButton(
                    enabled = !syncState.isSyncing,
                    onClick = { scope.launch { syncManager.refreshMetadata() } },
                ) { Text("History") }
            }
        }
    }

    // Connected Devices
    if (syncState.devices.isNotEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Synced Devices (${syncState.devices.size})", style = MaterialTheme.typography.titleMedium)
                syncState.devices.forEach { d ->
                    Text(
                        "• ${d.deviceName} (${d.platform}) — rev #${d.lastRevision} · ${formatTimestamp(d.lastSeenAt)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }

    // Revision History with one-tap Restore
    if (syncState.revisions.isNotEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cloud Revision History", style = MaterialTheme.typography.titleMedium)
                syncState.revisions.forEach { rev ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Rev #${rev.revision} · ${rev.summary.ifBlank { "Sync" }}",
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "${rev.deviceName} · ${formatTimestamp(rev.createdAt)} · ${rev.sizeBytes}B ${if (rev.encrypted) "🔒" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        OutlinedButton(onClick = { scope.launch { syncManager.restoreRevision(rev.revision) } }) {
                            Text("Restore")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypingAndDictionarySection(
    setup: FluxSetup,
    personalDict: Map<String, Int>,
    repository: SetupRepository,
) {
    val t = setup.typingConfig
    var newWord by remember { mutableStateOf("") }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Predictive Typing & Autocorrect", style = MaterialTheme.typography.titleMedium)
            LabeledSwitch(
                title = "Predictive Suggestion Bar",
                subtitle = "Local dictionary completions & next-word bigram predictions",
                checked = t.predictiveEnabled,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(predictiveEnabled = v)) } },
            )
            LabeledSwitch(
                title = "Smart Autocorrect",
                subtitle = "Keyboard-proximity fuzzy correction on space/punctuation (Backspace undoes)",
                checked = t.autocorrectEnabled,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(autocorrectEnabled = v)) } },
            )
            LabeledSlider(
                label = "Autocorrect Aggressiveness: ${(t.autocorrectAggressiveness * 100).roundToInt()}%",
                value = t.autocorrectAggressiveness,
                range = 0f..1f,
                onChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(autocorrectAggressiveness = v)) } },
            )
            LabeledSwitch(
                title = "Auto-Capitalize Sentences",
                subtitle = "Automatically shifts first letter of sentences",
                checked = t.autoCapitalize,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(autoCapitalize = v)) } },
            )
            LabeledSwitch(
                title = "Double-Space Inserts Period",
                subtitle = "Quick sentence termination on double space tap",
                checked = t.doubleSpacePeriod,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(doubleSpacePeriod = v)) } },
            )
            LabeledSwitch(
                title = "Spacebar Cursor Trackpad",
                subtitle = "Slide across spacebar in folded mode to scrub cursor",
                checked = t.spacebarTrackpadEnabled,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(spacebarTrackpadEnabled = v)) } },
            )
            LabeledSwitch(
                title = "Swipe-Backspace Whole Word Delete",
                subtitle = "Drag left from Backspace to delete word-by-word",
                checked = t.swipeBackspaceEnabled,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(swipeBackspaceEnabled = v)) } },
            )
            LabeledSwitch(
                title = "Haptic Keypress Feedback",
                subtitle = "Crisp tactile pulse on key press & gesture trigger",
                checked = t.hapticEnabled,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(hapticEnabled = v)) } },
            )
            if (t.hapticEnabled) {
                LabeledSlider(
                    label = "Haptic Pulse Duration: ${t.hapticDurationMs}ms",
                    value = t.hapticDurationMs.toFloat(),
                    range = 6f..35f,
                    onChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(hapticDurationMs = v.roundToInt())) } },
                )
            }
            LabeledSwitch(
                title = "Key Click Sound",
                subtitle = "Play subtle system key click sound",
                checked = t.soundEnabled,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(typingConfig = t.copy(soundEnabled = v)) } },
            )
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Personal Dictionary (${personalDict.size} words)", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newWord,
                    onValueChange = { newWord = it },
                    label = { Text("Add Custom Word") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = {
                    if (newWord.isNotBlank()) {
                        repository.recordUserWord(newWord.trim(), weightDelta = 250)
                        newWord = ""
                    }
                }) { Text("Add") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                personalDict.keys.sorted().take(40).forEach { w ->
                    InputChip(
                        selected = false,
                        onClick = { repository.removeUserWord(w) },
                        label = { Text("$w ×") },
                    )
                }
            }
        }
    }
}

private fun formatTimestamp(ms: Long): String {
    if (ms <= 0L) return "never"
    return SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(ms))
}
