package com.peppeosmio.lockate.jobs;

import com.peppeosmio.lockate.anonymous_group.jobs.LocationRetentionJob;
import com.peppeosmio.lockate.common.dto.ErrorResponseDto;
import com.peppeosmio.lockate.invite.InviteService;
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
 * The background jobs, run only when an external scheduler calls them with the jobs token. Without
 * a token configured they don't exist (404).
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/jobs")
public class JobsController {

  static final String TOKEN_HEADER = "X-Jobs-Token";

  private final byte[] jobsToken;
  private final LocationRetentionJob locationRetentionJob;
  private final InviteService inviteService;

  public JobsController(
      @Value("${lockate.jobs-token}") String jobsToken,
      LocationRetentionJob locationRetentionJob,
      InviteService inviteService) {
    this.jobsToken =
        jobsToken == null || jobsToken.isBlank()
            ? null
            : jobsToken.trim().getBytes(StandardCharsets.UTF_8);
    this.locationRetentionJob = locationRetentionJob;
    this.inviteService = inviteService;
    if (this.jobsToken == null) {
      log.warn("[Jobs] JOBS_TOKEN is not set: no job runs, old positions and invites stay");
    }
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

  // Null when the request may run the job
  private ResponseEntity<?> refuse(String token) {
    if (jobsToken == null) {
      return ResponseEntity.notFound().build();
    }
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
