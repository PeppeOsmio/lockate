package com.peppeosmio.lockate.pubsub;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Sends a NOTIFY on {@link PgListener#CHANNEL} */
@Component
public class PgNotifier {
  private final JdbcTemplate jdbcTemplate;

  public PgNotifier(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  /**
   * Inside a transaction it runs on the transaction's connection, and PostgreSQL sends it only when
   * that commits (never on a rollback); outside one it goes at once. It never takes a second pooled
   * connection while the caller holds one.
   */
  public void notify(String payload) {
    jdbcTemplate.query("SELECT pg_notify(?, ?)", rs -> null, PgListener.CHANNEL, payload);
  }
}
