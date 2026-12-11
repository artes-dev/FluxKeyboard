package com.flux.foldakey.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.flux.foldakey.ime.ColorUtils
import com.flux.foldakey.ime.KeyboardLayer
import com.flux.foldakey.ime.KeyboardLayouts
import com.flux.foldakey.ime.PlacedRadialKey
import com.flux.foldakey.ime.RadialGeometry
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.PostureMode
import com.flux.foldakey.model.UnfoldedStyle
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interactive live keyboard preview used inside the Visual Layout Customizer and Theme Studio.
 * Tapping any key selects it for per-key customization (label, X/Y nudge, scale, color, custom actions).
 */
@Composable
fun LiveKeyboardPreview(
    setup: FluxSetup,
    posture: PostureMode,
    selectedKeyId: String? = null,
    onSelectKey: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val theme = setup.theme
    val surfaceColor = Color(ColorUtils.parseHexColor(theme.surfaceColorHex, 0xFF0B0F1A.toInt()))
    val backdropColor = Color(ColorUtils.parseHexColor(theme.padBackdropHex, 0xFF101726.toInt()))
    val keyFill = Color(ColorUtils.parseHexColor(theme.keyFillHex, 0xFF1E293B.toInt()))
    val modFill = Color(ColorUtils.parseHexColor(theme.modifierKeyFillHex, 0xFF152033.toInt()))
    val accent = Color(ColorUtils.parseHexColor(theme.accentColorHex, 0xFF38BDF8.toInt()))
    val borderCol = Color(ColorUtils.parseHexColor(theme.borderColorHex, 0xFF334155.toInt()))
    val textInt = ColorUtils.parseHexColor(theme.textColorHex, 0xFFF8FAFC.toInt())
    val subInt = ColorUtils.parseHexColor(theme.subLabelColorHex, 0xFF94A3B8.toInt())

    val previewHeight = if (posture == PostureMode.UNFOLDED) 280.dp else 218.dp
    val hitMap = remember { mutableListOf<Pair<String, Rect>>() }
    val radialHitKeys = remember { mutableListOf<PlacedRadialKey>() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(previewHeight)
            .clip(RoundedCornerShape(16.dp))
            .background(if (posture == PostureMode.UNFOLDED && setup.unfoldedConfig.touchPassThrough) Color(0xFF080C15) else surfaceColor)
            .border(1.dp, Color(0xFF334155), RoundedCornerShape(16.dp)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(previewHeight)
                .pointerInput(setup, posture) {
                    detectTapGestures { offset ->
                        if (onSelectKey == null) return@detectTapGestures
                        if (posture == PostureMode.UNFOLDED) {
                            val hit = radialHitKeys.asReversed().firstOrNull { it.hitTest(offset.x, offset.y) }
                            if (hit != null) onSelectKey(hit.spec.id)
                        } else {
                            val hit = hitMap.asReversed().firstOrNull { it.second.contains(offset) }
                            if (hit != null) onSelectKey(hit.first)
                        }
                    }
                },
        ) {
            hitMap.clear()
            radialHitKeys.clear()

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
            }

            if (posture == PostureMode.UNFOLDED) {
                // Draw subtle simulated underlying app lines in the transparent center gap
                if (setup.unfoldedConfig.touchPassThrough) {
                    val centerW = size.width * 0.34f
                    val centerL = (size.width - centerW) * 0.5f
                    for (lineIdx in 0..5) {
                        val ly = 28f + lineIdx * 28f
                        val lw = centerW * (if (lineIdx % 2 == 0) 0.92f else 0.72f)
                        drawRoundRect(
                            color = Color(0x2864748B),
                            topLeft = Offset(centerL, ly),
                            size = Size(lw, 10f),
                            cornerRadius = CornerRadius(5f, 5f),
                        )
                    }
                    textPaint.color = 0x8094A3B8.toInt()
                    textPaint.textSize = 10f * density
                    drawContext.canvas.nativeCanvas.drawText(
                        "PASS-THROUGH APP AREA",
                        size.width * 0.5f,
                        size.height * 0.5f,
                        textPaint,
                    )
                }

                // Scale preview density slightly so full radial pads look crisp inside the card
                val previewDensity = density * 0.52f
                val leftPad = RadialGeometry.computePadLayout(
                    KeyboardLayouts.radialLeftPad(KeyboardLayer.ALPHA, false),
                    setup.unfoldedConfig,
                    size.width,
                    size.height,
                    previewDensity,
                )
                val rightPad = RadialGeometry.computePadLayout(
                    KeyboardLayouts.radialRightPad(KeyboardLayer.ALPHA, false),
                    setup.unfoldedConfig,
                    size.width,
                    size.height,
                    previewDensity,
                )

                listOf(leftPad, rightPad).forEach { pad ->
                    val b = pad.boundingRect
                    if (setup.unfoldedConfig.style == UnfoldedStyle.SPLIT_GRID) {
                        drawRoundRect(
                            color = backdropColor.copy(alpha = setup.unfoldedConfig.padOpacity * 0.85f),
                            topLeft = Offset(b.left, b.top),
                            size = Size(b.width, b.height),
                            cornerRadius = CornerRadius(12f, 12f),
                        )
                    }

                    for (k in pad.keys) {
                        radialHitKeys.add(k)
                        val isSelected = k.spec.id == selectedKeyId
                        val fill = k.override?.customFillHex?.let { Color(ColorUtils.parseHexColor(it, 0xFF1E293B.toInt())) }
                            ?: if (k.spec.isModifier) modFill else keyFill
                        val effectiveFill = fill.copy(alpha = setup.unfoldedConfig.padOpacity * theme.keyOpacity)

                        if (k.isArcTile) {
                            val path = Path().apply {
                                val ox = (k.override?.offsetXDp ?: 0f) * previewDensity
                                val oy = (k.override?.offsetYDp ?: 0f) * previewDensity
                                val px = k.pivotX + ox
                                val py = k.pivotY + oy
                                val rOut = k.outerRadius * (k.override?.heightScale ?: 1f)
                                val rIn = k.innerRadius
                                val sweep = k.endAngleDeg - k.startAngleDeg
                                val sr = Math.toRadians(k.startAngleDeg.toDouble())
                                moveTo(px + (rOut * cos(sr)).toFloat(), py + (rOut * sin(sr)).toFloat())
                                arcTo(Rect(px - rOut, py - rOut, px + rOut, py + rOut), k.startAngleDeg, sweep, false)
                                arcTo(Rect(px - rIn, py - rIn, px + rIn, py + rIn), k.endAngleDeg, -sweep, false)
                                close()
                            }
                            drawPath(path, color = effectiveFill)
                            drawPath(
                                path,
                                color = if (isSelected) accent else borderCol,
                                style = Stroke(width = if (isSelected) 2.5f * density else (theme.borderWidthDp * 0.8f * density).coerceAtLeast(1f)),
                            )
                        } else {
                            val cr = setup.unfoldedConfig.keyCornerRadiusDp * previewDensity
                            drawRoundRect(
                                color = effectiveFill,
                                topLeft = Offset(k.rect.left, k.rect.top),
                                size = Size(k.rect.width, k.rect.height),
                                cornerRadius = CornerRadius(cr, cr),
                            )
                            drawRoundRect(
                                color = if (isSelected) accent else borderCol,
                                topLeft = Offset(k.rect.left, k.rect.top),
                                size = Size(k.rect.width, k.rect.height),
                                cornerRadius = CornerRadius(cr, cr),
                                style = Stroke(width = if (isSelected) 2.5f * density else 1f),
                            )
                        }

                        val lbl = k.override?.customLabel ?: k.spec.label
                        textPaint.color = k.override?.customTextHex?.let { ColorUtils.parseHexColor(it, textInt) } ?: textInt
                        textPaint.textSize = (setup.unfoldedConfig.fontSizeSp * 0.60f).coerceIn(8f, 13f) * density
                        val baseline = k.centerY - (textPaint.descent() + textPaint.ascent()) * 0.5f
                        drawContext.canvas.nativeCanvas.drawText(lbl, k.centerX, baseline, textPaint)
                    }

                    pad.gestureHub?.let { hub ->
                        drawCircle(
                            color = accent.copy(alpha = 0.25f),
                            radius = hub.radius,
                            center = Offset(hub.centerX, hub.centerY),
                        )
                        drawCircle(
                            color = accent,
                            radius = hub.radius,
                            center = Offset(hub.centerX, hub.centerY),
                            style = Stroke(width = 1.5f * density),
                        )
                        textPaint.color = ColorUtils.parseHexColor(theme.accentColorHex, 0xFF38BDF8.toInt())
                        textPaint.textSize = 8.5f * density
                        val hubLbl = if (pad.hand == com.flux.foldakey.model.ThumbHand.LEFT) "✦L" else "R✦"
                        val hBase = hub.centerY - (textPaint.descent() + textPaint.ascent()) * 0.5f
                        drawContext.canvas.nativeCanvas.drawText(hubLbl, hub.centerX, hBase, textPaint)
                    }

                    // Show accessible Move handle pill in preview too
                    val hr = pad.dragHandleRect
                    val hCr = hr.height * 0.5f
                    drawRoundRect(
                        color = accent.copy(alpha = 0.22f),
                        topLeft = Offset(hr.left, hr.top),
                        size = Size(hr.width, hr.height),
                        cornerRadius = CornerRadius(hCr, hCr),
                    )
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(hr.left, hr.top),
                        size = Size(hr.width, hr.height),
                        cornerRadius = CornerRadius(hCr, hCr),
                        style = Stroke(width = 1f * density),
                    )
                    textPaint.color = ColorUtils.parseHexColor(theme.accentColorHex, 0xFF38BDF8.toInt())
                    textPaint.textSize = 8f * density
                    val mBase = hr.centerY - (textPaint.descent() + textPaint.ascent()) * 0.5f
                    drawContext.canvas.nativeCanvas.drawText("⇕ Move", hr.centerX, mBase, textPaint)
                }
            } else {
                // Folded keyboard live preview
                val cfg = setup.foldedConfig
                val rows = KeyboardLayouts.foldedRows(KeyboardLayer.ALPHA, cfg.showNumberRow, false)
                val barH = 22f * density
                drawRect(
                    color = Color(ColorUtils.parseHexColor(theme.suggestionBarHex, 0xFF0F172A.toInt())),
                    topLeft = Offset.Zero,
                    size = Size(size.width, barH),
                )
                textPaint.color = ColorUtils.parseHexColor(theme.accentColorHex, 0xFF38BDF8.toInt())
                textPaint.textSize = 10.5f * density
                drawContext.canvas.nativeCanvas.drawText("flux    ·    foldable    ·    keyboard", size.width * 0.5f, barH * 0.68f, textPaint)

                val previewScale = 0.64f
                val sidePad = cfg.sidePaddingDp * density * previewScale
                val gapX = cfg.horizontalGapDp * density * previewScale
                val gapY = cfg.verticalGapDp * density * previewScale
                val availH = size.height - barH - 8f * density
                val keyH = ((availH - gapY * (rows.size - 1)) / rows.size).coerceAtLeast(18f * density)
                val cr = cfg.cornerRadiusDp * density * previewScale

                rows.forEachIndexed { rIdx, row ->
                    val totalW = row.sumOf { (cfg.keyOverrides[it.id]?.widthScale ?: 1f).toDouble() * it.weight.toDouble() }.toFloat()
                    val rowAvailW = size.width - sidePad * 2 - gapX * (row.size - 1)
                    val inset = if (row.size == 9) rowAvailW * 0.045f else 0f
                    val rowW = rowAvailW - inset * 2
                    val top = barH + 4f * density + rIdx * (keyH + gapY)
                    var x = sidePad + inset

                    for (spec in row) {
                        val ov = cfg.keyOverrides[spec.id]
                        val kw = rowW * ((spec.weight * (ov?.widthScale ?: 1f)) / totalW)
                        val kh = keyH * (ov?.heightScale ?: 1f)
                        val ox = (ov?.offsetXDp ?: 0f) * density * previewScale
                        val oy = (ov?.offsetYDp ?: 0f) * density * previewScale
                        val rect = Rect(x + ox, top + (keyH - kh) * 0.5f + oy, x + kw + ox, top + (keyH + kh) * 0.5f + oy)
                        hitMap.add(spec.id to rect)

                        val isSelected = spec.id == selectedKeyId
                        val fill = ov?.customFillHex?.let { Color(ColorUtils.parseHexColor(it, 0xFF1E293B.toInt())) }
                            ?: if (spec.isModifier) modFill else keyFill
                        drawRoundRect(
                            color = fill.copy(alpha = theme.keyOpacity),
                            topLeft = rect.topLeft,
                            size = rect.size,
                            cornerRadius = CornerRadius(cr, cr),
                        )
                        drawRoundRect(
                            color = if (isSelected) accent else borderCol,
                            topLeft = rect.topLeft,
                            size = rect.size,
                            cornerRadius = CornerRadius(cr, cr),
                            style = Stroke(width = if (isSelected) 2.2f * density else (theme.borderWidthDp * 0.7f * density).coerceAtLeast(0.6f)),
                        )

                        val lbl = ov?.customLabel ?: spec.label
                        textPaint.color = ov?.customTextHex?.let { ColorUtils.parseHexColor(it, textInt) } ?: textInt
                        textPaint.textSize = (cfg.fontSizeSp * 0.62f).coerceIn(8f, 13f) * density
                        val base = rect.center.y - (textPaint.descent() + textPaint.ascent()) * 0.5f
                        drawContext.canvas.nativeCanvas.drawText(lbl, rect.center.x, base, textPaint)

                        if (cfg.showSubLabels && spec.subLabel.isNotEmpty() && !spec.isModifier) {
                            subPaint.color = subInt
                            subPaint.textSize = 7f * density
                            drawContext.canvas.nativeCanvas.drawText(
                                ov?.customSubLabel ?: spec.subLabel,
                                rect.right - 5f * density,
                                rect.top + 8f * density,
                                subPaint,
                            )
                        }
                        x += kw + gapX
                    }
                }
            }
        }
    }
}
