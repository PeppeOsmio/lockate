package com.peppeosmio.lockate.anonymous_group.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.peppeosmio.lockate.anonymous_group.configuration_properties.AGLocationConfigurationProperties;
import com.peppeosmio.lockate.anonymous_group.live.MemberLiveRepository;
import com.peppeosmio.lockate.anonymous_group.repository.AGLocationRepository;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LocationRetentionJobTest {

  @Mock private AGLocationConfigurationProperties agLocationConfigurationProperties;
  @Mock private AGLocationRepository agLocationRepository;
  @Mock private JobRunService jobRunService;
  @Mock private MemberLiveRepository memberLiveRepository;

  private LocationRetentionJob job;

  @BeforeEach
  void setUp() {
    job =
        new LocationRetentionJob(
            agLocationConfigurationProperties,
            agLocationRepository,
            memberLiveRepository,
            jobRunService);
  }

  @Test
  void cleanupOldLocations_passesCutoffBasedOnConfiguredRetentionDuration() {
    var retention = Duration.ofDays(30);
    when(agLocationConfigurationProperties.getDuration()).thenReturn(retention);
    when(agLocationRepository.deleteOldLocations(any())).thenReturn(5);
    var before = Instant.now();

    var deleted = job.cleanupOldLocations();

    var after = Instant.now();
    var captor = ArgumentCaptor.forClass(Instant.class);
    verify(agLocationRepository).deleteOldLocations(captor.capture());
    var expectedCutoffLowerBound = before.minus(retention);
    var expectedCutoffUpperBound = after.minus(retention);
    assertThat(captor.getValue())
        .isBetween(
            expectedCutoffLowerBound.minusSeconds(1), expectedCutoffUpperBound.plusSeconds(1));
    verify(jobRunService).recorded(JobRunService.Job.LOCATION_RETENTION, 5);
    assertThat(deleted).isEqualTo(5);
    var liveCutoff = ArgumentCaptor.forClass(java.time.LocalDateTime.class);
    verify(memberLiveRepository).deleteSentBefore(liveCutoff.capture());
    assertThat(liveCutoff.getValue())
        .isEqualTo(java.time.LocalDateTime.ofInstant(captor.getValue(), java.time.ZoneOffset.UTC));
  }
}
