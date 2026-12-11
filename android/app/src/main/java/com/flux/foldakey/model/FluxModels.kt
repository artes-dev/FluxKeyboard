package com.flux.foldakey.model

import com.flux.foldakey.BuildConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class PostureMode {
    FOLDED,
    UNFOLDED,
}

@Serializable
enum class PosturePolicyMode {
    AUTO,
    FORCE_FOLDED,
    FORCE_UNFOLDED,
}

@Serializable
data class PosturePolicy(
    val mode: PosturePolicyMode = PosturePolicyMode.AUTO,
    val unfoldThresholdDp: Int = 560,
)

@Serializable
enum class UnfoldedStyle {
    RADIAL_ARC,
    RADIAL_PILLS,
    SPLIT_GRID,
}

@Serializable
enum class DockMode {
    FLOATING_EDGES,
    BOTTOM_DOCKED,
}

@Serializable
enum class SpecialKeyAction {
    NONE,
    SHIFT,
    BACKSPACE,
    ENTER,
    SPACE,
    LAYER_ALPHA,
    LAYER_SYMBOLS_1,
    LAYER_SYMBOLS_2,
    LAYER_EMOJI,
    LAYER_CLIPBOARD,
    TOGGLE_POSTURE,
    HIDE_KEYBOARD,
    SWITCH_IME,
    CURSOR_LEFT,
    CURSOR_RIGHT,
    SELECT_ALL,
    COPY,
    CUT,
    PASTE,
    UNDO,
    REDO,
    OPEN_STUDIO,
}

@Serializable
sealed class TriggerAction {
    @Serializable
    @SerialName("key")
    data class KeyTrigger(
        val label: String = "",
        val text: String = "",
        val keyCode: Int = 0,
        val ctrl: Boolean = false,
        val alt: Boolean = false,
        val shift: Boolean = false,
        val meta: Boolean = false,
        val specialAction: SpecialKeyAction = SpecialKeyAction.NONE,
    ) : TriggerAction()

    @Serializable
    @SerialName("macro")
    data class MacroTrigger(
        val macroId: String,
    ) : TriggerAction()

    @Serializable
    @SerialName("script")
    data class ScriptTrigger(
        val scriptId: String,
    ) : TriggerAction()

    @Serializable
    @SerialName("intent")
    data class IntentTrigger(
        val intentId: String,
    ) : TriggerAction()
}

@Serializable
data class KeyOverride(
    val keyId: String,
    val customLabel: String? = null,
    val customSubLabel: String? = null,
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 0f,
    val widthScale: Float = 1f,
    val heightScale: Float = 1f,
    val customFillHex: String? = null,
    val customTextHex: String? = null,
    val customTapAction: TriggerAction? = null,
    val customLongPressAction: TriggerAction? = null,
)

@Serializable
data class FoldedLayoutConfig(
    val keyHeightDp: Float = 44f,
    val horizontalGapDp: Float = 7f,
    val verticalGapDp: Float = 9f,
    val sidePaddingDp: Float = 8f,
    val bottomPaddingDp: Float = 8f,
    val cornerRadiusDp: Float = 10f,
    val showNumberRow: Boolean = true,
    val showSubLabels: Boolean = true,
    val fontSizeSp: Float = 16f,
    val keyOverrides: Map<String, KeyOverride> = emptyMap(),
)

@Serializable
data class UnfoldedLayoutConfig(
    val style: UnfoldedStyle = UnfoldedStyle.RADIAL_ARC,
    val touchPassThrough: Boolean = true,
    val dockMode: DockMode = DockMode.FLOATING_EDGES,
    val verticalAnchorRatio: Float = 0.56f,
    val innerRadiusDp: Float = 68f,
    val ringThicknessDp: Float = 38f,
    val ringGapDp: Float = 9f,
    val angularGapDeg: Float = 4.2f,
    val sweepAngleDeg: Float = 90f,
    val startAngleDeg: Float = -80f,
    val pivotInsetDp: Float = 14f,
    val keyCornerRadiusDp: Float = 11f,
    val padScale: Float = 0.94f,
    val splitCenterGapDp: Float = 132f,
    val showGestureHub: Boolean = true,
    val padOpacity: Float = 0.94f,
    val fontSizeSp: Float = 14.5f,
    val keyOverrides: Map<String, KeyOverride> = emptyMap(),
)

@Serializable
data class FluxTheme(
    val presetId: String = "flux-obsidian",
    val name: String = "Flux Obsidian",
    val surfaceColorHex: String = "#0B0F1A",
    val padBackdropHex: String = "#111827",
    val keyFillHex: String = "#1E293B",
    val keyPressedHex: String = "#38BDF8",
    val modifierKeyFillHex: String = "#172033",
    val accentColorHex: String = "#38BDF8",
    val textColorHex: String = "#F8FAFC",
    val subLabelColorHex: String = "#94A3B8",
    val borderColorHex: String = "#334155",
    val gestureTrailHex: String = "#22D3EE",
    val suggestionBarHex: String = "#0F172A",
    val borderWidthDp: Float = 1.0f,
    val keyElevationDp: Float = 2.0f,
    val keyOpacity: Float = 0.96f,
)

