package com.peppeosmio.lockate.anonymous_group.location;

import com.peppeosmio.lockate.anonymous_group.dto.AGFrameDto;
import com.peppeosmio.lockate.anonymous_group.live.LocationRequestRepository;
import com.peppeosmio.lockate.anonymous_group.push.AGPushService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Asks the members of a group for their position while somebody looks at it: a still phone sends
 * nothing by itself. The last position the server has is the answer for everybody who looks within
 * {@link #MIN_AGE}, and a phone that doesn't answer isn't asked again before that either.
 */
@Service
public class AGLocationRequestService {
  // under the 5 minutes at which an open map asks, or an answer a second late would skip a turn
  static final Duration MIN_AGE = Duration.ofMinutes(4);

  private final LocationRequestRepository repository;
  private final AGPushService pushService;

  public AGLocationRequestService(LocationRequestRepository repository, AGPushService pushService) {
    this.repository = repository;
    this.pushService = pushService;
  }

  public void request(UUID anonymousGroupId, UUID viewerId) {
    if (!pushService.isEnabled()) {
      return;
    }
    var now = LocalDateTime.now(ZoneOffset.UTC);
    var asked = repository.claim(anonymousGroupId, viewerId, now, now.minus(MIN_AGE));
    if (asked.isEmpty()) {
      return;
    }
    var targets =
        pushService.targets(anonymousGroupId, viewerId).stream()
            .filter(target -> asked.contains(target.memberId()))
            .toList();
    pushService.notifyTargets(targets, AGFrameDto.locationRequest());
  }
}
