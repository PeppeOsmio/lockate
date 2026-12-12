package com.peppeosmio.lockate.pubsub;

import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Properties;
import lombok.extern.slf4j.Slf4j;
import org.postgresql.PGConnection;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Listens on {@link #CHANNEL} on a connection of its own, outside the pool: a LISTEN lasts as long
 * as its connection, and a pooled one would be handed to other requests. Behind a pooler such as
 * Supabase's it needs the session mode. When the connection drops it opens a new one; what is sent
 * in between is lost, like a dropped Redis subscription before.
 */
@Slf4j
@Component
public class PgListener {
  static final String CHANNEL = "lockate_pubsub";
  private static final int WAIT_MILLIS = 10_000;
  private static final Duration MAX_BACKOFF = Duration.ofSeconds(30);

  private final DataSourceProperties properties;
  private final PubSub pubSub;
  private final Thread thread;
  private volatile boolean running = true;
  private volatile Connection connection;

  public PgListener(DataSourceProperties properties, PubSub pubSub) {
    this.properties = properties;
    this.pubSub = pubSub;
    this.thread = Thread.ofPlatform().name("pg-listener").daemon().unstarted(this::run);
  }

  @EventListener(ApplicationReadyEvent.class)
  public void start() {
    thread.start();
  }

  private void run() {
    var backoff = Duration.ofSeconds(1);
    while (running) {
      try (var listening = connect()) {
        connection = listening;
        backoff = Duration.ofSeconds(1);
        var pg = listening.unwrap(PGConnection.class);
        while (running) {
          var notifications = pg.getNotifications(WAIT_MILLIS);
          if (notifications != null && notifications.length > 0) {
            for (var notification : notifications) {
              pubSub.deliver(notification.getParameter());
            }
          } else {
            // A connection gone without a word only shows when we write to it
            try (var statement = listening.createStatement()) {
              statement.execute("SELECT 1");
            }
          }
        }
      } catch (SQLException e) {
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
    var info = new Properties();
    info.setProperty("user", properties.determineUsername());
    info.setProperty("password", properties.determinePassword());
    // seconds: a check that gets no answer ends the connection instead of waiting forever
    info.setProperty("socketTimeout", "30");
    var listening = DriverManager.getConnection(properties.determineUrl(), info);
    try (var statement = listening.createStatement()) {
      statement.execute("LISTEN " + CHANNEL);
    }
    log.info("[PubSub] Listening on {}", CHANNEL);
    return listening;
  }

  @PreDestroy
  public void stop() {
    running = false;
    thread.interrupt();
    var current = connection;
    if (current != null) {
      try {
        current.close();
      } catch (SQLException e) {
        log.debug("[PubSub] Closing the listening connection: {}", e.getMessage());
      }
    }
  }
}
