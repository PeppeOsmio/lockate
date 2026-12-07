package com.peppeosmio.lockate.invite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;

import com.peppeosmio.lockate.anonymous_group.exceptions.Base64Exception;
import com.peppeosmio.lockate.anonymous_group.security.AGMemberAuthentication;
import com.peppeosmio.lockate.common.dto.EncryptedDataDto;
import com.peppeosmio.lockate.invite.dto.LinkInviteCreateReqDto;
import com.peppeosmio.lockate.invite.exceptions.InvalidInviteMessageException;
import com.peppeosmio.lockate.invite.exceptions.InvalidJoinTokenException;
import com.peppeosmio.lockate.invite.exceptions.InviteConflictException;
import com.peppeosmio.lockate.invite.exceptions.InviteNotFoundException;
import com.peppeosmio.lockate.invite.exceptions.TooManyRequestsException;
import com.peppeosmio.lockate.redis.RedisService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class InviteServiceTest {

  @Mock private RedisService redisService;

  private final Map<String, String> store = new HashMap<>();
  private final Map<String, Set<String>> sets = new HashMap<>();
  private final Map<String, Duration> ttls = new HashMap<>();
  private final Map<String, Long> counters = new HashMap<>();
  private final UUID groupId = UUID.randomUUID();
  private final AGMemberAuthentication member = new AGMemberAuthentication(UUID.randomUUID());

  private InviteService service;

  /** RedisService backed by maps, so tests check behaviour instead of individual calls */
  @BeforeEach
  void setUp() {
    lenient()
        .doAnswer(
            inv -> {
              store.put(inv.getArgument(0), inv.getArgument(1));
              ttls.put(inv.getArgument(0), inv.getArgument(2));
              return null;
            })
        .when(redisService)
        .saveValue(anyString(), anyString(), any());
    lenient()
        .when(redisService.getValue(anyString()))
        .thenAnswer(inv -> Optional.ofNullable(store.get((String) inv.getArgument(0))));
    lenient()
        .doAnswer(inv -> store.remove((String) inv.getArgument(0)))
        .when(redisService)
        .deleteValue(anyString());
    lenient()
        .when(redisService.setIfAbsent(anyString(), anyString(), any()))
        .thenAnswer(
            inv -> {
              if (store.putIfAbsent(inv.getArgument(0), inv.getArgument(1)) != null) {
                return false;
              }
              ttls.put(inv.getArgument(0), inv.getArgument(2));
              return true;
            });
    lenient()
        .when(redisService.getAndDelete(anyString()))
        .thenAnswer(inv -> Optional.ofNullable(store.remove((String) inv.getArgument(0))));
    lenient()
        .when(redisService.increment(anyString(), any()))
        .thenAnswer(inv -> counters.merge(inv.getArgument(0), 1L, Long::sum));
    lenient()
        .doAnswer(
            inv -> {
              sets.computeIfAbsent(inv.getArgument(0), k -> new HashSet<>())
                  .add(inv.getArgument(1));
              ttls.put(inv.getArgument(0), inv.getArgument(2));
              return null;
            })
        .when(redisService)
        .addToSet(anyString(), anyString(), any());
    lenient()
        .doAnswer(
            inv -> {
              sets.getOrDefault(inv.getArgument(0), new HashSet<>()).remove(inv.getArgument(1));
              return null;
            })
        .when(redisService)
        .removeFromSet(anyString(), anyString());
    lenient()
        .when(redisService.getSet(anyString()))
        .thenAnswer(inv -> new HashSet<>(sets.getOrDefault((String) inv.getArgument(0), Set.of())));
    service = new InviteService(redisService, JsonMapper.builder().build());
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
  void createInvite_storesTheThreeKeysForExactlyOneHour() throws Exception {
    var request = req((byte) 1);
    var tokenHash = tokenHashOf(request);

    service.createInvite(groupId, member, request);

    var linkInviteKey = "link-invite:" + request.lookupId();
    var groupInvitesKey = "link-invites:" + groupId;
    var joinKey = "invite-join:" + groupId + ":" + tokenHash;
    assertThat(store).containsKeys(linkInviteKey, joinKey);
    assertThat(sets.get(groupInvitesKey)).containsExactly(request.lookupId());
    assertThat(ttls.get(linkInviteKey)).isEqualTo(Duration.ofHours(1));
    assertThat(ttls.get(joinKey)).isEqualTo(Duration.ofHours(1));
    assertThat(ttls.get(groupInvitesKey)).isEqualTo(Duration.ofHours(1));
  }

  @Test
  void createInvite_aFailedWriteLeavesNoHalfInvite() {
    var request = req((byte) 1);
    doThrow(new IllegalStateException("redis down"))
        .when(redisService)
        .addToSet(anyString(), anyString(), any());

    assertThatThrownBy(() -> service.createInvite(groupId, member, request))
        .isInstanceOf(IllegalStateException.class);

    assertThat(store).isEmpty();
  }

  @Test
  void createInvite_neverStoresTheJoinTokenInClear() throws Exception {
    var request = req((byte) 1);

    service.createInvite(groupId, member, request);

    assertThat(store.toString()).doesNotContain(request.joinToken());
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
    assertThat(store).isEmpty();
    assertThat(sets).isEmpty();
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
  void createInvite_isLimitedToTenPerMemberPerHour() throws Exception {
    for (byte i = 0; i < 10; i++) {
      service.createInvite(groupId, member, req(i));
    }

    assertThatThrownBy(() -> service.createInvite(groupId, member, req((byte) 10)))
        .isInstanceOf(TooManyRequestsException.class);
    service.createInvite(groupId, new AGMemberAuthentication(UUID.randomUUID()), req((byte) 11));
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
  void getInvite_unknownOrMalformedLookupIdIsNotFound() {
    assertThatThrownBy(() -> service.getInvite(urlB64((byte) 1, 32)))
        .isInstanceOf(InviteNotFoundException.class);
    assertThatThrownBy(() -> service.getInvite("!!")).isInstanceOf(InviteNotFoundException.class);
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
  void listInvites_leavesOutAndForgetsInvitesThatExpired() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);
    store.remove("link-invite:" + request.lookupId());

    assertThat(service.listInvites(groupId)).isEmpty();
    assertThat(sets.get("link-invites:" + groupId)).isEmpty();
  }

  // ---------- revokeInvite ----------

  @Test
  void revokeInvite_deletesTheThreeKeysAndInvalidatesTheToken() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);

    service.revokeInvite(groupId, request.lookupId());

    assertThat(store).isEmpty();
    assertThat(sets.get("link-invites:" + groupId)).isEmpty();
    assertThatThrownBy(() -> service.getInvite(request.lookupId()))
        .isInstanceOf(InviteNotFoundException.class);
    assertThatThrownBy(() -> service.consumeJoinToken(groupId, request.joinToken()))
        .isInstanceOf(InvalidJoinTokenException.class);
  }

  @Test
  void revokeInvite_ofAnotherGroupOrUnknownIsNotFoundAndKeepsTheInvite() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);

    assertThatThrownBy(() -> service.revokeInvite(UUID.randomUUID(), request.lookupId()))
        .isInstanceOf(InviteNotFoundException.class);
    assertThatThrownBy(() -> service.revokeInvite(groupId, urlB64((byte) 7, 32)))
        .isInstanceOf(InviteNotFoundException.class);

    assertThat(service.getInvite(request.lookupId()).anonymousGroupId()).isEqualTo(groupId);
  }

  // ---------- revokeInvitesMadeBy ----------

  @Test
  void revokeInvitesMadeBy_deletesTheThreeKeysOfThatMembersInvitesOnly() throws Exception {
    var other = new AGMemberAuthentication(UUID.randomUUID());
    var first = req((byte) 1);
    var second = req((byte) 2);
    var othersRequest = req((byte) 3);
    service.createInvite(groupId, member, first);
    service.createInvite(groupId, member, second);
    service.createInvite(groupId, other, othersRequest);

    service.revokeInvitesMadeBy(groupId, member.getId());

    assertThat(store)
        .containsOnlyKeys(
            "link-invite:" + othersRequest.lookupId(),
            "invite-join:" + groupId + ":" + tokenHashOf(othersRequest));
    assertThat(sets.get("link-invites:" + groupId)).containsExactly(othersRequest.lookupId());
    assertThatThrownBy(() -> service.consumeJoinToken(groupId, first.joinToken()))
        .isInstanceOf(InvalidJoinTokenException.class);
    assertThat(service.consumeJoinToken(groupId, othersRequest.joinToken()))
        .isEqualTo(other.getId());
  }

  // ---------- consumeJoinToken ----------

  @Test
  void consumeJoinToken_returnsTheInviterAndDeletesTheThreeKeys() throws Exception {
    var request = req((byte) 1);
    service.createInvite(groupId, member, request);

    var inviter = service.consumeJoinToken(groupId, request.joinToken());

    assertThat(inviter).isEqualTo(member.getId());
    assertThat(store).isEmpty();
    assertThat(sets.get("link-invites:" + groupId)).isEmpty();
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
  void consumeJoinToken_rejectsAnUnknownToken() {
    assertThatThrownBy(() -> service.consumeJoinToken(groupId, b64((byte) 1, 32)))
        .isInstanceOf(InvalidJoinTokenException.class);
  }

  @Test
  void consumeJoinToken_rejectsInvalidBase64() {
    assertThatThrownBy(() -> service.consumeJoinToken(groupId, "!!"))
        .isInstanceOf(InvalidJoinTokenException.class);
  }

  private static String tokenHashOf(LinkInviteCreateReqDto request) throws Exception {
    var digest =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(Base64.getDecoder().decode(request.joinToken()));
    return java.util.HexFormat.of().formatHex(digest);
  }
}
