package com.flux.foldakey.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.flux.foldakey.data.DefaultPresets
import com.flux.foldakey.data.SetupRepository
import com.flux.foldakey.ime.ColorUtils
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.FluxTheme
import com.flux.foldakey.model.PostureMode
import kotlin.math.roundToInt

private val QUICK_SWATCHES = listOf(
    "#000000", "#0B0F1A", "#111827", "#1E293B", "#334155",
    "#38BDF8", "#22D3EE", "#818CF8", "#A78BFA", "#F43F5E",
    "#10B981", "#F59E0B", "#FB923C", "#F8FAFC", "#E2E8F0",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeStudioScreen(
    setup: FluxSetup,
    repository: SetupRepository,
) {
    var previewPosture by remember { mutableStateOf(PostureMode.UNFOLDED) }
    var editingToken by remember { mutableStateOf("keyFillHex") }
    val theme = setup.theme

    fun updateTheme(transform: (FluxTheme) -> FluxTheme) {
        repository.updateActiveSetup { s ->
            s.copy(theme = transform(s.theme).copy(presetId = "custom"))
        }
    }

    val colorTokens = listOf(
        Triple("keyFillHex", "Key Fill", theme.keyFillHex),
        Triple("modifierKeyFillHex", "Modifier Key", theme.modifierKeyFillHex),
        Triple("keyPressedHex", "Pressed Key", theme.keyPressedHex),
        Triple("accentColorHex", "Accent / Hub", theme.accentColorHex),
        Triple("textColorHex", "Key Text", theme.textColorHex),
        Triple("subLabelColorHex", "Sub-Label", theme.subLabelColorHex),
        Triple("borderColorHex", "Key Border", theme.borderColorHex),
        Triple("surfaceColorHex", "Folded Surface", theme.surfaceColorHex),
        Triple("padBackdropHex", "Radial Backdrop", theme.padBackdropHex),
        Triple("gestureTrailHex", "Gesture Trail", theme.gestureTrailHex),
        Triple("suggestionBarHex", "Suggestion Bar", theme.suggestionBarHex),
    )

    fun setTokenHex(tokenKey: String, hex: String) {
        updateTheme { t ->
            when (tokenKey) {
                "keyFillHex" -> t.copy(keyFillHex = hex)
                "modifierKeyFillHex" -> t.copy(modifierKeyFillHex = hex)
                "keyPressedHex" -> t.copy(keyPressedHex = hex)
                "accentColorHex" -> t.copy(accentColorHex = hex)
                "textColorHex" -> t.copy(textColorHex = hex)
                "subLabelColorHex" -> t.copy(subLabelColorHex = hex)
                "borderColorHex" -> t.copy(borderColorHex = hex)
                "surfaceColorHex" -> t.copy(surfaceColorHex = hex)
                "padBackdropHex" -> t.copy(padBackdropHex = hex)
                "gestureTrailHex" -> t.copy(gestureTrailHex = hex)
                "suggestionBarHex" -> t.copy(suggestionBarHex = hex)
                else -> t
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Theme & Color Studio", style = MaterialTheme.typography.headlineSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = previewPosture == PostureMode.UNFOLDED,
                onClick = { previewPosture = PostureMode.UNFOLDED },
                label = { Text("Unfolded") },
            )
            FilterChip(
                selected = previewPosture == PostureMode.FOLDED,
                onClick = { previewPosture = PostureMode.FOLDED },
                label = { Text("Folded") },
            )
        }

        LiveKeyboardPreview(setup = setup, posture = previewPosture)

        // Curated Presets
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Built-In Theme Presets", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DefaultPresets.themes.forEach { preset ->
                        val selected = theme.presetId == preset.presetId
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                )
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color(0xFF334155),
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .clickable {
                                    repository.updateActiveSetup { it.copy(theme = preset) }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(ColorUtils.parseHexColor(preset.keyFillHex, 0xFF1E293B.toInt()))),
                            )
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(ColorUtils.parseHexColor(preset.accentColorHex, 0xFF38BDF8.toInt()))),
                            )
                            Text(preset.name, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Token Palette Editor
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Custom Color Tokens", style = MaterialTheme.typography.titleMedium)

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    colorTokens.forEach { (key, label, hex) ->
                        val active = editingToken == key
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { editingToken = key }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color(ColorUtils.parseHexColor(hex, 0xFF38BDF8.toInt())))
                                    .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape),
                            )
                            Text(label, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                val currentToken = colorTokens.first { it.first == editingToken }
                OutlinedTextField(
                    value = currentToken.third,
                    onValueChange = { setTokenHex(currentToken.first, it) },
                    label = { Text("${currentToken.second} Hex (#RRGGBB)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Quick Swatches", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QUICK_SWATCHES.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(ColorUtils.parseHexColor(hex, 0xFF000000.toInt())))
                                .border(
                                    width = if (currentToken.third.equals(hex, ignoreCase = true)) 2.5.dp else 1.dp,
                                    color = if (currentToken.third.equals(hex, ignoreCase = true)) Color.White else Color(0xFF475569),
                                    shape = CircleShape,
                                )
                                .clickable { setTokenHex(currentToken.first, hex) },
                        )
                    }
                }
            }
        }

        // Border & Opacity Sliders
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Key Finish & Depth", style = MaterialTheme.typography.titleMedium)
                LabeledSlider(
                    label = "Key Border Width: ${"%.1f".format(theme.borderWidthDp)}dp",
                    value = theme.borderWidthDp,
                    range = 0f..3f,
                    onChange = { v -> updateTheme { it.copy(borderWidthDp = v) } },
                )
                LabeledSlider(
                    label = "Key Opacity: ${(theme.keyOpacity * 100).roundToInt()}%",
                    value = theme.keyOpacity,
                    range = 0.45f..1.0f,
                    onChange = { v -> updateTheme { it.copy(keyOpacity = v) } },
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
