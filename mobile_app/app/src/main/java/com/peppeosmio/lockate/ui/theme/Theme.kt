package com.peppeosmio.lockate.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.peppeosmio.lockate.domain.Appearance

private val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * The Material 3 theme of the accent and theme mode chosen in Appearance, orange and like the
 * system by default. Material's own typography and shapes already are the M3 scale (Roboto, 28 dp
 * for sheets, 16 dp for FABs and cards), so only the colours are the app's.
 */
@Composable
fun LockateTheme(appearance: Appearance = Appearance(), content: @Composable () -> Unit) {
    val darkTheme = appearance.themeMode.isDark(systemDark = isSystemInDarkTheme())
    val context = LocalContext.current
    val colorScheme =
        remember(appearance.accent, darkTheme, context) {
            colorSchemeOf(appearance.accent, darkTheme, context)
        }
    val lockateColors = remember(colorScheme) { lockateColors(colorScheme, darkTheme) }
    CompositionLocalProvider(
        LocalLockateColors provides lockateColors,
        LocalDarkTheme provides darkTheme,
    ) {
        MaterialTheme(colorScheme = colorScheme, typography = Typography(), content = content)
    }
}

object LockateTheme {
    val colors: LockateColors
        @Composable @ReadOnlyComposable get() = LocalLockateColors.current

    /** Whether the app is dark, which the chosen theme mode decides: the map style follows it */
    val isDark: Boolean
        @Composable @ReadOnlyComposable get() = LocalDarkTheme.current
}
