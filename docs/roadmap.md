# Roadmap

[← Architecture](architecture.md)

The architecture pages describe what is built. This page lists what isn't yet, and the limits we
accept for now.

## Open points

- **Relay hosting**: Cloud Run is set up; an EU VPS remains the alternative if we'd rather Google
  didn't see which servers push ([Push relay](architecture/push-relay.md)).
- **Binding a token to its backends** (Nextcloud-style): each backend has an Ed25519 key pair, the
  app tells the relay which keys may push to its token, backends sign requests. A stolen token alone
  would be useless, at the cost of state in the relay, the app talking to the relay (which then sees
  the phone's IP) and a verification push. Can be added later without changing the payload.
- **Persisting the tracker's confirmed place state** in Room, so a transition pending when the
  process dies is still notified ([Places](architecture/places.md)).
- **UnifiedPush** for phones without Google Play services, with the same encrypted payload.
- **Slower posts while nobody watches**: a car posts every few seconds even when nobody has the group
  on screen. The server now knows when somebody does, so a moving phone could post every 30 s
  otherwise, and hide its pace from the server.

- **Dropping `member_live.online_since`**: nothing uses it since presence was removed, but the release
  before still writes it, and a deploy runs both on the same database. Drop it in a later release,
  with `IF EXISTS`, since staging has already lost it.

## Accepted trade-offs

- No notifications without Google Play services, and no F-Droid build.
- No notifications from a server without a push relay: notifications come only by push
  (`PUSH_RELAY_URL` empty sends none).
- A phone that is off, one without network and a member who stopped sharing look the same: an old
  position. The history shows whoever was still when it happened as still there for
  12 hours.
- A still phone learns of a changed place at its next post, when it moves or somebody looks at the map.
- A movement Activity Recognition misses is reported only when it sees it or somebody looks at the
  map, and a wrong "still" stops the positions of who is moving.
- Whoever opens the map waits some seconds for the silent members, and a phone that Android doesn't
  wake for the push keeps an old position.
- Requests for a position are high-priority pushes that show no notification, and FCM may lower the
  priority of all the pushes to a phone that keeps getting those (it looks at 7 days of them): in
  Doze they then arrive late, place notifications too. At most one push every 4 minutes goes to a
  member, and only while somebody looks. To be measured on real phones.
- The server can tell roughly how fast a moving member goes, from the time between its posts.
- A place crossed without stopping can be missed: moving fixes are 2 to 10 s apart, and a
  crossing is announced only after a fix 20 s later on the new side: about 20 to 25 s late by car, 20 to
  40 s on foot.
- A car that takes over 20 s to pass through a place is announced as arriving and leaving: below
  about 36 km/h for a radius of 100 m. A wait chosen for each place could fix it.
- A GPS jump outside a place, followed by stopping within 20 s, is announced as a crossing. So is one
  followed by stopping within 5 minutes, if only poor fixes came meanwhile.
- A place created around somebody who has had only poor fixes since arriving may be announced as an
  arrival at their next accurate ones.
- Where no fix within 30 m comes for a minute, the map takes the poor ones, however poor: a phone
  moved around a basement may be shown far off. Places ignore them, so a crossing there is announced
  late, or never.
