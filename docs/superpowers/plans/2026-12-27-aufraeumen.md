> **Status (2026-12-27):** freigegeben. Teil A umgesetzt, Teil B auf der Roadmap ab dem 31.12.

# Aufräumen nach 0.3.1 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** «Weg zeigen» steht auch unter «Jetzt» immer da, wenn der Ort bekannt ist, und jede Regel steht danach nur noch an einem Ort.

**Architecture:** Teil A ist die einzige Änderung während des Congress und kommt allein als 0.3.2. Teil B folgt ab dem 31.12. und verschiebt Bedingungen nach `:core:model` und Texte nach `:core:ui`, fast ohne sichtbare Änderung. Am Kalender wird nur der laufende Zoom zusammengefasst, kein Umbau.

**Tech Stack:** wie im [Hauptplan](2026-12-26-taktfahrplan.md), keine neuen Bibliotheken

**Spec:** [Design](../specs/2026-12-26-taktfahrplan-design.md), [Schnittstelle zu Congress Navi](../../congress-navi.md) und die Liste der Funde unten

## Funde und Entscheid

| Fund | Geprüft | Entscheid |
|---|---|---|
| «Weg zeigen» fehlt unter «Jetzt», wenn die App den Besucher schon im Raum glaubt (`Way.kt:35`) | Echter Fehler, die Erinnerung macht es seit 0.3.0 richtig | Task 1 |
| `measured_at` von Congress Navi kann nach einem Neustart zu jung sein | Angabe von dort, von aussen nicht erkennbar. Eine alte Position verdrängt dann einen neu gewählten Raum. | Task 2, Fix in Congress Navi |
| «Dabei und nicht abgesagt» 4x, offene «Vielleicht» 2x, Wiederholungen 2x, Reihenfolge der Sessions 4x, `isCancelled` 3x | Gleiche Bedingung. Nur die «Vielleicht» mit gleichem Beginn sind anders sortiert. | Task 3 |
| Texte zum Losgehen in Widget und Erinnerung, «nichts mehr geplant» in Widget und «Jetzt» | In 7 Sprachen gleich, ausser `nothing_left` auf Niederländisch und Polnisch | Task 4 |
| Rohe Farben in `LoadingCitizen.kt`, `Clock.System` als Default in `MediaFeed.kt:63`, `streamsCurrentFor` 2x, Zurück-Button 4x | Verstösse gegen eigene Regeln oder Kopien, kein sichtbarer Fehler | Task 5 |
| `zoomAnchor`, `zoomShift` und `zoomTarget` gelten nur während eines Zooms, bleiben danach aber stehen | Heute an jeder Stelle abgesichert | Task 6 |

**Bewusst nicht geändert**

| Fund | Grund |
|---|---|
| Alter in die Genauigkeit einrechnen | Schon nach etwa einer Minute wäre jede Position eine Schätzung, ein von Hand gewählter Raum dagegen drei Stunden lang keine. Mit Task 1 und 2 bleibt als Folge nur ein fehlendes «etwa». |
| `staysAt` prüft den Tageswechsel nicht | Steht so im KDoc von `Stay`. Widget und Erinnerung behandeln den Tageswechsel selbst. |
| «Läuft gerade» mit und ohne Absage | Eine abgesagte Session ist in `Media.stateOf` nie live, das Ergebnis ist gleich |
| Überschneidung an 4 Orten | Zwei verschiedene Verfahren und eine Zeile Arithmetik, keine Regel |
| `isToSort` zählt auch abgesagte Picks | Der Button führt dann zum Plan, und dort steht die Absage |
| Schriftgrenze 1.3 an 3 Orten | Drei verschiedene Layouts |
| Keys und `Lazily` bei den Lizenzen | Die Liste ist fix. Keys aus dem Text könnten doppelt sein und abstürzen. |
| Eigene Animation in `LoadingCitizen` | Eine Endlosschleife gibt es im `motionScheme` nicht |
| Tabelle aller Wege zurück | Die Regeln stehen in `Navigator.kt` und sind getestet. Erst nötig, wenn neue Seiten dazukommen. |
| `Clock.System` als Default in `NotificationsContainer.kt:103` und `UpdateContainer.kt:21` | Das sind die Einstiege der Module. Dahinter wird die Uhr überall übergeben. |
| Grosser Umbau von `CalendarZoomState` | Kein bekannter Fehler mehr offen, hohes Risiko bei Gesten |

