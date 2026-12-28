package com.peppeosmio.lockate.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.peppeosmio.lockate.anonymous_group.dto.AGMemberDto;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JacksonConfigTest {

  private final tools.jackson.databind.ObjectMapper objectMapper =
      new JacksonConfig().objectMapper();

  @Test
  void serialize_localDateTime_usesMicrosecondUtcPattern() throws Exception {
    var dateTime = LocalDateTime.of(2026, 7, 12, 10, 30, 45, 123456000);

    var json = objectMapper.writeValueAsString(dateTime);

    assertThat(json).isEqualTo("\"2026-07-12T10:30:45.123456\"");
  }

  @Test
  void serialize_aMemberWithoutAPosition_writesItAsNull() throws Exception {
    var member = new AGMemberDto(UUID.randomUUID(), null, null, false, Optional.empty(), null);

    var json = objectMapper.readTree(objectMapper.writeValueAsString(member));

    assertThat(json.get("encryptedLastLocationRecord").isNull()).isTrue();
  }
}
