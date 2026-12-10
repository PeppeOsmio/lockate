package com.peppeosmio.lockate.ui.screens.map

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTime::class)
class MemberStatusTest {

    private val now = Instant.parse("2026-11-22T13:42:00Z")
    private val home = Coordinates(latitude = 40.85, longitude = 14.25)
    private val places =
        listOf(Place(id = "home", name = "Home", center = home, radiusMeters = 250.0))

    private fun member(
        id: String = "marco",
        coordinates: Coordinates? = home,
        activity: UserActivity = UserActivity.Still,
        age: Duration = Duration.ZERO,
    ) =
        AGMember(
            internalId = 1,
            id = id,
            name = id.replaceFirstChar { it.uppercase() },
            createdAt = now.toLocalDateTime(TimeZone.UTC),
            lastLocationRecord =
                coordinates?.let {
                    LocationRecord(it, (now - age).toLocalDateTime(TimeZone.UTC), activity)
                },
            isAGAdmin = false,
        )

    private fun status(member: AGMember) = memberStatus(member, places, now)

    private fun joined(first: UiText, second: UiText) =
        UiText.Res(R.string.map_join_dot, first, second)

    @Test
    fun `no position yet`() {
        assertEquals(
            UiText.Res(R.string.map_no_location_yet),
            status(member(coordinates = null)),
        )
    }

    @Test
    fun `still inside a place`() {
        assertEquals(
            joined(
                joined(
                    UiText.Res(R.string.map_at_place, "Home"),
                    UiText.Res(R.string.map_activity_still_lowercase),
                ),
                UiText.Res(R.string.map_ago_just_now),
            ),
            status(member()),
        )
    }

    @Test
    fun `moving outside places`() {
        val away = Coordinates(latitude = 40.86, longitude = 14.25)
        assertEquals(
            joined(
                UiText.Res(R.string.map_activity_on_foot),
                UiText.Res(R.string.map_ago_minutes, 1),
            ),
            status(member(coordinates = away, activity = UserActivity.OnFoot, age = 1.minutes)),
        )
    }

    @Test
    fun `an old position reads like a fresh one, with its age`() {
        assertEquals(
            joined(
                joined(
                    UiText.Res(R.string.map_at_place, "Home"),
                    UiText.Res(R.string.map_activity_still_lowercase),
                ),
                UiText.Res(R.string.map_ago_minutes, 42),
            ),
            status(member(age = 42.minutes)),
        )
    }

    @Test
    fun `still outside places starts with a capital`() {
        val away = Coordinates(latitude = 40.86, longitude = 14.25)
        assertEquals(
            joined(
                UiText.Res(R.string.map_activity_still),
                UiText.Res(R.string.map_ago_just_now),
            ),
            status(member(coordinates = away)),
        )
    }

    @Test
    fun `no activity leaves it out`() {
        val away = Coordinates(latitude = 40.86, longitude = 14.25)
        assertEquals(
            UiText.Res(R.string.map_ago_just_now),
            status(member(coordinates = away, activity = UserActivity.Unknown)),
        )
    }

    @Test
    fun `the place of a member`() {
        val away = Coordinates(latitude = 40.86, longitude = 14.25)
        assertEquals("Home", memberPlace(member(), places)?.name)
        assertEquals(null, memberPlace(member(coordinates = away), places))
        assertEquals(null, memberPlace(member(coordinates = null), places))
    }

    @Test
    fun `who is in a place`() {
        val me = member(id = "giulia")
        val marco = member(id = "marco")
        val sara = member(id = "sara")
        val luca = member(id = "luca")
        assertEquals(UiText.Res(R.string.map_here_you), whoIsHere(listOf(me), "giulia"))
        assertEquals(
            UiText.Res(R.string.map_here_one, "Marco"),
            whoIsHere(listOf(marco), "giulia"),
        )
        assertEquals(
            UiText.Res(R.string.map_here_two, "Marco", "Sara"),
            whoIsHere(listOf(sara, marco), "giulia"),
        )
        assertEquals(
            UiText.Plural(R.plurals.map_here_many, 1, listOf("Luca", "Marco", 1)),
            whoIsHere(listOf(sara, marco, luca), "giulia"),
        )
    }

    @Test
    fun `you have phrases of your own, since "you" changes the verb in Italian`() {
        val me = member(id = "giulia")
        val marco = member(id = "marco")
        val sara = member(id = "sara")
        val luca = member(id = "luca")
        assertEquals(
            UiText.Res(R.string.map_here_two_you, "Marco"),
            whoIsHere(listOf(marco, me), "giulia"),
        )
        assertEquals(
            UiText.Plural(R.plurals.map_here_many_you, 2, listOf("Luca", 2)),
            whoIsHere(listOf(sara, marco, luca, me), "giulia"),
        )
    }

    @Test
    fun `at most two dots for who is in a place`() {
        val me = member(id = "giulia")
        val marco = member(id = "marco")
        val sara = member(id = "sara")
        val luca = member(id = "luca")
        assertEquals(emptyList<PlaceDot>(), placeDots(emptyList(), "giulia"))
        assertEquals(listOf(PlaceDot.Avatar(marco)), placeDots(listOf(marco), "giulia"))
        assertEquals(
            listOf(PlaceDot.Avatar(me), PlaceDot.Avatar(marco)),
            placeDots(listOf(marco, me), "giulia"),
        )
        assertEquals(
            listOf(PlaceDot.Avatar(luca), PlaceDot.More(2)),
            placeDots(listOf(sara, marco, luca), "giulia"),
        )
    }
}
