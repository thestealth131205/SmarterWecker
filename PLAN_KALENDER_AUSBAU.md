# Ausbauplan: Kalender (Wochenansicht + voller Funktionsumfang) & neuer Aufgaben-Tab

Erstellt am 2026-12-23 durch zwei parallele Recherche-Agenten: einer verglich den
NocTurn-Kalender gegen etablierte Kalender-Apps (Google/Apple/Outlook/Samsung/
Fantastical/Etar/Thunderbird), der andere recherchierte den Funktionsumfang
etablierter Todo-Apps (u. a. die vom Nutzer genannte "Aufgaben: Aufgabenliste" von
Pocket Brilliance Limited, sowie Google Tasks/Microsoft To Do/TickTick/Todoist/
Any.do) und entwarf darauf aufbauend einen Plan für einen eigenständigen
Aufgaben-Tab mit Wecker- und Nextcloud-Verknüpfung.

Dieses Dokument fasst beide Recherchen zu einem gemeinsamen, priorisierten
Ausbauplan zusammen.

**Umsetzungsstand:** Teil B, Phase A (Datenmodell + eigenständiger Aufgaben-Tab)
ist implementiert (siehe B.6) — viertes Bottom-Bar-Icon "Aufgaben", Smart Lists
(Heute/Überfällig/Diese Woche/Alle), Aufgaben-Listen mit Farbe, Prioritäts-Chips.

**Teil B, Phase B** (Wiederholung + Unteraufgaben + Mehrfach-Erinnerungen) ist
ebenfalls implementiert: `TaskEntity.recurrenceIntervalDays`/
`recurrenceAfterCompletion` (Room-Migration 23→24), neue Tabellen `subtasks`
und `task_reminders` (1:1 das Muster von `appointment_reminders`, inkl. eigenem
`TaskReminderScheduler`/`TaskReminderReceiver`). Abhaken einer wiederkehrenden
Aufgabe markiert sie bewusst nicht dauerhaft als erledigt, sondern stellt die
Fälligkeit direkt auf den nächsten Termin weiter (keine wachsende Historie
abgehakter Zeilen, passend zum FOSS-Minimalismus-Stil). `AddTaskScreen` hat
dafür Wiederholungs-Chips, eine Unteraufgaben-Checkliste und die aus
`AddAppointmentScreen` wiederverwendete Erinnerungs-UI (`PendingReminder`/
`AddReminderDialog`, jetzt `internal` statt `private`) bekommen; der
Aufgaben-Tab zeigt den Unteraufgaben-Fortschritt ("2/5") je Zeile.

**Teil B, Phase C** (Wecker-Verknüpfung) ist ebenfalls implementiert:
`TaskEntity.linkedAlarmId` (Migration 24→25), Auswahl-Dialog im Aufgaben-Formular
(bestehenden Wecker wählen oder direkt neuen einmaligen Wecker anlegen), und
`CalendarRepository.completeTasksLinkedToAlarm()` hakt die verknüpfte Aufgabe nur
beim *regulären* Beenden des Weckers ab (Stop mit bestätigter Bewegung, oder
Ende des Notfall-Alarms) — bloßes Klingeln allein hakt nichts ab.

**Teil B, Phase D** (Nextcloud-Sync-Erweiterung) ist ebenfalls implementiert:
Migration `Version6070Date20261223000000` erweitert `calendar_noct_tasks` um
`priority`/`list_id`/`recurrence_interval_days`/`recurrence_after_completion` und
fügt zwei neue Tabellen `calendar_noct_subtasks`/`calendar_noct_task_reminders`
hinzu (eigene `NocturnSyncLocalType`-Werte `SUBTASK`/`TASK_REMINDER`, FK auf die
Task-`uid`). `list_id` bleibt bewusst nur opak round-getrippt (keine eigene
Server-Tabelle für `TaskListEntity`, die noch keine `uid` hat); `linkedAlarmId`
wird bewusst **nicht** mitsynct (rein lokale Wecker-Daten). `TaskModal.vue` und
`NocturnScheduleList.vue` zeigen Priorität, Wiederholung und eine
Unteraufgaben-Checkliste/-Fortschritt.

