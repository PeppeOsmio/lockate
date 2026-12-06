package com.peppeosmio.lockate.invite;

import com.peppeosmio.lockate.anonymous_group.controllers.SecuredAGMember;
import com.peppeosmio.lockate.anonymous_group.exceptions.Base64Exception;
import com.peppeosmio.lockate.anonymous_group.security.AGMemberAuthentication;
import com.peppeosmio.lockate.invite.dto.LinkInviteCreateReqDto;
import com.peppeosmio.lockate.invite.dto.LinkInviteDto;
import com.peppeosmio.lockate.invite.dto.LinkInvitesDto;
import com.peppeosmio.lockate.invite.exceptions.InvalidInviteMessageException;
import com.peppeosmio.lockate.invite.exceptions.InviteConflictException;
import com.peppeosmio.lockate.invite.exceptions.InviteNotFoundException;
import com.peppeosmio.lockate.invite.exceptions.TooManyRequestsException;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@SecuredAGMember
@RestController
@RequestMapping("/api/v1/anonymous-groups/{anonymousGroupId}/link-invites")
@Validated
public class SecuredInviteController {
  private final InviteService inviteService;

  public SecuredInviteController(InviteService inviteService) {
    this.inviteService = inviteService;
  }

  @PostMapping("")
  @ResponseStatus(HttpStatus.CREATED)
  LinkInviteDto createInvite(
      @PathVariable UUID anonymousGroupId,
      @Valid @RequestBody LinkInviteCreateReqDto dto,
      AGMemberAuthentication authentication)
      throws TooManyRequestsException,
          InvalidInviteMessageException,
          InviteConflictException,
          Base64Exception {
    return inviteService.createInvite(anonymousGroupId, authentication, dto);
  }

  @GetMapping("")
  LinkInvitesDto listInvites(
      @PathVariable UUID anonymousGroupId, AGMemberAuthentication authentication) {
    return new LinkInvitesDto(inviteService.listInvites(anonymousGroupId));
  }

  @DeleteMapping("/{lookupId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void revokeInvite(
      @PathVariable UUID anonymousGroupId,
      @PathVariable String lookupId,
      AGMemberAuthentication authentication)
      throws InviteNotFoundException {
    inviteService.revokeInvite(anonymousGroupId, lookupId);
  }
}
