package com.peppeosmio.lockate.anonymous_group.location;

import com.peppeosmio.lockate.anonymous_group.classes.AGMemberRef;
import com.peppeosmio.lockate.anonymous_group.configuration_properties.AGLocationConfigurationProperties;
import com.peppeosmio.lockate.anonymous_group.dto.LocationRecordDto;
import com.peppeosmio.lockate.anonymous_group.entity.AGMemberLocationEntity;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGMemberNotFoundException;
import com.peppeosmio.lockate.anonymous_group.exceptions.InvalidLocationRangeException;
import com.peppeosmio.lockate.anonymous_group.live.MemberLiveRepository;
import com.peppeosmio.lockate.anonymous_group.mapper.LocationRecordMapper;
import com.peppeosmio.lockate.anonymous_group.repository.AGLocationRepository;
import com.peppeosmio.lockate.anonymous_group.repository.AGMemberRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Every member's last position, kept in the member_live table so a snapshot gives it at once, and
 * saved to the history at most once every save interval per member, by the post that comes first in
 * it.
 */
@Slf4j
@Service
public class AGLastLocationService {

  private final MemberLiveRepository memberLiveRepository;
  private final AGLocationConfigurationProperties agLocationConfigurationProperties;
  private final AGMemberRepository agMemberRepository;
  private final AGLocationRepository agLocationRepository;
  private final TransactionTemplate transactionTemplate;
  private final LocationRecordMapper locationRecordMapper;

  public AGLastLocationService(
      MemberLiveRepository memberLiveRepository,
      AGLocationConfigurationProperties agLocationConfigurationProperties,
      AGMemberRepository agMemberRepository,
      AGLocationRepository agLocationRepository,
      TransactionTemplate transactionTemplate,
      LocationRecordMapper locationRecordMapper) {
    this.memberLiveRepository = memberLiveRepository;
    this.agLocationConfigurationProperties = agLocationConfigurationProperties;
    this.agMemberRepository = agMemberRepository;
    this.agLocationRepository = agLocationRepository;
    this.transactionTemplate = transactionTemplate;
    this.locationRecordMapper = locationRecordMapper;
  }

  private static final Duration MAX_HISTORY_RANGE = Duration.ofDays(2);

  /**
   * Keeps the record as the member's last position and, if it is the first in the save interval,
   * saves it to the history too, after the one before it if that lasted longer than the interval:
   * it is a stop, and came too soon after a saved one to be saved then. The save happens inside the
   * request: Cloud Run and other serverless hosts stop the CPU once the response is sent.
   */
  public void put(UUID anonymousGroupId, UUID memberId, LocationRecordDto record) {
    var saveDueBefore =
        record.timestamp().minus(agLocationConfigurationProperties.getSaveInterval());
    var stop = memberLiveRepository.findUnsavedSentBefore(memberId, saveDueBefore);
    boolean dueForSaving;
    try {
      dueForSaving = memberLiveRepository.put(anonymousGroupId, memberId, record, saveDueBefore);
    } catch (DataIntegrityViolationException e) {
      // The member left between the authentication and now
      return;
    }
    if (!dueForSaving) {
      return;
    }
    try {
      transactionTemplate.executeWithoutResult(
          status -> {
            stop.ifPresent(position -> save(memberId, position));
            save(memberId, record);
          });
    } catch (DataAccessException e) {
      // The position is published and kept as the last one anyway, and the next post is saved. The
      // stop before it, which member_live no longer holds, is lost: it's too rare to keep a queue.
      memberLiveRepository.clearSaved(memberId);
      log.warn("[Location] Can't save a position: {}", e.getMessage());
    }
  }

  private void save(UUID memberId, LocationRecordDto record) {
    // a member who left is gone; a record older than the saved one changes nothing
    agMemberRepository
        .findById(memberId)
        .filter(
            m ->
                m.getLastLocation() == null
                    || record.timestamp().isAfter(m.getLastLocation().getTimestamp()))
        .ifPresent(
            member -> {
              member.setLastLocation(
                  agLocationRepository.save(
                      new AGMemberLocationEntity(
                          record.encryptedCoordinates().toEncryptedString(),
                          record.encryptedActivity().toEncryptedString(),
                          member,
                          record.timestamp())));
              member.setLastBattery(record.encryptedBattery().toEncryptedString());
            });
  }

  /**
   * The member's saved positions from {@code from} (included) to {@code to} (excluded), oldest
   * first, after the last one before {@code from}, if any: the member may still be there when the
   * range begins. The member must be in the group.
   */
  public List<LocationRecordDto> history(
      UUID anonymousGroupId, UUID memberId, Instant from, Instant to)
      throws AGMemberNotFoundException, InvalidLocationRangeException {
    if (!to.isAfter(from) || Duration.between(from, to).compareTo(MAX_HISTORY_RANGE) > 0) {
      throw new InvalidLocationRangeException();
    }
    agMemberRepository
        .findByIdAndAnonymousGroupId(memberId, anonymousGroupId)
        .orElseThrow(() -> new AGMemberNotFoundException(memberId));
    var start = LocalDateTime.ofInstant(from, ZoneOffset.UTC);
    return Stream.concat(
            agLocationRepository
                .findFirstByAgMemberIdAndTimestampBeforeOrderByTimestampDesc(memberId, start)
                .stream(),
            agLocationRepository
                .findInRange(memberId, start, LocalDateTime.ofInstant(to, ZoneOffset.UTC))
                .stream())
        .map(locationRecordMapper::toDto)
        .toList();
  }

  /** The last position of each of the members that has one */
  public Map<UUID, LocationRecordDto> get(UUID anonymousGroupId, List<UUID> memberIds) {
    return memberLiveRepository.find(anonymousGroupId, memberIds);
  }

  /** When each of the members that has a last position sent it, across groups */
  public Map<AGMemberRef, LocalDateTime> lastTimes(List<AGMemberRef> members) {
    var times =
        memberLiveRepository.recordedAt(members.stream().map(AGMemberRef::memberId).toList());
    var result = new HashMap<AGMemberRef, LocalDateTime>();
    for (var member : members) {
      var time = times.get(member.memberId());
      if (time != null) {
        result.put(member, time);
      }
    }
    return result;
  }

  /** The member left the group */
  public void forget(UUID anonymousGroupId, UUID memberId) {
    memberLiveRepository.delete(memberId);
  }
}
