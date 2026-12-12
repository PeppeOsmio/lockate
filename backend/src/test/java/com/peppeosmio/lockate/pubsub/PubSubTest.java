package com.peppeosmio.lockate.pubsub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.peppeosmio.lockate.anonymous_group.dto.AGFrameDto;
import com.peppeosmio.lockate.anonymous_group.dto.PlaceDto;
import com.peppeosmio.lockate.anonymous_group.service.AnonymousGroupService;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class PubSubTest {

  @Mock private PgNotifier notifier;

  private PubSub pubSub;

  @BeforeEach
  void setUp() {
    pubSub = new PubSub(notifier);
  }

  @AfterEach
  void clearTransactionSynchronization() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  private void commit() {
    TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
  }

  @Test
  void publish_inATransaction_sendsOnlyAfterTheCommit() {
    TransactionSynchronizationManager.initSynchronization();

    pubSub.publish("ag-1-events", "{\"a\":1}");

    verify(notifier, never()).notify(any());
    commit();
    verify(notifier).notify("ag-1-events\n{\"a\":1}");
  }

  @Test
  void publish_inATransactionRolledBack_sendsNothing() {
    TransactionSynchronizationManager.initSynchronization();

    pubSub.publish("ag-1-events", "{\"a\":1}");
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

    verify(notifier, never()).notify(any());
  }

  @Test
  void publish_failingAfterTheCommit_isLoggedAndDoesNotReachTheCaller() {
    doThrow(new DataAccessResourceFailureException("down")).when(notifier).notify(any());
    TransactionSynchronizationManager.initSynchronization();
    pubSub.publish("ag-1-events", "first");
    pubSub.publish("ag-1-events", "second");

    commit();

    verify(notifier).notify("ag-1-events\nfirst");
    verify(notifier).notify("ag-1-events\nsecond");
  }

  @Test
  void publish_failingOutsideATransaction_isLoggedAndDoesNotReachTheCaller() {
    doThrow(new DataAccessResourceFailureException("down")).when(notifier).notify(any());

    pubSub.publish("ag-1-events", "{\"a\":1}");

    verify(notifier).notify("ag-1-events\n{\"a\":1}");
  }

  @Test
  void publish_sendsTheChannelAndTheMessageInOneNotification() {
    pubSub.publish("ag-1-events", "{\"a\":1}");

    verify(notifier).notify("ag-1-events\n{\"a\":1}");
  }

  @Test
  void publish_aMessageOverThePostgresLimit_isRefusedAndNotSent() {
    var tooBig = "x".repeat(PubSub.MAX_PAYLOAD_BYTES);

    assertThatThrownBy(() -> pubSub.publish("ag-1-events", tooBig))
        .isInstanceOf(IllegalArgumentException.class);
    verify(notifier, never()).notify(any());
  }

  @Test
  void deliver_reachesOnlyTheListenersOfTheChannelInOrder() {
    var events = new ArrayList<String>();
    var other = new ArrayList<String>();
    pubSub.subscribe("ag-1-events", events::add);
    pubSub.subscribe("ag-2-events", other::add);

    pubSub.deliver("ag-1-events\nfirst");
    pubSub.deliver("ag-1-events\nsecond\nwith a newline");

    assertThat(events).containsExactly("first", "second\nwith a newline");
    assertThat(other).isEmpty();
  }

  @Test
  void deliver_afterUnsubscribe_reachesNobody() {
    var events = new ArrayList<String>();
    var listener = pubSub.subscribe("ag-1-events", events::add);

    pubSub.unsubscribe("ag-1-events", listener);
    pubSub.deliver("ag-1-events\nlate");

    assertThat(events).isEmpty();
  }

  @Test
  void deliver_twoListenersOnOneChannel_bothGetIt() {
    var first = new ArrayList<String>();
    var second = new ArrayList<String>();
    pubSub.subscribe("ag-1-events", first::add);
    pubSub.subscribe("ag-1-events", second::add);

    pubSub.deliver("ag-1-events\nhello");

    assertThat(first).containsExactly("hello");
    assertThat(second).containsExactly("hello");
  }

  @Test
  void deliver_aListenerThatThrows_doesntStopTheOthers() {
    var second = new ArrayList<String>();
    pubSub.subscribe(
        "ag-1-events",
        message -> {
          throw new IllegalStateException("broken");
        });
    pubSub.subscribe("ag-1-events", second::add);

    pubSub.deliver("ag-1-events\nhello");

    assertThat(second).containsExactly("hello");
  }

  @Test
  void missedMessages_runsWhatTheSubscribersRegistered() {
    var ran = new ArrayList<String>();
    pubSub.onMissedMessages(() -> ran.add("first"));
    pubSub.onMissedMessages(() -> ran.add("second"));

    pubSub.missedMessages();

    assertThat(ran).containsExactly("first", "second");
  }

  @Test
  void deliver_withoutAChannel_isIgnored() {
    var events = new ArrayList<String>();
    pubSub.subscribe("ag-1-events", events::add);

    pubSub.deliver("no channel");

    assertThat(events).isEmpty();
  }

  @Test
  void theLargestFrame_fitsInOneNotification() {
    var objectMapper = new ObjectMapper();
    var frame =
        AGFrameDto.placeUpserted(
            new PlaceDto(
                UUID.randomUUID(),
                blob(AnonymousGroupService.COORDINATES_CIPHER_BYTES),
                blob(AnonymousGroupService.PLACE_RADIUS_CIPHER_BYTES),
                blob(AnonymousGroupService.NAME_CIPHER_BYTES),
                LocalDateTime.now()));
    var channel = AnonymousGroupService.getAGEventsChannel(UUID.randomUUID());
    var payload = channel + "\n" + objectMapper.writeValueAsString(frame);

    assertThat(payload.getBytes(StandardCharsets.UTF_8).length)
        .isLessThan(PubSub.MAX_PAYLOAD_BYTES / 4);
  }

  private static EncryptedDataDto blob(int bytes) {
    var encoder = Base64.getEncoder();
    return new EncryptedDataDto(
        encoder.encodeToString(new byte[bytes]), encoder.encodeToString(new byte[12]));
  }
}
