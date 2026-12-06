package com.peppeosmio.lockate.data.invite.remote

import com.peppeosmio.lockate.data.anonymous_group.remote.EncryptedDataDto
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

/** [lookupId] is base64url without padding; [joinToken] is base64 like a join request's */
@Serializable
data class CreateLinkInviteReqDto(
    val lookupId: String,
    val joinToken: String,
    val encryptedPayload: EncryptedDataDto,
)

@Serializable
data class LinkInviteDto(
    val lookupId: String,
    val inviterMemberId: String,
    val expiresAt: LocalDateTime,
)

@Serializable data class LinkInvitesDto(val invites: List<LinkInviteDto>)

/** What anyone holding the link can read: the encrypted payload only the link's secret opens */
@Serializable
data class LinkInvitePreviewDto(
    val anonymousGroupId: String,
    val encryptedPayload: EncryptedDataDto,
    val expiresAt: LocalDateTime,
)
