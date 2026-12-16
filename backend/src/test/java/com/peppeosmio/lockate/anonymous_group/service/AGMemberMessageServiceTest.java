package com.peppeosmio.lockate.anonymous_group.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.peppeosmio.lockate.anonymous_group.dto.AGMemberMessageReqDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGPlaceEventReqDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGPostLocationReqDto;
import com.peppeosmio.lockate.anonymous_group.exceptions.PlacesChangedException;
import com.peppeosmio.lockate.anonymous_group.presence.AGPresenceService;
import com.peppeosmio.lockate.anonymous_group.security.AGMemberAuthentication;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import com.peppeosmio.lockate.common.exceptions.InvalidEncryptedDataException;
import com.peppeosmio.lockate.invite.exceptions.TooManyRequestsException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

@ExtendWith(MockitoExtension.class)
class AGMemberMessageServiceTest {

  @Mock private AnonymousGroupService anonymousGroupService;
  @Mock private AGPresenceService presenceService;

  private AGMemberMessageService service;
  private final UUID groupId = UUID.randomUUID();
  private final UUID memberId = UUID.randomUUID();
  private final AGMemberAuthentication authentication = new AGMemberAuthentication(memberId);

  @BeforeEach
  void setUp() throws Exception {
    service = new AGMemberMessageService(anonymousGroupService, presenceService);
    // the version the posts below were computed on, unless a test says otherwise
    lenient().when(anonymousGroupService.getPlacesVersion(groupId)).thenReturn(PLACES_VERSION);
  }

  private static final long PLACES_VERSION = 4;

  private static EncryptedDataDto blobOfSize(int cipherTextBytes) {
    return new EncryptedDataDto(
        Base64.getEncoder().encodeToString(new byte[cipherTextBytes]),
        Base64.getEncoder().encodeToString(new byte[12]));
  }

  private static EncryptedDataDto placeEvent(byte marker) {
    var cipherText = new byte[AnonymousGroupService.PLACE_EVENT_CIPHER_BYTES];
    cipherText[0] = marker;
    return new EncryptedDataDto(
        Base64.getEncoder().encodeToString(cipherText),
        Base64.getEncoder().encodeToString(new byte[12]));
  }

  private static AGPostLocationReqDto post(List<EncryptedDataDto> placeEvents) {
    return post(placeEvents, PLACES_VERSION);
  }

  private static AGPostLocationReqDto post(List<EncryptedDataDto> placeEvents, Long placesVersion) {
    return new AGPostLocationReqDto(
        blobOfSize(AnonymousGroupService.COORDINATES_CIPHER_BYTES),
        blobOfSize(AnonymousGroupService.MEMBER_ACTIVITY_CIPHER_BYTES),
        blobOfSize(AnonymousGroupService.MEMBER_BATTERY_CIPHER_BYTES),
        placeEvents,
        placesVersion);
  }

  @Test
  void postLocation_publishesThePositionThenEachPlaceEventInOrder() throws Exception {
    var first = placeEvent((byte) 1);
    var second = placeEvent((byte) 2);
    var dto = post(List.of(first, second));

    service.postLocation(groupId, authentication, dto);

    var order = inOrder(anonymousGroupService, presenceService);
    order
        .verify(anonymousGroupService)
        .publishLocation(
            groupId,
            authentication,
            new AGMemberMessageReqDto(
                dto.encryptedCoordinates(), dto.encryptedActivity(), dto.encryptedBattery()));
    order.verify(presenceService).onLocation(groupId, memberId);
    order
        .verify(anonymousGroupService)
        .publishPlaceEvent(groupId, authentication, new AGPlaceEventReqDto(first));
    order
        .verify(anonymousGroupService)
        .publishPlaceEvent(groupId, authentication, new AGPlaceEventReqDto(second));
  }

  @Test
  void postLocation_logsTheGroupAndTheMemberAtDebug_withoutTheCipherTexts() throws Exception {
    var logger = (Logger) LoggerFactory.getLogger(AGMemberMessageService.class);
    var appender = new ListAppender<ILoggingEvent>();
    appender.start();
    logger.addAppender(appender);
    var level = logger.getLevel();
    logger.setLevel(Level.DEBUG);
    var dto = post(List.of());
    try {
      service.postLocation(groupId, authentication, dto);
    } finally {
      logger.detachAppender(appender);
      logger.setLevel(level);
    }

    assertThat(appender.list).hasSize(1);
    var event = appender.list.getFirst();
    assertThat(event.getLevel()).isEqualTo(Level.DEBUG);
    assertThat(event.getFormattedMessage())
        .contains(groupId.toString(), memberId.toString())
        .doesNotContain(dto.encryptedCoordinates().cipherText());
  }

  @Test
  void postLocation_answersTheGroupsPlacesVersion() throws Exception {

    var res = service.postLocation(groupId, authentication, post(null));

    assertThat(res.placesVersion()).isEqualTo(PLACES_VERSION);
  }

