package com.flux.foldakey.ime

import com.flux.foldakey.model.SpecialKeyAction
import com.flux.foldakey.model.ThumbHand

enum class KeyboardLayer {
    ALPHA,
    SYMBOLS_1,
    SYMBOLS_2,
    EMOJI,
    CLIPBOARD,
}

data class KeySpec(
    val id: String,
    val label: String,
    val subLabel: String = "",
    val outputText: String = "",
    val longPressText: String = "",
    val weight: Float = 1f,
    val isModifier: Boolean = false,
    val specialAction: SpecialKeyAction = SpecialKeyAction.NONE,
)

data class RadialPadDefinition(
    val hand: ThumbHand,
    /** Ordered inner-to-outer: rings[0] = inner (Z..B), rings[1] = home (A..G), rings[2] = outer (Q..T) */
    val rings: List<List<KeySpec>>,
    /** Bottom/thumb-reachable utility cluster below the inner ring */
    val thumbCluster: List<KeySpec>,
)

object KeyboardLayouts {

    val quickEmojis: List<String> = listOf(
        "😀", "😂", "🥰", "😎", "🤔", "🙌", "🔥", "✨",
        "👍", "👎", "❤️", "🎉", "🚀", "💡", "⚡", "💻",
        "📱", "⌨️", "🛠️", "☁️", "✅", "❌", "⚠️", "📌",
        "😅", "🤝", "👏", "🙏", "💯", "🎯", "🧠", "🌟",
    )

