package com.peppeosmio.lockate.domain.anonymous_group

import com.peppeosmio.lockate.domain.Battery
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.crypto.EncryptedData

/**
 * What a member sends to the group. The position is always there, so that every record the server
 * stores is a position. The battery is sent with every position, but the history keeps none.
 */
data class MemberMessage(
    val coordinates: Coordinates,
    val activity: UserActivity,
    val battery: Battery?,
)

data class EncryptedMemberMessage(
    val coordinates: EncryptedData,
    val activity: EncryptedData,
    val battery: EncryptedData?,
)
