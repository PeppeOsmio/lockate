package com.peppeosmio.lockate.service.invite

import com.peppeosmio.lockate.data.anonymous_group.mappers.EncryptedDataMapper
import com.peppeosmio.lockate.data.anonymous_group.remote.ErrorResponseDto
import com.peppeosmio.lockate.data.invite.remote.CreateLinkInviteReqDto
import com.peppeosmio.lockate.data.invite.remote.LinkInviteDto
import com.peppeosmio.lockate.data.invite.remote.LinkInvitePreviewDto
import com.peppeosmio.lockate.data.invite.remote.LinkInvitesDto
import com.peppeosmio.lockate.domain.Connection
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.exceptions.InviteNotFoundException
import com.peppeosmio.lockate.exceptions.TooManyRequestsException
import com.peppeosmio.lockate.service.ConnectionService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.service.crypto.CryptoException
import com.peppeosmio.lockate.service.crypto.CryptoService
import com.peppeosmio.lockate.utils.ErrorHandler
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import kotlin.io.encoding.Base64
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** A link just made: it can't be shown again, as the phone doesn't keep its secret */
class CreatedLinkInvite(val link: InviteLink, val expiresAt: Instant)

/** An invite of the group that nobody has used yet */
class OpenLinkInvite(val lookupId: String, val inviterMemberId: String, val expiresAt: Instant)

/** What a link says before joining: the group, who invited and what is needed to join it */
class LinkInvitePreview(
    val server: String,
    val groupId: String,
    val groupKey: ByteArray,
    val joinToken: ByteArray,
    val groupName: String,
    val inviterName: String,
    val expiresAt: Instant,
)

/**
 * Invites made of a link with a secret, see `docs/architecture/invites.md`. The server keeps the
 * encrypted payload under a name derived from the secret and never sees the secret.
 */
class LinkInviteService(
    private val anonymousGroupService: AnonymousGroupService,
    private val connectionService: ConnectionService,
    private val httpClient: HttpClient,
    private val cryptoService: CryptoService,
    private val codec: LinkInviteCodec,
) {
    @Throws(TooManyRequestsException::class)
    suspend fun create(group: AnonymousGroup): CreatedLinkInvite {
        val connection = connectionService.getConnectionSettingsById(group.connectionId)
        val secret = cryptoService.generateInviteSecret()
        val keys = codec.deriveKeys(secret)
        val joinToken = cryptoService.generateJoinToken()
        val sealed =
            codec.seal(
                LinkInvitePayload(
                    groupId = group.id,
                    groupKey = group.key,
                    joinToken = joinToken,
                    groupName = group.name,
                    inviterName = group.memberName,
                ),
                keys,
            )
        val response = httpClient.post {
            url(groupInvitesUrl(connection, group))
            memberHeaders(connection, group, json = true)
            setBody(
                CreateLinkInviteReqDto(
                    lookupId = keys.lookupIdText,
                    joinToken = Base64.encode(joinToken),
                    encryptedPayload = EncryptedDataMapper.toDto(sealed),
                )
            )
        }
        response.checkStatus()
        val created = response.body<LinkInviteDto>()
        return CreatedLinkInvite(InviteLink(connection.url, secret), created.expiresAt.instant())
    }

    suspend fun listOpen(group: AnonymousGroup): List<OpenLinkInvite> {
        val connection = connectionService.getConnectionSettingsById(group.connectionId)
        val response = httpClient.get {
            url(groupInvitesUrl(connection, group))
            memberHeaders(connection, group)
        }
        response.checkStatus()
        return response.body<LinkInvitesDto>().invites.map {
            OpenLinkInvite(it.lookupId, it.inviterMemberId, it.expiresAt.instant())
        }
    }

    /**
     * An invite that is already gone (used, expired or revoked by someone else) needs no revoking
     */
    suspend fun revoke(group: AnonymousGroup, lookupId: String) {
        val connection = connectionService.getConnectionSettingsById(group.connectionId)
        val response = httpClient.delete {
            url("${groupInvitesUrl(connection, group)}/$lookupId")
            memberHeaders(connection, group)
        }
        if (response.status.value == 404 && response.errorCode() == "invite_not_found") return
        response.checkStatus()
    }

    /**
     * Reads what [link] holds, with no API key: the server hands the payload to anyone who has the
     * lookup id, and only the secret opens it.
     *
     * @throws InviteNotFoundException when the invite expired, was used or revoked, or isn't one
     */
    @Throws(InviteNotFoundException::class)
    suspend fun read(link: InviteLink): LinkInvitePreview {
        val keys = codec.deriveKeys(link.secret)
        val response = httpClient.get {
            url("${link.server}/api/v1/link-invites/${keys.lookupIdText}")
        }
        if (response.status.value == 404) throw InviteNotFoundException()
        response.checkStatus()
        val dto = response.body<LinkInvitePreviewDto>()
        val payload =
            try {
                codec.open(EncryptedDataMapper.toDomain(dto.encryptedPayload), keys)
            } catch (_: CryptoException) {
                throw InviteNotFoundException()
            }
        if (dto.anonymousGroupId != payload.groupId) throw InviteNotFoundException()
        return LinkInvitePreview(
            server = link.server,
            groupId = payload.groupId,
            groupKey = payload.groupKey,
            joinToken = payload.joinToken,
            groupName = payload.groupName,
            inviterName = payload.inviterName,
            expiresAt = dto.expiresAt.instant(),
        )
    }

    /** Joins the group of [preview] on the saved server [connectionId] as [memberName] */
    suspend fun join(
        connectionId: Long,
        preview: LinkInvitePreview,
        memberName: String,
    ): AnonymousGroup =
        anonymousGroupService.joinWithInvite(
            connectionId = connectionId,
            anonymousGroupId = preview.groupId,
            groupKey = preview.groupKey,
            joinToken = preview.joinToken,
            memberName = memberName,
        )

    private fun LocalDateTime.instant() = toInstant(TimeZone.UTC)

    private fun HttpRequestBuilder.memberHeaders(
        connection: Connection,
        group: AnonymousGroup,
        json: Boolean = false,
    ) {
        headers {
            connection.apiKey?.let { append("X-API-KEY", it) }
            if (json) append(HttpHeaders.ContentType, "application/json")
            append(
                HttpHeaders.Authorization,
                "AGMember ${group.memberId} ${Base64.encode(group.memberToken)}",
            )
        }
    }

    private suspend fun HttpResponse.errorCode(): String? =
        try {
            body<ErrorResponseDto>().error
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private suspend fun HttpResponse.checkStatus() {
        when (status.value) {
            in 200..299 -> Unit
            401,
            403 -> ErrorHandler.handleUnauthorized(this)
            404 -> ErrorHandler.handleNotFound(this)
            429 -> throw TooManyRequestsException()
            else -> ErrorHandler.handleGeneric(this)
        }
    }

    private fun groupInvitesUrl(connection: Connection, group: AnonymousGroup) =
        "${connection.url}/api/v1/anonymous-groups/${group.id}/link-invites"
}
