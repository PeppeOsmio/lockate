package com.peppeosmio.lockate.invite.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record LinkInviteDto(String lookupId, UUID inviterMemberId, LocalDateTime expiresAt) {}
