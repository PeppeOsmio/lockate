package com.peppeosmio.lockate.service.invite

import com.peppeosmio.lockate.domain.crypto.EncryptedData
import com.peppeosmio.lockate.service.anonymous_group.PayloadCodec
import com.peppeosmio.lockate.service.crypto.CryptoException
import com.peppeosmio.lockate.service.crypto.CryptoService
import com.peppeosmio.lockate.service.crypto.Padding
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.io.encoding.Base64

/**
 * What a link's secret turns into: [lookupId] names the invite on the server, [payloadKey] encrypts
 * what is in it. One can't be got from the other, nor the secret from either.
 */
class LinkInviteKeys(val lookupId: ByteArray, val payloadKey: ByteArray) {
    val lookupIdText: String
        get() = LinkInviteCodec.lookupIdText(lookupId)
}

data class LinkInvitePayload(
    val groupId: String,
    val groupKey: ByteArray,
    val joinToken: ByteArray,
    val groupName: String,
    val inviterName: String,
)

/** Derives an invite's keys from its secret and seals or opens its fixed-size payload */
class LinkInviteCodec(private val cryptoService: CryptoService) {

    suspend fun deriveKeys(secret: ByteArray) =
        LinkInviteKeys(
            lookupId = cryptoService.hkdfSha256(secret, LOOKUP_ID_LABEL.toByteArray()),
            payloadKey = cryptoService.hkdfSha256(secret, PAYLOAD_KEY_LABEL.toByteArray()),
        )

    fun aad(lookupId: ByteArray) = "$AAD_PREFIX|${lookupIdText(lookupId)}".toByteArray()

    suspend fun seal(payload: LinkInvitePayload, keys: LinkInviteKeys): EncryptedData {
        val plaintext =
            ByteBuffer.allocate(PAYLOAD_BYTES)
                .put(uuidBytes(payload.groupId))
                .put(payload.groupKey)
                .put(payload.joinToken)
                .put(Padding.pad(payload.groupName.toByteArray(), PayloadCodec.NAME_SIZE))
                .put(Padding.pad(payload.inviterName.toByteArray(), PayloadCodec.NAME_SIZE))
                .array()
        return cryptoService.encrypt(plaintext, keys.payloadKey, aad(keys.lookupId))
    }

    suspend fun open(data: EncryptedData, keys: LinkInviteKeys): LinkInvitePayload {
        val plaintext = cryptoService.decrypt(data, keys.payloadKey, aad(keys.lookupId))
        if (plaintext.size != PAYLOAD_BYTES) throw CryptoException()
        val buffer = ByteBuffer.wrap(plaintext)
        val groupId = UUID(buffer.long, buffer.long).toString()
        fun take(size: Int) = ByteArray(size).also(buffer::get)
        return LinkInvitePayload(
            groupId = groupId,
            groupKey = take(KEY_BYTES),
            joinToken = take(KEY_BYTES),
            groupName = Padding.unpad(take(PayloadCodec.NAME_SIZE)).decodeToString(),
            inviterName = Padding.unpad(take(PayloadCodec.NAME_SIZE)).decodeToString(),
        )
    }

    private fun uuidBytes(id: String): ByteArray {
        val uuid = UUID.fromString(id)
        return ByteBuffer.allocate(UUID_BYTES)
            .putLong(uuid.mostSignificantBits)
            .putLong(uuid.leastSignificantBits)
            .array()
    }

    companion object {
        /** How a lookupId is written in a path, in a body and in the AAD */
        fun lookupIdText(lookupId: ByteArray): String =
            Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(lookupId)

        private const val LOOKUP_ID_LABEL = "lockate-link-invite-id"
        private const val PAYLOAD_KEY_LABEL = "lockate-link-invite-payload"
        private const val AAD_PREFIX = "lockate-link-invite-v1"
        private const val UUID_BYTES = 16
        private const val KEY_BYTES = 32
        private const val PAYLOAD_BYTES =
            UUID_BYTES + KEY_BYTES + KEY_BYTES + 2 * PayloadCodec.NAME_SIZE
    }
}
