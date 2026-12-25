# Push notifications

[← Architecture](../architecture.md)

Pushes reach a phone whose app isn't running: place events, being removed from a
group, a group being deleted, somebody asking for our position. They go backend → [push relay](push-relay.md) → FCM → phone, and only
the backend and the app can read them.

## Registration

The app has one FCM token per phone (one Firebase project), the same for every server and group,
so the token can't tell the app which group a push is for. A registration id does.

- Per member (one group on one server) the app generates a 16-byte registration id `r` and a
  32-byte AES key, kept in Room (`push_registration`, the key encrypted with the Keystore;
  `PushRegistrationService`).
- It registers `PUT /api/v1/anonymous-groups/{id}/members/push-registration`
  `{fcmToken, registrationId, key}` (Base64): at app start for every group, for each new group, on
  `onNewToken`, and by the hourly [health check](health-check.md), so a token change that
  `onNewToken` missed is fixed within the hour. A wrong size is 400 `invalid_push_registration`.
- The server stores it on `ag_member` (`push_token`, `push_registration_id`, `push_key`): one per
  member, keyed by the authenticated member, replaced by the next; deleted with the member.
- `r` only has to be unique on the phone, where it finds the Room row; two phones with the same `r`
  don't interfere.
- The answer `{pushes: true|false}` says whether the server has a relay. Pushes are the only way
  notifications arrive, so a server without a relay sends none; the app only logs it.

The push key is stored in clear on the server, since the server seals with it: a database leak
lets someone holding the FCM token forge notifications for that member, as a leak already exposes
every ciphertext and token hash.

## Payload

An FCM `data` message, high priority, which wakes a phone in Doze. Those that show nothing (the
requests for a position) may cost the phone that priority ([Roadmap](../roadmap.md)):

```
{ "r": registrationId, "iv": 12 bytes, "c": AES-GCM(pushKey, frame, aad = "lockate-push-v1|" + r) }
```

- `frame` is the same `AGFrameDto` JSON the SSE stream sends ([Real-time](realtime.md)), so the app
  parses it with code it already has; a place event inside is still encrypted with the group key.
  A few hundred bytes, under FCM's ~4 KB, so nothing is stored for later fetch.
- `r` in the AAD stops a payload from being replayed under another registration.
- AES-GCM authenticates too: neither the relay nor someone with a stolen token can make the app show
  anything.

## What is pushed

`AGPushService` / `AGPushSender`, after the transaction commits, on virtual threads, sealed per
member:

| Event | To |
|---|---|
| `place.event` | the group's other members |
| `location.request` | the silent members of a group somebody is looking at ([Sharing](sharing.md#asking-for-the-positions)) |
| `member.left` with the member's own id | a member removed by the server admin, read before the row goes |
| `group.deleted` | every member but the one who deleted it, read before the delete |

A 404 from the relay (FCM no longer knows the token) clears the registration, if it is still the
same one. The relay URL is `lockate.push.relay-url` (`PUSH_RELAY_URL`), by default our prod relay; empty
pushes nothing, and
without a relay, or with one unreachable, everything works except notifications.

### How long a push waits

FCM keeps a push for a phone it can't reach, 28 days by default and at most 100 of them: past that it
drops them **all**, place events included. A phone off for a day in a group somebody looks at would
get there with requests alone. So each kind says how long it is worth (`AGPushSender.ttlOf`), and
the relay passes it to FCM:

| Push | Kept for | Why |
|---|---|---|
| `location.request` | 1 minute | An open map asks again; an old request would only cost a fix |
| `place.event` | 1 hour | As long as the app keeps the notification |
| `member.left`, `group.deleted` | as long as FCM can | The phone must know whenever it comes back |

A relay before 0.2.0 ignores the limit and pushes as before.

## On the phone

`LockateMessagingService.onMessageReceived` → `AnonymousGroupService.openPush`: look up `r` in Room
(unknown: left group, old registration or forged → dropped), open it (fails → dropped), then show a
place event through `PlaceNotifier` ([Places](places.md#notifications)), send our position when it is
asked for ([Sending positions](sending.md#answering-a-request)), or
mark the group removed / deleted as the stream's last frame does.

### Members and places the phone doesn't know yet

A push names a member and, for a place event, a place; the notification needs their names, which
the phone has only once it has saved them. It saves them when it opens the group (the stream's
snapshot and frames) and when a location post says the places changed, so a member who joined or a
place created while the group wasn't on screen is usually unknown.

So when a place event names a member or a place missing from Room (`namesUnknown`),
`openPush` fetches the group's snapshot with `GET /api/v1/anonymous-groups/{id}/snapshot` (the same
snapshot the streams start with), saves it through the usual snapshot code under the group's lock,
and then describes the push. A member or place still unknown after that (removed meanwhile), or a
server that can't be reached, means the push is dropped. A high-priority push
gives the app a few seconds of work, and a miss costs one request. Only on a miss: pushing every
group change too would cost a push per change and still leave a gap whenever one is lost.

Groups need nothing of the kind: `r` names the group on the phone, and an unknown `r` is a group the
phone has left or never had. A group's name never changes.

Firebase is set up by hand (`FirebaseSetup`) from four public values per app flavor
([Environments](environments.md)), not from `google-services.json`; without them the app has no
token and registers nothing.

## Limits

- No notifications on phones without Google Play services, and no F-Droid build (it rejects
  Firebase). UnifiedPush could carry the same encrypted payload ([Roadmap](../roadmap.md)).
