package com.flux.foldakey.ime

import com.flux.foldakey.model.KeyOverride
import com.flux.foldakey.model.ThumbHand
import com.flux.foldakey.model.UnfoldedLayoutConfig
import com.flux.foldakey.model.UnfoldedStyle
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class Point2D(val x: Float, val y: Float)

data class RectBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun contains(x: Float, y: Float): Boolean =
        x >= left && x <= right && y >= top && y <= bottom
}

data class PlacedRadialKey(
    val spec: KeySpec,
    val override: KeyOverride?,
    val hand: ThumbHand,
    val isArcTile: Boolean,
    // Polar coordinates (used for RADIAL_ARC rendering & polar hit-testing)
    val pivotX: Float,
    val pivotY: Float,
    val innerRadius: Float,
    val outerRadius: Float,
    val startAngleDeg: Float,
    val endAngleDeg: Float,
    // Cartesian center & bounding box (used for RADIAL_PILLS, SPLIT_GRID, label placement, and overrides)
    val centerX: Float,
    val centerY: Float,
    val rect: RectBounds,
) {
    fun hitTest(x: Float, y: Float): Boolean {
        if (!isArcTile) {
            return rect.contains(x, y)
        }
        val dx = x - (pivotX + (override?.offsetXDp ?: 0f))
        val dy = y - (pivotY + (override?.offsetYDp ?: 0f))
        val dist = hypot(dx, dy)
        if (dist < innerRadius || dist > outerRadius) return false
        val angle = normalizeAngleDeg(Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat())
        return isAngleBetween(angle, startAngleDeg, endAngleDeg)
    }

    companion object {
        fun normalizeAngleDeg(deg: Float): Float {
            var a = deg % 360f
            if (a < -180f) a += 360f
            if (a > 180f) a -= 360f
            return a
        }

        fun isAngleBetween(angleDeg: Float, startDeg: Float, endDeg: Float): Boolean {
            // Unwrap angles cleanly into [0, 360)
            fun to360(a: Float): Float {
                var r = a % 360f
                if (r < 0f) r += 360f
                return r
            }
            val a = to360(angleDeg)
            val s = to360(startDeg)
            val e = to360(endDeg)
            return if (s <= e) {
                a in s..e
            } else {
                a >= s || a <= e
            }
        }
    }
}

data class PlacedGestureHub(
    val hand: ThumbHand,
    val centerX: Float,
    val centerY: Float,
    val radius: Float,
) {
    fun contains(x: Float, y: Float): Boolean =
        hypot(x - centerX, y - centerY) <= radius
}

data class PlacedPadLayout(
    val hand: ThumbHand,
    val pivotX: Float,
    val pivotY: Float,
    val outerRadius: Float,
    val keys: List<PlacedRadialKey>,
    val gestureHub: PlacedGestureHub?,
    val dragHandleRect: RectBounds,
    val boundingRect: RectBounds,
)

/**
 * Pure Kotlin geometric layout calculator for Flux Unfolded Radial Thumb-Arc Pads
 * and Split Ergonomic Grids. Completely unit-testable on the JVM.
 */
object RadialGeometry {

