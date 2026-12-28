# Sending positions

[← Architecture](../architecture.md)

While a member shares with a group, the foreground service follows its position and posts it. The
service runs only while some group is shared.

## Modes

Activity Recognition leads: it says when to look at the GPS and how often, and the distance says
which fixes are sent.

```mermaid
stateDiagram-v2
    Moving: Moving<br/>GPS every 2 to 10 s by activity, a post every 25 m
    Still: Still<br/>one accurate fix of where we stopped, then the GPS is off
    Moving --> Still: Activity Recognition says still
    Still --> Moving: activity changes (sent at once)
    Still --> Still: somebody looks at the map: one fix
```

**Moving.** All the groups' send loops share one high-accuracy Fused request and one Activity
Recognition request, each made when the first loop needs it and removed when the last one stops; the
count and the request change under one lock, since the loops start and switch mode at once on
different threads. The GPS runs at the pace of the activity (`fixIntervalMillis`):

| Activity | Interval |
|---|---|
| In a vehicle, by bike | 2 s |
| Unknown | 5 s, or 60 s after 5 minutes in one spot |
| On foot | 10 s |

**Accurate and poor fixes.** Android gives each fix an accuracy, the radius we are in about two
times out of three. Up to 30 m (`GOOD_ACCURACY_METERS`) a fix is accurate and always counts. A
poorer one counts only when we have been moving for a minute without an accurate one, since it is
then better than nothing. The rule is one for places and positions, in `PositionProvider`: a fix
goes both to the geofence tracker and to the posts, or is dropped. The tracker used to have a limit
of its own (50 m), and a fix good for one and not for the other made them disagree on where we
were. There is no upper limit: after a minute without anything better, in a basement for example, a
fix from the cell towers hundreds of metres off counts too, and can announce a false crossing.

Every fix that counts goes to the group's geofence tracker, but only some are posted (`SendFilter`): the ones at
least 25 m from the last one the server got, the ones that bring a place event or a new activity.
So a car in town posts every 2 s or so, a walk about every 20 s (every second fix), and a
red light nothing. Much less than 25 m would be within the error of the GPS, and post moves that
nobody made. After a failed post the next ones wait 10 s, so a server that is down isn't asked at
every fix.

