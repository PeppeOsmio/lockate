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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Keeps the link invites in the link_invite table for their hour. The payload is an opaque blob the
 * server can't read, and the join token is stored only as a hash: joining needs the one-time token,
 * which the inviter only ever sends inside the payload.
 */
@Service
public class InviteService {

  static final Duration INVITE_TTL = Duration.ofHours(1);
  private static final int LOOKUP_ID_BYTES = 32;
  private static final int JOIN_TOKEN_BYTES = 32;
  private static final int PAYLOAD_CIPHER_BYTES = 352;
  private static final int PAYLOAD_IV_BYTES = 12;
  private static final int MAX_INVITES_PER_MEMBER_PER_HOUR = 10;

  private final InviteRepository inviteRepository;
  private final Clock clock;

  /** When each member made their invites in the last hour, on this instance */
  private final Map<UUID, Deque<Instant>> recentCreations = new ConcurrentHashMap<>();

  @Autowired
  public InviteService(InviteRepository inviteRepository) {
    this(inviteRepository, Clock.systemUTC());
  }

  InviteService(InviteRepository inviteRepository, Clock clock) {
    this.inviteRepository = inviteRepository;
    this.clock = clock;
  }

  private LocalDateTime now() {
    return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
  }

  public LinkInviteDto createInvite(
      UUID anonymousGroupId, AGMemberAuthentication authentication, LinkInviteCreateReqDto dto)
      throws TooManyRequestsException,
          InvalidInviteMessageException,
          InviteConflictException,
          Base64Exception {
    var now = now();
    countCreation(authentication.getId());
    // The count above is per instance; the open invites in the table hold the limit across them
    if (inviteRepository.countOpenByInviter(authentication.getId(), now)
        >= MAX_INVITES_PER_MEMBER_PER_HOUR) {
      throw new TooManyRequestsException();
    }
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
            now.plus(INVITE_TTL));
    if (!inviteRepository.insert(invite)) {
      throw new InviteConflictException();
    }
    return toDto(invite);
  }

  public List<LinkInviteDto> listInvites(UUID anonymousGroupId) {
    return inviteRepository.findByGroup(anonymousGroupId, now()).stream()
        .map(InviteService::toDto)
        .toList();
  }

  public LinkInviteLookupDto getInvite(String lookupId) throws InviteNotFoundException {
    var invite =
        inviteRepository
            .find(requireKnownLookupId(lookupId), now())
            .orElseThrow(InviteNotFoundException::new);
    return new LinkInviteLookupDto(
        invite.anonymousGroupId(), invite.encryptedPayload(), invite.expiresAt());
  }

  public void revokeInvite(UUID anonymousGroupId, String lookupId) throws InviteNotFoundException {
    if (!inviteRepository.delete(anonymousGroupId, requireKnownLookupId(lookupId), now())) {
      throw new InviteNotFoundException();
    }
  }

  /** A link works only while the member who made it is in the group. */
  public void revokeInvitesMadeBy(UUID anonymousGroupId, UUID memberId) {
    inviteRepository.deleteByInviter(anonymousGroupId, memberId);
  }

  /**
   * Accepts a join token once, for the group it was created for, and deletes the invite in the same
   * statement, so concurrent joins with the same token can't both succeed.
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
    return inviteRepository
        .consume(anonymousGroupId, sha256Hex(token), now())
        .orElseThrow(InvalidJoinTokenException::new);
  }

  /**
   * @return how many expired invites were deleted
   */
  public int deleteExpiredInvites() {
    var hourAgo = clock.instant().minus(Duration.ofHours(1));
    recentCreations
        .values()
        .removeIf(
            creations -> {
              synchronized (creations) {
                return creations.isEmpty() || !creations.peekLast().isAfter(hourAgo);
              }
            });
    return inviteRepository.deleteExpired(now());
  }

  /**
   * Counts every attempt, valid or not, so revoking and creating again can't go past ten an hour.
   */
  private void countCreation(UUID memberId) throws TooManyRequestsException {
    var now = clock.instant();
    var hourAgo = now.minus(Duration.ofHours(1));
    var creations = recentCreations.computeIfAbsent(memberId, id -> new ArrayDeque<>());
    synchronized (creations) {
      while (!creations.isEmpty() && !creations.peekFirst().isAfter(hourAgo)) {
        creations.pollFirst();
      }
      if (creations.size() >= MAX_INVITES_PER_MEMBER_PER_HOUR) {
        throw new TooManyRequestsException();
      }
      creations.addLast(now);
    }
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
