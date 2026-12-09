package com.peppeosmio.lockate.anonymous_group.service;

import com.peppeosmio.lockate.anonymous_group.dto.*;
import com.peppeosmio.lockate.anonymous_group.entity.AGMemberEntity;
import com.peppeosmio.lockate.anonymous_group.entity.AGPlaceEntity;
import com.peppeosmio.lockate.anonymous_group.entity.AnonymousGroupEntity;
import com.peppeosmio.lockate.anonymous_group.exceptions.*;
import com.peppeosmio.lockate.anonymous_group.location.AGLastLocationService;
import com.peppeosmio.lockate.anonymous_group.mapper.AGMemberMapper;
import com.peppeosmio.lockate.anonymous_group.mapper.AnonymousGroupMapper;
import com.peppeosmio.lockate.anonymous_group.presence.AGPresenceService;
import com.peppeosmio.lockate.anonymous_group.push.AGPushService;
import com.peppeosmio.lockate.anonymous_group.repository.AGMemberRepository;
import com.peppeosmio.lockate.anonymous_group.repository.AGPlaceRepository;
import com.peppeosmio.lockate.anonymous_group.repository.AnonymousGroupRepository;
import com.peppeosmio.lockate.anonymous_group.security.AGMemberAuthentication;
import com.peppeosmio.lockate.common.classes.EncryptedString;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import com.peppeosmio.lockate.common.exceptions.InvalidEncryptedDataException;
import com.peppeosmio.lockate.common.exceptions.UnauthorizedException;
import com.peppeosmio.lockate.invite.InviteService;
import com.peppeosmio.lockate.invite.exceptions.InvalidJoinTokenException;
import com.peppeosmio.lockate.redis.RedisService;
import jakarta.transaction.Transactional;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Service
public class AnonymousGroupService {
  private final AnonymousGroupRepository anonymousGroupRepository;
  private final AGMemberRepository agMemberRepository;
  private final AGLastLocationService lastLocationService;
  private final AGPlaceRepository agPlaceRepository;
  private final RedisService redisService;
  private final InviteService inviteService;
  private final ObjectMapper objectMapper;
  private final AnonymousGroupMapper anonymousGroupMapper;
  private final AGMemberMapper agMemberMapper;
  private final AGPresenceService presenceService;
  private final AGPushService pushService;

  public AnonymousGroupService(
      AnonymousGroupRepository anonymousGroupRepository,
      AGMemberRepository agMemberRepository,
      AGLastLocationService lastLocationService,
      AGPlaceRepository agPlaceRepository,
      RedisService redisService,
      InviteService inviteService,
      ObjectMapper objectMapper,
      AnonymousGroupMapper anonymousGroupMapper,
      AGMemberMapper agMemberMapper,
      AGPresenceService presenceService,
      AGPushService pushService) {
    this.agMemberRepository = agMemberRepository;
    this.anonymousGroupRepository = anonymousGroupRepository;
    this.lastLocationService = lastLocationService;
    this.agPlaceRepository = agPlaceRepository;
    this.redisService = redisService;
    this.inviteService = inviteService;
    this.objectMapper = objectMapper;
    this.anonymousGroupMapper = anonymousGroupMapper;
    this.agMemberMapper = agMemberMapper;
    this.presenceService = presenceService;
    this.pushService = pushService;
  }

  public static final int MAX_PLACES_PER_GROUP = 50;
  // Every encrypted field has one size, plus the 16-byte GCM tag: two big-endian Int32
  // microdegrees, one activity byte, a battery level and a charging byte, a Float64 radius, a name
  // (of a group, member or place) padded
  // to 128, a place event (16-byte place id and one enter/exit byte)
  public static final int COORDINATES_CIPHER_BYTES = 24;
  public static final int MEMBER_ACTIVITY_CIPHER_BYTES = 17;
  public static final int MEMBER_BATTERY_CIPHER_BYTES = 18;
  public static final int PLACE_RADIUS_CIPHER_BYTES = 24;
  public static final int NAME_CIPHER_BYTES = 144;
  public static final int PLACE_EVENT_CIPHER_BYTES = 33;

  public static String getRedisAGEventsChannel(UUID anonymousGroupId) {
    return "ag-" + anonymousGroupId + "-events";
  }

  public static String getRedisAGLocationsChannel(UUID anonymousGroupId) {
    return "ag-" + anonymousGroupId + "-locations";
  }

