package com.peppeosmio.lockate.anonymous_group.live;

import com.peppeosmio.lockate.anonymous_group.dto.LocationRecordDto;
import com.peppeosmio.lockate.common.classes.EncryptedString;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The member_live table: each member's last position, when it was last saved to the history and
 * since when the member is announced online. Every change is one statement on the member's row, so
 * concurrent posts of the same member wait for each other.
 */
@Repository
public class MemberLiveRepository {

  /** A member who stopped sending, and when it last did */
  public record WentOffline(UUID anonymousGroupId, UUID memberId, LocalDateTime lastSeen) {}

  private final NamedParameterJdbcTemplate jdbc;

  public MemberLiveRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Keeps the record as the member's last position.
   *
   * @return whether it is due for the history: the member's first, or the last one saved is at or
   *     before {@code saveDueBefore}
   */
  public boolean put(
      UUID anonymousGroupId, UUID memberId, LocationRecordDto record, LocalDateTime saveDueBefore) {
    var coordinates = record.encryptedCoordinates().toEncryptedString();
    var activity = record.encryptedActivity().toEncryptedString();
    var battery = record.encryptedBattery().toEncryptedString();
    var params =
        new MapSqlParameterSource()
            .addValue("memberId", memberId)
            .addValue("groupId", anonymousGroupId)
            .addValue("coordinatesCipher", coordinates.cipherText())
            .addValue("coordinatesIv", coordinates.iv())
            .addValue("activityCipher", activity.cipherText())
            .addValue("activityIv", activity.iv())
            .addValue("batteryCipher", battery.cipherText())
            .addValue("batteryIv", battery.iv())
            .addValue("recordedAt", record.timestamp())
            .addValue("saveDueBefore", saveDueBefore);
    var due =
        jdbc.queryForObject(
            """
            INSERT INTO member_live (member_id, anonymous_group_id, coordinates_cipher,
                coordinates_iv, activity_cipher, activity_iv, battery_cipher, battery_iv,
                recorded_at, saved_at)
            VALUES (:memberId, :groupId, :coordinatesCipher, :coordinatesIv, :activityCipher,
                :activityIv, :batteryCipher, :batteryIv, :recordedAt, :recordedAt)
            ON CONFLICT (member_id) DO UPDATE SET
                coordinates_cipher = EXCLUDED.coordinates_cipher,
                coordinates_iv = EXCLUDED.coordinates_iv,
                activity_cipher = EXCLUDED.activity_cipher,
                activity_iv = EXCLUDED.activity_iv,
                battery_cipher = EXCLUDED.battery_cipher,
                battery_iv = EXCLUDED.battery_iv,
                recorded_at = EXCLUDED.recorded_at,
                saved_at = CASE
                    WHEN member_live.saved_at IS NULL OR member_live.saved_at <= :saveDueBefore
                    THEN EXCLUDED.recorded_at
                    ELSE member_live.saved_at END
            RETURNING saved_at = recorded_at
            """,
            params,
            Boolean.class);
    return Boolean.TRUE.equals(due);
  }

  /**
   * The member's last position, if it isn't in the history and was the last one until {@code
   * before} or later: a stop, whose position came too soon after a saved one to be saved then.
   */
  public Optional<LocationRecordDto> findUnsavedSentBefore(UUID memberId, LocalDateTime before) {
    return jdbc
        .query(
            """
            SELECT coordinates_cipher, coordinates_iv, activity_cipher, activity_iv,
                battery_cipher, battery_iv, recorded_at
            FROM member_live
            WHERE member_id = :memberId AND recorded_at <= :before
                AND (saved_at IS NULL OR saved_at < recorded_at)
            """,
            new MapSqlParameterSource().addValue("memberId", memberId).addValue("before", before),
            (rs, row) -> toRecord(rs))
        .stream()
        .findFirst();
  }

  /** The save to the history failed: the member's next position is due for it */
  public void clearSaved(UUID memberId) {
    jdbc.update(
        "UPDATE member_live SET saved_at = NULL WHERE member_id = :memberId",
        new MapSqlParameterSource("memberId", memberId));
  }

  /** The last position of each of the members of the group that has one */
  public Map<UUID, LocationRecordDto> find(UUID anonymousGroupId, List<UUID> memberIds) {
    var records = new HashMap<UUID, LocationRecordDto>();
    if (memberIds.isEmpty()) {
      return records;
    }
    jdbc.query(
        """
        SELECT member_id, coordinates_cipher, coordinates_iv, activity_cipher, activity_iv,
            battery_cipher, battery_iv, recorded_at
        FROM member_live WHERE anonymous_group_id = :groupId AND member_id IN (:memberIds)
        """,
        new MapSqlParameterSource()
            .addValue("groupId", anonymousGroupId)
            .addValue("memberIds", memberIds),
        rs -> {
          records.put(rs.getObject("member_id", UUID.class), toRecord(rs));
        });
    return records;
  }

