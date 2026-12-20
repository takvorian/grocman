# GrocMan – Umsetzungsstand

Gedächtnis der Umsetzung über Sitzungen hinweg. Nach jedem Arbeitspaket aktuell.
Status: **offen** · **in Arbeit** · **im Review** · **erledigt** · **wartet auf Praxistest** (nur am Gerät bzw. Drucker des Auftraggebers prüfbar).

Zuletzt geändert: 20.12.2026

## 1. Wo es weitergeht

- Laufender Meilenstein: **M0 Fundament**, Branch `m0`.
- Erledigt: **M0-B1** (Backend-Grundgerüst), zusammengeführt in `m0`.
- Erledigt außerdem: **M0-I1a** (Dockerfile, Compose, README, Doku-Gerüst), zusammengeführt in `m0`.
- Erledigt außerdem: **M0-B3** (Anmeldung, Sitzung, Rechte), zusammengeführt in `m0`.
- Erledigt außerdem: **M0-B2** (Sprachen und Texte), zusammengeführt in `m0`.
- Erledigt außerdem: **M0-B6** (Schlüsselarten, Schlüssel, Buchungstypen), zusammengeführt in `m0`.
- Erledigt außerdem: **M0-I1c** (Sicherung als eigenes Image), zusammengeführt in `m0`.
- Erledigt außerdem: **M0-B7** (Zugriffstoken, Bearer-Anmeldung, `PATCH /me`), zusammengeführt in `m0`.
- Erledigt außerdem: **M0-B5** (Einstellungen, gemerkte Ansichten, Dateiablage), zusammengeführt in `m0` (`02a07aa`). Restpunkte aus Review-Runde 2 gehen in M0-B8.
- Erledigt außerdem: **M0-B4** (Benutzerverwaltung, Rollen, Token anderer, Kopplung), zusammengeführt in `m0` (`d87aa46`, 19.12.2026). Review-Runde 3: nichts blockiert; 80 Wettläufe je Datenbank ohne übrig gebliebenen Kopplungscode und ohne 5xx; den Sitzungszähler hat der Reviewer gelesen, nicht mutiert. Eigene Prüfung auf dem zusammengeführten Stand: `./gradlew clean check` grün (992 / 568 / 568 Tests, 97,38 % Zeilen, 93,09 % Zweige), `npm run check` mit neu erzeugtem API-Client grün (228 Tests). Beim ersten Lauf war `TextDeliveryIT.anonymous_getsOnlyTheSignInPage` rot: Folge des Merges von W1a (neue Texte `common.app.name`/`tagline`), den ich ohne vollständigen Backend-Build abgeschlossen hatte; `m0` war dadurch von `ea8c33a` bis `d87aa46` mit einem roten Test. Der Test prüft jetzt nach Präfix wie sein Web-Gegenstück. Lehre: nach jedem Merge, der `backend/` berührt, den vollständigen Backend-Build laufen lassen, auch wenn nur Textdateien geändert sind. Reste gehen nach B8.
- Erledigt außerdem: **M0-W1a** (Web-Rahmen I), zusammengeführt in `m0` (`ea8c33a`, 19.12.2026). Review-Runde 2: nichts blockiert, 33 von 34 Mutationen gefunden; die neun Nachträge N1–N9 sind eingearbeitet und von mir im Diff stichprobenartig geprüft, nicht mehr vom Reviewer. Eigene Prüfung auf dem zusammengeführten Stand: `npm ci`, API-Client neu erzeugt, `npm run check` grün (228 Tests, 99,26 % Zeilen, 93,8 % Zweige), Text-Tests des Backends grün. Nicht geprüft: vollständiger Backend-Build nach diesem Merge (nur Textdateien geändert; folgt mit dem Merge von B4), Ladeanzeige und Kontrastmodus im echten Browser, Ende der Fünf-Minuten-Sperre im Browser, „kein Zugriff" mit einem Benutzer mit wenigen Rechten – alles im Meilenstein-Review nachzuholen. Offen für W1b: Größe des Hauptpakets (463 kB), Text über `computed`/`.ts`-Tabellen wird vom Lint nicht erkannt (steht in `CLAUDE.md`).
- Erledigt: **M0-A1** (App-Rahmen), zusammengeführt in `m0` (`a4f8599`, 20.12.2026; Branch-Stand `a0ac62a`). Drei Review-Runden; Runde 3: Freigabe, alle Befunde behoben und getestet, 18 von 20 Mutationen gefunden, Kover 97,75 % (1045/1069 Zeilen, 191 Klassen, Ausschlüsse unverändert), Vertragslauf gegen echtes Backend 13/13. Eigene Prüfung auf dem zusammengeführten Stand: `android/` `clean check assembleDebug` grün (252 + 20 Tests, Lint und Kover-Schwelle bestanden, APK 17,3 MB), Backend `clean check` grün (992 / 568 / 568, 97,38 % Zeilen), Web `npm run check` grün (228 Tests); Durchsicht auf Geheimnisse (keine; Signatur nur über Umgebungsvariablen). **Offen daraus:** (1) A01.1 Anmeldung per QR-Code in der App ist nicht enthalten – sie braucht den Scanner (A00.4, M4); die Server-Seite steht seit B4. (2) Für das erste Paket mit Link von außen (Scanner, Benachrichtigungen): `handleDeepLink` startet bei `FLAG_ACTIVITY_NEW_TASK` die Aufgabe neu (Rückstapel und Eingaben weg) – Intent ohne Task-Flags übergeben, Test; ein bei gesperrter App wartender Link geht bei Neuaufbau der Activity (Drehen) verloren; kein Test für „Start-Link nur ohne gespeicherten Zustand". (3) Kleine Testlücken: `ServerUnavailable.retryAfterSeconds`, `EventQueue` nur für den Haupt-Thread (KDoc), `backWithResult` mit nicht Bundle-fähigem Typ scheitert erst zur Laufzeit. (4) Nur am Gerät prüfbar, siehe Abschnitt 5 und `Planung/Pruefanleitungen/M0-App-Rahmen.md`: Keystore, Systemdialog, PIN-Rückfall ab Android 11, „Zurück" auf dem Sperrbildschirm unter Android 8–10, TalkBack, Schriftgröße 200 %, https mit eigener Zertifizierungsstelle. Technische Festlegungen ohne Pflichtenheft-Bezug: http im Heimnetz erlaubt (Warnung auf der Anmeldeseite), keine Vorab-Erreichbarkeitsprüfung des Servers, Antworten werden nachsichtig gelesen (unbekannte Felder), JVM-Tests mit `InMemoryDataStore`.
- Offene Entscheidungen des Auftraggebers: keine.
- Die Zeitgrenze vom 19.12.2026 (nur Aufgaben bis etwa eine Stunde) galt nur für jenen Tag; seit 20.12.2026 wieder normale Paketgrößen.
- Erledigt: **M0-W1b** (Web-Rahmen II: Bausteine für Listen und Formulare, Farbschema am Benutzer, Zeitzone/Währung der Installation), zusammengeführt in `m0` (`801172e`, 20.12.2026; Branch-Stand `118cc9e`). Zwei Review-Runden (Runde 2: alle Fehler behoben, 31 bzw. alle wichtigen Mutationen gefunden, Freigabe als Grundlage für W2–W5), die letzte Runde am Diff selbst geprüft. Eigene Prüfung auf dem zusammengeführten Stand: Web `npm ci` + `npm run check` grün, Tests zweimal 390/390, 98,17 % Zeilen, 92,77 % Zweige, Hauptdatei 472 kB (124 kB gzip); Doku-Prüfung grün; Backend `clean check` im zweiten Lauf grün (1.038 / 589 / 589, 97,43 % Zeilen). **Der erste Backend-Lauf scheiterte** an `ShippedKeysIT.concurrentFirstInstallation_createsTheDataOnce` auf MariaDB (Duplicate entry für `uk_key_type_normalized_name`): `KeysBootstrap.initialize` wiederholt nach einer Kollision nur einmal; bei vier gleichzeitigen Starts (Test) kann nach einem Deadlock-Rollback auch die Wiederholung kollidieren. Kein Zusammenhang mit W1b, im Betrieb (eine Instanz) nicht erreichbar, aber ein zufällig roter Test → **offen als M0-B9** (Wiederholung begrenzt mehrfach, Test dafür; `SecurityBootstrap` auf dasselbe Muster prüfen). Offen aus W1b für später: Zeilenauswahl, Ziehen zum Umsortieren, Matrix und Inline-Bearbeitung entstehen in W2–W5 und werden danach vereinheitlicht; nicht geprüft: echtes Excel/LibreOffice mit dem CSV, Screenreader, Firefox/Safari, erzwungene Farben, Export mit 10.000 Zeilen (Meilenstein-Review bzw. Praxistest).
- In Arbeit seit 20.12.2026 (ab `m0-w1b-web-building-blocks` `118cc9e`, am Abend durch das Nutzungslimit unterbrochen und fortgesetzt): **M0-W3** (`m0-w3-users-profile`), **M0-W4** (`m0-w4-texts`), **M0-W5** (`m0-w5-settings`). Festgelegt für alle drei: Reiter der Einstellungen sind eigene Seiten `settings/<reiter>`; W5 zeichnet die Reiterleiste über jeder Seite, deren Routenname mit dem eines Reiters beginnt (`settingsGeneral`, `settingsSystem`, `settingsUsers…`, `settingsTexts…`); Profil unter `profile` im Benutzermenü. **M0-W2** (Schlüssel) und **M0-B9** starten, sobald ein Platz frei ist. **M0-I1b** in der Nachbesserung nach Review-Runde 1 (nichts blockiert, nichts für ein öffentliches Repository Bedenkliches; offen u. a. PowerShell-Anleitung für den Signaturschlüssel, leerer Image-Besitzer in `.env.example`, Prüfung von `GROCMAN_WEB_DIR`, 416 ohne Inhalt, GitHub-Umgebung `release` für die Jobs mit Secrets).
- Im Review, Runde 1 (20.12.2026): **M0-I1b** (CI, Auslieferung von Web-Oberfläche und APK durch das Backend, vollständiges Image), Branch `m0-i1b-ci-delivery`, abgeliefert `47b2f83` (enthält `m0` bis `8cf04b6`). Laut Implementierer – ungeprüft – Backend 1.095 / 610 / 610 Tests, 97,48 % Zeilen; Image 605 MB; im echten Browser Anmeldung, Passwortwechsel, Sprachwechsel, tiefer Link, Abmelden und APK-Download aus dem Image ohne CSP-Verstoß. Neues Modul `delivery`; Dateien liegen im Image neben dem Jar (`GROCMAN_WEB_DIR`, `GROCMAN_APK_FILE`); ein Workflow `ci.yml`, veröffentlicht nur mit Signaturschlüssel. Vorgeschlagene Abweichungen (nach dem Review eintragen): Modul `delivery`, Ablageort der Web-Dateien, `/download/grocman.apk` statt `/android`, CSP mit `style-src-elem 'unsafe-inline'` und `img-src data:`, `GET` auf statische Pfade offen, Image-Besitzer als Variable `GROCMAN_IMAGE_OWNER`. Offene Fragen des Implementierers: Icons nicht mehr einbetten (`img-src data:` entfiele), `HEAD /` ohne Sicherheits-Header. Erst nach dem ersten Push prüfbar: Lauf der Workflows, Signatur, Push nach GHCR.
- Erledigt: **M0-B8** (Backend-Nachträge), zusammengeführt in `m0` (`f459e36`, 20.12.2026; Branch-Stand `bdb229b`). Zwei Review-Runden (Runde 2: alle Punkte behoben und getestet, jede Mutation gefunden), die dritte, kleine Runde am Diff selbst geprüft. Inhalt: Antworten ohne `null`-Eigenschaften; doppelte Eigenschaftsnamen → 400; frisch aktivierte Sprache gilt sofort (Texte einmal über die Transaktion des Aufrufers gelesen); eigener Passwortwechsel beendet die übrigen Sitzungen und Kopplungscodes; Cookie von „Angemeldet bleiben" 30 Tage, täglich erneuert; ArchUnit: kombinierter Pfad, Treiberklassen nur in `MariaDbBinaryUploads`, Erfolgsstatus wie deklariert; dokumentierter Erfolgsstatus jeder Operation gegen den Handler geprüft; `GET /me/views/{key}` 200 ohne `content`/`version` statt 404; 206/304/416 bei Dateien und 304 bei Texten dokumentiert. Eigene Prüfung auf dem zusammengeführten Stand mit neu erzeugtem Web-Client: Backend `clean check` grün (1.038 / 589 / 589, 97,43 % Zeilen, 93,27 % Zweige), Web `npm run check` grün (228 Tests), App `check assembleDebug` grün gegen den neuen Vertrag, Doku-Prüfung grün. **Offen daraus:** Kommentar und `null`-Toleranz in `web/src/app/stores/language.ts` entfernen (mit W1b); ein scheiterndes Nachladen der Texte in einer Transaktion ergibt 500 (akzeptiert); nicht geprüft: `Secure`-Cookie hinter einem echten Proxy, echter MariaDB-Betrieb mit `useServerPrepStmts=false`.
- Offen beim Auftraggeber: Signaturschlüssel für das APK als
  GitHub-Secret (wird vor dem ersten Push gebraucht, siehe M0-I1).

