package com.peppeosmio.lockate.invite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.peppeosmio.lockate.common.GlobalExceptionHandler;
import com.peppeosmio.lockate.invite.exceptions.InvalidInviteMessageException;
import com.peppeosmio.lockate.invite.exceptions.InvalidJoinTokenException;
import com.peppeosmio.lockate.invite.exceptions.InviteConflictException;
import com.peppeosmio.lockate.invite.exceptions.InviteNotFoundException;
import com.peppeosmio.lockate.invite.exceptions.TooManyRequestsException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class InviteExceptionHandlerTest {

  private final InviteExceptionHandler handler = new InviteExceptionHandler();

  @Test
  void handleInviteNotFound_returns404() {
    var response = handler.handleInviteNotFound(new InviteNotFoundException());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(response.getBody().error()).isEqualTo("invite_not_found");
  }

  @Test
  void handleInviteConflict_returns409() {
    var response = handler.handleInviteConflict(new InviteConflictException());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(response.getBody().error()).isEqualTo("invite_conflict");
  }

  @Test
  void handleInvalidJoinToken_returns401() {
    var response = handler.handleInvalidJoinToken(new InvalidJoinTokenException());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(response.getBody().error()).isEqualTo("invalid_join_token");
  }

  @Test
  void handleTooManyRequests_returns429() {
    var response = handler.handleTooManyRequests(new TooManyRequestsException());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    assertThat(response.getBody().error()).isEqualTo("too_many_requests");
  }

  @Test
  void handleInvalidInviteMessage_returns400() {
    var response = handler.handleInvalidInviteMessage(new InvalidInviteMessageException());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody().error()).isEqualTo("invalid_invite_message");
  }

  @RestController
  static class MissingInviteController {
    @GetMapping("/invite")
    void invite() throws InviteNotFoundException {
      throw new InviteNotFoundException();
    }
  }

  @Test
  void theGlobalCatchAll_doesNotTakeTheInviteErrors() throws Exception {
    var mvc =
        MockMvcBuilders.standaloneSetup(new MissingInviteController())
            .setControllerAdvice(new GlobalExceptionHandler(), handler)
            .build();

    mvc.perform(get("/invite"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("invite_not_found"));
  }
}
