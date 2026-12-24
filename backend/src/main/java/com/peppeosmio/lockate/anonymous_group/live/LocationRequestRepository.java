package com.peppeosmio.lockate.anonymous_group.live;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** When each member was last asked for its position */
@Repository
public class LocationRequestRepository {
  private final NamedParameterJdbcTemplate jdbc;

  public LocationRequestRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Marks as asked now the members of the group, but {@code viewerId}, that can get a push and
   * neither sent a position nor were asked for one since {@code cutoff}. One UPDATE, so of two
   * people opening the map at once, on any instance, only one asks.
   *
   * @return the members to ask
   */
  public Set<UUID> claim(
      UUID anonymousGroupId, UUID viewerId, LocalDateTime now, LocalDateTime cutoff) {
    return new HashSet<>(
        jdbc.queryForList(
            """
            UPDATE ag_member m SET location_requested_at = :now
            WHERE m.anonymous_group_id = :groupId AND m.id <> :viewerId
                AND m.push_token IS NOT NULL
                AND (m.location_requested_at IS NULL OR m.location_requested_at <= :cutoff)
                AND NOT EXISTS (
                    SELECT 1 FROM member_live l
                    WHERE l.member_id = m.id AND l.recorded_at > :cutoff)
            RETURNING m.id
            """,
            new MapSqlParameterSource()
                .addValue("groupId", anonymousGroupId)
                .addValue("viewerId", viewerId)
                .addValue("now", now)
                .addValue("cutoff", cutoff),
            UUID.class));
  }
}
