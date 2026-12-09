package com.peppeosmio.lockate.anonymous_group.dto;

import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import jakarta.annotation.Nullable;
import java.time.LocalDateTime;

/**
 * A member's position. {@code encryptedBattery} is null in the history, which keeps no battery, and
 * in records sent before the battery was.
 */
public record LocationRecordDto(
    EncryptedDataDto encryptedCoordinates,
    EncryptedDataDto encryptedActivity,
    @Nullable EncryptedDataDto encryptedBattery,
    LocalDateTime timestamp) {}
