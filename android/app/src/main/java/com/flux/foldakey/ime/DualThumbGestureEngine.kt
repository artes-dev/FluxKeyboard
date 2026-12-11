package com.flux.foldakey.ime

import com.flux.foldakey.model.GestureBinding
import com.flux.foldakey.model.GestureConfig
import com.flux.foldakey.model.ThumbGestureType
import com.flux.foldakey.model.ThumbHand
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

data class GestureTrailState(
    val hand: ThumbHand,
    val points: List<Point2D>,
    val detectedGesture: ThumbGestureType?,
    val matchedBinding: GestureBinding?,
)

data class ResolvedGestureEvent(
    val hand: ThumbHand,
    val gestureType: ThumbGestureType,
    val binding: GestureBinding,
)

/**
 * Pure Kotlin dual-thumb gesture recognizer supporting independent LEFT and RIGHT
 * directional flicks (8-way), clockwise/counter-clockwise arc sweeps, hub tap / double-tap,
 * and simultaneous two-thumb chords.
 */
class DualThumbGestureEngine {

    private data class ActiveStroke(
        val hand: ThumbHand,
        val fromHub: Boolean,
        val startX: Float,
        val startY: Float,
        val startTimeMs: Long,
        val points: MutableList<Point2D> = mutableListOf(),
    )

    private data class RecentSwipe(
        val hand: ThumbHand,
        val gestureType: ThumbGestureType,
        val timestampMs: Long,
    )

    private val strokes = HashMap<ThumbHand, ActiveStroke>()
    private val lastHubTapMs = HashMap<ThumbHand, Long>()
    private var lastCompletedSwipe: RecentSwipe? = null

    fun onGestureStart(hand: ThumbHand, x: Float, y: Float, fromHub: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val stroke = ActiveStroke(hand, fromHub, x, y, nowMs)
        stroke.points.add(Point2D(x, y))
        strokes[hand] = stroke
    }

    fun onGestureMove(
        hand: ThumbHand,
        x: Float,
        y: Float,
        config: GestureConfig,
        density: Float,
    ): GestureTrailState? {
        val stroke = strokes[hand] ?: return null
        val last = stroke.points.lastOrNull()
        if (last == null || hypot(x - last.x, y - last.y) >= 3f * density) {
            stroke.points.add(Point2D(x, y))
            if (stroke.points.size > 64) {
                stroke.points.removeAt(1)
            }
        }
        val thresholdPx = config.swipeThresholdDp * density * (if (stroke.fromHub) 0.58f else 1.0f)
        val detected = classifyStroke(stroke, thresholdPx)
        val binding = detected?.let { findBinding(hand, it, config) }
        return GestureTrailState(
            hand = hand,
            points = stroke.points.toList(),
            detectedGesture = detected,
            matchedBinding = binding,
        )
    }

    fun onGestureEnd(
        hand: ThumbHand,
        x: Float,
        y: Float,
        config: GestureConfig,
        density: Float,
        nowMs: Long = System.currentTimeMillis(),
    ): ResolvedGestureEvent? {
        val stroke = strokes.remove(hand) ?: return null
        stroke.points.add(Point2D(x, y))

        val thresholdPx = config.swipeThresholdDp * density * (if (stroke.fromHub) 0.58f else 1.0f)
        val detected = classifyStroke(stroke, thresholdPx)

        // Hub tap / double-tap when finger didn't drag past threshold
        if (detected == null && stroke.fromHub) {
            val prevTap = lastHubTapMs[hand] ?: 0L
            val isDouble = (nowMs - prevTap) <= 320L
            lastHubTapMs[hand] = nowMs
            val tapType = if (isDouble) ThumbGestureType.HUB_DOUBLE_TAP else ThumbGestureType.HUB_TAP
            val binding = findBinding(hand, tapType, config)
                ?: if (isDouble) findBinding(hand, ThumbGestureType.HUB_TAP, config) else null
            return binding?.let { ResolvedGestureEvent(hand, tapType, it) }
        }

        if (detected == null) return null

        // Check for simultaneous two-thumb chord if the other thumb completed a swipe within 280ms
        val recent = lastCompletedSwipe
        if (recent != null && recent.hand != hand && (nowMs - recent.timestampMs) <= 280L) {
            val leftDir = if (hand == ThumbHand.LEFT) detected else recent.gestureType
            val rightDir = if (hand == ThumbHand.RIGHT) detected else recent.gestureType
            val chord = matchTwoThumbChord(leftDir, rightDir)
            if (chord != null) {
                val chordBinding = findBinding(ThumbHand.BOTH, chord, config)
                if (chordBinding != null) {
                    lastCompletedSwipe = null
                    return ResolvedGestureEvent(ThumbHand.BOTH, chord, chordBinding)
                }
            }
        }

        lastCompletedSwipe = RecentSwipe(hand, detected, nowMs)
        val binding = findBinding(hand, detected, config) ?: return null
        return ResolvedGestureEvent(hand, detected, binding)
    }