@Serializable
data class TypingConfig(
    val predictiveEnabled: Boolean = true,
    val autocorrectEnabled: Boolean = true,
    val autocorrectAggressiveness: Float = 0.65f,
    val autoCapitalize: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val hapticEnabled: Boolean = true,
    val hapticDurationMs: Int = 8,
    val soundEnabled: Boolean = true,
    val clipboardHistoryEnabled: Boolean = true,
    val spacebarTrackpadEnabled: Boolean = true,
    val swipeBackspaceEnabled: Boolean = true,
)

@Serializable
enum class ThumbHand {
    LEFT,
    RIGHT,
    BOTH,
}

@Serializable
enum class ThumbGestureType {
    SWIPE_UP,
    SWIPE_DOWN,
    SWIPE_LEFT,
    SWIPE_RIGHT,
    SWIPE_UP_LEFT,
    SWIPE_UP_RIGHT,
    SWIPE_DOWN_LEFT,
    SWIPE_DOWN_RIGHT,
    ARC_CLOCKWISE,
    ARC_COUNTER_CLOCKWISE,
    HUB_TAP,
    HUB_DOUBLE_TAP,
    CHORD_INWARD,
    CHORD_OUTWARD,
    CHORD_UP,
    CHORD_DOWN,
}

@Serializable
data class GestureBinding(
    val id: String,
    val hand: ThumbHand,
    val gestureType: ThumbGestureType,
    val name: String,
    val enabled: Boolean = true,
    val action: TriggerAction,
)

@Serializable
data class GestureConfig(
    val enableSwipeAcrossPad: Boolean = true,
    val swipeThresholdDp: Float = 56f,
    val showGestureTrail: Boolean = true,
    val allowNetworkInScripts: Boolean = true,
    val allowIntentsInScripts: Boolean = true,
    val bindings: List<GestureBinding> = emptyList(),
)

@Serializable
sealed class MacroStep {
    @Serializable
    @SerialName("insert_text")
    data class InsertText(val text: String) : MacroStep()

    @Serializable
    @SerialName("send_key")
    data class SendKey(
        val keyCode: Int,
        val ctrl: Boolean = false,
        val alt: Boolean = false,
        val shift: Boolean = false,
        val meta: Boolean = false,
    ) : MacroStep()

    @Serializable
    @SerialName("move_cursor")
    data class MoveCursor(val delta: Int) : MacroStep()

    @Serializable
    @SerialName("delete_chars")
    data class DeleteChars(val before: Int = 1, val after: Int = 0) : MacroStep()

    @Serializable
    @SerialName("editor_command")
    data class EditorCommand(val command: SpecialKeyAction) : MacroStep()

    @Serializable
    @SerialName("delay_ms")
    data class DelayMs(val ms: Long) : MacroStep()

    @Serializable
    @SerialName("switch_layer")
    data class SwitchLayer(val layer: SpecialKeyAction) : MacroStep()
}

@Serializable
data class MacroDefinition(
    val id: String,
    val name: String,
    val description: String = "",
    val steps: List<MacroStep> = emptyList(),
)

@Serializable
data class ScriptDefinition(
    val id: String,
    val name: String,
    val description: String = "",
    val code: String = "",
)

@Serializable
enum class IntentKind {
    LAUNCH_APP,
    VIEW_URI,
    CUSTOM_INTENT,
    BROADCAST,
}

@Serializable
data class IntentDefinition(
    val id: String,
    val name: String,
    val description: String = "",
    val kind: IntentKind = IntentKind.VIEW_URI,
    val packageName: String = "",
    val action: String = "android.intent.action.VIEW",
    val uriTemplate: String = "",
    val extras: Map<String, String> = emptyMap(),
)

@Serializable
data class FluxSetup(
    val id: String,
    val name: String,
    val description: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val schemaVersion: Int = 4,
    val posturePolicy: PosturePolicy = PosturePolicy(),
    val foldedConfig: FoldedLayoutConfig = FoldedLayoutConfig(),
    val unfoldedConfig: UnfoldedLayoutConfig = UnfoldedLayoutConfig(),
    val theme: FluxTheme = FluxTheme(),
    val typingConfig: TypingConfig = TypingConfig(),
    val gestures: GestureConfig = GestureConfig(),
    val macros: List<MacroDefinition> = emptyList(),
    val scripts: List<ScriptDefinition> = emptyList(),
    val intents: List<IntentDefinition> = emptyList(),
)

@Serializable
data class SyncBundle(
    val schemaVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val activeSetupId: String,
    val setups: List<FluxSetup>,
    val personalDictionary: Map<String, Int> = emptyMap(),
)

@Serializable
data class SyncConfig(
    val workerUrl: String = BuildConfig.DEFAULT_WORKER_URL,
    val syncKey: String = "",
    val e2eEncrypted: Boolean = true,
    val autoSyncEnabled: Boolean = false,
    val deviceId: String = "",
    val deviceName: String = "Android Foldable",
    val lastSyncedRevision: Int = 0,
    val lastSyncedAt: Long = 0L,
    val lastChecksum: String = "",
)

@Serializable
data class SyncRevisionInfo(
    val revision: Int,
    val checksum: String,
    val deviceId: String,
    val deviceName: String,
    val summary: String,
    val encrypted: Boolean,
    val sizeBytes: Int,
    val createdAt: Long,
)

@Serializable
data class SyncDeviceInfo(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val lastSeenAt: Long,
    val lastRevision: Int,
)

data class SyncConflictState(
    val localBundle: SyncBundle,
    val remoteBundle: SyncBundle?,
    val serverRevision: Int,
    val serverUpdatedAt: Long,
    val message: String,
)
