package com.peppeosmio.lockate.anonymous_group.jobs;

import com.peppeosmio.lockate.anonymous_group.configuration_properties.AGLocationConfigurationProperties;
import com.peppeosmio.lockate.anonymous_group.live.MemberLiveRepository;
import com.peppeosmio.lockate.anonymous_group.repository.AGLocationRepository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Deletes the positions older than the retention, keeping each member's last saved one in the
 * history
 */
@Slf4j
@Component
public class LocationRetentionJob {

  private final AGLocationConfigurationProperties agLocationConfigurationProperties;
  private final AGLocationRepository repository;
  private final MemberLiveRepository memberLiveRepository;
  private final JobRunService jobRunService;

  public LocationRetentionJob(
      AGLocationConfigurationProperties agLocationConfigurationProperties,
      AGLocationRepository repository,
      MemberLiveRepository memberLiveRepository,
      JobRunService jobRunService) {
    this.agLocationConfigurationProperties = agLocationConfigurationProperties;
    this.repository = repository;
    this.memberLiveRepository = memberLiveRepository;
    this.jobRunService = jobRunService;
  }

  /**
   * @return how many saved positions were deleted
   */
  @Transactional
  public int cleanupOldLocations() {
    var before = System.nanoTime();
    var cutoff = Instant.now().minus(agLocationConfigurationProperties.getDuration());
    var deleted = repository.deleteOldLocations(cutoff);
    // The last positions past the retention go too; the saved last one stays for the snapshot
    memberLiveRepository.deleteSentBefore(LocalDateTime.ofInstant(cutoff, ZoneOffset.UTC));
    var after = System.nanoTime();
    var durationMs = (after - before) / 1_000_000;
    log.info("[RetentionJob] Deleted {} old location records in {} ms", deleted, durationMs);
    jobRunService.recorded(JobRunService.Job.LOCATION_RETENTION, deleted);
    return deleted;
  }
}
