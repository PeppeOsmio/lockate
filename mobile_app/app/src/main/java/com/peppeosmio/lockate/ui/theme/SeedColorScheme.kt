package com.peppeosmio.lockate.ui.theme

import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.dynamicColorScheme
import com.materialkolor.palettes.TonalPalette
import com.peppeosmio.lockate.domain.Accent
import com.peppeosmio.lockate.domain.AccentPreset

/**
 * The scheme the orange one was made with, for any seed: Material's tonal spot, with the primary
 * palette at the seed's own chroma and each primary role at the tone it has in the orange scheme.
 * Tonal spot alone would mute the seed, and its primary override shifts the dark container's tone.
 */
fun seedColorScheme(seed: Color, dark: Boolean): ColorScheme {
    val primary = TonalPalette.fromInt(seed.toArgb())
    fun tone(light: Int, night: Int) = Color(primary.tone(if (dark) night else light))
    return dynamicColorScheme(seedColor = seed, isDark = dark, style = PaletteStyle.TonalSpot)
        .copy(
            primary = tone(light = 40, night = 80),
            onPrimary = tone(light = 100, night = 20),
            primaryContainer = tone(light = 90, night = 30),
            onPrimaryContainer = tone(light = 30, night = 90),
            inversePrimary = tone(light = 80, night = 40),
            surfaceTint = tone(light = 40, night = 80),
        )
}

/** Dynamic colour came with Android 12; before it the System accent isn't offered */
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Orange keeps its fixed scheme, so the default looks exactly as it always has */
fun colorSchemeOf(accent: Accent, dark: Boolean, context: Context): ColorScheme =
    when (accent) {
        Accent.Preset(AccentPreset.Orange) -> if (dark) DarkColorScheme else LightColorScheme
        is Accent.Preset -> seedColorScheme(Color(accent.preset.seed), dark)
        is Accent.Custom -> seedColorScheme(Color(accent.argb), dark)
        Accent.System ->
            when {
                !supportsDynamicColor -> if (dark) DarkColorScheme else LightColorScheme
                dark -> dynamicDarkColorScheme(context)
                else -> dynamicLightColorScheme(context)
            }
    }
