package com.peppeosmio.lockate.anonymous_group.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

/**
 * What the server tells a member about its group: on the group's SSE stream, in pushes, and on the
 * group's channel between instances. Only the fields of the frame's {@code type} are set.
 */
@RegisterReflectionForBinding
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AGFrameDto(
    String type,
    List<AGMemberDto> members,
    List<PlaceDto> places,
    AGMemberDto member,
    UUID memberId,
    PlaceEventDto placeEvent,
    Boolean isAGAdmin,
    PlaceDto place,
    UUID placeId,
    Boolean online,
    LocalDateTime lastSeen) {

  public static final String SNAPSHOT = "snapshot";
  public static final String MEMBER_JOINED = "member.joined";
  public static final String MEMBER_LEFT = "member.left";
  public static final String MEMBER_UPDATED = "member.updated";
  public static final String PLACE_UPSERTED = "place.upserted";
  public static final String PLACE_DELETED = "place.deleted";
  public static final String PLACE_EVENT = "place.event";
  public static final String MEMBER_PRESENCE = "member.presence";

  /** Only in pushes: somebody looks at the group, and the member should send its position */
  public static final String LOCATION_REQUEST = "location.request";

  public static final String GROUP_DELETED = "group.deleted";

  public static AGFrameDto snapshot(List<AGMemberDto> members, List<PlaceDto> places) {
    return new AGFrameDto(
        SNAPSHOT, members, places, null, null, null, null, null, null, null, null);
  }

  public static AGFrameDto memberJoined(AGMemberDto member) {
    return new AGFrameDto(
        MEMBER_JOINED, null, null, member, null, null, null, null, null, null, null);
  }

  public static AGFrameDto memberLeft(UUID memberId) {
    return new AGFrameDto(
        MEMBER_LEFT, null, null, null, memberId, null, null, null, null, null, null);
  }

  public static AGFrameDto memberUpdated(UUID memberId, boolean isAGAdmin) {
    return new AGFrameDto(
        MEMBER_UPDATED, null, null, null, memberId, null, isAGAdmin, null, null, null, null);
  }

  public static AGFrameDto placeUpserted(PlaceDto place) {
    return new AGFrameDto(
        PLACE_UPSERTED, null, null, null, null, null, null, place, null, null, null);
  }

  public static AGFrameDto placeDeleted(UUID placeId) {
    return new AGFrameDto(
        PLACE_DELETED, null, null, null, null, null, null, null, placeId, null, null);
  }

  public static AGFrameDto placeEventOf(UUID memberId, PlaceEventDto placeEvent) {
    return new AGFrameDto(
        PLACE_EVENT, null, null, null, memberId, placeEvent, null, null, null, null, null);
  }

  public static AGFrameDto memberPresence(UUID memberId, boolean online, LocalDateTime lastSeen) {
    return new AGFrameDto(
        MEMBER_PRESENCE, null, null, null, memberId, null, null, null, null, online, lastSeen);
  }

  public static AGFrameDto locationRequest() {
    return new AGFrameDto(
        LOCATION_REQUEST, null, null, null, null, null, null, null, null, null, null);
  }

  public static AGFrameDto groupDeleted() {
    return new AGFrameDto(
        GROUP_DELETED, null, null, null, null, null, null, null, null, null, null);
  }
}
