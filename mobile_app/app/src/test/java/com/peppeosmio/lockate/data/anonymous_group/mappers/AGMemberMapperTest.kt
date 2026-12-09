package com.peppeosmio.lockate.data.anonymous_group.mappers

import com.peppeosmio.lockate.data.anonymous_group.database.AGMemberEntity
import com.peppeosmio.lockate.data.anonymous_group.remote.EncryptedAGMemberDto
import com.peppeosmio.lockate.data.anonymous_group.remote.EncryptedDataDto
import com.peppeosmio.lockate.data.apiJson
import com.peppeosmio.lockate.domain.Battery
import com.peppeosmio.lockate.service.anonymous_group.PayloadCodec
import io.mockk.coEvery
import io.mockk.mockk
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AGMemberMapperTest {

    @OptIn(ExperimentalTime::class)
    @Test
    fun `entityToDomain then domainToEntity round trip preserves scalar fields`() {
        val createdAt = LocalDateTime(2026, 7, 12, 14, 30, 5)
        val entity =
            AGMemberEntity(
                internalId = 1L,
                id = "member-1",
                name = "Alice",
                createdAt = createdAt.toInstant(TimeZone.UTC).toEpochMilliseconds(),
                lastLatitude = 40.8517746,
                lastLongitude = 14.2681244,
                lastSeen = createdAt.toInstant(TimeZone.UTC).toEpochMilliseconds(),
                lastActivity = "InVehicle",
                lastBatteryLevel = 62,
                lastBatteryCharging = true,
                isAGAdmin = true,
                anonymousGroupInternalId = 2L,
            )

        val domain = AGMemberMapper.entityToDomain(entity)
        assertEquals(Battery(level = 62, isCharging = true), domain.lastLocationRecord!!.battery)
        val roundTripped = AGMemberMapper.domainToEntity(domain, anonymousGroupInternalId = 2L)

        assertEquals(entity, roundTripped)
    }

    @Test
    fun `entityToDomain maps a null lastLatitude to a null lastLocationRecord`() {
        val entity =
            AGMemberEntity(
                internalId = 1L,
                id = "member-1",
                name = "Alice",
                createdAt = 0L,
                lastLatitude = null,
                lastLongitude = null,
                lastSeen = null,
                lastActivity = "Unknown",
                isAGAdmin = false,
                anonymousGroupInternalId = 2L,
            )

        val domain = AGMemberMapper.entityToDomain(entity)

        assertNull(domain.lastLocationRecord)
    }

    @Test
    fun `dtoToDomain decrypts the member name and internalId is always 0`() = runTest {
        val payloadCodec = mockk<PayloadCodec>()
        val key = "key".toByteArray()
        coEvery { payloadCodec.decryptMemberName(any(), key, "group-1", "member-1") } returns
            "Alice"
        val createdAt = LocalDateTime(2026, 7, 12, 14, 30, 5)
        val dto =
            EncryptedAGMemberDto(
                id = "member-1",
                encryptedName = EncryptedDataDto(cipherText = "", iv = ""),
                createdAt = createdAt,
                encryptedLastLocationRecord = null,
                isAGAdmin = true,
            )

        val result = AGMemberMapper.dtoToDomain(dto, payloadCodec, key, groupId = "group-1")

        assertEquals(0L, result.internalId)
        assertEquals("Alice", result.name)
        assertEquals("member-1", result.id)
        assertEquals(createdAt, result.createdAt)
        assertNull(result.lastLocationRecord)
        assertEquals(true, result.isAGAdmin)
    }

    @Test
    fun `the member who invited a member survives the dto, the domain and the entity`() = runTest {
        val payloadCodec = mockk<PayloadCodec>()
        coEvery { payloadCodec.decryptMemberName(any(), any(), any(), any()) } returns "Bob"
        val dto =
            EncryptedAGMemberDto(
                id = "member-2",
                encryptedName = EncryptedDataDto(cipherText = "", iv = ""),
                createdAt = LocalDateTime(2026, 7, 12, 14, 30, 5),
                encryptedLastLocationRecord = null,
                isAGAdmin = false,
                invitedByMemberId = "member-1",
            )

        val domain = AGMemberMapper.dtoToDomain(dto, payloadCodec, ByteArray(32), "group-1")
        val entity = AGMemberMapper.domainToEntity(domain, anonymousGroupInternalId = 2L)

        assertEquals("member-1", domain.invitedByMemberId)
        assertEquals("member-1", entity.invitedByMemberId)
        assertEquals("member-1", AGMemberMapper.entityToDomain(entity).invitedByMemberId)
    }

    @Test
    fun `a member who didn't join through a link has no inviter`() = runTest {
        val payloadCodec = mockk<PayloadCodec>()
        coEvery { payloadCodec.decryptMemberName(any(), any(), any(), any()) } returns "Anna"
        val dto =
            apiJson.decodeFromString<EncryptedAGMemberDto>(
                """{"id":"member-1","encryptedName":{"cipherText":"","iv":""},"createdAt":"2026-07-12T14:30:05","encryptedLastLocationRecord":null,"isAGAdmin":true}"""
            )

        val domain = AGMemberMapper.dtoToDomain(dto, payloadCodec, ByteArray(32), "group-1")

        assertNull(dto.invitedByMemberId)
        assertNull(domain.invitedByMemberId)
    }

    @Test
    fun `the dto reads the inviter the server sends`() {
        val dto =
            apiJson.decodeFromString<EncryptedAGMemberDto>(
                """{"id":"member-2","encryptedName":{"cipherText":"","iv":""},"createdAt":"2026-07-12T14:30:05","encryptedLastLocationRecord":null,"isAGAdmin":false,"invitedByMemberId":"member-1"}"""
            )

        assertEquals("member-1", dto.invitedByMemberId)
    }
}
