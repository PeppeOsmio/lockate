package com.peppeosmio.lockate.anonymous_group.sse;

import com.peppeosmio.lockate.anonymous_group.dto.AGFrameDto;
import com.peppeosmio.lockate.anonymous_group.exceptions.AGNotFoundException;
import com.peppeosmio.lockate.anonymous_group.service.AnonymousGroupService;
import com.peppeosmio.lockate.pubsub.PubSub;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * A group as it happens, streamed to a member only while it looks at the group: a {@code snapshot}
 * event (members with their last saved record, places), then a {@code location} event for each
 * member message and a {@code frame} event ({@link AGFrameDto}) for each change and place event.
 * Our own place events and sharing changes aren't sent back to us. The stream ends after the {@code
 * member.left} of our removal or the {@code group.deleted} frame.
 *
 * <p>Each stream writes on a virtual thread of its own, from a bounded queue: what arrives from
 * {@link PubSub} is only queued, so a client that doesn't read holds up nobody else. A stream whose
 * queue fills up is ended, and its app reconnects with a snapshot. The same thread sends a
 * heartbeat when nothing else went out for a while, so the app knows the stream is alive.
 */
@Slf4j
@Component
public class AGStreams {
  private static final Duration HEARTBEAT = Duration.ofSeconds(15);
  // a few minutes of a busy group: a stream further behind is better off with a new snapshot
  private static final int QUEUE_CAPACITY = 256;
  private static final SseEmitter.SseEventBuilder END = SseEmitter.event();

  private final ObjectMapper objectMapper;
  private final AnonymousGroupService anonymousGroupService;
  private final PubSub pubSub;
  private final Duration heartbeat;
  private final int queueCapacity;
  private final Set<Stream> streams = ConcurrentHashMap.newKeySet();

  @Autowired
  public AGStreams(
      ObjectMapper objectMapper, AnonymousGroupService anonymousGroupService, PubSub pubSub) {
    this(objectMapper, anonymousGroupService, pubSub, HEARTBEAT, QUEUE_CAPACITY);
  }

  AGStreams(
      ObjectMapper objectMapper,
      AnonymousGroupService anonymousGroupService,
      PubSub pubSub,
      Duration heartbeat,
      int queueCapacity) {
    this.objectMapper = objectMapper;
    this.anonymousGroupService = anonymousGroupService;
    this.pubSub = pubSub;
    this.heartbeat = heartbeat;
    this.queueCapacity = queueCapacity;
    // the apps reconnect at once and get a snapshot with what the streams missed
    pubSub.onMissedMessages(this::closeAll);
  }

  /**
   * What arrives while the snapshot is being built is held back, in order, and queued right after
   * it, so the client never applies anything before the snapshot. Only its own thread touches the
   * emitter once the snapshot is queued: a write, and even a {@code complete()}, waits for a socket
   * that may not be read.
   */
  private class Stream {
    final SseEmitter emitter;
    final UUID ownMemberId;
    final String locationsChannel;
    final String eventsChannel;
    final List<SseEmitter.SseEventBuilder> pending = new ArrayList<>();
    final BlockingQueue<SseEmitter.SseEventBuilder> queue = new ArrayBlockingQueue<>(queueCapacity);
    boolean snapshotQueued = false;
    volatile boolean closed = false;
    // the container already ended the response: completing it again is not ours to do
    volatile boolean endedByContainer = false;
    Thread writer;
    Consumer<String> locationsListener;
    Consumer<String> eventsListener;

    Stream(SseEmitter emitter, UUID anonymousGroupId, UUID ownMemberId) {
      this.emitter = emitter;
      this.ownMemberId = ownMemberId;
      this.locationsChannel = AnonymousGroupService.getAGLocationsChannel(anonymousGroupId);
      this.eventsChannel = AnonymousGroupService.getAGEventsChannel(anonymousGroupId);
    }

    synchronized void onLocation(String message) {
      queueOrHold(SseEmitter.event().name("location").data(message));
    }

    synchronized void onSnapshot(String snapshot) {
      snapshotQueued = true;
      queue(SseEmitter.event().name("snapshot").data(snapshot));
      pending.forEach(this::queue);
      pending.clear();
      writer = Thread.ofVirtual().name("sse-stream").start(this::write);
    }

    synchronized void onEvent(String message) {
      AGFrameDto frame;
      try {
        frame = objectMapper.readValue(message, AGFrameDto.class);
      } catch (JacksonException e) {
        log.warn("[SSE] Can't read frame: " + e.getMessage());
        return;
      }
      var aboutUs = ownMemberId.equals(frame.memberId());
      var type = frame.type();
      if (aboutUs
          && (AGFrameDto.PLACE_EVENT.equals(type) || AGFrameDto.MEMBER_PRESENCE.equals(type))) {
        return;
      }
      queueOrHold(SseEmitter.event().name("frame").data(message));
      if (AGFrameDto.GROUP_DELETED.equals(type)
          || (AGFrameDto.MEMBER_LEFT.equals(type) && aboutUs)) {
        queueOrHold(END);
      }
    }

    private void queueOrHold(SseEmitter.SseEventBuilder event) {
      if (snapshotQueued) {
        queue(event);
      } else {
        pending.add(event);
      }
    }

    private void queue(SseEmitter.SseEventBuilder event) {
      if (closed) {
        return;
      }
      if (!queue.offer(event)) {
        log.info("[SSE] Ended a stream that fell {} events behind", queueCapacity);
        close();
      }
    }

    private void write() {
      try {
        while (!closed) {
          var event = queue.poll(heartbeat.toMillis(), TimeUnit.MILLISECONDS);
          if (event == END) {
            break;
          }
          emitter.send(event != null ? event : SseEmitter.event().comment("heartbeat"));
        }
      } catch (InterruptedException | IOException | IllegalStateException e) {
        // closed, or the client is gone
      }
      close();
      if (!endedByContainer) {
        emitter.complete();
      }
    }

    void onContainerEnd() {
      endedByContainer = true;
      close();
    }

    /** Never waits: it can run on the thread that delivers to every stream. */
    synchronized void close() {
      if (closed) {
        return;
      }
      closed = true;
      streams.remove(this);
      if (locationsListener != null) {
        pubSub.unsubscribe(locationsChannel, locationsListener);
      }
      if (eventsListener != null) {
        pubSub.unsubscribe(eventsChannel, eventsListener);
      }
      if (writer != null && writer != Thread.currentThread()) {
        writer.interrupt();
      }
    }
  }

  public SseEmitter open(UUID anonymousGroupId, UUID memberId, SseEmitter emitter)
      throws AGNotFoundException {
    var stream = new Stream(emitter, anonymousGroupId, memberId);
    emitter.onCompletion(stream::onContainerEnd);
    emitter.onTimeout(stream::onContainerEnd);
    emitter.onError(e -> stream.onContainerEnd());
    streams.add(stream);
    stream.locationsListener = pubSub.subscribe(stream.locationsChannel, stream::onLocation);
    stream.eventsListener = pubSub.subscribe(stream.eventsChannel, stream::onEvent);
    try {
      var snapshot = anonymousGroupService.getSnapshot(anonymousGroupId);
      stream.onSnapshot(objectMapper.writeValueAsString(snapshot));
    } catch (AGNotFoundException e) {
      stream.close();
      throw e;
    }
    return emitter;
  }

  /** Each stream ends its response on its own thread, so the apps reconnect. */
  void closeAll() {
    streams.forEach(Stream::close);
  }

  @PreDestroy
  public void shutdown() {
    closeAll();
  }
}
