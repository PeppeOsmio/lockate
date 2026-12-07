package com.peppeosmio.lockate.invite;

import com.peppeosmio.lockate.anonymous_group.exceptions.Base64Exception;
import com.peppeosmio.lockate.anonymous_group.security.AGMemberAuthentication;
import com.peppeosmio.lockate.invite.dto.LinkInviteCreateReqDto;
import com.peppeosmio.lockate.invite.dto.LinkInviteDto;
import com.peppeosmio.lockate.invite.dto.LinkInviteLookupDto;
import com.peppeosmio.lockate.invite.exceptions.InvalidInviteMessageException;
import com.peppeosmio.lockate.invite.exceptions.InvalidJoinTokenException;
import com.peppeosmio.lockate.invite.exceptions.InviteConflictException;
import com.peppeosmio.lockate.invite.exceptions.InviteNotFoundException;
import com.peppeosmio.lockate.invite.exceptions.TooManyRequestsException;
import com.peppeosmio.lockate.redis.RedisService;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * Keeps the link invites in Redis for their hour. The payload is an opaque blob the server can't
 * read, and the join token is stored only as a hash: joining needs the one-time token, which the
 * inviter only ever sends inside the payload.
 */
@Service
public class InviteService {

  static final Duration INVITE_TTL = Duration.ofHours(1);
  private static final int LOOKUP_ID_BYTES = 32;
  private static final int JOIN_TOKEN_BYTES = 32;
  private static final int PAYLOAD_CIPHER_BYTES = 352;
  private static final int PAYLOAD_IV_BYTES = 12;
  private static final int MAX_INVITES_PER_MEMBER_PER_HOUR = 10;

  private final RedisService redisService;
  private final ObjectMapper objectMapper;

  public InviteService(RedisService redisService, ObjectMapper objectMapper) {
    this.redisService = redisService;
    this.objectMapper = objectMapper;
  }

  private static String inviteKey(String lookupId) {
    return "link-invite:" + lookupId;
  }

  private static String groupInvitesKey(UUID anonymousGroupId) {
    return "link-invites:" + anonymousGroupId;
  }

  private static String joinKey(UUID anonymousGroupId, String joinTokenHash) {
    return "invite-join:" + anonymousGroupId + ":" + joinTokenHash;
  }

  private static LocalDateTime now() {
    return LocalDateTime.now(ZoneOffset.UTC);
  }

  public LinkInviteDto createInvite(
      UUID anonymousGroupId, AGMemberAuthentication authentication, LinkInviteCreateReqDto dto)
      throws TooManyRequestsException,
          InvalidInviteMessageException,
          InviteConflictException,
          Base64Exception {
    checkRateLimit(
        "rate:invite-create:" + authentication.getId(),
        MAX_INVITES_PER_MEMBER_PER_HOUR,
        Duration.ofHours(1));
    var lookupIdBytes = decodeUrl(dto.lookupId());
    requireSize(lookupIdBytes, LOOKUP_ID_BYTES);
    var lookupId = canonicalLookupId(lookupIdBytes);
    var joinToken = decode(dto.joinToken());
    requireSize(joinToken, JOIN_TOKEN_BYTES);
    var payload = dto.encryptedPayload();
    requireSize(decode(payload.cipherText()), PAYLOAD_CIPHER_BYTES);
    requireSize(decode(payload.iv()), PAYLOAD_IV_BYTES);

    var invite =
        new InviteRecord(
            lookupId,
            anonymousGroupId,
            authentication.getId(),
            sha256Hex(joinToken),
            payload,
            now().plus(INVITE_TTL));
    if (!redisService.setIfAbsent(
        inviteKey(lookupId), objectMapper.writeValueAsString(invite), INVITE_TTL)) {
      throw new InviteConflictException();
    }
    try {
      redisService.saveValue(
          joinKey(anonymousGroupId, invite.joinTokenHash()), lookupId, INVITE_TTL);
      redisService.addToSet(groupInvitesKey(anonymousGroupId), lookupId, INVITE_TTL);
    } catch (RuntimeException e) {
      // Without this an invite could be readable but never joinable, or joinable but unlisted
      delete(invite);
      throw e;
    }
    return toDto(invite);
  }

