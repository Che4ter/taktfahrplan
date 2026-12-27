# Taktfahrplan - 40C3

Android app for the 40C3. It shows the schedule, helps you plan your day and tells you when to leave.

<p>
  <img src="docs/images/now.png" width="32%" alt="Now: countdown to the next event, the way there and what fits in before it">
  <img src="docs/images/calendar.png" width="32%" alt="Calendar with the main stages side by side">
  <img src="docs/images/my-day.png" width="32%" alt="My day with picked events, free time and an overlap">
</p>

**[Download the APK](https://github.com/Che4ter/taktfahrplan/releases/latest/download/taktfahrplan.apk)** for Android 14 or newer, or read [what is new](CHANGELOG.md).

This is a private project and not an official app of the CCC.

## What it does

**Schedule**
- Calendar and list with main stages, workshops and self-organized sessions
- Search, and filters by kind, track, room, language, time, sign language and “not recorded”
- Links to streams and recordings

**Your day**
- Mark events as going, maybe or watch later, and add your own entries
- “My day” shows overlaps, free time and the walks in between
- Import your favourites from the Fahrplan app, share your day with others

**On the way**
- “Now” shows when to leave, what is running and what fits in before your next event
- Reminders when you have to go, and a message when an event moves or gets cancelled
- Shows the way with [Congress Navi](https://github.com/Che4ter/congress-navi) and takes your position from there. Without it the place opens in c3nav.
- Widget with your next events

<img src="docs/images/widget.png" width="49%" alt="Widget with the time to leave for the next event and two more events">

**For everybody**
- Works offline once the schedule is loaded
- No account, no tracking, no server of our own. Your position stays on the phone, and your plan leaves it only if you share your day or back up the phone.
- English, German, French, Italian, Spanish, Dutch and Polish. If a text sounds wrong, [tell us](https://github.com/Che4ter/taktfahrplan/issues).
- Light and dark, large text, and made with screen readers in mind. Nobody has tried it with TalkBack on a phone yet, [Accessibility](ACCESSIBILITY.md) says what is checked and how.

## Install

You need Android 14 or newer and an arm64 phone.

1. Download the [APK](https://github.com/Che4ter/taktfahrplan/releases/latest/download/taktfahrplan.apk) and open it.
2. Allow your browser to install apps if Android asks.

After that the app tells you when there is a new version and installs it if you want. F-Droid and Google Play are planned.

## Build

```sh
./gradlew :app:assembleGithubDebug
```

Needs JDK 21 and the Android SDK.

- [Building and releasing](docs/building.md)
- [Working with Congress Navi](docs/congress-navi.md), the links and the position between the two apps
- [Design](docs/superpowers/specs/2026-12-26-taktfahrplan-design.md) and [notes for contributors](AGENTS.md), both in German

## Credits

- Schedule, streams and recordings from the [CCC](https://events.ccc.de) and [media.ccc.de](https://media.ccc.de)
- Rooms and walking times based on [c3nav](https://40c3.c3nav.de)
- Icon colours and the loading animation from the [40C3 style guide](https://events.ccc.de/congress/2026/infos/styleguide/) (CC0)

## License

The code is [GPL-3.0-or-later](LICENSE). That does not cover the schedule and the room data, they are not ours.
