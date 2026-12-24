package com.peppeosmio.lockate.anonymous_group.controllers;

import com.peppeosmio.lockate.anonymous_group.dto.AGFrameDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGGetMembersCountDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGGetMembersResDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGPostLocationReqDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGPostLocationResDto;
import com.peppeosmio.lockate.anonymous_group.dto.LocationRecordDto;
import com.peppeosmio.lockate.anonymous_group.dto.PlaceUpsertReqDto;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGMemberNotAdminException;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGMemberNotFoundException;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGNotFoundException;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGPlaceConflictException;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGPlaceNotFoundException;
import com.peppeosmio.lockate.anonymous_group.exceptions.InvalidLocationRangeException;
import com.peppeosmio.lockate.anonymous_group.exceptions.PlacesChangedException;
import com.peppeosmio.lockate.anonymous_group.location.AGLastLocationService;
import com.peppeosmio.lockate.anonymous_group.location.AGLocationRequestService;
import com.peppeosmio.lockate.anonymous_group.push.AGPushRegistrationReqDto;
import com.peppeosmio.lockate.anonymous_group.push.AGPushRegistrationResDto;
import com.peppeosmio.lockate.anonymous_group.push.AGPushService;
import com.peppeosmio.lockate.anonymous_group.push.InvalidPushRegistrationException;
import com.peppeosmio.lockate.anonymous_group.security.AGMemberAuthentication;
import com.peppeosmio.lockate.anonymous_group.service.AGMemberMessageService;
import com.peppeosmio.lockate.anonymous_group.service.AnonymousGroupService;
import com.peppeosmio.lockate.anonymous_group.sse.AGStreams;
import com.peppeosmio.lockate.common.exceptions.InvalidEncryptedDataException;
import com.peppeosmio.lockate.common.exceptions.UnauthorizedException;
import com.peppeosmio.lockate.invite.exceptions.TooManyRequestsException;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@SecuredAGMember
@Slf4j
@RestController
@RequestMapping("/api/v1/anonymous-groups")
@Validated
public class SecuredAGController {
  private final AnonymousGroupService anonymousGroupService;
  private final AGStreams agStreams;
  private final AGMemberMessageService agMemberMessageService;
  private final AGPushService agPushService;
  private final AGLastLocationService lastLocationService;
  private final AGLocationRequestService locationRequestService;

  public SecuredAGController(
      AnonymousGroupService anonymousGroupService,
      AGStreams agStreams,
      AGMemberMessageService agMemberMessageService,
      AGPushService agPushService,
      AGLastLocationService lastLocationService,
      AGLocationRequestService locationRequestService) {
    this.anonymousGroupService = anonymousGroupService;
    this.agStreams = agStreams;
    this.agMemberMessageService = agMemberMessageService;
    this.agPushService = agPushService;
    this.lastLocationService = lastLocationService;
    this.locationRequestService = locationRequestService;
  }

  @PutMapping("/{anonymousGroupId}/members/push-registration")
  @ResponseStatus(HttpStatus.OK)
  AGPushRegistrationResDto registerPush(
      @PathVariable UUID anonymousGroupId,
      @Valid @RequestBody AGPushRegistrationReqDto dto,
      AGMemberAuthentication authentication)
      throws InvalidPushRegistrationException, UnauthorizedException {
    return agPushService.register(anonymousGroupId, authentication, dto);
  }

  @GetMapping("/{anonymousGroupId}/members/auth/verify")
  @ResponseStatus(HttpStatus.OK)
  void verifyMemberAuth(
      @PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication) {}

  @GetMapping("/{anonymousGroupId}/members")
  @ResponseStatus(HttpStatus.OK)
  AGGetMembersResDto getAGMembers(
      @PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication)
      throws AGNotFoundException, UnauthorizedException {
    return anonymousGroupService.getMembers(
        anonymousGroupId, (AGMemberAuthentication) authentication);
  }

  @PostMapping("/{anonymousGroupId}/members/leave")
  @ResponseStatus(HttpStatus.OK)
  void memberLeave(@PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication)
      throws AGNotFoundException, UnauthorizedException {
    anonymousGroupService.deleteMember(anonymousGroupId, (AGMemberAuthentication) authentication);
  }

