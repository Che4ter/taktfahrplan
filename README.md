# Taktfahrplan

Android-App für den 40C3. Sie zeigt das Programm, hilft beim Planen des Tages und findet spontan den nächsten Vortrag.

Kein offizielles Angebot des CCC. Kein Account, kein Tracking, kein eigener Server.

## Voraussetzungen

- JDK 21
- Android SDK mit `platforms;android-37.1` und `build-tools;37.0.0`, Pfad in `ANDROID_HOME` oder als `sdk.dir` in `local.properties`
- Android 14 oder neuer auf dem Handy

## Bauen

| Befehl | Zweck |
|---|---|
| `./gradlew check` | Tests, Lint und Screenshot-Vergleich. Gate vor jedem Commit. |
| `./gradlew :app:assembleDebug` | Debug-APK, braucht keinen Keystore |
| `./gradlew :app:recordRoborazziDebug` | Referenzbilder in `src/test/screenshots` neu aufnehmen |
| `./gradlew :app:assembleRelease` | signierte APK in `app/build/outputs/apk/release` |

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

Ohne diese Datei bricht nur `assembleRelease` ab.

**Keystore sichern.** Android installiert Updates nur mit demselben Schlüssel. Geht er verloren, müssen alle die App neu installieren und verlieren ihren Plan.

## Mehr

- [Design](docs/superpowers/specs/2026-12-26-taktfahrplan-design.md)
- [Hinweise für die Arbeit am Code](AGENTS.md)

## Gestaltung

Das Icon ist eine eigene Zeichnung mit den Farben des [Styleguides zum 40C3](https://events.ccc.de/congress/2026/infos/styleguide/), der unter CC0 steht.
