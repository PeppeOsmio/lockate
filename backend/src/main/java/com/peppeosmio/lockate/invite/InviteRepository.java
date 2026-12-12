package com.peppeosmio.lockate.invite;

import com.peppeosmio.lockate.common.classes.EncryptedString;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The link_invite table. Every read and delete takes the current time and leaves out the invites
 * expired by then, so an invite stops working on time even before the retention job deletes it.
 */
@Repository
public class InviteRepository {

  private static final String COLUMNS =
      "lookup_id, anonymous_group_id, inviter_member_id, join_token_hash, payload_cipher,"
          + " payload_iv, expires_at";

  private final NamedParameterJdbcTemplate jdbc;

  public InviteRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * @return false when the lookup id or the join token hash is already taken
   */
  public boolean insert(InviteRecord invite) {
    var payload = invite.encryptedPayload().toEncryptedString();
    var params =
        new MapSqlParameterSource()
            .addValue("lookupId", invite.lookupId())
            .addValue("groupId", invite.anonymousGroupId())
            .addValue("inviterId", invite.inviterMemberId())
            .addValue("tokenHash", invite.joinTokenHash())
            .addValue("cipher", payload.cipherText())
            .addValue("iv", payload.iv())
            .addValue("expiresAt", invite.expiresAt());
    return jdbc.update(
            "INSERT INTO link_invite ("
                + COLUMNS
                + ") VALUES (:lookupId, :groupId, :inviterId, :tokenHash, :cipher, :iv, :expiresAt)"
                + " ON CONFLICT DO NOTHING",
            params)
        == 1;
  }

  public Optional<InviteRecord> find(String lookupId, LocalDateTime now) {
    return jdbc
        .query(
            "SELECT "
                + COLUMNS
                + " FROM link_invite WHERE lookup_id = :lookupId AND expires_at > :now",
            new MapSqlParameterSource().addValue("lookupId", lookupId).addValue("now", now),
            InviteRepository::toRecord)
        .stream()
        .findFirst();
  }

  public List<InviteRecord> findByGroup(UUID anonymousGroupId, LocalDateTime now) {
    return jdbc.query(
        "SELECT "
            + COLUMNS
            + " FROM link_invite WHERE anonymous_group_id = :groupId AND expires_at > :now"
            + " ORDER BY expires_at",
        new MapSqlParameterSource().addValue("groupId", anonymousGroupId).addValue("now", now),
        InviteRepository::toRecord);
  }

  public int countOpenByInviter(UUID inviterMemberId, LocalDateTime now) {
    var count =
        jdbc.queryForObject(
            "SELECT count(*) FROM link_invite WHERE inviter_member_id = :inviterId"
                + " AND expires_at > :now",
            new MapSqlParameterSource().addValue("inviterId", inviterMemberId).addValue("now", now),
            Integer.class);
    return count == null ? 0 : count;
  }

  /**
   * @return false when the group has no such open invite
   */
  public boolean delete(UUID anonymousGroupId, String lookupId, LocalDateTime now) {
    return jdbc.update(
            "DELETE FROM link_invite WHERE lookup_id = :lookupId AND anonymous_group_id = :groupId"
                + " AND expires_at > :now",
            new MapSqlParameterSource()
                .addValue("lookupId", lookupId)
                .addValue("groupId", anonymousGroupId)
                .addValue("now", now))
        == 1;
  }

  public int deleteByInviter(UUID anonymousGroupId, UUID inviterMemberId) {
    return jdbc.update(
        "DELETE FROM link_invite WHERE anonymous_group_id = :groupId"
            + " AND inviter_member_id = :inviterId",
        new MapSqlParameterSource()
            .addValue("groupId", anonymousGroupId)
            .addValue("inviterId", inviterMemberId));
  }

  /**
   * Deletes the open invite of the group with that join token in one statement, so concurrent joins
   * with the same token can't both get it.
   *
   * @return the member who made the invite
   */
  public Optional<UUID> consume(UUID anonymousGroupId, String joinTokenHash, LocalDateTime now) {
    return jdbc
        .queryForList(
            "DELETE FROM link_invite WHERE anonymous_group_id = :groupId"
                + " AND join_token_hash = :tokenHash AND expires_at > :now"
                + " RETURNING inviter_member_id",
            new MapSqlParameterSource()
                .addValue("groupId", anonymousGroupId)
                .addValue("tokenHash", joinTokenHash)
                .addValue("now", now),
            UUID.class)
        .stream()
        .findFirst();
  }

  public int deleteExpired(LocalDateTime now) {
    return jdbc.update(
        "DELETE FROM link_invite WHERE expires_at <= :now",
        new MapSqlParameterSource().addValue("now", now));
  }

  private static InviteRecord toRecord(ResultSet rs, int row) throws SQLException {
    return new InviteRecord(
        rs.getString("lookup_id"),
        rs.getObject("anonymous_group_id", UUID.class),
        rs.getObject("inviter_member_id", UUID.class),
        rs.getString("join_token_hash"),
        EncryptedDataDto.fromEncryptedString(
            new EncryptedString(rs.getBytes("payload_cipher"), rs.getBytes("payload_iv"))),
        rs.getObject("expires_at", LocalDateTime.class));
  }
}
