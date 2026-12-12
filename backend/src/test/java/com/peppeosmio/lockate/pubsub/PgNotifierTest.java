package com.peppeosmio.lockate.pubsub;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

@ExtendWith(MockitoExtension.class)
class PgNotifierTest {

  @Mock private DataSource dataSource;
  @Mock private Connection connection;
  @Mock private Connection secondConnection;
  @Mock private PreparedStatement statement;

  private PgNotifier notifier;

  @BeforeEach
  void setUp() {
    notifier = new PgNotifier(dataSource);
  }

  @Test
  void notify_keepsOneConnectionWithAutoCommitForEveryNotification() throws Exception {
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.prepareStatement("SELECT pg_notify(?, ?)")).thenReturn(statement);

    notifier.notify("ag-1-events\nfirst");
    notifier.notify("ag-1-events\nsecond");

    verify(dataSource, times(1)).getConnection();
    verify(connection).setAutoCommit(true);
    verify(statement, times(2)).setString(1, "lockate_pubsub");
    verify(statement).setString(2, "ag-1-events\nfirst");
    verify(statement).setString(2, "ag-1-events\nsecond");
    verify(statement, times(2)).execute();
  }

  @Test
  void notify_aBrokenConnection_isReplacedAndTheNotificationSentOnTheNewOne() throws Exception {
    var secondStatement = org.mockito.Mockito.mock(PreparedStatement.class);
    when(dataSource.getConnection()).thenReturn(connection, secondConnection);
    when(connection.prepareStatement("SELECT pg_notify(?, ?)")).thenThrow(new SQLException("gone"));
    when(secondConnection.prepareStatement("SELECT pg_notify(?, ?)")).thenReturn(secondStatement);

    notifier.notify("ag-1-events\nhello");

    verify(connection).close();
    verify(secondStatement).setString(2, "ag-1-events\nhello");
    verify(secondStatement).execute();
  }

  @Test
  void notify_failingOnTheNewConnectionToo_throws() throws Exception {
    when(dataSource.getConnection()).thenReturn(connection, secondConnection);
    when(connection.prepareStatement("SELECT pg_notify(?, ?)")).thenThrow(new SQLException("gone"));
    when(secondConnection.prepareStatement("SELECT pg_notify(?, ?)"))
        .thenThrow(new SQLException("still gone"));

    assertThatThrownBy(() -> notifier.notify("ag-1-events\nhello"))
        .isInstanceOf(DataAccessResourceFailureException.class);
    verify(secondConnection).close();
    verify(statement, never()).execute();
  }
}
