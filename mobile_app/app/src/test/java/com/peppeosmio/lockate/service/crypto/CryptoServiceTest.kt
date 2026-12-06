package com.peppeosmio.lockate.service.crypto

import com.peppeosmio.lockate.domain.crypto.EncryptedData
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.fail
import org.junit.Test

class CryptoServiceTest {

    private val cryptoService = CryptoService()

    @Test
    fun `encrypt then decrypt with the same key returns the original plaintext`() = runTest {
        val key = cryptoService.generateGroupKey()
        val plaintext = "hello world".toByteArray()

        val encrypted = cryptoService.encrypt(plaintext, key)
        val decrypted = cryptoService.decrypt(encrypted, key)

        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun `encrypt then decrypt with empty plaintext returns empty plaintext`() = runTest {
        val key = cryptoService.generateGroupKey()
        val plaintext = ByteArray(0)

        val encrypted = cryptoService.encrypt(plaintext, key)
        val decrypted = cryptoService.decrypt(encrypted, key)

        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun `decrypt with the wrong key throws CryptoException`() = runTest {
        val key = cryptoService.generateGroupKey()
        val wrongKey = cryptoService.generateGroupKey()
        val encrypted = cryptoService.encrypt("hello world".toByteArray(), key)

        try {
            cryptoService.decrypt(encrypted, wrongKey)
            fail("Expected CryptoException")
        } catch (e: CryptoException) {
            // expected
        }
    }

    @Test
    fun `decrypt with tampered cipherText throws CryptoException`() = runTest {
        val key = cryptoService.generateGroupKey()
        val encrypted = cryptoService.encrypt("hello world".toByteArray(), key)
        val tamperedCipherText = encrypted.cipherText.copyOf()
        tamperedCipherText[0] = (tamperedCipherText[0] + 1).toByte()
        val tampered = EncryptedData(cipherText = tamperedCipherText, iv = encrypted.iv)

        try {
            cryptoService.decrypt(tampered, key)
            fail("Expected CryptoException")
        } catch (e: CryptoException) {
            // expected
        }
    }

    @Test
    fun `decrypt with tampered iv throws CryptoException`() = runTest {
        val key = cryptoService.generateGroupKey()
        val encrypted = cryptoService.encrypt("hello world".toByteArray(), key)
        val tamperedIv = encrypted.iv.copyOf()
        tamperedIv[0] = (tamperedIv[0] + 1).toByte()
        val tampered = EncryptedData(cipherText = encrypted.cipherText, iv = tamperedIv)

        try {
            cryptoService.decrypt(tampered, key)
            fail("Expected CryptoException")
        } catch (e: CryptoException) {
            // expected
        }
    }

    @Test
    fun `two encrypt calls on the same plaintext and key produce different iv and cipherText`() =
        runTest {
            val key = cryptoService.generateGroupKey()
            val plaintext = "hello world".toByteArray()

            val first = cryptoService.encrypt(plaintext, key)
            val second = cryptoService.encrypt(plaintext, key)

            assertFalse(first.iv.contentEquals(second.iv))
            assertFalse(first.cipherText.contentEquals(second.cipherText))
        }

    @Test
    fun `generateGroupKey returns a new 32-byte key every time`() {
        val key1 = cryptoService.generateGroupKey()
        val key2 = cryptoService.generateGroupKey()

        assertEquals(32, key1.size)
        assertNotEquals(key1.toList(), key2.toList())
    }

    private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun `hkdfSha256 matches RFC 5869 test case 1`() = runTest {
        val okm =
            cryptoService.hkdfSha256(
                secret = ByteArray(22) { 0x0b },
                info = hex("f0f1f2f3f4f5f6f7f8f9"),
                size = 42,
                salt = hex("000102030405060708090a0b0c"),
            )

        assertArrayEquals(
            hex(
                "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf" +
                    "34007208d5b887185865"
            ),
            okm,
        )
    }

    @Test
    fun `hkdfSha256 with no salt and no info matches RFC 5869 test case 3`() = runTest {
        val okm =
            cryptoService.hkdfSha256(
                secret = ByteArray(22) { 0x0b },
                info = ByteArray(0),
                size = 42,
            )

        assertArrayEquals(
            hex(
                "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d" +
                    "9d201395faa4b61a96c8"
            ),
            okm,
        )
    }
}
