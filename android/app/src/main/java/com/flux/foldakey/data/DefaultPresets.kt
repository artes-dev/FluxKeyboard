package com.flux.foldakey.data

import com.flux.foldakey.model.DockMode
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.FluxTheme
import com.flux.foldakey.model.FoldedLayoutConfig
import com.flux.foldakey.model.GestureBinding
import com.flux.foldakey.model.GestureConfig
import com.flux.foldakey.model.IntentDefinition
import com.flux.foldakey.model.IntentKind
import com.flux.foldakey.model.MacroDefinition
import com.flux.foldakey.model.MacroStep
import com.flux.foldakey.model.ScriptDefinition
import com.flux.foldakey.model.SpecialKeyAction
import com.flux.foldakey.model.ThumbGestureType
import com.flux.foldakey.model.ThumbHand
import com.flux.foldakey.model.TriggerAction
import com.flux.foldakey.model.TypingConfig
import com.flux.foldakey.model.UnfoldedLayoutConfig
import com.flux.foldakey.model.UnfoldedStyle

object DefaultPresets {

    val themes: List<FluxTheme> = listOf(
        FluxTheme(
            presetId = "flux-obsidian",
            name = "Flux Obsidian",
            surfaceColorHex = "#0B0F1A",
            padBackdropHex = "#101726",
            keyFillHex = "#1E293B",
            keyPressedHex = "#38BDF8",
            modifierKeyFillHex = "#152033",
            accentColorHex = "#38BDF8",
            textColorHex = "#F8FAFC",
            subLabelColorHex = "#94A3B8",
            borderColorHex = "#334155",
            gestureTrailHex = "#22D3EE",
            suggestionBarHex = "#0F172A",
            borderWidthDp = 1.0f,
        ),
        FluxTheme(
            presetId = "oled-pitch",
            name = "OLED Pure Black",
            surfaceColorHex = "#000000",
            padBackdropHex = "#05070B",
            keyFillHex = "#12151C",
            keyPressedHex = "#A78BFA",
            modifierKeyFillHex = "#0B0E14",
            accentColorHex = "#A78BFA",
            textColorHex = "#F9FAFB",
            subLabelColorHex = "#6B7280",
            borderColorHex = "#1F2937",
            gestureTrailHex = "#C084FC",
            suggestionBarHex = "#05070B",
            borderWidthDp = 0.8f,
        ),
        FluxTheme(
            presetId = "cyber-neon",
            name = "Cyber Neon",
            surfaceColorHex = "#090418",
            padBackdropHex = "#120829",
            keyFillHex = "#1E1142",
            keyPressedHex = "#F43F5E",
            modifierKeyFillHex = "#160C33",
            accentColorHex = "#00F5D4",
            textColorHex = "#F5F3FF",
            subLabelColorHex = "#C4B5FD",
            borderColorHex = "#5B21B6",
            gestureTrailHex = "#F43F5E",
            suggestionBarHex = "#140A2E",
            borderWidthDp = 1.2f,
        ),
        FluxTheme(
            presetId = "nord-frost",
            name = "Nord Frost",
            surfaceColorHex = "#242933",
            padBackdropHex = "#2E3440",
            keyFillHex = "#3B4252",
            keyPressedHex = "#88C0D0",
            modifierKeyFillHex = "#323846",
            accentColorHex = "#88C0D0",
            textColorHex = "#ECEFF4",
            subLabelColorHex = "#D8DEE9",
            borderColorHex = "#4C566A",
            gestureTrailHex = "#8FBCBB",
            suggestionBarHex = "#2E3440",
            borderWidthDp = 1.0f,
        ),
        FluxTheme(
            presetId = "amber-terminal",
            name = "Amber Terminal",
            surfaceColorHex = "#110D08",
            padBackdropHex = "#1A140C",
            keyFillHex = "#261D12",
            keyPressedHex = "#F59E0B",
            modifierKeyFillHex = "#1E170E",
            accentColorHex = "#FBBF24",
            textColorHex = "#FEF3C7",
            subLabelColorHex = "#D97706",
            borderColorHex = "#453319",
            gestureTrailHex = "#F59E0B",
            suggestionBarHex = "#18120A",
            borderWidthDp = 1.0f,
        ),
        FluxTheme(
            presetId = "paper-light",
            name = "Paper Daylight",
            surfaceColorHex = "#E2E8F0",
            padBackdropHex = "#F1F5F9",
            keyFillHex = "#FFFFFF",
            keyPressedHex = "#0284C7",
            modifierKeyFillHex = "#CBD5E1",
            accentColorHex = "#0284C7",
            textColorHex = "#0F172A",
            subLabelColorHex = "#64748B",
            borderColorHex = "#CBD5E1",
            gestureTrailHex = "#0EA5E9",
            suggestionBarHex = "#F8FAFC",
            borderWidthDp = 1.0f,
        ),
    )

