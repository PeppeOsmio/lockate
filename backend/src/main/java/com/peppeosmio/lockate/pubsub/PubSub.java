package com.peppeosmio.lockate.pubsub;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Messages to every backend instance, through PostgreSQL's NOTIFY on one channel. A message names
 * its own channel (a group's locations or events), and each instance hands it to the listeners it
 * has on that channel. Every message goes through PostgreSQL, the ones for this instance too, and
 * {@link PgListener} delivers them on one thread, so each listener gets them in the order they were
 * sent.
 */
@Slf4j
@Service
public class PubSub {
  // PostgreSQL refuses a NOTIFY payload of 8000 bytes or more
  static final int MAX_PAYLOAD_BYTES = 8000;

  private final PgNotifier notifier;
  private final Map<String, Set<Consumer<String>>> listeners = new ConcurrentHashMap<>();

  public PubSub(PgNotifier notifier) {
    this.notifier = notifier;
  }

  public void publish(String channel, String message) {
    var payload = channel + "\n" + message;
    if (payload.getBytes(StandardCharsets.UTF_8).length >= MAX_PAYLOAD_BYTES) {
      throw new IllegalArgumentException("Message too big for a notification on " + channel);
    }
    notifier.notify(payload);
  }

  /**
   * @return the listener, to pass to {@link #unsubscribe}
   */
  public Consumer<String> subscribe(String channel, Consumer<String> listener) {
    listeners.computeIfAbsent(channel, c -> ConcurrentHashMap.newKeySet()).add(listener);
    return listener;
  }

  public void unsubscribe(String channel, Consumer<String> listener) {
    listeners.computeIfPresent(
        channel,
        (c, channelListeners) -> {
          channelListeners.remove(listener);
          return channelListeners.isEmpty() ? null : channelListeners;
        });
  }

  /** A notification from PostgreSQL */
  void deliver(String payload) {
    var newline = payload.indexOf('\n');
    if (newline < 0) {
      log.warn("[PubSub] Ignored a notification without a channel");
      return;
    }
    var channelListeners = listeners.get(payload.substring(0, newline));
    if (channelListeners == null) {
      return;
    }
    var message = payload.substring(newline + 1);
    for (var listener : channelListeners) {
      try {
        listener.accept(message);
      } catch (RuntimeException e) {
        log.warn("[PubSub] A listener failed: {}", e.getMessage());
      }
    }
  }
}
