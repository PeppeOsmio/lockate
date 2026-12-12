package com.peppeosmio.lockate.common.classes;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * At most {@code limit} events per key in any {@code window}, counted in memory on this instance
 * only. A refused event isn't counted, and a key idle for a whole window is forgotten.
 */
public class RateLimiter<K> {
  private final int limit;
  private final Duration window;
  private final Clock clock;
  private final Map<K, Deque<Instant>> recent = new ConcurrentHashMap<>();
  private Instant lastSweep;

  public RateLimiter(int limit, Duration window, Clock clock) {
    this.limit = limit;
    this.window = window;
    this.clock = clock;
    this.lastSweep = clock.instant();
  }

  /**
   * @return false when {@code key} already had {@code limit} events in the window
   */
  public boolean tryAcquire(K key) {
    var now = clock.instant();
    var since = now.minus(window);
    sweepIfDue(now, since);
    var allowed = new boolean[1];
    // compute runs atomically for the key, so a sweep can't drop an event being added
    recent.compute(
        key,
        (k, events) -> {
          var kept = events == null ? new ArrayDeque<Instant>() : events;
          dropOlder(kept, since);
          if (kept.size() < limit) {
            kept.addLast(now);
            allowed[0] = true;
          }
          return kept.isEmpty() ? null : kept;
        });
    return allowed[0];
  }

  int trackedKeys() {
    return recent.size();
  }

  // At most once a window, so the cost spreads over the window's events
  private void sweepIfDue(Instant now, Instant since) {
    synchronized (this) {
      if (lastSweep.isAfter(since)) {
        return;
      }
      lastSweep = now;
    }
    for (var key : recent.keySet()) {
      recent.computeIfPresent(
          key,
          (k, events) -> {
            dropOlder(events, since);
            return events.isEmpty() ? null : events;
          });
    }
  }

  private static void dropOlder(Deque<Instant> events, Instant since) {
    while (!events.isEmpty() && !events.peekFirst().isAfter(since)) {
      events.pollFirst();
    }
  }
}
