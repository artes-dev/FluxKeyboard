package com.flux.foldakey.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flux.foldakey.data.SetupRepository
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.PostureMode
import com.flux.foldakey.model.PosturePolicyMode
import com.flux.foldakey.sync.SyncUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    activeSetup: FluxSetup,
    allSetups: List<FluxSetup>,
    syncState: SyncUiState,
    repository: SetupRepository,
    onNavigateTab: (Int) -> Unit,
) {
    val context = LocalContext.current
    var scratchpad by remember { mutableStateOf("") }
    var previewPosture by remember { mutableStateOf(PostureMode.UNFOLDED) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Flux Foldable Keyboard", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Radial thumb-arc ergonomics when unfolded, full predictive power when folded — synced to your Cloudflare Worker.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Activation Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("1. Enable & Select Keyboard", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Enable in Settings")
                    }
                    FilledTonalButton(
                        onClick = {
                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                            imm?.showInputMethodPicker()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Choose Keyboard")
                    }
                }
                OutlinedTextField(
                    value = scratchpad,
                    onValueChange = { scratchpad = it },
                    label = { Text("Live Typing Sandbox (tap to test Flux IME)") },
                    placeholder = { Text("Try typing, autocorrect, or radial thumb gestures...") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
            }
        }

        // Live Preview Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Active Setup: ${activeSetup.name}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${activeSetup.theme.name} · ${activeSetup.unfoldedConfig.style.name.replace('_', ' ')}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = previewPosture == PostureMode.FOLDED,
                            onClick = { previewPosture = PostureMode.FOLDED },
                            label = { Text("Folded") },
                        )
                        FilterChip(
                            selected = previewPosture == PostureMode.UNFOLDED,
                            onClick = { previewPosture = PostureMode.UNFOLDED },
                            label = { Text("Unfolded") },
                        )
                    }
                }
                LiveKeyboardPreview(setup = activeSetup, posture = previewPosture)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onNavigateTab(1) }, modifier = Modifier.weight(1f)) {
                        Text("Layout", maxLines = 1, softWrap = false)
                    }
                    FilledTonalButton(onClick = { onNavigateTab(2) }, modifier = Modifier.weight(1f)) {
                        Text("Themes", maxLines = 1, softWrap = false)
                    }
                    FilledTonalButton(onClick = { onNavigateTab(3) }, modifier = Modifier.weight(1f)) {
                        Text("Gestures", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Posture Policy Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Foldable & Tablet Posture Policy", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PosturePolicyMode.entries.forEach { mode ->
                        FilterChip(
                            selected = activeSetup.posturePolicy.mode == mode,
                            onClick = {
                                repository.updateActiveSetup {
                                    it.copy(posturePolicy = it.posturePolicy.copy(mode = mode))
                                }
                            },
                            label = { Text(mode.name.replace('_', ' ')) },
                        )
                    }
                }
                Text(
                    "Auto-unfold screen width threshold: ${activeSetup.posturePolicy.unfoldThresholdDp}dp",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = activeSetup.posturePolicy.unfoldThresholdDp.toFloat(),
                    onValueChange = { v ->
                        repository.updateActiveSetup {
                            it.copy(posturePolicy = it.posturePolicy.copy(unfoldThresholdDp = v.roundToInt()))
                        }
                    },
                    valueRange = 460f..780f,
                )
            }
        }

        // Personal Setups Quick Manager
        PersonalSetupsCard(
            activeSetup = activeSetup,
            allSetups = allSetups,
            repository = repository,
        )

        // Cloud Sync Quick Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Cloudflare Workers Sync", style = MaterialTheme.typography.titleMedium)
                    Text(
                        syncState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { onNavigateTab(4) }) {
                    Text("Configure")
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PersonalSetupsCard(
    activeSetup: FluxSetup,
    allSetups: List<FluxSetup>,
    repository: SetupRepository,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var showImportExportDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FluxSetup?>(null) }
    var deleteTarget by remember { mutableStateOf<FluxSetup?>(null) }
    var renameText by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }
    var jsonText by remember { mutableStateOf("") }
    var jsonFeedback by remember { mutableStateOf<String?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Personal Setups (${allSetups.size})", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        jsonText = repository.exportBundleJson()
                        jsonFeedback = null
                        showImportExportDialog = true
                    }) {
                        Text("JSON")
                    }
                    Button(onClick = {
                        newName = ""
                        newDesc = ""
                        showCreateDialog = true
                    }) {
                        Text("+ New")
                    }
                }
            }
            Text(
                "Saved profiles (layout, theme, gestures & scripts). Toggle one on to use it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            allSetups.forEach { setup ->
                val isEnabled = setup.id == activeSetup.id
                var menuExpanded by remember(setup.id) { mutableStateOf(false) }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (!isEnabled) repository.setActiveSetup(setup.id)
                        },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isEnabled) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = setup.name,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (isEnabled) "Enabled" else "Disabled",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (setup.description.isNotBlank()) {
                                Text(
                                    setup.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = isEnabled,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        repository.setActiveSetup(setup.id)
                                    }
                                },
                            )
                            Box {
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(
                                        Icons.Rounded.MoreVert,
                                        contentDescription = "Manage ${setup.name}",
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Rename") },
                                        onClick = {
                                            menuExpanded = false
                                            renameTarget = setup
                                            renameText = setup.name
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Save a Copy") },
                                        onClick = {
                                            menuExpanded = false
                                            repository.duplicateSetup(setup.id, "${setup.name} Copy")
                                        },
                                    )
                                    if (allSetups.size > 1) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "Delete",
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                deleteTarget = setup
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Setup") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Setup Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    val trimmed = renameText.trim()
                    if (trimmed.isNotEmpty()) {
                        repository.saveSetup(target.copy(name = trimmed))
                    }
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${target.name}\"?") },
            text = { Text("This removes this saved keyboard setup from your device.") },
            confirmButton = {
                Button(onClick = {
                    repository.deleteSetup(target.id)
                    deleteTarget = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Personal Setup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Setup Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newDesc,
                        onValueChange = { newDesc = it },
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    repository.createNewSetup(newName.ifBlank { "My Flux Setup" }, newDesc)
                    showCreateDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showImportExportDialog) {
        AlertDialog(
            onDismissRequest = { showImportExportDialog = false },
            title = { Text("Import / Export Setups JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = { jsonText = it },
                        label = { Text("Bundle JSON") },
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                    )
                    jsonFeedback?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val res = repository.importBundleJson(jsonText)
                    jsonFeedback = if (res.isSuccess) {
                        "Imported ${res.getOrThrow().setups.size} setups!"
                    } else {
                        "Error: ${res.exceptionOrNull()?.message}"
                    }
                }) { Text("Import JSON") }
            },
            dismissButton = {
                TextButton(onClick = { showImportExportDialog = false }) { Text("Close") }
            },
        )
    }
}
