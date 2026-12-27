# Taktfahrplan and Congress Navi

Taktfahrplan knows what takes place where and when. Congress Navi (`app.congressnavi`) knows the map, the way and where the visitor is. Each works without the other. This page is what they rely on, so change it together with the code on both sides.

## Places

A target is one of these:

| Form | Example | When |
|---|---|---|
| slug of c3nav | `fork` | whenever it is known |
| `c:<level>:<x>:<y>` | `c:1:667.3:299.33` | for a room with a known point and without a slug |

Levels go by their short name. Everything else makes the whole link invalid.

| Short name | ID in c3nav |
|---|---|
| `0` | 2 |
| `z` | 213 |
| `1` | 214 |
| `2` | 215 |
| `3` | 216 |

`x` runs from 98 to 765 and `y` from 126 to 440, in metres, with a dot whatever the language.

## Show a way in Congress Navi

`congressnavi://to/<target>?from=<target>&free=1&start=<epoch seconds>`

| Parameter | Sent |
|---|---|
| `start` | always, the start of the event |
| `from` | only if the visitor chose their room by hand, that still counts and it is not the target itself. Without it Congress Navi takes the place it knows. |
| `free=1` | not yet, for ways without stairs |

The link goes to the package `app.congressnavi` only, so no other app can catch it. Where that app is missing, `https://40c3.c3nav.de/l/<target>/` opens in the browser. Before the first way in the app Taktfahrplan suggests Congress Navi then, once, and a reminder never does. An event without a target has no button.

## Open something in Taktfahrplan

| Link | Opens |
|---|---|
| `taktfahrplan://room/<slug or name>` | the schedule with a search for the events there, from what is on now or next |
| `taktfahrplan://event/<guid>` | the event, `guid` as in the schedule of the congress |

- A name is percent-encoded and has at most 100 characters. Upper and lower case do not matter.
- An unknown place becomes the text of the search. An unknown event says that it does not exist.
- Whatever has another form opens the app as usual.
- Links only show something. None of them changes the plan or a setting.
- Send them with `ACTION_VIEW` and `setPackage("app.taktfahrplan")`, and catch `ActivityNotFoundException`. That needs no `<queries>`.

## Read the position from Congress Navi

`content://app.congressnavi.position/current` has one row, or none without a current position.

| Column | Type | Meaning |
|---|---|---|
| `level` | text | short name, see above |
| `x`, `y` | real | place on the map |
| `accuracy_m` | real | radius in metres, the circle that Congress Navi shows. It grows with steps and when the app is opened after a break, but not while it is closed. |
| `measured_at` | integer | epoch milliseconds, when the place was last known for sure, see below |
| `source` | text | `hand`, `steps` or `wifi`, not read by Taktfahrplan |
| `speed_mps` | real | walking pace in metres per second, 0.3 to 2.0, may be missing |

- The permission is `app.congressnavi.permission.READ_POSITION`. Congress Navi gives it to the certificate of Taktfahrplan, so nobody is asked. Builds with another key, such as debug builds, get nothing.
- Taktfahrplan reads when it comes to the foreground and right before a reminder, and never observes.
- It checks every value. A position counts for 15 minutes from `measured_at` and not at all if that is in the future or if no room is within 50 metres.
- While Congress Navi counts steps, `measured_at` is the moment of the question. If it was closed for more than 30 seconds, `measured_at` stays at the start of that break until Wi-Fi or the visitor says where they are. Before Congress Navi 0.13.2 it could be too recent after a break.
- An empty answer means that the last position no longer counts either.
- No app, an old one, no permission, no row and a crash over there all look the same: Taktfahrplan works as it does alone.
- Nothing of it leaves the phone, and no place is stored.
