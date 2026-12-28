# Places

[← Architecture](../architecture.md)

A place is an area of a group (home, school…), a centre and a radius. Members are told when
someone arrives or leaves.

Places used to be called circles. The name changed everywhere: the API (`/places`, the
`place.*` frames), the server's tables (`ag_place`, `places_version`, renamed by the `places`
changeset), the app's Room table (`ag_place`, renamed by the migration to version 9) and the
notification channel. Only the encryption AADs keep `circle`, so the places already stored stay
readable ([Encryption](encryption.md)).

## Storage

Any member creates, edits and deletes places with `PUT|DELETE
/api/v1/anonymous-groups/{id}/places/{placeId}`; the app generates the id. Centre, radius and
name are three encrypted fields of fixed size ([Encryption](encryption.md)), so every place looks
the same to the server. Changes reach the group as `place.upserted` / `place.deleted`
([Real-time](realtime.md)).

A radius goes from 30 m to 5 km, a limit of the app only: the server can't read it. The editor
takes it typed, or from a logarithmic slider, so the small radii of a house or a school are as
easy to pick as the large ones.

## Geofencing on the sender's phone

Crossings are computed by the member who crosses, never by the server (it can't read positions)
or by the receivers (they'd need our positions continuously). `GeofenceTracker`, one per group,
tracks only ourselves:

- it feeds on our own accurate fixes, up to 30 m, and never on the poorer ones the map takes when
  there is nothing better: an imprecise position would send the others annoying and false
  notifications, that we left home while we sit in it. The price is that a crossing where no
  accurate fix comes is announced late, or never. The moving fixes come 2 to
  10 s apart by activity, or 60 s when it is unknown and we have been in one spot for 5 minutes
  ([Sending positions](sending.md#modes)), whether they are posted or not, so a quick pass by a
  small place may get no fix inside it;
- one fix doesn't make a crossing: indoors even a fix that says it is accurate can be far outside,
  and everyone would be told we left. A crossing waits until a fix at least 20 s later
  (`SETTLE_MILLIS`) is still on the new side, so a jump out and back, or a pass through a place
  in under 20 s, is never announced. The wait starts at the first fix
  across, not at the edge. On foot the third fix in a row settles it, or the fourth if they come a
  little early, so the others know 20 to 40 s after the crossing. It was a minute, which made every
  arrival late. The price is a car driving past: with the margins it is inside a place of 100 m of
  radius for 200 m, so below about 36 km/h it is announced as arriving and leaving;
- while Activity Recognition says we are still, fixes cross nothing: we can't have left, and a
  still phone indoors is where most jumps happen. Turning still settles at once the crossings
  waiting for a later fix, since we stopped on their side: arriving home and sitting down
  within 20 s is announced with the post sent on stopping, since no other fix comes. The
  accurate fix taken as we stop can cross too, but not one taken because somebody asked. A jump outside followed by stopping
  within 20 s, or later if only poor fixes came meanwhile, is announced, but Activity Recognition takes a while to say still, and
  meanwhile the moving fixes usually bring the GPS back inside;
- it starts silently from the first fix; a place added, moved or resized takes the state of the
  last position the server got from us (if under 5 minutes old), so a crossing made since is
  announced but a place created around us isn't, and editing a place notifies nobody;
- its places come from Room, refreshed when a location post finds they changed, and events are
  only ever sent computed on the places the server has
  ([Sending positions](sending.md#keeping-the-places-current));
- each transition is a place event: place id + enter/exit, one AES-GCM field of 33 bytes, no
  timestamp (receivers use the server's);
- with "Tell others about my places" off in the group's settings (`sendPlaceEvents` in Room,
  read on every position) the tracker keeps running and its transitions are confirmed as usual,
  but the post carries no events. Turning it back on then doesn't announce the crossings made
  meanwhile. The server learns less, not more: positions go on as before.

## Delivery: confirmed by the server

A place event only ever comes from a position, so it travels in the same request as that position
([Sending positions](sending.md)). There is no queue: the tracker compares against the last state
**the server confirmed** (the places it knows we are in), not the last state seen.

```mermaid
stateDiagram-v2
    [*] --> Waiting: fix crosses a place
    Waiting --> Pending: a fix 20 s later on the same side, or turning still
    Waiting --> Dropped: a fix back on the old side
    Pending --> Confirmed: post succeeds
    Pending --> Pending: post fails → next fix resends it
    Pending --> Dropped: opposite crossing also pending (cancel out)
    Pending --> Dropped: pending for 5 min
```

- A failed post changes nothing, so the next position recomputes and resends the same transitions.
- An entry and an exit both unconfirmed cancel out and are never sent.
- The 5 minutes run from the crossing, also while it waits for a later fix: one with no
  accurate fix after it for 5 minutes is taken as true and never announced.
- One unconfirmed for 5 minutes is dropped: receivers use the server's time, and a late "arrived
  home" would be wrong.
- The confirmed state is only in memory: after the process restarts the tracker reseeds silently,
  and a transition pending at that moment, or made while the process was dead, isn't notified.
  Persisting it in Room is an open point ([Roadmap](../roadmap.md)).

The server checks at most 16 events per request, each at its exact size, before publishing anything,
then publishes them in order as `place.event` frames with its own timestamp. Place events are
never stored.

## Notifications

Notifications come only from live `place.event` frames, never from stored records:
by push ([Push notifications](push.md)); a server without a push relay notifies nothing.
`PlaceNotifier` shows them: one notification per member, replaced by each new event, under one
summary per group (`PlaceNotificationBook`); they expire after 1 hour. The time on a notification is when the event
reached the server, not when the push arrived, and a push that waited over 1 hour is dropped by FCM
([Push](push.md#how-long-a-push-waits)). Tapping a member's
notification opens the map on its group, switching server if needed, with the member selected;
the summary opens the group, closing the member open on it. Each carries its `NotificationTarget` to `NotificationTapActivity`,
which isn't exported: only the app's own notifications can move the map, and the exported
`MainActivity` reads no extras. The intent's identifier is the notification's tag, since a
PendingIntent tells intents apart by it and not by their extras. `NotificationTapActivity` runs in
a task of its own, kept out of Recents, and opens `MainActivity` in the app's task: there its
intent could become the task's first, which a later tap would only bring to the front and Recents
would replay. A group gone from the phone, left or deleted for everyone leaves the map as it was.
Muted places and members
are kept only in Room: a place is muted with its bell in the Places list or the switch on its
page (or all of them from the list's menu), a member from their settings on the map. The whole group is muted from its settings (`notificationsMuted`
on the group's row): then nothing about it is notified, whatever its places and members say.
