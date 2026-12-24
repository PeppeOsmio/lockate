package com.peppeosmio.lockate.anonymous_group.location;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.peppeosmio.lockate.anonymous_group.dto.AGFrameDto;
import com.peppeosmio.lockate.anonymous_group.live.LocationRequestRepository;
import com.peppeosmio.lockate.anonymous_group.push.AGPushService;
import com.peppeosmio.lockate.anonymous_group.push.PushTarget;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AGLocationRequestServiceTest {
  @Mock private LocationRequestRepository repository;
  @Mock private AGPushService pushService;

  private AGLocationRequestService service;
  private final UUID groupId = UUID.randomUUID();
  private final UUID viewerId = UUID.randomUUID();
  private final PushTarget quiet = target();
  private final PushTarget recent = target();

  @BeforeEach
  void setUp() {
    service = new AGLocationRequestService(repository, pushService);
  }

  private static PushTarget target() {
    return new PushTarget(UUID.randomUUID(), "token", new byte[16], new byte[32]);
  }

  @Test
  void request_pushesOnlyToTheMembersClaimed() {
    when(pushService.isEnabled()).thenReturn(true);
    when(repository.claim(eq(groupId), eq(viewerId), any(), any()))
        .thenReturn(Set.of(quiet.memberId()));
    when(pushService.targets(groupId, viewerId)).thenReturn(List.of(quiet, recent));

    service.request(groupId, viewerId);

    verify(pushService).notifyTargets(List.of(quiet), AGFrameDto.locationRequest());
  }

  @Test
  void request_asksAgainAppsThatAskEveryFiveMinutes() {
    when(pushService.isEnabled()).thenReturn(true);
    var before = LocalDateTime.now(ZoneOffset.UTC);

    service.request(groupId, viewerId);

    var now = ArgumentCaptor.forClass(LocalDateTime.class);
    var cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
    verify(repository).claim(eq(groupId), eq(viewerId), now.capture(), cutoff.capture());
    assertThat(now.getValue()).isBetween(before, LocalDateTime.now(ZoneOffset.UTC));
    assertThat(Duration.between(cutoff.getValue(), now.getValue()))
        .isEqualTo(Duration.ofMinutes(4));
  }

  @Test
  void request_nobodyToAsk_pushesNothing() {
    when(pushService.isEnabled()).thenReturn(true);
    when(repository.claim(any(), any(), any(), any())).thenReturn(Set.of());

    service.request(groupId, viewerId);

    verify(pushService, never()).notifyTargets(any(), any());
  }

  @Test
  void request_withoutARelay_claimsNobody() {
    when(pushService.isEnabled()).thenReturn(false);

    service.request(groupId, viewerId);

    verify(repository, never()).claim(any(), any(), any(), any());
  }
}
