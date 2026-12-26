# Arbeiten am Code

Aufbau, Module und Entscheide stehen im [Design](docs/superpowers/specs/2026-12-26-taktfahrplan-design.md). Es gelten die Android-Regeln von `agent-buenzli`.

## Gate

`./gradlew check` muss vor jedem Commit mit `BUILD SUCCESSFUL` enden. Kotlin-Warnungen und Lint-Warnungen brechen den Build.

## Regeln

- Abhängigkeiten zeigen nur nach unten (UI, data, model). Kein Feature hängt von einem anderen Feature ab.
- Versionen stehen nur in `gradle/libs.versions.toml`. Neue Plugins zusätzlich in `build.gradle.kts` mit `apply false` eintragen, sonst laden Module sie doppelt.
- DAOs, Entities und DTOs sind `internal`. In `:core:*` gilt `explicitApi()`, öffentliche Deklarationen haben KDoc.
- Jeder sichtbare Text steht in `values` (Englisch) und `values-de` (Hochdeutsch mit ss und «»).
- Tests heissen `unit_state_result` und nutzen Fakes aus `:core:testing`.

## Neues Modul

1. In `settings.gradle.kts` mit `include(":core:name")` oder `include(":feature:name")` eintragen.
2. `build.gradle.kts` mit genau einem Convention Plugin anlegen. Namespace, SDK, JDK, Lint und Tests kommen vom Plugin.

| Plugin | Für |
|---|---|
| `taktfahrplan.kmp.library` | reine Logik und Daten, Targets android und jvm, Tests in `commonTest` oder `jvmTest` |
| `taktfahrplan.android.library` | Android-Module. Mit `alias(libs.plugins.kotlin.compose)` dazu kommen Compose, Robolectric und Roborazzi. |
| `taktfahrplan.android.feature` | Screens. Bringt Compose, Lifecycle, Navigation-Keys, `:core:data`, `:core:model` und `:core:testing` mit. |

3. Das Modul in `app/build.gradle.kts` als Abhängigkeit eintragen, damit es auch vom Lint der App erfasst wird.

## Stolpersteine

- Compose-Tests brauchen die Regeln aus `androidx.compose.ui.test.junit4.v2`. Die alten sind deprecated und brechen den Build.
- Datenbanktests laufen als `jvmTest` mit `BundledSQLiteDriver`, nicht mit Robolectric.
- In `:app` ersetzt `TestApplication` die echte Application (`app/src/test/resources/robolectric.properties`).
- Robolectric lädt beim ersten Test rund 250 MB nach `~/.m2`.
- Ein Screenshot ändert sich nur mit Absicht. Danach das Modul mit `recordRoborazziDebug` neu aufnehmen und das Bild ansehen.