**A failed post** is sent again until it gets through or a newer position replaces it (`postEach`),
since after a stop no other comes: the first time as soon as the network returns, if it was missing,
and otherwise (the server is restarting) after 10 s, 30 s, 1 minute, 5 minutes, then every 10. The
network returning, or Doze letting us use it again, ends a wait, but two tries are at least 10 s
apart. No wait keeps the CPU on: a server that is off for hours, or a phone without a network, must
not cost battery. The waits count the time the phone sleeps (`delayWhileAsleep`) but don't wake it:
the post goes the first time that something else does. Meanwhile the others see an older position,
and a place event comes late; whoever opens the map [asks for the position](#answering-a-request),
which reaches the phone as soon as it has a network.

Posts go one at a time, so they reach the server in order. OkHttp keeps the connection open between
posts (HTTP/2 over TLS when the server or its proxy offers it, HTTP/1.1 keep-alive otherwise; the
reverse proxy must allow it), so a post costs about as much as a socket frame. In a tunnel nothing
is posted, and there is no connection state to clean up.

**Still.** `PositionProvider` posts the last good fix at once, if it is accurate and less than a
minute old. In a garage reached from the street that is the street, until an accurate one comes. On foot
it may be 10 s old, so the GPS then takes one accurate fix of where we are, for at most 20 s, and
goes off. Nothing else is sent until we move or somebody asks. The fixes the map takes for our own
dot are remembered, without sending them, and a poor one never replaces an accurate one: we haven't
moved.

**Moving again.** The new activity is posted at once with the last good fix. The minute without
an accurate fix starts here, however old the last one is, so a poor first fix can't fake a
departure. It starts with the sharing too, so a poor first fix doesn't put us on the wrong side of a
place.

**Starting.** The activity starts unknown, which counts as moving, and the Activity Recognition
transitions only report changes: a phone already still when the request is made (sharing turned
on, the service restarted at night) got none until it moved, and kept the moving GPS request and
its posts meanwhile. So `ActivityService` also asks Activity Recognition for its current guess every
10 s (at the fastest rate Google warns of excessive wake locks), until a sure guess names an
activity, a transition comes, or 5 minutes pass, and then stops asking. A still guess counts from a
confidence of 75, since a wrong one turns the GPS off while moving (a car at a light); a moving one
from 51, since at 50 or less Google says another activity may be as likely, and a wrong one only
costs what the unknown activity costs. A guess never replaces the activity of a transition.
Google warns that on phones with a significant-motion sensor the guesses may stop while the phone
stays still for long. A still phone that gets no first guess stays moving until it moves, so the
GPS, every 5 s at first, slows to 60 s once we have been in one spot for 5 minutes, and is back to
5 s when we leave it (`UnknownActivityPace`).

## Answering a request

When somebody looks at the map the server asks the silent members for their position by push
([Sharing](sharing.md#asking-for-the-positions)). `PositionProvider.answer` gives, in any mode:

1. the last accurate fix, if it is less than a minute old;
2. or else a fix taken now, from a request of its own that lasts until an accurate one comes, at
   most 15 s. A fix Fused had from more than a minute before is ignored (ages are counted on the
   clock since boot, since the time of day may be set wrong);
3. without an accurate one (indoors), a still phone gives its last good fix again, since it hasn't
   moved, and a moving one the best it got. A poor fix further from the last good one than twice
   their accuracies together says that the phone did move, on a trip Activity Recognition missed,
   and is given instead.

Several groups asked together get one answer between them, so they wait those 15 s once.

A requested position is always posted, however near the last one. The geofence tracker doesn't take
it as the fix of a stop, which may cross a place: after hours of stillness a jump of the GPS would
be announced as leaving.

## Why we filter by distance

Fused can filter by itself (`setMinUpdateDistanceMeters`), but then it also hides the fixes in
between from the geofence tracker, which needs another one 20 s after a crossing: arriving
home and walking around the house was announced only at the next 25 m, or never. iOS would have the
same choice, and the same filter on the app's side works there too.

| Considered | Dropped because |
|---|---|
| The interval from the speed, and every fix posted | A state machine to keep the fixes about as far apart as the posts, and 60 posts an hour from somebody around the house. The distance gives the same spacing directly. |
| A still fix every 10 minutes | The main cost of a phone at home, day and night, for positions nobody looks at. |
| `setMinUpdateDistanceMeters` | See above. |
| Exact `AlarmManager` alarm, WorkManager | Nothing has to happen on time any more while still. |
| WebSocket while moving | Works, but needs its own liveness rules and a switch between socket and REST; REST on a reused connection costs about the same and leaves one way to send. |

What it costs: while the phone is still, only Activity Recognition can notice that we left. A
movement it misses (a train, a smooth car) sends nothing until it sees it or somebody looks at the
map, and a wrong "still" on the move turns the GPS off.

## Staying awake

The system keeps the CPU on only while `onReceive` runs, so when an Activity Recognition transition
or guess changes the activity, `ActivityService` takes a 30 s wake lock: enough for the fix of where
we stopped and for the send loops to reach their post. Without it the CPU could sleep first, and
nothing would wake it until we move. It isn't released by hand, since nothing knows when every
group's send loop has taken its own. A request that comes by push holds the CPU from when it
arrives until its answer is posted, also while an earlier post hangs, and at most 1 minute.

Each send then holds its own wake lock until it is done (`WakeLockService`, at most 1 minute), and
every post has a 15 s timeout, set per request with Ktor's `HttpTimeout` (OkHttp's `callTimeout`
would also cut the SSE streams). A post stuck on a connection that died silently (the NAT dropped
it) fails while the phone is awake and is sent once more at once on a new connection (only when the
network is there; the server may have got the first one, so a place event can reach the others
twice).

## The endpoint

`POST /api/v1/anonymous-groups/{id}/locations` (`AGMemberMessageService`):

```json
{ "encryptedCoordinates": {…}, "encryptedActivity": {…}, "encryptedBattery": {…},
  "placeEvents": [{ "cipherText": "…", "iv": "…" }], "placesVersion": 7 }
```

`encryptedBattery` is the phone's battery level and whether it is charging, read when the post is
built (`BatteryService`, from `BatteryManager`, no permission needed). It only rides on posts the
send loop makes anyway: a change of level never causes a post, so it costs no wake-up, and a
still member's level is as old as its position.

- Everything is checked before anything is published: at most 16 place events, every field at its
  exact size ([Encryption](encryption.md)). A bad request is a 400 and publishes nothing.
- Place events computed on places the server no longer has are refused: with events, a
  `placesVersion` other than the group's (or none) is a **409 `{placesVersion}`** that publishes
  nothing ([below](#keeping-the-places-current)).
- Then the position is published to the group's SSE streams, kept as the member's last position
  with its battery (saved at most every 30 s, [Retention](groups-and-auth.md#retention)),
  and each place event is published in order ([Places](places.md)).
- The answer is `{placesVersion}`, the version of the group's places.
- With `LOCATION_LOGGING_LEVEL=DEBUG` the server logs every post as `[Location] group=… member=…
  posted`, with its time: ids and times it stores anyway, never a cipher text. It is off (INFO) by
  default; turned on, keep the logs no longer than the positions
  ([Retention](groups-and-auth.md#retention)), or they keep when each member posted after the
  history is gone.
- At most 120 posts per member in any minute, 429 above. The app sends at most 30, so only a broken
  or malicious client hits it. Each instance counts in its own memory (a refused post isn't
  counted), so behind a load balancer that spreads one member's posts the limit is per instance,
  and a restart forgets it.
- A failed post is sent again unless a newer fix replaces it ([Modes](#modes)); its place events are
  recomputed each time.

## On the phone

`AnonymousGroupService` owns the networking. The foreground service (`AndroidSendLocationService`)
calls `holdAllSharing`, which runs `holdSharing` for each group we share with (member, group still
there, sharing on) and follows the groups that start or stop being shared. `holdSharing` follows our
location through `PositionProvider`, runs the group's `GeofenceTracker` and posts each position with
its place events, one post at a time. When sharing stops the others aren't told
([Sharing](sharing.md)). A post that
the server itself refuses, saying that we were removed or that the group is gone
([Real time](realtime.md)), marks the group so, which stops its sharing. Any other error, such as a
proxy's 404, is a failed post.

The service stops itself when no group is shared. It is started at app launch, when the app sees a
group start being shared (created, joined, sharing turned on), and on boot; with nothing to share it
stops at once. Nothing else needs it: notifications come by push
([Push notifications](push.md)), and the stream of the group on screen is held by the screen.

Its notification says only "Sharing your location", or "Location is off" while the location is
disabled or unavailable, since sharing can't work then and only the user can fix it. It doesn't
say whether the posts get through: one fails for a moment in a tunnel or on a network change, and the
map shows a banner for the server of the group on screen when it can't reach it.

## Keeping the places current

The tracker needs the group's places, and with no stream open the phone isn't told when someone
creates, moves or deletes one. The group has a version of its places, a counter
(`anonymous_group.places_version`) bumped in the same transaction as every place change, and
every location post is a conditional request on it, like an HTTP `If-Match`:

```mermaid
sequenceDiagram
    participant P as Phone (places of v7)
    participant S as Server (places of v8)

    P->>S: POST position + events, placesVersion 7
    S-->>P: 409 {placesVersion: 8}, nothing published
    P->>S: GET …/snapshot
    P->>P: replace the tracker's places, look at the same fix again
    P->>S: POST position + events, placesVersion 8
    S-->>P: 200 {placesVersion: 8}
```

- **Events on other places are refused.** The post says on which version its events were
  computed; with events, any other version (or none) is a 409 carrying the current one, and nothing
  is published. The phone fetches the snapshot, replaces the tracker's places and computes the events
  of the same fix again, then posts again. So no event goes out about a deleted place (which would
  make every receiver fetch the snapshot for nothing) or about a place that moved.
- **A post without events is accepted on any version**, and its answer carries the current one.
  When it differs, the phone fetches the snapshot, replaces the places and looks at the same fix
  again; if that gives events (a new place it just crossed), it posts again with them.
- **A changed place takes the state of the last position the server got from us.**
  `GeofenceTracker` seeds a new, moved or resized place from the position of the last post that
  went through (if under 5 minutes old, the same limit as pending events; else from where we are),
  and the same fix is looked at again: a crossing made since that post is announced, also one made
  while the posts were failing, while a place created around a still phone isn't. The places are
  replaced before the post that brought the new version is confirmed, so that post's position isn't
  taken as the base.
- `holdSharing` keeps the version in memory, starting from none, so the first post of a sharing
  session always fetches the places once. A failed fetch keeps the old version and the next post
  tries again; if the places keep changing it gives up until the next position (`MAX_PLACE_REFRESHES`).

Why a conditional post rather than posting the position first and the events after fetching the
places: it computes the same and in the usual case sends one request instead of two for each
crossing, and the position and its events stay one request, so they arrive together or not at all.

It costs one indexed read per post on the server, one fetch per change (or per sharing start) on the
phone, and rides on posts the phone sends anyway: a moving phone learns of a change within seconds, a
still one at its next post, when it moves or somebody looks at the map. Pushing place changes instead would add a push per change for every
member and still leave the tracker stale whenever one is lost.

The version is a monotonic `BIGINT` that never resets while the group exists; the phone only
compares it for equality, so its size doesn't matter (at 1000 changes a second it would take
hundreds of millions of years to overflow, and over 200,000 to leave a JavaScript number's exact
range).

What emulators can't show: Activity Recognition never reports there, and the emulator CPU doesn't
sleep, so the switch between the modes and the answer to a push in Doze need a real phone.