  /** The caller is looking at the group: the members silent for a while are asked to send */
  @PostMapping("/{anonymousGroupId}/location-requests")
  @ResponseStatus(HttpStatus.OK)
  void requestLocations(
      @PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication) {
    locationRequestService.request(anonymousGroupId, authentication.getId());
  }

  @PostMapping("/{anonymousGroupId}/members/pause")
  @ResponseStatus(HttpStatus.OK)
  void pause(@PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication) {
    agMemberMessageService.pause(anonymousGroupId, authentication);
  }

  @PostMapping("/{anonymousGroupId}/members/{agMemberId}/promote")
  @ResponseStatus(HttpStatus.OK)
  void promoteMember(
      @PathVariable UUID anonymousGroupId,
      @PathVariable UUID agMemberId,
      AGMemberAuthentication authentication)
      throws UnauthorizedException, AGMemberNotAdminException, AGMemberNotFoundException {
    anonymousGroupService.promoteMember(anonymousGroupId, authentication, agMemberId);
  }

  @GetMapping("/{anonymousGroupId}/members/count")
  @ResponseStatus(HttpStatus.OK)
  AGGetMembersCountDto getMembersCount(
      @PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication)
      throws UnauthorizedException, AGNotFoundException {
    return anonymousGroupService.getMembersCount(
        anonymousGroupId, (AGMemberAuthentication) authentication);
  }

  @DeleteMapping("/{anonymousGroupId}")
  @ResponseStatus(HttpStatus.OK)
  public void deleteAnonymousGroup(
      @PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication)
      throws UnauthorizedException, AGNotFoundException, AGMemberNotAdminException {
    anonymousGroupService.deleteAnonymousGroup(
        anonymousGroupId, (AGMemberAuthentication) authentication);
  }

  @PutMapping("/{anonymousGroupId}/places/{placeId}")
  @ResponseStatus(HttpStatus.OK)
  public void upsertPlace(
      @PathVariable UUID anonymousGroupId,
      @PathVariable UUID placeId,
      @Valid @RequestBody PlaceUpsertReqDto dto,
      AGMemberAuthentication authentication)
      throws AGNotFoundException, AGPlaceConflictException, InvalidEncryptedDataException {
    anonymousGroupService.upsertPlace(anonymousGroupId, placeId, dto);
  }

  @DeleteMapping("/{anonymousGroupId}/places/{placeId}")
  @ResponseStatus(HttpStatus.OK)
  public void deletePlace(
      @PathVariable UUID anonymousGroupId,
      @PathVariable UUID placeId,
      AGMemberAuthentication authentication)
      throws AGPlaceNotFoundException {
    anonymousGroupService.deletePlace(anonymousGroupId, placeId);
  }

  /** The snapshot the streams start with, for a phone that must learn a member or place. */
  @GetMapping("/{anonymousGroupId}/snapshot")
  AGFrameDto getSnapshot(@PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication)
      throws AGNotFoundException {
    return anonymousGroupService.getSnapshot(anonymousGroupId);
  }

  @GetMapping(value = "/{anonymousGroupId}/locations", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter streamLocations(
      @PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication)
      throws AGNotFoundException {
    return agStreams.open(anonymousGroupId, authentication.getId(), new SseEmitter(0L));
  }

  @GetMapping("/{anonymousGroupId}/members/{agMemberId}/locations")
  public List<LocationRecordDto> getLocationHistory(
      @PathVariable UUID anonymousGroupId,
      @PathVariable UUID agMemberId,
      @RequestParam Instant from,
      @RequestParam Instant to,
      AGMemberAuthentication authentication)
      throws AGMemberNotFoundException, InvalidLocationRangeException {
    return lastLocationService.history(anonymousGroupId, agMemberId, from, to);
  }

  @PostMapping("/{anonymousGroupId}/locations")
  @ResponseStatus(HttpStatus.OK)
  public AGPostLocationResDto postLocation(
      @PathVariable UUID anonymousGroupId,
      @Valid @RequestBody AGPostLocationReqDto dto,
      AGMemberAuthentication authentication)
      throws TooManyRequestsException,
          InvalidEncryptedDataException,
          AGNotFoundException,
          UnauthorizedException,
          PlacesChangedException {
    return agMemberMessageService.postLocation(anonymousGroupId, authentication, dto);
  }
}