    fun cancel(hand: ThumbHand) {
        strokes.remove(hand)
    }

    fun activeTrail(hand: ThumbHand, config: GestureConfig, density: Float): GestureTrailState? {
        val stroke = strokes[hand] ?: return null
        val thresholdPx = config.swipeThresholdDp * density * (if (stroke.fromHub) 0.58f else 1.0f)
        val detected = classifyStroke(stroke, thresholdPx)
        return GestureTrailState(
            hand = hand,
            points = stroke.points.toList(),
            detectedGesture = detected,
            matchedBinding = detected?.let { findBinding(hand, it, config) },
        )
    }

    fun classifyStroke(
        points: List<Point2D>,
        thresholdPx: Float,
    ): ThumbGestureType? {
        if (points.size < 2) return null
        val start = points.first()
        val end = points.last()
        val dx = end.x - start.x
        val dy = end.y - start.y
        val dist = hypot(dx, dy)

        // Check curved circular arc sweep first when path curves significantly
        if (points.size >= 5) {
            val arc = detectArcSweep(points, thresholdPx)
            if (arc != null) return arc
        }

        if (dist < thresholdPx) return null

        val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        return angleTo8Way(angleDeg)
    }

    private fun classifyStroke(stroke: ActiveStroke, thresholdPx: Float): ThumbGestureType? =
        classifyStroke(stroke.points, thresholdPx)

    private fun detectArcSweep(points: List<Point2D>, thresholdPx: Float): ThumbGestureType? {
        var pathLength = 0f
        var signedTurnDeg = 0f
        var prevAngle: Double? = null

        for (i in 1 until points.size) {
            val dx = points[i].x - points[i - 1].x
            val dy = points[i].y - points[i - 1].y
            val seg = hypot(dx, dy)
            if (seg < 2f) continue
            pathLength += seg
            val curAngle = atan2(dy.toDouble(), dx.toDouble())
            if (prevAngle != null) {
                var delta = Math.toDegrees(curAngle - prevAngle)
                while (delta > 180.0) delta -= 360.0
                while (delta < -180.0) delta += 360.0
                signedTurnDeg += delta.toFloat()
            }
            prevAngle = curAngle
        }

        val chord = hypot(points.last().x - points.first().x, points.last().y - points.first().y)
        // Curved path is much longer than straight chord and sweeps > 105°
        if (pathLength >= thresholdPx * 1.9f && chord < pathLength * 0.65f && abs(signedTurnDeg) >= 105f) {
            return if (signedTurnDeg > 0f) {
                ThumbGestureType.ARC_CLOCKWISE
            } else {
                ThumbGestureType.ARC_COUNTER_CLOCKWISE
            }
        }
        return null
    }

    private fun angleTo8Way(deg: Float): ThumbGestureType = when {
        deg >= -22.5f && deg < 22.5f -> ThumbGestureType.SWIPE_RIGHT
        deg >= 22.5f && deg < 67.5f -> ThumbGestureType.SWIPE_DOWN_RIGHT
        deg >= 67.5f && deg < 112.5f -> ThumbGestureType.SWIPE_DOWN
        deg >= 112.5f && deg < 157.5f -> ThumbGestureType.SWIPE_DOWN_LEFT
        deg >= 157.5f || deg < -157.5f -> ThumbGestureType.SWIPE_LEFT
        deg >= -157.5f && deg < -112.5f -> ThumbGestureType.SWIPE_UP_LEFT
        deg >= -112.5f && deg < -67.5f -> ThumbGestureType.SWIPE_UP
        else -> ThumbGestureType.SWIPE_UP_RIGHT
    }

    private fun matchTwoThumbChord(
        leftDir: ThumbGestureType,
        rightDir: ThumbGestureType,
    ): ThumbGestureType? = when {
        leftDir == ThumbGestureType.SWIPE_RIGHT && rightDir == ThumbGestureType.SWIPE_LEFT ->
            ThumbGestureType.CHORD_INWARD
        leftDir == ThumbGestureType.SWIPE_LEFT && rightDir == ThumbGestureType.SWIPE_RIGHT ->
            ThumbGestureType.CHORD_OUTWARD
        leftDir == ThumbGestureType.SWIPE_UP && rightDir == ThumbGestureType.SWIPE_UP ->
            ThumbGestureType.CHORD_UP
        leftDir == ThumbGestureType.SWIPE_DOWN && rightDir == ThumbGestureType.SWIPE_DOWN ->
            ThumbGestureType.CHORD_DOWN
        else -> null
    }

    private fun findBinding(
        hand: ThumbHand,
        gestureType: ThumbGestureType,
        config: GestureConfig,
    ): GestureBinding? = config.bindings.firstOrNull {
        it.enabled && it.hand == hand && it.gestureType == gestureType
    }
}
