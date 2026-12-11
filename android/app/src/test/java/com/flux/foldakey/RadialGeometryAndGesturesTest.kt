package com.flux.foldakey

import com.flux.foldakey.data.DefaultPresets
import com.flux.foldakey.ime.DualThumbGestureEngine
import com.flux.foldakey.ime.KeyboardLayer
import com.flux.foldakey.ime.KeyboardLayouts
import com.flux.foldakey.ime.Point2D
import com.flux.foldakey.ime.RadialGeometry
import com.flux.foldakey.model.GestureConfig
import com.flux.foldakey.model.SpecialKeyAction
import com.flux.foldakey.model.ThumbGestureType
import com.flux.foldakey.model.ThumbHand
import com.flux.foldakey.model.UnfoldedLayoutConfig
import com.flux.foldakey.model.UnfoldedStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class RadialGeometryAndGesturesTest {

    @Test
    fun `radial left and right pads stay docked to screen edges with wide center pass-through gap`() {
        val cfg = UnfoldedLayoutConfig(style = UnfoldedStyle.RADIAL_ARC, touchPassThrough = true)
        val screenW = 2208f
        val screenH = 1840f
        val density = 3.0f

        val left = RadialGeometry.computePadLayout(
            KeyboardLayouts.radialLeftPad(KeyboardLayer.ALPHA, false),
            cfg,
            screenW,
            screenH,
            density,
        )
        val right = RadialGeometry.computePadLayout(
            KeyboardLayouts.radialRightPad(KeyboardLayer.ALPHA, false),
            cfg,
            screenW,
            screenH,
            density,
        )

        assertTrue("Left pad stays on left half", left.boundingRect.right < screenW * 0.5f)
        assertTrue("Right pad stays on right half", right.boundingRect.left > screenW * 0.5f)
        assertTrue(
            "Substantial transparent gap between pads",
            right.boundingRect.left - left.boundingRect.right > 200f,
        )

        // Verify polar hit-test hits exact key at its computed center
        val sampleKey = left.keys.first { it.isArcTile }
        assertTrue(sampleKey.hitTest(sampleKey.centerX, sampleKey.centerY))

        // Verify left-to-right reading order across outer row Q..T and Y..P
        val q = left.keys.first { it.spec.id == "l_q" }
        val t = left.keys.first { it.spec.id == "l_t" }
        assertTrue("Q sits left of T", q.centerX < t.centerX)

        val y = right.keys.first { it.spec.id == "r_y" }
        val p = right.keys.first { it.spec.id == "r_p" }
        assertTrue("Y sits left of P", y.centerX < p.centerX)
    }

    @Test
    fun `thumb cluster and move handle never overlap radial keys and globe switcher exists`() {
        // Exact Pixel 11 Pro Fold unfolded metrics (2076 x 1980 floating overlay, 390dpi -> 2.4375f)
        val cfg = UnfoldedLayoutConfig()
        val screenW = 2076f
        val screenH = 1980f
        val density = 2.4375f

        val left = RadialGeometry.computePadLayout(
            KeyboardLayouts.radialLeftPad(KeyboardLayer.ALPHA, false),
            cfg,
            screenW,
            screenH,
            density,
        )
        val right = RadialGeometry.computePadLayout(
            KeyboardLayouts.radialRightPad(KeyboardLayer.ALPHA, false),
            cfg,
            screenW,
            screenH,
            density,
        )

        for (pad in listOf(left, right)) {
            val arcKeys = pad.keys.filter { it.isArcTile }
            val clusterKeys = pad.keys.filterNot { it.isArcTile }
            assertTrue(arcKeys.isNotEmpty())
            assertTrue(clusterKeys.isNotEmpty())

            // Arcs start cleanly in the upper-middle half of the unfolded screen
            assertTrue("Pad top should start high on screen", pad.boundingRect.top < screenH * 0.45f)

            // Every thumb cluster key must sit strictly below every arc key center & bottom arc edge
            for (ck in clusterKeys) {
                for (ak in arcKeys) {
                    assertTrue(
                        "Cluster key ${ck.spec.id} must not overlap arc key ${ak.spec.id}",
                        !ak.hitTest(ck.centerX, ck.centerY) && !ak.hitTest(ck.rect.centerX, ck.rect.top),
                    )
                }
                assertTrue(
                    "Drag handle sits cleanly below cluster key ${ck.spec.id}",
                    pad.dragHandleRect.top >= ck.rect.bottom,
                )
            }

            // Drag handle inset safely away from Android edge-back gesture zone
            if (pad.hand == ThumbHand.LEFT) {
                assertTrue(pad.dragHandleRect.left >= 20f * density)
            } else {
                assertTrue(pad.dragHandleRect.right <= screenW - 20f * density)
            }
        }

        // Globe IME switcher key exists in both Folded and Unfolded layouts
        val foldedKeys = KeyboardLayouts.foldedRows(KeyboardLayer.ALPHA, showNumberRow = true, shifted = false).flatten()
        assertTrue(foldedKeys.any { it.specialAction == SpecialKeyAction.SWITCH_IME })
        assertTrue(left.keys.any { it.spec.specialAction == SpecialKeyAction.SWITCH_IME })

        // Exclamation point and two distinct symbol levels exist in unfolded & folded modes
        val sym1Left = KeyboardLayouts.radialLeftPad(KeyboardLayer.SYMBOLS_1, false)
        val sym2Left = KeyboardLayouts.radialLeftPad(KeyboardLayer.SYMBOLS_2, false)
        val sym2Right = KeyboardLayouts.radialRightPad(KeyboardLayer.SYMBOLS_2, false)
        assertTrue("Unfolded SYMBOLS_1 has '!'", sym1Left.rings.flatten().any { it.outputText == "!" })
        assertTrue("Unfolded SYMBOLS_1 has switcher to SYMBOLS_2", sym1Left.thumbCluster.any { it.specialAction == SpecialKeyAction.LAYER_SYMBOLS_2 })
        assertTrue("Unfolded SYMBOLS_2 has switcher back to SYMBOLS_1", sym2Left.thumbCluster.any { it.specialAction == SpecialKeyAction.LAYER_SYMBOLS_1 })
        assertTrue("Unfolded SYMBOLS_2 has brackets/code symbols", sym2Left.rings.flatten().any { it.outputText == "{" } && sym2Right.rings.flatten().any { it.outputText == "→" })
    }

    @Test
    fun `dual thumb gesture engine detects directional flicks, arc sweeps, and two-thumb chords`() {
        val engine = DualThumbGestureEngine()
        val cfg = GestureConfig(bindings = DefaultPresets.defaultGestureBindings, swipeThresholdDp = 50f)

        // Left swipe UP -> Undo
        engine.onGestureStart(ThumbHand.LEFT, 100f, 300f, fromHub = true, nowMs = 1000L)
        val evUp = engine.onGestureEnd(ThumbHand.LEFT, 100f, 120f, cfg, density = 1f, nowMs = 1100L)
        assertNotNull(evUp)
        assertEquals(ThumbGestureType.SWIPE_UP, evUp!!.gestureType)
        assertEquals("Undo (Ctrl+Z)", evUp.binding.name)

        // Simultaneous two-thumb inward chord (Left -> RIGHT, Right -> LEFT within 150ms)
        engine.onGestureStart(ThumbHand.LEFT, 100f, 300f, fromHub = true, nowMs = 2000L)
        engine.onGestureEnd(ThumbHand.LEFT, 240f, 300f, cfg, density = 1f, nowMs = 2050L)

        engine.onGestureStart(ThumbHand.RIGHT, 800f, 300f, fromHub = true, nowMs = 2020L)
        val chordEv = engine.onGestureEnd(ThumbHand.RIGHT, 650f, 300f, cfg, density = 1f, nowMs = 2120L)
        assertNotNull(chordEv)
        assertEquals(ThumbHand.BOTH, chordEv!!.hand)
        assertEquals(ThumbGestureType.CHORD_INWARD, chordEv.gestureType)

        // Circular clockwise arc detection
        val arcPoints = (0..12).map { i ->
            val rad = Math.toRadians((i * 15.0))
            Point2D((100.0 + 80.0 * cos(rad)).toFloat(), (100.0 + 80.0 * sin(rad)).toFloat())
        }
        val arcType = engine.classifyStroke(arcPoints, thresholdPx = 50f)
        assertEquals(ThumbGestureType.ARC_CLOCKWISE, arcType)
    }
}
