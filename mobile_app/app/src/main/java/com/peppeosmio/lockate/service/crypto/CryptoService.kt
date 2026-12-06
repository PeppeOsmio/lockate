package com.peppeosmio.lockate.service.crypto

import com.peppeosmio.lockate.domain.crypto.EncryptedData
import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.BinarySize.Companion.bytes
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CryptoService() {

    companion object {
        const val GROUP_KEY_BYTES = 32
        const val INVITE_SECRET_BYTES = 32
        const val JOIN_TOKEN_BYTES = 32
        const val AES_GCM_IV_BYTES = 12
        const val AES_GCM_TAG_BITS = 128
        const val AES_GCM_TAG_BYTES = AES_GCM_TAG_BITS / 8
    }

    private fun getRandomBytes(length: Int = 32): ByteArray {
        val bytes = ByteArray(length)
        CryptographyRandom.nextBytes(bytes)
        return bytes
    }

    /** The group's AES-256 key: random, and shared with new members only through invites */
    fun generateGroupKey(): ByteArray {
        return getRandomBytes(GROUP_KEY_BYTES)
    }

    /** The 32 random bytes of an invite link: everything else of the invite derives from them */
    fun generateInviteSecret(): ByteArray {
        return getRandomBytes(INVITE_SECRET_BYTES)
    }

    /** The single-use token that lets an invitee join; the server keeps only its SHA-256 */
    fun generateJoinToken(): ByteArray {
        return getRandomBytes(JOIN_TOKEN_BYTES)
    }

    /** HKDF-SHA256 (RFC 5869): [size] bytes from [secret], told apart from other uses by [info] */
    suspend fun hkdfSha256(
        secret: ByteArray,
        info: ByteArray,
        size: Int = 32,
        salt: ByteArray = ByteArray(0),
    ): ByteArray =
        withContext(Dispatchers.Default) {
            CryptographyProvider.Default.get(HKDF)
                .secretDerivation(SHA256, size.bytes, salt, info)
                .deriveSecretToByteArray(secret)
        }

    private fun getIv(): ByteArray {
        return getRandomBytes(AES_GCM_IV_BYTES)
    }

    @OptIn(DelicateCryptographyApi::class)
    suspend fun encrypt(
        data: ByteArray,
        key: ByteArray,
        associatedData: ByteArray? = null,
    ): EncryptedData =
        withContext(Dispatchers.Default) {
            val provider = CryptographyProvider.Default
            val ivBytes = getIv()
            val gcmBlockCipher = provider.get(AES.GCM)
            val parsedKey =
                gcmBlockCipher
                    .keyDecoder()
                    .decodeFromByteArray(format = AES.Key.Format.RAW, bytes = key)
            try {
                val cipherText =
                    parsedKey
                        .cipher(AES_GCM_TAG_BITS.bits)
                        .encryptWithIv(
                            iv = ivBytes,
                            plaintext = data,
                            associatedData = associatedData,
                        )
                EncryptedData(
                    cipherText = cipherText,
                    iv = ivBytes,
                )
            } catch (e: Exception) {
                throw CryptoException()
            }
        }

    @OptIn(DelicateCryptographyApi::class)
    suspend fun decrypt(
        encryptedData: EncryptedData,
        key: ByteArray,
        associatedData: ByteArray? = null,
    ): ByteArray =
        withContext(Dispatchers.Default) {
            val provider = CryptographyProvider.Default
            val gcmBlockCipher = provider.get(AES.GCM)
            val parsedKey =
                gcmBlockCipher
                    .keyDecoder()
                    .decodeFromByteArray(format = AES.Key.Format.RAW, bytes = key)
            try {
                val output =
                    parsedKey
                        .cipher(AES_GCM_TAG_BITS.bits)
                        .decryptWithIv(
                            iv = encryptedData.iv,
                            ciphertext = encryptedData.cipherText,
                            associatedData = associatedData,
                        )
                output
            } catch (e: Exception) {
                throw CryptoException()
            }
        }
}
