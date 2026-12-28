package com.peppeosmio.lockate.anonymous_group.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.peppeosmio.lockate.anonymous_group.jobs.JobRunService.Job;
import com.peppeosmio.lockate.anonymous_group.jobs.JobRunService.JobRun;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class JobRunServiceTest {

  @Mock private NamedParameterJdbcTemplate jdbc;

  private JobRunService service;

  @BeforeEach
  void setUp() {
    service = new JobRunService(jdbc);
  }

  @AfterEach
  void tearDown() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> upserted() {
    var params = ArgumentCaptor.forClass(Map.class);
    verify(jdbc).update(anyString(), params.capture());
    return params.getValue();
  }

  @Test
  void recorded_keepsTheTimeAndCountOfTheJob() {
    var before = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);

    service.recorded(Job.LOCATION_RETENTION, 3);

    var params = upserted();
    assertThat(params.get("name")).isEqualTo("location-retention");
    assertThat((LocalDateTime) params.get("ranAt")).isAfterOrEqualTo(before);
    assertThat(params.get("count")).isEqualTo(3L);
  }

  @Test
  void recorded_inATransaction_isWrittenInIt() {
    TransactionSynchronizationManager.initSynchronization();

    service.recorded(Job.LOCATION_RETENTION, 10);

    assertThat(upserted().get("count")).isEqualTo(10L);
    assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
  }

  @Test
  @SuppressWarnings("unchecked")
  void last_readsTheRecordedRun() throws Exception {
    var at = LocalDateTime.of(2026, 11, 21, 10, 0);
    var row = mock(ResultSet.class);
    when(row.getObject("last_run_at", LocalDateTime.class)).thenReturn(at);
    when(row.getLong("last_count")).thenReturn(7L);
    when(jdbc.query(anyString(), eq(Map.of("name", "location-retention")), any(RowMapper.class)))
        .thenAnswer(i -> List.of(i.getArgument(2, RowMapper.class).mapRow(row, 0)));

    assertThat(service.last(Job.LOCATION_RETENTION)).contains(new JobRun(at, 7));
  }

  @Test
  @SuppressWarnings("unchecked")
  void last_isEmptyWhenTheJobNeverRan() {
    when(jdbc.query(anyString(), anyMap(), any(RowMapper.class))).thenReturn(List.of());

    assertThat(service.last(Job.LOCATION_RETENTION)).isEmpty();
  }
}