## Global Constraints

- Regeln und Wörter aus `AGENTS.md`. Jeder sichtbare Text in `values` und allen sechs `values-xx`.
- Rohe Farbwerte nur in `:core:designsystem`. In `:core:*` gilt `explicitApi()`, öffentliche Deklarationen haben KDoc.
- Tests heissen `unit_state_result`. Zuerst der rote Test, dann der Code.
- Gate vor jedem Commit: `check` der geänderten Module und von `:app` mit `BUILD SUCCESSFUL`, mit `--max-workers=2` und nie zwei Builds gleichzeitig.
- Das Repo ist öffentlich. Jeden Diff vor dem Push auf private Daten lesen.
- Teil B beginnt nicht vor dem 31.12.2026.

## Review Focus

1. Der Besucher hat den Raum vor zwei Stunden gewählt und ist längst woanders. Erwartet: «Weg zeigen» steht da, auch neben «Du bist schon dort». (Task 1, `way_visitorSeemsToBeThere_isStillShown`)
2. Der Raum des nächsten Events hat kein Ziel auf der Karte. Erwartet: kein Button statt eines Links ins Leere. (Task 1, `way_roomWithoutTarget_isNone`)
3. Zwei «Vielleicht» beginnen gleichzeitig. Erwartet: «Jetzt» und Widget nennen dasselbe. (Task 3, `maybes_sameStart_nameTheOneThatEndsFirst`)
4. Ein Zoom ist fertig, danach ändert ein Filter die Spalten. Erwartet: Der alte Anker verschiebt nichts mehr. (Task 6, `filter_afterAZoom_keepsTheLeftColumn`)
5. Eine geschätzte Zeit in jeder der sieben Sprachen. Erwartet: ganzer Satz mit Uhrzeit, ohne Zeilenumbruch mitten in der Zeit. (Task 4, bestehende Sprachtests in `NextUpWidgetTest`)

---

## Teil A, während des Congress

### Task 1: «Weg zeigen» unter «Jetzt»

**Files:**
- Modify: `core/model/src/commonMain/kotlin/app/taktfahrplan/core/model/Way.kt`, `feature/now/src/main/kotlin/app/taktfahrplan/feature/now/NowContent.kt:111`, `CHANGELOG.md`
- Test: `NowContentTest.kt`, `WayTest.kt`

**Interfaces:**
- Produces: `public fun PlanItem.wayTo(room: Room?): Way?` (bisher `internal`). `NextUp.wayTo` entfällt.

- [x] **Step 1: Tests anpassen.** In `NowContentTest` `way_isThereUnlessTheVisitorIsToo` ersetzen, die Zeile für `soon` bleibt als eigener Test `way_startingSoon_isShown`.

```kotlin
@Test
fun way_visitorSeemsToBeThere_isStillShown() {
    val known = rooms + (fork.id to fork.copy(slug = "fork"))
    val next = contentAt("27T14:04", listOf(talk), planOf(talk), room = fork, allRooms = known).next

    assertEquals(Duration.ZERO, next?.walk)
    assertEquals(Way("fork", talk.start), next?.way)
}

@Test
fun way_roomWithoutTarget_isNone() {
    val known = rooms + (fork.id to fork.copy(slug = null, point = null))

    assertNull(contentAt("27T14:04", listOf(talk), planOf(talk), room = access, allRooms = known).next?.way)
}
```

