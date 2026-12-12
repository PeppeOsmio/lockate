package com.peppeosmio.lockate.pubsub;

import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.stereotype.Component;

/** Sends a NOTIFY on {@link PgListener#CHANNEL} */
@Component
public class PgNotifier {
  private final DataSource dataSource;

  public PgNotifier(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  /**
   * Runs on a connection of its own, with auto-commit, never in the caller's transaction: a NOTIFY
   * in a transaction goes out only at its commit, and one run after the commit (from an afterCommit
   * hook) would wait for a commit that never comes.
   */
  public void notify(String payload) {
    try (var connection = dataSource.getConnection();
        var statement = connection.prepareStatement("SELECT pg_notify(?, ?)")) {
      connection.setAutoCommit(true);
      statement.setString(1, PgListener.CHANNEL);
      statement.setString(2, payload);
      statement.execute();
    } catch (SQLException e) {
      throw new DataAccessResourceFailureException("Can't send a notification", e);
    }
  }
}
