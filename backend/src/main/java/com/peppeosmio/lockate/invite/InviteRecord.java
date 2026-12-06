package com.peppeosmio.lockate.invite;

import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

/**
 * A link invite as stored in Redis under its lookup id. The payload is an opaque blob and the join
 * token is kept only as a hash.
 */
@RegisterReflectionForBinding
public record InviteRecord(
    String lookupId,
    UUID anonymousGroupId,
    UUID inviterMemberId,
    String joinTokenHash,
    EncryptedDataDto encryptedPayload,
    LocalDateTime expiresAt) {}