Damit ist Teil B (Aufgaben-Tab) komplett umgesetzt (Phasen A–D). Nur Teil A
(Wochenansicht, Termin-Wiederholung, Teilnehmer/Videocall/Stundenraster usw.)
ist weiterhin offen.

---

## Teil A: Kalender-Feature-Vergleich (Ist-Zustand vs. Standard)

### A.1 Vergleichstabelle

| Feature | In NocTurn | Einschätzung |
|---|---|---|
| Monatsansicht | ✅ Ja (`CalendarMonthScreen.kt`) | gut ausgebaut |
| Tagesansicht | ✅ Ja (`CalendarDayScreen.kt`) | reine Agenda-Liste, kein Stundenraster |
| **Wochenansicht** | ❌ **Nein** | komplett fehlend — nur Monat/Tag |
| Stundenraster mit Zeitachse | ❌ Nein | Zeiten nur als Text in Kacheln |
| "Jetzt"-Linie | ❌ Nein | kein Raster vorhanden |
| Drag & Drop zum Verschieben | ❌ Nein | nur über Formular bearbeitbar |
| Pinch-Zoom Zeitraster | ❌ Nein | kein Raster |
| Überlappende Termine nebeneinander | ❌ Nein | nur untereinander gelistet |
| **Wiederkehrende Termine (RRULE)** | ❌ **Nein** | `AppointmentEntity` hat kein Wiederholungsfeld — Wiederholung existiert nur bei Alarmen/Schichtrotationen |
| Teilnehmer/Einladungen, Zusage/Absage | ❌ Nein | kein Feld |
| Videocall-Link | ❌ Nein | kein eigenes Feld |
| Farben/Kategorien | ✅ Ja | `colorArgb` |
| Zeitzone pro Termin | ❌ Nein | implizit Gerätezeitzone |
| Verfügbarkeit Frei/Beschäftigt | ✅ Ja | `showAsBusy`, bereits CalDAV-gesynct |
| Private/öffentliche Sichtbarkeit | ❌ Nein | kein Feld |
| Termin-Vorlagen | ❌ Nein | nur Schicht-/Job-Vorlagen |
| Natural-Language-Schnellerfassung | 🟡 Teilweise | nur via Foto-/OCR-Import, kein Freitext-Tippfeld |
| Subtasks/Checklisten im Termin | ❌ Nein | Aufgaben sind getrennter Eintragstyp |
| Notizen | ✅ Ja | `description` |
| Anhänge | ✅ Ja | `AppointmentAttachmentEntity` |
| Standort mit Kartenanzeige | ✅ Ja | `geo:`-Intent |
| Reisezeit-Berechnung | ❌ Nein | keine Routenberechnung |
| Mehrere Erinnerungen pro Termin | ✅ Ja | `AppointmentReminderEntity` |
| Relative Erinnerungen | ✅ Ja | `minutesBefore` |
| Absolute Erinnerungen | ❌ Nein | nur relativ |
| Standortbasierte Erinnerungen | ❌ Nein | kein Geofencing |
| Snooze von Termin-Erinnerungen | ❌ Nein | nur Dismiss |
| Mehrere Kanäle (Push/E-Mail) | ✅ Ja (kein SMS) | `ReminderChannel` |
| Mini-Monatsübersicht/Jump-to-date | 🟡 Teilweise | nur punktueller `NocturnDatePickerDialog` |
| **Suche über Termine/Aufgaben** | ❌ **Nein** | keine Volltextsuche |
| ICS-Import | ✅ Ja | `IcsImportRepository` |
| Mehrere Kalender ein-/ausblendbar | ✅ Ja | Seitenleiste mit Farbkästchen |
| Feiertage/Ferien | ✅ Ja | schulferiendaten.de |
| Wetter in Monats-/Tagesansicht | 🟡 Teilweise | nur im Uhr-Widget/Wetter-Screen |
| Geteilte Kalender/Verfügbarkeit | 🟡 Geplant | als Pflichtfeature dokumentiert, noch offen |
| Aufgaben-Integration | ✅ Ja | eigener Eintragstyp mit Checkbox |

