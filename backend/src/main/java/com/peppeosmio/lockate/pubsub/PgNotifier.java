package com.peppeosmio.lockate.pubsub;

import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.stereotype.Component;

/**
 * Sends a NOTIFY on {@link PgListener#CHANNEL} on one pooled connection it keeps, with auto-commit,
 * so a notification never waits for a connection while its caller holds one, and goes out in the
 * order it was sent. A broken connection is replaced once before giving up.
 */
@Component
public class PgNotifier {
  private static final String NOTIFY = "SELECT pg_notify(?, ?)";

  private final DataSource dataSource;
  private Connection connection;

  public PgNotifier(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  public synchronized void notify(String payload) {
    try {
      send(payload);
    } catch (SQLException first) {
      close();
      try {
        send(payload);
      } catch (SQLException second) {
        close();
        throw new DataAccessResourceFailureException("NOTIFY failed", second);
      }
    }
  }

  private void send(String payload) throws SQLException {
    if (connection == null) {
      connection = dataSource.getConnection();
      connection.setAutoCommit(true);
    }
    try (var statement = connection.prepareStatement(NOTIFY)) {
      statement.setString(1, PgListener.CHANNEL);
      statement.setString(2, payload);
      statement.execute();
    }
  }

  @PreDestroy
  public synchronized void close() {
    if (connection == null) {
      return;
    }
    try {
      connection.close();
    } catch (SQLException ignored) {
      // the pool discards it
    }
    connection = null;
  }
}
