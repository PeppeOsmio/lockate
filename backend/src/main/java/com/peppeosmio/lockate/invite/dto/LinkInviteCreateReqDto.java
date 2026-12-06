package com.peppeosmio.lockate.invite.dto;

import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** lookupId in base64url without padding, joinToken in base64 */
public record LinkInviteCreateReqDto(
    @NotBlank String lookupId,
    @NotBlank String joinToken,
    @NotNull @Valid EncryptedDataDto encryptedPayload) {}
