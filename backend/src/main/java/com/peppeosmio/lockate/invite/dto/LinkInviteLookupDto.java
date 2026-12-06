package com.peppeosmio.lockate.invite.dto;

import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import java.time.LocalDateTime;
import java.util.UUID;

public record LinkInviteLookupDto(
    UUID anonymousGroupId, EncryptedDataDto encryptedPayload, LocalDateTime expiresAt) {}
