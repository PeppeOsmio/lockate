package com.peppeosmio.lockate.data.anonymous_group.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "anonymous_group",
    foreignKeys =
        [
            ForeignKey(
                entity = ConnectionEntity::class,
                parentColumns = ["id"],
                childColumns = ["connectionId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
    indices = [Index("connectionId", name = "idx_anonymous_group_connectionId")],
)
data class AnonymousGroupEntity(
    @PrimaryKey(autoGenerate = true) val internalId: Long,
    val id: String,
    val name: String,
    val createdAt: Long,
    val joinedAt: Long,
    val isMember: Boolean,
    val existsRemote: Boolean,
    val sendLocation: Boolean,
    @ColumnInfo(defaultValue = "1") val sendPlaceEvents: Boolean,
    @ColumnInfo(defaultValue = "0") val notificationsMuted: Boolean,
    val connectionId: Long,
    val memberName: String,
    val memberId: String,
    val memberTokenCipher: ByteArray,
    val memberTokenIv: ByteArray,
    val memberIsAGAdmin: Boolean,
    val keyCipher: ByteArray,
    val keyIv: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as AnonymousGroupEntity

        if (internalId != other.internalId) return false
        if (createdAt != other.createdAt) return false
        if (joinedAt != other.joinedAt) return false
        if (isMember != other.isMember) return false
        if (existsRemote != other.existsRemote) return false
        if (sendLocation != other.sendLocation) return false
        if (sendPlaceEvents != other.sendPlaceEvents) return false
        if (notificationsMuted != other.notificationsMuted) return false
        if (connectionId != other.connectionId) return false
        if (memberIsAGAdmin != other.memberIsAGAdmin) return false
        if (id != other.id) return false
        if (name != other.name) return false
        if (memberName != other.memberName) return false
        if (memberId != other.memberId) return false
        if (!memberTokenCipher.contentEquals(other.memberTokenCipher)) return false
        if (!memberTokenIv.contentEquals(other.memberTokenIv)) return false
        if (!keyCipher.contentEquals(other.keyCipher)) return false
        if (!keyIv.contentEquals(other.keyIv)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = internalId.hashCode()
        result = 31 * result + createdAt.hashCode()
        result = 31 * result + joinedAt.hashCode()
        result = 31 * result + isMember.hashCode()
        result = 31 * result + existsRemote.hashCode()
        result = 31 * result + sendLocation.hashCode()
        result = 31 * result + sendPlaceEvents.hashCode()
        result = 31 * result + notificationsMuted.hashCode()
        result = 31 * result + connectionId.hashCode()
        result = 31 * result + memberIsAGAdmin.hashCode()
        result = 31 * result + id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + memberName.hashCode()
        result = 31 * result + memberId.hashCode()
        result = 31 * result + memberTokenCipher.contentHashCode()
        result = 31 * result + memberTokenIv.contentHashCode()
        result = 31 * result + keyCipher.contentHashCode()
        result = 31 * result + keyIv.contentHashCode()
        return result
    }
}
