package com.peppeosmio.lockate.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.peppeosmio.lockate.anonymous_group.jobs.LocationRetentionJob;
import com.peppeosmio.lockate.anonymous_group.presence.AGPresenceService;
import com.peppeosmio.lockate.common.dto.ErrorResponseDto;
import com.peppeosmio.lockate.invite.InviteService;
import com.peppeosmio.lockate.jobs.dto.PresenceRunDto;
import com.peppeosmio.lockate.jobs.dto.RetentionRunDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JobsControllerTest {

  @Mock private LocationRetentionJob locationRetentionJob;
  @Mock private InviteService inviteService;
  @Mock private AGPresenceService presenceService;

  private JobsController controller(String jobsToken) {
    return new JobsController(jobsToken, locationRetentionJob, inviteService, presenceService);
  }

  @Test
  void retention_withTheToken_deletesOldPositionsAndExpiredInvites() {
    when(locationRetentionJob.cleanupOldLocations()).thenReturn(5);
    when(inviteService.deleteExpiredInvites()).thenReturn(2);

    var response = controller("the-jobs-token").retention("the-jobs-token");

    assertThat(response.getStatusCode().value()).isEqualTo(200);
    assertThat(response.getBody()).isEqualTo(new RetentionRunDto(5, 2));
  }

  @Test
  void retention_ignoresSpacesAroundTheTokens() {
    when(locationRetentionJob.cleanupOldLocations()).thenReturn(0);

    var response = controller(" the-jobs-token\n").retention("the-jobs-token ");

    assertThat(response.getStatusCode().value()).isEqualTo(200);
  }

  @Test
  void retention_withAWrongOrMissingToken_is401AndRunsNothing() {
    var wrong = controller("the-jobs-token").retention("another-token");
    var missing = controller("the-jobs-token").retention(null);

    assertThat(wrong.getStatusCode().value()).isEqualTo(401);
    assertThat(wrong.getBody()).isEqualTo(new ErrorResponseDto("invalid_jobs_token"));
    assertThat(missing.getStatusCode().value()).isEqualTo(401);
    assertThat(missing.getBody()).isEqualTo(new ErrorResponseDto("missing_jobs_token"));
    verifyNoInteractions(locationRetentionJob, inviteService, presenceService);
  }

  @Test
  void presence_withTheToken_marksOfflineWhoStoppedSending() {
    when(presenceService.markOfflineWhoStopped()).thenReturn(3);

    var response = controller("the-jobs-token").presence("the-jobs-token");

    assertThat(response.getStatusCode().value()).isEqualTo(200);
    assertThat(response.getBody()).isEqualTo(new PresenceRunDto(3));
  }

  @Test
  void presence_withAWrongToken_is401AndRunsNothing() {
    var response = controller("the-jobs-token").presence("another-token");

    assertThat(response.getStatusCode().value()).isEqualTo(401);
    verifyNoInteractions(presenceService);
  }

  @Test
  void aBlankJobsToken_stopsTheBackendFromStarting() {
    for (var blank : new String[] {null, "", "  "}) {
      assertThatThrownBy(() -> controller(blank))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("JOBS_TOKEN");
    }
  }
}
