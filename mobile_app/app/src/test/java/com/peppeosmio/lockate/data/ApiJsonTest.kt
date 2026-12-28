package com.peppeosmio.lockate.data

import com.peppeosmio.lockate.data.anonymous_group.remote.AGFrameDto
import com.peppeosmio.lockate.data.anonymous_group.remote.AGPostLocationReqDto
import com.peppeosmio.lockate.data.anonymous_group.remote.AGPostLocationResDto
import com.peppeosmio.lockate.data.anonymous_group.remote.EncryptedDataDto
import com.peppeosmio.lockate.data.anonymous_group.remote.EncryptedLocationRecordDto
import com.peppeosmio.lockate.data.version.ServerVersionDto
import org.junit.Assert.assertEquals
import org.junit.Test

class ApiJsonTest {
    @Test
    fun `fields the app doesn't know are ignored`() {
        val frame =
            apiJson.decodeFromString<AGFrameDto>(
                """{"type":"member.left","memberId":"m1","addedLater":{"x":1}}"""
            )

        assertEquals(AGFrameDto(type = AGFrameDto.MEMBER_LEFT, memberId = "m1"), frame)
    }

    @Test
    fun `a server answers its version and the API majors it serves`() {
        assertEquals(
            ServerVersionDto(version = "0.7.0", apis = listOf(1)),
            apiJson.decodeFromString<ServerVersionDto>("""{"version":"0.7.0","apis":[1]}"""),
        )
    }

    @Test
    fun `a location post answers the places version`() {
        assertEquals(
            7L,
            apiJson.decodeFromString<AGPostLocationResDto>("""{"placesVersion":7}""").placesVersion,
        )
    }

    @Test
    fun `a location post carries its battery, place events and the places version`() {
        val blob = EncryptedDataDto(cipherText = "c", iv = "i")
        val battery = EncryptedDataDto(cipherText = "b", iv = "i")

        assertEquals(
            """{"encryptedCoordinates":{"cipherText":"c","iv":"i"},"encryptedActivity":{"cipherText":"c","iv":"i"},"encryptedBattery":{"cipherText":"b","iv":"i"},"placeEvents":[{"cipherText":"c","iv":"i"}],"placesVersion":3}""",
            apiJson.encodeToString(AGPostLocationReqDto(blob, blob, battery, listOf(blob), 3)),
        )
    }

    @Test
    fun `a location record without a battery is read with none`() {
        for (battery in listOf("", """"encryptedBattery":null,""")) {
            val record =
                apiJson.decodeFromString<EncryptedLocationRecordDto>(
                    """{"encryptedCoordinates":{"cipherText":"c","iv":"i"},"encryptedActivity":{"cipherText":"a","iv":"i"},$battery"timestamp":"2026-12-09T10:00:00"}"""
                )

            assertEquals(null, record.encryptedBattery)
        }
    }
}
