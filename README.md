# Taktfahrplan - 40C3

Android app for the 40C3. It shows the schedule, helps you plan your day and tells you when to leave.

<p>
  <img src="docs/images/now.png" width="32%" alt="Now: countdown to the next event and what fits in before it">
  <img src="docs/images/calendar.png" width="32%" alt="Calendar with the main stages side by side">
  <img src="docs/images/my-day.png" width="32%" alt="My day with picked events, gaps and an overlap">
</p>

- Calendar and list with main stages, workshops and self-organized sessions
- Filters by kind, track, room, language, time and «not recorded»
- Mark events as going, maybe or watch later, my day warns about overlaps
- «Now» shows what is running, what fits into your gap and how long the walk is
- Reminders when you have to go, and a message when an event moves or gets cancelled
- Widget with your next event
- Import your favourites from the Fahrplan app, share your day with others
- Knows where you are and shows the way with [Congress Navi](docs/congress-navi.md), or opens c3nav
- Links to streams and recordings
- Light and dark, works with TalkBack and large text
- English, German, French, Italian, Spanish, Dutch and Polish

Works offline once the schedule is loaded. No account, no tracking, no server of our own.

This is a private project and not an official app of the CCC.

## Install

Needs Android 14 or newer and an arm64 phone. Take the APK from the [releases](https://github.com/Che4ter/taktfahrplan/releases), after that the app tells you when there is a new version and installs it if you want. F-Droid and Google Play are planned.

## Build

```sh
./gradlew :app:assembleGithubDebug
```

Needs JDK 21 and the Android SDK. More in [Building and releasing](docs/building.md). Design and notes for contributors are in German, see [design](docs/superpowers/specs/2026-12-26-taktfahrplan-design.md) and [AGENTS.md](AGENTS.md).

## Credits

- Schedule, streams and recordings from the [CCC](https://events.ccc.de) and [media.ccc.de](https://media.ccc.de)
- Rooms and walking times based on [c3nav](https://40c3.c3nav.de)
- Icon colours and the loading animation from the [40C3 style guide](https://events.ccc.de/congress/2026/infos/styleguide/) (CC0)

## License

The code is [GPL-3.0-or-later](LICENSE). That does not cover the schedule and the room data, they are not ours.