### A.2 Priorisierte Ausbau-Bausteine

**(a) Neue Wochenansicht**
- Neuer Screen `CalendarWeekScreen.kt`: Stundenraster 00–24 Uhr, scrollbar mit
  Default-Scroll auf die aktuelle Stunde, 7 Tagesspalten.
- "Jetzt"-Linie (roter horizontaler Strich, Minuten-Tick wie im Uhr-Widget).
- Nebeneinander-Darstellung überlappender Termine (Spalten-Teilung bei
  Zeitkonflikt).
- Drag & Drop zum Verschieben eines Termins (`detectDragGestures`, Update von
  `startEpochMillis`/`endEpochMillis`).
- Pinch-to-Zoom für die Stundenhöhe.
- Dritte Ansicht neben Monat/Tag, Swipe zwischen Wochen, Einstieg über
  bestehende Tab-/Topbar-Navigation im Kalender-Tab.

**(b) Tagesansicht aufwerten**
- Optionales Stundenraster-Layout (Komponente mit der Wochenansicht teilen),
  "Jetzt"-Linie, Überlappungs-Darstellung auch hier.
- "Heute"-Sprung-Button in der Topbar verifizieren/ergänzen.

**(c) Termin-Datenmodell erweitern**
- **Wiederholung**: `AppointmentEntity.recurrenceRule: String?` (einfaches
  RFC-5545-Subset, analog zum bereits selbst gebauten ICS-Reader/Writer) +
  `AppointmentExceptionEntity` für Ausnahmen/verschobene Einzelinstanzen
  (EXDATE/RECURRENCE-ID-Pattern). Erfordert echte Room-Migration.
- **Teilnehmer**: neue Tabelle `AppointmentAttendeeEntity` (E-Mail, Name,
  Status Zusage/Absage/Offen) — sinnvoll erst in Kombination mit Kalender-
  Teilen bzw. E-Mail-Einladung über den bestehenden `EmailReminderSender`.
- **Videocall-Link**: einfaches `videoCallUrl: String?`, als antippbarer Link
  analog zu `LocationText` gerendert.
- Standort-Reisezeit und Zeitzone pro Termin: niedrige Priorität, da ohne
  externe Routing-API nur grob umsetzbar bzw. für den Alarm-/Schicht-
  Schwerpunkt der App wenig relevant — bewusst zurückstellen.

**(d) Erinnerungen erweitern**
- Absolute Erinnerungen (`absoluteEpochMillis: Long?` als Alternative zu
  `minutesBefore`).
- Snooze-Aktion für Termin-Erinnerungen (`AppointmentReminderReceiver`
  erweitern, analog zum Wecker-Snooze).
- Standortbasierte Erinnerungen: höherer Aufwand (Geofencing), nur bei
  Bedarf/späterer Phase.

**(e) Sonstiges**
- Volltextsuche über Titel/Ort/Notiz von Terminen und Aufgaben.
- Wiederverwendbare Mini-Monatsübersicht als Jump-to-date-Komponente.
- Termin-Vorlagen analog zu Schicht-/Job-Vorlagen.
- Kleines Wettersymbol pro Tag in der Tageskachel (nutzt bestehendes
  `WeatherRepository`).
- Freitext-Schnellerfassung im "+"-Dialog, die denselben
  `AppointmentTextParser` nutzt wie der Foto-Import, ohne Kamera-Zwang.

---

## Teil B: Neuer eigenständiger "Aufgaben"-Tab

### B.1 Recherche-Fazit (Todo-Apps 2026)