    val defaultMacros: List<MacroDefinition> = listOf(
        MacroDefinition(
            id = "macro-code-brackets",
            name = "Empty Code Block",
            description = "Inserts fenced triple-backtick code block and moves cursor inside",
            steps = listOf(
                MacroStep.InsertText("```\n\n```"),
                MacroStep.MoveCursor(-4),
            ),
        ),
        MacroDefinition(
            id = "macro-arrow-fn",
            name = "Arrow Function",
            description = "Inserts () => {  } and places cursor inside parentheses",
            steps = listOf(
                MacroStep.InsertText("() => {  }"),
                MacroStep.MoveCursor(-9),
            ),
        ),
        MacroDefinition(
            id = "macro-email-signoff",
            name = "Quick Sign-off",
            description = "Inserts a clean closing line",
            steps = listOf(
                MacroStep.InsertText("\nBest regards,\n"),
            ),
        ),
    )

    val defaultScripts: List<ScriptDefinition> = listOf(
        ScriptDefinition(
            id = "script-iso-timestamp",
            name = "Insert ISO Timestamp",
            description = "Inserts current UTC/local ISO-8601 date & time",
            code = """
                let ts = now("yyyy-MM-dd HH:mm");
                insert(ts);
            """.trimIndent(),
        ),
        ScriptDefinition(
            id = "script-wrap-backticks",
            name = "Wrap Selection in Code",
            description = "Wraps selected text in inline backticks or fenced block if multiline",
            code = """
                let sel = getSelection();
                if (len(sel) == 0) {
                    insert("``");
                    moveCursor(-1);
                } else if (contains(sel, "\n")) {
                    replaceSelection("```\n" + sel + "\n```");
                } else {
                    replaceSelection("`" + sel + "`");
                }
            """.trimIndent(),
        ),
        ScriptDefinition(
            id = "script-toggle-case",
            name = "Cycle Selection Case",
            description = "Cycles selected text between lower -> Title -> UPPER",
            code = """
                let sel = getSelection();
                if (len(sel) == 0) {
                    toast("Select text first to cycle case");
                } else if (sel == upper(sel)) {
                    replaceSelection(lower(sel));
                } else if (sel == lower(sel)) {
                    replaceSelection(title(sel));
                } else {
                    replaceSelection(upper(sel));
                }
            """.trimIndent(),
        ),
        ScriptDefinition(
            id = "script-uuid",
            name = "Insert UUID v4",
            description = "Generates and inserts a fresh random UUID",
            code = """
                insert(uuid());
            """.trimIndent(),
        ),
        ScriptDefinition(
            id = "script-clean-url-paste",
            name = "Clean URL Paste",
            description = "Pastes clipboard with tracking query parameters (utm_*, fbclid) stripped",
            code = """
                let clip = trim(getClipboard());
                let cleaned = regexReplace(clip, "([?&])(utm_[^=&]+|fbclid|gclid)=[^&]*", "$1");
                cleaned = regexReplace(cleaned, "\\?&+", "?");
                cleaned = regexReplace(cleaned, "&&+", "&");
                cleaned = regexReplace(cleaned, "[?&]$", "");
                insert(cleaned);
            """.trimIndent(),
        ),
    )

