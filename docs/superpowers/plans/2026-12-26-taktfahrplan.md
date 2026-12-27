> **Status (2026-12-26):** current — building

# Taktfahrplan Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Installierbare Android-App für den 40C3 mit Programm, Tagesplan, Spontansuche, Erinnerungen, Ortung und AppFunctions.

**Architecture:** Mehrere Gradle-Module nach Googles Modularisierung, ein Modul pro Feature. Offline-first mit Repositories in `:core:data`, reine Logik in `:core:model`, unidirektionaler Datenfluss mit einem `UiState` pro Screen.

**Tech Stack:** Kotlin 2.5.0, AGP 9.5.3, Gradle 9.9.4, KSP 2.3.16, Compose BOM 2026.12.00 (Material 3 1.5.0), Navigation 3 1.2.2, Lifecycle 2.11.1, Activity 1.13.1, Room 3 3.0.3, DataStore 1.3.0, WorkManager 2.12.0, Core 1.20.0, OkHttp 5.5.1, kotlinx-serialization 1.13.0, Coroutines 1.11.0, AppFunctions 1.0.0, Adaptive Navigation 3 1.3.0, sqlite-bundled 2.7.1, Robolectric 4.18.1, Roborazzi 1.84.0, Turbine 1.2.1, JUnit 4.13.2

**Spec:** docs/superpowers/specs/2026-12-26-taktfahrplan-design.md

**Ausführung:** Subagent-driven, ein frischer Subagent pro Task und danach ein Review.

## Global Constraints

- minSdk 34, compileSdk 37.1, targetSdk 37, JDK 21, applicationId `app.taktfahrplan`
- Regeln: `agent-buenzli` für Android, vor dem ersten Edit eines Bereichs laden. Bei unklaren APIs zuerst `android docs search`.
- Versionen nur in `gradle/libs.versions.toml`, alle am 26.12. auf Google Maven und Maven Central als stabil geprüft. Keine Alpha- oder RC-Versionen.
- `allWarningsAsErrors`, Lint `warningsAsErrors`, `explicitApi()` in `:core:*`
- Kein Feature hängt von einem anderen Feature ab. DAOs, Entities und DTOs sind `internal`.
- Jeder sichtbare Text liegt in `values` (Englisch) und `values-de` (Hochdeutsch, ss, «»). Keine Doppelpunkte oder Gedankenstriche als Satztrenner.
- Zeiten als `kotlin.time.Instant`, Kongresszeit immer in Europe/Berlin, die Uhr wird per Konstruktor übergeben
- Neue Screens werden im selben Task in `app/.../navigation/AppNavigation.kt` und `AppContainer.kt` verdrahtet
- Nur Theme-Rollen, keine rohen Farben ausserhalb von `:core:designsystem`. Eckenradius 4 dp im Kalender, höchstens 8 dp für Karten, 12 dp für Sheets.
- Touch-Ziele mindestens 48 dp, Animationen aus dem `motionScheme`, Reduced Motion beachten
- Tests mit Fakes statt Mocks, Namen als `unit_state_result`, keine echten Wartezeiten
- Keine Logs mit Titeln, Standort oder Plan. Netzwerkanfragen tragen nur den User-Agent `Taktfahrplan/<version>`.
- Gate vor jedem Commit: `./gradlew check` mit `BUILD SUCCESSFUL`

## Review Focus

1. Ein geplantes Event verschwindet aus dem Feed oder wechselt den Raum. Erwartet: Es bleibt sichtbar und ist markiert. (Task 4, Test `sync_plannedSessionRemoved_staysAsCancelled`)
2. Erster Start ohne Netz. Erwartet: klare Meldung mit «Nochmals versuchen», kein leerer Kalender. (Task 6, `uiState_noCacheAndOffline_showsRetry`)
3. Events nach Mitternacht. Erwartet: 01:30 am 28.12. gehört zu Tag 1. (Task 2, `dayOf_halfPastOneAtNight_belongsToPreviousDay`)
4. Schrift auf 200%. Erwartet: Knöpfe und Titel bleiben bedienbar, nichts überlappt. (Task 6, Roborazzi `scheduleScreen_fontScale200`)
5. Unbekannte Werte im Feed, etwa neuer Track oder fehlender Raum. Erwartet: Event erscheint trotzdem. (Task 3, `parse_unknownTrackAndMissingRoom_keepsSession`)

---

## Meilenstein 1: Programm als Liste (APK 0.1)

### Task 1: Projekt, Build-Logik und Signatur

Model tier: strongest, hier entscheidet sich, ob die Modulkette und die Testumgebung tragen.

