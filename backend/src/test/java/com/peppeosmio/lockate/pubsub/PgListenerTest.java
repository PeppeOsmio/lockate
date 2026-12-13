package com.peppeosmio.lockate.pubsub;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;

@ExtendWith(MockitoExtension.class)
class PgListenerTest {

  @Mock private DataSource dataSource;
  @Mock private Connection connection;
  @Mock private PGConnection pgConnection;
  @Mock private Statement statement;
  @Mock private PubSub pubSub;
  @Mock private PGNotification notification;

  private PgListener listener;

  @BeforeEach
  void setUp() throws Exception {
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(connection.unwrap(PGConnection.class)).thenReturn(pgConnection);
    lenient().when(notification.getParameter()).thenReturn("ag-1-events\nframe");
  }

  @AfterEach
  void tearDown() {
    listener.stop();
  }

  @Test
  void aQuietConnection_isChecked() throws Exception {
    when(pgConnection.getNotifications(anyInt())).thenReturn(null);
    listener = new PgListener(dataSource, pubSub, Duration.ZERO);

    listener.start();

    verify(statement, timeout(2000)).execute("LISTEN lockate_pubsub");
    verify(statement, timeout(2000).atLeast(2)).execute("SELECT 1");
  }

  // Supabase's pooler sends a client silent for a minute a ParameterStatus that the driver can't
  // read while it waits for notifications, and the LISTEN is lost
  @Test
  void aConnectionBusyWithNotifications_isStillChecked() throws Exception {
    when(pgConnection.getNotifications(anyInt())).thenReturn(new PGNotification[] {notification});
    listener = new PgListener(dataSource, pubSub, Duration.ZERO);

    listener.start();

    verify(pubSub, timeout(2000).atLeast(2)).deliver("ag-1-events\nframe");
    verify(statement, timeout(2000).atLeast(2)).execute("SELECT 1");
  }
}
