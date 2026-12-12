package com.peppeosmio.lockate.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.peppeosmio.lockate.anonymous_group.controllers.AnonymousGroupController;
import com.peppeosmio.lockate.anonymous_group.controllers.SecuredAGController;
import com.peppeosmio.lockate.anonymous_group.dto.AGFrameDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGJoinReqDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGJoinResDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGMemberMessageReqDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGPlaceEventReqDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGPostLocationReqDto;
import com.peppeosmio.lockate.anonymous_group.dto.LocationRecordDto;
import com.peppeosmio.lockate.anonymous_group.dto.MemberLocationDto;
import com.peppeosmio.lockate.anonymous_group.dto.PlaceDto;
import com.peppeosmio.lockate.anonymous_group.dto.PlaceEventDto;
import com.peppeosmio.lockate.anonymous_group.dto.PlaceUpsertReqDto;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import com.peppeosmio.lockate.common.dto.ErrorResponseDto;
import com.peppeosmio.lockate.invite.InviteController;
import com.peppeosmio.lockate.invite.SecuredInviteController;
import com.peppeosmio.lockate.invite.dto.LinkInviteCreateReqDto;
import com.peppeosmio.lockate.invite.dto.LinkInviteDto;
import com.peppeosmio.lockate.invite.dto.LinkInviteLookupDto;
import com.peppeosmio.lockate.invite.dto.LinkInvitesDto;
import com.peppeosmio.lockate.jobs.dto.PresenceRunDto;
import com.peppeosmio.lockate.jobs.dto.RetentionRunDto;
import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.annotation.ReflectiveRuntimeHintsRegistrar;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

class NativeReflectionTest {

  private final RuntimeHints hints = new RuntimeHints();

  private void register(Class<?>... types) {
    new ReflectiveRuntimeHintsRegistrar().registerRuntimeHints(hints, types);
  }

  @Test
  void agFrameDto_registersAccessors() {
    register(AGFrameDto.class);

    var reflection = RuntimeHintsPredicates.reflection();
    assertThat(reflection.onMethodInvocation(AGFrameDto.class, "type")).accepts(hints);
    assertThat(reflection.onMethodInvocation(AGFrameDto.class, "placeEvent")).accepts(hints);
  }

  @Test
  void agFrameDto_registersNestedTypesTransitively() {
    register(AGFrameDto.class);

    assertThat(
            RuntimeHintsPredicates.reflection()
                .onMethodInvocation(PlaceEventDto.class, "encryptedEvent"))
        .accepts(hints);
    assertThat(
            RuntimeHintsPredicates.reflection().onMethodInvocation(PlaceDto.class, "encryptedName"))
        .accepts(hints);
  }

  @Test
  void memberLocationDto_registersTheRecordTransitively() {
    register(MemberLocationDto.class);

    var reflection = RuntimeHintsPredicates.reflection();
    assertThat(reflection.onMethodInvocation(MemberLocationDto.class, "memberId")).accepts(hints);
    assertThat(reflection.onMethodInvocation(LocationRecordDto.class, "encryptedCoordinates"))
        .accepts(hints);
    assertThat(reflection.onMethodInvocation(LocationRecordDto.class, "encryptedActivity"))
        .accepts(hints);
    assertThat(reflection.onMethodInvocation(LocationRecordDto.class, "encryptedBattery"))
        .accepts(hints);
  }

  @Test
  void agPlaceEventReqDto_registersAccessors() {
    register(AGPlaceEventReqDto.class);

    assertThat(
            RuntimeHintsPredicates.reflection()
                .onMethodInvocation(AGPlaceEventReqDto.class, "encryptedEvent"))
        .accepts(hints);
  }

  @Test
  void agLocationSaveReqDto_registersAccessors() {
    register(AGMemberMessageReqDto.class);

    assertThat(
            RuntimeHintsPredicates.reflection()
                .onMethodInvocation(AGMemberMessageReqDto.class, "encryptedCoordinates"))
        .accepts(hints);
    assertThat(
            RuntimeHintsPredicates.reflection()
                .onMethodInvocation(AGMemberMessageReqDto.class, "encryptedActivity"))
        .accepts(hints);
    assertThat(
            RuntimeHintsPredicates.reflection()
                .onMethodInvocation(AGMemberMessageReqDto.class, "encryptedBattery"))
        .accepts(hints);
  }

  @Test
  void retentionRunDto_registersAccessors() {
    register(RetentionRunDto.class);

    assertThat(
            RuntimeHintsPredicates.reflection()
                .onMethodInvocation(RetentionRunDto.class, "deletedInvites"))
        .accepts(hints);
  }

  @Test
  void presenceRunDto_registersAccessors() {
    register(PresenceRunDto.class);

    assertThat(
            RuntimeHintsPredicates.reflection()
                .onMethodInvocation(PresenceRunDto.class, "wentOffline"))
        .accepts(hints);
  }

  @Test
  void controllerDtos_areRegisteredThroughTheirControllers() {
    register(InviteController.class, SecuredInviteController.class, AnonymousGroupController.class);
    register(SecuredAGController.class);

    var reflection = RuntimeHintsPredicates.reflection();
    assertThat(reflection.onMethodInvocation(LinkInviteCreateReqDto.class, "joinToken"))
        .accepts(hints);
    assertThat(reflection.onMethodInvocation(LinkInviteDto.class, "inviterMemberId"))
        .accepts(hints);
    assertThat(reflection.onMethodInvocation(LinkInvitesDto.class, "invites")).accepts(hints);
    assertThat(reflection.onMethodInvocation(LinkInviteLookupDto.class, "anonymousGroupId"))
        .accepts(hints);
    assertThat(reflection.onMethodInvocation(AGJoinReqDto.class, "joinToken")).accepts(hints);
    assertThat(reflection.onMethodInvocation(AGJoinResDto.class, "members")).accepts(hints);
    assertThat(reflection.onMethodInvocation(AGPostLocationReqDto.class, "placeEvents"))
        .accepts(hints);
    assertThat(reflection.onMethodInvocation(EncryptedDataDto.class, "cipherText")).accepts(hints);
    assertThat(reflection.onMethodInvocation(PlaceUpsertReqDto.class, "encryptedName"))
        .accepts(hints);
  }

  @Test
  void errorResponseDto_registersAccessors() {
    register(ErrorResponseDto.class);

    assertThat(
            RuntimeHintsPredicates.reflection().onMethodInvocation(ErrorResponseDto.class, "error"))
        .accepts(hints);
  }
}
