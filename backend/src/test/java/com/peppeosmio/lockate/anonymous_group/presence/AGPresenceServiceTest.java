package com.peppeosmio.lockate.anonymous_group.presence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.peppeosmio.lockate.anonymous_group.classes.AGMemberRef;
import com.peppeosmio.lockate.anonymous_group.dto.AGFrameDto;
import com.peppeosmio.lockate.anonymous_group.live.MemberLiveRepository;
import com.peppeosmio.lockate.anonymous_group.live.MemberLiveRepository.WentOffline;
import com.peppeosmio.lockate.anonymous_group.push.AGPushService;
import com.peppeosmio.lockate.redis.RedisService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class AGPresenceServiceTest {

  @Mock private MemberLiveRepository memberLiveRepository;
  @Mock private RedisService redisService;
  @Mock private AGPushService pushService;

  private final ObjectMapper objectMapper = new ObjectMapper();
  private AGPresenceService service;
  private final UUID groupId = UUID.randomUUID();
  private final UUID memberId = UUID.randomUUID();
  private final String events = "ag-" + groupId + "-events";

  @BeforeEach
  void setUp() {
    service = new AGPresenceService(memberLiveRepository, redisService, objectMapper, pushService);
  }

  @Test
  void timeout_matchesTheGreyDotAndOutlivesTwoLostStillFixes() {
    assertThat(AGPresenceService.TIMEOUT).isEqualTo(Duration.ofMinutes(30));
  }

  private AGFrameDto published() {
    var captor = ArgumentCaptor.forClass(String.class);
    verify(redisService).publish(eq(events), captor.capture());
    return objectMapper.readValue(captor.getValue(), AGFrameDto.class);
  }

  @Test
  void onLocation_memberWasOffline_announcesOnline() {
    when(memberLiveRepository.markOnline(eq(memberId), any())).thenReturn(true);

    service.onLocation(groupId, memberId);

    var frame = published();
    assertThat(frame.type()).isEqualTo(AGFrameDto.MEMBER_PRESENCE);
    assertThat(frame.memberId()).isEqualTo(memberId);
    assertThat(frame.online()).isTrue();
    verify(pushService).notifyGroup(groupId, memberId, frame);
  }

  @Test
  void onLocation_marksOnlineAtTheCurrentTime() {
    var before = LocalDateTime.now(ZoneOffset.UTC);

    service.onLocation(groupId, memberId);

    var captor = ArgumentCaptor.forClass(LocalDateTime.class);
    verify(memberLiveRepository).markOnline(eq(memberId), captor.capture());
    assertThat(captor.getValue()).isBetween(before, LocalDateTime.now(ZoneOffset.UTC));
  }

  @Test
  void onLocation_memberAlreadyOnline_announcesNothing() {
    when(memberLiveRepository.markOnline(eq(memberId), any())).thenReturn(false);

    service.onLocation(groupId, memberId);

    verify(redisService, never()).publish(anyString(), anyString());
    verifyNoInteractions(pushService);
  }

  @Test
  void pause_memberOnline_announcesOfflineAtOnce() {
    var lastSeen = LocalDateTime.of(2026, 11, 8, 12, 3);
    when(memberLiveRepository.markOffline(memberId)).thenReturn(Optional.of(lastSeen));

    service.pause(groupId, memberId);

    var frame = published();
    assertThat(frame.online()).isFalse();
    assertThat(frame.lastSeen()).isEqualTo(lastSeen);
    verify(pushService).notifyGroup(groupId, memberId, frame);
  }

  @Test
  void pause_memberNotOnline_announcesNothing() {
    when(memberLiveRepository.markOffline(memberId)).thenReturn(Optional.empty());

    service.pause(groupId, memberId);

    verify(redisService, never()).publish(anyString(), anyString());
    verifyNoInteractions(pushService);
  }

  @Test
  void markOfflineWhoStopped_announcesEachMemberSilentForTheTimeout() {
    var other = UUID.randomUUID();
    var otherGroup = UUID.randomUUID();
    var lastSeen = LocalDateTime.of(2026, 11, 8, 12, 3);
    when(memberLiveRepository.markOfflineSentBefore(any()))
        .thenReturn(
            List.of(
                new WentOffline(groupId, memberId, lastSeen),
                new WentOffline(otherGroup, other, lastSeen)));
    var before = LocalDateTime.now(ZoneOffset.UTC);

    var count = service.markOfflineWhoStopped();

    assertThat(count).isEqualTo(2);
    var cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
    verify(memberLiveRepository).markOfflineSentBefore(cutoff.capture());
    assertThat(cutoff.getValue())
        .isBetween(
            before.minus(AGPresenceService.TIMEOUT),
            LocalDateTime.now(ZoneOffset.UTC).minus(AGPresenceService.TIMEOUT));
    var frame = published();
    assertThat(frame.online()).isFalse();
    assertThat(frame.lastSeen()).isEqualTo(lastSeen);
    verify(pushService).notifyGroup(groupId, memberId, frame);
    verify(redisService).publish(eq("ag-" + otherGroup + "-events"), anyString());
    verify(pushService).notifyGroup(eq(otherGroup), eq(other), any());
    verify(redisService, times(2)).publish(anyString(), anyString());
  }

  @Test
  void markOfflineWhoStopped_aFailingAnnouncement_stillAnnouncesTheOthers() {
    var other = UUID.randomUUID();
    var lastSeen = LocalDateTime.of(2026, 11, 8, 12, 3);
    when(memberLiveRepository.markOfflineSentBefore(any()))
        .thenReturn(
            List.of(
                new WentOffline(groupId, memberId, lastSeen),
                new WentOffline(groupId, other, lastSeen)));
    org.mockito.Mockito.doThrow(new RedisConnectionFailureException("down"))
        .doNothing()
        .when(redisService)
        .publish(eq(events), anyString());

    assertThat(service.markOfflineWhoStopped()).isEqualTo(2);

    verify(pushService).notifyGroup(eq(groupId), eq(other), any());
  }

  @Test
  void markOfflineWhoStopped_nobody_announcesNothing() {
    when(memberLiveRepository.markOfflineSentBefore(any())).thenReturn(List.of());

    assertThat(service.markOfflineWhoStopped()).isZero();

    verifyNoInteractions(redisService, pushService);
  }

  @Test
  void online_returnsTheMembersAnnouncedOnline() {
    var online = new AGMemberRef(groupId, memberId);
    var offline = new AGMemberRef(groupId, UUID.randomUUID());
    when(memberLiveRepository.online(List.of(memberId, offline.memberId())))
        .thenReturn(Set.of(memberId));

    assertThat(service.online(List.of(online, offline))).containsExactly(online);
  }

  @Test
  void onlineCount_countsTheMembersAnnouncedOnline() {
    when(memberLiveRepository.countOnline()).thenReturn(3L);

    assertThat(service.onlineCount()).isEqualTo(3);
  }
}
