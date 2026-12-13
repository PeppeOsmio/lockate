package com.peppeosmio.lockate.pubsub;

import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.postgresql.PGConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Listens on {@link #CHANNEL} on one connection of the pool, kept for as long as it works: a LISTEN
 * lasts as long as its connection, so it is never handed back while listening. Taking it from the
 * pool gives it the same settings as every other connection (credentials, SSL). Behind a pooler
 * such as Supabase's it needs the session mode. When the connection drops it takes a new one; what
 * is sent in between is lost, so once listening again it tells {@link PubSub}'s missed-messages
 * listeners.
 */
@Slf4j
@Component
public class PgListener {
  static final String CHANNEL = "lockate_pubsub";
  private static final int WAIT_MILLIS = 10_000;
  private static final int NETWORK_TIMEOUT_MILLIS = 30_000;
  private static final Duration MAX_BACKOFF = Duration.ofSeconds(30);
  private static final Duration CHECK_EVERY = Duration.ofSeconds(10);

  private final DataSource dataSource;
  private final PubSub pubSub;
  private final Duration checkEvery;
  private final Thread thread;
  private volatile boolean running = true;
  private volatile Connection connection;

  @Autowired
  public PgListener(DataSource dataSource, PubSub pubSub) {
    this(dataSource, pubSub, CHECK_EVERY);
  }

  PgListener(DataSource dataSource, PubSub pubSub, Duration checkEvery) {
    this.dataSource = dataSource;
    this.pubSub = pubSub;
    this.checkEvery = checkEvery;
    this.thread = Thread.ofPlatform().name("pg-listener").daemon().unstarted(this::run);
  }

  @EventListener(ApplicationReadyEvent.class)
  public void start() {
    thread.start();
  }

  private void run() {
    var backoff = Duration.ofSeconds(1);
    var reconnecting = false;
    while (running) {
      Connection listening = null;
      try {
        listening = connect();
        connection = listening;
        backoff = Duration.ofSeconds(1);
        if (reconnecting) {
          pubSub.missedMessages();
        }
        reconnecting = true;
        var pg = listening.unwrap(PGConnection.class);
        var checkedAt = System.nanoTime();
        while (running) {
          var notifications = pg.getNotifications(WAIT_MILLIS);
          if (notifications != null) {
            for (var notification : notifications) {
              pubSub.deliver(notification.getParameter());
            }
          }
          // A connection gone without a word only shows when we write to it. Written to even while
          // notifications keep coming: Supabase's pooler sends a client silent for a minute a
          // ParameterStatus, which the driver can't read while it waits for notifications
          if (System.nanoTime() - checkedAt >= checkEvery.toNanos()) {
            try (var statement = listening.createStatement()) {
              statement.execute("SELECT 1");
            }
            checkedAt = System.nanoTime();
          }
        }
      } catch (SQLException | RuntimeException e) {
        release(listening);
        if (!running) {
          return;
        }
        log.warn(
            "[PubSub] Lost the listening connection, retrying in {}: {}", backoff, e.getMessage());
        try {
          Thread.sleep(backoff);
        } catch (InterruptedException interrupted) {
          return;
        }
        backoff =
            backoff.multipliedBy(2).compareTo(MAX_BACKOFF) > 0
                ? MAX_BACKOFF
                : backoff.multipliedBy(2);
      }
    }
  }

  private Connection connect() throws SQLException {
    var listening = dataSource.getConnection();
    try {
      listening.setAutoCommit(true);
      // A check that gets no answer ends the connection instead of waiting forever
      listening.setNetworkTimeout(Runnable::run, NETWORK_TIMEOUT_MILLIS);
      try (var statement = listening.createStatement()) {
        statement.execute("LISTEN " + CHANNEL);
      }
    } catch (SQLException | RuntimeException e) {
      listening.close();
      throw e;
    }
    log.info("[PubSub] Listening on {}", CHANNEL);
    return listening;
  }

  // Back to the pool without the LISTEN, or the next request using it would collect notifications
  private static void release(Connection listening) {
    if (listening == null) {
      return;
    }
    try (listening) {
      try (var statement = listening.createStatement()) {
        statement.execute("UNLISTEN *");
      }
    } catch (SQLException e) {
      log.debug("[PubSub] Releasing the listening connection: {}", e.getMessage());
    }
  }

  @PreDestroy
  public void stop() {
    running = false;
    thread.interrupt();
    release(connection);
  }
}
