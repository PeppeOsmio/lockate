# Sharing

[← Architecture](../architecture.md)

A member shares with a group by sending it positions ([Sending positions](sending.md)). Nobody is
told when somebody starts or stops: there is no "online", no "stopped sharing" and no notification
about it. A member who turned sharing off is a last position that gets older, exactly like a phone
that is off or has no network, and the others can't tell which it is.

## Asking for the positions

A still phone sends nothing, so the last position of somebody who has been at home for hours is
hours old. While the map or the places of a group are on screen, the phone asks the server for the
others' positions, when the screen opens and every 5 minutes (after 30 s if the request failed):

```mermaid
sequenceDiagram
    participant B as Bob's phone (map open)
    participant S as Server
    participant A as Alice's phone (still)

    B->>S: POST …/location-requests
    S->>S: who was silent and not asked for 4 minutes?
    S-->>A: push location.request, sealed
    A->>A: take one fix
    A->>S: POST position
    S-->>B: location, on the stream
```

`🔒 POST /api/v1/anonymous-groups/{id}/location-requests` (`AGLocationRequestService`) has no body
and answers 200 whoever is asked.

- **The limit is on the member asked, not on who asks.** A member who sent a position in the last 4
  minutes, or was asked in the last 4, is left alone: their last position is the answer for
  everybody who looks meanwhile. Opening and closing the map, or ten people opening it at once,
  costs a phone one fix. A phone that doesn't answer isn't asked again before that either.
- 4 minutes and not 5, the pace of an open map: with the same number an answer a second late would
  make the next request skip a turn.
- One `UPDATE … RETURNING` picks and marks the members, so two requests at once, on any instance,
  ask a member once (`ag_member.location_requested_at`). It isn't on `member_live`, which is emptied
  by a crash of PostgreSQL and loses the rows past the retention: somebody still for longer than
  that must be asked too.
- Members without a push registration aren't asked, and a server without a relay asks nobody.

On the phone asked, `openPush` hands the request to the group's send loop. If we aren't sharing with
that group nobody is listening, and nothing happens: a request never turns the location on by
itself. Otherwise the answer is an ordinary position ([Answering a
request](sending.md#answering-a-request)).

## How old a position is

There is no live or stale state: no dot, no online or offline. A member keeps their colour, which
only says who they are, and the age of their position says how much to trust it.

| Where | What it says |
|---|---|
| Lists and the member's sheet | "Updated 3 h ago", "Updated just now" under a minute |
| The map's list, for a member in a place | the place and the age: "Home · 3 h ago" |
| On the map, up to 10 minutes | only the name |
| On the map, past 10 minutes | the age under the name (`markerAge`) |
| Everywhere, from 12 hours | the same, and the avatar is faded, without the badge of how they moved (`isPositionOld`) |

12 hours is the history's limit for a still member (`STILL_TIMEOUT`, [History](history.md)): past it
we no longer know where they are. The avatar keeps its colour, dimmed, so it still says who they
are. The battery isn't faded: a low one often explains the silence.

While the map waits for an answer nothing says so: the last position stays, with its age, and the
new one takes its place if it comes. In the history a member is faded when there is no data at the
selected time ([History](history.md)).
