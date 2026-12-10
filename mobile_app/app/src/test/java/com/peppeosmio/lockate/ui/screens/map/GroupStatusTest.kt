package com.peppeosmio.lockate.ui.screens.map

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.utils.UiText
import kotlinx.datetime.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupStatusTest {
    private val date = LocalDateTime(2026, 1, 1, 0, 0, 0)

    private fun group(sharing: Boolean = true, isMember: Boolean = true, exists: Boolean = true) =
        AnonymousGroup(
            internalId = 1,
            id = "g",
            name = "Family",
            createdAt = date,
            joinedAt = date,
            memberName = "me",
            memberId = "me",
            memberToken = ByteArray(0),
            memberIsAGAdmin = false,
            isMember = isMember,
            existsRemote = exists,
            sendLocation = sharing,
            sendPlaceEvents = true,
            notificationsMuted = false,
            key = ByteArray(0),
            connectionId = 1,
        )

    @Test
    fun `sharing and how many are in it`() {
        assertEquals(
            UiText.Res(
                R.string.map_join_dot,
                UiText.Res(R.string.map_sharing),
                UiText.Plural(R.plurals.map_members_count, 3),
            ),
            groupStatus(group(), 3),
        )
        assertEquals(
            UiText.Res(
                R.string.map_join_dot,
                UiText.Res(R.string.map_not_sharing),
                UiText.Res(R.string.map_only_you),
            ),
            groupStatus(group(sharing = false), 1),
        )
        assertEquals(UiText.Res(R.string.map_sharing), groupStatus(group(), null))
    }

    @Test
    fun `a group this phone can't use anymore says why`() {
        assertEquals(
            UiText.Res(R.string.map_group_removed),
            groupStatus(group(isMember = false), 3),
        )
        assertEquals(UiText.Res(R.string.map_group_deleted), groupStatus(group(exists = false), 3))
    }
}
