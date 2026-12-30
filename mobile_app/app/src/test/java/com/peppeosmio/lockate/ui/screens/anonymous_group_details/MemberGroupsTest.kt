package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.utils.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemberGroupsTest {

    private fun point(id: String, name: String = id) =
        MapPoint(
            id = id,
            name = name,
            coordinates = Coordinates(41.89, 12.49),
            isSelected = false,
        )

    @Test
    fun `a group is ordered by name, the followed member first`() {
        val members = listOf(point("s", "Sara"), point("m", "Marco"), point("l", "luca"))
        assertEquals(listOf("l", "m", "s"), groupOrder(members, followedId = null).map { it.id })
        assertEquals(listOf("s", "l", "m"), groupOrder(members, followedId = "s").map { it.id })
    }

    @Test
    fun `the label names two people, or the first and how many others`() {
        assertEquals(
            UiText.Res(R.string.map_group_label_two, "Marco", "Luca"),
            groupLabel(listOf("Marco", "Luca")),
        )
        assertEquals(
            UiText.Plural(R.plurals.map_group_label_others, 2, listOf("Marco", 2)),
            groupLabel(listOf("Marco", "Luca", "Sara")),
        )
        assertEquals(
            UiText.Plural(R.plurals.map_group_label_others, 3, listOf("Marco", 3)),
            groupLabel(listOf("Marco", "Luca", "Sara", "Anna")),
        )
    }

    @Test
    fun `positions within 25 m are the same spot`() {
        val home = Coordinates(41.890000, 12.490000)
        // about 11 m north
        val kitchen = Coordinates(41.890100, 12.490000)
        // about 111 m north
        val street = Coordinates(41.891000, 12.490000)
        assertTrue(isSameSpot(listOf(home, kitchen)))
        assertFalse(isSameSpot(listOf(home, kitchen, street)))
    }

    @Test
    fun `a marker under the selected member's has no label, or its age would read as theirs`() {
        val selected = DpOffset(100.dp, 100.dp)

        assertTrue(isLabelCovered(selected, selected))
        assertTrue(isLabelCovered(DpOffset(110.dp, 90.dp), selected))
        assertFalse(isLabelCovered(DpOffset(100.dp, 140.dp), selected))
        assertFalse(isLabelCovered(DpOffset(100.dp, 100.dp), selected = null))
    }

    @Test
    fun `a group is fitted when that brings its members clearly closer`() {
        assertTrue(isGroupFitUseful(zoom = 13.0, fittedZoom = 16.0))
        assertTrue(isGroupFitUseful(zoom = 17.0, fittedZoom = 19.0))
    }

    @Test
    fun `with no room to fit a group, a tap still zooms in`() {
        assertFalse(isGroupFitUseful(zoom = 13.0, fittedZoom = 13.0))
        assertFalse(isGroupFitUseful(zoom = 13.0, fittedZoom = 11.0))
        assertEquals(15.0, groupZoomStep(13.0), 0.0)
        assertEquals(18.0, groupZoomStep(17.0), 0.0)
    }
}