Der Minimalbestand einer ernstzunehmenden Todo-App 2026 (Google Tasks,
Microsoft To Do, TickTick, Todoist, Any.do, sowie die vom Nutzer genannte
"Aufgaben: Aufgabenliste"): mehrere Listen, Priorität, Unteraufgaben/
Checklisten, Wiederholung (inkl. "X Tage nach Erledigung erneut fällig"),
mehrere Erinnerungen, Smart Lists ("Heute"/"Überfällig"/"Diese Woche"),
Kalenderanzeige, Natural-Language-Quick-Add. TickTick geht als Alleinstellung
noch weiter (Habit-Tracking/Pomodoro/Statistiken), das ordnen wir als
optionalen Luxus ein, nicht als Minimalbestand.

NocTurns `TaskEntity` deckt davon aktuell nur ab: Titel, Notiz, Fälligkeitstag/
-uhrzeit, Ganztägig, Erledigt-Status, Farbe. Es fehlen: Priorität, Listen/
Kategorien, Unteraufgaben, Wiederholung, Mehrfach-Erinnerungen — exakt die
Lücke, die der neue Tab schließen soll.

### B.2 Datenmodell-Erweiterung

- `TaskEntity.priority: Int = 0` (0=keine, 1–3).
- Neue Tabelle `TaskListEntity(id, name, colorArgb)` + `TaskEntity.listId: Long?`
  (Default-Farbe von der Liste geerbt, analog zum Job/Shift-Muster).
- `TaskEntity.recurrenceIntervalDays: Int? = null` +
  `recurrenceAfterCompletion: Boolean = false` — bewusst ein einfaches
  Intervall-Feld statt eines vollen RRULE-Parsers (passend zum bestehenden
  FOSS-Minimalismus-Stil, wie schon beim ICS-Import ohne RRULE-Expansion).
- Neue Tabelle `TaskReminderEntity` (FK `taskId`, `CASCADE`) — 1:1 das Muster
  von `AppointmentReminderEntity` (`minutesBefore`, `channel`,
  `emailAddress?`).
- Neue Tabelle `SubtaskEntity(id, taskId FK CASCADE, title, completed,
  sortOrder)`.
- `TaskEntity.linkedAlarmId: Long? → AlarmEntity.id` (`ON DELETE SET NULL`)
  für die Wecker-Verknüpfung.
- Echte Room-Migration erforderlich (Pflicht laut CLAUDE.md seit Einführung
  der Migrations-Regel).

### B.3 UI-Konzept

- Vierter Tab `AUFGABEN` in `NocturnBottomBar.kt` (`enum NocturnTab` +
  `TAB_ORDER`), eigenes Icon (z. B. `Icons.AutoMirrored.Filled.ListAlt`).
- **Übersichts-Screen** `TasksScreen.kt`: Smart-List-Chips ("Heute",
  "Überfällig", "Diese Woche", "Alle"), darunter Listen-Auswahl-Chips aus
  `TaskListEntity`. Zeile je Aufgabe: Checkbox, Titel (durchgestrichen bei
  erledigt), Prioritäts-Farbstreifen, Fälligkeitsdatum/-uhrzeit,
  Unteraufgaben-Fortschritts-Badge ("2/5").
- **Bearbeiten-Screen**: `AddTaskScreen.kt` um Prioritäts-Chips, Listen-
  Dropdown, "+"-Button für Unteraufgaben, "+"-Button für mehrere Erinnerungen
  (bestehende Erinnerungs-UI aus `AddAppointmentScreen` als generische
  Composable wiederverwenden), Wiederholungs-Auswahl erweitern.
- Der bestehende grüne Aufgaben-Punkt in Monats-/Tagesansicht bleibt
  unverändert — der neue Tab ist eine zusätzliche fokussierte Sicht, keine
  Ablösung.

### B.4 Verknüpfung zur Wecker-Funktion (konkret)

