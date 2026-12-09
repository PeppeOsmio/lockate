package com.peppeosmio.lockate.anonymous_group.mapper;

import com.peppeosmio.lockate.anonymous_group.dto.LocationRecordDto;
import com.peppeosmio.lockate.anonymous_group.entity.AGMemberLocationEntity;
import com.peppeosmio.lockate.common.classes.EncryptedString;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import jakarta.annotation.Nullable;
import org.springframework.stereotype.Component;

@Component
public class LocationRecordMapper {
  /** A saved position of the history, which keeps no battery */
  public LocationRecordDto toDto(AGMemberLocationEntity entity) {
    return toDto(entity, null);
  }

  public LocationRecordDto toDto(AGMemberLocationEntity entity, @Nullable EncryptedString battery) {
    return new LocationRecordDto(
        EncryptedDataDto.fromEncryptedString(
            new EncryptedString(entity.getCoordinatesCipher(), entity.getCoordinatesIv())),
        EncryptedDataDto.fromEncryptedString(
            new EncryptedString(entity.getActivityCipher(), entity.getActivityIv())),
        battery == null ? null : EncryptedDataDto.fromEncryptedString(battery),
        entity.getTimestamp());
  }
}
