package com.flux.foldakey.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import com.flux.foldakey.data.ClipboardEntry
import com.flux.foldakey.model.DockMode
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.SpecialKeyAction
import com.flux.foldakey.model.ThumbHand
import com.flux.foldakey.model.UnfoldedStyle
import com.flux.foldakey.prediction.Suggestion
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Unfolded Dual-Pad Radial Thumb-Arc Keyboard View.
 *
 * Renders independent Left and Right thumb-arc pads anchored to the left & right edges
 * of the screen, leaving the entire middle transparent and touch-pass-through via
 * [computeTouchableRegion]. Supports full multi-touch typing + per-thumb gestures +
 * simultaneous two-thumb chords + live vertical anchor drag handles.
 */
class RadialThumbArcView(
    context: Context,
    private val callbacks: KeyboardCallbacks,
) : View(context) {

    private var setup: FluxSetup = FluxSetup(id = "init", name = "Init")
    private var layer: KeyboardLayer = KeyboardLayer.ALPHA
    private var shifted: Boolean = false
    private var capsLocked: Boolean = false
    private var suggestions: List<Suggestion> = emptyList()
    private var clipboardItems: List<ClipboardEntry> = emptyList()

    private var leftPad: PlacedPadLayout? = null
    private var rightPad: PlacedPadLayout? = null
    private val gestureEngine = DualThumbGestureEngine()

    private data class FloatingPillButton(
        val label: String,
        val action: SpecialKeyAction? = null,
        val suggestion: Suggestion? = null,
        val rect: RectF,
    )

    private data class OverlayEntry(
        val label: String,
        val payload: String,
        val rect: RectF,
    )

    private var suggestionPillBounds: RectF? = null
    private val pillButtons = ArrayList<FloatingPillButton>(6)
    private var overlayPanelBounds: RectF? = null
    private val overlayEntries = ArrayList<OverlayEntry>(36)

    // Independent multi-touch pointer sessions so left & right thumbs operate simultaneously
    private enum class PointerMode { KEY, GESTURE_HUB, ANCHOR_DRAG, PILL, OVERLAY }

    private data class PointerSession(
        val pointerId: Int,
        val hand: ThumbHand,
        var mode: PointerMode,
        val startX: Float,
        val startY: Float,
        var currentX: Float,
        var currentY: Float,
        val key: PlacedRadialKey? = null,
        var gestureUpgraded: Boolean = false,
        var longPressFired: Boolean = false,
        val longPressCallback: Runnable? = null,
    )

    private val activePointers = HashMap<Int, PointerSession>()
    private val activeTrails = HashMap<ThumbHand, GestureTrailState>()
    private var draggingAnchor: Boolean = false
    private var dragStartAnchorRatio: Float = 0.56f
    private var navBarBottomInsetPx: Int = 0

    private val handler = Handler(Looper.getMainLooper())
    private val density get() = resources.displayMetrics.density

    private val padBackdropPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hubPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val hudBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcPath = Path()
    private val trailPath = Path()

    fun bind(
        setup: FluxSetup,
        layer: KeyboardLayer,
        shifted: Boolean,
        capsLocked: Boolean,
        suggestions: List<Suggestion>,
        clipboardItems: List<ClipboardEntry>,
    ) {
        val dockChanged = this.setup.unfoldedConfig.dockMode != setup.unfoldedConfig.dockMode
        this.setup = setup
        this.layer = layer
        this.shifted = shifted
        this.capsLocked = capsLocked
        this.suggestions = suggestions
        this.clipboardItems = clipboardItems
        if (dockChanged) {
            requestLayout()
        }
        rebuildGeometry(width, height)
        invalidate()
        callbacks.onTouchableRegionChanged()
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
            rebuildGeometry(width, height)
            invalidate()
            callbacks.onTouchableRegionChanged()
        }
        return super.onApplyWindowInsets(insets)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val dm = resources.displayMetrics
        val targetH = if (setup.unfoldedConfig.dockMode == DockMode.FLOATING_EDGES && setup.unfoldedConfig.touchPassThrough) {
            // Span 92% of screen height so radial pads can sit high or mid-screen with full center pass-through
            (dm.heightPixels * 0.92f).roundToInt()
        } else {
            (340f * density).roundToInt().coerceAtMost(dm.heightPixels)
        }
        val measuredH = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.getSize(heightMeasureSpec)
        } else {
            targetH
        }
        setMeasuredDimension(w, measuredH)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGeometry(w, h)
        callbacks.onTouchableRegionChanged()
    }

    private fun rebuildGeometry(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return

        val effectiveShift = shifted || capsLocked
        val leftDef = KeyboardLayouts.radialLeftPad(layer, effectiveShift)
        val rightDef = KeyboardLayouts.radialRightPad(layer, effectiveShift)

        val safeHeight = (h - navBarBottomInsetPx).coerceAtLeast((180f * density).roundToInt()).toFloat()
        leftPad = RadialGeometry.computePadLayout(leftDef, setup.unfoldedConfig, w.toFloat(), safeHeight, density)
        rightPad = RadialGeometry.computePadLayout(rightDef, setup.unfoldedConfig, w.toFloat(), safeHeight, density)

        // Build compact floating suggestion & quick-action pill positioned cleanly ABOVE Android's system nav bar
        pillButtons.clear()
        val lp = leftPad!!
        val rp = rightPad!!
        val gapLeft = lp.boundingRect.right + 8f * density
        val gapRight = rp.boundingRect.left - 8f * density
        val pillW = (gapRight - gapLeft).coerceIn(210f * density, 380f * density).coerceAtMost(w * 0.76f)
        val pillH = 38f * density
        val pillLeft = (w - pillW) * 0.5f
        val pillBottom = (safeHeight - 10f * density).coerceAtLeast(pillH + 8f * density)
        val pillTop = pillBottom - pillH
        suggestionPillBounds = RectF(pillLeft, pillTop, pillLeft + pillW, pillBottom)

        val tools = listOf(
            "🌐" to SpecialKeyAction.SWITCH_IME,
            "◫" to SpecialKeyAction.TOGGLE_POSTURE,
            "📋" to SpecialKeyAction.LAYER_CLIPBOARD,
            "⚙" to SpecialKeyAction.OPEN_STUDIO,
        )
        val toolW = 32f * density
        val sugWidth = (pillW - tools.size * toolW - 12f * density).coerceAtLeast(48f * density)

        if (setup.typingConfig.predictiveEnabled && suggestions.isNotEmpty()) {
            val count = suggestions.size.coerceAtMost(3)
            val cw = sugWidth / count
            for (i in 0 until count) {
                pillButtons.add(
                    FloatingPillButton(
                        label = suggestions[i].word,
                        suggestion = suggestions[i],
                        rect = RectF(pillLeft + 6f * density + i * cw, pillTop + 3f * density, pillLeft + 6f * density + (i + 1) * cw - 2f * density, pillBottom - 3f * density),
                    ),
                )
            }
        }
        tools.forEachIndexed { idx, (icon, act) ->
            val left = pillLeft + pillW - (tools.size - idx) * toolW - 4f * density
            pillButtons.add(
                FloatingPillButton(
                    label = icon,
                    action = act,
                    rect = RectF(left, pillTop + 3f * density, left + toolW - 2f * density, pillBottom - 3f * density),
                ),
            )
        }

        // Compact floating overlay for Emoji / Clipboard in center-bottom
        overlayEntries.clear()
        overlayPanelBounds = null
        if (layer == KeyboardLayer.EMOJI || layer == KeyboardLayer.CLIPBOARD) {
            val panelW = (w * 0.44f).coerceIn(220f * density, 380f * density)
            val panelH = 210f * density
            val pLeft = (w - panelW) * 0.5f
            val pBottom = (pillTop - 10f * density).coerceAtLeast(panelH + 10f * density)
            val pTop = pBottom - panelH
            overlayPanelBounds = RectF(pLeft, pTop, pLeft + panelW, pBottom)

            if (layer == KeyboardLayer.EMOJI) {
                val cols = 6
                val list = KeyboardLayouts.quickEmojis.take(24)
                val rows = (list.size + cols - 1) / cols
                val cw = (panelW - 16f * density) / cols
                val ch = (panelH - 44f * density) / rows
                list.forEachIndexed { idx, em ->
                    val r = idx / cols
                    val c = idx % cols
                    val l = pLeft + 8f * density + c * cw
                    val t = pTop + 8f * density + r * ch
                    overlayEntries.add(OverlayEntry(em, em, RectF(l + 2f, t + 2f, l + cw - 2f, t + ch - 2f)))
                }
            } else {
                val list = clipboardItems.take(5)
                val ch = ((panelH - 44f * density) / list.size.coerceAtLeast(1)).coerceAtMost(38f * density)
                list.forEachIndexed { idx, entry ->
                    val t = pTop + 8f * density + idx * ch
                    val label = (if (entry.pinned) "📌 " else "") + entry.text.replace('\n', ' ').take(34)
                    overlayEntries.add(OverlayEntry(label, entry.text, RectF(pLeft + 8f * density, t + 2f, pLeft + panelW - 8f * density, t + ch - 2f)))
                }
            }
            // Close button inside overlay
            overlayEntries.add(
                OverlayEntry(
                    label = "Done",
                    payload = "__CLOSE_OVERLAY__",
                    rect = RectF(pLeft + panelW * 0.3f, pBottom - 32f * density, pLeft + panelW * 0.7f, pBottom - 6f * density),
                ),
            )
        }

        // Exclude outer pad zones from Android system edge-back gesture (clamped to Android's 200dp limit per edge)
        val maxExclH = (196f * density).roundToInt()
        val exclRects = ArrayList<Rect>(2)
        listOfNotNull(leftPad, rightPad).forEach { pad ->
            val b = pad.boundingRect
            val centerY = ((b.top + b.bottom) * 0.5f).roundToInt()
            val halfH = minOf(((b.bottom - b.top) * 0.5f).roundToInt(), maxExclH / 2)
            val top = (centerY - halfH).coerceAtLeast(0)
            val bottom = (centerY + halfH).coerceAtMost(h)
            val rect = if (pad.hand == ThumbHand.LEFT) {
                Rect(0, top, (44f * density).roundToInt(), bottom)
            } else {
                Rect((w - 44f * density).roundToInt().coerceAtLeast(0), top, w, bottom)
            }
            exclRects.add(rect)
        }
        systemGestureExclusionRects = exclRects
    }

    /**
     * Populates the exact touchable [Region] for Android's [InputMethodService.Insets.TOUCHABLE_INSETS_REGION].
     * Everything outside Left Pad, Right Pad, and the compact Prediction Pill passes touches straight through!
     */
    fun computeTouchableRegion(outRegion: Region) {
        outRegion.setEmpty()
        leftPad?.boundingRect?.let { b ->
            outRegion.op(
                Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()),
                Region.Op.UNION,
            )
        }
        rightPad?.boundingRect?.let { b ->
            outRegion.op(
                Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()),
                Region.Op.UNION,
            )
        }
        suggestionPillBounds?.let { b ->
            outRegion.op(
                Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()),
                Region.Op.UNION,
            )
        }
        overlayPanelBounds?.let { b ->
            outRegion.op(
                Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()),
                Region.Op.UNION,
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val theme = setup.theme
        val cfg = setup.unfoldedConfig

        // When bottom-docked without pass-through, fill backdrop lightly
        if (!cfg.touchPassThrough || cfg.dockMode == DockMode.BOTTOM_DOCKED) {
            padBackdropPaint.color = ColorUtils.withAlpha(
                ColorUtils.parseHexColor(theme.surfaceColorHex, 0xFF0B0F1A.toInt()),
                cfg.padOpacity,
            )
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), padBackdropPaint)
        }

        leftPad?.let { drawPad(canvas, it) }
        rightPad?.let { drawPad(canvas, it) }
        drawFloatingPill(canvas)
        drawOverlayPanel(canvas)
        drawGestureTrailsAndHud(canvas)
    }

    private fun drawPad(canvas: Canvas, pad: PlacedPadLayout) {
        val theme = setup.theme
        val cfg = setup.unfoldedConfig
        val padOpacity = cfg.padOpacity.coerceIn(0.3f, 1.0f)

        val backdropColor = ColorUtils.withAlpha(
            ColorUtils.parseHexColor(theme.padBackdropHex, 0xFF101726.toInt()),
            padOpacity * 0.86f,
        )
        val keyFill = ColorUtils.withAlpha(
            ColorUtils.parseHexColor(theme.keyFillHex, 0xFF1E293B.toInt()),
            padOpacity * theme.keyOpacity,
        )
        val modFill = ColorUtils.withAlpha(
            ColorUtils.parseHexColor(theme.modifierKeyFillHex, 0xFF152033.toInt()),
            padOpacity * theme.keyOpacity,
        )
        val pressedFill = ColorUtils.parseHexColor(theme.keyPressedHex, 0xFF38BDF8.toInt())
        val accentColor = ColorUtils.parseHexColor(theme.accentColorHex, 0xFF38BDF8.toInt())
        val textColor = ColorUtils.parseHexColor(theme.textColorHex, 0xFFF8FAFC.toInt())
        val subColor = ColorUtils.parseHexColor(theme.subLabelColorHex, 0xFF94A3B8.toInt())
        val borderColor = ColorUtils.withAlpha(
            ColorUtils.parseHexColor(theme.borderColorHex, 0xFF334155.toInt()),
            padOpacity,
        )

        // Draw curved fan backdrop for radial modes, or rounded card for split grid
        padBackdropPaint.color = backdropColor
        if (cfg.style == UnfoldedStyle.SPLIT_GRID) {
            val b = pad.boundingRect
            canvas.drawRoundRect(RectF(b.left, b.top, b.right, b.bottom), 18f * density, 18f * density, padBackdropPaint)
        } else {
            val isLeft = pad.hand == ThumbHand.LEFT
            val startDeg = if (isLeft) cfg.startAngleDeg - 5f else 180f - (cfg.startAngleDeg + cfg.sweepAngleDeg) - 5f
            val sweepDeg = cfg.sweepAngleDeg + 10f
            val backR = pad.outerRadius + 10f * density
            val oval = RectF(pad.pivotX - backR, pad.pivotY - backR, pad.pivotX + backR, pad.pivotY + backR)
            arcPath.reset()
            arcPath.moveTo(pad.pivotX, pad.pivotY)
            arcPath.arcTo(oval, startDeg, sweepDeg, false)
            arcPath.close()
            canvas.drawPath(arcPath, padBackdropPaint)
        }

        // Draw tactile Move / Vertical Anchor Drag Handle pill cleanly below the thumb cluster
        val handle = pad.dragHandleRect
        val handleRect = RectF(handle.left, handle.top, handle.right, handle.bottom)
        val handleR = handleRect.height() * 0.5f
        keyFillPaint.color = if (draggingAnchor) accentColor else ColorUtils.withAlpha(accentColor, 0.22f)
        canvas.drawRoundRect(handleRect, handleR, handleR, keyFillPaint)
        borderPaint.color = accentColor
        borderPaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(handleRect, handleR, handleR, borderPaint)
        textPaint.color = if (draggingAnchor) 0xFF06101C.toInt() else accentColor
        textPaint.textSize = 11f * density
        textPaint.typeface = Typeface.DEFAULT_BOLD
        val handleBase = handleRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText("⇕ Move", handleRect.centerX(), handleBase, textPaint)

        borderPaint.color = borderColor
        borderPaint.strokeWidth = theme.borderWidthDp * density

        val pressedIds = activePointers.values
            .filter { it.mode == PointerMode.KEY && !it.gestureUpgraded }
            .mapNotNull { it.key?.spec?.id }
            .toSet()

        val cornerR = cfg.keyCornerRadiusDp * density
        for (placed in pad.keys) {
            val isPressed = placed.spec.id in pressedIds
            val isShiftActive = placed.spec.specialAction == SpecialKeyAction.SHIFT && (shifted || capsLocked)
            val customFill = placed.override?.customFillHex?.let {
                ColorUtils.withAlpha(ColorUtils.parseHexColor(it, keyFill), padOpacity)
            }

            keyFillPaint.color = when {
                isPressed -> pressedFill
                isShiftActive -> ColorUtils.withAlpha(accentColor, 0.42f)
                customFill != null -> customFill
                placed.spec.isModifier -> modFill
                else -> keyFill
            }

            if (placed.isArcTile) {
                buildAnnularSectorPath(placed, arcPath)
                canvas.drawPath(arcPath, keyFillPaint)
                if (theme.borderWidthDp > 0.05f) {
                    canvas.drawPath(arcPath, borderPaint)
                }
            } else {
                val r = RectF(placed.rect.left, placed.rect.top, placed.rect.right, placed.rect.bottom)
                canvas.drawRoundRect(r, cornerR, cornerR, keyFillPaint)
                if (theme.borderWidthDp > 0.05f) {
                    canvas.drawRoundRect(r, cornerR, cornerR, borderPaint)
                }
            }

            val label = placed.override?.customLabel ?: when {
                placed.spec.specialAction == SpecialKeyAction.SHIFT && capsLocked -> "⇪"
                else -> placed.spec.label
            }
            val keyTextColor = placed.override?.customTextHex?.let { ColorUtils.parseHexColor(it, textColor) }
                ?: if (isPressed) 0xFF06101C.toInt() else textColor

            textPaint.color = keyTextColor
            textPaint.textSize = (if (placed.spec.isModifier) cfg.fontSizeSp * 0.85f else cfg.fontSizeSp) * density
            textPaint.typeface = if (placed.spec.isModifier) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val baseline = placed.centerY - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(label, placed.centerX, baseline, textPaint)

            val sub = placed.override?.customSubLabel ?: placed.spec.subLabel
            if (sub.isNotEmpty() && !placed.spec.isModifier) {
                subTextPaint.color = subColor
                subTextPaint.textSize = (cfg.fontSizeSp * 0.50f).coerceIn(7.5f, 11f) * density
                canvas.drawText(sub, placed.centerX, placed.centerY - 11f * density, subTextPaint)
            }
        }

        // Draw Dedicated Thumb Gesture Hub
        pad.gestureHub?.let { hub ->
            val hubActive = activePointers.values.any { it.mode == PointerMode.GESTURE_HUB && it.hand == pad.hand }
            hubPaint.color = if (hubActive) accentColor else ColorUtils.withAlpha(accentColor, 0.22f)
            canvas.drawCircle(hub.centerX, hub.centerY, hub.radius, hubPaint)

            borderPaint.color = accentColor
            borderPaint.strokeWidth = 1.6f * density
            canvas.drawCircle(hub.centerX, hub.centerY, hub.radius, borderPaint)

            textPaint.color = if (hubActive) 0xFF06101C.toInt() else accentColor
            textPaint.textSize = 11.5f * density
            textPaint.typeface = Typeface.DEFAULT_BOLD
            val label = if (pad.hand == ThumbHand.LEFT) "✦ L" else "R ✦"
            val baseline = hub.centerY - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(label, hub.centerX, baseline, textPaint)
        }
    }

    private fun buildAnnularSectorPath(key: PlacedRadialKey, out: Path) {
        out.reset()
        val ox = (key.override?.offsetXDp ?: 0f) * density
        val oy = (key.override?.offsetYDp ?: 0f) * density
        val px = key.pivotX + ox
        val py = key.pivotY + oy
        val rOut = key.outerRadius * (key.override?.heightScale ?: 1f)
        val rIn = key.innerRadius
        val sweep = key.endAngleDeg - key.startAngleDeg

        val outerOval = RectF(px - rOut, py - rOut, px + rOut, py + rOut)
        val innerOval = RectF(px - rIn, py - rIn, px + rIn, py + rIn)

        val startRad = Math.toRadians(key.startAngleDeg.toDouble())
        out.moveTo(px + (rOut * cos(startRad)).toFloat(), py + (rOut * sin(startRad)).toFloat())
        out.arcTo(outerOval, key.startAngleDeg, sweep, false)
        out.arcTo(innerOval, key.endAngleDeg, -sweep, false)
        out.close()
    }

    private fun drawFloatingPill(canvas: Canvas) {
        val pill = suggestionPillBounds ?: return
        val theme = setup.theme
        val bgColor = ColorUtils.withAlpha(ColorUtils.parseHexColor(theme.suggestionBarHex, 0xFF0F172A.toInt()), 0.94f)
        val accent = ColorUtils.parseHexColor(theme.accentColorHex, 0xFF38BDF8.toInt())
        val textCol = ColorUtils.parseHexColor(theme.textColorHex, 0xFFF8FAFC.toInt())
        val borderCol = ColorUtils.parseHexColor(theme.borderColorHex, 0xFF334155.toInt())

        hudBgPaint.color = bgColor
        val r = pill.height() * 0.5f
        canvas.drawRoundRect(pill, r, r, hudBgPaint)
        borderPaint.color = borderCol
        borderPaint.strokeWidth = 1f * density
        canvas.drawRoundRect(pill, r, r, borderPaint)

        for (btn in pillButtons) {
            val isAuto = btn.suggestion?.isAutoCommit == true
            if (isAuto) {
                keyFillPaint.color = ColorUtils.withAlpha(accent, 0.24f)
                canvas.drawRoundRect(btn.rect, 10f * density, 10f * density, keyFillPaint)
            }
            textPaint.color = if (isAuto) accent else textCol
            textPaint.textSize = if (btn.suggestion != null) 13f * density else 14f * density
            textPaint.typeface = if (isAuto) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val base = btn.rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(btn.label, btn.rect.centerX(), base, textPaint)
        }
    }

    private fun drawOverlayPanel(canvas: Canvas) {
        val panel = overlayPanelBounds ?: return
        val theme = setup.theme
        val bg = ColorUtils.withAlpha(ColorUtils.parseHexColor(theme.surfaceColorHex, 0xFF0B0F1A.toInt()), 0.96f)
        val keyBg = ColorUtils.parseHexColor(theme.keyFillHex, 0xFF1E293B.toInt())
        val accent = ColorUtils.parseHexColor(theme.accentColorHex, 0xFF38BDF8.toInt())
        val textCol = ColorUtils.parseHexColor(theme.textColorHex, 0xFFF8FAFC.toInt())

        hudBgPaint.color = bg
        canvas.drawRoundRect(panel, 16f * density, 16f * density, hudBgPaint)
        borderPaint.color = accent
        borderPaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(panel, 16f * density, 16f * density, borderPaint)

        for (item in overlayEntries) {
            val isClose = item.payload == "__CLOSE_OVERLAY__"
            keyFillPaint.color = if (isClose) ColorUtils.withAlpha(accent, 0.28f) else keyBg
            canvas.drawRoundRect(item.rect, 8f * density, 8f * density, keyFillPaint)
            textPaint.color = if (isClose) accent else textCol
            textPaint.textSize = when {
                isClose -> 13f * density
                layer == KeyboardLayer.EMOJI -> 20f * density
                else -> 12f * density
            }
            textPaint.typeface = if (isClose) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val base = item.rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(item.label, item.rect.centerX(), base, textPaint)
        }
    }

    private fun drawGestureTrailsAndHud(canvas: Canvas) {
        val theme = setup.theme
        val trailColor = ColorUtils.parseHexColor(theme.gestureTrailHex, 0xFF22D3EE.toInt())
        val textColor = ColorUtils.parseHexColor(theme.textColorHex, 0xFFF8FAFC.toInt())

        if (setup.gestures.showGestureTrail) {
            for (trail in activeTrails.values) {
                if (trail.points.size >= 2) {
                    trailPath.reset()
                    trailPath.moveTo(trail.points.first().x, trail.points.first().y)
                    for (i in 1 until trail.points.size) {
                        trailPath.lineTo(trail.points[i].x, trail.points[i].y)
                    }
                    // Soft glow + bright core stroke
                    trailPaint.color = ColorUtils.withAlpha(trailColor, 0.30f)
                    trailPaint.strokeWidth = 11f * density
                    canvas.drawPath(trailPath, trailPaint)

                    trailPaint.color = trailColor
                    trailPaint.strokeWidth = 4f * density
                    canvas.drawPath(trailPath, trailPaint)
                }

                // Live Gesture HUD badge above center
                val detected = trail.detectedGesture
                if (detected != null) {
                    val handTag = if (trail.hand == ThumbHand.LEFT) "L" else "R"
                    val label = trail.matchedBinding?.let { "$handTag · ${it.name}" }
                        ?: "$handTag · ${detected.name.replace('_', ' ')} (unbound)"
                    val hudW = (label.length * 8.5f * density + 28f * density).coerceIn(140f * density, width * 0.7f)
                    val hudH = 34f * density
                    val hudY = if (trail.hand == ThumbHand.LEFT) 22f * density else 62f * density
                    val hudRect = RectF((width - hudW) * 0.5f, hudY, (width + hudW) * 0.5f, hudY + hudH)

                    hudBgPaint.color = 0xE60B1120.toInt()
                    canvas.drawRoundRect(hudRect, 17f * density, 17f * density, hudBgPaint)
                    borderPaint.color = trailColor
                    borderPaint.strokeWidth = 1.4f * density
                    canvas.drawRoundRect(hudRect, 17f * density, 17f * density, borderPaint)

                    textPaint.color = if (trail.matchedBinding != null) trailColor else textColor
                    textPaint.textSize = 13f * density
                    textPaint.typeface = Typeface.DEFAULT_BOLD
                    val base = hudRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
                    canvas.drawText(label, hudRect.centerX(), base, textPaint)
                }
            }
        }

        if (draggingAnchor) {
            val pct = (setup.unfoldedConfig.verticalAnchorRatio * 100).roundToInt()
            val text = "Thumb Height: $pct%"
            val r = RectF(width * 0.5f - 85f * density, 18f * density, width * 0.5f + 85f * density, 50f * density)
            hudBgPaint.color = 0xE60B1120.toInt()
            canvas.drawRoundRect(r, 16f * density, 16f * density, hudBgPaint)
            textPaint.color = trailColor
            textPaint.textSize = 13f * density
            textPaint.typeface = Typeface.DEFAULT_BOLD
            val base = r.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(text, r.centerX(), base, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val actionIndex = event.actionIndex
        val pointerId = event.getPointerId(actionIndex)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = event.getX(actionIndex)
                val y = event.getY(actionIndex)
                return handlePointerDown(pointerId, x, y)
            }

            MotionEvent.ACTION_MOVE -> {
                var dirty = false
                for (i in 0 until event.pointerCount) {
                    val pid = event.getPointerId(i)
                    val session = activePointers[pid] ?: continue
                    val x = event.getX(i)
                    val y = event.getY(i)
                    session.currentX = x
                    session.currentY = y

                    when (session.mode) {
                        PointerMode.ANCHOR_DRAG -> {
                            val deltaRatio = (y - session.startY) / height.coerceAtLeast(1).toFloat()
                            val newRatio = (dragStartAnchorRatio + deltaRatio).coerceIn(0.25f, 0.85f)
                            callbacks.onVerticalAnchorChanged(newRatio)
                            dirty = true
                        }
                        PointerMode.GESTURE_HUB -> {
                            val trail = gestureEngine.onGestureMove(session.hand, x, y, setup.gestures, density)
                            if (trail != null) activeTrails[session.hand] = trail
                            dirty = true
                        }
                        PointerMode.KEY -> {
                            val moved = hypot(x - session.startX, y - session.startY)
                            if (moved > 18f * density) {
                                session.longPressCallback?.let { handler.removeCallbacks(it) }
                            }
                            if (setup.gestures.enableSwipeAcrossPad && !session.gestureUpgraded && moved >= setup.gestures.swipeThresholdDp * density * 0.65f) {
                                session.gestureUpgraded = true
                                gestureEngine.onGestureStart(session.hand, session.startX, session.startY, fromHub = false)
                            }
                            if (session.gestureUpgraded) {
                                val trail = gestureEngine.onGestureMove(session.hand, x, y, setup.gestures, density)
                                if (trail != null) activeTrails[session.hand] = trail
                                dirty = true
                            }
                        }
                        else -> Unit
                    }
                }
                if (dirty) invalidate()
                return activePointers.isNotEmpty()
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val x = event.getX(actionIndex)
                val y = event.getY(actionIndex)
                handlePointerUp(pointerId, x, y, cancelled = false)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                for (pid in activePointers.keys.toList()) {
                    handlePointerUp(pid, 0f, 0f, cancelled = true)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handlePointerDown(pointerId: Int, x: Float, y: Float): Boolean {
        // 1. Floating overlay panel (Emoji / Clipboard)
        overlayPanelBounds?.takeIf { it.contains(x, y) }?.let {
            overlayEntries.firstOrNull { e -> e.rect.contains(x, y) }?.let { item ->
                if (item.payload == "__CLOSE_OVERLAY__") {
                    callbacks.onSpecialAction(SpecialKeyAction.LAYER_ALPHA)
                } else {
                    callbacks.onCommitRawText(item.payload)
                }
            }
            return true
        }

        // 2. Floating prediction / control pill
        suggestionPillBounds?.takeIf { it.contains(x, y) }?.let {
            pillButtons.firstOrNull { b -> b.rect.contains(x, y) }?.let { btn ->
                btn.suggestion?.let { callbacks.onSuggestionSelected(it) }
                btn.action?.let { callbacks.onSpecialAction(it) }
            }
            return true
        }

        val pads = listOfNotNull(leftPad, rightPad)

        // 3. Tactile Move / Vertical Anchor drag handle pills
        for (pad in pads) {
            // Generous touch slop around the drag handle so thumbs grab it on the first try
            val hr = pad.dragHandleRect
            val slop = 10f * density
            if (x >= hr.left - slop && x <= hr.right + slop && y >= hr.top - slop && y <= hr.bottom + slop) {
                draggingAnchor = true
                dragStartAnchorRatio = setup.unfoldedConfig.verticalAnchorRatio
                activePointers[pointerId] = PointerSession(
                    pointerId = pointerId,
                    hand = pad.hand,
                    mode = PointerMode.ANCHOR_DRAG,
                    startX = x,
                    startY = y,
                    currentX = x,
                    currentY = y,
                )
                invalidate()
                return true
            }
        }

        // 4. Dedicated Thumb Gesture Hubs
        for (pad in pads) {
            val hub = pad.gestureHub ?: continue
            if (hub.contains(x, y)) {
                gestureEngine.onGestureStart(pad.hand, x, y, fromHub = true)
                activeTrails[pad.hand] = GestureTrailState(pad.hand, listOf(Point2D(x, y)), null, null)
                activePointers[pointerId] = PointerSession(
                    pointerId = pointerId,
                    hand = pad.hand,
                    mode = PointerMode.GESTURE_HUB,
                    startX = x,
                    startY = y,
                    currentX = x,
                    currentY = y,
                )
                invalidate()
                return true
            }
        }

        // 5. Radial / Split keys (hit-test reverse order so thumb cluster / overrides take priority)
        for (pad in pads) {
            val hit = pad.keys.asReversed().firstOrNull { it.hitTest(x, y) }
            if (hit != null) {
                val lpRunnable = Runnable {
                    val session = activePointers[pointerId] ?: return@Runnable
                    if (!session.gestureUpgraded) {
                        session.longPressFired = true
                        callbacks.onKeyLongPress(hit.spec, hit.override)
                    }
                }
                handler.postDelayed(lpRunnable, 420L)
                activePointers[pointerId] = PointerSession(
                    pointerId = pointerId,
                    hand = pad.hand,
                    mode = PointerMode.KEY,
                    startX = x,
                    startY = y,
                    currentX = x,
                    currentY = y,
                    key = hit,
                    longPressCallback = lpRunnable,
                )
                invalidate()
                return true
            }
        }

        return false
    }

    private fun handlePointerUp(pointerId: Int, x: Float, y: Float, cancelled: Boolean) {
        val session = activePointers.remove(pointerId) ?: return
        session.longPressCallback?.let { handler.removeCallbacks(it) }

        when (session.mode) {
            PointerMode.ANCHOR_DRAG -> {
                draggingAnchor = false
                callbacks.onTouchableRegionChanged()
            }
            PointerMode.GESTURE_HUB -> {
                activeTrails.remove(session.hand)
                if (cancelled) {
                    gestureEngine.cancel(session.hand)
                } else {
                    gestureEngine.onGestureEnd(session.hand, x, y, setup.gestures, density)?.let {
                        callbacks.onThumbGestureResolved(it)
                    }
                }
            }
            PointerMode.KEY -> {
                if (session.gestureUpgraded) {
                    activeTrails.remove(session.hand)
                    if (cancelled) {
                        gestureEngine.cancel(session.hand)
                    } else {
                        gestureEngine.onGestureEnd(session.hand, x, y, setup.gestures, density)?.let {
                            callbacks.onThumbGestureResolved(it)
                        }
                    }
                } else if (!cancelled && !session.longPressFired && session.key != null) {
                    callbacks.onKeyTap(session.key.spec, session.key.override)
                }
            }
            else -> Unit
        }
        invalidate()
    }
}
