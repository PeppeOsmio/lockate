# Sharing

[← Architecture](../architecture.md)

A member is sharing while it sends positions. The server decides it from when members send, which
it already knows; nothing extra is sent for it.

## Timings

| Last position | Map dot | Group is told |
|---|---|---|
| ≤ 15 min | green | — |
| 15–30 min | yellow | — |
| > 30 min | grey | "stopped sharing", within 5 more minutes |

With a still fix every 10 min ([Sending positions](sending.md)):

- a fix on time keeps the dot green (at most 10 min old), and one up to 5 min late (Fused in Doze)
  still does;
- one lost fix (indoors, no network) turns it yellow at 15 min, and the next, at 20, green again;
- grey and "stopped sharing" at 30 min take about two lost fixes in a row, rare enough not to raise
  false alarms;
- a dead phone is reported after 30 min. Stopping on purpose is reported at once (`members/pause`).

The colours are computed on the phone (`LastSeenText.kt`, `LIVE_WINDOW`, `RECENT_WINDOW`). The
member's marker on the map follows the same rule: the avatar in the balloon is in the member's
colour while the dot is green, grey once it isn't, and the name then says how old the position is
("Sara · 42 min ago").

## Who is announced sharing

`AGPresenceService` keeps it on the member's row of `member_live`, the table of last positions
([Retention](groups-and-auth.md#retention)): `online_since` is set while the member is announced as
sharing.

- Every position sets `online_since` if it was empty, in one `UPDATE … RETURNING`; the post that
  set it announces `online: true`. Two posts at once wait for each other on the row, so only one
  announces.
- The presence job, called every 5 minutes through `POST /api/v1/jobs/presence` ([Jobs](jobs.md)),
  clears `online_since` of the members whose last position is more than 30 minutes old and
  announces `online: false` for each, with the time of that position as `lastSeen`. One `UPDATE …
  RETURNING` does both, so a member is announced once even if two runs overlap.
- `members/pause` clears it at once and announces it the same way. Leaving or being removed deletes
  the row silently.
- "Stopped sharing" is told between 30 and 35 minutes after the last position, as the job comes.
  The map dot doesn't wait for it: the phone greys it at 30 minutes from the position's time. A job
  that doesn't run leaves members announced as sharing until it runs again. An announcement that
  fails (the database or the push relay down) is logged and lost, the others of the run still go.
- An empty `member_live` (the first deploy on it, or a PostgreSQL crash, which empties `UNLOGGED`
  tables) announces "started sharing" again for every member at its next position.

The announcement is a `member.presence` frame (`{memberId, online, lastSeen}`), published to the
group ([Real-time](realtime.md)) and pushed to the other members ([Push notifications](push.md)).
The app shows it in the member's notification like a place event and doesn't store it.
