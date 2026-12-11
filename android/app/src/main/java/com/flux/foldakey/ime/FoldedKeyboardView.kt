package com.flux.foldakey.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import com.flux.foldakey.data.ClipboardEntry
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.KeyOverride
import com.flux.foldakey.model.SpecialKeyAction
import com.flux.foldakey.prediction.Suggestion
import kotlin.math.abs

class FoldedKeyboardView(
    context: Context,
    private val callbacks: KeyboardCallbacks,
) : View(context) {

    private var setup: FluxSetup = FluxSetup(id = "init", name = "Init")
    private var layer: KeyboardLayer = KeyboardLayer.ALPHA
    private var shifted: Boolean = false
    private var capsLocked: Boolean = false
    private var suggestions: List<Suggestion> = emptyList()
    private var clipboardItems: List<ClipboardEntry> = emptyList()

    private data class PlacedKey(
        val spec: KeySpec,
        val override: KeyOverride?,
        val rect: RectF,
    )

    private data class ToolbarButton(
        val label: String,
        val action: SpecialKeyAction,
        val rect: RectF,
    )

    private data class OverlayItem(
        val label: String,
        val payload: String,
        val rect: RectF,
    )

    private val placedKeys = ArrayList<PlacedKey>(48)
    private val suggestionRects = ArrayList<Pair<Suggestion, RectF>>(3)
    private val toolbarButtons = ArrayList<ToolbarButton>(4)
    private val overlayItems = ArrayList<OverlayItem>(36)

    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var activeKey: PlacedKey? = null
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var lastTrackpadX = 0f
    private var trackpadActive = false
    private var swipeBackspaceActive = false
    private var longPressFired = false
    private var navBarBottomInsetPx = 0

    private val handler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable {
        val k = activeKey ?: return@Runnable
        if (!trackpadActive && !swipeBackspaceActive) {
            longPressFired = true
            callbacks.onKeyLongPress(k.spec, k.override)
        }
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
    }
    private val suggestionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private val density get() = resources.displayMetrics.density
    private val suggestionBarHeightPx get() = (if (setup.typingConfig.predictiveEnabled) 42f else 34f) * density

    fun bind(
        setup: FluxSetup,
        layer: KeyboardLayer,
        shifted: Boolean,
        capsLocked: Boolean,
        suggestions: List<Suggestion>,
        clipboardItems: List<ClipboardEntry>,
    ) {
        val layoutChanged = this.setup.foldedConfig != setup.foldedConfig ||
            this.layer != layer ||
            this.setup.typingConfig.predictiveEnabled != setup.typingConfig.predictiveEnabled
        this.setup = setup
        this.layer = layer
        this.shifted = shifted
        this.capsLocked = capsLocked
        this.suggestions = suggestions
        this.clipboardItems = clipboardItems
        if (layoutChanged) {
            requestLayout()
        }
        rebuildGeometry(width, height)
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val bottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            insets.getInsets(WindowInsets.Type.navigationBars()).bottom
        } else {
            0
        }
        if (bottom != navBarBottomInsetPx) {
            navBarBottomInsetPx = bottom
            requestLayout()
            rebuildGeometry(width, height)
            invalidate()
        }
        return super.onApplyWindowInsets(insets)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val cfg = setup.foldedConfig
        val rowCount = KeyboardLayouts.foldedRows(layer, cfg.showNumberRow, shifted).size
        val keysHeight = rowCount * cfg.keyHeightDp * density +
            (rowCount - 1).coerceAtLeast(0) * cfg.verticalGapDp * density +
            cfg.bottomPaddingDp * density + 10f * density
        val totalHeight = (suggestionBarHeightPx + keysHeight).toInt() + navBarBottomInsetPx
        setMeasuredDimension(w, totalHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGeometry(w, h)
    }

    private fun rebuildGeometry(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        placedKeys.clear()
        suggestionRects.clear()
        toolbarButtons.clear()
        overlayItems.clear()

        val barH = suggestionBarHeightPx
        val toolbarSpecs = listOf(
            "🌐" to SpecialKeyAction.SWITCH_IME,
            "📋" to SpecialKeyAction.LAYER_CLIPBOARD,
            "◫" to SpecialKeyAction.TOGGLE_POSTURE,
            "⚙" to SpecialKeyAction.OPEN_STUDIO,
        )
        val toolW = 38f * density
        val toolsTotalW = toolbarSpecs.size * toolW
        val sugAreaW = (w - toolsTotalW - 8f * density).coerceAtLeast(80f * density)

        if (setup.typingConfig.predictiveEnabled && suggestions.isNotEmpty()) {
            val count = suggestions.size.coerceAtMost(3)
            val cellW = sugAreaW / count
            for (i in 0 until count) {
                suggestionRects.add(
                    suggestions[i] to RectF(4f * density + i * cellW, 3f * density, 4f * density + (i + 1) * cellW - 4f * density, barH - 3f * density),
                )
            }
        }

        toolbarSpecs.forEachIndexed { idx, (icon, action) ->
            val left = w - toolsTotalW + idx * toolW
            toolbarButtons.add(ToolbarButton(icon, action, RectF(left, 2f * density, left + toolW - 2f * density, barH - 2f * density)))
        }

        val cfg = setup.foldedConfig
        val keyAreaTop = barH + 4f * density
        val keyAreaBottom = h - cfg.bottomPaddingDp * density - navBarBottomInsetPx

        if (layer == KeyboardLayer.EMOJI) {
            val cols = 8
            val emojis = KeyboardLayouts.quickEmojis
            val rows = (emojis.size + cols - 1) / cols
            val cellW = (w - 16f * density) / cols
            val cellH = ((keyAreaBottom - keyAreaTop - 48f * density) / rows).coerceAtLeast(36f * density)
            emojis.forEachIndexed { idx, em ->
                val r = idx / cols
                val c = idx % cols
                val left = 8f * density + c * cellW
                val top = keyAreaTop + r * cellH
                overlayItems.add(OverlayItem(em, em, RectF(left + 2f, top + 2f, left + cellW - 2f, top + cellH - 2f)))
            }
            placedKeys.add(
                PlacedKey(
                    KeySpec("emoji_back", "ABC", isModifier = true, specialAction = SpecialKeyAction.LAYER_ALPHA),
                    null,
                    RectF(8f * density, keyAreaBottom - 44f * density, 96f * density, keyAreaBottom - 4f * density),
                ),
            )
            placedKeys.add(
                PlacedKey(
                    KeySpec("emoji_bksp", "⌫", isModifier = true, specialAction = SpecialKeyAction.BACKSPACE),
                    null,
                    RectF(w - 96f * density, keyAreaBottom - 44f * density, w - 8f * density, keyAreaBottom - 4f * density),
                ),
            )
            return
        }

        if (layer == KeyboardLayer.CLIPBOARD) {
            val cols = 2
            val shown = clipboardItems.take(8)
            val rows = ((shown.size.coerceAtLeast(2)) + cols - 1) / cols
            val cellW = (w - 16f * density) / cols
            val cellH = ((keyAreaBottom - keyAreaTop - 48f * density) / rows).coerceIn(44f * density, 64f * density)
            shown.forEachIndexed { idx, entry ->
                val r = idx / cols
                val c = idx % cols
                val left = 8f * density + c * cellW
                val top = keyAreaTop + r * cellH
                val preview = entry.text.replace('\n', ' ').take(34)
                overlayItems.add(OverlayItem(if (entry.pinned) "📌 $preview" else preview, entry.text, RectF(left + 4f, top + 4f, left + cellW - 4f, top + cellH - 4f)))
            }
            placedKeys.add(
                PlacedKey(
                    KeySpec("clip_back", "ABC", isModifier = true, specialAction = SpecialKeyAction.LAYER_ALPHA),
                    null,
                    RectF(8f * density, keyAreaBottom - 44f * density, 96f * density, keyAreaBottom - 4f * density),
                ),
            )
            return
        }

        val rows = KeyboardLayouts.foldedRows(layer, cfg.showNumberRow, shifted || capsLocked)
        val sidePad = cfg.sidePaddingDp * density
        val gapX = cfg.horizontalGapDp * density
        val gapY = cfg.verticalGapDp * density
        val keyH = cfg.keyHeightDp * density

        rows.forEachIndexed { rowIdx, row ->
            val totalWeight = row.sumOf { (cfg.keyOverrides[it.id]?.widthScale ?: 1f).toDouble() * it.weight.toDouble() }.toFloat()
            val availableW = w - sidePad * 2 - gapX * (row.size - 1).coerceAtLeast(0)
            // Center shorter 9-key home row cleanly
            val rowExtraInset = if (row.size == 9 && layer == KeyboardLayer.ALPHA) availableW * 0.045f else 0f
            val rowW = availableW - rowExtraInset * 2
            val rowTop = keyAreaTop + rowIdx * (keyH + gapY)

            var curX = sidePad + rowExtraInset
            for (spec in row) {
                val ov = cfg.keyOverrides[spec.id]
                val wScale = ov?.widthScale ?: 1f
                val hScale = ov?.heightScale ?: 1f
                val keyW = rowW * ((spec.weight * wScale) / totalWeight)
                val actualH = keyH * hScale
                val ox = (ov?.offsetXDp ?: 0f) * density
                val oy = (ov?.offsetYDp ?: 0f) * density
                val rect = RectF(
                    curX + ox,
                    rowTop + (keyH - actualH) * 0.5f + oy,
                    curX + keyW + ox,
                    rowTop + (keyH + actualH) * 0.5f + oy,
                )
                placedKeys.add(PlacedKey(spec, ov, rect))
                curX += keyW + gapX
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val theme = setup.theme
        val cfg = setup.foldedConfig

        val surfaceColor = ColorUtils.parseHexColor(theme.surfaceColorHex, 0xFF0B0F1A.toInt())
        val barColor = ColorUtils.parseHexColor(theme.suggestionBarHex, 0xFF0F172A.toInt())
        val keyFill = ColorUtils.withAlpha(ColorUtils.parseHexColor(theme.keyFillHex, 0xFF1E293B.toInt()), theme.keyOpacity)
        val modFill = ColorUtils.withAlpha(ColorUtils.parseHexColor(theme.modifierKeyFillHex, 0xFF152033.toInt()), theme.keyOpacity)
        val pressedFill = ColorUtils.parseHexColor(theme.keyPressedHex, 0xFF38BDF8.toInt())
        val accentColor = ColorUtils.parseHexColor(theme.accentColorHex, 0xFF38BDF8.toInt())
        val textColor = ColorUtils.parseHexColor(theme.textColorHex, 0xFFF8FAFC.toInt())
        val subColor = ColorUtils.parseHexColor(theme.subLabelColorHex, 0xFF94A3B8.toInt())
        val borderColor = ColorUtils.parseHexColor(theme.borderColorHex, 0xFF334155.toInt())

        // Background
        bgPaint.color = surfaceColor
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Suggestion & toolbar strip
        bgPaint.color = barColor
        canvas.drawRect(0f, 0f, width.toFloat(), suggestionBarHeightPx, bgPaint)

        val sugRadius = 8f * density
        suggestionRects.forEachIndexed { idx, (sug, rect) ->
            if (sug.isAutoCommit) {
                keyPaint.color = ColorUtils.withAlpha(accentColor, 0.22f)
                canvas.drawRoundRect(rect, sugRadius, sugRadius, keyPaint)
            }
            suggestionPaint.color = if (sug.isAutoCommit) accentColor else textColor
            suggestionPaint.textSize = 14.5f * density
            suggestionPaint.typeface = if (sug.isAutoCommit || idx == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val baseline = rect.centerY() - (suggestionPaint.descent() + suggestionPaint.ascent()) * 0.5f
            canvas.drawText(sug.word, rect.centerX(), baseline, suggestionPaint)
        }

        for (btn in toolbarButtons) {
            suggestionPaint.color = subColor
            suggestionPaint.textSize = 15f * density
            suggestionPaint.typeface = Typeface.DEFAULT
            val baseline = btn.rect.centerY() - (suggestionPaint.descent() + suggestionPaint.ascent()) * 0.5f
            canvas.drawText(btn.label, btn.rect.centerX(), baseline, suggestionPaint)
        }

        // Overlay grid (Emoji or Clipboard)
        val radius = cfg.cornerRadiusDp * density
        if (overlayItems.isNotEmpty()) {
            for (item in overlayItems) {
                keyPaint.color = keyFill
                canvas.drawRoundRect(item.rect, radius, radius, keyPaint)
                textPaint.color = textColor
                textPaint.textSize = if (layer == KeyboardLayer.EMOJI) 22f * density else 12.5f * density
                val baseline = item.rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
                canvas.drawText(item.label, item.rect.centerX(), baseline, textPaint)
            }
        } else if (layer == KeyboardLayer.CLIPBOARD) {
            textPaint.color = subColor
            textPaint.textSize = 14f * density
            canvas.drawText("Clipboard history is empty", width * 0.5f, height * 0.52f, textPaint)
        }

        // Standard keys
        borderPaint.color = borderColor
        borderPaint.strokeWidth = theme.borderWidthDp * density

        for (placed in placedKeys) {
            val isPressed = activeKey?.spec?.id == placed.spec.id
            val isShiftActive = placed.spec.specialAction == SpecialKeyAction.SHIFT && (shifted || capsLocked)
            val customFill = placed.override?.customFillHex?.let { ColorUtils.parseHexColor(it, keyFill) }

            keyPaint.color = when {
                isPressed -> pressedFill
                isShiftActive -> ColorUtils.withAlpha(accentColor, 0.35f)
                customFill != null -> customFill
                placed.spec.isModifier -> modFill
                else -> keyFill
            }
            canvas.drawRoundRect(placed.rect, radius, radius, keyPaint)

            if (theme.borderWidthDp > 0.05f) {
                canvas.drawRoundRect(placed.rect, radius, radius, borderPaint)
            }

            val label = placed.override?.customLabel ?: when {
                placed.spec.specialAction == SpecialKeyAction.SHIFT && capsLocked -> "⇪"
                placed.spec.specialAction == SpecialKeyAction.SPACE -> setup.name.take(14)
                else -> placed.spec.label
            }
            val keyTextColor = placed.override?.customTextHex?.let { ColorUtils.parseHexColor(it, textColor) }
                ?: if (isPressed) 0xFF06101C.toInt() else textColor

            textPaint.color = keyTextColor
            textPaint.textSize = (if (placed.spec.isModifier) cfg.fontSizeSp * 0.82f else cfg.fontSizeSp) * density
            textPaint.typeface = if (placed.spec.isModifier) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val baseline = placed.rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(label, placed.rect.centerX(), baseline, textPaint)

            val subLabel = placed.override?.customSubLabel ?: placed.spec.subLabel
            if (cfg.showSubLabels && subLabel.isNotEmpty() && !placed.spec.isModifier) {
                subTextPaint.color = subColor
                subTextPaint.textSize = (cfg.fontSizeSp * 0.52f).coerceIn(8f, 12f) * density
                canvas.drawText(
                    subLabel,
                    placed.rect.right - 6f * density,
                    placed.rect.top + 13f * density,
                    subTextPaint,
                )
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                touchDownX = x
                touchDownY = y
                lastTrackpadX = x
                trackpadActive = false
                swipeBackspaceActive = false
                longPressFired = false

                // Check suggestion bar taps first
                if (y <= suggestionBarHeightPx) {
                    toolbarButtons.firstOrNull { it.rect.contains(x, y) }?.let {
                        callbacks.onSpecialAction(it.action)
                        return true
                    }
                    suggestionRects.firstOrNull { it.second.contains(x, y) }?.let { (sug, _) ->
                        callbacks.onSuggestionSelected(sug)
                        return true
                    }
                    return true
                }

                // Check emoji/clipboard overlay items
                overlayItems.firstOrNull { it.rect.contains(x, y) }?.let { item ->
                    callbacks.onCommitRawText(item.payload)
                    return true
                }

                activeKey = placedKeys.firstOrNull { it.rect.contains(x, y) }
                if (activeKey != null) {
                    handler.removeCallbacks(longPressRunnable)
                    handler.postDelayed(longPressRunnable, 420L)
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val k = activeKey ?: return true
                val dx = x - touchDownX
                val stepPx = 18f * density

                // Spacebar cursor trackpad
                if (k.spec.specialAction == SpecialKeyAction.SPACE && setup.typingConfig.spacebarTrackpadEnabled) {
                    if (!trackpadActive && abs(dx) > 20f * density) {
                        trackpadActive = true
                        handler.removeCallbacks(longPressRunnable)
                        lastTrackpadX = x
                    }
                    if (trackpadActive) {
                        val delta = ((x - lastTrackpadX) / stepPx).toInt()
                        if (delta != 0) {
                            callbacks.onCursorScrub(delta)
                            lastTrackpadX += delta * stepPx
                        }
                    }
                    return true
                }

                // Swipe-left from Backspace to delete whole words
                if (k.spec.specialAction == SpecialKeyAction.BACKSPACE && setup.typingConfig.swipeBackspaceEnabled) {
                    if (!swipeBackspaceActive && dx < -34f * density) {
                        swipeBackspaceActive = true
                        handler.removeCallbacks(longPressRunnable)
                        lastTrackpadX = x
                        callbacks.onBackspaceWord()
                    } else if (swipeBackspaceActive && (lastTrackpadX - x) >= 34f * density) {
                        lastTrackpadX = x
                        callbacks.onBackspaceWord()
                    }
                    return true
                }

                // Cancel long press if thumb drifts far off the key
                if (abs(x - touchDownX) > 24f * density || abs(y - touchDownY) > 24f * density) {
                    handler.removeCallbacks(longPressRunnable)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                val k = activeKey
                if (event.actionMasked == MotionEvent.ACTION_UP &&
                    k != null && !trackpadActive && !swipeBackspaceActive && !longPressFired
                ) {
                    callbacks.onKeyTap(k.spec, k.override)
                }
                activeKey = null
                activePointerId = MotionEvent.INVALID_POINTER_ID
                trackpadActive = false
                swipeBackspaceActive = false
                longPressFired = false
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
