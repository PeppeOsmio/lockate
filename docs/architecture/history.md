# History

[← Architecture](../architecture.md)

A member's day on the map and as a list: where they stayed, how they moved between places, how
far and for how long; and the whole group's day played back together. It covers the last 7 days, the time positions are kept for
([Retention](groups-and-auth.md#retention)).

## What the server gives

`🔒 GET /api/v1/anonymous-groups/{id}/members/{memberId}/locations?from=&to=` answers the
member's saved positions with `from <= timestamp < to`, oldest first, after the last one before
`from` if there is one, as the same encrypted
records the snapshot has (`LocationRecordDto`). `from` and `to` are ISO-8601 instants, `to`
after `from` and at most 2 days later (else 400 `invalid_location_range`), which leaves room for
a day that a daylight saving change makes 25 hours long; a value that doesn't parse is 400
`invalid_request`, like any malformed query or path value. Any member of the group may read any
other member's history, since they all see its live positions anyway; a member id that isn't in
the group is 404 `ag_member_not_found`, so a member of one group can't read another group's
members by guessing their ids. The index on `(ag_member_id, timestamp)` serves the query.

The server learns nothing new: it already stores the positions and their times. It learns that
somebody looked at a member's history, and which day.

## What the phone makes of it

Nothing about a day is computed on the server, which can't read the positions. The app asks for
the selected day in the phone's time zone, decrypts the records with the group key (a record that
doesn't decrypt is skipped), and keeps them in memory only: history is never written to Room. The
member's last position is added when it is newer than every saved one, since the server saves at
most one position every 30 seconds, and one that lasted longer only with the next post.

`buildTimeline` (`domain/history/DayTimeline.kt`) turns the positions into stays and moves:

- A position inside a place belongs to that place, whatever the activity.
- Outside the places, a still position belongs to a **stop**, as long as it is within 150 m of
  where the stop began. The 150 m leave room for the GPS, which wanders by tens of metres while
  the phone lies still. Without Activity Recognition the activity is unknown, and the speed
  decides: under 0.5 m/s (walking is about 1.4) the member is stopped. It is measured to the first
  position at least a minute later, so a position sent twice in a few seconds doesn't read as
  standing still, and a stop starts where it was reached.
- On the map a stop is drawn as a ring, and in the list it offers "Add place here" ([The
  screens](#the-screens)). Both use the stop's centre: the stop's saved position nearest the
  average of all its positions. The average alone can fall where the member never was, between
  positions on both sides of a street or inside the building a stop around a car park goes
  around; taking the saved position nearest to it puts the ring, and the place editor, where the
  member actually was.
- Any other position belongs to a **move**, by activity.
- A stay shorter than 5 minutes between moves becomes part of the move, with that move's
  activity: a traffic light, a place driven through without counting as visited. A stay that
  opens or closes the day, with no move before or after it, is kept however short, so a stop
  that began 2 minutes ago and is still going on shows.
- A move runs from the last position of the stay before to the first of the stay after, so its
  time and distance cover the whole trip. Next to another move it doesn't reach into it: each ends
  at its own last position or the next one's first, so two moves in a row share no time. Two
  stays with no move between them (positions were missing on the way) get a move of unknown
  activity, a straight line, unless more than 30 minutes passed between them.
- A move doesn't cross a gap longer than `NO_DATA_TIMEOUT` (30 minutes) without positions: it
  ends before it, a new one starts after it, and the gap counts as neither time nor distance
  travelled. This keeps the day's moving time under 24 hours.
- The moment in which Activity Recognition knows that the member moves but not how is part of the
  move that follows.

**A stay lasts until the next position, for 12 hours at most.** A still phone sends nothing, so silence after a still
position means that the member is still there: the stay goes on until the next position, or until
the end of the day (now, for today). After 12 hours (`STILL_TIMEOUT`), counted also from the day
before, there is no data until the next position: a phone that is off, without network or no longer
sharing is as silent as a still one, and it would be shown there for ever. The 12 hours are longer
than a night, and start again whenever somebody looks at the map, since a still phone answers then.
Back in the same place after such a silence there are two stays; a hole of less than 30 minutes
isn't shown. A day spent at home has no position at all, so the endpoint
also gives the last one before `from`, and the day starts with it. A member who turns up elsewhere
within 30 minutes travelled in between instead, and after a longer silence they leave when the new
position comes, since it isn't known when they did: the way there counts as neither time nor
distance, and isn't drawn. Who doesn't know the activity (no permission) and shows up in the same
spot after more than 30 minutes was still too. After a position on the move there is no data beyond
those 30 minutes, also when the next one is in the same place: the day then has two stays there.

The price: a phone that turned off, or a member who stopped sharing, while still is shown there for
12 hours, and a day spent at home while nobody looks at the map has a hole. A sign of life from a
still phone, sent about every hour with the [health check](health-check.md), would allow a shorter
time without such holes; it isn't there because it costs more posts and tells the server when a
phone is on and sharing. The history doesn't say that somebody wasn't sharing, because the server
doesn't know it ([Sharing](sharing.md)).

A move says when the member left the stay before it ("On foot · left School at 13:30") only when it
starts there: after a silence the stay ends when we stopped knowing, which is no departure. The last
stay of today reads "still there" as long as the bar has data for it.

The day's totals are the sum of the moves (distance, time moving) and the places stayed at.
In the list a stay or move lasts from its start to its end as they are shown, to the minute, so
"8:04 – 13:30" always says 5 h 26 min.

## The screens

The history is one screen, for one member or for [the whole group](#the-whole-group). The people
button in its top bar opens a menu that chooses whose: the whole group, then this phone's member,
then the others by name. The menu scrolls when the group is large. Everyone's day is loaded at once,
so choosing needs no new request, and it keeps the day and the selected time, to see what somebody
else was doing right then. The price: opening one member's history asks for everyone's, and a
failure on anyone's shows the error row.

From the member sheet, History opens that member's day on the map: the moves in their activity's colour
([App UI](app-ui.md)), the stops as rings, the places as pins and the member at the selected time,
between two saved positions on the straight line joining them. Before the day's first position
and after its last, the member is shown at that position. While there is no data (see the bar
below) they are shown faded, where they were last seen, or at the day's first position before it. In a gap
they don't move towards the next position, not even in its first 30 minutes: nobody knows the way.
When the history can't be loaded, the time sheet (or the list) holds only one error row. It
says "Can't reach the server" when the connection fails or the server's address doesn't resolve, and "Can't load the history" for any
other failure. Both come with Retry, which loads the same day again. When the phone's member was
removed or the group is gone, Retry can't help: the row says so, with no Retry. The row's icon
follows the cause: a crossed cloud for the connection, a person removed for a removed member,
an error mark for the rest. The day's
previous route is cleared before each load, so a failed day never shows another day's route.

A stop's ring is not drawn while the member's pin is in that stop: the pin already shows it, and
the two would sit apart, the pin on one of the stop's positions and the ring on its centre. The
pin is in a stop when the selected time, held between the day's first and last position, falls
between the stop's first and last position (`DayTimeline.stayAt`). So the ring of a stop still
going on is hidden at the end of the day, where the pin stays on its last position, and comes
back as soon as the selected time moves out of the stop, while playing too.

The bar under the map is the day coloured by activity, and hatched where there is no data, by the
same rule as [the whole group's](#the-whole-group): before the first known position, and until the
next one from 12 hours after a still position, or 30 minutes after one on the move. There the line under the time says "No data"
(`DayTimeline.knownEntryAt`). Tapping or dragging it picks a time, and
play runs from the member's first position to their last one, at the speed chosen as in the whole
group's. "See as list" shows the same day as stays and moves;
a stop outside every place offers "Add place here", which opens the place editor centred on the
stop; back on the history, the new place names the stay.

## The whole group

From the group's ⋮ menu, or from the menu of a member's history, History shows everyone's day at
once; tapping a member's pin shows only theirs. The
app asks for each member's day in parallel, with the same endpoint, so no new request reaches the
server. A member who left since the phone last heard of them has none (404
`ag_member_not_found`); any other failure, or the group itself gone, fails the whole day, with the
same error row as a member's day, rather than show members who couldn't
be asked about as without data. Each route is drawn in its
member's colour, with each member where they were at the selected time. The pins carry no name:
with several members the names covered each other and the places' names, and the avatars and
colours of the time sheet say who is who.

Every route, here and in a member's history, is drawn as unbroken lines (`routeRuns`), each on a
halo in the surface colour that keeps it readable on any map: one solid line up to the selected
time, one faded after it, a new one after a gap. All the halos go under all the lines. Drawn one
piece between two points at a time, each piece's halo cut into the end of the one before, and the
route looked dashed. In a member's history the stops away from a place are drawn over the routes,
so a route never hides one.

Under the map, a bar per member on one time line: their colour while moving, a faint one while
still, hatched where there is no data: before their first known position, and until the next one
from 12 hours after a still position (`STILL_TIMEOUT`), or 30 minutes after one on the move
(`NO_DATA_TIMEOUT`). A gap that long isn't drawn as a
route either, and meanwhile the member is shown faded where they were last seen.

Play runs everyone together, from the first position anyone has to the last one, at 60, 300 or 900
times real time (300 to start with), changed with the speed button. Choosing somebody else while it plays goes on
from the same time until their last position, or stops there when it has already passed.

## Limits

- A point every 30 to 60 seconds draws corners where the member turned between
  two points, and a drive is shorter than the road.
- A member who wasn't sharing isn't told apart from one who was still or without network.
- Members at the same spot overlap on the group's map: it doesn't group them in one balloon as the
  live map does.
