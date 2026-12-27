# Taktfahrplan

Android-App für den 40C3. Sie zeigt das Programm, hilft beim Planen des Tages und findet spontan den nächsten Vortrag.

Kein offizielles Angebot des CCC. Kein Account, kein Tracking, kein eigener Server.

## Voraussetzungen

- JDK 21
- Android SDK mit `platforms;android-37.1` und `build-tools;37.0.0`, Pfad in `ANDROID_HOME` oder als `sdk.dir` in `local.properties`
- Android 14 oder neuer auf dem Handy, mit einem 64-Bit-Prozessor von ARM (arm64), wie ihn fast alle haben

## Bauen

| Befehl | Zweck |
|---|---|
| `./gradlew check` | Tests, Lint und Screenshot-Vergleich. Gate vor jedem Commit. |
| `./gradlew :app:assembleGithubDebug` | Debug-APK, braucht keinen Keystore |
| `./gradlew testDebugUnitTest` | Tests aller Android-Module. Nur `:app:testGithubDebugUnitTest` nimmt in der App `--tests` an, `testDebugUnitTest` ist dort ein Alias. |
| `./gradlew :app:recordRoborazziDebug` | Referenzbilder in `src/test/screenshots` neu aufnehmen |
| `./gradlew :app:assembleGithubRelease` | signierte APK für GitHub in `app/build/outputs/apk/github/release` |
| `./gradlew :app:assembleStoreRelease` | signierte APK für F-Droid und Google Play in `app/build/outputs/apk/store/release` |

Die APK für GitHub aktualisiert sich selbst. In der APK für Stores fehlen der Code und die Berechtigungen dafür, `check` prüft das.

Die Version der App steht in `gradle/libs.versions.toml` unter `taktfahrplan`. Der `versionCode` wird daraus berechnet.

## Release signieren

Der Keystore liegt ausserhalb des Repos. Der Pfad zu seinen Zugangsdaten steht in `~/.gradle/gradle.properties`:

```properties
taktfahrplan.keystore.properties=/pfad/zu/keystore.properties
```

Inhalt von `keystore.properties`, `storeFile` ist relativ zu dieser Datei:

```properties
storeFile=taktfahrplan-release.p12
storePassword=…
keyAlias=taktfahrplan
keyPassword=…
```

Ohne diese Datei brechen nur die Release-Builds ab.

Der SHA-256 des öffentlichen Zertifikats steht in `gradle.properties` unter `taktfahrplan.releases.certificate`. `tools/release.sh` nimmt kein anderes an.

**Keystore sichern.** Android installiert Updates nur mit demselben Schlüssel. Geht er verloren, müssen alle die App neu installieren und verlieren ihren Plan.

## Auf GitHub veröffentlichen

Die App sucht Updates in den Releases des Repositorys, das in `gradle.properties` unter `taktfahrplan.releases.repository` steht.

1. Version in `gradle/libs.versions.toml` erhöhen und `./gradlew :app:assembleGithubRelease` ausführen.
2. Je eine Textdatei mit den Neuerungen auf Deutsch und Englisch schreiben.
3. `tools/release.sh APK NEU_DE NEU_EN` prüft Signatur und Version gegen den letzten Release, schreibt `latest.json` und zeigt den Befehl zum Veröffentlichen. Beim ersten Mal vergleicht `--previous ALTE.apk` mit der zuletzt verteilten APK.
4. Den Befehl ausführen. Tag und Dateinamen müssen so bleiben, und der Release darf kein Pre-Release sein, sonst findet ihn die App nicht.

`tools/release_test.sh` testet das Skript mit eigenen Testschlüsseln.

## Mehr

- [Design](docs/superpowers/specs/2026-12-26-taktfahrplan-design.md)
- [Hinweise für die Arbeit am Code](AGENTS.md)

## Gestaltung

Das Icon ist eine eigene Zeichnung mit den Farben des [Styleguides zum 40C3](https://events.ccc.de/congress/2026/infos/styleguide/), der unter CC0 steht.