## 2. Rahmen

### 2.1 Entscheidungen des Auftraggebers (18.12.2026)

- GitHub: öffentliches Repository `takvorian/grocman`, Lizenz GPL-3.0 wie Cookbook. **Push von `main` je Meilenstein**
  nach bestandenem Meilenstein-Review, erstmals nach M0. Releases nur nach Rückfrage.
- Adresse in Skizze W26 ersetzt und neu gerendert (Abweichung D9).
- Android SDK liegt lokal unter `.tools/android-sdk` (nicht im Repository); SDK-Lizenzen im Namen des Auftraggebers angenommen.
  Kein Emulator.
- Annahmen N2–N5 des Pflichtenhefts gelten.

### 2.1a Änderung des Lastenhefts (19.12.2026)

- Der Auftraggeber hat Lastenheft 2.1.3 und 2.2.7 ergänzt: Kassenbon (Scan bzw. Foto, Texterkennung, Vergleich mit dem
  Einkaufszettel, Übernahme der Preise), Preishistorie und Preis-Chart je Lebensmittel.
- Eingearbeitet am 19.12.2026: Pflichtenheft 8.5 mit E15, E16 und den Annahmen N6–N11; FM-PR (Preisverlauf), FM-RC
  (Kassenbon), FM-L-4, FM-SET „Einkauf"; W04.9, W10.4, W12.8 (Kann), W13.6, W28; A08.8–A08.10; API-MD (Preise),
  API-SHOP (Kassenbons), API-SCRIPT-5.