    fun computePadLayout(
        pad: RadialPadDefinition,
        config: UnfoldedLayoutConfig,
        surfaceWidthPx: Float,
        surfaceHeightPx: Float,
        density: Float,
    ): PlacedPadLayout {
        val scale = config.padScale.coerceIn(0.7f, 1.35f)
        val dp = density * scale

        val isLeft = pad.hand == ThumbHand.LEFT
        val pivotInsetPx = config.pivotInsetDp * dp
        val pivotX = if (isLeft) -pivotInsetPx else surfaceWidthPx + pivotInsetPx

        val keys = ArrayList<PlacedRadialKey>(26)

        val innerR = config.innerRadiusDp * dp
        val ringThickness = config.ringThicknessDp * dp
        val ringGap = config.ringGapDp * dp
        val rawOuterR = innerR + pad.rings.size * ringThickness + (pad.rings.size - 1) * ringGap

        // Clamp radial size cleanly to both screen half-width and vertical height
        val maxAllowedOuterW = (surfaceWidthPx * 0.45f + pivotInsetPx).coerceAtLeast(96f * density)
        val maxAllowedOuterH = (surfaceHeightPx * 0.56f).coerceAtLeast(96f * density)
        val maxAllowedOuter = min(maxAllowedOuterW, maxAllowedOuterH)
        val radialClamp = if (rawOuterR > maxAllowedOuter) maxAllowedOuter / rawOuterR else 1f

        val effInnerR = innerR * radialClamp
        val effThickness = ringThickness * radialClamp
        val effGap = ringGap * radialClamp
        val effOuterR = effInnerR + pad.rings.size * effThickness + (pad.rings.size - 1) * effGap

        val startDeg = config.startAngleDeg.coerceIn(-86f, -20f)
        val sweepDeg = config.sweepAngleDeg.coerceIn(66f, 118f)
        val angGap = config.angularGapDeg.coerceIn(0.6f, 8.0f)

        // Precompute vertical extent above & below pivot so the entire pad (arc + thumb cluster + drag handle)
        // never clips outside the surface or overlaps itself.
        val endDeg = startDeg + sweepDeg
        val topReach = effOuterR * max(0f, -min(sin(Math.toRadians(startDeg.toDouble())).toFloat(), sin(Math.toRadians(endDeg.toDouble())).toFloat()))
            .coerceAtLeast(if (startDeg < -90f && endDeg > -90f) 1f else 0.75f)
        val bottomArcReach = effOuterR * max(0f, max(sin(Math.toRadians(startDeg.toDouble())).toFloat(), sin(Math.toRadians(endDeg.toDouble())).toFloat()))
        val clusterKeyH = (34f * dp * radialClamp).coerceIn(24f * density, 42f * density)
        val handleH = (24f * density * radialClamp).coerceIn(18f * density, 28f * density)
        val belowPivotExtent = max(bottomArcReach, effInnerR * 0.34f) + 12f * density + clusterKeyH + 10f * density + handleH

        val anchorRatio = config.verticalAnchorRatio.coerceIn(0.24f, 0.88f)
        val rawPivotY = surfaceHeightPx * anchorRatio
        val minPivotY = (topReach + 10f * density).coerceAtMost(surfaceHeightPx * 0.65f)
        val maxPivotY = (surfaceHeightPx - belowPivotExtent - 8f * density).coerceAtLeast(minPivotY)
        val pivotY = rawPivotY.coerceIn(minPivotY, maxPivotY)

        // Track actual lowest Y of radial arc keys & hub so thumb cluster is guaranteed strictly below them
        var fanLowestY = pivotY

        if (config.style == UnfoldedStyle.SPLIT_GRID) {
            buildSplitGridKeys(
                pad = pad,
                config = config,
                surfaceWidthPx = surfaceWidthPx,
                surfaceHeightPx = surfaceHeightPx,
                pivotX = pivotX,
                pivotY = pivotY,
                density = density,
                scale = scale,
                outKeys = keys,
            )
            fanLowestY = keys.maxOfOrNull { it.rect.bottom } ?: pivotY
        } else {
            val isArcTile = config.style == UnfoldedStyle.RADIAL_ARC

            pad.rings.forEachIndexed { ringIndex, ringKeys ->
                val rIn = effInnerR + ringIndex * (effThickness + effGap)
                val rOut = rIn + effThickness
                val rMid = (rIn + rOut) * 0.5f
                val count = ringKeys.size.coerceAtLeast(1)
                val totalGap = angGap * (count - 1)
                val stepDeg = (sweepDeg - totalGap) / count

                ringKeys.forEachIndexed { i, spec ->
                    val ov = config.keyOverrides[spec.id]
                    val offsetX = (ov?.offsetXDp ?: 0f) * density
                    val offsetY = (ov?.offsetYDp ?: 0f) * density

                    val segStart: Float
                    val segEnd: Float
                    if (isLeft) {
                        segStart = startDeg + i * (stepDeg + angGap)
                        segEnd = segStart + stepDeg
                    } else {
                        val mirroredIndex = (count - 1) - i
                        val mStart = startDeg + mirroredIndex * (stepDeg + angGap)
                        val mEnd = mStart + stepDeg
                        segStart = 180f - mEnd
                        segEnd = 180f - mStart
                    }

                    val midRad = Math.toRadians(((segStart + segEnd) * 0.5f).toDouble())
                    val cx = pivotX + (rMid * cos(midRad)).toFloat() + offsetX
                    val cy = pivotY + (rMid * sin(midRad)).toFloat() + offsetY

                    val arcChord = (rMid * (stepDeg * PI / 180.0)).toFloat().coerceAtLeast(22f * density)
                    val pillW = (arcChord * 0.78f * (ov?.widthScale ?: 1f)).coerceAtLeast(22f * density)
                    val pillH = (effThickness * 0.84f * (ov?.heightScale ?: 1f)).coerceAtLeast(22f * density)

                    val placed = PlacedRadialKey(
                        spec = spec,
                        override = ov,
                        hand = pad.hand,
                        isArcTile = isArcTile,
                        pivotX = pivotX,
                        pivotY = pivotY,
                        innerRadius = rIn,
                        outerRadius = rOut,
                        startAngleDeg = segStart,
                        endAngleDeg = segEnd,
                        centerX = cx,
                        centerY = cy,
                        rect = RectBounds(
                            left = cx - pillW * 0.5f,
                            top = cy - pillH * 0.5f,
                            right = cx + pillW * 0.5f,
                            bottom = cy + pillH * 0.5f,
                        ),
                    )
                    keys.add(placed)

                    // Update exact lowest Y of this ring key
                    if (isArcTile) {
                        for (a in listOf(segStart, (segStart + segEnd) * 0.5f, segEnd)) {
                            val rad = Math.toRadians(a.toDouble())
                            fanLowestY = max(fanLowestY, pivotY + (rOut * sin(rad)).toFloat() + offsetY)
                            fanLowestY = max(fanLowestY, pivotY + (rIn * sin(rad)).toFloat() + offsetY)
                        }
                    } else {
                        fanLowestY = max(fanLowestY, placed.rect.bottom)
                    }
                }
            }
        }

        // Dedicated Gesture Hub tucked cleanly inside the inner radius (guaranteed breathing room from Ring 0)
        val gestureHub = if (config.showGestureHub && config.style != UnfoldedStyle.SPLIT_GRID) {
            val hubRadius = (effInnerR * 0.30f).coerceIn(16f * density, 28f * density)
            val edgeClearance = 10f * density
            val maxHubOffset = (effInnerR - hubRadius - 10f * density).coerceAtLeast(hubRadius)
            val hubX = if (isLeft) {
                (edgeClearance + hubRadius).coerceAtMost(pivotX + maxHubOffset)
            } else {
                (surfaceWidthPx - edgeClearance - hubRadius).coerceAtLeast(pivotX - maxHubOffset)
            }
            val hubY = (pivotY - effInnerR * 0.14f).coerceIn(hubRadius + 8f * density, surfaceHeightPx - hubRadius - 8f * density)
            fanLowestY = max(fanLowestY, hubY + hubRadius)
            PlacedGestureHub(pad.hand, hubX, hubY, hubRadius)
        } else {
            null
        }

        // Thumb action cluster placed STRICTLY BELOW every radial key and gesture hub (zero overlap!)
        var clusterBottomY = fanLowestY
        if (config.style != UnfoldedStyle.SPLIT_GRID) {
            val clusterTopY = fanLowestY + 12f * density
            val clusterGap = 8f * dp * radialClamp
            val clusterSideInset = 12f * density
            val maxClusterSpan = (surfaceWidthPx * 0.44f - clusterSideInset).coerceAtLeast(130f * density)
            val count = pad.thumbCluster.size.coerceAtLeast(1)
            val clusterKeyW = min(
                (40f * dp * radialClamp).coerceAtLeast(26f * density),
                (maxClusterSpan - clusterGap * (count - 1)) / count,
            )
            val totalClusterW = count * clusterKeyW + (count - 1) * clusterGap
            val startX = if (isLeft) {
                clusterSideInset
            } else {
                surfaceWidthPx - clusterSideInset - totalClusterW
            }

            pad.thumbCluster.forEachIndexed { idx, spec ->
                val ov = config.keyOverrides[spec.id]
                val w = clusterKeyW * (ov?.widthScale ?: 1f)
                val h = clusterKeyH * (ov?.heightScale ?: 1f)
                val left = startX + idx * (clusterKeyW + clusterGap) + (ov?.offsetXDp ?: 0f) * density
                val top = clusterTopY + (ov?.offsetYDp ?: 0f) * density
                keys.add(
                    PlacedRadialKey(
                        spec = spec,
                        override = ov,
                        hand = pad.hand,
                        isArcTile = false,
                        pivotX = pivotX,
                        pivotY = pivotY,
                        innerRadius = 0f,
                        outerRadius = 0f,
                        startAngleDeg = 0f,
                        endAngleDeg = 0f,
                        centerX = left + w * 0.5f,
                        centerY = top + h * 0.5f,
                        rect = RectBounds(left, top, left + w, top + h),
                    ),
                )
                clusterBottomY = max(clusterBottomY, top + h)
            }
        }

        // Accessible Move / Vertical Anchor Drag Handle placed cleanly BELOW the thumb cluster,
        // safely inset from the system back-gesture edge so thumbs can grab it effortlessly!
        val handleW = (76f * density * radialClamp).coerceIn(52f * density, 96f * density)
        val handleInsetX = 24f * density
        val handleTopY = (clusterBottomY + 8f * density).coerceAtMost(surfaceHeightPx - handleH - 4f * density)
        val dragHandleRect = if (isLeft) {
            RectBounds(handleInsetX, handleTopY, handleInsetX + handleW, handleTopY + handleH)
        } else {
            RectBounds(surfaceWidthPx - handleInsetX - handleW, handleTopY, surfaceWidthPx - handleInsetX, handleTopY + handleH)
        }

        // Compute tight bounding box around all keys + gesture hub + drag handle for touchable insets
        var minX = dragHandleRect.left
        var minY = dragHandleRect.top
        var maxX = dragHandleRect.right
        var maxY = dragHandleRect.bottom

        for (k in keys) {
            if (k.isArcTile) {
                val sampleAngles = listOf(k.startAngleDeg, (k.startAngleDeg + k.endAngleDeg) * 0.5f, k.endAngleDeg)
                for (a in sampleAngles) {
                    val rad = Math.toRadians(a.toDouble())
                    val ox = k.pivotX + (k.outerRadius * cos(rad)).toFloat()
                    val oy = k.pivotY + (k.outerRadius * sin(rad)).toFloat()
                    val ix = k.pivotX + (k.innerRadius * cos(rad)).toFloat()
                    val iy = k.pivotY + (k.innerRadius * sin(rad)).toFloat()
                    minX = min(minX, min(ox, ix))
                    minY = min(minY, min(oy, iy))
                    maxX = max(maxX, max(ox, ix))
                    maxY = max(maxY, max(oy, iy))
                }
            } else {
                minX = min(minX, k.rect.left)
                minY = min(minY, k.rect.top)
                maxX = max(maxX, k.rect.right)
                maxY = max(maxY, k.rect.bottom)
            }
        }
        gestureHub?.let { h ->
            minX = min(minX, h.centerX - h.radius)
            minY = min(minY, h.centerY - h.radius)
            maxX = max(maxX, h.centerX + h.radius)
            maxY = max(maxY, h.centerY + h.radius)
        }

        val margin = 8f * density
        val bounds = RectBounds(
            left = (minX - margin).coerceAtLeast(0f),
            top = (minY - margin).coerceAtLeast(0f),
            right = (maxX + margin).coerceAtMost(surfaceWidthPx),
            bottom = (maxY + margin).coerceAtMost(surfaceHeightPx),
        )

        return PlacedPadLayout(
            hand = pad.hand,
            pivotX = pivotX,
            pivotY = pivotY,
            outerRadius = effOuterR,
            keys = keys,
            gestureHub = gestureHub,
            dragHandleRect = dragHandleRect,
            boundingRect = bounds,
        )
    }

