package com.flux.foldakey.ime

import kotlin.math.roundToInt

object ColorUtils {
    fun parseHexColor(hex: String?, fallback: Int): Int {
        if (hex.isNullOrBlank()) return fallback
        val clean = hex.trim().removePrefix("#")
        return try {
            when (clean.length) {
                6 -> (0xFF000000L or clean.toLong(16)).toInt()
                8 -> clean.toLong(16).toInt()
                else -> fallback
            }
        } catch (_: NumberFormatException) {
            fallback
        }
    }

    fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    fun toHexString(color: Int): String =
        String.format("#%06X", color and 0xFFFFFF)
}
