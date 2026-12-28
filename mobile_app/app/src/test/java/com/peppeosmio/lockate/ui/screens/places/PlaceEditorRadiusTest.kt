package com.peppeosmio.lockate.ui.screens.places

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.utils.UiText
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceEditorRadiusTest {
    @Test
    fun `the ends of the slider are the limits of the range`() {
        assertEquals(30.0, sliderToRadius(0f), 0.0)
        assertEquals(5000.0, sliderToRadius(1f), 0.0)
        assertEquals(0f, radiusToSlider(30.0), 0f)
        assertEquals(1f, radiusToSlider(5000.0), 0f)
    }

    @Test
    fun `the scale is logarithmic, so the middle is about 390 m`() {
        assertEquals(390.0, sliderToRadius(0.5f), 0.0)
    }

    @Test
    fun `radii are rounded to 10 m below 1 km and to 50 m above`() {
        val radii = (0..2_000).map { sliderToRadius(it / 2_000f) }.distinct()

        assertEquals(
            (30..990 step 10).map { it.toDouble() } + (1_000..5_000 step 50).map { it.toDouble() },
            radii,
        )
    }

    @Test
    fun `a round radius goes back to itself through the slider`() {
        for (radius in listOf(100.0, 250.0, 500.0, 1000.0)) {
            assertEquals(radius, sliderToRadius(radiusToSlider(radius)), 0.0)
        }
    }

    @Test
    fun `radii read in meters, then in kilometers`() {
        assertEquals(UiText.Res(R.string.places_radius_m, 250), formatRadius(250.0))
        assertEquals(UiText.Res(R.string.places_radius_km, "1"), formatRadius(1000.0))
        assertEquals(
            UiText.Res(R.string.places_radius_km, "1.5"),
            formatRadius(1500.0, Locale.ENGLISH),
        )
    }

    @Test
    fun `kilometers follow the language's decimal separator`() {
        assertEquals(
            UiText.Res(R.string.places_radius_km, "1,5"),
            formatRadius(1500.0, Locale.ITALIAN),
        )
        assertEquals(
            UiText.Res(R.string.places_radius_km, "2"),
            formatRadius(2000.0, Locale.ITALIAN),
        )
    }

    @Test
    fun `a typed radius is accepted only inside the range`() {
        assertEquals(30.0, parseRadiusMeters("30")!!, 0.0)
        assertEquals(5000.0, parseRadiusMeters("5000")!!, 0.0)
        assertEquals(150.0, parseRadiusMeters("0150")!!, 0.0)
        assertNull(parseRadiusMeters("29"))
        assertNull(parseRadiusMeters("5001"))
        assertNull(parseRadiusMeters(""))
        assertNull(parseRadiusMeters("12.5"))
    }

    private fun readyState(
        name: String = "Home",
        radiusText: String = "250",
    ) =
        PlaceEditorState(
            isLoading = false,
            name = name,
            center = Coordinates(40.0, 14.0),
            radiusText = radiusText,
        )

    @Test
    fun `a named place with a point can be saved`() {
        assertTrue(readyState().canSave)
    }

    @Test
    fun `a place can't be saved without a name`() {
        assertFalse(readyState(name = " ").canSave)
    }

    @Test
    fun `a place can't be saved while the typed radius is not valid`() {
        assertFalse(readyState(radiusText = "").canSave)
        assertFalse(readyState(radiusText = "10").canSave)
    }
}