    fun foldedRows(layer: KeyboardLayer, showNumberRow: Boolean, shifted: Boolean): List<List<KeySpec>> {
        val numberRow = listOf(
            key("num_1", "1", "!", "1", "!"),
            key("num_2", "2", "@", "2", "@"),
            key("num_3", "3", "#", "3", "#"),
            key("num_4", "4", "$", "4", "$"),
            key("num_5", "5", "%", "5", "%"),
            key("num_6", "6", "^", "6", "^"),
            key("num_7", "7", "&", "7", "&"),
            key("num_8", "8", "*", "8", "*"),
            key("num_9", "9", "(", "9", "("),
            key("num_0", "0", ")", "0", ")"),
        )

        return when (layer) {
            KeyboardLayer.ALPHA, KeyboardLayer.EMOJI, KeyboardLayer.CLIPBOARD -> {
                fun c(ch: String) = if (shifted) ch.uppercase() else ch
                val r1 = listOf(
                    key("q", c("q"), "1", c("q"), "1"),
                    key("w", c("w"), "2", c("w"), "2"),
                    key("e", c("e"), "3", c("e"), "3"),
                    key("r", c("r"), "4", c("r"), "4"),
                    key("t", c("t"), "5", c("t"), "5"),
                    key("y", c("y"), "6", c("y"), "6"),
                    key("u", c("u"), "7", c("u"), "7"),
                    key("i", c("i"), "8", c("i"), "8"),
                    key("o", c("o"), "9", c("o"), "9"),
                    key("p", c("p"), "0", c("p"), "0"),
                )
                val r2 = listOf(
                    key("a", c("a"), "@", c("a"), "@"),
                    key("s", c("s"), "#", c("s"), "#"),
                    key("d", c("d"), "$", c("d"), "$"),
                    key("f", c("f"), "_", c("f"), "_"),
                    key("g", c("g"), "&", c("g"), "&"),
                    key("h", c("h"), "-", c("h"), "-"),
                    key("j", c("j"), "+", c("j"), "+"),
                    key("k", c("k"), "(", c("k"), "("),
                    key("l", c("l"), ")", c("l"), ")"),
                )
                val r3 = listOf(
                    modKey("shift", if (shifted) "⇧" else "⇧", SpecialKeyAction.SHIFT, weight = 1.45f),
                    key("z", c("z"), "*", c("z"), "*"),
                    key("x", c("x"), "\"", c("x"), "\""),
                    key("c", c("c"), "'", c("c"), "'"),
                    key("v", c("v"), ":", c("v"), ":"),
                    key("b", c("b"), ";", c("b"), ";"),
                    key("n", c("n"), "!", c("n"), "!"),
                    key("m", c("m"), "?", c("m"), "?"),
                    modKey("backspace", "⌫", SpecialKeyAction.BACKSPACE, weight = 1.45f),
                )
                val r4 = listOf(
                    modKey("sym", "?123", SpecialKeyAction.LAYER_SYMBOLS_1, weight = 1.25f),
                    modKey("globe", "🌐", SpecialKeyAction.SWITCH_IME, weight = 0.85f),
                    key("comma", ",", "!", ",", "!", weight = 0.80f),
                    modKey("emoji", "☺", SpecialKeyAction.LAYER_EMOJI, weight = 0.80f),
                    modKey("space", "Flux", SpecialKeyAction.SPACE, weight = 3.55f),
                    key("period", ".", "?", ".", "?", weight = 0.80f),
                    modKey("enter", "↵", SpecialKeyAction.ENTER, weight = 1.40f),
                )
                if (showNumberRow) listOf(numberRow, r1, r2, r3, r4) else listOf(r1, r2, r3, r4)
            }
            KeyboardLayer.SYMBOLS_1 -> listOf(
                numberRow,
                listOf(
                    key("sym_at", "@", "", "@"),
                    key("sym_hash", "#", "", "#"),
                    key("sym_dollar", "$", "", "$"),
                    key("sym_under", "_", "", "_"),
                    key("sym_amp", "&", "", "&"),
                    key("sym_minus", "-", "", "-"),
                    key("sym_plus", "+", "", "+"),
                    key("sym_lparen", "(", "", "("),
                    key("sym_rparen", ")", "", ")"),
                    key("sym_slash", "/", "", "/"),
                ),
                listOf(
                    modKey("sym2", "=\\<", SpecialKeyAction.LAYER_SYMBOLS_2, weight = 1.45f),
                    key("sym_star", "*", "", "*"),
                    key("sym_dquote", "\"", "", "\""),
                    key("sym_squote", "'", "", "'"),
                    key("sym_colon", ":", "", ":"),
                    key("sym_semi", ";", "", ";"),
                    key("sym_bang", "!", "", "!"),
                    key("sym_qmark", "?", "", "?"),
                    modKey("backspace", "⌫", SpecialKeyAction.BACKSPACE, weight = 1.45f),
                ),
                listOf(
                    modKey("abc", "ABC", SpecialKeyAction.LAYER_ALPHA, weight = 1.3f),
                    modKey("globe", "🌐", SpecialKeyAction.SWITCH_IME, weight = 0.85f),
                    key("sym_comma", ",", "", ",", weight = 0.8f),
                    modKey("clip", "📋", SpecialKeyAction.LAYER_CLIPBOARD, weight = 0.85f),
                    modKey("space", "space", SpecialKeyAction.SPACE, weight = 3.4f),
                    key("sym_dot", ".", "", ".", weight = 0.8f),
                    modKey("enter", "↵", SpecialKeyAction.ENTER, weight = 1.4f),
                ),
            )
            KeyboardLayer.SYMBOLS_2 -> listOf(
                listOf(
                    key("s2_tilde", "~", "", "~"),
                    key("s2_tick", "`", "", "`"),
                    key("s2_pipe", "|", "", "|"),
                    key("s2_caret", "^", "", "^"),
                    key("s2_eq", "=", "", "="),
                    key("s2_lbrace", "{", "", "{"),
                    key("s2_rbrace", "}", "", "}"),
                    key("s2_lbrack", "[", "", "["),
                    key("s2_rbrack", "]", "", "]"),
                    key("s2_bslash", "\\", "", "\\"),
                ),
                listOf(
                    key("s2_pct", "%", "", "%"),
                    key("s2_lt", "<", "", "<"),
                    key("s2_gt", ">", "", ">"),
                    key("s2_euro", "€", "", "€"),
                    key("s2_pound", "£", "", "£"),
                    key("s2_yen", "¥", "", "¥"),
                    key("s2_deg", "°", "", "°"),
                    key("s2_bullet", "•", "", "•"),
                    key("s2_arr_r", "→", "", "→"),
                    key("s2_arr_l", "←", "", "←"),
                ),
                listOf(
                    modKey("sym1", "?123", SpecialKeyAction.LAYER_SYMBOLS_1, weight = 1.45f),
                    modKey("undo", "↶", SpecialKeyAction.UNDO),
                    modKey("copy", "Copy", SpecialKeyAction.COPY),
                    modKey("paste", "Paste", SpecialKeyAction.PASTE),
                    modKey("cur_l", "◀", SpecialKeyAction.CURSOR_LEFT),
                    modKey("cur_r", "▶", SpecialKeyAction.CURSOR_RIGHT),
                    key("s2_elip", "…", "", "…"),
                    modKey("backspace", "⌫", SpecialKeyAction.BACKSPACE, weight = 1.45f),
                ),
                listOf(
                    modKey("abc", "ABC", SpecialKeyAction.LAYER_ALPHA, weight = 1.3f),
                    modKey("globe", "🌐", SpecialKeyAction.SWITCH_IME, weight = 0.85f),
                    key("s2_comma", ",", "", ",", weight = 0.8f),
                    modKey("posture", "◫", SpecialKeyAction.TOGGLE_POSTURE, weight = 0.85f),
                    modKey("space", "space", SpecialKeyAction.SPACE, weight = 3.4f),
                    key("s2_dot", ".", "", ".", weight = 0.8f),
                    modKey("enter", "↵", SpecialKeyAction.ENTER, weight = 1.4f),
                ),
            )
        }
    }

