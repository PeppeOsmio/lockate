package com.peppeosmio.lockate.anonymous_group.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.peppeosmio.lockate.anonymous_group.dto.AGFrameDto;
import com.peppeosmio.lockate.anonymous_group.dto.AGMemberDto;
import com.peppeosmio.lockate.anonymous_group.dto.LocationRecordDto;
import com.peppeosmio.lockate.anonymous_group.dto.MemberLocationDto;
import com.peppeosmio.lockate.anonymous_group.dto.PlaceEventDto;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGNotFoundException;
import com.peppeosmio.lockate.anonymous_group.service.AnonymousGroupService;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import com.peppeosmio.lockate.pubsub.PubSub;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class AGStreamsTest {

  @Mock private AnonymousGroupService anonymousGroupService;
  @Mock private PubSub pubSub;
  @Mock private Consumer<String> locationsListener;
  @Mock private Consumer<String> eventsListener;

  private final ObjectMapper objectMapper = new ObjectMapper();
  private AGStreams streams;
  private final UUID groupId = UUID.randomUUID();
  private final UUID memberId = UUID.randomUUID();
  private final ArgumentCaptor<Consumer<String>> locations = consumerCaptor();
  private final ArgumentCaptor<Consumer<String>> events = consumerCaptor();

  @SuppressWarnings("unchecked")
  private static ArgumentCaptor<Consumer<String>> consumerCaptor() {
    return ArgumentCaptor.forClass(Consumer.class);
  }

  /** Records what would be written to the response, and whether the stream was ended. */
  private static class RecordingEmitter extends SseEmitter {
    final List<String> sent = new ArrayList<>();
    boolean completed = false;
    boolean failing = false;

    @Override
    public synchronized void send(SseEventBuilder builder) throws IOException {
      if (failing) {
        throw new IOException("gone");
      }
      sent.add(
          builder.build().stream()
              .map(part -> part.getData().toString())
              .collect(Collectors.joining()));
    }

    @Override
    public synchronized void complete() {
      completed = true;
    }
  }

  @BeforeEach
  void setUp() {
    streams = new AGStreams(objectMapper, anonymousGroupService, pubSub);
  }

  @AfterEach
  void tearDown() {
    streams.shutdown();
  }

  private static EncryptedDataDto blob(String text) {
    return new EncryptedDataDto(
        java.util.Base64.getEncoder().encodeToString(text.getBytes()),
        java.util.Base64.getEncoder().encodeToString("iv".getBytes()));
  }

  private MemberLocationDto location(UUID member) {
    return new MemberLocationDto(
        member, new LocationRecordDto(blob("c"), blob("a"), blob("b"), LocalDateTime.now()));
  }

  private String json(Object value) {
    return objectMapper.writeValueAsString(value);
  }

  private RecordingEmitter open(AGFrameDto snapshot) throws Exception {
    when(pubSub.subscribe(eq("ag-" + groupId + "-locations"), locations.capture()))
        .thenReturn(locationsListener);
    when(pubSub.subscribe(eq("ag-" + groupId + "-events"), events.capture()))
        .thenReturn(eventsListener);
    when(anonymousGroupService.getSnapshot(groupId)).thenReturn(snapshot);
    var emitter = new RecordingEmitter();
    streams.open(groupId, memberId, emitter);
    return emitter;
  }

  private static AGFrameDto emptySnapshot() {
    return AGFrameDto.snapshot(List.of(), List.of());
  }

  @Test
  void missedMessages_endsEveryStreamSoTheAppsReconnectWithASnapshot() throws Exception {
    var onMissed = ArgumentCaptor.forClass(Runnable.class);
    verify(pubSub).onMissedMessages(onMissed.capture());
    var emitter = open(emptySnapshot());

    onMissed.getValue().run();

    assertThat(emitter.completed).isTrue();
  }

  @Test
  void open_sendsTheSnapshotFirst() throws Exception {
    var member =
        new AGMemberDto(
            UUID.randomUUID(),
            blob("n"),
            LocalDateTime.now(),
            false,
            Optional.of(
                new LocationRecordDto(blob("c"), blob("a"), blob("b"), LocalDateTime.now())),
            null);
    var snapshot = AGFrameDto.snapshot(List.of(member), List.of());

    var emitter = open(snapshot);

    assertThat(emitter.sent).hasSize(1);
    assertThat(emitter.sent.get(0)).contains("event:snapshot").contains(json(snapshot));
  }

  @Test
  void open_locationsArrivingDuringTheSnapshotAreSentAfterIt() throws Exception {
    var early = json(location(UUID.randomUUID()));
    when(pubSub.subscribe(eq("ag-" + groupId + "-locations"), locations.capture()))
        .thenReturn(locationsListener);
    when(pubSub.subscribe(eq("ag-" + groupId + "-events"), events.capture()))
        .thenReturn(eventsListener);
    when(anonymousGroupService.getSnapshot(groupId))
        .thenAnswer(
            i -> {
              locations.getValue().accept(early);
              return emptySnapshot();
            });
    var emitter = new RecordingEmitter();

    streams.open(groupId, memberId, emitter);

    assertThat(emitter.sent).hasSize(2);
    assertThat(emitter.sent.get(0)).contains("event:snapshot");
    assertThat(emitter.sent.get(1)).contains("event:location").contains(early);
  }

  @Test
  void location_isSentUnchanged() throws Exception {
    var emitter = open(emptySnapshot());
    var message = json(location(UUID.randomUUID()));

    locations.getValue().accept(message);

    assertThat(emitter.sent.get(1)).contains("event:location").contains(message);
  }

  @Test
  void open_eventsArrivingDuringTheSnapshotAreSentAfterItInOrder() throws Exception {
    var early = json(location(UUID.randomUUID()));
    var place = json(AGFrameDto.placeDeleted(UUID.randomUUID()));
    when(pubSub.subscribe(eq("ag-" + groupId + "-locations"), locations.capture()))
        .thenReturn(locationsListener);
    when(pubSub.subscribe(eq("ag-" + groupId + "-events"), events.capture()))
        .thenReturn(eventsListener);
    when(anonymousGroupService.getSnapshot(groupId))
        .thenAnswer(
            i -> {
              events.getValue().accept(place);
              locations.getValue().accept(early);
              return emptySnapshot();
            });
    var emitter = new RecordingEmitter();

    streams.open(groupId, memberId, emitter);

    assertThat(emitter.sent).hasSize(3);
    assertThat(emitter.sent.get(0)).contains("event:snapshot");
    assertThat(emitter.sent.get(1)).contains("event:frame").contains(place);
    assertThat(emitter.sent.get(2)).contains("event:location").contains(early);
  }

  @Test
  void groupEvents_areSentAsFrames() throws Exception {
    var emitter = open(emptySnapshot());
    var message = json(AGFrameDto.placeDeleted(UUID.randomUUID()));

    events.getValue().accept(message);

    assertThat(emitter.sent.get(1)).contains("event:frame").contains(message);
    assertThat(emitter.completed).isFalse();
  }

  @Test
  void othersPlaceEventsAndSharingChanges_areSent() throws Exception {
    var emitter = open(emptySnapshot());
    var other = UUID.randomUUID();

    events.getValue().accept(json(AGFrameDto.memberPresence(other, true, null)));
    events
        .getValue()
        .accept(
            json(
                AGFrameDto.placeEventOf(other, new PlaceEventDto(blob("e"), LocalDateTime.now()))));

    assertThat(emitter.sent).hasSize(3);
  }

  @Test
  void ownPlaceEventsAndSharingChanges_areNotSent() throws Exception {
    var emitter = open(emptySnapshot());

    events.getValue().accept(json(AGFrameDto.memberPresence(memberId, true, null)));
    events
        .getValue()
        .accept(
            json(
                AGFrameDto.placeEventOf(
                    memberId, new PlaceEventDto(blob("e"), LocalDateTime.now()))));

    assertThat(emitter.sent).hasSize(1);
  }

  @Test
  void ownMemberLeft_isSentThenEndsTheStream() throws Exception {
    var emitter = open(emptySnapshot());
    var message = json(AGFrameDto.memberLeft(memberId));

    events.getValue().accept(message);

    assertThat(emitter.sent.get(1)).contains("event:frame").contains(message);
    assertThat(emitter.completed).isTrue();
  }

  @Test
  void otherMemberLeft_isSentAndKeepsTheStream() throws Exception {
    var emitter = open(emptySnapshot());

    events.getValue().accept(json(AGFrameDto.memberLeft(UUID.randomUUID())));

    assertThat(emitter.sent).hasSize(2);
    assertThat(emitter.completed).isFalse();
  }

  @Test
  void groupDeleted_isSentThenEndsTheStream() throws Exception {
    var emitter = open(emptySnapshot());
    var message = json(AGFrameDto.groupDeleted());

    events.getValue().accept(message);

    assertThat(emitter.sent.get(1)).contains("event:frame").contains(message);
    assertThat(emitter.completed).isTrue();
  }

  @Test
  void open_missingGroup_unsubscribesAndThrows() throws Exception {
    when(pubSub.subscribe(eq("ag-" + groupId + "-locations"), any())).thenReturn(locationsListener);
    when(pubSub.subscribe(eq("ag-" + groupId + "-events"), any())).thenReturn(eventsListener);
    when(anonymousGroupService.getSnapshot(groupId)).thenThrow(new AGNotFoundException(groupId));

    assertThatThrownBy(() -> streams.open(groupId, memberId, new RecordingEmitter()))
        .isInstanceOf(AGNotFoundException.class);
    verify(pubSub).unsubscribe("ag-" + groupId + "-locations", locationsListener);
    verify(pubSub).unsubscribe("ag-" + groupId + "-events", eventsListener);
  }

  @Test
  void close_unsubscribesFromBothChannels() throws Exception {
    open(emptySnapshot());

    streams.closeAll();

    verify(pubSub).unsubscribe("ag-" + groupId + "-locations", locationsListener);
    verify(pubSub).unsubscribe("ag-" + groupId + "-events", eventsListener);
  }

  @Test
  void sendHeartbeats_sendsACommentToEveryStream() throws Exception {
    var emitter = open(emptySnapshot());

    streams.sendHeartbeats();

    assertThat(emitter.sent).hasSize(2);
    assertThat(emitter.sent.get(1)).startsWith(":");
  }

  @Test
  void sendHeartbeats_brokenStream_isEnded() throws Exception {
    var emitter = open(emptySnapshot());
    emitter.failing = true;

    streams.sendHeartbeats();

    assertThat(emitter.completed).isTrue();
  }
}