  /** When each of the members that has a last position sent it */
  public Map<UUID, LocalDateTime> recordedAt(List<UUID> memberIds) {
    var times = new HashMap<UUID, LocalDateTime>();
    if (memberIds.isEmpty()) {
      return times;
    }
    jdbc.query(
        "SELECT member_id, recorded_at FROM member_live WHERE member_id IN (:memberIds)",
        new MapSqlParameterSource("memberIds", memberIds),
        rs -> {
          times.put(
              rs.getObject("member_id", UUID.class),
              rs.getObject("recorded_at", LocalDateTime.class));
        });
    return times;
  }

  /**
   * Writes only when the member was offline, so the posts of a member already online add no write.
   *
   * @return whether the member was offline until now, and so must be announced online
   */
  public boolean markOnline(UUID memberId, LocalDateTime now) {
    var becameOnline =
        jdbc.queryForList(
            """
            UPDATE member_live SET online_since = :now
            WHERE member_id = :memberId AND online_since IS NULL
            RETURNING true
            """,
            new MapSqlParameterSource().addValue("memberId", memberId).addValue("now", now),
            Boolean.class);
    return becameOnline.stream().anyMatch(Boolean.TRUE::equals);
  }

  /**
   * @return when the member last sent, if it was online until now
   */
  public Optional<LocalDateTime> markOffline(UUID memberId) {
    return jdbc
        .queryForList(
            """
            UPDATE member_live SET online_since = NULL
            WHERE member_id = :memberId AND online_since IS NOT NULL
            RETURNING recorded_at
            """,
            new MapSqlParameterSource("memberId", memberId),
            LocalDateTime.class)
        .stream()
        .findFirst();
  }

  /** Marks offline the online members whose last position is before the cutoff */
  public List<WentOffline> markOfflineSentBefore(LocalDateTime cutoff) {
    return jdbc.query(
        """
        UPDATE member_live SET online_since = NULL
        WHERE online_since IS NOT NULL AND recorded_at < :cutoff
        RETURNING anonymous_group_id, member_id, recorded_at
        """,
        new MapSqlParameterSource("cutoff", cutoff),
        (rs, row) ->
            new WentOffline(
                rs.getObject("anonymous_group_id", UUID.class),
                rs.getObject("member_id", UUID.class),
                rs.getObject("recorded_at", LocalDateTime.class)));
  }

  /** The members announced online */
  public Set<UUID> online(List<UUID> memberIds) {
    if (memberIds.isEmpty()) {
      return Set.of();
    }
    return new HashSet<>(
        jdbc.queryForList(
            "SELECT member_id FROM member_live"
                + " WHERE member_id IN (:memberIds) AND online_since IS NOT NULL",
            new MapSqlParameterSource("memberIds", memberIds),
            UUID.class));
  }

  /** How many members are online in every group */
  public long countOnline() {
    var count =
        jdbc.queryForObject(
            "SELECT count(*) FROM member_live WHERE online_since IS NOT NULL",
            new MapSqlParameterSource(),
            Long.class);
    return count == null ? 0 : count;
  }

  public void delete(UUID memberId) {
    jdbc.update(
        "DELETE FROM member_live WHERE member_id = :memberId",
        new MapSqlParameterSource("memberId", memberId));
  }

  /** Deletes the last positions sent before the cutoff, like the saved ones past the retention */
  public int deleteSentBefore(LocalDateTime cutoff) {
    return jdbc.update(
        "DELETE FROM member_live WHERE recorded_at < :cutoff",
        new MapSqlParameterSource("cutoff", cutoff));
  }

  private static LocationRecordDto toRecord(ResultSet rs) throws SQLException {
    return new LocationRecordDto(
        encrypted(rs.getBytes("coordinates_cipher"), rs.getBytes("coordinates_iv")),
        encrypted(rs.getBytes("activity_cipher"), rs.getBytes("activity_iv")),
        encrypted(rs.getBytes("battery_cipher"), rs.getBytes("battery_iv")),
        rs.getObject("recorded_at", LocalDateTime.class));
  }

  private static EncryptedDataDto encrypted(byte[] cipherText, byte[] iv) {
    return EncryptedDataDto.fromEncryptedString(new EncryptedString(cipherText, iv));
  }
}