    /**
     * Unfolded Radial Thumb-Arc Pad definitions.
     * Rings are ordered inner-to-outer (0 = inner bottom arc, 1 = home arc, 2 = outer top arc).
     */
    fun radialLeftPad(layer: KeyboardLayer, shifted: Boolean): RadialPadDefinition {
        fun c(ch: String) = if (shifted) ch.uppercase() else ch
        return when (layer) {
            KeyboardLayer.SYMBOLS_1 -> RadialPadDefinition(
                hand = ThumbHand.LEFT,
                rings = listOf(
                    // Inner ring (0): ! ? - + =
                    listOf(
                        key("l_s_bang", "!", "¡", "!", "¡"),
                        key("l_s_qmark", "?", "¿", "?", "¿"),
                        key("l_s_minus", "-", "—", "-", "—"),
                        key("l_s_plus", "+", "±", "+", "±"),
                        key("l_s_eq", "=", "≠", "=", "≠"),
                    ),
                    // Home ring (1): @ # $ % &
                    listOf(
                        key("l_s_at", "@", "", "@"),
                        key("l_s_hash", "#", "", "#"),
                        key("l_s_dollar", "$", "€", "$", "€"),
                        key("l_s_pct", "%", "‰", "%", "‰"),
                        key("l_s_amp", "&", "", "&"),
                    ),
                    // Outer ring (2): 1 2 3 4 5
                    listOf(
                        key("l_num_1", "1", "!", "1", "!"),
                        key("l_num_2", "2", "@", "2", "@"),
                        key("l_num_3", "3", "#", "3", "#"),
                        key("l_num_4", "4", "$", "4", "$"),
                        key("l_num_5", "5", "%", "5", "%"),
                    ),
                ),
                thumbCluster = listOf(
                    modKey("l_abc", "ABC", SpecialKeyAction.LAYER_ALPHA),
                    modKey("l_sym2", "=\\<", SpecialKeyAction.LAYER_SYMBOLS_2),
                    modKey("l_globe", "🌐", SpecialKeyAction.SWITCH_IME),
                    modKey("l_space", "␣", SpecialKeyAction.SPACE),
                ),
            )
            KeyboardLayer.SYMBOLS_2 -> RadialPadDefinition(
                hand = ThumbHand.LEFT,
                rings = listOf(
                    // Inner ring (0): > € £ ¥ °
                    listOf(
                        key("l_s2_gt", ">", "≥", ">", "≥"),
                        key("l_s2_euro", "€", "", "€"),
                        key("l_s2_pound", "£", "", "£"),
                        key("l_s2_yen", "¥", "", "¥"),
                        key("l_s2_deg", "°", "", "°"),
                    ),
                    // Home ring (1): [ ] { } <
                    listOf(
                        key("l_s2_lbrack", "[", "", "["),
                        key("l_s2_rbrack", "]", "", "]"),
                        key("l_s2_lbrace", "{", "", "{"),
                        key("l_s2_rbrace", "}", "", "}"),
                        key("l_s2_lt", "<", "≤", "<", "≤"),
                    ),
                    // Outer ring (2): ~ ` | ^ \
                    listOf(
                        key("l_s2_tilde", "~", "", "~"),
                        key("l_s2_tick", "`", "", "`"),
                        key("l_s2_pipe", "|", "", "|"),
                        key("l_s2_caret", "^", "", "^"),
                        key("l_s2_bslash", "\\", "", "\\"),
                    ),
                ),
                thumbCluster = listOf(
                    modKey("l_abc", "ABC", SpecialKeyAction.LAYER_ALPHA),
                    modKey("l_sym1", "123", SpecialKeyAction.LAYER_SYMBOLS_1),
                    modKey("l_globe", "🌐", SpecialKeyAction.SWITCH_IME),
                    modKey("l_space", "␣", SpecialKeyAction.SPACE),
                ),
            )
            else -> RadialPadDefinition(
                hand = ThumbHand.LEFT,
                rings = listOf(
                    // Inner ring (0): Z X C V B
                    listOf(
                        key("l_z", c("z"), "*", c("z"), "*"),
                        key("l_x", c("x"), "\"", c("x"), "\""),
                        key("l_c", c("c"), "'", c("c"), "'"),
                        key("l_v", c("v"), ":", c("v"), ":"),
                        key("l_b", c("b"), ";", c("b"), ";"),
                    ),
                    // Home ring (1): A S D F G
                    listOf(
                        key("l_a", c("a"), "@", c("a"), "@"),
                        key("l_s", c("s"), "#", c("s"), "#"),
                        key("l_d", c("d"), "$", c("d"), "$"),
                        key("l_f", c("f"), "_", c("f"), "_"),
                        key("l_g", c("g"), "&", c("g"), "&"),
                    ),
                    // Outer ring (2): Q W E R T
                    listOf(
                        key("l_q", c("q"), "1", c("q"), "1"),
                        key("l_w", c("w"), "2", c("w"), "2"),
                        key("l_e", c("e"), "3", c("e"), "3"),
                        key("l_r", c("r"), "4", c("r"), "4"),
                        key("l_t", c("t"), "5", c("t"), "5"),
                    ),
                ),
                thumbCluster = listOf(
                    modKey("l_shift", "⇧", SpecialKeyAction.SHIFT),
                    modKey("l_sym", "123", SpecialKeyAction.LAYER_SYMBOLS_1),
                    modKey("l_globe", "🌐", SpecialKeyAction.SWITCH_IME),
                    modKey("l_space", "␣", SpecialKeyAction.SPACE),
                ),
            )
        }
    }

