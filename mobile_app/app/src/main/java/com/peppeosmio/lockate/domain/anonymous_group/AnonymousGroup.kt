package com.peppeosmio.lockate.domain.anonymous_group

import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

@Serializable
data class AnonymousGroup(
    val internalId: Long,
    val id: String,
    val name: String,
    val createdAt: LocalDateTime,
    val joinedAt: LocalDateTime,
    val memberName: String,
    val memberId: String,
    val memberToken: ByteArray,
    val memberIsAGAdmin: Boolean,
    val isMember: Boolean,
    val existsRemote: Boolean,
    val sendLocation: Boolean,
    /** Whether this phone tells the group when it arrives at or leaves a place */
    val sendPlaceEvents: Boolean,
    /** Whether this phone keeps quiet about the whole group */
    val notificationsMuted: Boolean,
    val key: ByteArray,
    val connectionId: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as AnonymousGroup

        if (internalId != other.internalId) return false
        if (memberIsAGAdmin != other.memberIsAGAdmin) return false
        if (isMember != other.isMember) return false
        if (existsRemote != other.existsRemote) return false
        if (sendLocation != other.sendLocation) return false
        if (sendPlaceEvents != other.sendPlaceEvents) return false
        if (notificationsMuted != other.notificationsMuted) return false
        if (connectionId != other.connectionId) return false
        if (id != other.id) return false
        if (name != other.name) return false
        if (createdAt != other.createdAt) return false
        if (joinedAt != other.joinedAt) return false
        if (memberName != other.memberName) return false
        if (memberId != other.memberId) return false
        if (!memberToken.contentEquals(other.memberToken)) return false
        if (!key.contentEquals(other.key)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = internalId.hashCode()
        result = 31 * result + memberIsAGAdmin.hashCode()
        result = 31 * result + isMember.hashCode()
        result = 31 * result + existsRemote.hashCode()
        result = 31 * result + sendLocation.hashCode()
        result = 31 * result + sendPlaceEvents.hashCode()
        result = 31 * result + notificationsMuted.hashCode()
        result = 31 * result + connectionId.hashCode()
        result = 31 * result + id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + createdAt.hashCode()
        result = 31 * result + joinedAt.hashCode()
        result = 31 * result + memberName.hashCode()
        result = 31 * result + memberId.hashCode()
        result = 31 * result + memberToken.contentHashCode()
        result = 31 * result + key.contentHashCode()
        return result
    }
}
