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

## Colours

| Last position | Map |
|---|---|
| ≤ 10 min | the member's colour, green dot |
| > 10 min | grey, with its age |

With a request every 5 minutes, everybody who answers stays in colour while the map is open
(`LastSeenText.kt`, `LIVE_WINDOW`). For 30 s after the map opens, the time a phone may take to wake
up and find itself, an old position reads "updating…" in place of its age; then whoever didn't
answer goes back to the age ("Still · 3 h ago").
