package com.peppeosmio.lockate.service.geofence

import com.peppeosmio.lockate.utils.UiText

const val PLACE_NOTIFICATION_TIMEOUT_MILLIS = 60 * 60 * 1000L

/**
 * The texts of one member's transitions in a group, ready to be notified, and when they happened.
 */
data class PlaceEvents(
    val groupId: String,
    val groupInternalId: Long,
    val groupName: String,
    val memberId: String,
    val texts: List<UiText>,
    val atMillis: Long,
)

/** Where tapping a notification takes the map: the group, and the member when there is one. */
data class NotificationTarget(val groupInternalId: Long, val memberId: String?)

data class PlaceNotification(
    val tag: String,
    val groupKey: String,
    val title: String,
    val text: UiText,
    val lines: List<UiText>,
    val whenMillis: Long,
    val target: NotificationTarget,
)

/** What to post for an event: the member's notification and the summary of its group. */
data class PlaceNotificationUpdate(
    val member: PlaceNotification,
    val summary: PlaceNotification,
)

/**
 * Keeps the last event of every member, so a member has one notification that each new event
 * replaces, and the group has one summary with the last event of each member. Events shown for
 * [PLACE_NOTIFICATION_TIMEOUT_MILLIS] are forgotten, like the notifications that expire with them.
 * A push may come late, so when an event happened isn't when it is shown.
 */
class PlaceNotificationBook(private val now: () -> Long) {
    private class Entry(val events: PlaceEvents, val shownAtMillis: Long)

    private val groups = mutableMapOf<String, MutableMap<String, Entry>>()

    fun record(events: PlaceEvents): PlaceNotificationUpdate {
        val shownAt = now()
        forgetExpired(shownAt)
        val members = groups.getOrPut(events.groupId) { mutableMapOf() }
        members[events.memberId] = Entry(events, shownAt)
        val groupKey = "lockate.places.${events.groupId}"
        val latestFirst = members.values.map { it.events }.sortedByDescending { it.atMillis }
        val summaryLines = latestFirst.map { it.texts.last() }
        return PlaceNotificationUpdate(
            member =
                PlaceNotification(
                    tag = "place:${events.groupId}:${events.memberId}",
                    groupKey = groupKey,
                    title = events.groupName,
                    text = events.texts.last(),
                    lines = events.texts,
                    whenMillis = events.atMillis,
                    target = NotificationTarget(events.groupInternalId, events.memberId),
                ),
            summary =
                PlaceNotification(
                    tag = "place-summary:${events.groupId}",
                    groupKey = groupKey,
                    title = events.groupName,
                    text = summaryLines.first(),
                    lines = summaryLines,
                    whenMillis = latestFirst.first().atMillis,
                    target = NotificationTarget(events.groupInternalId, null),
                ),
        )
    }

    private fun forgetExpired(at: Long) {
        groups.values.forEach { members ->
            members.values.removeAll { at - it.shownAtMillis >= PLACE_NOTIFICATION_TIMEOUT_MILLIS }
        }
        groups.values.removeAll { it.isEmpty() }
    }
}