- **Aufgabe → Wecker**: optionaler Schalter "Mit Wecker verknüpfen" im
  Bearbeiten-Screen bei Aufgaben mit Uhrzeit — legt entweder einen neuen
  einmaligen `AlarmEntity` zur Fälligkeits-Uhrzeit an (gleiches Muster wie der
  Sprachbefehl "wecke mich um 6 Uhr") oder verknüpft mit einem bestehenden
  Alarm.
- **Alarm → Aufgabe**: Wird ein Alarm mit `linkedAlarmId`-Rückreferenz regulär
  per "Stop" beendet, hakt `AlarmDismissReceiver` die verknüpfte Aufgabe
  automatisch ab (`CalendarRepository.setTaskCompleted`) — Anwendungsfall z. B.
  "Tabletten nehmen"-Erinnerungsaufgaben.
- **Wiederkehrende Verknüpfung**: Beim Abhaken mit aktivem
  `recurrenceAfterCompletion` stellt `AlarmScheduler.schedule()` den
  verknüpften Alarm automatisch auf den nächsten Fälligkeitstermin neu.
- Bewusst **kein** automatisches Auslösen des Notfall-Alarms durch überfällige
  Aufgaben — das würde den klaren "Aufstehen"-Charakter des Notfall-Alarms
  verwässern. Eine normale Erinnerungs-Benachrichtigung reicht.

### B.5 Nextcloud-Sync-Erweiterung

Aufgaben werden laut CLAUDE.md bereits über `calendar_noct_tasks`/
`NocturnTask` mit der geforkten Nextcloud-Kalender-App gesynct
(`NocturnScheduleSyncRepository.kt`, `NocturnSyncLocalType.TASK`) — aktuell
nur mit den vorhandenen Feldern.

- Server-Tabelle `calendar_noct_tasks` um Spalten `priority`, `list_id`,
  `recurrence_interval_days`, `recurrence_after_completion` erweitern (eigene
  Migration im Fork, analog zu den bestehenden `Version60xx...`-Migrationen).
- Neue Server-Tabellen `calendar_noct_subtasks` und
  `calendar_noct_task_reminders`, gespiegelt nach demselben Push/Pull-Prinzip
  wie Jobs/Schichten: je ein eigener `NocturnSyncLocalType`-Wert (`SUBTASK`,
  `TASK_REMINDER`), FK auf die bereits gemappte Task-UID über
  `NocturnSyncMappingEntity`.
- `linkedAlarmId` bewusst **nicht** mitsynct — Alarme sind rein lokal/
  geräteseitig (gleiche Einschränkung wie bei `ShiftEntity.latestWakeupHour`).
- Vue-Seitenleiste (`NocturnScheduleList.vue`/`TaskModal.vue`) um Prioritäts-
  Icon, Listen-Filter und Unteraufgaben-Checkliste ergänzen.

### B.6 Phasen-Schätzung Aufgaben-Tab

- **Phase A** (Datenmodell + simpler Tab): Migration für `priority`/
  `TaskListEntity`, vierter Bottom-Bar-Tab, einfache `TasksScreen`-Listenansicht
  (noch ohne Smart Lists), `AddTaskScreen` um Prioritäts-/Listen-Auswahl.
- **Phase B** (Smart Lists + Wiederholung + Unteraufgaben + Mehrfach-
  Erinnerungen): `TaskDao`-Queries für Heute/Überfällig/Woche, Folge-Task-
  Erzeugung bei Erledigung, `SubtaskEntity`-CRUD + UI, `TaskReminderEntity` +
  Notification-Scheduling.
