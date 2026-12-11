package com.flux.foldakey.ime

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.WindowManager
import androidx.window.layout.FoldingFeature
import com.flux.foldakey.model.PostureMode
import com.flux.foldakey.model.PosturePolicy
import com.flux.foldakey.model.PosturePolicyMode

object PostureMonitor {

    fun resolvePosture(
        context: Context,
        policy: PosturePolicy,
        foldingFeature: FoldingFeature? = null,
        sessionOverride: PostureMode? = null,
    ): PostureMode {
        if (sessionOverride != null) return sessionOverride

        return when (policy.mode) {
            PosturePolicyMode.FORCE_FOLDED -> PostureMode.FOLDED
            PosturePolicyMode.FORCE_UNFOLDED -> PostureMode.UNFOLDED
            PosturePolicyMode.AUTO -> detectAutoPosture(context, policy.unfoldThresholdDp, foldingFeature)
        }
    }

    private fun detectAutoPosture(
        context: Context,
        thresholdDp: Int,
        foldingFeature: FoldingFeature?,
    ): PostureMode {
        val screenWidthDp = computeWindowWidthDp(context)

        // If hardware FoldingFeature reports FLAT or HALF_OPENED across a wide screen, treat as UNFOLDED
        if (foldingFeature != null) {
            val openState = foldingFeature.state == FoldingFeature.State.FLAT ||
                foldingFeature.state == FoldingFeature.State.HALF_OPENED
            if (openState && screenWidthDp >= (thresholdDp - 60).coerceAtLeast(440)) {
                return PostureMode.UNFOLDED
            }
        }

        // Tablets & unfolded foldables without explicit FoldingFeature fallback to width threshold
        return if (screenWidthDp >= thresholdDp) {
            PostureMode.UNFOLDED
        } else {
            PostureMode.FOLDED
        }
    }

    fun computeWindowWidthDp(context: Context): Int {
        val metrics = context.resources.displayMetrics
        val density = metrics.density.coerceAtLeast(1f)
        val widthPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = context.getSystemService(WindowManager::class.java)
            wm?.currentWindowMetrics?.bounds?.width() ?: metrics.widthPixels
        } else {
            metrics.widthPixels
        }
        val cfgWidth = context.resources.configuration.screenWidthDp
        val computed = (widthPx / density).toInt()
        return if (computed > 0) computed else if (cfgWidth != Configuration.SCREEN_WIDTH_DP_UNDEFINED) cfgWidth else 360
    }
}
