package com.peppeosmio.lockate.service.anonymous_group

import com.peppeosmio.lockate.domain.Battery
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.EncryptedMemberMessage
import com.peppeosmio.lockate.domain.anonymous_group.MemberMessage
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.anonymous_group.PlaceTransition
import com.peppeosmio.lockate.domain.anonymous_group.TransitionKind
import com.peppeosmio.lockate.service.crypto.CryptoException
import com.peppeosmio.lockate.service.crypto.CryptoService
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class PayloadCodecTest {
    private val cryptoService = CryptoService()
    private val codec = PayloadCodec(cryptoService)
    private val key = cryptoService.generateGroupKey()
    private val coordinates = Coordinates(latitude = -33.868819712345, longitude = 151.209295512345)

    private fun message(
        coordinates: Coordinates = this.coordinates,
        activity: UserActivity = UserActivity.Unknown,
        battery: Battery? = Battery(level = 62, isCharging = false),
    ) = MemberMessage(coordinates, activity, battery)

    private suspend fun assertCryptoException(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected CryptoException")
        } catch (e: CryptoException) {
            // expected
        }
    }

    @Test
    fun `the coordinates round trip to the microdegree`() = runTest {
        listOf(
                coordinates,
                Coordinates(90.0, 180.0),
                Coordinates(-90.0, -180.0),
                Coordinates(0.0, 0.0),
                Coordinates(-0.0000004, 0.0000006),
            )
            .forEach { sent ->
                val encrypted = codec.encryptMemberMessage(message(sent), key, "group", "member")
                val received =
                    codec.decryptMemberMessage(encrypted, key, "group", "member").coordinates

                assertEquals(sent.latitude, received.latitude, 0.0000005)
                assertEquals(sent.longitude, received.longitude, 0.0000005)
            }
    }

    @Test
    fun `the activity round trips`() = runTest {
        UserActivity.entries.forEach { activity ->
            val encrypted =
                codec.encryptMemberMessage(message(activity = activity), key, "group", "member")

            assertEquals(
                activity,
                codec.decryptMemberMessage(encrypted, key, "group", "member").activity,
            )
        }
    }

    @Test
    fun `every message has the same size whatever it says`() = runTest {
        val messages =
            UserActivity.entries.flatMap { activity ->
                listOf(Coordinates(0.0, 0.0), Coordinates(-89.123456, -179.654321), coordinates)
                    .map { message(it, activity) }
            }

        messages.forEach {
            val encrypted = codec.encryptMemberMessage(it, key, "group", "member")
            assertEquals(8 + CryptoService.AES_GCM_TAG_BYTES, encrypted.coordinates.cipherText.size)
            assertEquals(1 + CryptoService.AES_GCM_TAG_BYTES, encrypted.activity.cipherText.size)
        }
    }

    @Test
    fun `an activity unknown to this version is read as unknown and the position is kept`() =
        runTest {
            val sent = codec.encryptMemberMessage(message(), key, "group", "member")
            val newer =
                cryptoService.encrypt(
                    byteArrayOf(42),
                    key,
                    "lockate-member-activity-v1|group|member".toByteArray(),
                )

            val received =
                codec.decryptMemberMessage(sent.copy(activity = newer), key, "group", "member")

            assertEquals(UserActivity.Unknown, received.activity)
            assertEquals(coordinates.latitude, received.coordinates.latitude, 0.0000005)
        }

    @Test
    fun `fields of the wrong length are rejected`() = runTest {
        val sent = codec.encryptMemberMessage(message(), key, "group", "member")
        val longCoordinates =
            cryptoService.encrypt(
                ByteArray(9),
                key,
                "lockate-member-coords-v1|group|member".toByteArray(),
            )
        val emptyActivity =
            cryptoService.encrypt(
                ByteArray(0),
                key,
                "lockate-member-activity-v1|group|member".toByteArray(),
            )

        assertCryptoException {
            codec.decryptMemberMessage(
                sent.copy(coordinates = longCoordinates),
                key,
                "group",
                "member",
            )
        }
        assertCryptoException {
            codec.decryptMemberMessage(sent.copy(activity = emptyActivity), key, "group", "member")
        }
    }

    @Test
    fun `a message can't be passed off as another member's`() = runTest {
        val encrypted = codec.encryptMemberMessage(message(), key, "group", "alice")
        val bobs = codec.encryptMemberMessage(message(), key, "group", "bob")

        assertCryptoException { codec.decryptMemberMessage(encrypted, key, "group", "bob") }
        assertCryptoException {
            codec.decryptMemberMessage(
                bobs.copy(activity = encrypted.activity),
                key,
                "group",
                "bob",
            )
        }
    }

    @Test
    fun `a message can't be passed off as another group's`() = runTest {
        val encrypted = codec.encryptMemberMessage(message(), key, "group-1", "alice")

        assertCryptoException { codec.decryptMemberMessage(encrypted, key, "group-2", "alice") }
    }

    @Test
    fun `the coordinates and the activity can't be swapped`() = runTest {
        val encrypted = codec.encryptMemberMessage(message(), key, "group", "member")
        val swapped =
            EncryptedMemberMessage(
                coordinates = encrypted.activity,
                activity = encrypted.coordinates,
                battery = encrypted.battery,
            )

        assertCryptoException { codec.decryptMemberMessage(swapped, key, "group", "member") }
    }

    @Test
    fun `the battery round trips in its own field of 18 bytes`() = runTest {
        listOf(Battery(0, false), Battery(62, true), Battery(100, false)).forEach { sent ->
            val encrypted =
                codec.encryptMemberMessage(message(battery = sent), key, "group", "member")

            assertEquals(18, encrypted.battery!!.cipherText.size)
            assertEquals(1 + 16, encrypted.activity.cipherText.size)
            assertEquals(
                sent,
                codec.decryptMemberMessage(encrypted, key, "group", "member").battery,
            )
        }
    }

    @Test
    fun `a message without a battery is read with no battery`() = runTest {
        val encrypted = codec.encryptMemberMessage(message(), key, "group", "member")

        val received =
            codec.decryptMemberMessage(encrypted.copy(battery = null), key, "group", "member")

        assertNull(received.battery)
        assertEquals(UserActivity.Unknown, received.activity)
    }

    @Test
    fun `the battery can't be passed off as another member's or as the activity`() = runTest {
        val alices = codec.encryptMemberMessage(message(), key, "group", "alice")
        val bobs = codec.encryptMemberMessage(message(), key, "group", "bob")

        assertCryptoException {
            codec.decryptMemberMessage(bobs.copy(battery = alices.battery), key, "group", "bob")
        }
        assertCryptoException {
            codec.decryptMemberMessage(
                alices.copy(battery = alices.activity),
                key,
                "group",
                "alice",
            )
        }
    }

    @Test
    fun `a battery level over 100 is read as no battery`() = runTest {
        val sent = codec.encryptMemberMessage(message(), key, "group", "member")
        val tooHigh =
            cryptoService.encrypt(
                byteArrayOf(101, 0),
                key,
                "lockate-member-battery-v1|group|member".toByteArray(),
            )

        assertNull(
            codec.decryptMemberMessage(sent.copy(battery = tooHigh), key, "group", "member").battery
        )
    }

    private fun place(
        name: String = "Home",
        center: Coordinates = coordinates,
        radiusMeters: Double = 150.0,
    ) = Place(UUID.randomUUID().toString(), name, center, radiusMeters)

    @Test
    fun `a place round trips`() = runTest {
        val sent = place(name = "Scuola 😀", radiusMeters = 1999.5)

        val received =
            codec.decryptPlace(codec.encryptPlace(sent, key, "group"), key, "group", sent.id)

        assertEquals(sent.name, received.name)
        assertEquals(sent.radiusMeters, received.radiusMeters, 0.0)
        assertEquals(sent.center.latitude, received.center.latitude, 0.0000005)
        assertEquals(sent.center.longitude, received.center.longitude, 0.0000005)
    }

    @Test
    fun `every place has the same size whatever it says`() = runTest {
        val places =
            listOf(
                place(name = "A", center = Coordinates(0.0, 0.0), radiusMeters = 30.0),
                place(
                    name = "😀".repeat(PayloadCodec.MAX_NAME_CHARS / 2),
                    center = Coordinates(-89.123456, -179.654321),
                    radiusMeters = 1999.5,
                ),
                place(name = "€".repeat(PayloadCodec.MAX_NAME_CHARS)),
            )

        places.forEach {
            val encrypted = codec.encryptPlace(it, key, "group")
            assertEquals(8 + CryptoService.AES_GCM_TAG_BYTES, encrypted.coordinates.cipherText.size)
            assertEquals(8 + CryptoService.AES_GCM_TAG_BYTES, encrypted.radius.cipherText.size)
            assertEquals(
                PayloadCodec.NAME_SIZE + CryptoService.AES_GCM_TAG_BYTES,
                encrypted.name.cipherText.size,
            )
        }
    }

    @Test
    fun `a place can't be passed off under another id`() = runTest {
        val sent = place()
        val encrypted = codec.encryptPlace(sent, key, "group")
        val other = codec.encryptPlace(place(), key, "group")

        assertCryptoException {
            codec.decryptPlace(encrypted, key, "group", UUID.randomUUID().toString())
        }
        assertCryptoException {
            codec.decryptPlace(encrypted.copy(name = other.name), key, "group", sent.id)
        }
    }

    @Test
    fun `a place whose radius is not a positive number is rejected`() = runTest {
        for (radius in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val sent = place(radiusMeters = radius)
            val encrypted = codec.encryptPlace(sent, key, "group")

            assertCryptoException { codec.decryptPlace(encrypted, key, "group", sent.id) }
        }
    }

    @Test
    fun `the centre and the radius of a place can't be swapped`() = runTest {
        val sent = place()
        val encrypted = codec.encryptPlace(sent, key, "group")

        assertCryptoException {
            codec.decryptPlace(
                encrypted.copy(coordinates = encrypted.radius, radius = encrypted.coordinates),
                key,
                "group",
                sent.id,
            )
        }
    }

    @Test
    fun `a place's centre isn't a member's position`() = runTest {
        val sent = place().copy(id = "shared-id")
        val encryptedPlace = codec.encryptPlace(sent, key, "group")
        val message = codec.encryptMemberMessage(message(), key, "group", "shared-id")

        assertCryptoException {
            codec.decryptMemberMessage(
                message.copy(coordinates = encryptedPlace.coordinates),
                key,
                "group",
                "shared-id",
            )
        }
    }

    @Test
    fun `group and member names round trip`() = runTest {
        val groupName = codec.encryptGroupName("Famiglia 😀", key, "group")
        val memberName = codec.encryptMemberName("Peppe", key, "group", "member")

        assertEquals("Famiglia 😀", codec.decryptGroupName(groupName, key, "group"))
        assertEquals("Peppe", codec.decryptMemberName(memberName, key, "group", "member"))
    }

    @Test
    fun `every name has the same size whatever it says`() = runTest {
        listOf(
                "A",
                "😀".repeat(PayloadCodec.MAX_NAME_CHARS / 2),
                "€".repeat(PayloadCodec.MAX_NAME_CHARS),
            )
            .forEach {
                val size = PayloadCodec.NAME_SIZE + CryptoService.AES_GCM_TAG_BYTES
                assertEquals(size, codec.encryptGroupName(it, key, "group").cipherText.size)
                assertEquals(
                    size,
                    codec.encryptMemberName(it, key, "group", "member").cipherText.size,
                )
            }
    }

    @Test
    fun `a member's name can't be passed off as another member's or as the group's`() = runTest {
        val name = codec.encryptMemberName("Peppe", key, "group", "member")

        assertCryptoException { codec.decryptMemberName(name, key, "group", "other-member") }
        assertCryptoException { codec.decryptMemberName(name, key, "other-group", "member") }
        assertCryptoException { codec.decryptGroupName(name, key, "group") }
    }

    @Test
    fun `a group's name can't be passed off as another group's or as a member's`() = runTest {
        val name = codec.encryptGroupName("Famiglia", key, "group")

        assertCryptoException { codec.decryptGroupName(name, key, "other-group") }
        assertCryptoException { codec.decryptMemberName(name, key, "group", "member") }
    }

    @Test
    fun `a name of another size or without its padding is rejected`() = runTest {
        for (bytes in listOf("Peppe".toByteArray(), ByteArray(PayloadCodec.NAME_SIZE))) {
            val unpadded =
                cryptoService.encrypt(bytes, key, "lockate-group-name-v1|group".toByteArray())

            assertCryptoException { codec.decryptGroupName(unpadded, key, "group") }
        }
    }

    @Test
    fun `a place event round trips`() = runTest {
        val placeId = UUID.randomUUID().toString()
        TransitionKind.entries.forEach { kind ->
            val encrypted =
                codec.encryptPlaceEvent(PlaceTransition(placeId, kind), key, "group", "member")

            assertEquals(
                PlaceTransition(placeId, kind),
                codec.decryptPlaceEvent(encrypted, key, "group", "member"),
            )
            assertEquals(17 + CryptoService.AES_GCM_TAG_BYTES, encrypted.cipherText.size)
        }
    }

    @Test
    fun `a place event can't be passed off as another member's or another group's`() = runTest {
        val event =
            codec.encryptPlaceEvent(
                PlaceTransition(UUID.randomUUID().toString(), TransitionKind.Enter),
                key,
                "group",
                "member",
            )

        assertCryptoException { codec.decryptPlaceEvent(event, key, "group", "other-member") }
        assertCryptoException { codec.decryptPlaceEvent(event, key, "other-group", "member") }
    }

    @Test
    fun `a place event with an unknown kind is rejected`() = runTest {
        val unknownKind =
            cryptoService.encrypt(
                ByteArray(17).also { it[16] = 2 },
                key,
                "lockate-circle-event-v1|group|member".toByteArray(),
            )

        assertCryptoException { codec.decryptPlaceEvent(unknownKind, key, "group", "member") }
    }
}
