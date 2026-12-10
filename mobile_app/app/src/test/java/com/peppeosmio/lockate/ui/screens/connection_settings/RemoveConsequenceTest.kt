package com.peppeosmio.lockate.ui.screens.connection_settings

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.utils.UiText
import kotlinx.datetime.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class RemoveConsequenceTest {
    private val date = LocalDateTime(2026, 1, 1, 0, 0, 0)

    private fun group(name: String) =
        AnonymousGroup(
            internalId = 1,
            id = name,
            name = name,
            createdAt = date,
            joinedAt = date,
            memberName = "me",
            memberId = "me",
            memberToken = ByteArray(0),
            memberIsAGAdmin = false,
            isMember = true,
            existsRemote = true,
            sendLocation = true,
            sendPlaceEvents = true,
            notificationsMuted = false,
            key = ByteArray(0),
            connectionId = 1,
        )

    @Test
    fun `removing a server nobody uses costs nothing`() {
        assertEquals(
            UiText.Res(R.string.settings_server_remove_none),
            removeConsequence(emptyList()),
        )
    }

    @Test
    fun `one group is named`() {
        assertEquals(
            UiText.Res(R.string.settings_server_remove_one, UiText.Raw("Family")),
            removeConsequence(listOf(group("Family"))),
        )
    }

    @Test
    fun `several groups are counted`() {
        assertEquals(
            UiText.Plural(R.plurals.settings_server_remove_many, 2),
            removeConsequence(listOf(group("Family"), group("Friends"))),
        )
    }
}