    private fun buildSplitGridKeys(
        pad: RadialPadDefinition,
        config: UnfoldedLayoutConfig,
        surfaceWidthPx: Float,
        surfaceHeightPx: Float,
        pivotX: Float,
        pivotY: Float,
        density: Float,
        scale: Float,
        outKeys: MutableList<PlacedRadialKey>,
    ) {
        val isLeft = pad.hand == ThumbHand.LEFT
        val centerGap = (config.splitCenterGapDp * density).coerceIn(48f * density, surfaceWidthPx * 0.45f)
        val sideMargin = 10f * density
        val maxHalfWidth = ((surfaceWidthPx - centerGap) * 0.5f - sideMargin).coerceAtLeast(150f * density)
        val padWidth = (maxHalfWidth * scale).coerceAtMost(surfaceWidthPx * 0.46f)

        val gapX = 8f * density
        val gapY = 9f * density
        val keyH = (40f * density * scale).coerceIn(30f * density, 54f * density)

        // Rows ordered top-to-bottom: outer ring (Q..T), home ring (A..G), inner ring (Z..B), thumb cluster
        val rows = listOf(pad.rings[2], pad.rings[1], pad.rings[0], pad.thumbCluster)
        val totalHeight = rows.size * keyH + (rows.size - 1) * gapY
        val topY = (pivotY - totalHeight * 0.52f).coerceIn(12f * density, (surfaceHeightPx - totalHeight - 10f * density).coerceAtLeast(0f))
        val originX = if (isLeft) sideMargin else surfaceWidthPx - sideMargin - padWidth

        rows.forEachIndexed { rowIdx, row ->
            val count = row.size.coerceAtLeast(1)
            val cellW = (padWidth - gapX * (count - 1)) / count
            val rowTop = topY + rowIdx * (keyH + gapY)

            row.forEachIndexed { colIdx, spec ->
                val ov = config.keyOverrides[spec.id]
                val w = cellW * (ov?.widthScale ?: 1f)
                val h = keyH * (ov?.heightScale ?: 1f)
                val left = originX + colIdx * (cellW + gapX) + (ov?.offsetXDp ?: 0f) * density
                val top = rowTop + (ov?.offsetYDp ?: 0f) * density
                outKeys.add(
                    PlacedRadialKey(
                        spec = spec,
                        override = ov,
                        hand = pad.hand,
                        isArcTile = false,
                        pivotX = pivotX,
                        pivotY = pivotY,
                        innerRadius = 0f,
                        outerRadius = 0f,
                        startAngleDeg = 0f,
                        endAngleDeg = 0f,
                        centerX = left + w * 0.5f,
                        centerY = top + h * 0.5f,
                        rect = RectBounds(left, top, left + w, top + h),
                    ),
                )
            }
        }
    }
}