  public List<LinkInviteDto> listInvites(UUID anonymousGroupId) {
    var key = groupInvitesKey(anonymousGroupId);
    return redisService.getSet(key).stream()
        .map(
            lookupId -> {
              var invite = load(lookupId);
              if (invite.isEmpty()) {
                redisService.removeFromSet(key, lookupId);
              }
              return invite;
            })
        .flatMap(Optional::stream)
        .filter(invite -> invite.anonymousGroupId().equals(anonymousGroupId))
        .map(InviteService::toDto)
        .toList();
  }

  public LinkInviteLookupDto getInvite(String lookupId) throws InviteNotFoundException {
    var invite = load(requireKnownLookupId(lookupId)).orElseThrow(InviteNotFoundException::new);
    return new LinkInviteLookupDto(
        invite.anonymousGroupId(), invite.encryptedPayload(), invite.expiresAt());
  }

  public void revokeInvite(UUID anonymousGroupId, String lookupId) throws InviteNotFoundException {
    var invite =
        load(requireKnownLookupId(lookupId))
            .filter(found -> found.anonymousGroupId().equals(anonymousGroupId))
            .orElseThrow(InviteNotFoundException::new);
    delete(invite);
  }

  /** A link works only while the member who made it is in the group. */
  public void revokeInvitesMadeBy(UUID anonymousGroupId, UUID memberId) {
    var key = groupInvitesKey(anonymousGroupId);
    for (var lookupId : redisService.getSet(key)) {
      var invite = load(lookupId);
      if (invite.isEmpty()) {
        redisService.removeFromSet(key, lookupId);
      } else if (invite.get().inviterMemberId().equals(memberId)) {
        delete(invite.get());
      }
    }
  }

  /**
   * Accepts a join token once, for the group it was created for, and deletes the invite. GETDEL
   * makes the check atomic, so concurrent joins with the same token can't both succeed.
   *
   * @return the member who made the invite
   */
  public UUID consumeJoinToken(UUID anonymousGroupId, String joinToken)
      throws InvalidJoinTokenException {
    byte[] token;
    try {
      token = Base64.getDecoder().decode(joinToken);
    } catch (IllegalArgumentException | NullPointerException e) {
      throw new InvalidJoinTokenException();
    }
    var lookupId =
        redisService
            .getAndDelete(joinKey(anonymousGroupId, sha256Hex(token)))
            .orElseThrow(InvalidJoinTokenException::new);
    var invite = load(lookupId).orElseThrow(InvalidJoinTokenException::new);
    delete(invite);
    return invite.inviterMemberId();
  }

  private void checkRateLimit(String key, int max, Duration window)
      throws TooManyRequestsException {
    if (redisService.increment(key, window) > max) {
      throw new TooManyRequestsException();
    }
  }

  private Optional<InviteRecord> load(String lookupId) {
    return redisService
        .getValue(inviteKey(lookupId))
        .map(json -> objectMapper.readValue(json, InviteRecord.class))
        .filter(invite -> invite.expiresAt().isAfter(now()));
  }

  private void delete(InviteRecord invite) {
    redisService.deleteValue(inviteKey(invite.lookupId()));
    redisService.removeFromSet(groupInvitesKey(invite.anonymousGroupId()), invite.lookupId());
    redisService.deleteValue(joinKey(invite.anonymousGroupId(), invite.joinTokenHash()));
  }

  private static LinkInviteDto toDto(InviteRecord invite) {
    return new LinkInviteDto(invite.lookupId(), invite.inviterMemberId(), invite.expiresAt());
  }

  private static String requireKnownLookupId(String lookupId) throws InviteNotFoundException {
    try {
      return canonicalLookupId(Base64.getUrlDecoder().decode(lookupId));
    } catch (IllegalArgumentException e) {
      throw new InviteNotFoundException();
    }
  }

  private static String canonicalLookupId(byte[] lookupId) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(lookupId);
  }

  private static byte[] decode(String base64) throws Base64Exception {
    try {
      return Base64.getDecoder().decode(base64);
    } catch (IllegalArgumentException e) {
      throw new Base64Exception();
    }
  }

  private static byte[] decodeUrl(String base64) throws Base64Exception {
    try {
      return Base64.getUrlDecoder().decode(base64);
    } catch (IllegalArgumentException e) {
      throw new Base64Exception();
    }
  }

  private static void requireSize(byte[] bytes, int size) throws InvalidInviteMessageException {
    if (bytes.length != size) {
      throw new InvalidInviteMessageException();
    }
  }

  private static String sha256Hex(byte[] data) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is always available on the JVM", e);
    }
  }
}
