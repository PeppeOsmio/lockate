package com.peppeosmio.lockate.jobs;

import com.peppeosmio.lockate.anonymous_group.jobs.LocationRetentionJob;
import com.peppeosmio.lockate.anonymous_group.presence.AGPresenceService;
import com.peppeosmio.lockate.common.dto.ErrorResponseDto;
import com.peppeosmio.lockate.invite.InviteService;
import com.peppeosmio.lockate.jobs.dto.PresenceRunDto;
import com.peppeosmio.lockate.jobs.dto.RetentionRunDto;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The background jobs, run only when an external scheduler calls them with the jobs token. The
 * backend doesn't start without one, so the retention can't be left off by mistake.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/jobs")
public class JobsController {

  static final String TOKEN_HEADER = "X-Jobs-Token";

  private final byte[] jobsToken;
  private final LocationRetentionJob locationRetentionJob;
  private final InviteService inviteService;
  private final AGPresenceService presenceService;

  public JobsController(
      @Value("${lockate.jobs-token}") String jobsToken,
      LocationRetentionJob locationRetentionJob,
      InviteService inviteService,
      AGPresenceService presenceService) {
    if (jobsToken == null || jobsToken.isBlank()) {
      throw new IllegalStateException(
          "JOBS_TOKEN environment variable must be set to a non-empty value");
    }
    this.jobsToken = jobsToken.trim().getBytes(StandardCharsets.UTF_8);
    this.locationRetentionJob = locationRetentionJob;
    this.inviteService = inviteService;
    this.presenceService = presenceService;
  }

  /** Deletes the saved positions past the retention and the expired invites */
  @PostMapping("/retention")
  public ResponseEntity<?> retention(
      @RequestHeader(value = TOKEN_HEADER, required = false) String token) {
    var refused = refuse(token);
    if (refused != null) {
      return refused;
    }
    var deletedLocations = locationRetentionJob.cleanupOldLocations();
    var deletedInvites = inviteService.deleteExpiredInvites();
    log.info("[Jobs] Retention deleted {} expired invites", deletedInvites);
    return ResponseEntity.ok(new RetentionRunDto(deletedLocations, deletedInvites));
  }

  /** Announces offline the members that stopped sending */
  @PostMapping("/presence")
  public ResponseEntity<?> presence(
      @RequestHeader(value = TOKEN_HEADER, required = false) String token) {
    var refused = refuse(token);
    if (refused != null) {
      return refused;
    }
    return ResponseEntity.ok(new PresenceRunDto(presenceService.markOfflineWhoStopped()));
  }

  // Null when the request may run the job
  private ResponseEntity<?> refuse(String token) {
    if (token == null) {
      return ResponseEntity.status(401).body(new ErrorResponseDto("missing_jobs_token"));
    }
    if (!MessageDigest.isEqual(jobsToken, token.trim().getBytes(StandardCharsets.UTF_8))) {
      log.warn("[Jobs] Refused a wrong jobs token");
      return ResponseEntity.status(401).body(new ErrorResponseDto("invalid_jobs_token"));
    }
    return null;
  }
}
