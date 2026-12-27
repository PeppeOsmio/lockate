# Real-time

[← Architecture](../architecture.md)

How what happens in a group reaches the phones that are looking at it. Phones that aren't get
pushes instead ([Push notifications](push.md)); a phone that shares in the background learns of
changed places from its own posts ([Sending positions](sending.md#keeping-the-places-current)).

## Frames

The server speaks in JSON frames with a `type` (`AGFrameDto`), the same on the stream and in
pushes:

| Frame | |
|---|---|
| `snapshot` | Members with their last position, and places. First on every stream, in the join response, and from `GET …/snapshot`. |
| `member.joined` / `left` / `updated` | Membership changes. A `member.left` with our own id is our removal. |
| `place.upserted` / `deleted` | [Places](places.md). |
| `place.event` | Another member's place event, with the server's timestamp, never stored. |
| `location.request` | Only in pushes: somebody is looking at the group, send your position ([Sharing](sharing.md)). |
| `group.deleted` | The group is gone. |

## SSE stream: the group on screen

`GET /api/v1/anonymous-groups/{id}/locations` (`AGStreams`), opened only while a screen shows that
group (the map, the places):

1. a `snapshot` event;
2. then, as they happen, a `location` event per position (`MemberLocationDto`: its record has the
   encrypted coordinates, activity and battery) and a `frame` event per frame above, except our own
   place events;
3. a comment heartbeat when nothing else went out for 15 s, so the phone, which gives up after
   30 s of silence, knows the stream is alive.

What arrives while the snapshot is being built is held back and sent after it, in order.

**One writer per stream.** Each stream writes on a virtual thread of its own, from a queue of at
most 256 events. The thread that delivers to every stream (see below) only queues: a write waits
until the phone reads, and one phone on a bad network that stopped reading would otherwise hold up
every stream of the instance, until the write timed out. A stream that falls 256 events behind is
ended, and its phone reconnects with a snapshot instead of minutes of old positions. Only a
stream's own thread ends its response, since even that waits on the socket. The stream
ends right after the `member.left` of our removal or the `group.deleted` frame, which the phone
applies (the group is marked removed or deleted) before it sees the end, so it doesn't reconnect.
A 401 or 404 of the server when connecting marks the group the same way. Reconnects back off up to
60 s, or wait for the network.

A restart ends every stream. A phone that has gone away is no error on the backend: it writes no
body and logs no stack trace, since nobody is left to read them. On the phone, an error answer
that isn't `{"error":"<code>"}`, such as a proxy's page or a JSON of another shape while the
backend restarts, is a server error with the answer's text, never a failure to read it.

**Only the server's own codes say that a group is gone** (`ErrorHandler`): `ag_not_found` that it was
deleted, a 401 or 403 with a code that we were removed. A proxy in front of a server that is off may
answer 404 as well, and believing it stopped the sharing until the app was opened again.

On the phone, `holdGroupStream` applies every frame to Room under a per-group lock and emits it on
`groupFrames`; positions are saved to Room before the map gets them. Every snapshot (stream, join,
`GET …/snapshot`) is decrypted and saved by the same code.

Only the group on screen has a stream. Being removed from another group, or that group being
deleted, arrives by push; other changes (members, places) come with the snapshot when the group is
opened, or when a push or a location post needs them.

**Why no socket.** Until the switch-over each phone held one WebSocket per group, in the foreground
service, to receive the group's events in the background. In Doze its pings came late, so it kept
dropping and reconnecting; it kept a location foreground service running for groups we don't even
share with (a Play policy risk); and FCM pushes already wake the phone for what it was for. A server
without a push relay therefore sends no notifications at all.

## Across backend instances

State changes and place events are published on the channel `ag-{groupId}-events` (after the
transaction commits), positions on `ag-{groupId}-locations`. Every SSE stream subscribes to both,
so any instance can serve any member. Nothing is decrypted on the way.

The channels travel through PostgreSQL's `NOTIFY`, all on the one PostgreSQL channel
`lockate_pubsub`: a notification carries the group channel, a newline and the frame (`PubSub`).
Every instance keeps two connections of the pool for this, so the pool has two less for requests:
one in `LISTEN` (`PgListener`), which hands each notification to the streams it has on that group
channel, and one with auto-commit that sends them (`PgNotifier`). Sending on a connection already
held means a publish never waits for a free one while its caller holds another, which under load
could empty the pool.

Inside a transaction a publish waits for the commit and is dropped on a rollback, so nobody hears
of a change that didn't happen. A publish that fails is logged and lost, and never undoes the
change it announces: the change is already committed, and the app has it with its next snapshot.

- **Order**: one connection per instance sends the notifications, one at a time, and one thread
  per instance hands them on, so each stream gets an instance's frames in order. A `Stream` holds back what arrives
  while its snapshot is built.
- **Size**: PostgreSQL refuses a notification of 8000 bytes or more. Frames are a few hundred bytes
  (every encrypted field has a fixed size; the snapshot is never published), and a larger one is
  refused before it is sent.
- **A dropped connection**: the listener checks its connection every 10 seconds, notifications or
  not, and opens a new one
  when it is gone, waiting from 1 to 30 seconds between tries. What is published in between doesn't
  reach that instance's streams, so once it listens again it ends all of them: the apps reconnect
  and get a snapshot with what they missed. A broken sending connection is replaced on the next
  publish.
- **Behind a pooler** (Supabase's), the listening connection needs the session mode: in transaction
  mode a `LISTEN` doesn't outlive its statement. Supavisor also sends a client that wrote nothing
  for a minute a `ParameterStatus`, which pgjdbc can't read while it waits for notifications: the
  check every 10 seconds is what keeps it from coming.