  @Test
  void postLocation_eventsOnOtherPlaces_throwsPlacesChangedAndPublishesNothing() throws Exception {

    assertThatThrownBy(
            () ->
                service.postLocation(
                    groupId,
                    authentication,
                    post(List.of(placeEvent((byte) 1)), PLACES_VERSION - 1)))
        .isInstanceOfSatisfying(
            PlacesChangedException.class,
            e -> assertThat(e.getPlacesVersion()).isEqualTo(PLACES_VERSION));
    verifyNoInteractions(presenceService);
    verify(anonymousGroupService, never()).publishLocation(any(), any(), any());
    verify(anonymousGroupService, never()).publishPlaceEvent(any(), any(), any());
  }

  @Test
  void postLocation_eventsWithoutAVersion_throwsPlacesChanged() {

    assertThatThrownBy(
            () ->
                service.postLocation(
                    groupId, authentication, post(List.of(placeEvent((byte) 1)), null)))
        .isInstanceOf(PlacesChangedException.class);
  }

  @Test
  void postLocation_noEventsOnOtherPlaces_publishesThePositionAndAnswersTheNewVersion()
      throws Exception {

    var res = service.postLocation(groupId, authentication, post(List.of(), null));

    verify(presenceService).onLocation(groupId, memberId);
    assertThat(res.placesVersion()).isEqualTo(PLACES_VERSION);
  }

  @Test
  void postLocation_withoutPlaceEvents_publishesOnlyThePosition() throws Exception {

    service.postLocation(groupId, authentication, post(null));

    verify(presenceService).onLocation(groupId, memberId);
    verify(anonymousGroupService, never()).publishPlaceEvent(any(), any(), any());
  }

  @Test
  void postLocation_tooManyPlaceEvents_throwsAndPublishesNothing() {
    var events =
        new ArrayList<>(
            Collections.nCopies(AGMemberMessageService.MAX_PLACE_EVENTS + 1, placeEvent((byte) 1)));

    assertThatThrownBy(() -> service.postLocation(groupId, authentication, post(events)))
        .isInstanceOf(InvalidEncryptedDataException.class);

    verifyNoInteractions(anonymousGroupService, presenceService);
  }

  @Test
  void postLocation_aPlaceEventOfTheWrongSize_throwsAndPublishesNothing() {
    var events = List.of(placeEvent((byte) 1), blobOfSize(20));

    assertThatThrownBy(() -> service.postLocation(groupId, authentication, post(events)))
        .isInstanceOf(InvalidEncryptedDataException.class);

    verifyNoInteractions(anonymousGroupService, presenceService);
  }

  @Test
  void postLocation_aMissingPlaceEvent_throwsAndPublishesNothing() {
    var events = new ArrayList<EncryptedDataDto>();
    events.add(null);

    assertThatThrownBy(() -> service.postLocation(groupId, authentication, post(events)))
        .isInstanceOf(InvalidEncryptedDataException.class);

    verifyNoInteractions(anonymousGroupService, presenceService);
  }

  @Test
  void postLocation_invalidPosition_touchesNeitherPresenceNorPlaceEvents() throws Exception {
    doThrow(new InvalidEncryptedDataException())
        .when(anonymousGroupService)
        .publishLocation(any(), any(), any());

    assertThatThrownBy(
            () ->
                service.postLocation(groupId, authentication, post(List.of(placeEvent((byte) 1)))))
        .isInstanceOf(InvalidEncryptedDataException.class);

    verifyNoInteractions(presenceService);
    verify(anonymousGroupService, never()).publishPlaceEvent(any(), any(), any());
  }

  @Test
  void postLocation_overTheRateLimit_throwsAndPublishesNothingMore() throws Exception {
    for (int i = 0; i < AGMemberMessageService.MAX_LOCATIONS_PER_MINUTE; i++) {
      service.postLocation(groupId, authentication, post(List.of()));
    }

    assertThatThrownBy(() -> service.postLocation(groupId, authentication, post(List.of())))
        .isInstanceOf(TooManyRequestsException.class);

    verify(presenceService, times(AGMemberMessageService.MAX_LOCATIONS_PER_MINUTE))
        .onLocation(groupId, memberId);
  }

  @Test
  void postLocation_theLimitIsPerMember() throws Exception {
    for (int i = 0; i < AGMemberMessageService.MAX_LOCATIONS_PER_MINUTE; i++) {
      service.postLocation(groupId, authentication, post(List.of()));
    }
    var other = UUID.randomUUID();

    service.postLocation(groupId, new AGMemberAuthentication(other), post(List.of()));

    verify(presenceService).onLocation(groupId, other);
  }

  @Test
  void pause_pausesThePresence() {
    service.pause(groupId, authentication);

    verify(presenceService).pause(groupId, memberId);
  }
}