- [x] **Step 2: Rot sehen.** `./gradlew :feature:now:testDebugUnitTest --tests '*NowContentTest*'`. Erwartet: nur `way_visitorSeemsToBeThere_isStillShown` schlägt fehl, `null` statt `Way`.
- [x] **Step 3: Umsetzen.** `NextUp.wayTo` löschen, `PlanItem.wayTo` mit KDoc öffentlich machen, in `NowContent.kt` `item.wayTo(rooms[item.roomId])` aufrufen. `wayTo_whatIsNext_isNoneForThoseWhoAreSurelyThere` in `WayTest` löschen, weil es die alte Regel prüft.
- [x] **Step 4: Bilder prüfen.** `./gradlew :feature:now:verifyRoborazziDebug`. Bei einer Abweichung neu aufnehmen und ansehen. Nur der zusätzliche Button darf anders sein.
- [x] **Step 5: Changelog.** `## 0.3.2` mit `- Now: “Show the way” stays, also when the app thinks you are already there`
- [x] **Step 6: Gate.** `./gradlew :core:model:check :core:notifications:check :feature:now:check :app:check --max-workers=2`. Erwartet: `BUILD SUCCESSFUL`.
- [x] **Step 7: Commit und Push auf `main`.** `fix(now): show the way also to those who seem to be there`

- [x] **Step 8: Fund aus dem Review.** Wer den Raum des Events selbst gewählt hat, bekam `from` gleich dem Ziel, also einen Weg von 0 Metern. `WayActivity` lässt `from` dann weg, und Congress Navi nimmt den Ort, den es kennt. Test: `way_toTheRoomChosenByHand_leavesTheStartToNavi`.

### Task 2: Alter der Position mit Congress Navi klären

**Files:**
- Modify: `docs/congress-navi.md`, Tabelle unter «Read the position from Congress Navi»

- [x] **Step 1: Der Session von Congress Navi schreiben**, was Taktfahrplan braucht: `measured_at` ist der Zeitpunkt, an dem der Ort wirklich bekannt war, auch nach einem Neustart der App. Fehlt er, gibt es keine Zeile. `accuracy_m` gilt für diesen Zeitpunkt.
- [x] **Step 2: Nach dem Fix dort die Tabelle anpassen**, weil beide Seiten zusammen geändert werden. Behoben in Congress Navi 0.13.2. `accuracy_m` ist dort der angezeigte Kreis und kann mit Schritten wachsen, die Doku sagt darum das statt der ersten Zeile unten.
  - `accuracy_m`: `radius in metres at measured_at, it does not grow with age`
  - `measured_at`: `epoch milliseconds, when the place was really known, also after a restart of Congress Navi`
  - `source`: die Werte, die Congress Navi dann nennt, `not read by Taktfahrplan`
- [x] **Step 3: Commit.** `docs: say what the time of a position means`

### Release 0.3.2

- [x] Version `0.3.2` in `gradle/libs.versions.toml`, Push auf `main` und `release`, dann `bin/release-draft 0.3.2 <run id>`. Task 2 hält die Release nicht auf. Veröffentlicht wird von Hand.

---

## Teil B, ab dem 31.12.

### Task 3: Bedingungen nach `:core:model`

**Files:**
- Create: `core/model/src/commonMain/kotlin/app/taktfahrplan/core/model/PickedSessions.kt`
- Modify: `PlanTimeline.kt`, `NextUp.kt:66`, `Reachable.kt:122`, `ScheduleFilter.kt:137` (`:core:model`), `WhatsNext.kt:120` (`:core:data`), `NowContent.kt:88`, `NextUpWidgetState.kt:134`, `EventViewModel.kt:209`, `ShortlistViewModel.kt:151`, `DayPlan.kt:33` und `:133`, `DaySharing.kt:98`
- Test: Create `core/model/src/commonTest/kotlin/app/taktfahrplan/core/model/PickedSessionsTest.kt`, Modify `NowContentTest.kt`

**Interfaces:**
- Produces in `PickedSessions.kt`:
  - `public fun List<Session>.pickedAs(state: PickState, plan: Plan): List<Session>` ohne abgesagte, Reihenfolge bleibt
  - `public fun List<Session>.maybesLeft(plan: Plan, now: Instant, until: Instant): List<Session>` mit `now < start < until`, nach `sessionOrder`
  - `public fun List<Session>.repeatsOf(session: Session, now: Instant): List<Session>` ohne sich selbst, ohne abgesagte, nur nach `now`, nach `sessionOrder`
- Produces in `PlanTimeline.kt`: `sessionOrder` und `PlanItem.isCancelled` werden `public`

