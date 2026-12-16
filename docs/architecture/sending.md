# Sending positions

[← Architecture](../architecture.md)

While a member shares with a group, the foreground service follows its position and posts it. The
service runs only while some group is shared.

## Modes

```mermaid
stateDiagram-v2
    Moving: Moving<br/>GPS every 2 to 60 s by speed, each fix posted
    Still: Still<br/>last good fix at once, then Fused high accuracy every 10 min
    Moving --> Still: Activity Recognition says still
    Still --> Moving: activity changes (sent at once)
```

**Moving.** Each GPS fix is posted at once, at the pace of the GPS, with nothing dropped; the GPS
runs every 2 to 60 s, faster the faster we go ([Why the interval follows the
speed](#why-the-interval-follows-the-speed)): a change of activity or a place crossing goes out with the fix that brings it. Posts go
one at a time, so they reach the server in order. OkHttp keeps the
connection open between posts (HTTP/2 over TLS when the server or its proxy offers it, HTTP/1.1
keep-alive otherwise; the reverse proxy must allow it), so a post costs about as much as a socket
frame. In a tunnel nothing is
posted, and there is no connection state to clean up. All the groups' send loops share one
GPS request and one Activity Recognition request, each made when the first loop needs it and
removed when the last one stops; the count and the request change under one lock, since the loops
start and switch mode at once on different threads.

**Still.** `PositionProvider` releases the moving GPS request, posts the last good fix at once, then
one on every fix of a high-accuracy Fused request every 10 minutes (`STILL_FIX_INTERVAL_MILLIS`).
Every group's send loop collects the positions, and they share that one request, which runs only
while one of them is still, so the phone gets one callback and takes one wake lock for all the
groups. `pickGoodFix` keeps an inaccurate indoor fix from replacing the last good one.

**Moving again.** The GPS comes back and the last good fix is held until an accurate one arrives
(at most 20 s), so a poor first fix can't fake a departure.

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
stays still for long; a still phone that gets no first guess stays moving until it moves, as
before.

## Why the interval follows the speed

**In short:** the faster we go, the more often the GPS gives a fix, so that fixes come about 50 m
apart: every 2 to 3 s in a car, every 30 s on foot, every 60 s indoors. When we speed up the GPS
follows at once; when we slow down it relaxes a little at a time, so a stop at a light doesn't
leave it asleep when we set off.

Moving, the phone spends most on the radio, not on the GPS: after each post the modem stays on for
about 10 s, so a post every 2 s never lets it sleep. A fix every 2 s is right in a car and wasted
on foot, where the phone moves 3 m between fixes.

### How the interval is chosen

The interval is always one of these steps:

| 2 s | 3 s | 5 s | 10 s | 15 s | 20 s | 30 s | 45 s | 60 s |
|---|---|---|---|---|---|---|---|---|

On every fix `LocationService` does two things:

1. **The ideal interval**: 50 m over the speed of the fix, rounded down to a step
   (`fixIntervalMillis`). A fix without speed, or at 0 m/s, gives 60 s.
2. **The next interval** (`nextFixIntervalMillis`):
   - ideal **shorter** than now: go to it at once;
   - ideal **longer** than now: go up **one step** only.

| Speed | 50 m ÷ speed | Ideal |
|---|---|---|
| 15 m/s, car | 3.3 s | 3 s |
| 5 m/s, bike | 10 s | 10 s |
| 1.4 m/s, on foot | 36 s | 30 s |
| 0.5 m/s, around a room | 100 s | 60 s |
| 0 m/s or no speed | — | 60 s |

Each step lasts longer than the one before, so going up takes time but few fixes: the interval
stays shorter than the time we have been slow. A short stop lengthens it a little, a long one a
lot, and the first fast fix brings it straight back down.

**Example: a red light.** We drive with fixes every 3 s and stop:

| Stopped for | Ideal | Interval |
|---|---|---|
| 0 s | 60 s | 3 → 5 s |
| 5 s | 60 s | 5 → 10 s |
| 15 s | 60 s | 10 → 15 s |
| 30 s | 60 s | 15 → 20 s |
| 50 s | 60 s | 20 → 30 s, the most in a car |

If the light turns green after 20 s, the next fix comes at 30 s: at 15 m/s its ideal is 3 s, and
the interval goes back to 3 s at once. We were blind for 10 s, not for a minute.

**Example: we start walking.** A new request starts at 2 s, until its fixes say how fast we go;
at 1.4 m/s the ideal is 30 s:

| After | Interval |
|---|---|
| 2 s | 2 → 3 s |
| 5 s | 3 → 5 s |
| 10 s | 5 → 10 s |
| 20 s | 10 → 15 s |
| 35 s | 15 → 20 s |
| 55 s | 20 → 30 s |

About a minute and six fixes to settle, then a fix every 30 s.

### The limits

- **In a car or on a bike, at most 30 s** (`VEHICLE_MAX_FIX_INTERVAL_MILLIS` in
  `PositionProvider`). On foot the speed changes little; a car or a bike goes from 0 to 15 m/s in
  a few seconds. After a long stop, with Activity Recognition still saying in a car, we are blind
  for at most 30 s when we set off. Above 1.7 m/s the speed already asks for less, so it costs
  only while the car is almost still.
  Every collector of the shared request gives the longest interval it accepts, and the request
  takes the shortest of them.
- **The map doesn't change how often we send.** Our own dot on the map moves every 2 s, from a
  request of its own (`getMapLocationUpdates`). Fused runs the GPS as fast as the fastest request,
  ours or another app's, and hands each request the fixes as soon as its minimum interval has
  passed: by default half the interval, so with the map open, or a navigation app, we would post
  twice as often. The send requests set the minimum to 90% of their interval
  (`minFixIntervalMillis`), so looking at the map neither adds posts nor shortens the step the
  moving request is on. The still mode still keeps the map's fixes as its last good fix, without
  sending them.

### The details

- A fix without speed counts as indoors, 60 s: indoors Fused often has only Wi-Fi fixes, which
  carry no speed, and we can't be going far.
- A change between two moving activities (on foot, then in a car) asks Fused for a fresh fix at
  once (`requestFreshFix`), which sets the interval like any other fix; otherwise the next fix of a
  60 s request could come a kilometre later. Making the request again would replace it, but Fused
  doesn't say it then delivers a first fix at once; a one-shot request with no cached age does. A
  change from still needs none: the moving request starts at 2 s. Activity Recognition sends a
  change as the exit of one activity and then the enter of the next, which reach us as Unknown in
  between, so the change is judged against the last activity that wasn't Unknown.
- The send loop's location timeout, which restarts it when no fix comes while moving, is 90 s, past
  the longest interval. Like every coroutine timeout it counts only the time the CPU is awake, so a
  GPS that stops while the phone sleeps is noticed only when something wakes it; meanwhile nothing
  is posted, and the server marks us offline after 30 minutes ([Sharing](sharing.md)).
- Every fix is still posted as it comes, so the server can tell roughly how fast a moving member
  goes from the time between posts ([What the server learns](encryption.md#what-the-server-learns)).
- A place smaller than the distance between fixes can be crossed without a fix inside it, and a
  crossing is announced only once a fix a minute later confirms it
  ([Places](places.md#geofencing-on-the-senders-phone)): a quick pass by a place is missed, a stay
  in it is not.

| Considered | Dropped because |
|---|---|
| The shortest of the last three intervals | Three fixes at 2 s are 6 s: a red light lengthened the request to 60 s, and we were blind for a minute when it turned green. |
| The average of the last three intervals | It lengthens at the first slow fix and shortens only after three fast ones: the opposite of what we want. |
| Ignoring fixes under 0.5 m/s | A car crawling in a queue goes faster than that, and lengthened the request as before. |
| A lower maximum for everyone | Indoors and on foot, where we spend hours, a maximum of 20 s posts three times as often. |
| A minimum equal to the interval | A fix that comes a moment early might be dropped, and the next one come a whole interval later: 120 s on the 60 s step, past the send loop's 90 s timeout. Fused doesn't say whether it allows for that; 10% less costs at most a tenth more fixes while another request runs the GPS. |
| The map on the shared request, at 2 s | Opening the map made us post every 2 s, and when it closed the moving request climbed the steps again from 2 s. |
| Posts every 30 s, every 2 s while someone watches the group | Hides the pace from the server and stops the posts every 2 s on a train or in a car, but the server must tell the phone that someone watches; left for later ([Roadmap](../roadmap.md)). |
| `setMinUpdateDistanceMeters` | Filters what Fused delivers; the GPS still runs at the interval. |
| Speed from Activity Recognition | It names the activity, not the speed. |
| Up to 10 minutes between fixes | After a stop at a light the GPS would be blind for minutes. |

## Why the location request is the timer

A still phone must keep saying it is sharing. Timing that on the phone with a coroutine `delay`
failed: once the GPS is off nothing wakes the CPU, `delay` doesn't count the time the CPU sleeps,
and in Doze the post came minutes late, so the group saw "stopped sharing".

Fused delivers location updates in Doze to a location foreground service, so the 10-minute request
itself wakes the phone. Fused keeps the CPU on only while it calls us, so the callback takes a
10 s wake lock (`LocationService`) until the send loops pick the fix up. Each send then holds its
own wake lock until it is done (`WakeLockService`, at most 1 minute), and every post has a 15 s
timeout, set per request with Ktor's `HttpTimeout` (OkHttp's `callTimeout` would also cut the SSE
streams). The timeouts don't count the time the CPU sleeps: a post stuck on a connection that died
silently (the NAT dropped it) used to wait out OkHttp's 30 s over many 10-minute wakes, and the
group saw nothing from us for half an hour. Now it fails while the phone is awake and is sent once
more at once on a new connection (only when the network is there; the server may have got the
first one, so a place event can reach the others twice), instead of waiting for the next fix.

An Activity Recognition transition wakes the phone the same way, and the system keeps the CPU on
only while `onReceive` runs, so `ActivityService` takes the same 10 s wake lock there, when the
transition or the guess changes the activity (one that changes nothing wakes no send loop). Without it
the CPU could sleep before the send loops reached their post: the switch to still, which posts the
last good fix without waiting for a new one and turns the moving GPS off, then waited for the next
still fix, 10 minutes later, and the switch to moving waited for any wake-up if the CPU slept
before the moving request was made. Neither lock is released by hand: nothing knows when every
group's send loop has taken its own, so they time out.

| Considered | Dropped because |
|---|---|
| Exact `AlarmManager` alarm every minute | Needs "Alarms & reminders", denied by default on Android 14+; an inexact alarm is only guaranteed within an hour. |
| Server pings over a socket | Keeps a socket and a foreground service for groups we don't share with (that is what FCM is for), and a location service that uses no location is a Play policy risk. |
| WorkManager | Periodic work is at least 15 min and deferred by design. |
| WebSocket while moving | Works, but needs its own liveness rules and a switch between socket and REST; REST on a reused connection costs about the same and leaves one way to send. |

**Why 10 minutes.** It halves the GPS wake-ups and requests of a 5-minute interval, the main cost
while still. The price: a still position up to 10 min old, and when Activity Recognition misses a
movement (a train, a smooth car), positions and place events up to 10 min late; once it sees the
movement the moving request runs again. It is one constant. The map colours are built around it
([Sharing](sharing.md)).

## The endpoint

`POST /api/v1/anonymous-groups/{id}/locations` (`AGMemberMessageService`):

```json
{ "encryptedCoordinates": {…}, "encryptedActivity": {…}, "encryptedBattery": {…},
  "placeEvents": [{ "cipherText": "…", "iv": "…" }], "placesVersion": 7 }
```

`encryptedBattery` is the phone's battery level and whether it is charging, read when the post is
built (`BatteryService`, from `BatteryManager`, no permission needed). It only rides on posts the
send loop makes anyway: a change of level never causes a post, so it costs no wake-up, and a
still member's level is up to 10 minutes old, like its position.

- Everything is checked before anything is published: at most 16 place events, every field at its
  exact size ([Encryption](encryption.md)). A bad request is a 400 and publishes nothing.
- Place events computed on places the server no longer has are refused: with events, a
  `placesVersion` other than the group's (or none) is a **409 `{placesVersion}`** that publishes
  nothing ([below](#keeping-the-places-current)).
- Then the position is published to the group's SSE streams, kept as the member's last position
  with its battery (saved at most every 30 s, [Retention](groups-and-auth.md#retention)), refreshes the sharing timer ([Sharing](sharing.md)),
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
- A failed post is dropped; the next fix replaces it (its place events are recomputed). One that
  failed while offline is posted again as soon as the network returns (`postEach`), unless a newer
  fix comes first: while still the next fix is 10 minutes away. With the network there (the server
  is down) nothing is resent, so there is no burst, and the next fix retries.

`POST /api/v1/anonymous-groups/{id}/members/pause` is sent when sharing stops (best effort, 10 s
timeout): the others are told at once instead of after 30 minutes.

## On the phone

`AnonymousGroupService` owns the networking. The foreground service (`AndroidSendLocationService`)
calls `holdAllSharing`, which runs `holdSharing` for each group we share with (member, group still
there, sharing on) and follows the groups that start or stop being shared. `holdSharing` follows our
location through `PositionProvider`, runs the group's `GeofenceTracker` and posts each position with
its place events, one post at a time, then posts `members/pause` when it stops. A post answered 401
or 404 marks the group removed or deleted, which stops its sharing.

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
still one within 10 minutes. Pushing place changes instead would add a push per change for every
member and still leave the tracker stale whenever one is lost.

The version is a monotonic `BIGINT` that never resets while the group exists; the phone only
compares it for equality, so its size doesn't matter (at 1000 changes a second it would take
hundreds of millions of years to overflow, and over 200,000 to leave a JavaScript number's exact
range).

What emulators can't show: Activity Recognition never reports there, and the emulator CPU doesn't
sleep, so still mode and the original Doze bug need a real phone.