    fun radialRightPad(layer: KeyboardLayer, shifted: Boolean): RadialPadDefinition {
        fun c(ch: String) = if (shifted) ch.uppercase() else ch
        return when (layer) {
            KeyboardLayer.SYMBOLS_1 -> RadialPadDefinition(
                hand = ThumbHand.RIGHT,
                rings = listOf(
                    // Inner ring (0): * " ' _ .
                    listOf(
                        key("r_s_star", "*", "×", "*", "×"),
                        key("r_s_dquote", "\"", "“", "\"", "“"),
                        key("r_s_squote", "'", "`", "'", "`"),
                        key("r_s_under", "_", "-", "_", "-"),
                        key("r_s_dot", ".", ",", ".", ","),
                    ),
                    // Home ring (1): ( ) : ; /
                    listOf(
                        key("r_s_lparen", "(", "[", "(", "["),
                        key("r_s_rparen", ")", "]", ")", "]"),
                        key("r_s_colon", ":", "", ":"),
                        key("r_s_semi", ";", "", ";"),
                        key("r_s_slash", "/", "\\", "/", "\\"),
                    ),
                    // Outer ring (2): 6 7 8 9 0
                    listOf(
                        key("r_num_6", "6", "^", "6", "^"),
                        key("r_num_7", "7", "&", "7", "&"),
                        key("r_num_8", "8", "*", "8", "*"),
                        key("r_num_9", "9", "(", "9", "("),
                        key("r_num_0", "0", ")", "0", ")"),
                    ),
                ),
                thumbCluster = listOf(
                    modKey("r_space", "␣", SpecialKeyAction.SPACE),
                    modKey("r_bksp", "⌫", SpecialKeyAction.BACKSPACE),
                    modKey("r_enter", "↵", SpecialKeyAction.ENTER),
                ),
            )
            KeyboardLayer.SYMBOLS_2 -> RadialPadDefinition(
                hand = ThumbHand.RIGHT,
                rings = listOf(
                    // Inner ring (0): ≤ ≥ © ™ §
                    listOf(
                        key("r_s2_lte", "≤", "", "≤"),
                        key("r_s2_gte", "≥", "", "≥"),
                        key("r_s2_copy", "©", "", "©"),
                        key("r_s2_tm", "™", "", "™"),
                        key("r_s2_sect", "§", "", "§"),
                    ),
                    // Home ring (1): ↓ ± × ÷ ≠
                    listOf(
                        key("r_s2_down", "↓", "", "↓"),
                        key("r_s2_pm", "±", "", "±"),
                        key("r_s2_mul", "×", "", "×"),
                        key("r_s2_div", "÷", "", "÷"),
                        key("r_s2_neq", "≠", "", "≠"),
                    ),
                    // Outer ring (2): • … ← → ↑
                    listOf(
                        key("r_s2_bullet", "•", "", "•"),
                        key("r_s2_elip", "…", "", "…"),
                        key("r_s2_left", "←", "", "←"),
                        key("r_s2_right", "→", "", "→"),
                        key("r_s2_up", "↑", "", "↑"),
                    ),
                ),
                thumbCluster = listOf(
                    modKey("r_space", "␣", SpecialKeyAction.SPACE),
                    modKey("r_bksp", "⌫", SpecialKeyAction.BACKSPACE),
                    modKey("r_enter", "↵", SpecialKeyAction.ENTER),
                ),
            )
            else -> RadialPadDefinition(
                hand = ThumbHand.RIGHT,
                rings = listOf(
                    // Inner ring (0): N M , . ? (long-press ? -> !)
                    listOf(
                        key("r_n", c("n"), "!", c("n"), "!"),
                        key("r_m", c("m"), "?", c("m"), "?"),
                        key("r_comma", ",", ";", ",", ";"),
                        key("r_dot", ".", ":", ".", ":"),
                        key("r_qmark", "?", "!", "?", "!"),
                    ),
                    // Home ring (1): H J K L '
                    listOf(
                        key("r_h", c("h"), "-", c("h"), "-"),
                        key("r_j", c("j"), "+", c("j"), "+"),
                        key("r_k", c("k"), "(", c("k"), "("),
                        key("r_l", c("l"), ")", c("l"), ")"),
                        key("r_apos", "'", "\"", "'", "\""),
                    ),
                    // Outer ring (2): Y U I O P
                    listOf(
                        key("r_y", c("y"), "6", c("y"), "6"),
                        key("r_u", c("u"), "7", c("u"), "7"),
                        key("r_i", c("i"), "8", c("i"), "8"),
                        key("r_o", c("o"), "9", c("o"), "9"),
                        key("r_p", c("p"), "0", c("p"), "0"),
                    ),
                ),
                thumbCluster = listOf(
                    modKey("r_space", "␣", SpecialKeyAction.SPACE),
                    modKey("r_bksp", "⌫", SpecialKeyAction.BACKSPACE),
                    modKey("r_enter", "↵", SpecialKeyAction.ENTER),
                ),
            )
        }
    }

    private fun key(
        id: String,
        label: String,
        subLabel: String,
        output: String,
        longPress: String = subLabel,
        weight: Float = 1f,
    ) = KeySpec(
        id = id,
        label = label,
        subLabel = subLabel,
        outputText = output,
        longPressText = longPress,
        weight = weight,
        isModifier = false,
    )

    private fun modKey(
        id: String,
        label: String,
        action: SpecialKeyAction,
        weight: Float = 1f,
    ) = KeySpec(
        id = id,
        label = label,
        weight = weight,
        isModifier = true,
        specialAction = action,
    )
}
