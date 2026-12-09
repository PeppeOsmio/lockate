package com.peppeosmio.lockate.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {

    @Test
    fun `nothing saved is the system theme in orange with the icon following`() {
        val appearance = appearanceOf(null, null, null, null)
        assertEquals(ThemeMode.System, appearance.themeMode)
        assertEquals(Accent.Preset(AccentPreset.Orange), appearance.accent)
        assertTrue(appearance.iconFollowsAccent)
    }

    @Test
    fun `every accent is read back as it was saved`() {
        val accents =
            AccentPreset.entries.map { Accent.Preset(it) } +
                listOf(Accent.System, Accent.Custom(0xFFC2185B.toInt()))
        for (accent in accents) {
            val custom = (accent as? Accent.Custom)?.argb
            assertEquals(accent, appearanceOf(null, accent.key, custom, null).accent)
        }
    }

    @Test
    fun `system colours saved under the old Wallpaper key are still read`() {
        assertEquals(Accent.System, appearanceOf(null, "Wallpaper", null, null).accent)
    }

    @Test
    fun `the theme mode and the icon switch are read back`() {
        val appearance = appearanceOf(ThemeMode.Dark.name, null, null, false)
        assertEquals(ThemeMode.Dark, appearance.themeMode)
        assertFalse(appearance.iconFollowsAccent)
    }

    @Test
    fun `custom without a saved colour falls back to orange`() {
        assertEquals(
            Accent.Preset(AccentPreset.Orange),
            appearanceOf(null, Accent.Custom(0).key, null, null).accent,
        )
    }

    @Test
    fun `unknown values fall back to the defaults`() {
        assertEquals(Appearance(), appearanceOf("Sepia", "Gold", null, null))
    }

    @Test
    fun `the icon takes the colour of a preset`() {
        val appearance = Appearance(accent = Accent.Preset(AccentPreset.Teal))
        assertEquals(AccentPreset.Teal, appearance.iconPreset)
    }

    @Test
    fun `the icon stays orange when it doesn't follow the accent`() {
        val appearance =
            Appearance(accent = Accent.Preset(AccentPreset.Teal), iconFollowsAccent = false)
        assertEquals(AccentPreset.Orange, appearance.iconPreset)
    }

    @Test
    fun `the icon stays orange with system and custom colours`() {
        assertEquals(AccentPreset.Orange, Appearance(accent = Accent.System).iconPreset)
        assertEquals(AccentPreset.Orange, Appearance(accent = Accent.Custom(0)).iconPreset)
    }

    @Test
    fun `system follows the phone, light and dark are fixed`() {
        assertTrue(ThemeMode.System.isDark(systemDark = true))
        assertFalse(ThemeMode.System.isDark(systemDark = false))
        assertFalse(ThemeMode.Light.isDark(systemDark = true))
        assertTrue(ThemeMode.Dark.isDark(systemDark = false))
    }
}
