package com.peppeosmio.lockate.anonymous_group.jobs;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * When each job last finished and how many records it handled, for the admin's overview: one row
 * per job in {@code job_run}, so it is the last run of any instance.
 */
@Service
public class JobRunService {

  public enum Job {
    LOCATION_RETENTION("location-retention");

    private final String name;

    Job(String name) {
      this.name = name;
    }
  }

  public record JobRun(LocalDateTime at, long count) {}

  private final NamedParameterJdbcTemplate jdbc;

  public JobRunService(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** Records a run that handled {@code count} records, in the job's transaction if any */
  public void recorded(Job job, long count) {
    jdbc.update(
        """
        INSERT INTO job_run (name, last_run_at, last_count) VALUES (:name, :ranAt, :count)
        ON CONFLICT (name) DO UPDATE
        SET last_run_at = EXCLUDED.last_run_at, last_count = EXCLUDED.last_count
        """,
        Map.of("name", job.name, "ranAt", LocalDateTime.now(ZoneOffset.UTC), "count", count));
  }

  public Optional<JobRun> last(Job job) {
    return jdbc
        .query(
            "SELECT last_run_at, last_count FROM job_run WHERE name = :name",
            Map.of("name", job.name),
            (rs, row) ->
                new JobRun(
                    rs.getObject("last_run_at", LocalDateTime.class), rs.getLong("last_count")))
        .stream()
        .findFirst();
  }
}
