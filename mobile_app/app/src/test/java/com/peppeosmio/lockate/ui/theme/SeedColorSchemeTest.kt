package com.peppeosmio.lockate.ui.theme

import androidx.compose.ui.graphics.Color
import com.peppeosmio.lockate.domain.AccentPreset
import org.junit.Assert.assertEquals
import org.junit.Test

class SeedColorSchemeTest {

    private val orange = Color(AccentPreset.Orange.seed)

    /** The tonal spot palettes round a channel differently from the tool the scheme came from */
    private fun assertAlmostEquals(expected: Color, actual: Color) {
        assertEquals(expected.red, actual.red, 1.5f / 255)
        assertEquals(expected.green, actual.green, 1.5f / 255)
        assertEquals(expected.blue, actual.blue, 1.5f / 255)
    }

    @Test
    fun `the orange seed gives the scheme the app has always had`() {
        val light = seedColorScheme(orange, dark = false)
        assertEquals(LightColorScheme.primary, light.primary)
        assertEquals(LightColorScheme.primaryContainer, light.primaryContainer)
        assertAlmostEquals(LightColorScheme.secondary, light.secondary)
    }

    @Test
    fun `the orange seed gives the dark scheme the app has always had`() {
        val dark = seedColorScheme(orange, dark = true)
        assertEquals(DarkColorScheme.primary, dark.primary)
        assertEquals(DarkColorScheme.primaryContainer, dark.primaryContainer)
    }
}
