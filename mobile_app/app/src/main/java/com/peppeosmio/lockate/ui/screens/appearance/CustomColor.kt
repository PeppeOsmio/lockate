package com.peppeosmio.lockate.ui.screens.appearance

import com.materialkolor.hct.Hct

/**
 * A custom accent in Material's HCT space. A scheme takes only the hue and the chroma (vividness)
 * of its seed and sets the tone of each role itself, so the dialog has a slider for each of those
 * two; the tone is kept so a typed hex code is saved as typed.
 */
data class CustomColor(val hue: Float, val chroma: Float, val tone: Float) {
    val argb: Int
        get() = Hct.from(hue.toDouble(), chroma.toDouble(), tone.toDouble()).toInt()

    companion object {
        const val MAX_CHROMA = 120f

        fun of(argb: Int): CustomColor {
            val hct = Hct.fromInt(argb)
            return CustomColor(hct.hue.toFloat(), hct.chroma.toFloat(), hct.tone.toFloat())
        }
    }
}

/** "C2185B" or "#c2185b" as an opaque colour; null for anything else */
fun parseHex(text: String): Int? {
    val digits = text.trim().removePrefix("#")
    // toIntOrNull alone would take a leading + or -
    if (digits.length != 6 || !digits.all { it.isHexDigit() }) return null
    return digits.toInt(16) or 0xFF000000.toInt()
}

private fun Char.isHexDigit() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

fun hexOf(argb: Int): String = "%06X".format(argb and 0xFFFFFF)
