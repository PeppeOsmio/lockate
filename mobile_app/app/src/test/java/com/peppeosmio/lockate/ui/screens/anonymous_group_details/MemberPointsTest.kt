package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class MemberPointsTest {
    private val now = Instant.parse("2026-11-15T12:00:00Z")
    private val school = Coordinates(41.0, 14.0)

    private fun member(id: String, seenMinutesAgo: Int?) =
        AGMember(
            internalId = 1,
            id = id,
            name = id,
            createdAt = LocalDateTime(2026, 1, 1, 0, 0, 0),
            lastLocationRecord =
                seenMinutesAgo?.let {
                    LocationRecord(
                        coordinates = school,
                        timestamp = (now - it.minutes).toLocalDateTime(TimeZone.UTC),
                        activity = UserActivity.Still,
                    )
                },
            isAGAdmin = false,
        )

    @Test
    fun `only the other members with a position are shown`() {
        val points =
            memberPoints(
                listOf(member("me", 1), member("anna", 1), member("luca", null)),
                myMemberId = "me",
                now = now,
            )
        assertEquals(listOf("anna"), points.map { it.id })
        assertEquals(school, points.single().coordinates)
    }

    @Test
    fun `only an old position has its age under the name`() {
        val points = memberPoints(listOf(member("anna", 1), member("luca", 60)), "me", now)
        assertEquals(listOf(null, UiText.Res(R.string.map_ago_hours, 1)), points.map { it.age })
    }

    @Test
    fun `after twelve hours without a position a member is faded, with their age`() {
        val points =
            memberPoints(listOf(member("anna", 11 * 60), member("luca", 12 * 60)), "me", now)
        assertEquals(listOf(false, true), points.map { it.isFaded })
        assertEquals(UiText.Res(R.string.map_ago_hours, 12), points.last().age)
    }

    @Test
    fun `only the member picked is selected`() {
        val members = listOf(member("anna", 1), member("luca", 1))
        assertEquals(
            listOf(false, true),
            memberPoints(members, "me", now, selectedMemberId = "luca").map { it.isSelected },
        )
        assertEquals(listOf(false, false), memberPoints(members, "me", now).map { it.isSelected })
    }
}
