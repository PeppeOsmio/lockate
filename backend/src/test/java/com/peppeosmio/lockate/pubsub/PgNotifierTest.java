package com.peppeosmio.lockate.pubsub;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

@ExtendWith(MockitoExtension.class)
class PgNotifierTest {

  @Mock private JdbcTemplate jdbcTemplate;

  @Test
  void notify_goesThroughTheJdbcTemplateSoItJoinsTheCallersTransaction() {
    new PgNotifier(jdbcTemplate).notify("ag-1-events\n{}");

    verify(jdbcTemplate)
        .query(
            eq("SELECT pg_notify(?, ?)"),
            any(ResultSetExtractor.class),
            eq("lockate_pubsub"),
            eq("ag-1-events\n{}"));
  }
}
