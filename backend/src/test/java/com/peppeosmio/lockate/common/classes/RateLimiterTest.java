package com.peppeosmio.lockate.common.classes;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

  private static final class MovableClock extends Clock {
    private Instant now = Instant.parse("2026-12-12T10:00:00Z");

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  private final MovableClock clock = new MovableClock();
  private final RateLimiter<String> limiter = new RateLimiter<>(3, Duration.ofMinutes(1), clock);

  @Test
  void tryAcquire_allowsUpToTheLimitThenRefuses() {
    assertThat(limiter.tryAcquire("a")).isTrue();
    assertThat(limiter.tryAcquire("a")).isTrue();
    assertThat(limiter.tryAcquire("a")).isTrue();

    assertThat(limiter.tryAcquire("a")).isFalse();
  }

  @Test
  void tryAcquire_countsEachKeyOnItsOwn() {
    for (int i = 0; i < 3; i++) {
      limiter.tryAcquire("a");
    }

    assertThat(limiter.tryAcquire("b")).isTrue();
  }

  @Test
  void tryAcquire_allowsAgainOnceTheOldestLeavesTheWindow() {
    limiter.tryAcquire("a");
    clock.advance(Duration.ofSeconds(30));
    limiter.tryAcquire("a");
    limiter.tryAcquire("a");
    assertThat(limiter.tryAcquire("a")).isFalse();

    clock.advance(Duration.ofSeconds(30));

    assertThat(limiter.tryAcquire("a")).isTrue();
    assertThat(limiter.tryAcquire("a")).isFalse();
  }

  @Test
  void tryAcquire_aRefusedEventIsNotCounted() {
    for (int i = 0; i < 3; i++) {
      limiter.tryAcquire("a");
    }
    for (int i = 0; i < 10; i++) {
      limiter.tryAcquire("a");
    }

    clock.advance(Duration.ofMinutes(1));

    assertThat(limiter.tryAcquire("a")).isTrue();
  }

  @Test
  void keysIdleForAWindow_areForgotten() {
    limiter.tryAcquire("a");
    limiter.tryAcquire("b");
    assertThat(limiter.trackedKeys()).isEqualTo(2);

    clock.advance(Duration.ofMinutes(2));
    limiter.tryAcquire("c");

    assertThat(limiter.trackedKeys()).isEqualTo(1);
  }
}
