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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.flux.foldakey.data.SetupRepository
import com.flux.foldakey.model.DockMode
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.KeyOverride
import com.flux.foldakey.model.PostureMode
import com.flux.foldakey.model.UnfoldedStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayoutStudioScreen(
    setup: FluxSetup,
    repository: SetupRepository,
) {
    var mode by remember { mutableStateOf(PostureMode.UNFOLDED) }
    var selectedKeyId by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Visual Layout Studio", style = MaterialTheme.typography.headlineSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == PostureMode.UNFOLDED,
                onClick = { mode = PostureMode.UNFOLDED; selectedKeyId = null },
                label = { Text("Unfolded Radial") },
            )
            FilterChip(
                selected = mode == PostureMode.FOLDED,
                onClick = { mode = PostureMode.FOLDED; selectedKeyId = null },
                label = { Text("Folded") },
            )
        }

        Text(
            "Tap any key in the live preview to customize its individual label, X/Y offset, size scale, or color.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        LiveKeyboardPreview(
            setup = setup,
            posture = mode,
            selectedKeyId = selectedKeyId,
            onSelectKey = { keyId -> selectedKeyId = keyId },
        )

        // Per-key override inspector when a key is selected
        selectedKeyId?.let { keyId ->
            PerKeyOverrideCard(
                keyId = keyId,
                mode = mode,
                setup = setup,
                repository = repository,
                onDismiss = { selectedKeyId = null },
            )
        }

        if (mode == PostureMode.UNFOLDED) {
            val u = setup.unfoldedConfig
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Unfolded Thumb-Pad Geometry", style = MaterialTheme.typography.titleMedium)

                    Text("Pad Style", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UnfoldedStyle.entries.forEach { st ->
                            FilterChip(
                                selected = u.style == st,
                                onClick = {
                                    repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(style = st)) }
                                },
                                label = { Text(st.name.replace('_', ' ')) },
                            )
                        }
                    }

                    Text("Docking Mode", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DockMode.entries.forEach { dm ->
                            FilterChip(
                                selected = u.dockMode == dm,
                                onClick = {
                                    repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(dockMode = dm)) }
                                },
                                label = { Text(dm.name.replace('_', ' ')) },
                            )
                        }
                    }

                    LabeledSwitch(
                        title = "Transparent Center Touch Pass-Through",
                        subtitle = "App content between left & right pads stays fully scrollable & tappable",
                        checked = u.touchPassThrough,
                        onCheckedChange = { v ->
                            repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(touchPassThrough = v)) }
                        },
                    )
                    LabeledSwitch(
                        title = "Show Dedicated Left & Right Gesture Hubs",
                        subtitle = "Dedicated thumb hub on each pad for quick directional macros & scripts",
                        checked = u.showGestureHub,
                        onCheckedChange = { v ->
                            repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(showGestureHub = v)) }
                        },
                    )

                    LabeledSlider(
                        label = "Vertical Thumb Height: ${(u.verticalAnchorRatio * 100).roundToInt()}%",
                        value = u.verticalAnchorRatio,
                        range = 0.25f..0.85f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(verticalAnchorRatio = v)) } },
                    )
                    LabeledSlider(
                        label = "Pad Scale: ${(u.padScale * 100).roundToInt()}%",
                        value = u.padScale,
                        range = 0.75f..1.30f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(padScale = v)) } },
                    )
                    LabeledSlider(
                        label = "Inner Arc Radius: ${u.innerRadiusDp.roundToInt()}dp",
                        value = u.innerRadiusDp,
                        range = 52f..130f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(innerRadiusDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Ring Key Thickness: ${u.ringThicknessDp.roundToInt()}dp",
                        value = u.ringThicknessDp,
                        range = 34f..66f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(ringThicknessDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Space Between Rings: ${u.ringGapDp.roundToInt()}dp",
                        value = u.ringGapDp,
                        range = 1f..16f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(ringGapDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Angular Key Spacing: ${"%.1f".format(u.angularGapDeg)}°",
                        value = u.angularGapDeg,
                        range = 0.8f..7.0f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(angularGapDeg = v)) } },
                    )
                    LabeledSlider(
                        label = "Thumb Fan Sweep Angle: ${u.sweepAngleDeg.roundToInt()}°",
                        value = u.sweepAngleDeg,
                        range = 66f..118f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(sweepAngleDeg = v)) } },
                    )
                    LabeledSlider(
                        label = "Fan Start Angle: ${u.startAngleDeg.roundToInt()}°",
                        value = u.startAngleDeg,
                        range = -86f..-20f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(startAngleDeg = v)) } },
                    )
                    LabeledSlider(
                        label = "Edge Pivot Inset: ${u.pivotInsetDp.roundToInt()}dp",
                        value = u.pivotInsetDp,
                        range = -6f..36f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(pivotInsetDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Key Corner Radius: ${u.keyCornerRadiusDp.roundToInt()}dp",
                        value = u.keyCornerRadiusDp,
                        range = 2f..24f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(keyCornerRadiusDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Pad Opacity: ${(u.padOpacity * 100).roundToInt()}%",
                        value = u.padOpacity,
                        range = 0.35f..1.0f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(padOpacity = v)) } },
                    )
                    LabeledSlider(
                        label = "Key Label Font Size: ${u.fontSizeSp.roundToInt()}sp",
                        value = u.fontSizeSp,
                        range = 11f..24f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(fontSizeSp = v)) } },
                    )
                    if (u.style == UnfoldedStyle.SPLIT_GRID) {
                        LabeledSlider(
                            label = "Split Center Gap: ${u.splitCenterGapDp.roundToInt()}dp",
                            value = u.splitCenterGapDp,
                            range = 60f..320f,
                            onChange = { v -> repository.updateActiveSetup { it.copy(unfoldedConfig = u.copy(splitCenterGapDp = v)) } },
                        )
                    }
                }
            }
        } else {
            val f = setup.foldedConfig
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Folded Keyboard Geometry", style = MaterialTheme.typography.titleMedium)

                    LabeledSwitch(
                        title = "Show Dedicated Number Row",
                        subtitle = "Top row 1-0 always visible on alpha layer",
                        checked = f.showNumberRow,
                        onCheckedChange = { v -> repository.updateActiveSetup { it.copy(foldedConfig = f.copy(showNumberRow = v)) } },
                    )
                    LabeledSwitch(
                        title = "Show Long-Press Sub-Labels",
                        subtitle = "Display secondary symbols on every key corner",
                        checked = f.showSubLabels,
                        onCheckedChange = { v -> repository.updateActiveSetup { it.copy(foldedConfig = f.copy(showSubLabels = v)) } },
                    )
                    LabeledSlider(
                        label = "Key Height: ${f.keyHeightDp.roundToInt()}dp",
                        value = f.keyHeightDp,
                        range = 36f..72f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(foldedConfig = f.copy(keyHeightDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Horizontal Gap Between Keys: ${f.horizontalGapDp.roundToInt()}dp",
                        value = f.horizontalGapDp,
                        range = 0f..12f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(foldedConfig = f.copy(horizontalGapDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Vertical Gap Between Rows: ${f.verticalGapDp.roundToInt()}dp",
                        value = f.verticalGapDp,
                        range = 0f..14f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(foldedConfig = f.copy(verticalGapDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Left/Right Edge Padding: ${f.sidePaddingDp.roundToInt()}dp",
                        value = f.sidePaddingDp,
                        range = 0f..24f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(foldedConfig = f.copy(sidePaddingDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Bottom Padding: ${f.bottomPaddingDp.roundToInt()}dp",
                        value = f.bottomPaddingDp,
                        range = 0f..36f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(foldedConfig = f.copy(bottomPaddingDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Key Corner Radius: ${f.cornerRadiusDp.roundToInt()}dp",
                        value = f.cornerRadiusDp,
                        range = 0f..24f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(foldedConfig = f.copy(cornerRadiusDp = v)) } },
                    )
                    LabeledSlider(
                        label = "Font Size: ${f.fontSizeSp.roundToInt()}sp",
                        value = f.fontSizeSp,
                        range = 12f..26f,
                        onChange = { v -> repository.updateActiveSetup { it.copy(foldedConfig = f.copy(fontSizeSp = v)) } },
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PerKeyOverrideCard(
    keyId: String,
    mode: PostureMode,
    setup: FluxSetup,
    repository: SetupRepository,
    onDismiss: () -> Unit,
) {
    val existing = if (mode == PostureMode.UNFOLDED) {
        setup.unfoldedConfig.keyOverrides[keyId]
    } else {
        setup.foldedConfig.keyOverrides[keyId]
    } ?: KeyOverride(keyId = keyId)

    fun saveOverride(updated: KeyOverride?) {
        repository.updateActiveSetup { s ->
            if (mode == PostureMode.UNFOLDED) {
                val map = s.unfoldedConfig.keyOverrides.toMutableMap()
                if (updated == null) map.remove(keyId) else map[keyId] = updated
                s.copy(unfoldedConfig = s.unfoldedConfig.copy(keyOverrides = map))
            } else {
                val map = s.foldedConfig.keyOverrides.toMutableMap()
                if (updated == null) map.remove(keyId) else map[keyId] = updated
                s.copy(foldedConfig = s.foldedConfig.copy(keyOverrides = map))
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Customize Key: [$keyId]", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { saveOverride(null) }) { Text("Reset Key") }
                    OutlinedButton(onClick = onDismiss) { Text("Done") }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = existing.customLabel.orEmpty(),
                    onValueChange = { v -> saveOverride(existing.copy(customLabel = v.ifBlank { null })) },
                    label = { Text("Custom Label") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = existing.customFillHex.orEmpty(),
                    onValueChange = { v -> saveOverride(existing.copy(customFillHex = v.ifBlank { null })) },
                    label = { Text("Fill Hex (#38BDF8)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            LabeledSlider(
                label = "X Placement Nudge: ${existing.offsetXDp.roundToInt()}dp",
                value = existing.offsetXDp,
                range = -24f..24f,
                onChange = { saveOverride(existing.copy(offsetXDp = it)) },
            )
            LabeledSlider(
                label = "Y Placement Nudge: ${existing.offsetYDp.roundToInt()}dp",
                value = existing.offsetYDp,
                range = -24f..24f,
                onChange = { saveOverride(existing.copy(offsetYDp = it)) },
            )
            LabeledSlider(
                label = "Width Scale: ${"%.2f".format(existing.widthScale)}x",
                value = existing.widthScale,
                range = 0.65f..1.75f,
                onChange = { saveOverride(existing.copy(widthScale = it)) },
            )
            LabeledSlider(
                label = "Height Scale: ${"%.2f".format(existing.heightScale)}x",
                value = existing.heightScale,
                range = 0.65f..1.50f,
                onChange = { saveOverride(existing.copy(heightScale = it)) },
            )
        }
    }
}

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}

@Composable
fun LabeledSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
