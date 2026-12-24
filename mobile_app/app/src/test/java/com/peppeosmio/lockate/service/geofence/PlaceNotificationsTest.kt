package com.peppeosmio.lockate.service.geofence

import com.peppeosmio.lockate.utils.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlaceNotificationsTest {
    private var now = 1_000_000L
    private val book = PlaceNotificationBook { now }

    private fun events(
        group: String,
        member: String,
        vararg texts: String,
        atMillis: Long = now,
    ) = PlaceEvents(group, group.hashCode().toLong(), "Group $group", member, raw(*texts), atMillis)

    private fun raw(vararg texts: String) = texts.map { UiText.Raw(it) }

    @Test
    fun `a new event of the same member replaces the previous one`() {
        val first = book.record(events("g1", "m1", "Mario arrived at Home"))
        now += 60_000
        val second = book.record(events("g1", "m1", "Mario left Home"))

        assertEquals(first.member.tag, second.member.tag)
        assertEquals(UiText.Raw("Mario left Home"), second.member.text)
        assertEquals(raw("Mario left Home"), second.summary.lines)
    }

    @Test
    fun `a member's notification opens the member, the summary only the group`() {
        val update = book.record(events("g1", "m1", "Mario arrived at Home"))

        assertEquals(NotificationTarget("g1".hashCode().toLong(), "m1"), update.member.target)
        assertEquals(NotificationTarget("g1".hashCode().toLong(), null), update.summary.target)
    }

    @Test
    fun `members have their own notification`() {
        val mario = book.record(events("g1", "m1", "Mario arrived at Home"))
        val luca = book.record(events("g1", "m2", "Luca left School"))

        assertNotEquals(mario.member.tag, luca.member.tag)
        assertEquals(mario.summary.tag, luca.summary.tag)
    }

    @Test
    fun `the summary lists the last event of every member, most recent first`() {
        book.record(events("g1", "m1", "Mario arrived at Home"))
        now += 60_000
        val update = book.record(events("g1", "m2", "Luca left School"))

        assertEquals(raw("Luca left School", "Mario arrived at Home"), update.summary.lines)
        assertEquals(UiText.Raw("Luca left School"), update.summary.text)
    }

    @Test
    fun `groups have their own tags, keys and summaries`() {
        val a = book.record(events("g1", "m1", "Mario arrived at Home"))
        val b = book.record(events("g2", "m1", "Mario arrived at School"))

        assertNotEquals(a.member.tag, b.member.tag)
        assertNotEquals(a.summary.tag, b.summary.tag)
        assertNotEquals(a.member.groupKey, b.member.groupKey)
        assertEquals(a.member.groupKey, a.summary.groupKey)
        assertEquals(raw("Mario arrived at School"), b.summary.lines)
        assertEquals("Group g2", b.summary.title)
    }

    @Test
    fun `an event is dropped from the summary after the timeout`() {
        book.record(events("g1", "m1", "Mario arrived at Home"))

        now += PLACE_NOTIFICATION_TIMEOUT_MILLIS - 1
        val before = book.record(events("g1", "m2", "Luca left School"))
        assertEquals(raw("Luca left School", "Mario arrived at Home"), before.summary.lines)

        now += 1
        val after = book.record(events("g1", "m3", "Anna left Work"))
        assertEquals(raw("Anna left Work", "Luca left School"), after.summary.lines)
    }

    @Test
    fun `a message with two transitions shows the last as text and both as lines`() {
        val update = book.record(events("g1", "m1", "Mario left School", "Mario arrived at Home"))

        assertEquals(UiText.Raw("Mario arrived at Home"), update.member.text)
        assertEquals(raw("Mario left School", "Mario arrived at Home"), update.member.lines)
        assertEquals(raw("Mario arrived at Home"), update.summary.lines)
    }

    @Test
    fun `a notification that arrives late has the time of the event`() {
        val eventAt = now
        now += 40 * 60_000
        val update = book.record(events("g1", "m1", "Mario arrived at Home", atMillis = eventAt))

        assertEquals(eventAt, update.member.whenMillis)
        assertEquals(eventAt, update.summary.whenMillis)
    }

    @Test
    fun `the summary follows the time of the events, not the order they arrive in`() {
        val eventAt = now
        now += 40 * 60_000
        book.record(events("g1", "m1", "Mario arrived at Home"))
        val update = book.record(events("g1", "m2", "Luca left School", atMillis = eventAt))

        assertEquals(raw("Mario arrived at Home", "Luca left School"), update.summary.lines)
        assertEquals(now, update.summary.whenMillis)
        assertEquals(eventAt, update.member.whenMillis)
    }

    @Test
    fun `an event that arrives late stays in the summary as long as its notification`() {
        val eventAt = now
        now += PLACE_NOTIFICATION_TIMEOUT_MILLIS - 1
        book.record(events("g1", "m1", "Mario arrived at Home", atMillis = eventAt))
        now += 60_000
        val update = book.record(events("g1", "m2", "Luca left School"))

        assertEquals(raw("Luca left School", "Mario arrived at Home"), update.summary.lines)
    }
}
