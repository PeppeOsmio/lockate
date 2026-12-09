package com.peppeosmio.lockate.anonymous_group.location;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.peppeosmio.lockate.anonymous_group.classes.AGMemberRef;
import com.peppeosmio.lockate.anonymous_group.configuration_properties.AGLocationConfigurationProperties;
import com.peppeosmio.lockate.anonymous_group.dto.LocationRecordDto;
import com.peppeosmio.lockate.anonymous_group.entity.AGMemberEntity;
import com.peppeosmio.lockate.anonymous_group.entity.AGMemberLocationEntity;
import com.peppeosmio.lockate.anonymous_group.entity.AnonymousGroupEntity;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGMemberNotFoundException;
import com.peppeosmio.lockate.anonymous_group.exceptions.InvalidLocationRangeException;
import com.peppeosmio.lockate.anonymous_group.mapper.LocationRecordMapper;
import com.peppeosmio.lockate.anonymous_group.repository.AGLocationRepository;
import com.peppeosmio.lockate.anonymous_group.repository.AGMemberRepository;
import com.peppeosmio.lockate.common.classes.EncryptedString;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import com.peppeosmio.lockate.redis.RedisService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class AGLastLocationServiceTest {

  @Mock private RedisService redisService;
  @Mock private ObjectMapper objectMapper;
  @Mock private AGLocationConfigurationProperties agLocationConfigurationProperties;
  @Mock private AGMemberRepository agMemberRepository;
  @Mock private AGLocationRepository agLocationRepository;
  @Mock private PlatformTransactionManager transactionManager;

  private AGLastLocationService service;

  private final UUID groupId = UUID.randomUUID();
  private final UUID memberId = UUID.randomUUID();
  private final LocalDateTime timestamp = LocalDateTime.of(2026, 11, 15, 12, 0);
  private final LocationRecordDto record = recordAt(timestamp);
  private AGMemberEntity member;

  @BeforeEach
  void setUp() {
    service =
        new AGLastLocationService(
            redisService,
            objectMapper,
            agLocationConfigurationProperties,
            agMemberRepository,
            agLocationRepository,
            new TransactionTemplate(transactionManager),
            new LocationRecordMapper());
    member =
        new AGMemberEntity(
            memberId,
            new EncryptedString("name".getBytes(), "iv".getBytes()),
            "token".getBytes(),
            false,
            new AnonymousGroupEntity(
                groupId, new EncryptedString("name".getBytes(), "iv".getBytes())));
  }

  private static EncryptedDataDto blob(int bytes) {
    var encoder = Base64.getEncoder();
    return new EncryptedDataDto(
        encoder.encodeToString(new byte[bytes]), encoder.encodeToString(new byte[12]));
  }

  private static final byte[] BATTERY = new byte[18];

  static {
    java.util.Arrays.fill(BATTERY, (byte) 7);
  }

  private static LocationRecordDto recordAt(LocalDateTime at) {
    var encoder = Base64.getEncoder();
    return new LocationRecordDto(
        blob(24),
        blob(17),
        new EncryptedDataDto(encoder.encodeToString(BATTERY), encoder.encodeToString(new byte[12])),
        at);
  }

  private String key(UUID memberId) {
    return "ag-location:" + groupId + ":" + memberId;
  }

  private String savedKey() {
    return "ag-location-saved:" + groupId + ":" + memberId;
  }

  private void stubPut(boolean dueForSaving) {
    when(agLocationConfigurationProperties.getDuration()).thenReturn(Duration.ofDays(7));
    when(agLocationConfigurationProperties.getSaveInterval()).thenReturn(Duration.ofMinutes(2));
    when(objectMapper.writeValueAsString(record)).thenReturn("{record}");
    when(redisService.setIfAbsent(savedKey(), "1", Duration.ofMinutes(2))).thenReturn(dueForSaving);
  }

  @Test
  void put_keepsTheRecordForTheRetention() {
    stubPut(false);

    service.put(groupId, memberId, record);

    verify(redisService).saveValue(key(memberId), "{record}", Duration.ofDays(7));
  }

  @Test
  void put_theFirstInTheSaveInterval_isSavedAsTheMembersLastLocation() {
    stubPut(true);
    when(agMemberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(agLocationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    service.put(groupId, memberId, record);

    var captor = ArgumentCaptor.forClass(AGMemberLocationEntity.class);
    verify(agLocationRepository).save(captor.capture());
    assertThat(captor.getValue().getTimestamp()).isEqualTo(timestamp);
    assertThat(member.getLastLocation()).isSameAs(captor.getValue());
  }

  @Test
  void put_theFirstInTheSaveInterval_savesTheBatteryOnTheMembersRow() {
    stubPut(true);
    when(agMemberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(agLocationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    service.put(groupId, memberId, record);

    assertThat(member.getBatteryCipher()).isEqualTo(BATTERY);
    assertThat(member.getBatteryIv()).isEqualTo(new byte[12]);
  }

  @Test
  void put_againWithinTheSaveInterval_isNotSaved() {
    stubPut(false);

    service.put(groupId, memberId, record);

    verifyNoInteractions(agMemberRepository, agLocationRepository);
  }

  @Test
  void put_aRecordAlreadySaved_isNotSavedAgain() throws Exception {
    stubPut(true);
    member.setLastLocation(
        new AGMemberLocationEntity(
            record.encryptedCoordinates().toEncryptedString(),
            record.encryptedActivity().toEncryptedString(),
            member,
            timestamp));
    when(agMemberRepository.findById(memberId)).thenReturn(Optional.of(member));

    service.put(groupId, memberId, record);

    verify(agLocationRepository, never()).save(any());
  }

  @Test
  void put_aMemberWhoLeft_isNotSaved() {
    stubPut(true);
    when(agMemberRepository.findById(memberId)).thenReturn(Optional.empty());

    service.put(groupId, memberId, record);

    verify(agLocationRepository, never()).save(any());
  }

  @Test
  void put_theDatabaseFailing_leavesTheSaveToTheNextPosition() {
    stubPut(true);
    when(agMemberRepository.findById(memberId))
        .thenThrow(new DataAccessResourceFailureException("down"));

    service.put(groupId, memberId, record);

    verify(redisService).deleteValue(savedKey());
  }

  @Test
  void get_returnsOnlyTheMembersWithARecord() {
    var other = UUID.randomUUID();
    when(redisService.getValues(List.of(key(memberId), key(other))))
        .thenReturn(Arrays.asList("{record}", null));
    when(objectMapper.readValue("{record}", LocationRecordDto.class)).thenReturn(record);

    var result = service.get(groupId, List.of(memberId, other));

    assertThat(result).containsExactlyEntriesOf(java.util.Map.of(memberId, record));
  }

  @Test
  void forget_deletesTheRecord() {
    service.forget(groupId, memberId);

    verify(redisService).deleteValue(key(memberId));
  }

  @Test
  void lastTimes_givesTheTimeOfEachMemberWithARecord() {
    var otherGroup = UUID.randomUUID();
    var withRecord = new AGMemberRef(groupId, memberId);
    var without = new AGMemberRef(otherGroup, UUID.randomUUID());
    when(redisService.getValues(
            List.of(key(memberId), "ag-location:" + otherGroup + ":" + without.memberId())))
        .thenReturn(Arrays.asList("{record}", null));
    when(objectMapper.readValue("{record}", LocationRecordDto.class)).thenReturn(record);

    var result = service.lastTimes(List.of(withRecord, without));

    assertThat(result).containsExactly(java.util.Map.entry(withRecord, record.timestamp()));
  }

  @Test
  void lastTimes_noMembers_asksRedisNothing() {
    assertThat(service.lastTimes(List.of())).isEmpty();
    verifyNoInteractions(redisService);
  }

  private final Instant from = Instant.parse("2026-11-15T00:00:00Z");

  private AGMemberLocationEntity saved(LocalDateTime at) {
    return new AGMemberLocationEntity(
        new EncryptedString("c".getBytes(), "i".getBytes()),
        new EncryptedString("a".getBytes(), "i".getBytes()),
        member,
        at);
  }

  @Test
  void history_returnsTheMembersRecordsOfTheRangeOldestFirst() throws Exception {
    var to = from.plus(Duration.ofDays(1));
    var start = LocalDateTime.of(2026, 11, 15, 0, 0);
    var end = LocalDateTime.of(2026, 11, 16, 0, 0);
    when(agMemberRepository.findByIdAndAnonymousGroupId(memberId, groupId))
        .thenReturn(Optional.of(member));
    when(agLocationRepository.findInRange(memberId, start, end))
        .thenReturn(List.of(saved(start.plusHours(1)), saved(start.plusHours(2))));

    var records = service.history(groupId, memberId, from, to);

    assertThat(records)
        .extracting(LocationRecordDto::timestamp)
        .containsExactly(start.plusHours(1), start.plusHours(2));
  }

  @Test
  void history_memberOfAnotherGroup_isNotFoundAndReadsNothing() {
    when(agMemberRepository.findByIdAndAnonymousGroupId(memberId, groupId))
        .thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.history(groupId, memberId, from, from.plusSeconds(60)))
        .isInstanceOf(AGMemberNotFoundException.class);
    verifyNoInteractions(agLocationRepository);
  }

  @Test
  void history_toNotAfterFrom_isInvalid() {
    assertThatThrownBy(() -> service.history(groupId, memberId, from, from))
        .isInstanceOf(InvalidLocationRangeException.class);
    assertThatThrownBy(() -> service.history(groupId, memberId, from, from.minusSeconds(1)))
        .isInstanceOf(InvalidLocationRangeException.class);
    verifyNoInteractions(agLocationRepository);
  }

  @Test
  void history_rangeOverTwoDays_isInvalid() {
    assertThatThrownBy(
            () ->
                service.history(
                    groupId, memberId, from, from.plus(Duration.ofDays(2)).plusSeconds(1)))
        .isInstanceOf(InvalidLocationRangeException.class);
  }

  @Test
  void history_rangeOfExactlyTwoDays_isAllowed() throws Exception {
    when(agMemberRepository.findByIdAndAnonymousGroupId(memberId, groupId))
        .thenReturn(Optional.of(member));

    assertThat(service.history(groupId, memberId, from, from.plus(Duration.ofDays(2)))).isEmpty();
  }
}