    val defaultIntents: List<IntentDefinition> = listOf(
        IntentDefinition(
            id = "intent-web-search",
            name = "Search Selected Text",
            description = "Opens browser search for selected text or clipboard",
            kind = IntentKind.VIEW_URI,
            action = "android.intent.action.VIEW",
            uriTemplate = "https://duckduckgo.com/?q={{selection_or_clipboard}}",
        ),
        IntentDefinition(
            id = "intent-calculator",
            name = "Launch Calculator",
            description = "Opens Android Calculator app",
            kind = IntentKind.LAUNCH_APP,
            packageName = "com.google.android.calculator",
            action = "android.intent.action.MAIN",
        ),
    )

    val defaultGestureBindings: List<GestureBinding> = listOf(
        // Left Thumb Gestures
        GestureBinding(
            id = "g-left-up",
            hand = ThumbHand.LEFT,
            gestureType = ThumbGestureType.SWIPE_UP,
            name = "Undo (Ctrl+Z)",
            action = TriggerAction.KeyTrigger(label = "Undo", specialAction = SpecialKeyAction.UNDO),
        ),
        GestureBinding(
            id = "g-left-down",
            hand = ThumbHand.LEFT,
            gestureType = ThumbGestureType.SWIPE_DOWN,
            name = "Clipboard History",
            action = TriggerAction.KeyTrigger(label = "Clipboard", specialAction = SpecialKeyAction.LAYER_CLIPBOARD),
        ),
        GestureBinding(
            id = "g-left-right",
            hand = ThumbHand.LEFT,
            gestureType = ThumbGestureType.SWIPE_RIGHT,
            name = "Copy Selection",
            action = TriggerAction.KeyTrigger(label = "Copy", specialAction = SpecialKeyAction.COPY),
        ),
        GestureBinding(
            id = "g-left-left",
            hand = ThumbHand.LEFT,
            gestureType = ThumbGestureType.SWIPE_LEFT,
            name = "Select All",
            action = TriggerAction.KeyTrigger(label = "Select All", specialAction = SpecialKeyAction.SELECT_ALL),
        ),
        GestureBinding(
            id = "g-left-up-right",
            hand = ThumbHand.LEFT,
            gestureType = ThumbGestureType.SWIPE_UP_RIGHT,
            name = "Cycle Selection Case",
            action = TriggerAction.ScriptTrigger("script-toggle-case"),
        ),
        GestureBinding(
            id = "g-left-hub-tap",
            hand = ThumbHand.LEFT,
            gestureType = ThumbGestureType.HUB_TAP,
            name = "Insert ISO Timestamp",
            action = TriggerAction.ScriptTrigger("script-iso-timestamp"),
        ),
        // Right Thumb Gestures
        GestureBinding(
            id = "g-right-up",
            hand = ThumbHand.RIGHT,
            gestureType = ThumbGestureType.SWIPE_UP,
            name = "Paste",
            action = TriggerAction.KeyTrigger(label = "Paste", specialAction = SpecialKeyAction.PASTE),
        ),
        GestureBinding(
            id = "g-right-down",
            hand = ThumbHand.RIGHT,
            gestureType = ThumbGestureType.SWIPE_DOWN,
            name = "Hide Keyboard",
            action = TriggerAction.KeyTrigger(label = "Hide", specialAction = SpecialKeyAction.HIDE_KEYBOARD),
        ),
        GestureBinding(
            id = "g-right-left",
            hand = ThumbHand.RIGHT,
            gestureType = ThumbGestureType.SWIPE_LEFT,
            name = "Wrap Selection in Code",
            action = TriggerAction.ScriptTrigger("script-wrap-backticks"),
        ),
        GestureBinding(
            id = "g-right-right",
            hand = ThumbHand.RIGHT,
            gestureType = ThumbGestureType.SWIPE_RIGHT,
            name = "Clean URL Paste",
            action = TriggerAction.ScriptTrigger("script-clean-url-paste"),
        ),
        GestureBinding(
            id = "g-right-up-left",
            hand = ThumbHand.RIGHT,
            gestureType = ThumbGestureType.SWIPE_UP_LEFT,
            name = "Search Selected Text",
            action = TriggerAction.IntentTrigger("intent-web-search"),
        ),
        GestureBinding(
            id = "g-right-hub-tap",
            hand = ThumbHand.RIGHT,
            gestureType = ThumbGestureType.HUB_TAP,
            name = "Empty Code Block",
            action = TriggerAction.MacroTrigger("macro-code-brackets"),
        ),
        // Two-Thumb Chords
        GestureBinding(
            id = "g-chord-inward",
            hand = ThumbHand.BOTH,
            gestureType = ThumbGestureType.CHORD_INWARD,
            name = "Toggle Folded/Unfolded",
            action = TriggerAction.KeyTrigger(label = "Posture", specialAction = SpecialKeyAction.TOGGLE_POSTURE),
        ),
        GestureBinding(
            id = "g-chord-down",
            hand = ThumbHand.BOTH,
            gestureType = ThumbGestureType.CHORD_DOWN,
            name = "Dismiss Keyboard",
            action = TriggerAction.KeyTrigger(label = "Hide", specialAction = SpecialKeyAction.HIDE_KEYBOARD),
        ),
    )

