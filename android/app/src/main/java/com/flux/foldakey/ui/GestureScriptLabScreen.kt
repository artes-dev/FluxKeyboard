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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flux.foldakey.data.SetupRepository
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.GestureBinding
import com.flux.foldakey.model.IntentDefinition
import com.flux.foldakey.model.IntentKind
import com.flux.foldakey.model.MacroDefinition
import com.flux.foldakey.model.MacroStep
import com.flux.foldakey.model.ScriptDefinition
import com.flux.foldakey.model.SpecialKeyAction
import com.flux.foldakey.model.ThumbGestureType
import com.flux.foldakey.model.ThumbHand
import com.flux.foldakey.model.TriggerAction
import com.flux.foldakey.script.FluxScriptEngine
import com.flux.foldakey.script.SandboxScriptHost
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GestureScriptLabScreen(
    setup: FluxSetup,
    repository: SetupRepository,
    scriptEngine: FluxScriptEngine,
) {
    var subTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Gestures", "Macros", "Scripts Lab", "Intents")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Thumb Gestures, Macros & Scripts", style = MaterialTheme.typography.headlineSmall)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { idx, title ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(title, maxLines = 1, softWrap = false) },
                )
            }
        }

        when (subTab) {
            0 -> GesturesSection(setup, repository)
            1 -> MacrosSection(setup, repository)
            2 -> ScriptsSection(setup, repository, scriptEngine)
            3 -> IntentsSection(setup, repository)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GesturesSection(setup: FluxSetup, repository: SetupRepository) {
    val g = setup.gestures
    var showAddDialog by remember { mutableStateOf(false) }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Thumb Gesture Behavior", style = MaterialTheme.typography.titleMedium)
            LabeledSwitch(
                title = "Swipe Across Pad Triggers Gestures",
                subtitle = "Long-swipes across keys upgrade to directional thumb gestures",
                checked = g.enableSwipeAcrossPad,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(gestures = g.copy(enableSwipeAcrossPad = v)) } },
            )
            LabeledSwitch(
                title = "Show Luminous Gesture Trail & HUD",
                subtitle = "Live preview of the macro/script before releasing thumb",
                checked = g.showGestureTrail,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(gestures = g.copy(showGestureTrail = v)) } },
            )
            LabeledSwitch(
                title = "Allow HTTP Webhooks in Scripts",
                subtitle = "Enables httpGet() and httpPost() calls inside Flux scripts",
                checked = g.allowNetworkInScripts,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(gestures = g.copy(allowNetworkInScripts = v)) } },
            )
            LabeledSwitch(
                title = "Allow Android Intents",
                subtitle = "Launch apps, deep links, and broadcasts from thumb gestures",
                checked = g.allowIntentsInScripts,
                onCheckedChange = { v -> repository.updateActiveSetup { it.copy(gestures = g.copy(allowIntentsInScripts = v)) } },
            )
            LabeledSlider(
                label = "Swipe Activation Distance: ${g.swipeThresholdDp.roundToInt()}dp",
                value = g.swipeThresholdDp,
                range = 32f..96f,
                onChange = { v -> repository.updateActiveSetup { it.copy(gestures = g.copy(swipeThresholdDp = v)) } },
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Gesture Bindings (${g.bindings.size})", style = MaterialTheme.typography.titleMedium)
        Button(onClick = { showAddDialog = true }) { Text("+ Bind Gesture") }
    }

    g.bindings.forEach { binding ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "${binding.hand.name} · ${binding.gestureType.name.replace('_', ' ')}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(binding.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        describeTrigger(binding.action, setup),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = binding.enabled,
                        onCheckedChange = { en ->
                            repository.updateActiveSetup { s ->
                                s.copy(
                                    gestures = s.gestures.copy(
                                        bindings = s.gestures.bindings.map {
                                            if (it.id == binding.id) it.copy(enabled = en) else it
                                        },
                                    ),
                                )
                            }
                        },
                    )
                    TextButton(onClick = {
                        repository.updateActiveSetup { s ->
                            s.copy(
                                gestures = s.gestures.copy(
                                    bindings = s.gestures.bindings.filterNot { it.id == binding.id },
                                ),
                            )
                        }
                    }) {
                        Text("Del", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddGestureBindingDialog(
            setup = setup,
            onDismiss = { showAddDialog = false },
            onSave = { newBinding ->
                repository.updateActiveSetup { s ->
                    val filtered = s.gestures.bindings.filterNot {
                        it.hand == newBinding.hand && it.gestureType == newBinding.gestureType
                    }
                    s.copy(gestures = s.gestures.copy(bindings = filtered + newBinding))
                }
                showAddDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddGestureBindingDialog(
    setup: FluxSetup,
    onDismiss: () -> Unit,
    onSave: (GestureBinding) -> Unit,
) {
    var hand by remember { mutableStateOf(ThumbHand.LEFT) }
    var gestureType by remember { mutableStateOf(ThumbGestureType.SWIPE_UP) }
    var targetKind by remember { mutableStateOf("SCRIPT") }
    var selectedTargetId by remember { mutableStateOf(setup.scripts.firstOrNull()?.id.orEmpty()) }
    var specialAction by remember { mutableStateOf(SpecialKeyAction.PASTE) }
    var customText by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bind Thumb Gesture") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Thumb Hand", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThumbHand.entries.forEach { h ->
                        FilterChip(selected = hand == h, onClick = { hand = h }, label = { Text(h.name) })
                    }
                }
                Text("Gesture", style = MaterialTheme.typography.labelMedium)
                val gestureChoices = if (hand == ThumbHand.BOTH) {
                    listOf(
                        ThumbGestureType.CHORD_INWARD,
                        ThumbGestureType.CHORD_OUTWARD,
                        ThumbGestureType.CHORD_UP,
                        ThumbGestureType.CHORD_DOWN,
                    )
                } else {
                    ThumbGestureType.entries.filterNot { it.name.startsWith("CHORD_") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    gestureChoices.forEach { gt ->
                        FilterChip(
                            selected = gestureType == gt,
                            onClick = { gestureType = gt },
                            label = { Text(gt.name.replace("SWIPE_", "").replace('_', ' ')) },
                        )
                    }
                }

                Text("Action Type", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("SCRIPT", "MACRO", "INTENT", "COMMAND", "TEXT").forEach { kind ->
                        FilterChip(
                            selected = targetKind == kind,
                            onClick = {
                                targetKind = kind
                                selectedTargetId = when (kind) {
                                    "SCRIPT" -> setup.scripts.firstOrNull()?.id.orEmpty()
                                    "MACRO" -> setup.macros.firstOrNull()?.id.orEmpty()
                                    "INTENT" -> setup.intents.firstOrNull()?.id.orEmpty()
                                    else -> ""
                                }
                            },
                            label = { Text(kind) },
                        )
                    }
                }

                when (targetKind) {
                    "SCRIPT" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        setup.scripts.forEach { s ->
                            FilterChip(
                                selected = selectedTargetId == s.id,
                                onClick = { selectedTargetId = s.id; if (name.isBlank()) name = s.name },
                                label = { Text(s.name) },
                            )
                        }
                    }
                    "MACRO" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        setup.macros.forEach { m ->
                            FilterChip(
                                selected = selectedTargetId == m.id,
                                onClick = { selectedTargetId = m.id; if (name.isBlank()) name = m.name },
                                label = { Text(m.name) },
                            )
                        }
                    }
                    "INTENT" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        setup.intents.forEach { i ->
                            FilterChip(
                                selected = selectedTargetId == i.id,
                                onClick = { selectedTargetId = i.id; if (name.isBlank()) name = i.name },
                                label = { Text(i.name) },
                            )
                        }
                    }
                    "COMMAND" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            SpecialKeyAction.UNDO, SpecialKeyAction.REDO, SpecialKeyAction.COPY,
                            SpecialKeyAction.CUT, SpecialKeyAction.PASTE, SpecialKeyAction.SELECT_ALL,
                            SpecialKeyAction.TOGGLE_POSTURE, SpecialKeyAction.HIDE_KEYBOARD,
                            SpecialKeyAction.LAYER_CLIPBOARD, SpecialKeyAction.LAYER_EMOJI,
                        ).forEach { act ->
                            FilterChip(
                                selected = specialAction == act,
                                onClick = { specialAction = act; name = act.name.replace('_', ' ') },
                                label = { Text(act.name.replace('_', ' ')) },
                            )
                        }
                    }
                    "TEXT" -> OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it },
                        label = { Text("Text Snippet to Insert") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Label in Gesture HUD") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val action: TriggerAction = when (targetKind) {
                    "SCRIPT" -> TriggerAction.ScriptTrigger(selectedTargetId)
                    "MACRO" -> TriggerAction.MacroTrigger(selectedTargetId)
                    "INTENT" -> TriggerAction.IntentTrigger(selectedTargetId)
                    "TEXT" -> TriggerAction.KeyTrigger(label = name.ifBlank { "Snippet" }, text = customText)
                    else -> TriggerAction.KeyTrigger(label = specialAction.name, specialAction = specialAction)
                }
                onSave(
                    GestureBinding(
                        id = "g-${UUID.randomUUID().toString().take(8)}",
                        hand = hand,
                        gestureType = gestureType,
                        name = name.ifBlank { "${hand.name} ${gestureType.name}" },
                        action = action,
                    ),
                )
            }) { Text("Save Binding") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun MacrosSection(setup: FluxSetup, repository: SetupRepository) {
    var name by remember { mutableStateOf("") }
    var textStep by remember { mutableStateOf("") }
    var cursorDelta by remember { mutableStateOf("0") }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Quick Create Macro", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Macro Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = textStep, onValueChange = { textStep = it }, label = { Text("Insert Text") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = cursorDelta, onValueChange = { cursorDelta = it }, label = { Text("Move Cursor Offset (e.g. -1)") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                if (name.isBlank()) return@Button
                val steps = buildList {
                    if (textStep.isNotEmpty()) add(MacroStep.InsertText(textStep))
                    val delta = cursorDelta.toIntOrNull() ?: 0
                    if (delta != 0) add(MacroStep.MoveCursor(delta))
                }
                val macro = MacroDefinition(
                    id = "macro-${UUID.randomUUID().toString().take(8)}",
                    name = name.trim(),
                    description = "${steps.size} steps",
                    steps = steps,
                )
                repository.updateActiveSetup { it.copy(macros = it.macros + macro) }
                name = ""
                textStep = ""
                cursorDelta = "0"
            }) { Text("Add Macro") }
        }
    }

    setup.macros.forEach { m ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(
                Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(m.name, fontWeight = FontWeight.SemiBold)
                    Text("${m.steps.size} step(s) · ${m.description}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = {
                    repository.updateActiveSetup { s -> s.copy(macros = s.macros.filterNot { it.id == m.id }) }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScriptsSection(
    setup: FluxSetup,
    repository: SetupRepository,
    scriptEngine: FluxScriptEngine,
) {
    var editingId by remember { mutableStateOf(setup.scripts.firstOrNull()?.id) }
    val currentScript = setup.scripts.firstOrNull { it.id == editingId } ?: setup.scripts.firstOrNull()

    var title by remember(currentScript?.id) { mutableStateOf(currentScript?.name.orEmpty()) }
    var code by remember(currentScript?.id) { mutableStateOf(currentScript?.code.orEmpty()) }
    var sandboxOutput by remember { mutableStateOf<String?>(null) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Flux Scripts (${setup.scripts.size})", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = {
            val fresh = ScriptDefinition(
                id = "script-${UUID.randomUUID().toString().take(8)}",
                name = "New Script",
                description = "Custom Flux script",
                code = "let sel = getSelection();\ninsert(\"[\" + upper(sel) + \"]\");",
            )
            repository.updateActiveSetup { it.copy(scripts = it.scripts + fresh) }
            editingId = fresh.id
        }) { Text("+ New Script") }
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        setup.scripts.forEach { sc ->
            FilterChip(
                selected = sc.id == currentScript?.id,
                onClick = { editingId = sc.id; sandboxOutput = null },
                label = { Text(sc.name, maxLines = 1, softWrap = false) },
            )
        }
    }

    if (currentScript != null) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Script Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Flux Script Code") },
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                )
                Text(
                    "API: insert(), replaceSelection(), getSelection(), getClipboard(), setClipboard(), moveCursor(), key(), combo(), upper(), lower(), title(), regexReplace(), now(), uuid(), httpGet(), httpPost(), launchApp(), openUrl(), sendIntent(), toast()",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            repository.updateActiveSetup { s ->
                                s.copy(
                                    scripts = s.scripts.map {
                                        if (it.id == currentScript.id) it.copy(name = title.ifBlank { it.name }, code = code) else it
                                    },
                                )
                            }
                            sandboxOutput = "Saved script '${title}'."
                        },
                    ) { Text("Save") }

                    FilledTonalButton(
                        onClick = {
                            val host = SandboxScriptHost()
                            val res = scriptEngine.execute(code, host)
                            sandboxOutput = if (res.success) {
                                "OK (${res.stepsExecuted} steps, ${res.durationMs}ms)\nBuffer: \"${host.editorBuffer}\"\nEvents: ${host.events.joinToString(", ")}"
                            } else {
                                "ERROR: ${res.error}"
                            }
                        },
                    ) { Text("Run in Sandbox") }

                    TextButton(onClick = {
                        repository.updateActiveSetup { s -> s.copy(scripts = s.scripts.filterNot { it.id == currentScript.id }) }
                        editingId = null
                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }

                sandboxOutput?.let { out ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Text(
                            out,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntentsSection(setup: FluxSetup, repository: SetupRepository) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(IntentKind.VIEW_URI) }
    var pkg by remember { mutableStateOf("") }
    var action by remember { mutableStateOf("android.intent.action.VIEW") }
    var uri by remember { mutableStateOf("https://duckduckgo.com/?q={{selection_or_clipboard}}") }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add Android Intent Trigger", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IntentKind.entries.forEach { k ->
                    FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.name.replace('_', ' ')) })
                }
            }
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Intent Name") }, modifier = Modifier.fillMaxWidth())
            if (kind != IntentKind.VIEW_URI) {
                OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("Package Name (e.g. md.obsidian)") }, modifier = Modifier.fillMaxWidth())
            }
            if (kind == IntentKind.CUSTOM_INTENT || kind == IntentKind.BROADCAST) {
                OutlinedTextField(value = action, onValueChange = { action = it }, label = { Text("Intent Action") }, modifier = Modifier.fillMaxWidth())
            }
            if (kind != IntentKind.LAUNCH_APP) {
                OutlinedTextField(value = uri, onValueChange = { uri = it }, label = { Text("URI Template ({{selection}}, {{clipboard}})") }, modifier = Modifier.fillMaxWidth())
            }
            Button(onClick = {
                if (name.isBlank()) return@Button
                val def = IntentDefinition(
                    id = "intent-${UUID.randomUUID().toString().take(8)}",
                    name = name.trim(),
                    kind = kind,
                    packageName = pkg.trim(),
                    action = action.trim(),
                    uriTemplate = uri.trim(),
                )
                repository.updateActiveSetup { it.copy(intents = it.intents + def) }
                name = ""
            }) { Text("Save Intent") }
        }
    }

    setup.intents.forEach { intentDef ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(
                Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(intentDef.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${intentDef.kind.name} · ${intentDef.packageName.ifBlank { intentDef.uriTemplate }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = {
                    repository.updateActiveSetup { s -> s.copy(intents = s.intents.filterNot { it.id == intentDef.id }) }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

private fun describeTrigger(action: TriggerAction, setup: FluxSetup): String = when (action) {
    is TriggerAction.KeyTrigger -> when {
        action.specialAction != SpecialKeyAction.NONE -> "Command: ${action.specialAction.name}"
        action.text.isNotEmpty() -> "Insert: \"${action.text}\""
        else -> "Keycode #${action.keyCode}"
    }
    is TriggerAction.MacroTrigger -> "Macro: " + (setup.macros.firstOrNull { it.id == action.macroId }?.name ?: action.macroId)
    is TriggerAction.ScriptTrigger -> "Script: " + (setup.scripts.firstOrNull { it.id == action.scriptId }?.name ?: action.scriptId)
    is TriggerAction.IntentTrigger -> "Intent: " + (setup.intents.firstOrNull { it.id == action.intentId }?.name ?: action.intentId)
}
