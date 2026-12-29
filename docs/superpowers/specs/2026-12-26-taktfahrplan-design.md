> **Status (2026-12-26):** current — draft
Spec review: fix-spec (2026-12-26, Befunde eingearbeitet, siehe «Review» am Schluss)

# Taktfahrplan, Android-App für den 40C3

**Ziel:** Überblick über 1135 Events auf einem Handy, und ein Tagesplan, der von grob über detailliert bis spontan trägt.

**Mockup (verbindlich für Aufbau und Bedienung):** https://claude.ai/artifact/TJgDt8bpPg6ACNNX5Ba3T2

## Entscheide

| Thema | Entscheid |
|---|---|
| Name, applicationId | «Taktfahrplan», `app.taktfahrplan`. Kein offizielles CCC-Branding. |
| SDK | minSdk 34 (Android 14), targetSdk 37 (Android 17), compileSdk 37.1 (verlangt von Compose 1.13) |
| UI | Compose, Material 3 Expressive (`MaterialExpressiveTheme`, `MotionScheme.expressive()`), Navigation 3 |
| Account | keiner, kein Tracking, kein eigener Server |
| Sprachen | `values` Englisch (Default), `values-de` Hochdeutsch mit ss und «», dazu Französisch, Italienisch, Spanisch, Niederländisch und Polnisch. Umschaltbar in der App. |
| DI | manuell mit Containern (agent-buenzli `di-manual`). Kleiner Graph, kein Codegen nötig. |
| Reihenfolge | 1. Programm als Liste mit Merken (sofort nutzbar), 2. Kalender, 3. Mein Tag, 4. Jetzt und Benachrichtigungen, 5. Position aus Congress Navi, 6. Gemini. Danach on-device AI, Widget und zuletzt Orte. Der Kongress startet am 27.12., darum kommt früh eine brauchbare APK und der Rest als Update. |

## Struktur nach Googles Modularisierung

Ein Modul pro Feature, Features kennen einander nicht. Abhängigkeiten zeigen nur nach unten (UI → data → model). Geteilte Build-Logik liegt in Convention Plugins unter `build-logic`.

| Modul | Art | Aufgabe | Hängt ab von |
|---|---|---|---|
| `:app` | Android | Application, einzige Activity, `NavDisplay`, App-Container, WorkerFactory | alle |
| `:core:model` | KMP (android, jvm) | Typen und reine Logik (Kongresstag, Filter, Kalender-Layout, Konflikte, Lücken, Laufweg) | nichts |
| `:core:data` | KMP (android, jvm) | Repositories, Feed, Room 3, DataStore. Interna `internal`. | model |
| `:core:designsystem` | Android | Theme, Farbrollen, Icons, Bausteine, Liste und Detail nebeneinander. Kennt keine Fachtypen. | `navigation3-ui`, kein Modul |
| `:core:navigation` | KMP (android, jvm) | Navigation-Keys aller Screens, damit Features einander öffnen können, ohne voneinander abzuhängen | model |
| `:core:ui` | Android | geteilte Event-Zeile, Farbe und Icon pro Art und Track, Formatierung von Zeit und Ort | designsystem, model |
| `:core:notifications` | Android | Alarme, Live Update, Kanäle | model, data, ui |
| `:core:update` | Android | Updates der App aus den Releases auf GitHub, nur in der Variante `github` | model |
| `:core:testing` | KMP (android, jvm) | Fakes, übersetzte Fixture des echten Feeds als `List<Session>`, Testuhr | model, data |
| `:feature:schedule` | Android | Kalender, Liste, Filter | core:ui, data |
| `:feature:event` | Android | Detail | core:ui, data |
| `:feature:plan` | Android | Mein Tag, Vorsortieren, Nachschauen | core:ui, data |
| `:feature:now` | Android | Nächster Termin, Spontansuche | core:ui, data |
| `:feature:settings` | Android | Sprache, Benachrichtigungen, Position, Assistent | core:ui, data |
| `:feature:widget` | Android | Widget mit dem nächsten Event und dem Rest des Tages | core:ui, data |
| `:feature:update` | Android | Hinweis auf eine neue Version, nur in der Variante `github` | core:update |
| `:feature:assistant` | Android | AppFunctions für Gemini | data |