- Meilensteine: Preisverlauf mit den Einkaufsbuchungen in **M2**, Füllung aus Grocy in **M3**, Kassenbon in **M5**.
  M0 und M1 sind nicht betroffen.
- Noch offen in der Planung: Skizzen für W28, W04.9 und A08.8–A08.10 (vor dem Start von M5 bzw. M2) und das
  Planungs-PDF, das den Nachtrag noch nicht enthält.
- N6–N11 gelten, solange der Auftraggeber nicht widerspricht.

### 2.2 Entwicklungsrechner

- Windows 11, Git 2.45, Node 24.22, Docker Desktop 29.9 (Compose 5.7), `gh` angemeldet als `takvorian`.
- JDK 25 und 21 unter `C:\tools\Java\Bellsoft Liberica\`; `JAVA_HOME` des Systems zeigt auf einen Ordner, den es nicht gibt,
  und `java` ist nicht im Pfad. Deshalb vor jedem Build `.tools/env.ps1` bzw. `.tools/env.sh` laden (setzt JDK, Gradle-,
  npm-Cache, Android SDK und Temp nach `P:\tiktak\grocman\.tools`).
- Laufwerk C: war am 18.12. voll. Aufgeräumt mit Zustimmung: Docker-Build-Cache und ungenutzte Images, drei alte Ordner in
  `%TEMP%` (2.306 Dateien ließen sich nicht löschen – gesperrt oder ohne Rechte). Die Docker-Datenplatte
  (`docker_data.vhdx`) hat der Auftraggeber von 74 auf 42 GB verdichtet; C: hat danach 66 GB frei.
- Edge fehlt; Skizzen und PDF werden mit Chrome gerendert (gleiche Kommandozeile wie in `render.ps1` / `build-pdf.ps1`).

### 2.3 Versionen (ermittelt am 18.12.2026 aus Maven Central, npm, Google Maven, Docker Hub)

| Bereich | Bausteine |
|---|---|
| Backend | Spring Boot 4.2.1 (Framework 7.1, Security 7.2, Hibernate 7.4, **Jackson 3**, JUnit 6), Gradle 9.9.4, Java 25, springdoc-openapi 3.3.0, Liquibase 5.0 (von Boot verwaltet), Testcontainers 2.0 (neue Artefaktnamen `testcontainers-mariadb` …), JaCoCo 0.8.16, ArchUnit 1.5.1, PDFBox 3.0.8, ZXing 3.5.4, Spring Session JDBC 4.2 |
| Datenbanken | MariaDB 12.3 (LTS), PostgreSQL 18, H2 2.5; Adminer 6.3.2, Mailpit v1.35.1 |
| Web | Node 24 (lokal installiert; 26 ist neuere LTS), Vue 3.5, Vite 8.4, TypeScript **6.0** (nicht 7: typescript-eslint verlangt < 6.1), vue-tsc 3.4, Vue Router 5.7, Pinia 4.1, vue-i18n 11.5, **OpenVue 1.2.0** (MIT-Abspaltung von PrimeVue 4.5.5; PrimeVue 5 ist proprietär, Abweichung D10), Vitest 5.1, Testing Library Vue 8.1, ESLint 10, Playwright 1.66, openapi-typescript 7.13 + openapi-fetch 0.17 |
| Android | AGP 9.5.3 (eingebautes Kotlin, kein `kotlin.android`-Plugin), Kotlin **2.4.21** (2.5.0 ist mit Hilt 2.61 ungeprüft), KSP 2.3.16, Compose BOM 2026.12.00, Navigation 2.10.2, Hilt 2.61, Retrofit 3.0 + OkHttp 5.5, kotlinx.serialization 1.13, Room 2.8.5, WorkManager 2.12, DataStore 1.3, CameraX 1.7, ML Kit Barcode 17.3.0, Biometric 1.4.0, Kover 0.9.11 (mit AGP 9 ungeprüft), Robolectric 4.18.1, compileSdk/targetSdk 37, minSdk 26 |
| CI | checkout v7, setup-java v6, setup-node v7, setup-gradle v6, build-push-action v7, login-action v4, setup-buildx v4 |

Barcode-Dienste (FM-BC-5): Recherche vom 18.12.2026 in `Planung/Recherche/Barcode-Dienste.md`. Wichtig für M1: opengtindb.org ist nur mit eigener Kennung des Benutzers nutzbar (Spende ab 35 € oder Vertrag), die öffentliche Testkennung ist erschöpft, die API-Beschreibung steht nur noch im Webarchiv. Open Food Facts liefert die Nährwerte ab API 3.5 in neuer Form (beide Formen lesen). Ein Produkt liegt in genau einer der Schwesterdatenbanken (Verweis im 404 auswerten). Als weiterer eingebauter Anbieter kommt nur USDA FoodData Central in Frage (kostenloser Schlüssel je Installation).

Komponentenbibliothek (Recherche vom 18.12.2026): OpenVue ist gewählt (D10). Plan B, falls OpenVue sich nicht bewährt:
Vuetify 4 (MIT, Vuetify LLC, wöchentliche Ausgaben, gute Bausteine für Handy-Ansichten), danach Quasar. Ausgeschieden:
Ant Design Vue (seit 2024 ohne Ausgabe), Naive UI (Entwicklung lässt nach), PrimeVue 4 (nur noch Sicherheitskorrekturen;
`@primeuix/themes` ab 3.0.0 ist proprietär, für einen Rückfall also `@primeuix/themes@2.0.3` festschreiben).
Für die Massenpflege W06 (M1) ist **Tabulator** (`tabulator-tables` 6.7, MIT) das einzige Raster, bei dem Einfügen eines
Zellbereichs, Rückgängig, Tastaturnavigation und Spaltenauswahl frei enthalten sind; es hat keine Vue-Hülle und wird über
eine eigene Komponente eingebunden. RevoGrid hat Rückgängig und Spaltenauswahl nur in der Bezahlfassung, AG Grid Community
kein Einfügen von Bereichen, Handsontable ist nicht frei. Entscheidung in M1: Tabulator oder OpenVue-DataTable mit eigener
Zwischenablage-Logik.

## 3. Meilensteine

| Nr. | Meilenstein | Status | Branch | Abschluss-Review | Push |
|---|---|---|---|---|---|
| M0 | Fundament | in Arbeit | `m0` | – | – |
| M1 | Stammdaten | offen | | | |
| M2 | Bestand | offen | | | |
| M3 | Grocy-Import | offen | | | |
| M4 | Inventur | offen | | | |
| M5 | Einkauf | offen | | | |
| M6 | Rezepte | offen | | | |
| M7 | Wochenplan und Kochen | offen | | | |
| M8 | App-Rest | offen | | | |
| M9 | Abschluss | offen | | | |

## 4. M0 Fundament – Arbeitspakete

„Fertig, wenn" (Pflichtenheft 6): Anmeldung in Web und App funktioniert, App entsperrt mit Biometrie, Sprachwechsel ohne
Neuladen, Abdeckungsschwellen aktiv, Image wird gebaut.

Reihenfolge: B1 zuerst (legt die gemeinsamen Grundlagen), dann B3 (Rechteprüfung, die alle weiteren Endpunkte brauchen).
Danach B7 → B4 nacheinander (beide im Modul `security`) und parallel dazu B2, B5, B6 (eigene Module; `openapi.json`,
Liquibase-Master und `ArchitectureTest.MODULES` werden beim Zusammenführen abgeglichen). W1 nach B3 und B2, A1 nach B7 und
B2; W2–W5 nach W1; I1a sofort (berührt nur `deploy/`, `docs/`, README), I1b nach W1 und A1.

| Paket | Inhalt | Kennungen | Status | Branch | Datum | Besonderheiten |
|---|---|---|---|---|---|---|
| M0-B1 | Backend-Grundgerüst: Gradle-Projekt, Basisentität mit Audit, Fehlerformat, Seitenformat, strenge JSON-Typen, Liquibase, Testmatrix H2/MariaDB/PostgreSQL, JaCoCo-Schwellen, ArchUnit, OpenAPI-Vertrag mit Prüftest, Health-Check, `GET /system/info` | Q-QA-1/2/4/6, Q-NF-2/3/4, Q-SEC-10, API-C-1/3/4/5/6/12, API-SYS (`/system/info`, Health) | erledigt | `m0-b1-backend-skeleton` (in `m0`: `5fefabd`) | 18.12.2026 | 3 Review-Runden (7 Fehler, 11 Lücken behoben; Runde 3 von mir nachgeprüft). Eigener Lauf `./gradlew clean check`: 165 Tests H2, je 91 MariaDB 12.3 und PostgreSQL 18, 0 Fehler; Abdeckung 96,1 % Zeilen (390/406), 86,5 % Zweige (199/230). Nicht geprüft: Lauf unter Linux/CI. Bekannt: Tomcat beantwortet nicht dekodierbare Adressen und übergroße Kopfzeilen mit eigener HTML-Seite statt Problem-Details. |
| M0-B2 | Texte: Sprachen, `ui_text`, Abgleich der Standardtexte beim Start, Auslieferung mit ETag, Textpflege, Platzhalterprüfung, Export/Import, lokalisierte Fehlermeldungen | Q-I18N-1/2/3/5/7/8, API-BASE (i18n), W25 (API), API-C-5 (`detail` nach Sprache) | erledigt | `m0-b2-i18n` → `m0` (`9d5a7cd`) | 19.12.2026 | 3 Review-Runden (Runde 2: nichts blockiert; Runde 3: vier Kleinigkeiten). Eigene Prüfung auf dem zusammengeführten Stand (B7 + B2): `clean check` grün, 569 / 290 / 290 Tests (H2 / MariaDB / PostgreSQL), 0 Fehler, Zeilen 97,1 % (2212/2279), Zweige 91,7 % (928/1012); Doku-Prüfung grün; `DatabaseMessageResolver` gelesen. Erster Lauf nach dem Merge scheiterte auf PostgreSQL an „too many clients" (elf Testkontexte mit je zehn Verbindungen); behoben in `application-test.yaml` (ungenutzte Verbindungen werden freigegeben). D19, D20. Bringt für alle Module: `MessageResolver.defaultLocale()`, Sprachwahl nach Standardsprache, Texte als reiner Text (Pflicht für Web und App: wörtlich ausgeben). Nicht geprüft: echter Wettlauf beim gleichzeitigen Anlegen desselben Textes, Darstellung in vue-i18n/Android, zwei Instanzen. |
| M0-B3 | Anmeldung I: Benutzer, Rollen, Rechte, Passwort-Hash, Sperre nach Fehlversuchen, Erst-Administrator mit erzwungenem Passwortwechsel, Web-Sitzung in der DB mit CSRF, „Angemeldet bleiben", 401/403 als Problem-Details, Rechte-Annotationen mit ArchUnit-Prüfung, `GET /me`, `PUT /me/password` | Q-SEC-1/2/4/5/6/8, API-C-2/5/11, API-AUTH (login, logout, me, me/password), W01.2/W01.3 (API), Q-I18N-7 (Rollen) | erledigt | `m0-b3-authentication` (in `m0`: `8208198`) | 18.12.2026 | 3 Review-Runden (Runde 1: 5 Fehler, 5 Lücken; Runde 2: 4 Folgefehler; Runde 3: 4 Hinweise – alles behoben, Runde 3 von mir nachgeprüft). Eigener Lauf `clean check`: 306/170/170 Tests (H2/MariaDB/PostgreSQL), 0 Fehler; Zeilen 96,2 % (1113/1157), Zweige 89,1 % (505/567). D11–D13. Nicht geprüft: echte Sperr-Zeitüberschreitung/Deadlock auf MariaDB/PostgreSQL (nur mit nachgebildeten Ausnahmen), 12 h/30 Tage Leerlauf gegen echte Zeit, mehrere Instanzen, `Secure`-Cookie hinter echtem Reverse-Proxy. Hingenommen: Sperrzähler für unbekannte Namen liegt im Speicher (Neustart oder ~10.000 falsche Namen in 5 min leeren ihn). Für Folgepakete: Token-Anmeldung ruft `CredentialService.authenticate` außerhalb einer Transaktion; jeder freie Name über `UniqueNames.requireValidName`, andere Freitexte `@StorableText`. |
| M0-B7 | Anmeldung II: Zugriffstoken (`POST /auth/tokens`, Bearer-Anmeldung, „zuletzt benutzt", Ablauf, Widerruf), `/me/tokens`, `PATCH /me` (Sprache, Anzeigename) | Q-SEC-3, API-C-2, API-AUTH (tokens, me/tokens, PATCH me), W23.5 (API) | erledigt | `m0-b7-tokens` → `m0` (`2facb51`) | 19.12.2026 | 2 Review-Runden, danach 2 Hinweise behoben. Eigene Prüfung am Branch-Stand `477e459`: `clean check` grün, 397 / 226 / 226 Tests (H2 / MariaDB / PostgreSQL), 0 Fehler, Zeilen 96,5 % (1449/1502), Zweige 90,8 % (660/727); Stichproben `AccessTokenService`, `AccessTokenFilter`, `EndpointAccess`, `TimePrecision`; Backend nach dem Merge identisch mit dem geprüften Branch. D14–D16. Bringt für alle Module: `common.api.Patch`, Datumsbereich 1900–9999 (`TimePrecision`), `@AuthenticatedEndpoint(sessionOnly)`, `AccessTokenService.revokeAllOf`. Nicht geprüft: erzeugte TypeScript-/Kotlin-Clients, andere Zeitzonen als Europe/Berlin und UTC. |
| M0-B8 | Backend-Nachträge aus den Reviews von B4, B5, W1a und W1b: Antworten ohne `null`, doppelte Eigenschaftsnamen, Sprache sofort gültig, eigener Passwortwechsel beendet Sitzungen, Cookie-Laufzeit und -Erneuerung, Vertragstreue (Erfolgsstatus, `GET /me/views`), ArchUnit-Regeln | API-C, Q-SEC-2/3, Q-I18N, D15, D22 | erledigt | `m0-b8-backend-followups` | 20.12.2026 | 2 Review-Runden + kleine Runde; siehe Abschnitt 1 |
| M0-B9 | Erststart unter Gleichzeitigkeit: `KeysBootstrap` wiederholt nach einer Kollision nur einmal (zufällig roter Test `ShippedKeysIT` auf MariaDB); `SecurityBootstrap` auf dasselbe Muster prüfen | Q-I18N-7, FM-K-2 | offen | | | aufgefallen beim Merge von W1b am 20.12.2026 |
| M0-B4 | Benutzerverwaltung: Benutzer, Rollen, Token je Benutzer, letzter Administrator, QR-Kopplung | Q-SEC-3/5/6/7, API-AUTH (users, roles, permissions, pairing), W24 (API), W24.4 | erledigt | `m0-b4-user-admin` | 19.12.2026 | D3, D4, D5; Format des Kopplungs-QR-Codes: `grocman:pair?code=…&server=…` |
| M0-B5 | Einstellungen und Dateiablage: `setting` global/je Benutzer, verschlüsselte Geheimnisse, Zeitzone/Währung, `stored_file` | FM-SET, Q-SEC-9, Q-NF-5, E6, API-C-10, API-BASE (settings), W23 (API, Reiter Allgemein und System) | erledigt | `m0-b5-settings-files` | 19.12.2026 | SMTP-Test und Barcode-Test folgen in M2 bzw. M1  Merge `02a07aa`; geprüft auf dem zusammengeführten Stand: 868 / 459 / 459 Tests, Zeilen 97,2 % (3490/3591), Zweige 92,6 % (1435/1550). |
| M0-B6 | Schlüssel: Schlüsselarten, Buchungstypen, Schlüssel, mitgelieferte Daten | FM-K-1/2/3, FM-BK-4 (Zuordnung), Q-I18N-7, API-BASE (key-types, booking-types), W22 (API) | erledigt | `m0-b6-keys` → `m0` (`38661cb`) | 19.12.2026 | 3 Review-Runden (Runde 2: nichts blockiert, Lasttest auf allen drei Datenbanken ohne 500 und ohne Deadlock; Runde 3: drei Kleinigkeiten). Eigene Prüfung auf dem zusammengeführten Stand (B7 + B2 + B6): `clean check` grün, 632 / 331 / 331 Tests (H2 / MariaDB / PostgreSQL), 0 Fehler, Zeilen 97,4 % (2652/2723), Zweige 92,0 % (1030/1120); `KeyTypeRepository` (Sperren) gelesen. Erster Lauf nach dem Merge scheiterte am Namensmuster der Textschlüssel (`TextKeyConsistencyTest` aus B2); Textschlüssel der mitgelieferten Schlüssel beim Merge umbenannt in `common.key.<ART>_<KÜRZEL>`. D17, D18. Für spätere Module: `BookingTypeService.setup(type)`, `BookingKeyService.findShipped(ShippedKey…)`, `KeyUsageCounter` (Zähler „Anzahl Buchungen" ab M2, „Anzahl Lebensmittel" ab M1; müssen billige, indizierte Abfragen sein). Nicht geprüft: echter HTTP-Lauf (nur MockMvc), Verhalten mit echten Zählern. |
| M0-W1a | Web-Rahmen I: Vite/Vue/OpenVue (gekapselt in `shared/ui`), erzeugter API-Client mit CSRF und Fehlerbehandlung, Texte vom Server mit Sprachwechsel (Texte als reiner Text, D20), Anmeldung mit erzwungenem Passwortwechsel, Rahmen mit Navigation nach Rechten, Farbschema (lokal gemerkt), Formatierer für Zahlen und Daten, ESLint, `vue-tsc`, Abdeckungsschwelle, Prüfung der Textschlüssel | W00.1/2/3, W01.1/2/3, Q-I18N-3/6/8, Q-SEC-7, Q-UX-1/6, Q-QA-2/6 | erledigt | `m0-w1a-web-shell` | 19.12.2026 | D10, D20; W00.4/W00.5 (Suche, Glocke) als Platzhalter bis M1/M2; Texte in `i18n/web-app_{en,de}.properties`; Auslieferung durch das Backend kommt mit I1b; Playwright (Q-QA-5) mit M0-R |
| M0-W1b | Web-Rahmen II: gemeinsame Bausteine für Tabellen (Sortieren, Spaltenauswahl, seitenweises Laden, CSV-Export, gemerkte Filter und Spalten je Benutzer über `/me/views`) und Formulare (Prüfung am Feld, Feldfehler vom Server, Rückfrage bei ungespeicherten Änderungen); Farbschema am Benutzer | W00.6, W00.7, Q-UX-2, Q-UX-6 (je Benutzer) | erledigt | `m0-w1b-web-building-blocks` | 20.12.2026 | nach W1a und B5 |
| M0-W2 | Schlüssel-Dialog | W22.1–W22.4 | offen | | | W22.4-Absprung in die Massenpflege ab M1 |
| M0-W3 | Benutzer und Rollen, Profil (Sprache, Farbschema, Passwort, eigene Token, QR-Code für die App) | W24.1–W24.4, W23.5 | in Arbeit | `m0-w3-users-profile` | 20.12.2026 | |
| M0-W4 | Sprachen und Texte | W25.1–W25.5 | in Arbeit | `m0-w4-texts` | 20.12.2026 | |
| M0-W5 | Einstellungen: Rahmen mit Reitern, Allgemein, System | W23.1, W23.4, FM-SET (Allgemein, System, je Benutzer) | in Arbeit | `m0-w5-settings` | 20.12.2026 | übrige Reiter mit ihren Meilensteinen |
| M0-A1 | App-Rahmen: Gradle-Projekt, Navigation, Farbschema, Texte vom Server mit eingebautem Rückfall, Anmeldung, Token im Keystore, Entsperren mit Biometrie, App-Einstellungen, Kover-Schwelle, Lint | A00.1/2/3/5/8/9/11, A01.1/2/6, Q-I18N-4, Q-SEC-11, Q-QA-2/6 | erledigt | `m0-a1-android-shell` | 20.12.2026 | D5, D7, D23; A01.1 QR-Anmeldung folgt mit dem Scanner (M4); Biometrie → wartet auf Praxistest |
| M0-I1a | Betrieb I: Dockerfile, Compose für Betrieb und Test (`grocman-app`, `-db`, `-backup`, `-adminer`, `-mailpit`), `.env.example`, README en/de, Gerüst `docs/en`, `docs/de` mit Gleichheitsprüfung | E1, E3, Pflichtenheft 3.3/3.4, Q-DOC-1/2 (Gerüst), Q-NF-4 | erledigt | `m0-i1a-deploy` (in `m0`: `1ad97c7`) | 18.12.2026 | 2 Review-Runden (2 Fehler, 7 Lücken behoben; Runde 2 von mir nachgeprüft). Eigener Lauf: Image gebaut, Test-Stack (4 Dienste healthy, MariaDB 12.3.4, App als Benutzer 10001), Betriebs-Stack mit lokalem Image (3 Dienste healthy, erste Sicherung beim Start, `backup now`, `backup health`), `scripts/check-docs.sh` grün. Sicherungsskript steht inline in der Compose-Datei (muss allein einfügbar sein). Nicht prüfbar: openmediavault-Plugin, Bezug von GHCR, ARM. Fehlersuche-Tabelle in `operations.md` zitiert Startmeldungen aus B3 – bei Änderung dort nachziehen. |
| M0-I1c | Sicherung als eigenes Image `grocman-backup` (Skript `deploy/backup/backup.sh` statt 180 Zeilen in der Compose-Datei), wiederholbarer Test der Zeitplanlogik | Pflichtenheft 3.4 | erledigt | `m0-i1c-backup-image` (in `m0`) | 19.12.2026 | 1 Review-Runde (keine Fehler/Lücken, 6 Hinweise behoben). Eigene Prüfung: Image gebaut, `deploy/backup/test.sh` 102 bestanden, Doku-Prüfung grün, Compose-Datei 100 Zeilen ohne Skript. Nachgeholt am 19.12.: Datenbank und Sicherungsdienst mit dem endgültigen Image gestartet (beide healthy, erste Sicherung beim Start, `backup now`, Dateien nur für root lesbar, kein anonymes Volume; Datenbank gestoppt → `BACKUP FAILED`, `backup health` meldet Fehler; Stoppen 1,2 s). | Auf Wunsch des Auftraggebers (18.12.2026: „Eigenes Image ist ok"); Verhalten unverändert |
| M0-I1b | Betrieb II: GitHub-Workflows (Test, Web-Build, signiertes APK, beide Images (`grocman`, `grocman-backup`) nach GHCR), Auslieferung der Web-Oberfläche durch das Backend (statische Dateien, Rückfall auf `index.html`, Freigabe in der Filterkette) und Einbettung von Web und APK in das Image | E1, E3, Pflichtenheft 3.4, Q-SEC-1, W01.1 | im Review | `m0-i1b-ci-delivery` | 20.12.2026 | ab `m0` `d1f2b73`; CI erst nach dem ersten Push prüfbar; Ende-zu-Ende-Tests (Q-QA-5) folgen ab M1 mit den ersten Fachabläufen, Anmeldung und Sprachwechsel im Meilenstein-Review |
| M0-R | Meilenstein-Review: Build von Grund auf, Stack starten, Anmeldung Web/App, Sprachwechsel, Schwellen, Image | „Fertig, wenn" M0 | offen | | | |

## 5. Wartet auf Praxistest

| Punkt | Kennung | Meilenstein | Prüfanleitung | Status |
|---|---|---|---|---|
| Entsperren mit Fingerabdruck/Gesicht, Verfall des Schlüssels bei neuem Fingerabdruck | A00.11, Q-SEC-11 | M0 | `Planung/Pruefanleitungen/M0-App-Rahmen.md` (APK aus `android/app/build/outputs/apk/debug/` bzw. später aus der CI) | wartet auf Praxistest |
| Kamera-Scan von Barcode und QR-Etikett | A00.4, A00.10 | M4 | | offen |
| Spracherkennung in der Küche | FM-CK-11, Pflichtenheft 8.2 | M7 | | offen |
| Etikettendruck auf echtem Bogen | FM-QR-4/5 | M1 | | offen |
| Timer-Alarm bei gesperrtem Gerät | A03.7 | M7 | | offen |
| Kassenbon: Erkennung und Deutung mit echten Bons der eigenen Märkte (Foto mit dem eigenen Gerät, Scan/PDF im Web) | FM-RC-2 bis FM-RC-4, A08.8, W28, Pflichtenheft 8.5 | M5 | | offen |

## 6. Was nicht geprüft werden konnte

- Neu erzeugtes `GrocMan-Planung.pdf`: Seitenzahl (126) und Größe stimmen mit der Vorfassung überein; die Seiten selbst
  wurden nicht angesehen (kein PDF-Renderer auf dem Rechner).
