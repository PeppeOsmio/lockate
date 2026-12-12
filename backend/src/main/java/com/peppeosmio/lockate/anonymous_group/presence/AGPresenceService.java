package com.peppeosmio.lockate.anonymous_group.presence;

import com.peppeosmio.lockate.anonymous_group.classes.AGMemberRef;
import com.peppeosmio.lockate.anonymous_group.dto.AGFrameDto;
import com.peppeosmio.lockate.anonymous_group.live.MemberLiveRepository;
import com.peppeosmio.lockate.anonymous_group.push.AGPushService;
import com.peppeosmio.lockate.anonymous_group.service.AnonymousGroupService;
import com.peppeosmio.lockate.redis.RedisService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * Tells the group when a member stops sending locations and when it starts again. The member's
 * member_live row says since when it is announced online: the first location sets it and announces
 * online, and the presence job clears it for members silent for the timeout and announces them
 * offline. Each change is one UPDATE on the row, so only one request or job run announces it.
 */
@Slf4j
@Service
public class AGPresenceService {
  // = the grey dot on the map; a still phone sends every 10 min, so two lost fixes in a row
  static final Duration TIMEOUT = Duration.ofMinutes(30);

  private final MemberLiveRepository memberLiveRepository;
  private final RedisService redisService;
  private final ObjectMapper objectMapper;
  private final AGPushService pushService;

  public AGPresenceService(
      MemberLiveRepository memberLiveRepository,
      RedisService redisService,
      ObjectMapper objectMapper,
      AGPushService pushService) {
    this.memberLiveRepository = memberLiveRepository;
    this.redisService = redisService;
    this.objectMapper = objectMapper;
    this.pushService = pushService;
  }

  /** Called after the location is kept as the member's last one */
  public void onLocation(UUID anonymousGroupId, UUID memberId) {
    if (memberLiveRepository.markOnline(memberId, LocalDateTime.now(ZoneOffset.UTC))) {
      announce(anonymousGroupId, memberId, AGFrameDto.memberPresence(memberId, true, null));
    }
  }

  /** The members announced online */
  public Set<AGMemberRef> online(List<AGMemberRef> members) {
    var online = memberLiveRepository.online(members.stream().map(AGMemberRef::memberId).toList());
    return members.stream().filter(m -> online.contains(m.memberId())).collect(Collectors.toSet());
  }

  /** The member turned sharing off: the others learn it now rather than after the timeout. */
  public void pause(UUID anonymousGroupId, UUID memberId) {
    memberLiveRepository
        .markOffline(memberId)
        .ifPresent(lastSeen -> announceOffline(anonymousGroupId, memberId, lastSeen));
  }

  /**
   * Announces offline the members that sent nothing for the timeout. The presence job runs it every
   * few minutes, so a member turns grey up to that much after the timeout.
   *
   * @return how many members went offline
   */
  public int markOfflineWhoStopped() {
    var wentOffline =
        memberLiveRepository.markOfflineSentBefore(
            LocalDateTime.now(ZoneOffset.UTC).minus(TIMEOUT));
    for (var member : wentOffline) {
      // Already committed as offline: a failed announcement can't be retried, the rest still go
      try {
        announceOffline(member.anonymousGroupId(), member.memberId(), member.lastSeen());
      } catch (RuntimeException e) {
        log.warn("[Presence] Can't announce a member offline: {}", e.getMessage());
      }
    }
    log.info("[Presence] {} members went offline", wentOffline.size());
    return wentOffline.size();
  }

  private void announceOffline(UUID anonymousGroupId, UUID memberId, LocalDateTime lastSeen) {
    announce(anonymousGroupId, memberId, AGFrameDto.memberPresence(memberId, false, lastSeen));
  }

  private void announce(UUID anonymousGroupId, UUID memberId, AGFrameDto frame) {
    redisService.publish(
        AnonymousGroupService.getRedisAGEventsChannel(anonymousGroupId),
        objectMapper.writeValueAsString(frame));
    pushService.notifyGroup(anonymousGroupId, memberId, frame);
  }

  /** How many members are online in every group */
  public long onlineCount() {
    return memberLiveRepository.countOnline();
  }
}
