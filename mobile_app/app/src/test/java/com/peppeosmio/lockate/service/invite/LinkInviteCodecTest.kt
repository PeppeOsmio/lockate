package com.peppeosmio.lockate.service.invite

import com.peppeosmio.lockate.service.crypto.CryptoException
import com.peppeosmio.lockate.service.crypto.CryptoService
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.fail
import org.junit.Test

class LinkInviteCodecTest {
    private val cryptoService = CryptoService()
    private val codec = LinkInviteCodec(cryptoService)

    private fun payload() =
        LinkInvitePayload(
            groupId = UUID.randomUUID().toString(),
            groupKey = cryptoService.generateGroupKey(),
            joinToken = cryptoService.generateJoinToken(),
            groupName = "Family",
            inviterName = "Anna",
        )

    @Test
    fun `the same secret gives the same keys`() = runTest {
        val secret = cryptoService.generateInviteSecret()

        val a = codec.deriveKeys(secret)
        val b = codec.deriveKeys(secret)

        assertArrayEquals(a.lookupId, b.lookupId)
        assertArrayEquals(a.payloadKey, b.payloadKey)
        assertEquals(32, a.lookupId.size)
        assertEquals(32, a.payloadKey.size)
    }

    @Test
    fun `lookupId and payloadKey of one secret are unrelated, and differ per secret`() = runTest {
        val keys = codec.deriveKeys(cryptoService.generateInviteSecret())
        val other = codec.deriveKeys(cryptoService.generateInviteSecret())

        assertFalse(keys.lookupId.contentEquals(keys.payloadKey))
        assertFalse(keys.lookupId.contentEquals(other.lookupId))
        assertFalse(keys.payloadKey.contentEquals(other.payloadKey))
    }

    @Test
    fun `lookupId and payloadKey come from HKDF with the documented labels`() = runTest {
        val secret = ByteArray(32) { it.toByte() }
        val keys = codec.deriveKeys(secret)

        assertArrayEquals(
            cryptoService.hkdfSha256(secret, "lockate-link-invite-id".toByteArray(), 32),
            keys.lookupId,
        )
        assertArrayEquals(
            cryptoService.hkdfSha256(secret, "lockate-link-invite-payload".toByteArray(), 32),
            keys.payloadKey,
        )
    }

    @Test
    fun `a payload seals to 352 bytes and opens back`() = runTest {
        val keys = codec.deriveKeys(cryptoService.generateInviteSecret())
        val payload = payload()

        val sealed = codec.seal(payload, keys)
        val opened = codec.open(sealed, keys)

        assertEquals(352, sealed.cipherText.size)
        assertEquals(12, sealed.iv.size)
        assertEquals(payload.groupId, opened.groupId)
        assertArrayEquals(payload.groupKey, opened.groupKey)
        assertArrayEquals(payload.joinToken, opened.joinToken)
        assertEquals("Family", opened.groupName)
        assertEquals("Anna", opened.inviterName)
    }

    @Test
    fun `names of any length sealed seal to the same size`() = runTest {
        val keys = codec.deriveKeys(cryptoService.generateInviteSecret())

        val short = codec.seal(payload().copy(groupName = "A", inviterName = ""), keys)
        val long =
            codec.seal(
                payload().copy(groupName = "é".repeat(40), inviterName = "x".repeat(40)),
                keys,
            )

        assertEquals(352, short.cipherText.size)
        assertEquals(352, long.cipherText.size)
    }

    @Test
    fun `the plaintext is the documented 336 bytes`() = runTest {
        val keys = codec.deriveKeys(cryptoService.generateInviteSecret())
        val payload = payload()
        val sealed = codec.seal(payload, keys)

        val plain = cryptoService.decrypt(sealed, keys.payloadKey, codec.aad(keys.lookupId))

        assertEquals(336, plain.size)
        val id = payload.groupId.replace("-", "")
        assertEquals(id, plain.copyOfRange(0, 16).joinToString("") { "%02x".format(it) })
        assertArrayEquals(payload.groupKey, plain.copyOfRange(16, 48))
        assertArrayEquals(payload.joinToken, plain.copyOfRange(48, 80))
    }

    @Test
    fun `the aad binds the payload to its lookupId`() = runTest {
        val keys = codec.deriveKeys(cryptoService.generateInviteSecret())
        val sealed = codec.seal(payload(), keys)
        val otherLookup = codec.deriveKeys(cryptoService.generateInviteSecret()).lookupId

        try {
            codec.open(sealed, LinkInviteKeys(otherLookup, keys.payloadKey))
            fail("Expected CryptoException")
        } catch (_: CryptoException) {}
    }

    @Test
    fun `another secret's key can't open the payload`() = runTest {
        val keys = codec.deriveKeys(cryptoService.generateInviteSecret())
        val sealed = codec.seal(payload(), keys)

        try {
            codec.open(sealed, codec.deriveKeys(cryptoService.generateInviteSecret()))
            fail("Expected CryptoException")
        } catch (_: CryptoException) {}
    }

    @Test
    fun `sealing twice gives different ciphertexts`() = runTest {
        val keys = codec.deriveKeys(cryptoService.generateInviteSecret())
        val payload = payload()

        assertNotEquals(
            codec.seal(payload, keys).cipherText.toList(),
            codec.seal(payload, keys).cipherText.toList(),
        )
    }
}
