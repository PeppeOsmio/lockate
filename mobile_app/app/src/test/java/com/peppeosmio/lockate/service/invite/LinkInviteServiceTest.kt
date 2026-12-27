package com.peppeosmio.lockate.service.invite

import com.peppeosmio.lockate.data.apiJson
import com.peppeosmio.lockate.domain.Connection
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.domain.crypto.EncryptedData
import com.peppeosmio.lockate.exceptions.APIException
import com.peppeosmio.lockate.exceptions.InviteNotFoundException
import com.peppeosmio.lockate.exceptions.TooManyRequestsException
import com.peppeosmio.lockate.service.ConnectionService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.service.crypto.CryptoService
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.mockk.coEvery
import io.mockk.mockk
import java.util.UUID
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class LinkInviteServiceTest {
    private val requests = mutableListOf<HttpRequestData>()
    private var status = HttpStatusCode.OK
    private var body = "{}"
    private val cryptoService = CryptoService()
    private val codec = LinkInviteCodec(cryptoService)
    private val connection =
        Connection(id = 1, name = "s", url = "https://lockate.example.org", apiKey = "key-1")
    private val connectionService =
        mockk<ConnectionService> { coEvery { getConnectionSettingsById(1) } returns connection }

    private val httpClient =
        HttpClient(
            MockEngine { request ->
                requests += request
                respond(
                    body,
                    status,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        ) {
            install(ContentNegotiation) { json(apiJson) }
        }

    private val service =
        LinkInviteService(
            anonymousGroupService = mockk<AnonymousGroupService>(),
            connectionService = connectionService,
            httpClient = httpClient,
            cryptoService = cryptoService,
            codec = codec,
        )

    private val groupId = UUID.randomUUID().toString()
    private val group =
        AnonymousGroup(
            internalId = 5,
            id = groupId,
            name = "Family",
            createdAt = now(),
            joinedAt = now(),
            memberName = "Anna",
            memberId = "member-anna",
            memberToken = byteArrayOf(1, 2, 3),
            memberIsAGAdmin = false,
            isMember = true,
            existsRemote = true,
            sendLocation = false,
            sendPlaceEvents = true,
            notificationsMuted = false,
            key = ByteArray(32) { 9 },
            connectionId = 1,
        )

    private fun now() = Clock.System.now().toLocalDateTime(TimeZone.UTC)

    private fun json(request: HttpRequestData): JsonObject =
        Json.parseToJsonElement((request.body as TextContent).text).jsonObject

    private val b64url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    @Test
    fun `creating an invite posts the lookup id, the join token and the sealed payload`() =
        runTest {
            val expires = Clock.System.now().plus(1.hours).toLocalDateTime(TimeZone.UTC)
            body = """{"lookupId":"x","inviterMemberId":"member-anna","expiresAt":"$expires"}"""
            status = HttpStatusCode.Created

            val created = service.create(group)

            val request = requests.single()
            assertEquals(HttpMethod.Post, request.method)
            assertEquals(
                "https://lockate.example.org/api/v1/anonymous-groups/$groupId/link-invites",
                request.url.toString(),
            )
            assertEquals("key-1", request.headers["X-API-KEY"])
            assertEquals(
                "AGMember member-anna ${Base64.encode(byteArrayOf(1, 2, 3))}",
                request.headers[HttpHeaders.Authorization],
            )
            val sent = json(request)
            assertEquals(setOf("lookupId", "joinToken", "encryptedPayload"), sent.keys)
            val secret = created.link.secret
            val keys = codec.deriveKeys(secret)
            assertEquals(b64url.encode(keys.lookupId), sent["lookupId"]!!.jsonPrimitive.content)
            assertEquals(32, Base64.decode(sent["joinToken"]!!.jsonPrimitive.content).size)
            val encrypted = sent["encryptedPayload"]!!.jsonObject
            assertEquals(setOf("cipherText", "iv"), encrypted.keys)
            val sealed =
                EncryptedData(
                    cipherText = Base64.decode(encrypted["cipherText"]!!.jsonPrimitive.content),
                    iv = Base64.decode(encrypted["iv"]!!.jsonPrimitive.content),
                )
            assertEquals(352, sealed.cipherText.size)
            assertEquals(12, sealed.iv.size)
            val opened = codec.open(sealed, keys)
            assertEquals(groupId, opened.groupId)
            assertEquals("Family", opened.groupName)
            assertEquals("Anna", opened.inviterName)
            assertArrayEquals(group.key, opened.groupKey)
            assertArrayEquals(
                Base64.decode(sent["joinToken"]!!.jsonPrimitive.content),
                opened.joinToken,
            )
            assertEquals("https://lockate.example.org", created.link.server)
            assertEquals(
                expires.toString(),
                created.expiresAt.toLocalDateTime(TimeZone.UTC).toString(),
            )
        }

    @Test
    fun `more than ten invites an hour is too many requests`() = runTest {
        status = HttpStatusCode.TooManyRequests
        body = """{"error":"too_many_requests"}"""

        try {
            service.create(group)
            fail("Expected TooManyRequestsException")
        } catch (_: TooManyRequestsException) {}
    }

    @Test
    fun `listing reads the open invites of the group`() = runTest {
        val expires = now()
        body =
            """{"invites":[{"lookupId":"abc","inviterMemberId":"member-bob","expiresAt":"$expires"}]}"""

        val invites = service.listOpen(group)

        val request = requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals(
            "https://lockate.example.org/api/v1/anonymous-groups/$groupId/link-invites",
            request.url.toString(),
        )
        assertEquals(1, invites.size)
        assertEquals("abc", invites[0].lookupId)
        assertEquals("member-bob", invites[0].inviterMemberId)
    }

    @Test
    fun `revoking deletes the invite by its lookup id`() = runTest {
        status = HttpStatusCode.NoContent
        body = ""

        service.revoke(group, "abc_-")

        val request = requests.single()
        assertEquals(HttpMethod.Delete, request.method)
        assertEquals(
            "https://lockate.example.org/api/v1/anonymous-groups/$groupId/link-invites/abc_-",
            request.url.toString(),
        )
        assertEquals(
            "AGMember member-anna ${Base64.encode(byteArrayOf(1, 2, 3))}",
            request.headers[HttpHeaders.Authorization],
        )
    }

    @Test
    fun `revoking an invite that is already gone is fine`() = runTest {
        status = HttpStatusCode.NotFound
        body = """{"error":"invite_not_found"}"""

        service.revoke(group, "abc")
    }

    private suspend fun sealedFor(link: InviteLink, serverGroupId: String = groupId): String {
        val keys = codec.deriveKeys(link.secret)
        val sealed =
            codec.seal(
                LinkInvitePayload(
                    groupId = groupId,
                    groupKey = group.key,
                    joinToken = ByteArray(32) { 3 },
                    groupName = "Family",
                    inviterName = "Anna",
                ),
                keys,
            )
        val expires = Clock.System.now().plus(1.hours).toLocalDateTime(TimeZone.UTC)
        return """{"anonymousGroupId":"$serverGroupId","encryptedPayload":{"cipherText":"${Base64.encode(sealed.cipherText)}","iv":"${Base64.encode(sealed.iv)}"},"expiresAt":"$expires"}"""
    }

    @Test
    fun `reading an invite needs no API key and decrypts it with the secret`() = runTest {
        val link = InviteLink("https://lockate.example.org", cryptoService.generateInviteSecret())
        body = sealedFor(link)

        val preview = service.read(link)

        val request = requests.single()
        assertEquals(HttpMethod.Get, request.method)
        val lookupId = b64url.encode(codec.deriveKeys(link.secret).lookupId)
        assertEquals(
            "https://lockate.example.org/api/v1/link-invites/$lookupId",
            request.url.toString(),
        )
        assertNull(request.headers["X-API-KEY"])
        assertNull(request.headers[HttpHeaders.Authorization])
        assertEquals(groupId, preview.groupId)
        assertEquals("Family", preview.groupName)
        assertEquals("Anna", preview.inviterName)
        assertArrayEquals(group.key, preview.groupKey)
        assertArrayEquals(ByteArray(32) { 3 }, preview.joinToken)
        assertEquals("https://lockate.example.org", preview.server)
    }

    @Test
    fun `an invite whose server group id differs from the sealed one is not found`() = runTest {
        val link = InviteLink("https://lockate.example.org", cryptoService.generateInviteSecret())
        body = sealedFor(link, serverGroupId = UUID.randomUUID().toString())

        try {
            service.read(link)
            fail("Expected InviteNotFoundException")
        } catch (_: InviteNotFoundException) {}
    }

    @Test
    fun `an unknown, expired, used or revoked invite is not found`() = runTest {
        status = HttpStatusCode.NotFound
        body = """{"error":"invite_not_found"}"""

        try {
            service.read(
                InviteLink("https://lockate.example.org", cryptoService.generateInviteSecret())
            )
            fail("Expected InviteNotFoundException")
        } catch (_: InviteNotFoundException) {}
    }

    @Test
    fun `a 404 that isn't Lockate's own doesn't say that the invite is gone`() = runTest {
        status = HttpStatusCode.NotFound
        body = "404 page not found"

        try {
            service.read(
                InviteLink("https://lockate.example.org", cryptoService.generateInviteSecret())
            )
            fail("Expected APIException")
        } catch (e: APIException) {
            assertEquals(404, e.statusCode)
        }
    }

    @Test
    fun `an invite sealed under another secret is not found either`() = runTest {
        val other = InviteLink("https://lockate.example.org", cryptoService.generateInviteSecret())
        body = sealedFor(other)

        try {
            service.read(
                InviteLink("https://lockate.example.org", cryptoService.generateInviteSecret())
            )
            fail("Expected InviteNotFoundException")
        } catch (_: InviteNotFoundException) {}
    }
}