- [ ] **Step 1: Rote Tests schreiben.**
  - `pickedAs_cancelledOrOtherState_isLeftOut`: aus Going, abgesagtem Going, Maybe und einer Session ohne Pick bleibt für `Going` nur die erste.
  - `maybesLeft_atTheLimits_areLeftOut`: Beginn genau bei `now` und genau bei `until` zählt nicht.
  - `maybesLeft_sameStart_endsFirstComesFirst`: `b` bis 15:00 steht vor `a` bis 16:00.
  - `repeatsOf_itselfCancelledAndPast_areLeftOut`: es bleiben nur die zwei künftigen, nach Beginn sortiert.
  - `NowContentTest.maybes_sameStart_nameTheOneThatEndsFirst`: zwei «Vielleicht» um 15:00, `a` bis 16:00 und `b` bis 15:30. `content.maybes?.title` ist der Titel von `b`.
- [ ] **Step 2: Rot sehen.** `./gradlew :core:model:jvmTest :feature:now:testDebugUnitTest`. Erwartet: `:core:model` kompiliert nicht, weil die drei Funktionen fehlen.
- [ ] **Step 3: Funktionen schreiben und alle Stellen oben umstellen.** `MAX_REPEATS` bleibt in `EventViewModel`, `bySchedule`, die beiden privaten `isCancelled` und die eigene Sortierung in `WhatsNext.visits` entfallen.
- [ ] **Step 4: Keine Kopie übrig.** `grep -rnE '!it.cancelled && .*PickState|it.repeatKey == session.repeatKey' --include=*.kt core feature | grep -v Test`. Erwartet: Treffer nur in `PickedSessions.kt`.
- [ ] **Step 5: Gate** für `:core:model :core:data :core:notifications :feature:now :feature:widget :feature:event :feature:plan`, danach `:feature:schedule :app`. Ohne neue Bilder.
- [ ] **Step 6: Commit.** `refactor: keep what counts as planned in one place`

### Task 4: Texte zum Losgehen nach `:core:ui`

**Files:**
- Modify: `core/ui/src/main/kotlin/app/taktfahrplan/core/ui/TimeFormat.kt`, `strings.xml` in allen sieben Sprachen von `:core:ui`, `:core:notifications`, `:feature:widget` und `:feature:now`, `LeaveNotification.kt:144`, `WidgetScreen.kt:409` und `:524`, `NextCard.kt:69`
- Test: `core/ui/src/test/kotlin/app/taktfahrplan/core/ui/FormatTest.kt`

**Interfaces:**
- Produces:
  - `public fun Context.leaveAtText(time: Instant, isEstimate: Boolean): String`
  - `public fun Context.startsAtText(time: Instant): String`
  - Strings `leave_at`, `leave_at_about`, `starts_at`, `nothing_left` in `:core:ui`

- [ ] **Step 1: Roter Test** `leaveAtText_sureOrEstimate_isAWholeSentence` in `FormatTest` mit 14:20 in Berlin. Erwartet auf Englisch `Leave at 14:20`, `Leave at about 14:20` und `Starts at 14:20`.
- [ ] **Step 2: Rot sehen.** `./gradlew :core:ui:testDebugUnitTest --tests '*FormatTest*'`. Erwartet: kompiliert nicht.
- [ ] **Step 3: Strings verschieben.** Die Texte sind in Widget und Erinnerung gleich. Für `nothing_left` gilt der Text des Widgets, also `Vandaag staat niets meer gepland.` und `Dziś nic więcej w planie.` Die alten Einträge `reminder_leave_at`, `reminder_leave_at_about`, `reminder_starts_at`, `widget_leave_at`, `widget_leave_at_about`, `widget_starts_at`, `widget_nothing_left` und `nothing_left` in `:feature:now` entfallen überall.
- [ ] **Step 4: Aufrufe umstellen.** Das Widget nimmt denselben Context wie sein `stringResource`. `reminder_leave_now_starts_at`, die Labels mit Längenlimit und `widget_running_since` bleiben, wo sie sind.
- [ ] **Step 5: Gate** für `:core:ui :core:notifications :feature:widget :feature:now :app`. Bilder dürfen sich nur bei `nothing_left` auf Niederländisch und Polnisch ändern.
- [ ] **Step 6: Commit.** `refactor: keep the texts for leaving in one place`

