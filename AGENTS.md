# Arbeiten am Code

Aufbau, Module und Entscheide stehen im [Design](docs/superpowers/specs/2026-12-26-taktfahrplan-design.md), Build und Release in [docs/building.md](docs/building.md), die Schnittstelle zu Congress Navi in [docs/congress-navi.md](docs/congress-navi.md). Was Besucher merken, kommt kurz auf Englisch in `CHANGELOG.md`. Es gelten die Android-Regeln von `agent-buenzli`.

## Gate

Vor jedem Commit muss `check` der geänderten Module und von `:app` mit `BUILD SUCCESSFUL` enden, etwa `./gradlew :feature:now:check :app:check`. Den vollen `./gradlew check` macht GitHub vor jeder Release, auf Teile verteilt. Kotlin-Warnungen und Lint-Warnungen brechen den Build. Nur als Hinweis erscheinen die Lint-IDs `AndroidGradlePluginVersion`, `GradleDependency`, `NewerVersionAvailable` und `OldTargetApi`, weil sie von neuen Versionen abhängen und nicht vom Code.

## Regeln

- Abhängigkeiten zeigen nur nach unten (UI, data, model). Kein Feature hängt von einem anderen Feature ab.
- Versionen stehen nur in `gradle/libs.versions.toml`. Neue Plugins zusätzlich in `build.gradle.kts` mit `apply false` eintragen, sonst laden Module sie doppelt.
- Die Lizenzen der Bibliotheken schreibt der Build in die APK. Bei einer unbekannten Lizenz bricht er ab, dann in `build-logic` in `Licenses.kt` nachtragen.
- Code für Updates der App steht nur in `:core:update` und `:feature:update`. `:app` bindet sie nur in der Variante `github` ein (`app/src/github`), nie in `store`.
- Navigation-Keys stehen in `:core:navigation`, damit Features einander öffnen können, ohne voneinander abzuhängen.
- Farben, Radien und Icons kommen aus `:core:designsystem`. Rohe Farbwerte stehen nur dort.
- DAOs, Entities und DTOs sind `internal`. In `:core:*` gilt `explicitApi()`, öffentliche Deklarationen haben KDoc.
- Jeder sichtbare Text steht in `values` (Englisch) und `values-de` (Hochdeutsch mit ss und «»), dazu in `values-es`, `-fr`, `-it`, `-nl` und `-pl` (alle per Du). Fehlt einer, bricht Lint den Build ab.
- Tests heissen `unit_state_result` und nutzen Fakes aus `:core:testing`.

## Wörter

- Der Weg zu Fuss heisst «Weg», das Verb dazu ist «laufen». Nach einer Dauer steht «Weg», also «9 min Weg».
- Was zur gleichen Zeit ist, «überschneidet sich». Das gilt auch für ein «Vielleicht», nur steht dort dabei, dass es als «Vielleicht» gemerkt ist. «Konflikt» steht nur, wo allein ein Hauptwort passt, etwa als Zähler.
- Events «beginnen», sie starten nicht.
- «Event» gilt für alles im Programm, «Talk» nur für das Hauptprogramm. Was jemand selbst einträgt, ist ein «Eintrag». «Termin» meint beides, sobald es im Plan steht.
- Räume ohne bekannte Halle sind «Weitere Räume», auf Englisch "Other rooms".
- Auf Englisch heisst es "Running now", "Own entry", "Will be recorded" und "System default".
- Kein Satz wird mit Doppelpunkt oder Gedankenstrich geteilt, und keiner wirbt.

## Neues Modul

1. In `settings.gradle.kts` mit `include(":core:name")` oder `include(":feature:name")` eintragen.
2. `build.gradle.kts` mit genau einem Convention Plugin anlegen. Namespace, SDK, JDK, Lint und Tests kommen vom Plugin.

| Plugin | Für |
|---|---|
| `taktfahrplan.kmp.library` | reine Logik und Daten, Targets android und jvm, Tests in `commonTest` oder `jvmTest` |
| `taktfahrplan.android.library` | Android-Module. Mit `alias(libs.plugins.kotlin.compose)` dazu kommen Compose, Robolectric und Roborazzi. |
| `taktfahrplan.android.feature` | Screens. Bringt Compose, Lifecycle, `:core:data`, `:core:designsystem`, `:core:model`, `:core:navigation`, `:core:testing` und `:core:ui` mit. |

3. Das Modul in `app/build.gradle.kts` als Abhängigkeit eintragen, damit es auch vom Lint der App erfasst wird.

## Stolpersteine

- Compose-Tests brauchen die Regeln aus `androidx.compose.ui.test.junit4.v2`. Die alten sind deprecated und brechen den Build.
- Datenbanktests laufen als `jvmTest` mit `BundledSQLiteDriver`, nicht mit Robolectric.
- In `:app` ersetzt `TestApplication` die echte Application (`app/src/test/resources/robolectric.properties`).
- Robolectric lädt beim ersten Test rund 600 MB nach `~/.m2`, weil die Benachrichtigungen auch auf Android 14 und 16 getestet werden.
- Ein Screenshot ändert sich nur mit Absicht. Danach das Modul mit `recordRoborazziDebug` neu aufnehmen, `:app` mit `recordRoborazziGithubDebug`, und das Bild ansehen.
- Eine echte Berührung hinterlässt im Screenshot einen Ripple. Vor einem Bild darum `performSemanticsAction(SemanticsActions.OnClick)` statt `performClick()`.
- Eine Live Region ohne Text fällt bei der Prüfung der Barrierefreiheit durch. Sie braucht immer einen Text.
- Der volle `check` in einem Lauf braucht mehr als 16 GB RAM. In zwei Teilen geht es, zuerst mit `-x :app:check -x :feature:schedule:check`, danach diese beiden, jeweils mit `--max-workers=2`.