`:core:data` ist KMP, weil Room-Tests so ohne Emulator auf der JVM laufen (KTTEST-18). In dieser Umgebung gibt es keinen Emulator.

## Daten

| Daten | Quelle | Speicher | Offline |
|---|---|---|---|
| Programm | `https://fahrplan.events.ccc.de/congress/2026/schedules/schedule.v2.json` mit ETag | Room `schedule.db`, neu aufbaubarer Cache | letzter Stand mit Zeitstempel |
| Plan, Aussortiertes, eigene Einträge | Eingaben | Room `plan.db`, nur mit Migrationen | voll nutzbar |
| Einstellungen | Eingaben | DataStore | voll nutzbar |
| Stream-Räume | `https://streaming.media.ccc.de/streams/v2.json`, Join über Raum-GUID | `schedule.db` | letzter Stand |
| Aufzeichnungen | `https://api.media.ccc.de/public/conferences/40c3`, Join über Event-GUID (39C3: 179 von 180 passten) | `schedule.db` | letzter Stand |
| Halle, Ebene, Koordinate und Laufzeiten pro Raum-GUID | aus dem c3nav-Wegenetz vorberechnet, weil die Hallen im Feed fehlen oder falsch sind (`inspect` steht dort in A4, ist aber in B4) | Resource in `:core:data` | immer da |

Zwei Datenbanken, damit ein kaputter Programm-Cache nie den Plan mitreisst. Beim Wechsel auf ein neues Gerät zieht der Plan über den Gerätetransfer oder das Backup von Android mit. Ins Backup kommt er nur verschlüsselt, also nur mit Bildschirmsperre. Export und Import als Datei kommen nach 1.0.

**Sync:** Pull. Beim Start, wenn der Stand älter als 15 min ist, dazu stündlich mit WorkManager (`schedule-sync`, `KEEP`, nur mit Netz). In einem getakteten Netz sind es 30 min und drei Stunden, und von 03:00 bis 08:00 lädt der stündliche Job dort kein Programm. Nach einem Fehler versucht es die offene App nach 1, 2, 5 und dann alle 15 min wieder, ohne Programm bei fehlendem oder langsamem Netz jede Minute. Beim Programm gewinnt der Server. Ist ein geplantes Event im Feed weg, bleibt es als «abgesagt» im Plan. Dafür speichert `plan.db` Titel, Zeit und Ort zu jedem Eintrag mit.

## Regeln aus dem Mockup

