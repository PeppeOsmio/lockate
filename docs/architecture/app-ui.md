# App UI

[← Architecture](../architecture.md)

The Android app follows Material 3. This page records the theme, the app icon and the shared
building blocks the screens are made of.

## Theme

`ui/theme/`: by default one orange colour scheme, light and dark following the system, made from
the app icon's orange `#E07000`; the Appearance screen (below) can change both. The primary is `#964900` (container `#FFDCC7`), the dark primary
`#FFB787`.

- **The scheme comes from the icon.** The primary palette is the icon orange at its own chroma
  (Material's `TonalPalette.fromInt`); secondary and tertiary are Material's tonal-spot palettes
  from the same seed. Each role keeps the Material tone it has always had (primary 40, container
  90, dark primary 80 and so on), so changing the seed only shifts the hue. Neutrals and errors stay
  as they were: their hue moves by a few degrees with the seed, which no one can see, and keeping
  them keeps the designs and the app on the same greys.
- **Dynamic colour only when asked for.** Every phone from Android 12 has dynamic colour, so
  turning it on by default would mean almost nobody ever sees the orange scheme. Orange stays the
  default on every phone; the system's colours are one choice among the others.
- **Typography and shapes are Material's own.** The default `Typography()` and shapes already are
  the M3 scale (Roboto on Android; 28 dp corners for sheets and the floating bar, 16 dp for FABs
  and cards), so the app doesn't redeclare them.

### Appearance

Settings → Appearance (`ui/screens/appearance/`) sets the theme mode and the accent, kept in
`AppearanceService` (DataStore) and read by `MainActivity` before anything is drawn, so the
default never flashes.

- **Theme**: System, Light or Dark. The map styles and the status and navigation bar icons follow
  this choice (`LockateTheme.isDark`), not the system's. It is also handed to Android
  (`UiModeManager.setApplicationNightMode`) and the XML theme has a night variant, so the splash
  screen and the window drawn before the first frame are already light or dark. Android 10 and 11
  have no per-app night mode, so there only that first window follows the phone's theme.
- **Colour**: System (Android's dynamic colour, which comes from the wallpaper or from the colour
  picked in the phone's settings, so it isn't called Wallpaper; it is still saved under the key
  `Wallpaper`, its name until 0.11.4; Android 10 and 11 have no dynamic colour, so there it isn't
  offered and a saved System uses the Orange scheme), seven presets (Orange, Red, Pink, Purple,
  Blue, Teal, Green, `AccentPreset`) and Custom. Orange keeps the fixed schemes above. Every other
  seed goes through the same recipe as the orange (`seedColorScheme`): Material's tonal spot for
  everything, then the primary roles from the seed's own palette at their usual tones, because
  tonal spot alone mutes the seed, and its own primary choice shifts the dark container.
  Tertiary differs a little from the orange constants, which nobody compares.
- **Custom** opens a dialog with two M3 sliders, Hue and Vividness (HCT hue and chroma), and a
  hex field. There is no lightness slider: the scheme sets every role's tone itself, so the seed's
  tone wouldn't change anything. A typed code is saved as typed. The last custom colour is kept
  while another accent is in use, so the dialog opens on it.
- The swatches are one colour each, five to a row; the selected one has a ring 2 dp outside it,
  in a box the same size either way so nothing moves. Custom is a thin ring of every hue around a
  plain disc with a +, so it doesn't outshine the colours.
- No preview card: the screen itself takes the new colours the moment one is tapped, and a card
  imitating a member would drift from the real one.

### Colours with a meaning

Every colour with a meaning comes from the scheme, so it follows the accent:

- **Places** use the `tertiary` role: their pin on the map, and `tertiaryContainer` for a stay at
  a place in the history. In the Places list every row is a place, so the row has a plain pin in
  `onSurfaceVariant` and no tinted circle.
- **The accent marks state and the main action, not every row**: a place's bell is an
  `IconToggleButton`, which M3 draws in `primary` while it is on and `onSurfaceVariant` while it is
  off, and TalkBack reads it as a switch; under a member's name only Follow is tonal, Maps and
  History are outlined.
- **A component's states come from Material 3, not from colours we set**: a toggle is a toggle
  component, an error icon is `error`, chips over the map are the elevated kind. Labels are
  sentence case: M3 has no uppercase overline.
- **Members** get one of five colours made from the primary's hue turned by 60° steps, with the
  first three slots a third of the wheel apart (180°, 60°, 300°, then 120° and 240°,
  `MEMBER_HUE_TURNS`), so the two or three members of a small group never get two shades of one
  colour: in plain 60° order the first two were (two greens with the orange primary). Saturation and
  lightness are fixed per theme so a filled avatar always reads with a white (light) or dark (dark
  theme) initial. The colour comes from the member's position in the group, in the order they joined
  (`memberColorSlots`): every phone sees the same members, so every phone shows the same colours, up
  to five members get different ones, and a new member never changes the colour of the others (only
  someone leaving moves the ones who joined after them). It was the hash of the member id before,
  which gave two members the same colour one time in five. The screens of a group provide the slots
  (`LocalMemberColorSlots`); an id without one (a group's avatar) falls back to its hash. This
  phone's member is the primary itself on every screen, their pin, route and bar in the
  history included.
- **Activities** follow the accent too: still is the scheme's `outline`, the neutral case; on
  foot, by bike and in a vehicle are the primary's hue turned by 180°, 90° and 240°, more vivid
  than the members so a route stands out on the map. With the orange primary they are blue,
  green and violet. They paint the history routes and the activity badge on an avatar.

`LockateColors`, read with `LockateTheme.colors`, holds the activities and the member colours,
built from the scheme by `lockateColors`.

A member's colour never changes with the age of their position ([Sharing](sharing.md#how-old-a-position-is)).

## App icon

The mark is a map pin with a keyhole where its dot would be: the place is there, and only the key
opens it. The sides of the pin curve in to a needle point, so the outline is Lockate's own rather
than the pin every map app uses.

- **One shape in one colour.** The mark is a single path with the keyhole cut out of it
  (`evenOdd`), so the same drawing serves as the foreground of the adaptive icon, as its
  `monochrome` layer (Android 13 and later tint it for themed icons) and as the notification icon,
  which Android shows as a white silhouette.
- `drawable/ic_launcher_foreground.xml` draws the path in a 100-unit box scaled by 0.55 into the
  108 dp adaptive icon. It fits in a circle of 24.5 dp radius, inside the 33 dp safe zone that every
  launcher mask keeps. The mark is white on an orange disc, the same in both themes, so the icon
  stands out among the launcher's many white discs.
- **The icon's orange is `#E07000`, brighter than the primary** (`values/ic_launcher_background.xml`).
  The primary `#964900` is the same hue made dark, so that small white text on buttons stays
  readable; on a whole disc it would read as brown. The icon carries only one large white mark,
  which needs 3:1 against its background. The orange is hue 30°: the earlier icon sat at 34°,
  where an orange can't get much brighter before white drops under 3:1, while a little towards
  red it can be brighter at the same contrast, and `#E07000` gets 3.2:1. Redder still would read
  as an alert. The theme is built from this orange, so the icon and the screens share one hue.
- **The icon follows a preset accent or the system's colours.** Android can't recolour a launcher
  icon, so each icon (`AppIcon`) has its own launcher entry: an `activity-alias` of `MainActivity`
  (`.LauncherOrange`, `.LauncherBlue`…) with an adaptive icon whose disc is the seed
  (`mipmap-anydpi/ic_launcher_<preset>.xml`). With System the entry is `.LauncherSystem`, whose
  disc is `@android:color/system_accent1_500` (`mipmap-anydpi-v31/ic_launcher_system.xml`): the
  system's accent at tone 50, so white on it stays above 3:1 whatever the colour. The launcher
  draws it when the entry is enabled and keeps it in its icon cache, which it refreshes only when
  the app changes (an update, a component enabled or disabled), not when the system's colours
  change: the icon keeps the colour the phone had when System was picked, until the next update of
  the app. Themed icons, from Android 13, use the `monochrome` layer and follow the colours. Its
  `mipmap-anydpi` fallback is orange, only so the manifest resolves on Android 10 and 11, which
  never enable it.
  Only one is enabled; `AppIconService` enables the new one before disabling the old, so the app
  never has none. Android closes the task opened from an entry the moment that entry is disabled,
  so the switch waits until the app leaves the screen (`MainActivity.onStop`), and the row says the
  icon "changes on the home screen when you leave the app". White on every seed stays above 3:1. "App icon in this colour" can keep it
  orange. With Custom the icon stays orange: a custom colour has no icon. Switching the alias removes a home screen
  shortcut to the old one, which the launcher can't move.
- `drawable/ic_notification.xml` is the same path in the 20 dp live area of a 24 dp icon. The
  needle point holds at that size (24 dp is more than 60 pixels on today's phones), so there is no
  simplified version.
- **Only the adaptive icon.** The minimum is Android 10 and adaptive icons came with Android 8, so
  every phone takes the icon from `mipmap-anydpi`, and there are no PNG icons per density.
- **The same mark on the web.** The favicons of the admin UI (`admin_ui/public/favicon.svg`) and
  of the join page (`join_page/favicon.svg`) are the mark in white on the icon's orange, in a
  rounded square, as a launcher shows it.

## Shared components

`ui/composables/`, each with a light and a dark `@Preview` (`@ThemePreviews`):

| Component | What |
|---|---|
| `FloatingTopBar` | The 56 dp pill over the map: navigation, title and subtitle, actions |
| `MemberAvatar` | Initials on the member's colour, the same size whatever the phone's text size, or they would leave the circle, with a badge for how they move, which TalkBack reads; no badge when still or unknown. Faded (60% opaque, no badge) when we no longer know where they are: from 12 hours without a position, and in the history where there is no data |
| `MemberRow` | A member in a list: name with an optional suffix ("You") and the battery at the end of the line; under it the place they are in and the age of their position ("Home · 3 h ago"), or "Updated 3 h ago" outside places. Only the name and the place are cut when long, never the suffix, the battery or the age, which goes to the next line when large text leaves no room for the place |
| `PlaceRow` | A place in a list: name, a line under it, an optional trailing slot |
| `MemberStatusLine` | "Updated 3 h ago · 62%" under the name in the member's sheet, all in the secondary colour so the name leads the row. The battery goes to the next line when there is no room, so the age is never cut |
| `ButtonRows` | Buttons side by side that never cut their labels: equal while they fit, then each as wide as it needs, then on a new row |
| `BatteryIcon` | A battery outline filled up to the level, with a bolt while charging |
| `FormField` | Single-line outlined field; `password` adds the eye toggle, `monospace` is for codes |
| `DayChips` | One elevated filter chip per day of the 7 days of history, so they read on a map and on the list; the selected one has a check, as in the mockups, which widens it |
| `InfoCard` | Tonal box with an icon, for a note about what a screen does |
| `CollapsibleSheetScaffold` | The sheets of the map, the place's page and the place editor: collapsed, only the drag handle and the optional `peekContent` show (the map keeps a member's header there). The handle is `BottomSheetDefaults.DragHandle`, with its 22 dp above and below: with less, the collapsed handle sat so close to the gesture bar that a drag on it could start the system gesture |
| `MapNoticeCard` | A notice under the top bar of the map with an icon, a title, a text and one button; title and text wrap, so no language gets them cut |
| `CheckSwitch` | Material 3's switch with a check in its thumb when on, as in the mockups; every switch in the app is one |
| `SectionTitle` | The primary-coloured title over a group of rows on a settings page, 16 dp above and 8 dp below |

## Actions on a screen

- **The main button sits right under the content** of a short screen (a form, a confirmation),
  never pinned to the bottom of the screen with empty space above it, so it stays next to what it
  confirms. The first launch is the exception: its pages slide under one pinned button and the
  dots, which stay where the thumb is from page to page.
- **A line that explains the main button sits above it**, between the last field and the button,
  so it is read before the tap. Only what follows an action that a dialog confirms first may sit
  under its button, like the groups a server's removal leaves.
- **A long editor puts Save in its top bar**, where it doesn't scroll away: the place editor has it
  in its sheet's header.
- **Bottom sheets and dialogs keep their actions at their bottom**, which is the end of their
  content. A sheet's last row or button ends 24 dp above the navigation bar.
- **A confirmation that destroys something for the group** (leaving it, deleting it) has a red
  icon, which centres its title. Removing a server only from this phone, or making someone admin,
  has none.

## The map's styles

The light and dark maps are OpenFreeMap's Liberty style with our colours, close to the ones people
know from Google Maps. Zooms, widths, fonts and the shapes of the icons are Liberty's, so the dark map
shows as much as the light one, which OpenFreeMap's own dark style doesn't.

- **They are generated** by `mobile_app/map_style/`, whose `palettes.py` has all the colours;
  `make map-style` writes them again. The result is committed, so a build needs no Python; the tests
  fail when it isn't what the script makes.
- **They are inside the app**, so there is no server of ours to keep up for them. Tiles, fonts and
  the picture of the mountains still come from OpenFreeMap. Liberty's updates reach the app only by
  generating the styles again and releasing.
- A style chosen in Settings replaces ours for its theme.

Every map opens with its credit readable (OpenFreeMap, OpenMapTiles and OpenStreetMap, each with its
link), as their licences ask, and right above the sheet even when the sheet is open. When
the open sheet leaves almost no map, as on a phone held sideways, the top bar covers the credit until
the sheet goes down. Moving the map closes it into an (i) button, which opens it again. The results
of the place search credit OpenStreetMap too, since Photon searches its data.

## The map

The map is the only starting point of the app, and a single route: what changes is the bottom
sheet, whose content comes from `SheetContent` (`ui/screens/map/SheetContent.kt`), worked out
from the groups and the group on screen:

| Content | The sheet shows |
|---|---|
| `NoGroups` | "Start a group": create, or join with a link |
| `GroupGone` | The group was deleted or this phone's member removed; remove it from this phone |
| `Alone` | "You're the only one here" with an invite button |
| `Group` | "Members · 3" with Places, which stay while the rows scroll, and one row per member |
| `Member` | Avatar, name, status; Follow, History and Maps; Last location (the place in medium weight, then the time, wrapping when they are long) and Settings |
| `MemberSettings` | "Marco · Settings": notifications about them, role with Make admin, member ID |
| `Following` | The same header as `Member`, with "Following" after the name and Stop for Follow; the sheet goes down to it |

- **The map opens where we last were.** The newest position any of our groups has of this phone's
  member, kept in Room, puts the camera there at once, and the first GPS fix then moves it: a fix
  can take seconds, or never come without the permission or indoors. Only the camera uses it, as
  our dot always is a GPS position. Once a member is shown, as by a tapped notification, the map no
  longer moves to us by itself, even if they are closed before the first fix: only the locate button
  or a tap on ourselves does. Opened by a member's notification, the map skips our position and
  starts on theirs, or on ours when they can't be shown. With no such position the map starts on Naples.
- **The sheet collapses to its header**: "Members · 3" with Places, "2 people here", or a member's
  header with Follow, History and Maps, so following shows the same sheet as the member. The other
  contents collapse to the handle. A new content
  (another member, back to the group) opens the sheet on it, and following a member brings it
  down; stopping leaves it down, since the user is looking at the map (`opensSheet`).
- **The my-location button is always 16 dp above the sheet**, and moves with it. Tapping it brings the
  sheet down, as an open one can cover the position the map centres.
- **Follow becomes Stop** while following: tonal when off, filled when on, with the arrow crossed
  out. "Stop following" would put the three buttons on two rows at 360 dp, so the name says the
  rest, "Marco · Following", and TalkBack reads the button as "Stop following Marco". There is no
  pill on the map.
- **Sheet headers** start their avatar or title at 56 dp, in line with the rows' text, and
  "Members" at 16 dp, as it has no back button. The last row has 12 dp under it. No divider
  separates a header from its rows: the space does.
- **The top bar** has the group's name in the middle and nothing under it, except a red
  "Removed" when this phone is no longer in the group. How many members there are is in the
  sheet, next to "Members".
- **Places are not listed in the sheet**: each member's row says the place they are in, and the
  places have their own page, opened by Places next to "Members" and by the ⋮ menu. The button is
  not Invite because places are opened often, while inviting happens a few times in a group's life:
  Invite people is in the ⋮ menu, and a group with nobody else shows it as its main button.
- **A member's row** has no chevron and no Admin label: tapping the row opens their details,
  where the Admin role is. The place they are in (`memberPlace`) is under the name, with a marker
  icon, and the battery at the right: texts of any length on the left with the whole line to
  themselves, short ones on the right. At the right, the place was cut at 120 dp. The names of
  members and places stay at 40 characters at most.
- **"Home · 3 h ago" is the age of the position**, not how long they have been there: walking
  around the house and sitting down again would restart that count, while the age is always true.
  In a place's page the rows say "Updated 3 h ago", since everybody listed is in that place.

- **Tapping a member doesn't follow them.** The camera moves to them once and the sheet shows
  their details; following is the Follow button. Only Stop, or leaving the member, ends it: the map
  can be moved and zoomed meanwhile, and goes back to the member at their next newer position.
- **Showing someone never changes the zoom**: the map opens at zoom 15 and then keeps the one the
  user chose, also when it goes to a member or to this phone's position. It doesn't move while a
  finger holds it. Only tapping a balloon of several members changes it, to fit them all.
- **A member's status** is how old their position is and the battery that came with it
  (`MemberRow`, and `MemberStatusLine` in their details). How they move is the avatar's badge and nothing else: activity, age and
  battery on one line wrapped badly with large text. The place is with the age in their row, and in Last location in
  their details ("**Home** · Today at 13:25"; outside a place, only the time). It doesn't say how far they are from this
  phone: the map already shows it. It doesn't say why a position is old
  ([Sharing](sharing.md#how-old-a-position-is)): the server can't tell a member who turned sharing off from a phone that is off or offline.
- **A member's battery** is as old as the position it came with. At 15%
  or less, Android's own low-battery mark, it is in the error colour, also when the member is
  faded. `BatteryIcon` is an outline whose fill rises with the level, with a bolt while charging. A member whose battery isn't known (an older app, a position from before) shows none.
- **Notifications about a member** are switched off per member on this phone only, in the same
  Room table as the muted places ([Places](places.md)). It covers their arrivals at and departures from places,
  the only thing notified about them: nobody is told who shares ([Sharing](sharing.md)).
- **Times** read as people say them: "Today at 13:25", "Joined yesterday", "3 Nov at 18:40".
- **Notices under the top bar**, one at a time, for as long as their problem lasts and with no
  way to close them: "You aren't sharing" (permissions are missing to send your location, with
  Allow) while some group on any server shares and a permission sharing needs is missing,
  "Location is off" (your position isn't being sent, with Turn on, which opens the phone's location
  settings) while some group shares and the phone's location is off,
  "Can't reach the server" (positions may be old, with Retry), also when its address doesn't
  resolve, as for a server whose domain is gone, "Turn off Battery Saver" (it can delay your
  position, with Open, which opens the phone's Battery Saver settings) while some group shares and the phone's Battery Saver
  is on, and "Battery restrictions are on" (your position may arrive late, with Remove, which opens
  the same system dialog as the card in [Permissions](#permissions)) while some group shares and
  Android still optimizes Lockate's battery use. They come in this order:
  until permissions and location are on nothing is sent, whatever the server does, while the
  battery only delays what is sent. The restrictions are last because removing them is up to the
  user: whoever keeps them must still see the others. A group that doesn't share asks
  for nothing, so a member who only watches sees only the server's. Each has a title and a line
  under it, both wrapping: the one-line pill they replace cut the Italian text.
- **Members are balloons**, like Life360: their avatar in a white balloon whose tip is the exact
  position, the name under the tip on a white label. A 36 dp avatar in a 44 dp balloon, small
  enough that two people a street apart don't overlap; the selected member keeps
  that size and gets a 4 dp halo around the balloon, in their colour lightened with 20% white so
  it stands out on dark maps too. How they move is their colour on a white disc at
  the avatar's corner. Past 10 minutes the age is under the name, on two lines when large text needs them. A member right under the
  selected one has no label (`isLabelCovered`): their age came out from below and read as the
  other's. This phone's own position stays a
  dot, 18 dp in a 40 dp halo, so it never reads as someone else.
- **Members too close to tell apart share a balloon**: a 70 dp pill with the first avatar and
  either the second or "+N", like the dots of a place, labelled "Marco and Luca" or "Marco and 2
  others". There's no activity badge and no age, since they differ from one to the other. Tapping it lowers the sheet
  and moves the camera to fit all of its members when they are apart, clear of the top bar, a notice
  and the my-location button; on a map too short for that, as with the phone on its side, it zooms in by two levels. When they're at the same spot (within 25 m) or the map is zoomed in
  all the way, the sheet lists who is there instead, and back from one of them returns to that
  list. The selected member always has their own balloon. A followed member stays in the
  group, as the first avatar with their halo: the camera and the sheet already say who it is, and the group's tip is where everyone is.
- **Layers**, from the bottom: the edge of the place picked, the place pins, this phone's dot,
  the members. A balloon over a pin hides it rather than the other way round, since the people
  matter more than the places.
- The ⋮ menu has Invite people, Places, History and Settings; a group this phone can no longer
  use only offers to remove it.
- **Sharing is not in the sheet.** It is set in the group's settings, with the other choices
  about the group, so the sheet is only about the people.

## Group settings

Settings in the ⋮ menu opens "Group settings", with the group's name under the title. Every
choice is this phone's, for this group only. One list of switches, the whole row toggles:

- **Share my location**: whether this phone sends its positions to the group
  ([Sending positions](sending.md)). Turning it on while a location permission is missing opens
  Permissions; while the group shares and a permission is missing, the row says "Waiting for
  location permission".
- **Tell others about my places**: off, this phone still sends its positions but no place events
  ([Places](places.md#geofencing-on-the-senders-phone)). The others still see the place we are in
  on the map, since they work it out from our position; they just aren't notified.
- **Notifications from the group**: off, nothing about the group is notified on this phone, whatever
  the bells of its places and members say.

Under them, at the bottom: Leave group, and for admins Delete group ("For everyone · admins
only"), each after the same confirmation as before. Once done, the page goes back to the map.

## Places

The Places page ("Family's places") lists every place of the group by name, with a local search once there is one.
Each row says the radius and, on the right, who is inside in two dots at most: one or two
avatars, or the first avatar and "+N" from three people on (`placeDots`, this phone's member
first); the names are only read out by TalkBack, since a row with "You and Marco are here" under
every name read as clutter. The row ends with a bell: on, the phone is notified when someone
arrives or leaves; off, it isn't, on this phone only. The ⋮ menu turns every bell on or off.

Tapping a place opens its page (`PlaceDetailScreen`): the place on a map with who is inside, the
top bar with the group's name and a pencil to the editor, and a sheet, with the place's name as its title, open at first and collapsible like
the map's, with the radius, the same bell as a switch, "Here now · N" with one row per member
inside, and "Delete place" at the bottom. A member's row opens
the map on that member. Delete lives here and not in the editor, so the editor only edits, and
going back from it returns to the place's page. When the place disappears, deleted here or by
someone else, the page goes back to the list. Adding or editing a place searches from the bar on
the map. The results stop above the keyboard and the sheet, and the sheet rises for the keyboard
only when one of its own fields raised it, so the search doesn't lift it.

A new place starts on the GPS position, waited for 3 s at most, or else where we last were, as the
map does. "My location" in the editor only goes to a GPS position and says when there is none: a
place put on an old position would be in the wrong spot.

**The place is always the centre of the map** left between the search bar and the sheet, under a
pin that stays put while the map moves: a finger tapping the map would cover the very spot it
picks. The search, written coordinates, "My location" and a tap on a member move the map there,
and the place with it. Saving takes the point the pin shows once the map is still.
When the phone's position isn't found, a new place can't be saved until the map is moved or one of
these is used: the point it opened on is nobody's choice.

On the map a place is a pin with its name, never a drawn area: with dozens of places, or large
ones, drawn areas would cover the map and the members, and a 30 m place seen from afar would
vanish. Only the place tapped (on its pin) or being edited shows its
edge. The pins are the scheme's `outline` and the place picked is `tertiary`, so neither looks
like this phone's position, which is the primary.

## Navigation

Screens slide in from the end and slide back out towards it. The back gesture (predictive back)
uses the same slide, following the finger, instead of Navigation's default, which shrinks the
page.

A screen navigates only while it is the one on top (`RESUMED`): taps on a screen that is still
sliding away are dropped, with `dropUnlessResumed`, or `isOnTop()` in `LockateApp` for the taps
that carry an argument. Otherwise a second tap on ← during the animation would also take away
the screen under it, leaving a blank page, and a second tap on a row would open its screen
twice. Navigations the app makes by itself (startup, Permissions from the map, after joining)
aren't guarded, since they can happen while a screen is still coming in; the place page that
closes because its place was deleted waits to be on top again, so it isn't skipped while the
editor is open over it.

## Servers

A server is a context: the drawer lists the servers, each with its address and how many groups
this phone has there, and switching shows only that server's groups. Nothing else in the app
names the server. The pencil on a row opens the server screen, which has two modes
(`ConnectionSettingsRoute.mode`):

| Mode | When | What |
|---|---|---|
| `Add` | Add server, from the drawer | Name, address and API key |
| `Edit` | The pencil | Name, address, API key, the groups on it, its version, and Remove from this phone |

The name always comes first. In `Add` it follows the address's host until it is edited.

- **The first launch** (`OnboardingScreen`), whenever this phone has no server: three pages
  that slide, with dots and the main button pinned at the bottom. Welcome shows a still map of
  a made-up group under a sheet saying what Lockate is; Permissions has the same cards as the
  Permissions screen, which can wait (sharing asks again); Add a server has the server screen's
  fields and Connect. Back goes to the page before. Lockate offers no server of its own: the
  address always comes from the user. The start-up screen picks it or the map, so an invite link
  opened on a phone without servers can't be lost under it: the link fills Add a server with the
  invite's address and notice, the button reads Connect and join, and connecting opens Join over
  the map with the new server. A link opened during the onboarding does the same without moving
  the pages. Removing the last server goes back to the onboarding, but only from the map in front
  and once there is really no server left. Its welcome map uses the phone's own map styles.

- **One server per address.** `ServerUrl.normalize` is the one form an address is saved in
  (scheme and host in lower case, no default port, no trailing slash, `https://` added to an
  address written without a scheme), and Room keeps it unique.
  Adding an address already saved opens that server with "Already added". The database
  migration to version 8 merged the servers saved twice into the oldest, with their groups and
  the newest API key.
- **Removing a server** leaves its groups (or drops them, if the server can't be reached) after
  a dialog: "You'll leave all its groups."
- There is no "unreachable" mark in the drawer: the "Can't reach the server" notice on the map says it for
  the server in use.

## Groups

- **The group picker** opens from the top bar: search, New group and Join, and one row per group
  of the server in use, with whether this phone shares and how many members it has ("Sharing · 3
  members", "Not sharing · only you"), or why it can't be used anymore. The list stops above the
  keyboard and above the map's sheet.
- **New group** asks for the group's name and this member's name; the map then opens on the
  group, alone in it.
- **Join a group**: Paste link and Scan QR code ([Invites](invites.md)). A link lands on a
  confirmation ("Join *Family*, invited by *Anna*?") with the member name to use; joining is a
  full screen with Cancel, not a dialog. Once in, the map opens on the group, on whichever server
  it is.
- **Invite**: "Create link", with the group's open invites below it ("Made by you" or by
  whoever made it, with their expiry and Revoke). Creating one shows the link, with the secret
  highlighted, Share and Copy, and "or let them scan it" with the QR code (`QrCode`, always black
  on white, which scanners read best), the expiry and the reminder that whoever gets the link can
  join.

## Permissions

- **One screen, not a queue of dialogs**: a card for each permission Lockate asks for, in order
  (`LockatePermission`): location, notifications (only from Android 13, which is when it needs
  asking), physical activity and unrestricted battery. Each says what it is used for; the next
  one still off is outlined and has the filled button.
- **Sharing needs location and physical activity.** Physical activity is required because without it the GPS stays on while
  still and members show no activity ([Sending](sending.md)); were it optional, the screen would
  close on the first launch before the user ever saw it. Notifications and battery are up to the
  user.
- **Location is one card in two steps**, precise and then all the time, because to the user it is
  one permission but Android grants the second only once the first is on. Allow asks for precise
  location with a dialog. The card then says to pick "Allow all the time", which can't be asked
  with a dialog since Android 11: Open settings opens the system page with that choice (on Android
  10 Android shows its own dialog instead). It says On only after both. Android opens that page
  twice, then ignores the request: from then on the button opens the app's page in the system
  settings, and the card says how to get to the choice from there. It says so too after precise
  location is refused, and with only an approximate location it also asks to turn on "Use precise
  location", which nothing else on the card would tell. Android also stops showing a permission's
  dialog after two refusals, so a second tap on a refused permission opens the app's page in
  the system settings.
- **Unrestricted battery** takes Lockate out of Android's battery optimization, with the system's
  own dialog. With it on, some phones that stay still miss requests for their position; on a
  Motorola, a Realme and a Samsung they answered once it was off. It isn't required, because
  sharing works without it, only less reliably. Opened to turn sharing on, the screen closes as
  soon as the required permissions are on, so there the battery card can go by unseen; the first
  launch and Settings always show it, and so does a notice on the map while some group shares. Google Play allows this dialog to few apps, which would
  matter only if Lockate were released there.
- **When it opens**: turning on Share my location in the group's settings while a required
  permission is missing, and once per
  launch when the group on the map shares but the permissions are missing (a group just created
  or joined on a new phone), and from "Center on me" while they are missing (the map's own
  position uses the same check as sending, so it needs them too). It reads the permissions again every time it comes back to the
  front; as soon as every required permission is on it turns sharing on for that group and goes
  back to where it was opened from, the map or the group's settings. From Settings → Permissions it
  only shows and asks.
- **One way out, ←**, wherever it was opened from: no Close and no "Not now", which would both
  only go back without changing anything.
- While the group shares and a required permission is missing, Share my location in the group's
  settings says "Waiting for permissions", and the map shows "You aren't sharing" with Allow,
  which opens this screen: going back from it would otherwise leave nothing on the map saying so.
- **The sending service starts only with the location and physical activity permissions**: the
  app and the boot receiver check them before starting it, because Android kills an app whose
  foreground service doesn't go to the foreground in time, and a location service can't without
  location. The service checks them again and stops without them, which covers the system
  restarting it after a permission was taken away. Without physical activity nothing is sent,
  rather than a position sent with the GPS on while still. The map starts it again when the
  permissions come on.

## Settings

- **Map**: light style, dark style and place search, one row each with the service in use
  ("OpenFreeMap · default", or the address without `https://`). A row opens a dialog
  with the URL; Save first checks it answers like the service it replaces ("Checking…"), and an
  empty field goes back to the default. A card reminds that tiles and searches go straight from
  the phone to these services, which can tell which area the user looks at.
  Under the card, **Reset map and search to defaults** forgets the three URLs: it belongs to this
  section, so it sits in it and not at the bottom of the screen.
- **This phone**, first on the screen: Appearance ("System theme · Orange") and Permissions,
  which says only whether every permission is on ("All allowed" or "Some are missing"): what is
  missing is on its screen.

## Languages

The app speaks English and Italian, following the phone's language until the user picks one in
Settings → Language. The choice is Android's own per-app language (`LocaleManager`), the same one
the system settings change, so the two always agree and Android recreates the screens in the new
language at once. The build lists the languages it has (`generateLocaleConfig`), and the dialog
offers those. Per-app language came with Android 13, so before it the row is hidden and the app
follows the phone.

- **The Language row** says "Phone's language · English" while it follows the phone, naming the
  language the app actually speaks then (the first of the phone's languages it has, else English),
  or the language picked.
- **Each language is named in its own language** ("English", "Italiano"), so anyone finds theirs
  whatever language the app is in. Picking applies at once, so the dialog has only Cancel.
- **Where texts live**: every text the user sees is a string resource, in English under
  `res/values/` and in Italian under `res/values-it/`. Words many screens share (Cancel, Save,
  errors) are in `strings.xml`; each area keeps the rest in its own file with a prefix on every
  key: `strings_map.xml` (`map_`), `strings_places.xml` (`places_`), `strings_history.xml`
  (`history_`), `strings_groups.xml` (`groups_`), `strings_settings.xml` (`settings_`),
  `strings_system.xml` (`system_`: notifications and background work).
- **Code without a Context**: ViewModels, errors and the functions that build sentences return a
  `UiText`, a resource id with its arguments; the screen turns it into text. So the text follows
  a language change, and plain JVM tests check which text is chosen without loading resources.
  `UiText.Raw` holds what isn't translated: names, URLs, what the server or an exception said.
- **Quantities** use plurals: Italian has a `many` form besides `one` and `other`.
- **Clock times in a sentence** ("at 13:05", "since 9:40") are plurals too, keyed on the hour:
  Italian elides the article before one o'clock ("all'1:05", "alle 13:05").
- **Nobody's gender is known**, so Italian texts about a member or the user avoid gendered
  forms ("ha raggiunto Casa", not "è arrivato a Casa"). A sentence with "you" in it has its own
  key, since it changes the verb ("Tu e Marco siete qui").
- **Dates and numbers** use the phone's language ("1,5 km", "lun 3"). Text meant for other
  programs, like the coordinates the user shares, always uses `Locale.ROOT`: a decimal comma
  there would be read as the separator between latitude and longitude.
- **What stays in code**: logs, exception messages for developers, brand names and the
  `@Preview` sample data.
- **Adding a language**: copy every `res/values/strings*.xml` into `res/values-<code>/` and
  translate it. Lint fails on a key with no translation (`MissingTranslation`), so a language is
  either complete or not shipped.
