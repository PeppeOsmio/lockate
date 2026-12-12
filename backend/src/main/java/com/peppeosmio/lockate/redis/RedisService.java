package com.peppeosmio.lockate.redis;

import java.time.Duration;
import java.util.Optional;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class RedisService {
  private final RedisTemplate<String, String> redisTemplate;

  public RedisService(RedisConnectionFactory connectionFactory) {
    this.redisTemplate = new StringRedisTemplate();
    this.redisTemplate.setConnectionFactory(connectionFactory);
    this.redisTemplate.afterPropertiesSet();
  }

  /** Sets the value with no expiry */
  public void setValue(String key, String value) {
    redisTemplate.opsForValue().set(key, value);
  }

  public Optional<String> getValue(String key) {
    var result = redisTemplate.opsForValue().get(key);
    return Optional.ofNullable(result);
  }

  /**
   * Increments a counter, starting its expiry window on the first increment. INCR and EXPIRE are
   * separate commands, so a counter left without expiry gets one on the next call instead of
   * blocking forever.
   */
  public long increment(String key, Duration window) {
    var count = redisTemplate.opsForValue().increment(key);
    if (count != null && (count == 1 || redisTemplate.getExpire(key) == -1)) {
      redisTemplate.expire(key, window);
    }
    return count == null ? 0 : count;
  }
}