### Task 5: Eigene Regeln einhalten

**Files:**
- Create: `core/designsystem/src/main/kotlin/app/taktfahrplan/core/designsystem/CitizenColors.kt`, `core/ui/src/main/kotlin/app/taktfahrplan/core/ui/BackButton.kt`
- Modify: `LoadingCitizen.kt`, `MediaFeed.kt:63`, `DataContainer.android.kt:49`, `BackgroundSync.kt:20`, `MediaSync.kt:18`, `EventScreen.kt:210`, `SettingsScreen.kt:145`, `LicensesScreen.kt:37`, `ImportScreen.kt:87`, `ImportSourceScreen.kt:53`, `strings.xml` in allen sieben Sprachen
- Test: `MediaFeedTest.kt`, `DataContainerTest.kt`, sonst bestehende Tests und Bilder

**Interfaces:**
- Produces:
  - `public object CitizenColors` mit `Green` 0xFF75B54B, `Turquoise` 0xFF13AEA3, `Pink` 0xFFEB5D9D, `Orange` 0xFFF28931 und `Night` 0xFF031202
  - `@Composable public fun BackButton(onBack: () -> Unit)` mit `dropUnlessResumed` und dem String `back` in `:core:ui`
  - `internal val streamsCurrentFor: Duration` in `MediaSync.kt`

- [ ] **Step 1: Farben verschieben.** Der Kommentar zur Herkunft (Style Guide, CC0) zieht mit um.
- [ ] **Step 2: Default der Uhr entfernen.** `DataContainer` gibt seine `clock` weiter, die Tests eine `FakeClock`.
- [ ] **Step 3: `streamsCurrentFor` in `BackgroundSync.kt` löschen** und die Konstante aus `MediaSync.kt` nehmen.
- [ ] **Step 4: Zurück-Button ersetzen.** `event_back`, `settings_back` und `import_back` entfallen. Das Kreuz der Merkliste bleibt, es heisst anders.
- [ ] **Step 5: Keine Reste.** `grep -rn 'Color(0x' --include=*.kt core feature app/src | grep -v 'Test\|core/designsystem'` und `grep -rn 'Clock.System' core/data/src/commonMain`. Erwartet: beim ersten kein Treffer, beim zweiten nur `ScreenClock.kt`.
- [ ] **Step 6: Gate** für `:core:designsystem :core:ui :core:data :feature:event :feature:settings :feature:plan`, danach `:feature:schedule :app`. Kein Bild ändert sich.
- [ ] **Step 7: Commit.** `refactor: follow our own rules for colours, clocks and the back button`

### Task 6: Der laufende Zoom als ein Wert

**Files:**
- Modify: `feature/schedule/src/main/kotlin/app/taktfahrplan/feature/schedule/calendar/CalendarZoomState.kt`
- Test: `CalendarZoomStateTest.kt`

**Interfaces:**
- Produces: `private data class ZoomRun(val anchor: Anchor, val target: ZoomLevel, val shift: Float)` und `private var zoomRun: ZoomRun?`. `motion` und alles Öffentliche bleiben gleich.

- [ ] **Step 1: Verhalten festhalten.** `filter_afterAZoom_keepsTheLeftColumn`: auf `Titles` zoomen, zu einer anderen Halle scrollen, dann Filter ändern. Die Halle am linken Rand bleibt dieselbe. Der Test ist schon vor dem Umbau grün.
- [ ] **Step 2: Umstellen.** `zoomAnchor`, `zoomShift` und `zoomTarget` durch `zoomRun` ersetzen. Gesetzt wird er in `animateTo`, auf `null` überall dort, wo `motion` auf `None` geht. `holdSameColumn`, `scrubTo` und `continueFrom` fragen nur noch `zoomRun`.
- [ ] **Step 3: `shift` gespeichert lassen.** Er wird nur am Anfang und in `holdSameColumn` berechnet. Bei jedem Frame berechnet würde er wackeln, während sich eine Halle faltet, weil sich `totalColumns` ändert.
- [ ] **Step 4: Gate.** `./gradlew :feature:schedule:check :app:check --max-workers=2`. Alle bestehenden Tests in `CalendarZoomStateTest`, `CalendarPaneTest` und `CalendarRouteTest` bleiben unverändert grün, und kein Bild ändert sich.
- [ ] **Step 5: Commit.** `refactor(schedule): keep the running zoom in one value`
- [ ] **Step 6: Auf einem echten Phone prüfen**, bevor es in eine Release geht: Zoom unterbrechen, beim Zoomen auf «Jetzt» tippen, beim Zoomen den Tag wechseln.

