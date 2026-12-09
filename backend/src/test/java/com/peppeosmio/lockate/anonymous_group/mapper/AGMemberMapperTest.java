package com.peppeosmio.lockate.anonymous_group.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.peppeosmio.lockate.anonymous_group.entity.AGMemberEntity;
import com.peppeosmio.lockate.anonymous_group.entity.AGMemberLocationEntity;
import com.peppeosmio.lockate.anonymous_group.entity.AnonymousGroupEntity;
import com.peppeosmio.lockate.common.classes.EncryptedString;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AGMemberMapperTest {

  private final AGMemberMapper mapper = new AGMemberMapper(new LocationRecordMapper());

  private AnonymousGroupEntity anonymousGroupEntity;

  @BeforeEach
  void setUp() {
    anonymousGroupEntity =
        new AnonymousGroupEntity(
            UUID.randomUUID(), new EncryptedString("groupname".getBytes(), "groupiv".getBytes()));
  }

  @Test
  void toDto_withoutLastLocation_mapsFieldsAndReturnsEmptyOptional() {
    var entity =
        new AGMemberEntity(
            UUID.randomUUID(),
            new EncryptedString("name-cipher".getBytes(), "name-iv".getBytes()),
            "token".getBytes(),
            true,
            anonymousGroupEntity);

    var dto = mapper.toDto(entity);

    assertThat(dto.id()).isEqualTo(entity.getId());
    assertThat(dto.isAGAdmin()).isTrue();
    assertThat(dto.createdAt()).isEqualTo(entity.getCreatedAt());
    assertThat(dto.encryptedName().cipherText())
        .isEqualTo(Base64.getEncoder().encodeToString("name-cipher".getBytes()));
    assertThat(dto.encryptedName().iv())
        .isEqualTo(Base64.getEncoder().encodeToString("name-iv".getBytes()));
    assertThat(dto.encryptedLastLocationRecord()).isEmpty();
  }

  @Test
  void toDto_mapsTheMemberWhoInvitedIt() {
    var inviterId = UUID.randomUUID();
    var entity =
        new AGMemberEntity(
            UUID.randomUUID(),
            new EncryptedString("name-cipher".getBytes(), "name-iv".getBytes()),
            "token".getBytes(),
            false,
            anonymousGroupEntity);

    assertThat(mapper.toDto(entity).invitedByMemberId()).isNull();
    entity.setInvitedByMemberId(inviterId);
    assertThat(mapper.toDto(entity).invitedByMemberId()).isEqualTo(inviterId);
  }

  @Test
  void toDto_withLastLocation_returnsPresentOptional() {
    var entity =
        new AGMemberEntity(
            UUID.randomUUID(),
            new EncryptedString("name-cipher".getBytes(), "name-iv".getBytes()),
            "token".getBytes(),
            false,
            anonymousGroupEntity);
    var locationEntity =
        new AGMemberLocationEntity(
            new EncryptedString("coord-cipher".getBytes(), "coord-iv".getBytes()),
            new EncryptedString("activity-cipher".getBytes(), "activity-iv".getBytes()),
            entity,
            LocalDateTime.now());
    entity.setLastLocation(locationEntity);

    var dto = mapper.toDto(entity);

    assertThat(dto.encryptedLastLocationRecord()).isPresent();
    var record = dto.encryptedLastLocationRecord().get();
    assertThat(record.encryptedCoordinates().cipherText())
        .isEqualTo(Base64.getEncoder().encodeToString("coord-cipher".getBytes()));
    assertThat(record.encryptedCoordinates().iv())
        .isEqualTo(Base64.getEncoder().encodeToString("coord-iv".getBytes()));
    assertThat(record.encryptedActivity().cipherText())
        .isEqualTo(Base64.getEncoder().encodeToString("activity-cipher".getBytes()));
    assertThat(record.encryptedActivity().iv())
        .isEqualTo(Base64.getEncoder().encodeToString("activity-iv".getBytes()));
  }

  private AGMemberEntity memberWithLastLocation() {
    var entity =
        new AGMemberEntity(
            UUID.randomUUID(),
            new EncryptedString("name-cipher".getBytes(), "name-iv".getBytes()),
            "token".getBytes(),
            false,
            anonymousGroupEntity);
    entity.setLastLocation(
        new AGMemberLocationEntity(
            new EncryptedString("coord-cipher".getBytes(), "coord-iv".getBytes()),
            new EncryptedString("activity-cipher".getBytes(), "activity-iv".getBytes()),
            entity,
            LocalDateTime.now()));
    return entity;
  }

  @Test
  void toDto_withLastLocationAndBattery_putsTheBatteryInTheRecord() {
    var entity = memberWithLastLocation();
    entity.setLastBattery(
        new EncryptedString("battery-cipher".getBytes(), "battery-iv".getBytes()));

    var record = mapper.toDto(entity).encryptedLastLocationRecord().orElseThrow();

    assertThat(record.encryptedBattery().cipherText())
        .isEqualTo(Base64.getEncoder().encodeToString("battery-cipher".getBytes()));
    assertThat(record.encryptedBattery().iv())
        .isEqualTo(Base64.getEncoder().encodeToString("battery-iv".getBytes()));
  }

  @Test
  void toDto_withLastLocationAndNoBattery_hasNoBattery() {
    var record = mapper.toDto(memberWithLastLocation()).encryptedLastLocationRecord().orElseThrow();

    assertThat(record.encryptedBattery()).isNull();
  }

  @Test
  void toDto_batteryWithoutLastLocation_givesNothing() {
    var entity =
        new AGMemberEntity(
            UUID.randomUUID(),
            new EncryptedString("name-cipher".getBytes(), "name-iv".getBytes()),
            "token".getBytes(),
            false,
            anonymousGroupEntity);
    entity.setLastBattery(
        new EncryptedString("battery-cipher".getBytes(), "battery-iv".getBytes()));

    assertThat(mapper.toDto(entity).encryptedLastLocationRecord()).isEmpty();
  }
}