- **Phase C** (Wecker-Verknüpfung, umgesetzt): `TaskEntity.linkedAlarmId` +
  Migration 24→25. `AddTaskScreen` kann eine Aufgabe entweder mit einem
  bestehenden Wecker verknüpfen oder direkt einen neuen, einmaligen Wecker
  anlegen (`AddTaskViewModel.createQuickAlarm`, gleiches `repeatDays = 0`-
  Muster wie der Sprachbefehl "wecke mich um X Uhr"). Rückkopplung über
  `CalendarRepository.completeTasksLinkedToAlarm()`, aufgerufen sowohl beim
  direkten Stop mit bestätigter Bewegung (`AlarmRingingService.handleStop`)
  als auch beim Ende des Notfall-Alarms (`EmergencyAlarmService`, Puzzle
  gelöst oder Bewegung erkannt) — eine verknüpfte Aufgabe gilt also erst als
  erledigt, wenn der Wecker tatsächlich regulär beendet wurde, nicht schon
  beim bloßen Klingeln. Wird der verknüpfte Wecker gelöscht, entfernt
  `AlarmListViewModel.delete()` nur die Verknüpfung, nicht die Aufgabe.
- **Phase D** (Nextcloud-Sync-Erweiterung): neue Server-Spalten/-Tabellen,
  `NocturnScheduleSyncRepository`-Erweiterung, Vue-Komponenten-Update.

---

## Teil C: Gesamt-Reihenfolge (Vorschlag)

Reihenfolge nach Nutzwert/Abhängigkeit, nicht zwingend zeitlich fix:

1. **Wochenansicht** (Teil A.a) — größte sichtbare Lücke ggü. jeder
   Standard-Kalender-App, unabhängig vom Rest umsetzbar.
2. **Aufgaben-Tab Phase A+B** (Teil B.2/B.3/B.6) — schließt die zweitgrößte
   Lücke (Todo-App-Minimalbestand) und ist von der Wochenansicht unabhängig.
3. **Termin-Wiederholung (RRULE-Subset)** (Teil A.c) — technisch die größte
   Einzellücke bei Terminen, da bisher komplett fehlend.
4. **Aufgaben-Tab Phase C** (Wecker-Verknüpfung) — baut auf Phase A/B auf.
5. **Erinnerungs-Erweiterungen** (Teil A.d) — absolute Erinnerungen, Snooze.
6. **Suche, Mini-Monatsübersicht, Termin-Vorlagen, Wetter in Tageskachel**
   (Teil A.e) — kleinere UX-Verbesserungen, jederzeit einschiebbar.
7. **Aufgaben-Tab Phase D** (Nextcloud-Sync-Erweiterung) — serverseitige
   Arbeit, sinnvoll erst wenn das Android-Datenmodell (Phase A–C) stabil ist.
8. **Teilnehmer/Einladungen, Videocall-Link, Tagesansicht-Stundenraster**
   (Teil A.b/c) — niedrigere Priorität, da NocTurn primär ein Wecker/
   Schichtkalender ist, kein Groupware-Tool.

Bewusst zurückgestellt (niedrige Priorität für diese App): Standort-
Reisezeit-Berechnung, Zeitzone pro Termin, Geofencing-Erinnerungen,
Gamification/Statistiken im Aufgaben-Tab.

---

## Offene Entscheidungen, die vor Umsetzungsbeginn zu klären sind

1. Soll die Wochenansicht als dritte gleichwertige Ansicht (Tab/Segmented
   Control Monat/Woche/Tag) oder als reine Erweiterung der Tagesansicht
   umgesetzt werden?
2. Soll das Wiederholungs-Feld bei Terminen ein echtes RRULE-Subset (volle
   CalDAV-Kompatibilität) oder ein vereinfachtes eigenes Format sein (einfacher
   zu pflegen, aber beim Nextcloud-Sync ggf. verlustbehaftet)?
3. Soll der neue Aufgaben-Tab als viertes Icon in der bestehenden
   `NocturnBottomBar` (Wecker/Wetter/Kalender) ergänzt werden, oder lieber als
   Tab/Karte innerhalb des Kalender-Bereichs bleiben (weniger invasiv, aber
   weniger sichtbar)?
4. Soll die Alarm↔Aufgabe-Verknüpfung in Phase C bereits automatisch einen
   neuen Alarm anlegen dürfen, oder soll sie vorerst nur mit bereits
   bestehenden Alarmen verknüpfbar sein (kleinerer erster Schritt)?