- **Kongresstag:** 06:00 bis 06:00, Zeitzone Europe/Berlin, 27. bis 30.12.2026.
- **Uhrzeiten:** immer im 24-Stunden-Format und in Berliner Zeit, unabhängig von der Einstellung des Geräts.
- **Art eines Events, erste passende Regel:** Hauptprogramm (`meta.kind=official` und einer der sieben Tracks oder Raum access, distribute, fork, inspect, modify). Tour (`meta.assembly=hackertours`). Self-organized (`meta.kind=sos`). Workshop (`type=WORKSHOP`). Sonst Community.
- **Kalender:** Hauptbühnen einzeln. Hallen mit mehr als 2 Spuren klappen auf eine Spalte zusammen, sobald der Tag mehr als 14 Spuren hat. Die Spalte zeigt pro Stunde Icon und Titel der Events, mit der Uhrzeit davor, wenn eines nicht zur vollen Stunde beginnt. Was nicht passt, steht als «+ 3 weitere» darunter, und in der Übersicht und bei den kurzen Titeln steht nur die Anzahl. Tippen öffnet die Liste oder das einzige Event. Der Kopf der Spalte klappt die Halle auf.
- **Zurück:** führt dorthin, wo der Besucher vorher war, auch von einem Event aus einer Benachrichtigung oder einem Link. Wer einen Tab verlässt, schliesst dessen Unterseiten wie Einstellungen oder Import. Ein Tab zeigt darum immer seine eigene Seite, nur Events neben der Liste bleiben offen.
- **Zoom:** vier Stufen, stufenlos mit Pinch. Übersicht, kurze Titel, Titel und Speaker, Detail mit Zeit. Die kurzen Titel zeigen auf einem Telefon ab etwa 380 dp Breite alle fünf Hauptbühnen. Sie fallen weg, wo die Übersicht oder die Titel schon fast gleich breite Spalten haben, etwa bei einem Filter auf wenige Räume. Halb eingeblendete Texte bleiben nie stehen, und der Zoom springt nie dorthin zurück, wo die Finger begonnen haben. Von den Titeln her geht er dann auf die kurzen Titel, von den kurzen Titeln her auf die Übersicht. Tippen in der Übersicht führt zu den Titeln, «Jetzt» auch, aus den anderen Stufen verschiebt es nur.
- **Farbe:** Gelb nur für den eigenen Plan. Sonst nach Art oder Track, gleiche Helligkeit, immer mit Icon. Ob Art oder Track, steht nur in den Einstellungen.
- **Gemerktes in Listen:** die ganze Zeile hat einen gelben Rand, bei «Nachschauen» gestrichelt. Im Widget ist nur das nächste Event gelb, die anderen haben einen gelben Streifen, und ein «Vielleicht» hat keine eigene Fläche.
- **Mein Tag:** Neben den vier Tagen steht der Tab «Nachschauen» für alle Tage zusammen. Freie Zeit steht ab 30 min dazwischen, als schmale Zeile, wenn nichts hineinpasst. Teilen nimmt heute nur, was noch läuft oder kommt, und sonst den ganzen Tag. Eigene Einträge und der Import stehen im Menü hinter dem Plus im Kopf, nicht am Ende der Liste.
- **Querformat auf dem Telefon:** eine Spalte statt zwei, die Navigation am Rand statt unten und nur eine Zeile über dem Kalender. Das gilt unter 480 dp Höhe.
- **Gesehen:** Auf «Nachschauen» und auf der Seite des Events lässt sich ein Event ab seinem Beginn als «Gesehen» markieren. Es bleibt in der Liste, im Abschnitt «Gesehen» am Ende, der sich zuklappen lässt. Der Tab zählt nur, was noch offen ist. Die Markierung steht im Plan neben dem Stern und ändert ihn nicht. Wer ein Event aus dem Plan nimmt, verliert sie. Von Hand, weil eine geöffnete Aufzeichnung noch nicht geschaut ist. Was gesehen ist, meldet die App nicht mehr als neue Aufzeichnung.
- **Streams:** Den Link zum Stream haben laufende Events und ab 10 min vor dem Beginn auch die nächsten, auf «Jetzt», auf der Seite des Events und bei «Nachschauen». Was sich vom Weg her nicht mehr lohnt, steht auf «Jetzt» unter «Livestreams», und kein Event steht dort zweimal. Vor dem Beginn zeigt die Seite noch das Event davor oder die Pause. In der Liste der Räume hat jeder gestreamte Raum einen eigenen Knopf. Sagt der Server, dass gerade gar nichts gestreamt wird, fehlen die Links vor dem Beginn und bei den Räumen.
- **Kamera durchgestrichen:** nur im Hauptprogramm, wenn keine Aufzeichnung geplant ist (12 Events).
- **Nein beim Vorsortieren** gilt auch für Wiederholungen (gleicher normalisierter Titel). Im Hauptprogramm gibt es keine Wiederholungen, «Lightning Talks – Tag 2» und «Tag 3» sind verschiedene Events.
- **Ohne Halle:** Events ohne Raum bekommen die Spalte «Ohne Raum» mit ihrem Ortstext, ohne beides steht «Ort offen».
- **Texte:** Abstract und Beschreibung in der App-Sprache, sonst in der anderen.
- **Konflikt-Vorschlag:** überschneidungsfreie Auswahl mit dem höchsten Gewicht. Eigener Eintrag 1000, Dabei 10, Vielleicht 4, +5 ohne Aufzeichnung, −3 bei späterer Wiederholung. Was wegfällt und aufgezeichnet wird, kommt auf «Nachschauen».
- **Spontan:** nur was man rechtzeitig erreicht. Sortiert nach Startzeit plus Laufweg, ohne Aufzeichnung und Vorgemerktes zuerst.

## Screens, actors and data flow

