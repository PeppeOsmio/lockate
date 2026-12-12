package com.peppeosmio.lockate.invite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;

import com.peppeosmio.lockate.anonymous_group.exceptions.Base64Exception;
import com.peppeosmio.lockate.anonymous_group.security.AGMemberAuthentication;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import com.peppeosmio.lockate.invite.dto.LinkInviteCreateReqDto;
import com.peppeosmio.lockate.invite.exceptions.InvalidInviteMessageException;
import com.peppeosmio.lockate.invite.exceptions.InvalidJoinTokenException;
import com.peppeosmio.lockate.invite.exceptions.InviteConflictException;
import com.peppeosmio.lockate.invite.exceptions.InviteNotFoundException;
import com.peppeosmio.lockate.invite.exceptions.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InviteServiceTest {

  @Mock private InviteRepository inviteRepository;

  /** The link_invite table, by lookup id */
  private final Map<String, InviteRecord> table = new LinkedHashMap<>();

  private final UUID groupId = UUID.randomUUID();
  private final AGMemberAuthentication member = new AGMemberAuthentication(UUID.randomUUID());

  private InviteService service;

  /** The real time, moved forward by what a test adds to {@code offset} */
  private final MovableClock clock = new MovableClock();

  private static final class MovableClock extends Clock {
    private Duration offset = Duration.ZERO;

    void advance(Duration duration) {
      offset = offset.plus(duration);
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
      return Instant.now().plus(offset);
    }
  }

  /** InviteRepository backed by a map, so tests check behaviour instead of individual calls */
  @BeforeEach
  void setUp() {
    lenient()
        .when(inviteRepository.insert(any()))
        .thenAnswer(
            inv -> {
              InviteRecord invite = inv.getArgument(0);
              var tokenTaken =
                  table.values().stream()
                      .anyMatch(other -> other.joinTokenHash().equals(invite.joinTokenHash()));
              if (tokenTaken || table.containsKey(invite.lookupId())) {
                return false;
              }
              table.put(invite.lookupId(), invite);
              return true;
            });
    lenient()
        .when(inviteRepository.find(anyString(), any()))
        .thenAnswer(
            inv ->
                Optional.ofNullable(table.get((String) inv.getArgument(0)))
                    .filter(invite -> open(invite, inv.getArgument(1))));
    lenient()
        .when(inviteRepository.findByGroup(any(), any()))
        .thenAnswer(
            inv ->
                table.values().stream()
                    .filter(invite -> invite.anonymousGroupId().equals(inv.getArgument(0)))
                    .filter(invite -> open(invite, inv.getArgument(1)))
                    .toList());
    lenient()
        .when(inviteRepository.countOpenByInviter(any(), any()))
        .thenAnswer(
            inv ->
                (int)
                    table.values().stream()
                        .filter(invite -> invite.inviterMemberId().equals(inv.getArgument(0)))
                        .filter(invite -> open(invite, inv.getArgument(1)))
                        .count());
    lenient()
        .when(inviteRepository.delete(any(), anyString(), any()))
        .thenAnswer(
            inv -> {
              var invite = table.get((String) inv.getArgument(1));
              if (invite == null
                  || !invite.anonymousGroupId().equals(inv.getArgument(0))
                  || !open(invite, inv.getArgument(2))) {
                return false;
              }
              table.remove(invite.lookupId());
              return true;
            });
    lenient()
        .when(inviteRepository.deleteByInviter(any(), any()))
        .thenAnswer(
            inv -> {
              var before = table.size();
              table
                  .values()
                  .removeIf(
                      invite ->
                          invite.anonymousGroupId().equals(inv.getArgument(0))
                              && invite.inviterMemberId().equals(inv.getArgument(1)));
              return before - table.size();
            });
    lenient()
        .when(inviteRepository.consume(any(), anyString(), any()))
        .thenAnswer(
            inv -> {
              var found =
                  table.values().stream()
                      .filter(invite -> invite.anonymousGroupId().equals(inv.getArgument(0)))
                      .filter(invite -> invite.joinTokenHash().equals(inv.getArgument(1)))
                      .filter(invite -> open(invite, inv.getArgument(2)))
                      .findFirst();
              found.ifPresent(invite -> table.remove(invite.lookupId()));
              return found.map(InviteRecord::inviterMemberId);
            });
    service = new InviteService(inviteRepository, clock);
  }

  private static boolean open(InviteRecord invite, LocalDateTime now) {
    return invite.expiresAt().isAfter(now);
  }

  private static String urlB64(byte seed, int length) {
    var bytes = new byte[length];
    for (int i = 0; i < length; i++) bytes[i] = (byte) (seed + i);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private static String b64(byte seed, int length) {
    var bytes = new byte[length];
    for (int i = 0; i < length; i++) bytes[i] = (byte) (seed + i);
    return Base64.getEncoder().encodeToString(bytes);
  }

  private LinkInviteCreateReqDto req(byte seed) {
    return new LinkInviteCreateReqDto(
        urlB64(seed, 32),
        b64((byte) (seed + 100), 32),
        new EncryptedDataDto(b64(seed, 352), b64(seed, 12)));
  }

  private LinkInviteCreateReqDto req(
      int lookupBytes, int tokenBytes, int cipherBytes, int ivBytes) {
    return new LinkInviteCreateReqDto(
        urlB64((byte) 1, lookupBytes),
        b64((byte) 101, tokenBytes),
        new EncryptedDataDto(b64((byte) 1, cipherBytes), b64((byte) 1, ivBytes)));
  }

  /** Makes the invite of {@code request} one that expired a minute ago */
  private void expire(LinkInviteCreateReqDto request) {
    var invite = table.get(request.lookupId());
    table.put(
        invite.lookupId(),
        new InviteRecord(
            invite.lookupId(),
            invite.anonymousGroupId(),
            invite.inviterMemberId(),
            invite.joinTokenHash(),
            invite.encryptedPayload(),
            LocalDateTime.now(clock).minusMinutes(1)));
  }

  // ---------- createInvite ----------

  @Test
  void createInvite_returnsTheLookupIdTheInviterAndAnExpiryOneHourAway() throws Exception {
    var request = req((byte) 1);

    var result = service.createInvite(groupId, member, request);

    assertThat(result.lookupId()).isEqualTo(request.lookupId());
    assertThat(result.inviterMemberId()).isEqualTo(member.getId());
    assertThat(result.expiresAt())
        .isBetween(
            LocalDateTime.now(ZoneOffset.UTC).plusMinutes(59),
            LocalDateTime.now(ZoneOffset.UTC).plusMinutes(61));
  }

  @Test
  void createInvite_storesTheGroupTheInviterThePayloadAndTheTokenHash() throws Exception {
    var request = req((byte) 1);

    service.createInvite(groupId, member, request);

    var stored = table.get(request.lookupId());
    assertThat(stored.anonymousGroupId()).isEqualTo(groupId);
    assertThat(stored.inviterMemberId()).isEqualTo(member.getId());
    assertThat(stored.encryptedPayload()).isEqualTo(request.encryptedPayload());
    assertThat(stored.joinTokenHash()).isEqualTo(tokenHashOf(request));
  }

  @Test
  void createInvite_neverStoresTheJoinTokenInClear() throws Exception {
    var request = req((byte) 1);

    service.createInvite(groupId, member, request);

    assertThat(table.toString()).doesNotContain(request.joinToken());
  }

  @Test
  void createInvite_rejectsWrongSizesAndStoresNothing() {
    for (var request :
        new LinkInviteCreateReqDto[] {
          req(31, 32, 352, 12), req(32, 31, 352, 12), req(32, 32, 351, 12), req(32, 32, 352, 11)
        }) {
      assertThatThrownBy(() -> service.createInvite(groupId, member, request))
          .isInstanceOf(InvalidInviteMessageException.class);
    }
    assertThat(table).isEmpty();
  }

  @Test
  void createInvite_rejectsInvalidBase64() {
    var request =
        new LinkInviteCreateReqDto(
            "!!", b64((byte) 1, 32), new EncryptedDataDto(b64((byte) 1, 352), b64((byte) 1, 12)));

    assertThatThrownBy(() -> service.createInvite(groupId, member, request))
        .isInstanceOf(Base64Exception.class);
  }

  @Test
  void createInvite_aLookupIdAlreadyInUseIsAConflictAndKeepsTheOriginal() throws Exception {
    var original = req((byte) 1);
    service.createInvite(groupId, member, original);
    var other = new AGMemberAuthentication(UUID.randomUUID());
    var clash =
        new LinkInviteCreateReqDto(
            original.lookupId(),
            b64((byte) 9, 32),
            new EncryptedDataDto(b64((byte) 9, 352), b64((byte) 9, 12)));

    assertThatThrownBy(() -> service.createInvite(groupId, other, clash))
        .isInstanceOf(InviteConflictException.class);

    assertThat(service.getInvite(original.lookupId()).encryptedPayload())
        .isEqualTo(original.encryptedPayload());
    assertThat(service.consumeJoinToken(groupId, original.joinToken())).isEqualTo(member.getId());
    assertThatThrownBy(() -> service.consumeJoinToken(groupId, clash.joinToken()))
        .isInstanceOf(InvalidJoinTokenException.class);
  }

  @Test
  void createInvite_isLimitedToTenPerMemberPerHourEvenIfRevoked() throws Exception {
    for (byte i = 0; i < 10; i++) {
      service.createInvite(groupId, member, req(i));
      service.revokeInvite(groupId, req(i).lookupId());
    }

    assertThatThrownBy(() -> service.createInvite(groupId, member, req((byte) 10)))
        .isInstanceOf(TooManyRequestsException.class);
    assertThat(table).isEmpty();
    service.createInvite(groupId, new AGMemberAuthentication(UUID.randomUUID()), req((byte) 11));
  }

  @Test
  void createInvite_anHourLaterTheMemberCanCreateAgain() throws Exception {
    for (byte i = 0; i < 10; i++) {
      service.createInvite(groupId, member, req(i));
    }

    clock.advance(Duration.ofMinutes(61));

    service.createInvite(groupId, member, req((byte) 10));
  }

  @Test
  void createInvite_rejectsAMemberWithTenOpenInvitesMadeThroughAnotherInstance() {
    for (byte i = 0; i < 10; i++) {
      var request = req(i);
      table.put(
          request.lookupId(),
          new InviteRecord(
              request.lookupId(),
              groupId,
              member.getId(),
              "hash" + i,
              request.encryptedPayload(),
              LocalDateTime.now(clock).plusMinutes(30)));
    }

    assertThatThrownBy(() -> service.createInvite(groupId, member, req((byte) 10)))
        .isInstanceOf(TooManyRequestsException.class);
  }

  // ---------- getInvite ----------

  @Test
  void getInvite_returnsTheGroupThePayloadAndTheExpiryWithoutConsumingIt() throws Exception {
    var request = req((byte) 1);
    var created = service.createInvite(groupId, member, request);

    var first = service.getInvite(request.lookupId());
    var second = service.getInvite(request.lookupId());

    assertThat(first.anonymousGroupId()).isEqualTo(groupId);
    assertThat(first.encryptedPayload()).isEqualTo(request.encryptedPayload());
    assertThat(first.expiresAt()).isEqualTo(created.expiresAt());
    assertThat(second).isEqualTo(first);
  }

  @Test
  void getInvite_unknownMalformedOrExpiredLookupIdIsNotFound() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);
    expire(request);

    assertThatThrownBy(() -> service.getInvite(urlB64((byte) 9, 32)))
        .isInstanceOf(InviteNotFoundException.class);
    assertThatThrownBy(() -> service.getInvite("!!")).isInstanceOf(InviteNotFoundException.class);
    assertThatThrownBy(() -> service.getInvite(request.lookupId()))
        .isInstanceOf(InviteNotFoundException.class);
  }

  // ---------- listInvites ----------

  @Test
  void listInvites_returnsTheOpenInvitesOfTheGroupOnly() throws Exception {
    var mine = req((byte) 1);
    var other = req((byte) 2);
    service.createInvite(groupId, member, mine);
    service.createInvite(UUID.randomUUID(), member, other);

    var invites = service.listInvites(groupId);

    assertThat(invites).hasSize(1);
    assertThat(invites.get(0).lookupId()).isEqualTo(mine.lookupId());
    assertThat(invites.get(0).inviterMemberId()).isEqualTo(member.getId());
  }

  @Test
  void listInvites_leavesOutInvitesThatExpired() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);
    expire(request);

    assertThat(service.listInvites(groupId)).isEmpty();
  }

  // ---------- revokeInvite ----------

  @Test
  void revokeInvite_deletesTheInviteAndInvalidatesTheToken() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);

    service.revokeInvite(groupId, request.lookupId());

    assertThat(table).isEmpty();
    assertThatThrownBy(() -> service.getInvite(request.lookupId()))
        .isInstanceOf(InviteNotFoundException.class);
    assertThatThrownBy(() -> service.consumeJoinToken(groupId, request.joinToken()))
        .isInstanceOf(InvalidJoinTokenException.class);
  }

  @Test
  void revokeInvite_ofAnotherGroupUnknownOrMalformedIsNotFoundAndKeepsTheInvite() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);

    assertThatThrownBy(() -> service.revokeInvite(UUID.randomUUID(), request.lookupId()))
        .isInstanceOf(InviteNotFoundException.class);
    assertThatThrownBy(() -> service.revokeInvite(groupId, urlB64((byte) 7, 32)))
        .isInstanceOf(InviteNotFoundException.class);
    assertThatThrownBy(() -> service.revokeInvite(groupId, "!!"))
        .isInstanceOf(InviteNotFoundException.class);

    assertThat(service.getInvite(request.lookupId()).anonymousGroupId()).isEqualTo(groupId);
  }

  // ---------- revokeInvitesMadeBy ----------

  @Test
  void revokeInvitesMadeBy_deletesThatMembersInvitesOnly() throws Exception {
    var other = new AGMemberAuthentication(UUID.randomUUID());
    var first = req((byte) 1);
    var second = req((byte) 2);
    var othersRequest = req((byte) 3);
    service.createInvite(groupId, member, first);
    service.createInvite(groupId, member, second);
    service.createInvite(groupId, other, othersRequest);

    service.revokeInvitesMadeBy(groupId, member.getId());

    assertThat(table).containsOnlyKeys(othersRequest.lookupId());
    assertThatThrownBy(() -> service.consumeJoinToken(groupId, first.joinToken()))
        .isInstanceOf(InvalidJoinTokenException.class);
    assertThat(service.consumeJoinToken(groupId, othersRequest.joinToken()))
        .isEqualTo(other.getId());
  }

  // ---------- consumeJoinToken ----------

  @Test
  void consumeJoinToken_returnsTheInviterAndDeletesTheInvite() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);

    var inviter = service.consumeJoinToken(groupId, request.joinToken());

    assertThat(inviter).isEqualTo(member.getId());
    assertThat(table).isEmpty();
  }

  @Test
  void consumeJoinToken_worksOnce() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);
    service.consumeJoinToken(groupId, request.joinToken());

    assertThatThrownBy(() -> service.consumeJoinToken(groupId, request.joinToken()))
        .isInstanceOf(InvalidJoinTokenException.class);
  }

  @Test
  void consumeJoinToken_isBoundToTheGroup() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);

    assertThatThrownBy(() -> service.consumeJoinToken(UUID.randomUUID(), request.joinToken()))
        .isInstanceOf(InvalidJoinTokenException.class);
    service.consumeJoinToken(groupId, request.joinToken());
  }

  @Test
  void consumeJoinToken_rejectsAnExpiredInvite() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);
    expire(request);

    assertThatThrownBy(() -> service.consumeJoinToken(groupId, request.joinToken()))
        .isInstanceOf(InvalidJoinTokenException.class);
  }

  @Test
  void consumeJoinToken_rejectsAnUnknownToken() {
    assertThatThrownBy(() -> service.consumeJoinToken(groupId, b64((byte) 1, 32)))
        .isInstanceOf(InvalidJoinTokenException.class);
  }

  @Test
  void consumeJoinToken_rejectsInvalidBase64() {
    assertThatThrownBy(() -> service.consumeJoinToken(groupId, "!!"))
        .isInstanceOf(InvalidJoinTokenException.class);
  }

  // ---------- deleteExpiredInvites ----------

  @Test
  void deleteExpiredInvites_passesTheCurrentTimeAndReturnsHowManyWent() {
    lenient().when(inviteRepository.deleteExpired(any())).thenReturn(3);
    var before = LocalDateTime.now(ZoneOffset.UTC);

    var deleted = service.deleteExpiredInvites();

    assertThat(deleted).isEqualTo(3);
    var captor = ArgumentCaptor.forClass(LocalDateTime.class);
    verify(inviteRepository).deleteExpired(captor.capture());
    assertThat(captor.getValue()).isBetween(before, LocalDateTime.now(ZoneOffset.UTC));
  }

  private static String tokenHashOf(LinkInviteCreateReqDto request) throws Exception {
    var digest =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(Base64.getDecoder().decode(request.joinToken()));
    return java.util.HexFormat.of().formatHex(digest);
  }
}