### Task 7: Regeln von agent-buenzli einschalten

Teil 1 direkt nach Task 5, Teil 2 vor dem nächsten grösseren Feature.

**Files:**
- Create: `structure-test/build.gradle.kts`, `structure-test/src/test/kotlin/app/taktfahrplan/StructureTest.kt`, `buenzli.toml`, `.claude/rules/`
- Modify: `settings.gradle.kts`, `AGENTS.md` (Gate), die Aufteilung der Tests in `.github/workflows/`, Dateien mit Treffern

**Teil 1, Strukturtest**

- [ ] **Step 1: Neuste Version der Vorlage holen**, `stacks/android/templates/StructureTest.kt` aus `Che4ter/agent-buenzli`, und die Anleitung unter «Structure test» in `stacks/android/README.md` lesen. Eigenes Modul `:structure-test`, das bei jedem Lauf neu prüft. JUnit kommt aus `libs.versions.toml`.
- [ ] **Step 2: Zeilen auswählen.** Globs für Produktivcode als `**/src/{main,*Main}/**.kt`, damit auch die KMP-Module erfasst sind. Nur Zeilen nehmen, zu denen es bei uns Code gibt.
- [ ] **Step 3: Treffer sichten.** Bekannte Ausnahmen bekommen `@Suppress("<id>") // reason: <why>`:
  - `NoDestructiveMigrationInMain` in `ScheduleDatabase.kt`, dort liegt nur der Cache des Feeds
  - `LazyItemsHaveKey` in `LicensesScreen.kt` und `StateInWhileSubscribed` in `LicensesViewModel.kt`, die Liste ist fix
  - `NoRawAnimationSpecInUi` in `LoadingCitizen.kt` für die Endlosschleife und in `ScreenMotion.kt` für die Übergänge
  - `NoSleepInTests` in `StorageFailureAtStartTest.kt`, die Schleife wartet auf eine Bedingung
  - `BackgroundFailures.kt` steht bei `NoDirectAndroidLog` unter `owners`, `ScreenClock.kt` ebenso bei der Uhr
- [ ] **Step 4: Beweisen, dass er greift.** Eine rohe Farbe in `:feature:now` und einen Import von `okhttp3` in `:feature:schedule` einbauen, beide Male rot sehen und zurücknehmen.
- [ ] **Step 5: Ins Gate.** `:structure-test:test` in `AGENTS.md` und in den Release-Workflow aufnehmen. Gate mit `:app:check`.
- [ ] **Step 6: Commit.** `test: check the structure of the code`

**Teil 2, Regeldateien für Claude**

- [ ] **Step 7: Module wählen.** Stack `android` mit `di-manual`, `kmp`, `navigation3`, `room`, `background-work` und `screenshots-roborazzi`. `buenzli fetch-rules --init` schreibt `buenzli.toml`, danach erzeugt `buenzli fetch-rules` die Dateien in `.claude/rules`.
- [ ] **Step 8: Widersprüche auflösen.** Die Regeln gegen `AGENTS.md` und das Design lesen. Wo sie sich widersprechen, gilt `AGENTS.md`, und die Abweichung steht in `buenzli.toml`.
- [ ] **Step 9: Kosten messen.** Grösse der Dateien, die für einen Screen, ein Repository und einen Test geladen werden. Kommt ein Screen über 40 KB, fallen Module weg.
- [ ] **Step 10: Commit.** `docs: add the rules for agents`