| Flow | Screen (new/existing) | Route, access scope | Actor, where checked | Reads from | Writes through, dedupe key | Updated by (topic, message) | Reference module, difference |
|---|---|---|---|---|---|---|---|
| Programm sichten | `ScheduleScreen` (new) | `ScheduleKey`, App | Besucher, keine Rollen | `ScheduleRepository.sessions` (new), `PlanRepository.plan` (new) | `PlanRepository.change` (new), Session-ID | `sessions`- und `plan`-Flow | none |
| Event ansehen | `EventScreen` (new) | `EventKey(sessionId)`, App | Besucher, keine Rollen | `ScheduleRepository.session` (new) | `PlanRepository.change` (new), Session-ID | `sessions`- und `plan`-Flow | none |
| Vorsortieren | `ShortlistScreen` (new) | `ShortlistKey(day)`, App | Besucher, keine Rollen | `ScheduleRepository.sessions` (new), `PlanRepository.plan` (new) | `PlanRepository.change` (new), Wiederholungsschlüssel | `plan`-Flow | none |
| Tag planen | `PlanScreen` (new) | `PlanKey`, App | Besucher, keine Rollen | `PlanRepository.plan` (new) | `PlanRepository.change` (new), Session-IDs | `sessions`- und `plan`-Flow | none |
| Spontan etwas finden | `NowScreen` (new) | `NowKey`, App | Besucher, keine Rollen | `ScheduleRepository.sessions` (new), `PositionRepository.position` (new) | `PlanRepository.change` (new), Session-ID | `position`-Flow und Minutentakt | none |
| Einstellen | `SettingsScreen` (new) | `SettingsKey`, App | Besucher, keine Rollen | `SettingsRepository.settings` (new) | `SettingsRepository.update` (new), Feldname | `settings`-Flow | none |

Jeder Screen hat genau einen `UiState` mit `Loading` und Inhalt. Fehler stehen als Feld im Inhalt, weil der letzte Stand sichtbar bleibt. Einzig das Programm kennt zusätzlich `Offline`, für den ersten Start ohne Netz. Tag, Filter, Zoom und offene Hallen überleben Rotation und Prozess-Tod im `SavedStateHandle`.

## Benachrichtigungen

- **Loslaufen (Live Update):** nur für «Dabei», ab 15 min vor dem Loslaufen bis zum Beginn. Google schliesst normale Kalendertermine für Live Updates aus und erlaubt sie bei zugesagten Events kurz vor Beginn.
  - Android 17: `MetricStyle` mit «Los in» und «Raum». Bei drei Werten schneidet das System sie ab, und der Weg steckt schon im Countdown.
  - Android 16: Live Update mit Countdown. Android 14 und 15: normale Benachrichtigung.
  - Aktion: «Auslassen». Ein Tipp auf die Benachrichtigung öffnet das Event. «Bin unterwegs» ist per Entscheid gestrichen.
  - Kurz vor der Erinnerung lädt die App das Programm neu, damit Zeit und Raum stimmen. Ohne Netz kommt die Erinnerung trotzdem pünktlich, und das System holt das Laden nach, sobald es wieder ein Netz gibt. Ist das Programm älter als 2 Stunden, steht dabei, von wann es ist.
- **Planänderung:** neue Zeit, neuer Raum, abgesagt. Eine Meldung pro Sync.
- **Aufzeichnung da:** gebündelt, höchstens einmal am Tag, nur für die Nachschau-Liste.
- Exakte Alarme über `USE_EXACT_ALARM` (Kalender-App). Im Manifest zudem `POST_PROMOTED_NOTIFICATIONS` für Live Updates und `RECEIVE_BOOT_COMPLETED` für den Neustart. Sind Live Updates abgeschaltet (`canPostPromotedNotifications`), kommt eine normale Benachrichtigung.

## Position

