package com.peppeosmio.lockate.invite;

import com.peppeosmio.lockate.invite.dto.LinkInviteLookupDto;
import com.peppeosmio.lockate.invite.exceptions.InviteNotFoundException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where the invitee reads an invite: it isn't a member yet and may not have the server's API key,
 * and the lookup id can't be guessed, so there is nothing to authenticate or rate limit.
 */
@RestController
@RequestMapping("/api/v1/link-invites")
public class InviteController {
  private final InviteService inviteService;

  public InviteController(InviteService inviteService) {
    this.inviteService = inviteService;
  }

  @GetMapping("/{lookupId}")
  LinkInviteLookupDto getInvite(@PathVariable String lookupId) throws InviteNotFoundException {
    return inviteService.getInvite(lookupId);
  }
}