  private void publishFrame(UUID anonymousGroupId, AGFrameDto frame) {
    publish(getRedisAGEventsChannel(anonymousGroupId), frame);
  }

  /**
   * Goes out only once the transaction commits, so nobody hears of a change that is rolled back.
   */
  private void publish(String channel, Object message) {
    var json = objectMapper.writeValueAsString(message);
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              redisService.publish(channel, json);
            }
          });
    } else {
      redisService.publish(channel, json);
    }
  }

  private PlaceDto toPlaceDto(AGPlaceEntity entity) {
    return new PlaceDto(
        entity.getId(),
        EncryptedDataDto.fromEncryptedString(entity.getEncryptedCoordinates()),
        EncryptedDataDto.fromEncryptedString(entity.getEncryptedRadius()),
        EncryptedDataDto.fromEncryptedString(entity.getEncryptedName()),
        entity.getUpdatedAt());
  }

  /** The group as a member first sees it: on the socket, on the locations stream and on join. */
  @Transactional
  public AGFrameDto getSnapshot(UUID anonymousGroupId) throws AGNotFoundException {
    var agEntity =
        anonymousGroupRepository
            .findById(anonymousGroupId)
            .orElseThrow(() -> new AGNotFoundException(anonymousGroupId));
    return snapshotOf(agEntity);
  }

  public long getPlacesVersion(UUID anonymousGroupId) throws AGNotFoundException {
    return anonymousGroupRepository
        .findPlacesVersionById(anonymousGroupId)
        .orElseThrow(() -> new AGNotFoundException(anonymousGroupId));
  }

  private AGFrameDto snapshotOf(AnonymousGroupEntity agEntity) {
    var places =
        agPlaceRepository.findByAnonymousGroupIdOrderByCreatedAtAscIdAsc(agEntity.getId()).stream()
            .map(this::toPlaceDto)
            .toList();
    return AGFrameDto.snapshot(listMembers(agEntity), places);
  }

  @Transactional
  public void upsertPlace(UUID anonymousGroupId, UUID placeId, PlaceUpsertReqDto dto)
      throws AGNotFoundException, AGPlaceConflictException, InvalidEncryptedDataException {
    var coordinates =
        dto.encryptedCoordinates().toEncryptedStringOfLength(COORDINATES_CIPHER_BYTES);
    var radius = dto.encryptedRadius().toEncryptedStringOfLength(PLACE_RADIUS_CIPHER_BYTES);
    var name = dto.encryptedName().toEncryptedStringOfLength(NAME_CIPHER_BYTES);
    // locked, or two creations at once could both see room for one more place
    var agEntity =
        anonymousGroupRepository
            .findByIdForUpdate(anonymousGroupId)
            .orElseThrow(() -> new AGNotFoundException(anonymousGroupId));
    var now = LocalDateTime.now(ZoneOffset.UTC);
    var existing = agPlaceRepository.findById(placeId).orElse(null);
    AGPlaceEntity place;
    if (existing == null) {
      if (agPlaceRepository.countByAnonymousGroupId(anonymousGroupId) >= MAX_PLACES_PER_GROUP) {
        throw new AGPlaceConflictException("place_limit_reached");
      }
      place =
          agPlaceRepository.save(
              new AGPlaceEntity(placeId, coordinates, radius, name, agEntity, now));
    } else if (!existing.getAnonymousGroupId().equals(anonymousGroupId)) {
      throw new AGPlaceConflictException("place_id_taken");
    } else {
      existing.setEncryptedFields(coordinates, radius, name, now);
      place = existing;
    }
    anonymousGroupRepository.incrementPlacesVersion(anonymousGroupId);
    publishFrame(anonymousGroupId, AGFrameDto.placeUpserted(toPlaceDto(place)));
  }

  @Transactional
  public void deletePlace(UUID anonymousGroupId, UUID placeId) throws AGPlaceNotFoundException {
    var place =
        agPlaceRepository
            .findByIdAndAnonymousGroupId(placeId, anonymousGroupId)
            .orElseThrow(() -> new AGPlaceNotFoundException(placeId));
    agPlaceRepository.delete(place);
    anonymousGroupRepository.incrementPlacesVersion(anonymousGroupId);
    publishFrame(anonymousGroupId, AGFrameDto.placeDeleted(placeId));
  }

  private void requireFreeMemberId(UUID memberId) throws AGIdTakenException {
    if (agMemberRepository.existsById(memberId)) {
      throw new AGIdTakenException("ag_member_id_taken");
    }
  }

  @Transactional
  private AGMemberWithTokenDto createMember(
      UUID memberId,
      EncryptedString encryptedName,
      boolean isAGAdmin,
      UUID invitedByMemberId,
      AnonymousGroupEntity anonymousGroupEntity) {
    var secureRandom = new SecureRandom();
    var token = new byte[32];
    secureRandom.nextBytes(token);
    var newMember =
        new AGMemberEntity(memberId, encryptedName, token, isAGAdmin, anonymousGroupEntity);
    newMember.setInvitedByMemberId(invitedByMemberId);
    var agMemberEntity = agMemberRepository.save(newMember);
    var encoder = Base64.getEncoder();
    return new AGMemberWithTokenDto(
        agMemberMapper.toDto(agMemberEntity), encoder.encodeToString(token));
  }

  /**
   * Authenticates an Anonymous Group Member. If the provided anonymousGroupId is different from the
   * member's anonymous group's id this method will throw.
   *
   * @param anonymousGroupId
   * @param agMemberId
   * @param memberToken
   * @return
   * @throws UnauthorizedException
   * @throws AGNotFoundException
   */
  public AGMemberAuthentication authenticateMember(
      UUID anonymousGroupId, UUID agMemberId, String memberToken)
      throws UnauthorizedException, AGNotFoundException {
    anonymousGroupRepository
        .findById(anonymousGroupId)
        .orElseThrow(() -> new AGNotFoundException(anonymousGroupId));
    var agMemberEntity =
        agMemberRepository.findById(agMemberId).orElseThrow(UnauthorizedException::new);
    if (!agMemberEntity.getAnonymousGroupId().equals(anonymousGroupId)) {
      log.error("Wrong anonymousGroupId " + anonymousGroupId);
      throw new UnauthorizedException();
    }
    var decoder = Base64.getDecoder();
    if (!agMemberEntity.hasToken(decoder.decode(memberToken))) {
      log.error("Wrong token for member " + agMemberId);
      throw new UnauthorizedException();
    }
    return new AGMemberAuthentication(agMemberId);
  }

  @Transactional
  private List<AGMemberDto> listMembers(AnonymousGroupEntity agEntity) {
    var members =
        agMemberRepository.findMembersWithLastLocation(agEntity.getId()).stream()
            .map(agMemberMapper::toDto)
            .toList();
    // the last position may be newer than the saved one
    var lastLocations =
        lastLocationService.get(agEntity.getId(), members.stream().map(AGMemberDto::id).toList());
    return members.stream()
        .map(
            member ->
                lastLocations.containsKey(member.id())
                    ? new AGMemberDto(
                        member.id(),
                        member.encryptedName(),
                        member.createdAt(),
                        member.isAGAdmin(),
                        Optional.of(lastLocations.get(member.id())),
                        member.invitedByMemberId())
                    : member)
        .toList();
  }

  @Transactional
  public AGGetMembersResDto getMembers(UUID anonymousGroupId, AGMemberAuthentication authentication)
      throws AGNotFoundException {
    var agEntity =
        anonymousGroupRepository
            .findById(anonymousGroupId)
            .orElseThrow(() -> new AGNotFoundException(anonymousGroupId));
    var agMembers = listMembers(agEntity);
    return new AGGetMembersResDto(agMembers);
  }

  @Transactional
  public AGGetMembersCountDto getMembersCount(
      UUID anonymousGroupId, AGMemberAuthentication authentication) throws UnauthorizedException {

    return new AGGetMembersCountDto(agMemberRepository.countByAnonymousGroupId(anonymousGroupId));
  }

  @Transactional
  public AGCreateResDto createAnonymousGroup(AGCreateReqDto dto)
      throws InvalidEncryptedDataException, AGIdTakenException {
    var groupName = dto.encryptedGroupName().toEncryptedStringOfLength(NAME_CIPHER_BYTES);
    var memberName = dto.encryptedMemberName().toEncryptedStringOfLength(NAME_CIPHER_BYTES);
    if (anonymousGroupRepository.existsById(dto.groupId())) {
      throw new AGIdTakenException("ag_id_taken");
    }
    requireFreeMemberId(dto.memberId());
    var agEntity =
        anonymousGroupRepository.save(new AnonymousGroupEntity(dto.groupId(), groupName));
    var agMemberWithTokenDto = createMember(dto.memberId(), memberName, true, null, agEntity);
    return new AGCreateResDto(anonymousGroupMapper.toDto(agEntity), agMemberWithTokenDto);
  }

  /**
   * Adds a member with the join token an existing member sent inside the invite payload. Everything
   * else is checked first so a typo in the group id or a bad request doesn't burn the token.
   */
  @Transactional
  public AGJoinResDto joinWithInvite(UUID anonymousGroupId, AGJoinReqDto dto)
      throws AGNotFoundException,
          InvalidJoinTokenException,
          InvalidEncryptedDataException,
          AGIdTakenException {
    var memberName = dto.encryptedMemberName().toEncryptedStringOfLength(NAME_CIPHER_BYTES);
    var agEntity =
        anonymousGroupRepository
            .findById(anonymousGroupId)
            .orElseThrow(() -> new AGNotFoundException(anonymousGroupId));
    requireFreeMemberId(dto.memberId());
    var inviterMemberId = inviteService.consumeJoinToken(anonymousGroupId, dto.joinToken());
    if (!agMemberRepository.existsByIdAndAnonymousGroupId(inviterMemberId, anonymousGroupId)) {
      throw new InvalidJoinTokenException();
    }
    var agMemberWithTokenDto =
        createMember(dto.memberId(), memberName, false, inviterMemberId, agEntity);
    var snapshot = snapshotOf(agEntity);
    publishFrame(anonymousGroupId, AGFrameDto.memberJoined(agMemberWithTokenDto.member()));
    return new AGJoinResDto(
        anonymousGroupMapper.toDto(agEntity),
        agMemberWithTokenDto,
        snapshot.members(),
        snapshot.places());
  }

  @Transactional
  public void deleteMember(UUID anonymousGroupId, AGMemberAuthentication authentication)
      throws UnauthorizedException {
    if (!(authentication instanceof AGMemberAuthentication agMemberAuthentication)) {
      throw new UnauthorizedException();
    }
    var agMemberEntity =
        agMemberRepository
            .findById(agMemberAuthentication.getId())
            .orElseThrow(UnauthorizedException::new);
    if (!agMemberEntity.getAnonymousGroupId().equals(anonymousGroupId)) {
      throw new UnauthorizedException();
    }
    agMemberRepository.deleteById(agMemberAuthentication.getId());
    inviteService.revokeInvitesMadeBy(anonymousGroupId, agMemberAuthentication.getId());
    presenceService.forget(anonymousGroupId, agMemberAuthentication.getId());
    lastLocationService.forget(anonymousGroupId, agMemberAuthentication.getId());
    publishFrame(anonymousGroupId, AGFrameDto.memberLeft(agMemberAuthentication.getId()));
  }

  /**
   * Publishes a member's position to the group's streams and keeps it as the member's last
   * position.
   */
  public void publishLocation(
      UUID anonymousGroupId, AGMemberAuthentication authentication, AGMemberMessageReqDto dto)
      throws InvalidEncryptedDataException {
    if (dto.encryptedCoordinates() == null
        || dto.encryptedActivity() == null
        || dto.encryptedBattery() == null) {
      throw new InvalidEncryptedDataException();
    }
    dto.encryptedCoordinates().toEncryptedStringOfLength(COORDINATES_CIPHER_BYTES);
    dto.encryptedActivity().toEncryptedStringOfLength(MEMBER_ACTIVITY_CIPHER_BYTES);
    dto.encryptedBattery().toEncryptedStringOfLength(MEMBER_BATTERY_CIPHER_BYTES);
    var record =
        new LocationRecordDto(
            dto.encryptedCoordinates(),
            dto.encryptedActivity(),
            dto.encryptedBattery(),
            LocalDateTime.now(ZoneOffset.UTC));
    publish(
        getRedisAGLocationsChannel(anonymousGroupId),
        new MemberLocationDto(authentication.getId(), record));
    lastLocationService.put(anonymousGroupId, authentication.getId(), record);
  }

  /** Publishes a place event to the other members, without storing it. */
  public void publishPlaceEvent(
      UUID anonymousGroupId, AGMemberAuthentication authentication, AGPlaceEventReqDto dto)
      throws InvalidEncryptedDataException {
    if (dto.encryptedEvent() == null) {
      throw new InvalidEncryptedDataException();
    }
    dto.encryptedEvent().toEncryptedStringOfLength(PLACE_EVENT_CIPHER_BYTES);
    var frame =
        AGFrameDto.placeEventOf(
            authentication.getId(),
            new PlaceEventDto(dto.encryptedEvent(), LocalDateTime.now(ZoneOffset.UTC)));
    publishFrame(anonymousGroupId, frame);
    pushService.notifyGroup(anonymousGroupId, authentication.getId(), frame);
  }

  @Transactional
  public void deleteAnonymousGroup(UUID anonymousGroupId, AGMemberAuthentication authentication)
      throws UnauthorizedException, AGMemberNotAdminException {
    if (!(authentication instanceof AGMemberAuthentication agMemberAuthentication)) {
      throw new UnauthorizedException();
    }
    var agMemberEntity =
        agMemberRepository
            .findById(agMemberAuthentication.getId())
            .orElseThrow(UnauthorizedException::new);
    if (!agMemberEntity.isAGAdmin()) {
      throw new AGMemberNotAdminException();
    }
    var targets = pushService.targets(anonymousGroupId, agMemberEntity.getId());
    anonymousGroupRepository.deleteAnonymousGroup(anonymousGroupId);
    publishFrame(anonymousGroupId, AGFrameDto.groupDeleted());
    pushService.notifyTargets(targets, AGFrameDto.groupDeleted());
  }

  @Transactional
  public void promoteMember(
      UUID anonymousGroupId, AGMemberAuthentication authentication, UUID agMemberId)
      throws UnauthorizedException, AGMemberNotAdminException, AGMemberNotFoundException {
    var caller =
        agMemberRepository.findById(authentication.getId()).orElseThrow(UnauthorizedException::new);
    if (!caller.isAGAdmin()) {
      throw new AGMemberNotAdminException();
    }
    var target =
        agMemberRepository
            .findByIdAndAnonymousGroupId(agMemberId, anonymousGroupId)
            .orElseThrow(() -> new AGMemberNotFoundException(agMemberId));
    target.setAGAdmin(true);
    publishFrame(anonymousGroupId, AGFrameDto.memberUpdated(agMemberId, true));
  }

  @Transactional
  public void deleteAnonymousGroupForAdmin(UUID anonymousGroupId) throws AGNotFoundException {
    if (!anonymousGroupRepository.existsById(anonymousGroupId)) {
      throw new AGNotFoundException(anonymousGroupId);
    }
    var targets = pushService.targets(anonymousGroupId, null);
    anonymousGroupRepository.deleteAnonymousGroup(anonymousGroupId);
    publishFrame(anonymousGroupId, AGFrameDto.groupDeleted());
    pushService.notifyTargets(targets, AGFrameDto.groupDeleted());
  }

  @Transactional
  public void deleteMemberForAdmin(UUID anonymousGroupId, UUID agMemberId)
      throws AGMemberNotFoundException {
    var agMemberEntity =
        agMemberRepository
            .findByIdAndAnonymousGroupId(agMemberId, anonymousGroupId)
            .orElseThrow(() -> new AGMemberNotFoundException(agMemberId));
    pushService.notifyMember(agMemberEntity, AGFrameDto.memberLeft(agMemberId));
    agMemberRepository.deleteById(agMemberEntity.getId());
    inviteService.revokeInvitesMadeBy(anonymousGroupId, agMemberId);
    presenceService.forget(anonymousGroupId, agMemberId);
    lastLocationService.forget(anonymousGroupId, agMemberId);
    publishFrame(anonymousGroupId, AGFrameDto.memberLeft(agMemberId));
  }

  @Transactional
  public void setMemberAdminForAdmin(UUID anonymousGroupId, UUID agMemberId, boolean isAGAdmin)
      throws AGMemberNotFoundException {
    var agMemberEntity =
        agMemberRepository
            .findByIdAndAnonymousGroupId(agMemberId, anonymousGroupId)
            .orElseThrow(() -> new AGMemberNotFoundException(agMemberId));
    agMemberEntity.setAGAdmin(isAGAdmin);
    publishFrame(anonymousGroupId, AGFrameDto.memberUpdated(agMemberId, isAGAdmin));
  }
}