- Die App ortet nicht selbst. Wo man ist, weiss Congress Navi, die andere App, und Taktfahrplan liest es über deren `ContentProvider`. Beide Apps erkennen einander am Zertifikat, darum wird niemand gefragt und es gibt keinen Schalter.
- Gelesen wird, wenn die App in den Vordergrund kommt, und direkt vor einer Erinnerung. Eine Messung zählt 15 Minuten.
- Daraus wird der nächste Raum bestimmt, höchstens 50 m entfernt. Damit rechnen «Jetzt» und die Erinnerungen. Ist die Messung ungenauer als der Abstand zum zweitnächsten Raum, steht der Raum als Vermutung da.
- **Reihenfolge:** ein Raum, der nach der Messung von Hand gewählt wurde, dann Congress Navi, dann der Raum des zuletzt begonnenen Dabei-Events.
- **Tempo:** Congress Navi sagt auch, wie schnell man geht. Danach richten sich die Wege, solange die Position zählt.
- **Fallback:** Raum von Hand wählen. Ohne Congress Navi, ohne Position und bei jedem Fehler dort ist alles, wie wenn es die andere App nicht gäbe.
- **Privacy:** Der Ort bleibt auf dem Handy und nur im Arbeitsspeicher. Gespeichert wird einzig, wann zuletzt gemessen wurde. Kein Verlauf.

## Updates und Testversionen

- Die Variante `github` sucht beim Öffnen auf GitHub nach einer neuen Version, höchstens alle 15 Minuten. Installiert wird nur, wenn man es will.
- **Testversionen:** Versionen wie `0.5.0-beta.1` sind auf GitHub ein Pre-release. Die App bietet sie nur an, wenn der Schalter in den Einstellungen an ist. Von Haus aus ist er aus.
- **An:** Es zählt die höchste Version, egal ob Test oder fertig. Die Liste kommt von `api.github.com`, weil `releases/latest` keine Pre-releases kennt. Ohne Login ist diese Abfrage pro IP-Adresse begrenzt. Scheitert sie, zählt wenigstens die fertige Version.
- **Wieder aus:** Android installiert keine ältere Version über eine neuere. Die Testversion bleibt also, bis eine neuere fertige da ist.
- **Versionscode:** `1.2.3-beta.4` ist `1020304` und `1.2.3` ist `1020399`. So passen 98 Testversionen vor jede fertige, und alle Codes sind höher als die bis 0.4.0.

## Gemini über AppFunctions

- Funktionen: Events suchen, Plan eines Tages lesen, nächsten Termin lesen, Event in den Plan nehmen.
- Ab Android 16, `androidx.appfunctions` 1.0.0. Standardmässig aus, weil ein Assistent sonst den Plan lesen könnte.
- **Grenze:** Damit Gemini die App wirklich aufruft, verlangt Google die Connected Apps Developer Preview, eine App im Play Store sowie URLs für Privacy Policy und Terms. Bis dahin sind die Funktionen fertig und per adb testbar, Gemini nutzt sie aber noch nicht.

## Berechtigungen

| Berechtigung | Wann gefragt | Ohne sie |
|---|---|---|
| `POST_NOTIFICATIONS` | beim ersten «Dabei» | Plan ohne Erinnerung |
| `app.congressnavi.permission.READ_POSITION` | nie, Congress Navi gibt sie nur dieser App | Raum von Hand wählen |

## Accessibility, Layout, Tests

- TalkBack muss die vier Flows Programm sichten, Vorsortieren, Tag planen und Spontan schaffen. Die Liste ist die gleichwertige Alternative zum Kalender, Wischen hat immer Knöpfe.
- Compact zuerst, ab Medium Liste und Detail nebeneinander (Adaptive Tier 3).
- Reine Logik und Repositories: JVM-Tests gegen eine Fixture des echten Feeds. Screens: Roborazzi hell, dunkel, breit und mit Schrift 200%, mit Accessibility-Check.
- Pinch-Gefühl, Live Updates und die Position aus Congress Navi lassen sich nur auf einem echten Gerät prüfen.

## Nicht in diesem Plan

Suche mit on-device AI, Widget, Karte und Navigation («Orte»), Tablet-Handoff, Play-Store-Release.

## Risiken

- **Lizenz der c3nav-Kartendaten** ist ungeklärt. Für privaten Gebrauch ok, vor einer Veröffentlichung klären.
- **Signatur:** Updates installieren nur mit demselben Key. Der Keystore darf nicht nur in dieser Umgebung liegen.

## Review

Ein frischer Reviewer hat Spec und Plan gegen echte Feed-Daten und die offiziellen Docs geprüft. Alle Befunde sind eingearbeitet, bis auf einen: Core 1.20.0 und Activity 1.13.1 sind laut Google Maven stabil erschienen und bleiben gesetzt.
