package com.peppeosmio.lockate.invite;

import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A row of the link_invite table. The payload is an opaque blob and the join token is kept only as
 * a hash.
 */
public record InviteRecord(
    String lookupId,
    UUID anonymousGroupId,
    UUID inviterMemberId,
    String joinTokenHash,
    EncryptedDataDto encryptedPayload,
    LocalDateTime expiresAt) {}
