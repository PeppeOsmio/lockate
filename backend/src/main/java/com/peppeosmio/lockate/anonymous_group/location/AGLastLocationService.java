package com.peppeosmio.lockate.anonymous_group.location;

import com.peppeosmio.lockate.anonymous_group.classes.AGMemberRef;
import com.peppeosmio.lockate.anonymous_group.configuration_properties.AGLocationConfigurationProperties;
import com.peppeosmio.lockate.anonymous_group.dto.LocationRecordDto;
import com.peppeosmio.lockate.anonymous_group.entity.AGMemberLocationEntity;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGMemberNotFoundException;
import com.peppeosmio.lockate.anonymous_group.exceptions.InvalidLocationRangeException;
import com.peppeosmio.lockate.anonymous_group.mapper.LocationRecordMapper;
import com.peppeosmio.lockate.anonymous_group.repository.AGLocationRepository;
import com.peppeosmio.lockate.anonymous_group.repository.AGMemberRepository;
import com.peppeosmio.lockate.redis.RedisService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Every member's last position, kept in Redis so a snapshot gives it at once, and saved to the
 * database at most once every save interval per member, by the post that comes first in it.
 */
@Slf4j
@Service
public class AGLastLocationService {

  private final RedisService redisService;
  private final ObjectMapper objectMapper;
  private final AGLocationConfigurationProperties agLocationConfigurationProperties;
  private final AGMemberRepository agMemberRepository;
  private final AGLocationRepository agLocationRepository;
  private final TransactionTemplate transactionTemplate;
  private final LocationRecordMapper locationRecordMapper;

  public AGLastLocationService(
      RedisService redisService,
      ObjectMapper objectMapper,
      AGLocationConfigurationProperties agLocationConfigurationProperties,
      AGMemberRepository agMemberRepository,
      AGLocationRepository agLocationRepository,
      TransactionTemplate transactionTemplate,
      LocationRecordMapper locationRecordMapper) {
    this.redisService = redisService;
    this.objectMapper = objectMapper;
    this.agLocationConfigurationProperties = agLocationConfigurationProperties;
    this.agMemberRepository = agMemberRepository;
    this.agLocationRepository = agLocationRepository;
    this.transactionTemplate = transactionTemplate;
    this.locationRecordMapper = locationRecordMapper;
  }

  private static final Duration MAX_HISTORY_RANGE = Duration.ofDays(2);

  private static String key(UUID anonymousGroupId, UUID memberId) {
    return "ag-location:" + anonymousGroupId + ":" + memberId;
  }

  private static String savedKey(UUID anonymousGroupId, UUID memberId) {
    return "ag-location-saved:" + anonymousGroupId + ":" + memberId;
  }

  /**
   * Keeps the record as the member's last position and, if it is the first in the save interval,
   * saves it to the database too. The save happens inside the request: Cloud Run and other
   * serverless hosts stop the CPU once the response is sent.
   */
  public void put(UUID anonymousGroupId, UUID memberId, LocationRecordDto record) {
    redisService.saveValue(
        key(anonymousGroupId, memberId),
        objectMapper.writeValueAsString(record),
        agLocationConfigurationProperties.getDuration());
    var savedKey = savedKey(anonymousGroupId, memberId);
    // NX makes one post per interval win, across backend instances too
    if (!redisService.setIfAbsent(
        savedKey, "1", agLocationConfigurationProperties.getSaveInterval())) {
      return;
    }
    try {
      transactionTemplate.executeWithoutResult(status -> save(memberId, record));
    } catch (DataAccessException e) {
      // The position is published and kept in Redis anyway; the next post saves it
      redisService.deleteValue(savedKey);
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
   * first. The member must be in the group.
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
    return agLocationRepository
        .findInRange(
            memberId,
            LocalDateTime.ofInstant(from, ZoneOffset.UTC),
            LocalDateTime.ofInstant(to, ZoneOffset.UTC))
        .stream()
        .map(locationRecordMapper::toDto)
        .toList();
  }

  /** The last position of each of the members that has one */
  public Map<UUID, LocationRecordDto> get(UUID anonymousGroupId, List<UUID> memberIds) {
    var values =
        redisService.getValues(memberIds.stream().map(id -> key(anonymousGroupId, id)).toList());
    var records = new HashMap<UUID, LocationRecordDto>();
    for (int i = 0; i < memberIds.size(); i++) {
      if (values.get(i) != null) {
        records.put(
            memberIds.get(i), objectMapper.readValue(values.get(i), LocationRecordDto.class));
      }
    }
    return records;
  }

  /** When each of the members that has a last position sent it, across groups */
  public Map<AGMemberRef, LocalDateTime> lastTimes(List<AGMemberRef> members) {
    if (members.isEmpty()) {
      return Map.of();
    }
    var values =
        redisService.getValues(members.stream().map(m -> key(m.groupId(), m.memberId())).toList());
    var times = new HashMap<AGMemberRef, LocalDateTime>();
    for (int i = 0; i < members.size(); i++) {
      if (values.get(i) != null) {
        times.put(
            members.get(i),
            objectMapper.readValue(values.get(i), LocationRecordDto.class).timestamp());
      }
    }
    return times;
  }

  /** The member left the group */
  public void forget(UUID anonymousGroupId, UUID memberId) {
    redisService.deleteValue(key(anonymousGroupId, memberId));
  }
}
