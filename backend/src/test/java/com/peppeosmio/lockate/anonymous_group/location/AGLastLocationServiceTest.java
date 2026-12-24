package com.peppeosmio.lockate.anonymous_group.location;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import com.peppeosmio.lockate.anonymous_group.live.MemberLiveRepository;
import com.peppeosmio.lockate.anonymous_group.mapper.LocationRecordMapper;
import com.peppeosmio.lockate.anonymous_group.repository.AGLocationRepository;
import com.peppeosmio.lockate.anonymous_group.repository.AGMemberRepository;
import com.peppeosmio.lockate.common.classes.EncryptedString;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class AGLastLocationServiceTest {

  @Mock private MemberLiveRepository memberLiveRepository;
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
            memberLiveRepository,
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

  private void stubPut(boolean dueForSaving) {
    when(agLocationConfigurationProperties.getSaveInterval()).thenReturn(Duration.ofSeconds(30));
    when(memberLiveRepository.put(groupId, memberId, record, timestamp.minusSeconds(30)))
        .thenReturn(dueForSaving);
  }

  @Test
  void put_keepsTheRecordAsTheMembersLastPosition() {
    stubPut(false);

    service.put(groupId, memberId, record);

    verify(memberLiveRepository).put(groupId, memberId, record, timestamp.minusSeconds(30));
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
  void put_afterAPositionThatLasted_savesThatOneToo() {
    stubPut(true);
    var stop = recordAt(timestamp.minusHours(3));
    when(memberLiveRepository.findUnsavedSentBefore(memberId, timestamp.minusSeconds(30)))
        .thenReturn(Optional.of(stop));
    when(agMemberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(agLocationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    service.put(groupId, memberId, record);

    var captor = ArgumentCaptor.forClass(AGMemberLocationEntity.class);
    verify(agLocationRepository, times(2)).save(captor.capture());
    assertThat(captor.getAllValues())
        .extracting(AGMemberLocationEntity::getTimestamp)
        .containsExactly(stop.timestamp(), timestamp);
    assertThat(member.getLastLocation().getTimestamp()).isEqualTo(timestamp);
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
  void put_aMemberAlreadyDeleted_keepsAndSavesNothing() {
    when(agLocationConfigurationProperties.getSaveInterval()).thenReturn(Duration.ofSeconds(30));
    when(memberLiveRepository.put(groupId, memberId, record, timestamp.minusSeconds(30)))
        .thenThrow(new DataIntegrityViolationException("fk_member_live_member"));

    service.put(groupId, memberId, record);

    verifyNoInteractions(agMemberRepository, agLocationRepository);
  }

  @Test
  void put_theDatabaseFailing_leavesTheSaveToTheNextPosition() {
    stubPut(true);
    when(agMemberRepository.findById(memberId))
        .thenThrow(new DataAccessResourceFailureException("down"));

    service.put(groupId, memberId, record);

    verify(memberLiveRepository).clearSaved(memberId);
  }

  @Test
  void get_returnsTheLastPositionsOfTheGroup() {
    var other = UUID.randomUUID();
    when(memberLiveRepository.find(groupId, List.of(memberId, other)))
        .thenReturn(Map.of(memberId, record));

    var result = service.get(groupId, List.of(memberId, other));

    assertThat(result).containsExactlyEntriesOf(Map.of(memberId, record));
  }

  @Test
  void forget_deletesTheLastPosition() {
    service.forget(groupId, memberId);

    verify(memberLiveRepository).delete(memberId);
  }

  @Test
  void lastTimes_givesTheTimeOfEachMemberWithARecord() {
    var withRecord = new AGMemberRef(groupId, memberId);
    var without = new AGMemberRef(UUID.randomUUID(), UUID.randomUUID());
    when(memberLiveRepository.recordedAt(List.of(memberId, without.memberId())))
        .thenReturn(Map.of(memberId, timestamp));

    var result = service.lastTimes(List.of(withRecord, without));

    assertThat(result).containsExactly(Map.entry(withRecord, timestamp));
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
  void history_startsWithTheLastPositionBeforeTheRange() throws Exception {
    var start = LocalDateTime.of(2026, 11, 15, 0, 0);
    when(agMemberRepository.findByIdAndAnonymousGroupId(memberId, groupId))
        .thenReturn(Optional.of(member));
    when(agLocationRepository.findFirstByAgMemberIdAndTimestampBeforeOrderByTimestampDesc(
            memberId, start))
        .thenReturn(Optional.of(saved(start.minusHours(5))));
    when(agLocationRepository.findInRange(memberId, start, start.plusDays(1)))
        .thenReturn(List.of(saved(start.plusHours(9))));

    var records = service.history(groupId, memberId, from, from.plus(Duration.ofDays(1)));

    assertThat(records)
        .extracting(LocationRecordDto::timestamp)
        .containsExactly(start.minusHours(5), start.plusHours(9));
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