**Files:** Create `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, `gradlew`, `build-logic/convention/` (Plugins `taktfahrplan.android.app`, `taktfahrplan.android.library`, `taktfahrplan.android.feature`, `taktfahrplan.kmp.library`), `core/{model,data,testing}/build.gradle.kts`, `app/` mit `TaktfahrplanApplication`, `MainActivity`, Launcher-Icon und beiden Sprachen, `README.md`, `AGENTS.md`, `.gitignore`

**Interfaces:**
- Produces: Convention Plugins für alle weiteren Module, `./gradlew check` als Gate, signiertes `./gradlew :app:assembleRelease`

- [ ] Wrapper mit `distributionSha256Sum`, Katalog mit den Versionen aus dem Tech Stack, `RepositoriesMode.FAIL_ON_PROJECT_REPOS`
- [ ] Convention Plugins mit den Global Constraints. `taktfahrplan.kmp.library` nutzt `com.android.kotlin.multiplatform.library` mit Targets android und jvm
- [ ] Kette beweisen: je ein minimaler Typ in `:core:model`, `:core:data`, `:core:testing`, jvmTest in `:core:data` öffnet eine Room-3-Datenbank in-memory mit `BundledSQLiteDriver` (`probe_insertAndRead_returnsRow`). Die Probe wird in Task 4 ersetzt.
- [ ] Test `mainActivity_launch_showsAppName` mit Robolectric und Test-`Application`, dazu ein Roborazzi-Bild. Robolectric 4.18.1 hat ein Image für Android 17, also `sdk = 37` versuchen und das Ergebnis im Report festhalten
- [ ] Signatur: Keystore nach `/home/user/taktfahrplan-keys/` erzeugen, Zugangsdaten nur dort in `keystore.properties`. Der Pfad kommt über die Gradle-Property `taktfahrplan.keystore.properties`. Fehlt sie, bricht nur `assembleRelease` mit klarer Meldung ab. Nichts davon committen oder in Logs ausgeben.
- [ ] R8 im Release aktiv, `versionCode` aus einer Stelle
- [ ] Run `./gradlew check :app:assembleRelease`, Expected `BUILD SUCCESSFUL`, `apksigner verify --print-certs` ohne Fehler
- [ ] Commit `build: project skeleton with signed release`

### Task 2: Modell und Kongresstag

Model tier: mid, reine Logik.

**Files:** Create `core/model/src/commonMain/kotlin/app/taktfahrplan/core/model/{Session,Room,Plan,Settings,Sync,WalkingTimes,CongressDay,RepeatKey}.kt`, Tests daneben unter `src/commonTest`

**Interfaces:**
- Produces:
  - `SessionId(value: String)`, `RoomId(value: String)` als Value Classes
  - `enum SessionKind { MainStage, Workshop, SelfOrganized, Community, Tour }`
  - `enum Track { Security, Hardware, Science, Society, Community, Art, Entertainment }`
  - `data class Session(id, title, speakers: List<String>, start: Instant, end: Instant, roomId: RoomId?, locationText: String?, kind, track: Track?, languages: List<String>, interpretation: List<String>, abstract: LocalizedText, description: LocalizedText, recordingPlanned: Boolean, hubUrl: String, repeatKey: String, cancelled: Boolean)`
  - `data class LocalizedText(de: String?, en: String?)` mit `fun resolve(language: String): String?`, fällt auf die andere Sprache zurück
  - `enum Hall { A1, A4, A4Upper, B1, B2, B3, B4, B7, FoyerEast, Entrance, Unknown }`, das sind alle Hallen in den Raumdaten
  - `data class Room(id, name, hall: Hall, point: MapPoint?)`, `data class MapPoint(level: Int, x: Double, y: Double)`
  - `class MeasuredWalks(minutes: Map<RoomId, Map<RoomId, Int>>, halls: Map<RoomId, Hall>)` mit `fun among(rooms: Collection<Room>): WalkingTimes`, nur damit gibt es Gehzeiten
  - `class WalkingTimes` mit `fun between(from: RoomId?, to: RoomId?): WalkingTime?` und `minutes(from, to): Int?`, unbekannt ergibt `null`, für neue Räume eine Schätzung nach Halle
  - `enum CongressDay { Day1, Day2, Day3, Day4 }`, `fun congressDayOf(instant: Instant): CongressDay?`
  - `sealed interface PlanItem` mit `Picked(session, state: PickState)` und `Own(id: Long, title, start, end)`, `enum PickState { Going, Maybe, WatchLater }`
  - `fun repeatKeyOf(id: SessionId, kind: SessionKind, title: String): String`, im Hauptprogramm die ID
  - `data class PlannedSession(id: SessionId, state: PickState, title: String, start: Instant, end: Instant, place: String?)`
  - `data class Plan(picks: Map<SessionId, PlannedSession>, own: List<PlanItem.Own>, dismissed: Set<String>)`
  - `data class PlanSuggestion(keep: Set<SessionId>, watchLater: Set<SessionId>, drop: Set<SessionId>)`
  - `data class Settings(colorMode: ColorMode, reminders: Boolean, positioning: Boolean, assistant: Boolean)`, `enum ColorMode { Kind, Track }`
  - `data class SyncState(lastSuccess: Instant?, running: Boolean, error: SyncError?)`, `enum SyncError { Offline, Server, Format }`, `sealed interface SyncResult { Updated; Unchanged; Failed(error) }`

- [ ] Tests schreiben:
  - `dayOf_halfPastOneAtNight_belongsToPreviousDay`: 2026-12-28T01:30+01:00 ergibt `Day1`
  - `dayOf_sixInTheMorning_startsNewDay`: 2026-12-28T06:00+01:00 ergibt `Day2`
  - `dayOf_outsideCongress_isNull`: 2026-12-31T12:00+01:00 ergibt `null`
  - `repeatKey_dayMarkerAndNumber_areIgnored`: «Glory Nails (Day 1)» und «Glory Nails #2» ergeben denselben Schlüssel
  - `repeatKey_mainStageDays_differ`: «Lightning Talks – Tag 2» und «Lightning Talks – Tag 3»
  - `localizedText_missingLanguage_fallsBack`
  - `walking_unknownRoom_isNull`
- [ ] Fehlschlagen sehen, implementieren, `./gradlew :core:model:test` grün
- [ ] Commit `feat(model): sessions, plan and congress day`

### Task 3: Feed laden und übersetzen

Model tier: mid, Review auf strongest wegen Dateiformat.

**Files:** Create `core/data/src/commonMain/...` mit `network/ScheduleFeed.kt`, `network/dto/`, `network/SessionMapper.kt`, `RoomPlaces.kt`, Resource `room-places.json`, Test-Resource `feed-2026-12-26.json` in `:core:data`, Resource `sessions-2026-12-26.json` in `:core:testing`, `tools/make_fixture.py`, `tools/make_room_places.py`

**Interfaces:**
- Consumes: Typen aus Task 2
- Produces: `internal class ScheduleFeed(client: OkHttpClient, url: HttpUrl)` mit `suspend fun fetch(etag: String?): FeedResult`, `sealed interface FeedResult { Fresh(sessions, rooms, etag); NotModified; Failed(cause: FeedError) }`

- [ ] Fixture aus dem echten Feed vom 26.12. erzeugen, Beschreibungen auf 200 Zeichen gekürzt
- [ ] `room-places.json` aus den lokalen Quellen erzeugen, pro Raum-GUID Halle, Punkt und Laufminuten. Vorlage für Zuordnung und Berechnung ist `build_mock.py` (Pfad im Dispatch).
- [ ] `:core:testing` bietet `fun congressSessions(): List<Session>` und `fun congressRooms(): Map<RoomId, Room>` an, gelesen aus einer eingecheckten, bereits übersetzten `sessions-2026-12-26.json`. So testen `:core:model` und Features mit echten Daten, ohne DTOs zu sehen. Der Test `mapper_realFeed_equalsSharedFixture` in `:core:data` hält beide gleich.
- [ ] Tests schreiben:
  - `parse_realFeed_hasExpectedCounts`: 1135 Events, davon 205 Hauptprogramm, 433 Workshops, 241 Self-organized, 215 Community, 41 Touren, 55 Räume
  - `parse_mainStage_recordingFlag`: 12 von 205 ohne geplante Aufzeichnung
  - `parse_unknownTrackAndMissingRoom_keepsSession`
  - `parse_sessionWithoutLanguageOrPlace_keepsSession`: 43 ohne Sprache, 72 ohne Raum und Ort
  - `roomPlaces_mainStages_haveCorrectHalls`: access A4, distribute B7, fork B7, inspect B4, modify A4Upper
  - `roomPlaces_unknownRoom_isUnknownHall`
  - `fetch_sameEtag_isNotModified` (MockWebServer, 304)
  - `fetch_serverError_isFailed` (500) und `fetch_brokenJson_isFailed`
- [ ] Fehlschlagen sehen, implementieren mit `ignoreUnknownKeys` und den Art-Regeln der Spec, Tests grün
- [ ] Commit `feat(data): schedule feed`

### Task 4: Speicher, Sync und Plan-Repository

Model tier: strongest, Speichern und Zusammenführen.

**Files:** Create `core/data/.../db/{ScheduleDatabase,PlanDatabase}.kt` mit DAOs, `OfflineFirstScheduleRepository.kt`, `LocalPlanRepository.kt`, `DataStoreSettingsRepository.kt`, `DataContainer.kt`, `schemas/`, Fakes in `:core:testing`

**Interfaces:**
- Consumes: `ScheduleFeed` aus Task 3
- Produces:
  - `interface ScheduleRepository { val sessions: Flow<List<Session>>; val rooms: Flow<Map<RoomId, Room>>; val syncState: Flow<SyncState>; fun session(id: SessionId): Flow<Session?>; suspend fun sync(): SyncResult }`
  - `interface PlanRepository { val plan: Flow<Plan>; suspend fun change(known: Collection<PlannedSession> = emptyList(), next: (PlanDecisions) -> PlanDecisions): PlanChange }`, eine Transaktion pro Änderung
  - `data class PlanDecisions(picks: Map<SessionId, PickState>, own: List<PlanItem.Own>, dismissed: Set<String>)` und `data class PlanChange(before: Plan, after: Plan)`, aus dem `PlanRepository.undo(change)` die Änderung zurücknimmt
  - `class ScheduleSync(repository, scope, clock)` mit `fun start()`, einmal von der Application gestartet
  - `class DataContainer` gibt die Repositories, `MeasuredWalks` und `ScheduleSync` heraus
  - `interface SettingsRepository { val settings: Flow<Settings>; suspend fun update(transform: (Settings) -> Settings) }`

- [ ] Tests schreiben, Room in-memory mit `BundledSQLiteDriver` als jvmTest:
  - `sync_plannedSessionRemoved_staysAsCancelled`
  - `sync_failure_keepsLastSessions`
  - `start_cacheOlderThanFifteenMinutes_syncs` und `start_freshCache_doesNotSync`
  - `plannedSession_cacheEmpty_keepsTitleTimeAndPlace`
  - `sync_scheduleCacheRebuilt_planUntouched`
  - `dismiss_repeatedSession_hidesAllRepeatsExceptPicked`
  - `restore_afterApply_returnsPreviousPlan`
  - `container_repositories_areSingletons`
- [ ] Fehlschlagen sehen, implementieren, Schema-JSON exportieren, Tests grün
- [ ] Commit `feat(data): offline-first repositories`

### Task 5: Designsystem und Navigation

Model tier: mid.

**Files:** Create `core/designsystem/.../{TaktfahrplanTheme,CategoryColors,Shapes,Icons}.kt`, `core/ui/.../{SessionRow,SessionColors,TimeFormat,PlaceText}.kt`, `app/.../navigation/{Keys,AppNavigation}.kt`, `app/.../AppContainer.kt`

**Interfaces:**
- Produces:
  - `@Composable fun TaktfahrplanTheme(content: @Composable () -> Unit)`
  - `@Composable fun sessionColors(session: Session, mode: ColorMode): SessionColors`
  - `@Composable fun SessionRow(state: SessionRowState, onClick: () -> Unit, onPick: () -> Unit)`
  - Keys `ScheduleKey`, `PlanKey`, `NowKey`, `EventKey(sessionId)`, `ShortlistKey(day)`, `SettingsKey`, alle `@Serializable`

- [ ] Tests schreiben: `sessionColors_everyKindAndTrack_meetContrast` (Text mindestens 4.5:1, hell und dunkel), `navigation_topLevelSwitch_keepsBackStack`, Roborazzi für `SessionRow` hell, dunkel und 200%
- [ ] Fehlschlagen sehen, implementieren mit `NavigationSuiteScaffold` um `NavDisplay`, Werte aus dem Mockup, Listen-Detail-Szene mit `adaptive-navigation3` ab Medium, Tests grün
- [ ] Commit `feat(ui): expressive theme and navigation`

### Task 6: Programm als Liste mit Filter

Model tier: mid.
Flow: Programm sichten (trace: scheduleViewModel_pickInList_updatesPlan; query-count: none: Listen kommen aus einem einzigen Flow)

**Files:** Create `core/model/.../ScheduleFilter.kt`, `feature/schedule/.../{ScheduleViewModel,ScheduleUiState,ScheduleRoute,ScheduleScreen,ScheduleListPane,FilterSheet}.kt`

**Interfaces:**
- Consumes: Task 4 und 5
- Produces:
  - `data class ScheduleFilter(kinds, tracks, languages, halls, startFrom: LocalTime?, startUntil: LocalTime?, onlyWithoutRecording, onlyFittingPlan, showDismissed, query)` mit `fun List<Session>.filteredBy(filter, plan, rooms): List<Session>`
  - `sealed interface ScheduleUiState { Loading; Offline; Content(day, listGroups, counts, filter, colorMode, sync) }`, Task 9 ergänzt Layout und Zoom

- [ ] Tests schreiben:
  - `filter_trackAndKind_combineAsUnion`: Track Security plus Workshops zeigt beides
  - `filter_fittingPlan_hidesOnlyOverlapsWithGoing`
  - `filter_query_ignoresDismissed`: Suche findet auch Aussortiertes
  - `filter_windowAcrossMidnight_keepsNightSessions`: 22:00 bis 02:00 enthält ein Event um 01:30
  - `filter_language_keepsSessionsWithoutLanguage`: unbekannte Sprache erscheint und ist als solche erkennbar
  - `scheduleViewModel_pickInList_updatesPlan`
  - `uiState_noCacheAndOffline_showsRetry`
  - `savedState_afterProcessDeath_restoresDayAndFilter`
  - Roborazzi `scheduleScreen_list`, `scheduleScreen_expandedWidth`, `scheduleScreen_fontScale200`, je hell und dunkel mit ATF
- [ ] Fehlschlagen sehen, implementieren: Tage als Tabs, gebündelte Startzeiten, Suche, Filter-Sheet mit Trefferzahl, Sprung zu «Jetzt», Merken mit Rückgängig
- [ ] Tests grün, Commit `feat(schedule): list and filters`

### Task 7: Event-Detail und APK 0.1

Model tier: cheap, klarer Screen.
Flow: Event ansehen (trace: eventViewModel_setWatchLater_updatesPlan; query-count: none: ein einzelnes Event)

**Files:** Create `feature/event/.../{EventViewModel,EventUiState,EventRoute,EventScreen}.kt`

**Interfaces:**
- Consumes: `ScheduleRepository.session`, `PickEditor`
- Produces: `EventRoute(viewModel, onOpenSession: (SessionId) -> Unit)`, ab Medium neben der Liste

- [ ] Tests schreiben: `eventViewModel_setWatchLater_updatesPlan`, `uiState_notRecorded_hidesWatchLater`, `uiState_repeats_listsOnlyFuture`, `uiState_unknownId_showsNotFound`, Roborazzi hell, dunkel, 200%
- [ ] Fehlschlagen sehen, implementieren, Tests grün, Commit `feat(event): detail`
- [ ] Vorläufiges «Mein Tag» als einfache Liste der gemerkten Events in `feature/plan`, Test `planViewModel_picks_areSortedByStart`. Task 11 baut es aus.
- [ ] `./gradlew check :app:assembleRelease`, APK 0.1 übergeben

---

## Meilenstein 2: Kalender (APK 0.2)

### Task 8: Kalender-Layout

Model tier: strongest, Kern der App.

**Files:** Create `core/model/.../CalendarLayout.kt`

**Interfaces:**
- Produces:
  - `fun layoutCalendar(sessions: List<Session>, rooms: Map<RoomId, Room>, expanded: Set<Hall>): CalendarLayout`
  - `CalendarLayout(columns: Int, groups: List<HallGroup>)`, `HallGroup` ist `Expanded(hall, rooms: List<RoomLanes>)` oder `Collapsed(hall, roomCount, hours: List<HourCell>)`

- [ ] Tests schreiben, alle gegen `congressSessions()` in `core/data` jvmTest:
  - `layout_eachDay_collapsesToExpectedColumns`: 15, 16, 17 und 14 Spalten für Tag 1 bis 4
  - `layout_allExpanded_matchesLaneCount`: 60, 86, 72 und 38 Spuren
  - `layout_overlapInSameRoom_usesSeparateLanes`
  - `layout_fewSessionsAfterFilter_staysExpanded`
  - `layout_sessionWithoutRoom_landsInNoRoomColumn`
- [ ] Fehlschlagen sehen, implementieren, Tests grün
- [ ] Commit `feat(model): calendar layout`

### Task 9: Programm als Kalender (APK 0.2)

Model tier: strongest, eigenes Layout mit Gesten.

**Files:** Create `feature/schedule/.../calendar/{CalendarPane,CalendarZoomState,TimeScrubber}.kt`, Modify `ScheduleViewModel.kt`, `ScheduleUiState.kt`, `ScheduleScreen.kt`

**Interfaces:**
- Consumes: Task 6 und 8
- Produces: `class CalendarZoomState` mit `zoomBy(factor: Float, focus: Offset)`, `suspend fun animateTo(level: ZoomLevel, focus: Offset)`, `enum ZoomLevel { Overview, Titles, Details }`. `Content` erhält `layout: CalendarLayout` und `zoom: ZoomLevel`

- [ ] Tests schreiben:
  - `scheduleViewModel_expandHall_showsItsRooms`
  - `zoom_byFactor_keepsFocusTimeAndRoom`: Zeit und Spalte unter dem Fokus bleiben gleich
  - `zoom_belowOverview_isClamped`
  - `savedState_afterProcessDeath_restoresZoomAndHalls`
  - Roborazzi `calendar_overview`, `calendar_titles`, `calendar_details`, `calendar_fontScale200`, je hell und dunkel mit ATF
- [ ] Fehlschlagen sehen
- [ ] Kalender als Lazy Layout umsetzen, nur sichtbare Blöcke zusammensetzen, Kopfzeile und Zeitspalte fixiert
- [ ] Pinch, Zoom-Knöpfe, Zeitleiste, «Jetzt»-Linie, lang drücken für «Dabei» mit Rückgängig, Wechsel Art und Track
- [ ] Screenshots neben das Mockup legen, Abweichungen beheben, Tests grün
- [ ] APK 0.2 übergeben, Commit `feat(schedule): calendar`

---

## Meilenstein 3: Mein Tag (APK 0.3)

### Task 10: Konflikte, Lücken und Laufwege

Model tier: strongest, Algorithmus.

**Files:** Create `core/model/.../{PlanTimeline,SuggestPlan}.kt`

**Interfaces:**
- Produces:
  - `fun buildTimeline(items: List<PlanItem>, candidates: List<Session>, walking: WalkingTimes, now: Instant?): List<TimelineEntry>` mit `Single`, `Conflict`, `Walk(minutes, tooShort)`, `Gap(from, until, fitting: List<SessionId>)`
  - `fun suggest(conflict: List<PlanItem>, hasLaterRepeat: (Session) -> Boolean): PlanSuggestion`

- [ ] Tests schreiben:
  - `suggest_chainOfThree_keepsBothEnds`: A 15:40 bis 16:20, B 16:10 bis 16:50, C 16:30 bis 17:50 behält A und C
  - `suggest_recordedAgainstUnrecorded_keepsUnrecorded`, B landet in `watchLater`
  - `suggest_ownEntry_isNeverDropped`
  - `timeline_gapShorterThanWalk_isMarked`
  - `timeline_gapCandidates_respectWalkingBothWays`
- [ ] Fehlschlagen sehen, implementieren (gewichtete Intervallauswahl), Tests grün
- [ ] Commit `feat(model): timeline and conflict suggestions`

### Task 11: Mein Tag und Vorsortieren

Model tier: mid.
Flow: Tag planen (trace: planViewModel_applySuggestion_resolvesConflict; query-count: none: Zeitachse kommt aus einem Flow)
Flow: Vorsortieren (trace: shortlistViewModel_no_hidesRepeats; query-count: none: Stapel liegt im Speicher)

**Files:** Create oder erweitern `feature/plan/.../{PlanViewModel,PlanUiState,PlanRoute,PlanScreen}.kt`, `shortlist/{ShortlistViewModel,ShortlistUiState,ShortlistRoute,ShortlistScreen}.kt`

**Interfaces:**
- Consumes: Task 4 und 10
- Produces: `PlanRoute`, `ShortlistRoute`

- [ ] Tests schreiben: `planViewModel_applySuggestion_resolvesConflict`, `planViewModel_undo_restoresPlan`, `shortlistViewModel_no_hidesRepeats`, `shortlistViewModel_undo_bringsCardBack`, `shortlistViewModel_filterByTrack_countsOnlyTrack`, Roborazzi für beide Screens hell, dunkel, 200%
- [ ] Fehlschlagen sehen, implementieren (Wischen und Knöpfe, eigene Einträge, Nachschau-Liste), Tests grün
- [ ] Commit `feat(plan): my day and shortlist`

### Task 12: Einstellungen und APK 0.3

Model tier: mid.
Flow: Einstellen (trace: settingsViewModel_changeLanguage_isPersisted; query-count: none: ein Datensatz)

**Files:** Create `feature/settings/.../{SettingsViewModel,SettingsUiState,SettingsRoute,SettingsScreen}.kt`, `app/src/main/res/xml/locales_config.xml`

**Interfaces:**
- Consumes: `SettingsRepository`
- Produces: `SettingsRoute`

- [ ] Tests schreiben: `settingsViewModel_changeLanguage_isPersisted`, `strings_everyLocale_hasAllKeys` (Lint `MissingTranslation` als Fehler)
- [ ] Tests schreiben: `settingsViewModel_changeColorMode_isPersisted`, `settingsViewModel_remindersOff_isPersisted`
- [ ] Per-App-Sprache
- [ ] Run `./gradlew check :app:assembleRelease`, Expected `BUILD SUCCESSFUL`, `apksigner verify` ohne Fehler
- [ ] APK 0.3 übergeben, Commit `feat(settings): language, colours and reminders`

---

## Meilenstein 4: Jetzt und Benachrichtigungen (APK 0.4)

### Task 13: Jetzt

Model tier: mid.
Flow: Spontan etwas finden (trace: nowViewModel_changeRoom_reordersResults; query-count: none: Filter im Speicher)

**Files:** Create `core/model/.../{Reachable,Position}.kt`, `core/data/.../LocalPositionRepository.kt`, `feature/now/.../{NowViewModel,NowUiState,NowRoute,NowScreen}.kt`

**Interfaces:**
- Produces:
  - `fun reachable(sessions, now: Instant, from: RoomId?, freeFor: Duration, plan: Plan, walking): ReachableSessions(startingSoon, stillWorthJoining)`
  - in `:core:data` `interface PositionRepository { val position: Flow<Position>; suspend fun update(measured: Position); suspend fun setRoom(id: RoomId) }`, `Position(roomId: RoomId?, source: Manual | Wifi, precisionMeters: Double?)`, vorerst nur mit manueller Wahl

- [ ] Tests schreiben: `reachable_tooFarAway_isExcluded`, `reachable_unrecorded_ranksFirst`, `nowViewModel_changeRoom_reordersResults`, `nowViewModel_minutePasses_updatesCountdown`, Roborazzi hell, dunkel, 200%
- [ ] Fehlschlagen sehen, implementieren, Tests grün, Commit `feat(now): next up and spontaneous search`

### Task 14: Loslaufen als Live Update

Model tier: strongest, Nebenläufigkeit und Systemverhalten.

**Files:** Create `core/notifications/.../{ReminderScheduler,ReminderReceiver,LeaveNotification,NotificationChannels}.kt`, Modify `app/src/main/AndroidManifest.xml`

**Interfaces:**
- Produces: `interface ReminderScheduler { suspend fun reschedule() }`, aufgerufen bei Änderungen an Plan, Programm und Position sowie nach Neustart

- [ ] Tests schreiben:
  - `schedule_goingWithTenMinuteWalk_showsTwentyFiveMinutesBefore`
  - `schedule_maybe_hasNoReminder`
  - `schedule_unknownWalk_remindsTenMinutesBefore`
  - `reschedule_sessionMoved_replacesAlarm`
  - `notification_api37_usesMetricStyle`, `notification_api36_requestsPromotion`, `notification_api34_isStandard`
  - `notification_promotionDisabledByUser_isStandard`
  - `bootCompleted_reschedulesAlarms`
  - `skipAction_removesNotificationAndPick`
  - `reminder_beforeShowing_refreshesSchedule`
  - `reminder_refreshFailsOrHangs_showsOnTime`
- [ ] Fehlschlagen sehen, implementieren mit `NotificationCompat.MetricStyle` und `setRequestPromotedOngoing`, Manifest-Einträge laut Spec, Berechtigung beim ersten «Dabei», Tests grün
- [ ] Commit `feat(notifications): leave-now live update`

### Task 15: Änderungen, Streams und Aufzeichnungen (APK 0.4)

Model tier: mid, Review auf strongest wegen Zusammenführen.

**Files:** Create `core/data/.../network/{StreamFeed,RecordingFeed}.kt`, `core/data/.../PlanChanges.kt`, `app/.../work/{ScheduleSyncWorker,RecordingWorker}.kt`, `core/notifications/.../{PlanChangeNotification,RecordingNotification}.kt`, Modify `feature/event/.../{EventViewModel,EventScreen}.kt`, `feature/plan/.../{PlanViewModel,PlanScreen}.kt`, `feature/now/.../NowScreen.kt`

**Interfaces:**
- Produces: `interface MediaRepository { fun media(id: SessionId): Flow<MediaState>; val recorded: Flow<Set<SessionId>>; suspend fun refresh() }`, `sealed interface MediaState { StreamFrom(start); Live(url); RecordingPending; Recorded(url); None }`, `fun planChanges(before, after, plan): List<PlanChange>`

- [ ] Tests schreiben: `planChanges_roomAndTime_reportsOnce`, `planChanges_unplannedSession_isSilent`, `media_duringSession_isLive`, `eventScreen_live_showsStreamButton`, `planScreen_watchLater_opensRecording`, `recordings_sameGuid_areLinked`, `recordingWorker_emptyWatchList_doesNotCallApi`, `recordingNotification_secondOnSameDay_isBundled`
- [ ] Fehlschlagen sehen, implementieren, Unique Work mit Netz-Constraint, Tests grün
- [ ] APK 0.4 übergeben, Commit `feat(media): streams, recordings and plan changes`

---

## Meilenstein 5: Ortung (APK 0.5)

### Task 16: c3nav-Client und nächster Raum

Model tier: strongest, unklarer externer Dienst.

**Files:** Create `core/positioning/.../{C3navClient,NearestRoom}.kt`

**Interfaces:**
- Produces: `suspend fun C3navClient.locate(peers: List<WifiPeer>): C3navResult`, `sealed interface C3navResult { Found(level: Int, x: Double, y: Double, precision: Double?); NotFound; Unavailable }`, `fun nearestRoom(point, rooms): RoomId?`

- [ ] Vorab eine einzelne Anfrage an den echten Dienst mit Gast-Key, Ergebnis im Commit festhalten
- [ ] Tests schreiben: `locate_sessionKeyExpired_fetchesNewKeyOnce`, `locate_serverError_isUnavailable`, `locate_nullLocation_isNotFound`, `nearestRoom_otherLevel_isIgnored`, `locate_noPeers_doesNotCallServer`
- [ ] Fehlschlagen sehen, implementieren, Tests grün, Commit `feat(positioning): c3nav client`

### Task 17: WLAN-Scan und Bedienung (APK 0.5)

Model tier: strongest, Berechtigungen und Hardware.

**Files:** Create `core/positioning/.../{WifiScanner,RttRanger,WifiLocator}.kt`, Modify `feature/now/.../NowScreen.kt`, `feature/settings/.../SettingsScreen.kt`

**Interfaces:**
- Consumes: Task 16 und `PositionRepository` aus Task 13
- Produces: `interface Locator { suspend fun locate(): LocateResult }`, im App-Container verdrahtet und als `suspend () -> LocateResult` an «Jetzt» übergeben, `LocateResult` liegt in `:core:model`

- [ ] Tests schreiben: `locate_disabledInSettings_neverScans`, `locate_permissionDenied_keepsManualRoom`, `locate_onlyApproximateLocation_showsHint`, `locate_systemLocationOff_showsHint`, `locate_serviceUnavailable_showsHintAndKeepsRoom`, `locate_scanThrottled_usesLastResults`, `locate_rttUnsupported_usesSignalOnly`
- [ ] Fehlschlagen sehen, implementieren, Erklärung vor der ersten Nutzung, kein Scan im Hintergrund, Tests grün
- [ ] APK 0.5 übergeben, Test vor Ort durch den User, Commit `feat(positioning): locate by wifi`

---

## Meilenstein 6: Gemini und Abschluss (APK 1.0)

### Task 18: AppFunctions

Model tier: strongest, neue API.

**Files:** Create `feature/assistant/.../{PlanFunctionService,FunctionModels}.kt`, Modify `app/src/main/AndroidManifest.xml`, `feature/settings/.../SettingsScreen.kt`

**Interfaces:**
- Produces: `suspend fun findSessions(query: String, day: Int?, startsAfter: String?): List<SessionSummary>`, `suspend fun getPlan(day: Int): List<SessionSummary>`, `suspend fun getNextSession(): SessionSummary?`, `suspend fun addToPlan(sessionId: String, maybe: Boolean): SessionSummary`

- [ ] Offiziellen Skill `appfunctions` und die Quality Guidelines laden
- [ ] Tests schreiben: `functions_default_areDisabled`, `findSessions_emptyQuery_throwsInvalidArgument`, `findSessions_manyHits_returnsAtMostTwenty`, `addToPlan_unknownId_throwsNotFound`, `addToPlan_twice_isIdempotent`
- [ ] Fehlschlagen sehen, implementieren mit `isEnabled = false` und Schalter in den Einstellungen, Tests grün
- [ ] Anleitung für die Connected Apps Preview in `docs/gemini.md`, mit den Voraussetzungen aus der Spec
- [ ] Commit `feat(assistant): app functions`

### Task 19: Abschluss (APK 1.0)

Model tier: strongest, Review über alles.

- [ ] Review über den ganzen Branch durch einen frischen Reviewer, Befunde beheben
- [ ] `./gradlew check :app:assembleRelease`, danach `android analyze` auf der Release-APK
- [ ] Prüfliste für das echte Gerät in `docs/device-checklist.md`: Pinch, Live Update, TalkBack, Ortung, Flugmodus
- [ ] APK 1.0 übergeben, Commit `chore: release 1.0`

## Danach, eigene Pläne

**Ab dem 31.12.:** [Aufräumen, Teil B](2026-12-27-aufraeumen.md#teil-b-ab-dem-3112) mit Task 3 bis 7. Doppelte Bedingungen nach `:core:model`, Texte zum Losgehen nach `:core:ui`, Farben, Uhr und Zurück-Button an je einen Ort, der laufende Zoom als ein Wert, dazu ein Strukturtest und die Regeldateien von agent-buenzli.

**Danach:** Plan als Datei exportieren und importieren, Suche mit on-device AI (ML Kit Embeddings, heute Alpha), Orte mit Karte und Navigation.

**Ideen, noch nichts entschieden:**
- Import aus dem Hub per iCal, Einführung beim ersten Start mit Hinweis auf den Import, Wege ohne Treppen
- F-Droid und Google Play. Für die gleiche Signatur wie auf GitHub verlangt F-Droid einen reproduzierbaren Build, ob unserer das ist, hat noch niemand geprüft.
- Langsame Tests kürzen: `NextUpWidgetScreenshotTest`, `NowRouteTest`, `ScheduleRouteTest`, `ScheduleMotionTest`

### Task 34: Widget (nach 1.0, vor den Orten)

**Ziel:** Auf dem Homescreen steht, wohin es als Nächstes geht und wann man los muss, ohne die App zu öffnen.

**Files:** Create Modul `:feature:widget` mit `NextUpWidget.kt`, `NextUpWidgetReceiver.kt`, `NextUpWidgetState.kt`, `res/xml/next_up_widget_info.xml`; Modify `app/build.gradle.kts`, `settings.gradle.kts`, `gradle/libs.versions.toml`

**Interfaces:**
- Consumes: `PlanRepository.plan`, `ScheduleRepository`, die Berechnung von «Jetzt» (nächster Termin, Losgehzeit) und die gemeinsame Funktion für Laufzeiten
- Produces: `fun nextUpWidgetState(now, plan, schedule, place): NextUpWidgetState`, ohne Android, damit sie als Unit Test läuft

**Entscheide:**
- Jetpack Glance, zum Zeitpunkt der Umsetzung die neuste stabile Version (heute 1.2.0). Aufbau nach den Canonical Layouts von Android, `SizeMode.Exact`.
- Drei Grössen. Klein zeigt den nächsten Termin mit Bühne und Losgehzeit, mittel die nächsten drei Termine, gross den restlichen Tag mit Lücken.
- Aktualisiert wird bei einer Änderung am Plan, nach jedem Sync und zum Zeitpunkt des nächsten Wechsels, zusammen mit dem Wecker der Erinnerungen. Kein Takt im Minutenabstand. Darum steht die Uhrzeit im Widget und kein Countdown.
- Farben folgen der Darstellung der App (hell, dunkel, System). Ein Tipp auf einen Termin öffnet das Event, einer auf den Rest öffnet «Jetzt».
- Leerer Plan, vor und nach dem Kongress und fehlende Daten haben je einen eigenen Text.

- [ ] Tests schreiben: `widgetState_nextGoing_showsLeavingTime`, `widgetState_emptyPlan_offersProgramme`, `widgetState_afterCongress_isQuiet`, `widgetState_overlap_showsTheOneToLeaveForFirst`, `widget_planChanged_isUpdated`, `widget_tapOnEvent_opensEvent`
- [ ] Fehlschlagen sehen, implementieren, Vorschau für die Widget-Auswahl, Texte de und en, Tests grün
- [ ] Commit `feat(widget): next up on the home screen`