    fun createDefaultSetups(): List<FluxSetup> = listOf(
        FluxSetup(
            id = "setup-radial-pro",
            name = "Radial Arc Pro",
            description = "Signature curved radial thumb pads with transparent center touch pass-through",
            foldedConfig = FoldedLayoutConfig(),
            unfoldedConfig = UnfoldedLayoutConfig(
                style = UnfoldedStyle.RADIAL_ARC,
                touchPassThrough = true,
                dockMode = DockMode.FLOATING_EDGES,
                verticalAnchorRatio = 0.56f,
                startAngleDeg = -80f,
                sweepAngleDeg = 90f,
            ),
            theme = themes[0],
            typingConfig = TypingConfig(),
            gestures = GestureConfig(bindings = defaultGestureBindings),
            macros = defaultMacros,
            scripts = defaultScripts,
            intents = defaultIntents,
        ),
        FluxSetup(
            id = "setup-coder-oled",
            name = "Coder OLED Pills",
            description = "Pitch-black OLED radial pill keys tuned for code macros and low thumb travel",
            foldedConfig = FoldedLayoutConfig(
                keyHeightDp = 42f,
                horizontalGapDp = 7f,
                verticalGapDp = 9f,
                cornerRadiusDp = 6f,
                showNumberRow = true,
            ),
            unfoldedConfig = UnfoldedLayoutConfig(
                style = UnfoldedStyle.RADIAL_PILLS,
                touchPassThrough = true,
                dockMode = DockMode.FLOATING_EDGES,
                verticalAnchorRatio = 0.52f,
                innerRadiusDp = 66f,
                ringThicknessDp = 36f,
                ringGapDp = 9f,
                angularGapDeg = 4.4f,
                startAngleDeg = -80f,
                sweepAngleDeg = 90f,
            ),
            theme = themes[1],
            typingConfig = TypingConfig(autocorrectAggressiveness = 0.35f),
            gestures = GestureConfig(bindings = defaultGestureBindings),
            macros = defaultMacros,
            scripts = defaultScripts,
            intents = defaultIntents,
        ),
        FluxSetup(
            id = "setup-tablet-split",
            name = "Tablet Split Grid",
            description = "Ergonomic edge-hugging split grid for wide tablets with Nord Frost colors",
            foldedConfig = FoldedLayoutConfig(keyHeightDp = 46f, horizontalGapDp = 7f, verticalGapDp = 9f, cornerRadiusDp = 12f),
            unfoldedConfig = UnfoldedLayoutConfig(
                style = UnfoldedStyle.SPLIT_GRID,
                touchPassThrough = true,
                dockMode = DockMode.FLOATING_EDGES,
                verticalAnchorRatio = 0.58f,
                splitCenterGapDp = 180f,
            ),
            theme = themes[3],
            typingConfig = TypingConfig(),
            gestures = GestureConfig(bindings = defaultGestureBindings),
            macros = defaultMacros,
            scripts = defaultScripts,
            intents = defaultIntents,
        ),
    )
}
