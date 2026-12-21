# GrocMan (GMS) – Pflichtenheft und Feinplanung

Stand: 19.12.2026 · Grundlage: [Lastenheft](Lastenheft.md) · Status: Entwurf zur Abnahme; alle offenen Punkte entschieden (Abschnitt 8) · Nachtrag vom 19.12.2026: Kassenbon und Preisverlauf (Abschnitt 8.5)

Dieses Pflichtenheft beschreibt, **wie** GrocMan die Anforderungen des Lastenhefts umsetzt. Es besteht aus fünf Teilen:

| Teil | Datei | Inhalt |
|---|---|---|
| 0 | dieses Dokument | Ziel, Technologieentscheidungen, Architektur, Querschnittsthemen, Meilensteine, Entscheidungen zu den offenen Punkten |
| 1 | [Pflichtenheft-1-Fachmodell](Pflichtenheft-1-Fachmodell.md) | Datenmodell und Fachregeln (Einheiten, Bestand, Buchungen, Einkauf, Rezepte, Kochen) |
| 2 | [Pflichtenheft-2-Web](Pflichtenheft-2-Web.md) | Alle Web-Dialoge W01–W28, mit Skizzen W01–W27 |
| 3 | [Pflichtenheft-3-Android](Pflichtenheft-3-Android.md) | Alle App-Dialoge mit Skizzen A01–A08 |
| 4 | [Pflichtenheft-4-REST-API](Pflichtenheft-4-REST-API.md) | Konventionen und Endpunkte der REST-API |

Dazu: [Umsetzungsprompt](Umsetzungsprompt.md) (Anweisung für die Umsetzung auf einem anderen Rechner) und der Ordner `skizzen/` (PNG-Skizzen, Logo-Entwurf, Quellen unter `skizzen/quelle/`).

**Lesehinweise**

- Anforderungen tragen Kennungen (`Q-…` Querschnitt, `FM-…` Fachmodell, `W03.2` Web-Dialog, `A02.1` App-Dialog, `API-…`). Die Umsetzung und die Reviews beziehen sich auf diese Kennungen.
- Die Skizzen zeigen Aufbau und Inhalt der Dialoge, nicht das endgültige Design. Bei Widersprüchen gilt der Text.
- „Muss“ ist der Normalfall. Was nur „Kann“ ist, steht ausdrücklich als **(Kann)** da.
- Fachbegriffe deutsch, Bezeichner (Tabellen, Klassen, Endpunkte) englisch – so wie sie im Code heißen sollen.

---

## 1. Ziel und Abgrenzung

GrocMan ersetzt Grocy als Vorratsverwaltung des Haushalts und nimmt mittelfristig die Cookbook-App (Rezepte, Wochenplan, Kochen) in sich auf. Drei Teile: Backend mit REST-API, Web-Oberfläche mit vollem Funktionsumfang, Android-App für die Arbeit in Küche, Keller und Markt.

Symbol: eine Zwiebel mit geöffnetem Maul im Stil eines Arcade-Spielers. Entwurf: `skizzen/logo.svg`.

![Logo-Entwurf](skizzen/logo.svg)

**Was GrocMan besser machen soll als Grocy** (aus dem Lastenheft abgeleitet):

1. Packungsgrößen hängen am Barcode, nicht nur am Lebensmittel (barcode-spezifische Umrechnung).
2. Zustände wie „gekocht“ mit eigener Haltbarkeit, ausgelöst durch frei pflegbare Aktionen.
3. „Zu kühlen ab“ als zweites Datum neben dem MHD, mit Hinweis und E-Mail.
4. Lagerort-Typ „Kühlung“ neben „Gefrier“: Was in der Kühlung liegt, steht der Resteverwertung per REST zur Verfügung.
5. Massenpflege der Stammdaten in einer Tabelle.
6. Einkaufszettel je Einkaufsstätte, mit eigener Reihenfolge der Produktgruppen und Prüfliste „vor dem Einkauf“.
7. Kochen Schritt für Schritt mit Abbuchung je Schritt, Timern und Notizen.
8. Trennen, Mischen und Zustandsänderung von Beständen als eigene Buchungen.
9. QR-Etiketten im Sammeldruck auf beliebige Etikettenbögen, mit Kurztext unter jedem Code.
10. Gekochte Gerichte als Bestand („2 Portionen Mung Dal im Kühlschrank“) und farbige Kennzeichen an Lebensmitteln.
11. Kassenbon fotografieren statt Preise abtippen: Vergleich mit dem Einkaufszettel, Übernahme der Preise und Preisverlauf je Lebensmittel.

**Nicht Teil des Systems** (Lastenheft 3): Batterieverwaltung, Hausarbeit, Ausstattung, Aufgaben. Ebenfalls nicht geplant: direkte Ansteuerung von Etikettendruckern (gedruckt wird über PDF), ein Ernährungstagebuch (Nährwerte werden gespeichert, der Verzehr wird nicht ausgewertet), einzeln geführte Vorratsbehälter (siehe 8.1), mehrere Haushalte (Mandanten) in einer Installation.

---

## 2. Technologieentscheidungen

Das Lastenheft verlangt für Web und Android einen Vergleich. Er steht unten; **entschieden ist: Vue 3 für das Web und Kotlin mit Jetpack Compose für Android** (Lastenheft Kapitel 5, O1 und O2).

### 2.1 Web-Frontend

Was die Anforderungen von der Technik verlangen:

- Kommunikation ausschließlich über die REST-API (Lastenheft 1.2).
- Tabellarische Massenpflege mit bearbeitbaren Zellen, Mehrfachauswahl, Einfügen aus der Zwischenablage.
- Sprachwechsel ohne Neuladen, Texte aus der Datenbank.
- Ziehen und Ablegen (Reihenfolge der Produktgruppen, Wochenplan, Rezeptschritte).
- Kochmodus mit mehreren Timern, die Seitenwechsel und Neuladen überstehen; Bedienung am Tablet.
- Barcode per Kamera oder Handscanner (Tastatureingabe).
- Wartbar für einen Entwickler mit Java-Schwerpunkt; Testabdeckung über 90 %.

| Kriterium | Thymeleaf + htmx | Vaadin Flow | Angular | Vue 3 | React |
|---|---|---|---|---|---|
| Nur über REST-API | ✗ Seiten entstehen im Backend, die API wäre nur Beiwerk | ✗ UI-Zustand liegt im Server, REST wird umgangen | ✓ | ✓ | ✓ |
| Massenpflege-Tabelle | mühsam, viel eigenes JavaScript | ✓ sehr gutes Grid | ✓ (PrimeNG, AG Grid) | ✓ (PrimeVue DataTable) | ✓ (viele Bibliotheken) |
| Sprachwechsel on the fly, Texte aus DB | nur mit Neuladen | ✓, aber über Server-Roundtrip | ✓ (Transloco) | ✓ (vue-i18n) | ✓ (i18next) |
| Timer, Ziehen/Ablegen, Kamera | eigenes JavaScript neben den Templates | Timer/Kamera nur über Zusatzkomponenten | ✓ | ✓ | ✓ |
| Betrieb am Tablet bei wackligem WLAN | jede Aktion braucht den Server | jede Aktion braucht den Server, Sitzung reißt ab | ✓ | ✓ | ✓ |
| Einstieg für Java-Entwickler | sehr leicht (bekannt aus Cookbook) | sehr leicht (nur Java) | mittel: TypeScript, DI, RxJS/Signals – strukturell nah an Spring | leicht: wenig Konzepte, Einzeldatei-Komponenten | mittel: viele freie Entscheidungen (Router, State, Formulare) |
| Umfang Code / Boilerplate | klein | klein | groß | klein | mittel |
| Vorgaben durch das Framework | – | hoch | hoch (ein Weg für alles) | mittel (offizielle Bibliotheken für Router, State) | gering (Disziplin nötig) |
| Tests | Server-Tests | Server-Tests, UI-Tests schwer | Jasmine/Jest, Testbed | Vitest, Testing Library | Vitest/Jest, Testing Library |
| Risiko | passt nicht zu den Anforderungen | Lizenz für einzelne Pro-Komponenten, enge Bindung | halbjährliche Hauptversionen | kleinere Community als React | Architektur verwildert leichter |

**Bewertung:** Thymeleaf und Vaadin scheiden aus, weil die Oberfläche dann nicht über die REST-API arbeitet und die interaktiven Dialoge (Massenpflege, Kochmodus) gegen die Technik gebaut werden müssten. Unter den drei Single-Page-Frameworks sind alle fachlich geeignet.

**Entscheidung: Vue 3 mit TypeScript**, gebaut mit Vite, Komponenten aus PrimeVue (DataTable mit Zellbearbeitung, Kalender, Dialoge, Drag-and-drop), Pinia für Zustand, Vue Router, vue-i18n für Texte, Vitest + Testing Library für Tests, API-Client aus der OpenAPI-Beschreibung erzeugt.
Gründe: geringster Umfang bei gleicher Leistung, offizielle Bausteine statt freier Auswahl, leicht lesbare Komponenten, schnelle Tests. Angular wäre die Wahl gewesen, wenn die strengere Struktur (Module, DI, ein vorgegebener Weg) wichtiger wäre als wenig Code; React lässt für einen Einzelentwickler die meisten Architekturentscheidungen offen.

Die Web-Oberfläche wird als statische Dateien gebaut und vom Backend-Container mit ausgeliefert (ein Image, eine Adresse, keine CORS-Konfiguration). Sie bleibt trotzdem ein reiner REST-Client.

Für die Texterkennung von Kassenbons im Browser (FM-RC-2, E15) kommt eine frei lizenzierte Erkennung auf WebAssembly-Basis hinzu (z. B. tesseract.js); ihre Sprachdaten werden mit der Anwendung ausgeliefert und erst beim Öffnen des Dialogs geladen, nichts kommt von fremden Servern. Das Preis-Diagramm (W04.9) nutzt die Diagramm-Komponente der Komponentenbibliothek.

### 2.2 Android-App

Was die Anforderungen verlangen: Barcode- und QR-Scan mit der Kamera in jedem Lebensmittelfeld, Anmeldung mit Biometrie, mehrere Timer mit Meldung und Signalton auch bei gesperrtem Gerät, Sprung aus der Meldung zum Rezeptschritt, Sprachaufnahme, Bedienung mit großen Piktogramm-Schaltflächen, Einkaufszettel im Markt auch ohne Netz.

| Kriterium | Kotlin + Jetpack Compose (nativ) | Flutter | Web-App in Hülle (Capacitor) | Reine PWA | Kotlin Multiplatform + Compose |
|---|---|---|---|---|---|
| Timer im Hintergrund, Alarm, Meldung mit Aktionen | ✓ volle Kontrolle (AlarmManager, Foreground Service) | ✓ über Plugins | eingeschränkt, Plugins nötig | ✗ unzuverlässig | ✓ |
| Barcode- und QR-Scan | ✓ CameraX + ML Kit, schnell | ✓ Plugin | mittel, langsamer | langsam, browserabhängig | ✓ |
| Biometrie, Schlüssel im Gerät | ✓ BiometricPrompt + Keystore | ✓ Plugin | Plugin | nur über WebAuthn, anderer Ablauf | ✓ |
| Sprachaufnahme, Spracherkennung | ✓ | ✓ Plugin | Plugin | eingeschränkt | ✓ |
| Offline-Einkaufszettel | ✓ Room + WorkManager | ✓ | möglich | möglich | ✓ |
| Wiederverwendung | Code und Erfahrung aus der Cookbook-App (Kotlin, Compose, Retrofit) | keine, neue Sprache (Dart) | Web-Code teilweise | Web-Code ganz | wie nativ, zusätzlich iOS möglich |
| Aufwand | mittel | mittel bis hoch | niedrig, aber Kompromisse bei jeder Gerätefunktion | niedrig | höher, ohne iOS-Bedarf kein Nutzen |

**Entscheidung: nativ mit Kotlin und Jetpack Compose.** Die geforderten Gerätefunktionen sind genau die, bei denen Hüllen und PWAs schwächeln, und die Cookbook-App liefert erprobte Bausteine (Kochansicht, Notizen, API-Anbindung). Flutter und Kotlin Multiplatform lohnen nur, wenn später eine iOS-App gewünscht ist.

Bausteine: Compose + Navigation, Hilt, Retrofit + kotlinx.serialization, Room (Zwischenspeicher und Postausgang), WorkManager (Abgleich, Meldungen abholen), CameraX + ML Kit Barcode (gebündeltes Modell, kein Cloud-Dienst; liest EAN/UPC und QR), ML Kit Texterkennung für Kassenbons (gebündeltes Modell für lateinische Schrift, kein Cloud-Dienst; A08.8), AlarmManager + Foreground Service (Timer), DataStore, Android Keystore für das Geräte-Token, BiometricPrompt für die Entsperrung (A00.11). Mindestversion Android 8.0 (API 26), Ziel: jeweils aktuelle API.

### 2.3 Backend

Vom Lastenheft vorgegeben: Spring Boot in aktueller Version, Java 25 LTS, MariaDB als Standard, alle von Hibernate unterstützten Datenbanken, REST-API.

| Thema | Entscheidung | Begründung |
|---|---|---|
| Build | Gradle (Kotlin DSL), Wrapper im Repo | wie Cookbook |
| Persistenz | Spring Data JPA / Hibernate, **kein natives SQL**, nur JPQL/Criteria | Voraussetzung für Datenbankunabhängigkeit |
| Schema-Migration | **Liquibase** mit YAML-Changelogs in abstrakten Datentypen | Flyway-SQL (wie in Cookbook) wäre an MariaDB gebunden |
| Nachweis Datenbankunabhängigkeit | Integrationstests gegen MariaDB (Referenz), PostgreSQL und H2 | „alle Hibernate-Datenbanken“ lässt sich nicht vollständig testen; drei verschiedene Dialekte decken Abweichungen zuverlässig auf |
| API-Beschreibung | springdoc-openapi, Swagger-UI unter `/swagger-ui`, `openapi.json` wird im Build erzeugt und ist Quelle für die Clients | ein Vertrag für Web, App und Skripte |
| Sicherheit | Spring Security; Web: Sitzungs-Cookie + CSRF; App und Skripte: persönliche Zugriffstoken (`Authorization: Bearer`) | siehe Q-SEC |
| Zuordnung DTO ↔ Entität | handgeschriebene Mapper oder MapStruct – einheitlich je Modul | keine Entitäten in der API |
| Architekturprüfung | ArchUnit-Tests für Modulgrenzen | hält den Monolithen sauber |
| Etiketten | PDF-Erzeugung im Backend mit frei lizenzierten Bibliotheken (z. B. Apache PDFBox für das PDF, ZXing für den QR-Code) | exakte Millimetermaße unabhängig vom Browser; auch per REST nutzbar (FM-QR-4) |
| Zeit, Geld, Mengen | `Instant` (UTC) für Zeitpunkte, `LocalDate` für MHD, `BigDecimal` für Mengen (4 Nachkommastellen) und Preise | keine Rundungsfehler |

### 2.4 Weitere Grundsatzentscheidungen

| Nr. | Entscheidung | Kurzbegründung |
|---|---|---|
| E1 | Ein Git-Repository `grocman` (Monorepo) mit `backend/`, `web/`, `android/`, `deploy/`, `docs/`, `Planung/`, `schema/`, `scripts/`; öffentlich wie Cookbook, Keystore und Geheimnisse nur als Secrets (O3) | ein Stand, eine Pipeline, kostenlose Actions |
| E2 | Paket- und App-Kennung `de.tiktak.grocman` | Hausstandard |
| E3 | Ein Docker-Image `grocman` (Backend + Web + APK-Download) | einfache Installation auf openmediavault |
| E4 | Zustand ist eine Eigenschaft des **Bestandssatzes**, kein eigenes Lebensmittel | „Ei, gekocht“ bleibt ein Ei: ein Stammsatz, ein Mindestbestand, eine Einkaufsposition (FM-ST) |
| E5 | Oberflächentexte liegen in der Datenbank, Standardtexte werden mit der Anwendung ausgeliefert und beim Start abgeglichen | Lastenheft 4.1; Updates bringen neue Texte mit, ohne geänderte zu überschreiben (Q-I18N) |
| E6 | Dateien (Logos, Produktbilder, Sprachnotizen) liegen in der Datenbank | eine Sicherung enthält alles; Mengen sind klein |
| E7 | Timer laufen im jeweiligen Gerät (Browser bzw. App), nicht im Server | funktionieren ohne Netz; kein Echtzeitkanal nötig |
| E8 | Die App arbeitet online; nur der Einkaufszettel und ein laufender Kochvorgang funktionieren ohne Netz (Postausgang, späterer Abgleich) | im Markt und im Keller ist das Netz schlecht; vollständiger Offline-Betrieb wäre unverhältnismäßig |
| E9 | Buchungen werden nie geändert oder gelöscht; Korrektur nur durch Storno (Gegenbuchung) | nachvollziehbares Journal (FM-BK) |
| E10 | Grocy- und Cookbook-Daten kommen über deren REST-APIs, nicht über Datenbankdateien | stabilere Schnittstelle, wiederholbar (FM-IMP) |
| E11 | Tara über **Behälterarten** (Stammsatz mit Leergewicht); einzelne Behälter werden nicht geführt; ein Behälter = ein Bestandssatz | beantwortet O5, Begründung in 8.1 (FM-CT) |
| E12 | Sprachnotizen werden als **Text** gespeichert; die Aufnahme ist nur eine befristete Sicherung | beantwortet O6, Begründung in 8.2 (FM-CK-11) |
| E13 | Barcode-Dienste über eine Anbieter-Schnittstelle und frei konfigurierbare JSON-Dienste; keine nachladbaren Programm-Plugins | beantwortet O9, Begründung in 8.3 (FM-BC) |
| E14 | QR-Code-Inhalt `grocman:p:<Nummer>` ohne Serveradresse; Etiketten als PDF aus dem Backend | Etiketten bleiben nach einem Serverumzug gültig (FM-QR) |
| E15 | Kassenbons werden **im Gerät** erkannt (App: gebündeltes Modell, Web: im Browser) und **nur im Server** gedeutet; digitale Bons (PDF mit Text) liest der Server direkt; kein Cloud-Dienst, keine Texterkennung im Server-Image | beste Erkennung dort, wo fotografiert wird; der Server bleibt reines Java und auf jeder Plattform testbar; eine Deutung für alle Wege, geprüft mit aufgezeichneten Beispielen (8.5, FM-RC-2) |
| E16 | Preise sind eigene Einträge (`product_price`), nicht nur Felder der Buchung | Verlauf auch für nicht geführte Lebensmittel und für Bons ohne Buchung; Buchungen bleiben unverändert (E9, FM-PR) |

---

## 3. Architektur

### 3.1 Überblick

```
 Browser (Vue 3)  ─┐
 Android-App      ─┼──  HTTPS, /api/v1  ──►  grocman-app (Spring Boot)  ──►  grocman-db (MariaDB)
 Skripte / Claude ─┘                          │  liefert auch /  (Web) und /android (APK)
                                              ├──►  SMTP (Hinweis-Mails)
                                              └──►  Barcode-Dienste (Open Food Facts, opengtindb.org …)
```

### 3.2 Backend-Module

Modularer Monolith, Pakete nach Fachmodul unter `de.tiktak.grocman`. Paketnamen stehen im Singular (Vorgabe vom 21.12.2026). Jedes Modul hat `api` (Controller, DTOs), `domain` (Entitäten, Services, Regeln) und `persistence` (Repositories). Module greifen nur über die Services anderer Module zu, nie auf fremde Repositories (ArchUnit prüft das).

| Modul | Inhalt |
|---|---|
| `masterdata` | Lebensmittel mit Nährwerten und Kennzeichen, Barcodes, Preisverlauf, Mengeneinheiten, Umrechnungen, Lagerorte, Behälterarten, Einkaufsstätten, Produktgruppen, Zustände, Aktionen, Zustandswechsel |
| `label` | QR-Codes, Etikettenformate, Sammeldruck als PDF |
| `stock` | Bestandssätze, Buchungen (Journal), Buchungslogik, Bestandsübersicht, Resteverwertung |
| `inventory` | Inventuren |
| `shopping` | Einkaufszettel, Prüfliste, Verbuchen, Kassenbons mit Deutung, Zuordnung und Vergleich |
| `recipe` | Rezepte, Kategorien, Zutaten-Zuordnung (Aliasse), Rezeptimport |
| `mealplan` | Wochenplan |
| `cooking` | Kochvorgänge, Schrittabschluss, Notizen |
| `key` | Schlüsselarten und Schlüssel |
| `notification` | Hinweise, E-Mail, Abholung durch die App |
| `barcode` | Barcode-Suche bei externen Diensten (Anbieter-Schnittstelle, konfigurierbare Dienste) |
| `importing` | Import aus Grocy und Cookbook |
| `setting` | Einstellungen |
| `i18n` | Sprachen und Texte |
| `security` | Benutzer, Rollen, Anmeldung, Zugriffstoken |
| `file` | Dateiablage |
| `common` | Fehlerbehandlung, Zeit, Prüfungen, technische Basis |

### 3.3 Verzeichnisstruktur des Repositories

```
grocman/
  backend/      Spring-Boot-Anwendung (Gradle)
  web/          Vue-Anwendung (Vite); Build landet in backend/…/static
  android/      Android-App (Gradle)
  deploy/       docker-compose.yml (Betrieb), docker-compose.dev.yml (Test mit DB-Oberfläche), .env.example
  docs/         Dokumentation englisch und deutsch (docs/en, docs/de)
  Planung/      Lastenheft, Pflichtenheft, Skizzen, Umsetzungsprompt, Umsetzungsstand
  schema/       JSON-Schemas für Rezept und Wochenplan (Skript-Schnittstelle)
  scripts/      grocman.ps1 (Ersatz für cookbook.ps1 und grocy.ps1)
  .github/      Workflows (Test, Build, Image, APK)
  CLAUDE.md, README.md, README.de.md
```

### 3.4 Betrieb

| Container | Zweck | Betrieb | Test |
|---|---|---|---|
| `grocman-app` | Backend + Web + APK | ✓ | ✓ |
| `grocman-db` | MariaDB (aktuelle LTS-Version) | ✓ | ✓ |
| `grocman-backup` | tägliche Datenbanksicherung in ein Volume | ✓ | – |
| `grocman-adminer` | Datenbank-Oberfläche (Adminer) | – | ✓ |
| `grocman-mailpit` | fängt Test-Mails ab, Weboberfläche zum Ansehen | – | ✓ |

Alle Dienste haben feste Containernamen (`container_name`). Konfiguration über Umgebungsvariablen (Datenbankzugang, Port, Erstanmeldung, Schlüssel für verschlüsselte Einstellungen); alles Übrige wird in der Oberfläche gepflegt. GitHub Actions testen, bauen das signierte APK, betten es ins Backend ein und schieben das Image nach GHCR. Auf dem Server wird die Compose-Datei wie bei Cookbook in das OMV-Compose-Plugin eingefügt.

---

## 4. Querschnittsanforderungen

### 4.1 Mehrsprachigkeit (Q-I18N)

- **Q-I18N-1** Alle Texte der Oberflächen (Web, App) und des Servers (Fehlermeldungen, E-Mails) liegen in der Tabelle `ui_text` (Schlüssel, Sprache, Text, Kennzeichen „geändert“).
- **Q-I18N-2** Mitgeliefert werden Englisch (Rückfallsprache) und Deutsch. Die Standardtexte liegen als Dateien im Backend (`i18n/texts_en.properties`, `texts_de.properties`, getrennt nach Bereich `web.`, `android.`, `server.`). Beim Start werden fehlende Schlüssel ergänzt und unveränderte Standardtexte aktualisiert; vom Benutzer geänderte Texte bleiben erhalten.
- **Q-I18N-3** `GET /api/v1/i18n/{locale}?scope=web|android` liefert alle Texte einer Sprache mit ETag. Web und App laden sie beim Start und beim Sprachwechsel; der Wechsel wirkt sofort, ohne Neuladen bzw. Neustart.
- **Q-I18N-4** Die App enthält die Standardtexte zusätzlich als Ressourcen (`values/`, `values-de/`), damit Anmeldung und Offline-Betrieb ohne Server lesbar sind; Servertexte überlagern sie.
- **Q-I18N-5** Weitere Sprachen lassen sich in der Oberfläche anlegen (W25). Fehlt ein Text, gilt Englisch. Platzhalter (`{0}`) werden beim Speichern gegen den englischen Text geprüft.
- **Q-I18N-6** Zahlen, Daten und Mengen werden nach der gewählten Sprache formatiert (de: `1.250,5 g`, `18.12.2026`).
- **Q-I18N-7** Stammdaten (Namen von Lebensmitteln, Lagerorten, Rezepten) sind Benutzerdaten und werden nicht übersetzt. Mitgelieferte Stammdaten (Grundeinheiten, Schlüssel, Rollen) werden bei der Erstinstallation in der Installationssprache angelegt.
- **Q-I18N-8** Im Quellcode stehen keine Benutzertexte. Ein Test prüft, dass jeder verwendete Schlüssel in Englisch und Deutsch vorhanden ist.

### 4.2 Sicherheit, Benutzer und Rollen (Q-SEC)

- **Q-SEC-1** Jeder Zugriff erfordert eine Anmeldung, ausgenommen Anmeldeseite, Texte der Anmeldeseite, Health-Check und APK-Download.
- **Q-SEC-2** Web: Anmeldung mit Benutzername und Passwort, Sitzung über ein HttpOnly-Cookie (`SameSite=Strict`), CSRF-Schutz über Token im Header. „Angemeldet bleiben“ verlängert die Sitzung auf 30 Tage. Sitzungen liegen in der Datenbank und überstehen einen Neustart.
- **Q-SEC-3** App und Skripte: persönliche Zugriffstoken. Die App erhält ihr Token bei der Anmeldung (`POST /api/v1/auth/tokens` mit Gerätename); Skripte bekommen ihres in der Benutzerverwaltung (W24). Gespeichert wird nur ein Hash; Token sind einzeln widerrufbar und zeigen „zuletzt benutzt“.
- **Q-SEC-4** Passwörter werden mit Argon2 oder BCrypt gehasht. Fünf Fehlversuche sperren die Anmeldung dieses Benutzers für fünf Minuten.
- **Q-SEC-5** Rechte sind fest definiert, Rollen sind frei pflegbare Bündel von Rechten, Benutzer haben eine oder mehrere Rollen. Rechte: `STOCK_READ`, `STOCK_BOOK`, `STOCK_REVERSE`, `SHOPPING_READ`, `SHOPPING_WRITE`, `INVENTORY_READ`, `INVENTORY_WRITE`, `RECIPE_READ`, `RECIPE_WRITE`, `MEALPLAN_READ`, `MEALPLAN_WRITE` (einschließlich Kochen), `MASTERDATA_READ`, `MASTERDATA_WRITE`, `KEYS_WRITE`, `JOURNAL_READ`, `SETTINGS_ADMIN` (Einstellungen, Texte, Import), `USER_ADMIN`.
- **Q-SEC-6** Mitgelieferte Rollen: Administrator (alles, nicht änderbar), Haushalt (alles außer Stammdaten schreiben, Einstellungen, Benutzer), Nur lesen, API-Client (lesen, buchen, Einkauf, Rezepte, Wochenplan).
- **Q-SEC-7** Die Oberflächen blenden aus, was der Benutzer nicht darf; maßgeblich ist die Prüfung im Backend (403).
- **Q-SEC-8** Beim ersten Start wird ein Administrator aus Umgebungsvariablen angelegt; das Passwort muss bei der ersten Anmeldung geändert werden.
- **Q-SEC-9** Geheimnisse in den Einstellungen (SMTP-Passwort, Schlüssel externer Dienste) werden verschlüsselt gespeichert (Schlüssel aus Umgebungsvariable) und in der Oberfläche nie im Klartext angezeigt.
- **Q-SEC-10** Jede Buchung und jede Stammdatenänderung hält Benutzer und Zeitpunkt fest (`created_by`, `created_at`, `updated_by`, `updated_at`).
- **Q-SEC-11** App: Entsperren mit Biometrie (Fingerabdruck, Gesicht) oder der Gerätesperre. Das Geräte-Token liegt verschlüsselt im Gerät; der Schlüssel dazu wird nur nach erfolgreicher Entsperrung freigegeben. Biometrie ersetzt nicht die erste Anmeldung am Server (Passwort oder QR-Kopplung) und ändert nichts an den Rechten (A00.11).

### 4.3 Qualität und Tests (Q-QA)

- **Q-QA-1** Clean Code: kurze Funktionen, sprechende Namen, keine magischen Werte, keine Duplikate. Quellcode, Kommentare, Logs, Tabellen- und Spaltennamen englisch.
- **Q-QA-2** Testabdeckung, im Build erzwungen (der Build schlägt darunter fehl):
  - Backend: ≥ 90 % Zeilen, ≥ 80 % Zweige (JaCoCo). Ausgenommen: `main`, reine Konfigurationsklassen, erzeugter Code.
  - Web: ≥ 90 % Zeilen (Vitest, v8). Ausgenommen: erzeugter API-Client, Einstiegspunkt, Routentabelle.
  - Android: ≥ 90 % Zeilen für ViewModels, Repositories, Fachlogik und Datenzugriff (Kover). Compose-Oberflächen zählen nicht in die Quote, werden aber für die Hauptabläufe mit Compose-UI-Tests geprüft.
- **Q-QA-3** Die Fachregeln aus Teil 1 (Umrechnung, Buchungen, Storno, Inventur, Bedarfsermittlung) haben Unit-Tests, die die Regel-Kennung im Testnamen oder Kommentar tragen.
- **Q-QA-4** Integrationstests des Backends laufen gegen MariaDB und PostgreSQL (Testcontainers) und gegen H2.
- **Q-QA-5** Ende-zu-Ende-Tests (Playwright) gegen den Compose-Stack decken mindestens ab: Anmeldung, Lebensmittel mit Barcode anlegen, Einkauf verbuchen, Verbrauch buchen, Rezept kochen mit Schrittabschluss, Inventur abschließen, Sprachwechsel.
- **Q-QA-6** Statische Prüfung: Compiler-Warnungen als Fehler, ESLint + `vue-tsc`, Android Lint (`MissingTranslation` als Fehler).

### 4.4 Dokumentation (Q-DOC)

- **Q-DOC-1** `README.md` (englisch) und `README.de.md` (deutsch) mit Funktionsüberblick, Entwicklung, Deployment.
- **Q-DOC-2** `docs/en/` und `docs/de/` mit Benutzerhandbuch (je Dialog ein Abschnitt), Betriebshandbuch (Installation, Sicherung, Update, Import aus Grocy) und API-Einstieg. Beide Sprachen inhaltsgleich.
- **Q-DOC-3** `CLAUDE.md` im Repository beschreibt Regeln und die Abläufe für Claude Code (Rezeptimport aus PDF/Screenshot, Wochenplan senden, Einkauf vom Kassenbon buchen) – Nachfolger der Abläufe aus dem Cookbook-Repository.

### 4.5 Bedienung und Technik (Q-UX, Q-NF)

- **Q-UX-1** Web: nutzbar ab 768 px Breite (Tablet quer und hoch); die Dialoge Kochen, Einkaufszettel und Bestandsübersicht zusätzlich ab 360 px. Aktuelle Versionen von Chrome, Edge, Firefox, Safari.
- **Q-UX-2** Jede Liste hat Suche, Sortierung, Filter und merkt sich Filter und Spaltenauswahl je Benutzer.
- **Q-UX-3** Globale Suche in der Kopfzeile: Name oder Barcode führt zum Lebensmittel; ein gescannter Barcode (Handscanner = Tastatur) öffnet die Schnellaktionen.
- **Q-UX-4** Buchungsaktionen sind überall dieselben Piktogramme (siehe W03): Verbrauch, Öffnen, Verderb, Umlagern, Zustand ändern, Trennen, Mischen, Storno.
- **Q-UX-5** Nach jeder Buchung erscheint eine Bestätigung mit „Rückgängig“ (Storno), 10 Sekunden sichtbar.
- **Q-UX-6** Helles und dunkles Farbschema (folgt dem System, umschaltbar).
- **Q-NF-1** Antwortzeit der API bei 500 Lebensmitteln, 2.000 Bestandssätzen, 50.000 Buchungen: Listen unter 300 ms, Buchungen unter 200 ms (Server, ohne Netz).
- **Q-NF-2** Gleichzeitige Änderungen: optimistische Sperre (`version`); bei Konflikt 409 mit verständlicher Meldung, keine stillen Überschreibungen.
- **Q-NF-3** Jede Benutzeraktion, die mehrere Datensätze ändert, läuft in einer Transaktion.
- **Q-NF-4** Health-Check (`/actuator/health`), strukturierte Logs, keine personenbezogenen Daten oder Token im Log.
- **Q-NF-5** Zeitzone und Währung sind Einstellungen (Standard `Europe/Berlin`, `EUR`).

---

## 5. Abdeckung des Lastenhefts

| Lastenheft | Umsetzung |
|---|---|
| 1.1 Backend | Abschnitt 2.3, 3 · Teil 4 |
| 1.2 Web-Frontend | Abschnitt 2.1 · Teil 2 |
| 1.3 Android-App | Abschnitt 2.2 · Teil 3 |
| 2.1.1 Stammdaten | FM-P, FM-U, FM-L, FM-ST, FM-CH · W04–W10 · Grocy-Import FM-IMP, W26 |
| 2.1.1 QR-Code je Lebensmittel, Sammeldruck mit Kurztext | FM-QR · W04.8, W27 |
| 2.1.1 Nährstoffe außer dem Brennwert | FM-NU · W04.2, W05.2, W06 |
| 2.1.2 Inventur | FM-INV · W11 · A07 |
| 2.1.3 Einkauf | FM-SH · W12, W13 · A08 |
| 2.1.3 Kassenbon: Scan und Texterkennung, Vergleich mit dem Einkaufszettel, Übernahme der Preise | FM-RC, E15 · W28, W13.6, W10.4 · A08.8, A08.9 |
| 2.1.3 Preishistorie und Preis-Chart je Lebensmittel | FM-PR, E16 · W04.9 · A08.10 |
| 2.1.4.1 Rezeptbibliothek | FM-R · W14–W16 |
| 2.1.4.2 Kochen | FM-MP, FM-CK · W17, W18 · A03, A04 |
| 2.1.5 Verbrauch, Verderb, Öffnen | FM-BK · W19 · A05, A06 |
| 2.1.6 Umlagern, Mischen, Trennen, Zustand | FM-BK, FM-ST · W20 · A05 |
| 2.1.7 Bestandsübersicht | FM-S · W03 |
| 2.1.8 Bestandsjournal | FM-BK · W21 |
| 2.1.9 Schlüssel | FM-K · W22 |
| 2.1.10 Einstellungen | FM-SET · W23–W25 |
| 2.2.1 Android generell: QR-Scan in allen Lebensmittelfeldern, Biometrie | A00.10, A00.11, A01.1 |
| 2.2.2–2.2.7 Android | A01–A08 (Abgleich im Einzelnen in Teil 3); 2.2.7 Kassenbon und Preis-Chart: A08.8–A08.10 |
| 3 Nicht benötigt | Abschnitt 1 |
| 4.1 Entwicklungsrichtlinien | Abschnitt 4 (Q-…), 3.4 |
| 4.2 Anweisungen für Claude | dieses Pflichtenheft, Skizzen, [Umsetzungsprompt](Umsetzungsprompt.md) |
| 5 Klärung offene Punkte | Abschnitt 8 |

---

## 6. Meilensteine

Jeder Meilenstein liefert lauffähige, getestete Software (Backend, Web und – wo genannt – App) und endet mit einem Review. Die Reihenfolge folgt den Abhängigkeiten; M3 bringt früh echte Daten ins System.

| Nr. | Meilenstein | Inhalt | Fertig, wenn … |
|---|---|---|---|
| M0 | Fundament | Repository, Build, CI, Compose (Betrieb + Test), Sicherheit (Benutzer, Rollen, Token), Texte in der DB mit Sprachwechsel, Einstellungen, Schlüssel, Dateiablage, Web-Rahmen (W01, Navigation, W22–W25), App-Rahmen (A01 Anmeldung, Entsperren mit Biometrie, Navigation, Sprachwechsel) | Anmeldung in Web und App funktioniert, App entsperrt mit Biometrie, Sprachwechsel ohne Neuladen, Abdeckungsschwellen aktiv, Image wird gebaut |
| M1 | Stammdaten | Einheiten und Umrechnungen, Lagerorte, Behälterarten, Einkaufsstätten, Produktgruppen, Zustände/Aktionen, Lebensmittel mit Barcodes, Nährwerten und Kennzeichen, Barcode-Suche mit konfigurierbaren Anbietern, Massenpflege, QR-Codes und Etikettendruck (W04–W10, W27) | ein Lebensmittel lässt sich per Barcode mit Nährwerten anlegen, Umrechnung Barcode → Lebensmittel → global ist getestet, ein Etikettenbogen wird als PDF maßhaltig erzeugt |
| M2 | Bestand | Bestandssätze, alle Buchungstypen mit Storno, Übersicht, Journal, Dialoge (W02, W03, W19–W21), Hinweise und E-Mail, Preisverlauf aus den Einkaufsbuchungen mit Diagramm (FM-PR, W04.9) | alle Regeln FM-BK getestet; „zu kühlen“ erzeugt Hinweis und Mail (Mailpit); ein Einkauf mit Preis erscheint im Preisverlauf, sein Storno entfernt ihn |
| M3 | Grocy-Import | Import von Stammdaten, Bestand, Journal mit Preisen, Einkaufszetteln (W26) | Import der echten Grocy-Instanz läuft zweimal hintereinander ohne Dubletten; die importierten Einkäufe bilden den Preisverlauf |
| M4 | Inventur | W11, A07 mit Tara und Behälterarten; Scan-Baustein der App für Barcode und QR-Code in Lebensmittelfeldern (A00.10) | Inventur am PC begonnen, in der App fortgesetzt, Differenzen gebucht; ein gedrucktes QR-Etikett wählt in der App das Lebensmittel |
| M5 | Einkauf | Einkaufszettel, Prüfliste, Stätten, Verbuchen, Archiv (W12, W13), App mit Offline-Betrieb (A08); danach Kassenbon: Erfassen, Deutung, Zuordnung mit Aliassen, Vergleich, Übernahme der Preise (FM-RC, W28, A08.8–A08.10) | Zettel offline abgehakt, nach Rückkehr abgeglichen, verbucht; ein in der App fotografierter Bon wird mit dem Zettel verglichen und übernommen, der Preisverlauf zeigt die neuen Preise; die Deutung besteht die aufgezeichneten Beispielbons; Praxistest mit echten Bons ist ausgewertet (8.5) |
| M6 | Rezepte | Bibliothek, Editor, Import, offene Zuordnungen (W14–W16), Import aus Cookbook | alle Cookbook-Rezepte übernommen, offene Zutaten als Liste abarbeitbar |
| M7 | Wochenplan und Kochen | W17, W18, A03, A04; Bedarf → Einkaufszettel; Timer, Notizen per Sprache, Gericht einlagern und als Rest verbrauchen | ein Planrezept wird in der App Schritt für Schritt gekocht, Bestand stimmt danach, zwei Portionen liegen als Gericht im Kühlschrank; Praxistest der Spracherkennung in der Küche ist ausgewertet (8.2) |
| M8 | App-Rest | Lebensmittel anlegen (A02), Öffnen/Umlagern (A05), Verbrauch/Verderb (A06), Scan-Schnellaktionen, Meldungen | alle Punkte aus Lastenheft 2.2 in der App vorhanden |
| M9 | Abschluss | Dokumentation en/de, `scripts/grocman.ps1`, `CLAUDE.md`-Abläufe, Ende-zu-Ende-Tests, Sicherung, Abschluss-Review | alle Kennungen dieses Pflichtenhefts erfüllt oder begründet offen |

**Ablösung der Altsysteme** (nach M9, nicht Teil der Programmierung): Grocy-Import wiederholen, eine Woche parallel betreiben, dann den Wochenplan-Ablauf (`D:\claude\ernährung\CLAUDE.md`) auf `grocman.ps1` umstellen, Cookbook und Grocy stilllegen.

---

## 7. Risiken

| Risiko | Gegenmaßnahme |
|---|---|
| „Alle Hibernate-Datenbanken“ ist nicht beweisbar | kein natives SQL, Liquibase abstrakt, drei Dialekte im Test; weitere Datenbanken werden bei Bedarf in die Testmatrix aufgenommen |
| Externe Barcode-Dienste liefern lückenhafte oder falsche Daten, ändern ihre Schnittstelle | Anbieter hinter einer Schnittstelle, Reihenfolge einstellbar, Ergebnis ist immer nur ein Vorschlag; Antworten werden zwischengespeichert |
| Umrechnungen fehlen (Rezept in „EL“, Bestand in „g“) | klare Meldung statt falscher Buchung; Sprung zur Umrechnungspflege; Prüfliste beim Einkauf |
| Abbuchung beim Kochen passt nicht zur Wirklichkeit | jeder Vorschlag ist vor dem Buchen änderbar, jede Buchung stornierbar |
| Timer in der App werden vom Energiesparmodus beendet | exakter Alarm über AlarmManager, Foreground Service, Hinweis zur Akku-Optimierung beim ersten Timer |
| Spracherkennung liefert in der Küche falschen Text; gleichzeitiges Aufnehmen und Erkennen geht nicht auf jedem Gerät | Text wird vor dem Speichern gezeigt, Aufnahme als befristete Sicherung (FM-CK-11); Gerätefähigkeit wird in M7 geprüft, ohne sie gilt „nur Diktat“ |
| Etiketten passen nicht auf den Bogen (Drucker verschiebt oder skaliert) | PDF in Millimetern, Testdruck je Format, Ränder am Format korrigierbar (FM-QR-5) |
| Kassenbons werden falsch gelesen (zerknittert, blass, schräg fotografiert) oder haben ein unbekanntes Format; Artikeltexte sind stark abgekürzt | der Bon ist immer nur ein Vorschlag: Summenprüfung und Zeilenprüfung zeigen Lesefehler, jede Zeile ist korrigierbar, nichts wird ohne Bestätigung gebucht (FM-RC-4, FM-RC-10); Zuordnungen werden als Alias gelernt, sodass derselbe Artikel beim nächsten Mal sitzt; digitale Bons (PDF) werden ohne Erkennung exakt gelesen |
| Umfang: das System ist groß | Meilensteine liefern einzeln nutzbare Stände; M0–M3 ersetzen bereits Grocy im Kern |

---

## 8. Entscheidungen zu den offenen Punkten

Die offenen Punkte der ersten Fassung sind im Lastenheft, Kapitel 5, beantwortet. Die Tabelle zeigt, wo jede Antwort umgesetzt ist. Zu O5, O6 und O9 enthielt das Lastenheft Rückfragen; sie sind in 8.1 bis 8.3 beantwortet. Die Festlegungen dazu und der Umfang der Nährstoffe (N1) sind **am 18.12.2026 bestätigt** worden. Damit ist kein Punkt mehr offen, der den Start der Umsetzung aufhält.

| Nr. | Frage | Antwort (Lastenheft 5) | Umsetzung |
|---|---|---|---|
| O1 | Web-Framework | Vue 3 | Abschnitt 2.1 |
| O2 | Android-Technik | Kotlin + Compose nativ | Abschnitt 2.2 |
| O3 | Repository öffentlich oder privat? | öffentlich wie Cookbook; Keystore und Geheimnisse nur als Secrets | E1, Umsetzungsprompt |
| O4 | Lagerorte hierarchisch? | nein, flach, mit freier Sortierung; Inventur je Lagerort | FM-L, FM-INV-1, W08 |
| O5 | Behälter als eigene Stammdaten? | Rückfrage | 8.1 → E11, FM-CT, W08.4 – bestätigt |
| O6 | Sprachnotizen: Audio, Text oder beides? | Rückfrage; nur Text, wenn die Erkennung zuverlässig ist | 8.2 → E12, FM-CK-11 – bestätigt |
| O7 | Gekochtes Gericht als Bestand einlagern? | ja | FM-CK-9, FM-BK-17, FM-MP-8 (Muss) |
| O8 | Schlüssel auch als farbige Marken an Lebensmitteln? | ja | FM-K-4, W22.4, W03, W06 |
| O9 | Weitere Barcode-Dienste? Plugin-Schnittstelle? | wenn möglich, ja | 8.3 → E13, FM-BC-5, FM-BC-6 – bestätigt |
| O10 | Mehrere Einkaufszettel gleichzeitig offen? | ja, einer ist Standard | FM-SH-1, W12.1, A08.7 |
| O11 | Wochenbeginn | Samstag, einstellbar | FM-MP-1, FM-SET |

### 8.1 Zu O5: Vorratsbehälter und Tara

**Die Rückfrage:** Was passiert, wenn zwei Bestandssätze mit unterschiedlichem MHD in einem Vorratsbehälter gemischt werden – hat dann jeder Bestandssatz die Tara des Behälters, und ist das sinnvoll?

**Antwort:** Nein, das wäre nicht sinnvoll, und es kommt nicht dazu. Die Waage zeigt Brutto für den ganzen Behälter; zwei Sätze darin ließen sich nicht getrennt wiegen, egal wem man die Tara zuschreibt. Deshalb gilt: ein Behälter = ein Bestandssatz (FM-CT-3). Wer zusammenschüttet, bucht „Mischen“ und hat danach **einen** Satz mit **einer** Tara (der des Zielbehälters) und **einem** Fälligkeitsdatum. Vorgabe ist das früheste Datum; im Dialog lässt sich das späteste oder ein eigenes wählen, etwa wenn ein kleiner alter Rest in eine frische Packung wandert (FM-BK-14). Wer die Daten getrennt behalten will, braucht zwei Behälter.

**Was Vorratsbehälter mit eigener Tara bedeuten würden** – zwei Ausbaustufen:

| | A · Behälterart (festgelegt, E11) | B · einzeln geführte Behälter |
|---|---|---|
| Stammdaten | „Bügelglas 1 l = 345 g“ einmal anlegen | jedes Glas ist ein eigener Satz mit Nummer und Etikett |
| Tara am Bestandssatz | Behälterart wählen, Tara wird übernommen, bleibt überschreibbar | kommt vom Behälter, in dem der Satz liegt |
| Nutzen | kein Abtippen und Nachwiegen des Leergewichts mehr; Inventur: Brutto eingeben, fertig | zusätzlich: Glas scannen → Bestandssatz; das System weiß, welche Gläser frei sind |
| Folgen im Alltag | keine | jedes Glas bekommt ein Etikett; jedes Umfüllen, Leeren und Spülen muss gebucht werden, sonst stimmt die Belegung nicht |
| Folgen im System | eine Tabelle, ein Feld am Bestandssatz | Belegung als eigener Zustand; neue Regeln für Einkauf (welches Glas?), Trennen (zweites Glas nötig), Mischen, Verbrauch auf 0 (Glas wird frei), Storno; zusätzliche Dialoge in Web und App |

**Festlegung (E11, bestätigt):** Stufe A. Sie bringt den eigentlichen Nutzen – die Tara steht einmal im System –, ohne dass der Haushalt Behälter verwalten muss. Das Erkennen am Regal übernimmt das QR-Etikett des Lebensmittels auf dem Behälter (FM-QR). Stufe B bleibt später möglich, weil die Tara in beiden Fällen am Bestandssatz steht.

### 8.2 Zu O6: Wie zuverlässig ist die Texterkennung?

**Antwort:** Gut, aber nicht so, dass man ihr unbesehen trauen sollte. Die Spracherkennung des Geräts schreibt kurze deutsche Sätze in ruhiger Umgebung meist richtig. In der Küche kommen Störgeräusche (Dunstabzug, Braten), Abstand zum Gerät und Wörter zusammen, die sie schlecht kennt: Zutaten und Gerichte aus anderen Sprachen („Ghee“, „Mung Dal“), Mengen und Brüche („anderthalb TL“, „zwei bis drei“). Ein falsch erkanntes Wort macht aus einer Notiz schnell das Gegenteil, und beim Kochen liest man den Text nicht gründlich gegen. Eine Fehlerquote für das eigene Gerät und die eigene Küche lässt sich vorab nicht seriös nennen.

**Festlegung (E12, bestätigt):** Dem Wunsch „nur Text“ wird gefolgt – die Notiz ist Text. Die Aufnahme wird nur als befristete Sicherung gehalten: abspielbar, bis der Text als geprüft bestätigt ist oder die Frist abläuft (Vorgabe 14 Tage), danach gelöscht (FM-CK-11). Mit der Einstellung „Aufnahme nie speichern“ ist es reiner Text. In M7 wird in der echten Küche geprüft, wie oft der Text ohne Korrektur stimmt; danach wird die Vorgabe festgelegt.

Technischer Vorbehalt: Gleichzeitig aufnehmen und erkennen kann nicht jedes Android-Gerät. Wo es nicht geht, gibt es nur das Diktat (Text ohne Sicherung); das wird bei der Umsetzung am Zielgerät geprüft.

### 8.3 Zu O9: Weitere Barcode-Dienste und Plugin-Schnittstelle

**Antwort:** Ja zu weiteren Diensten, und ja zu einer Schnittstelle – in zwei Formen (E13, bestätigt):

1. **Anbieter-Schnittstelle im Programm** (FM-BC-1): Jeder Dienst ist eine Klasse. Mitgeliefert werden Open Food Facts, Open Beauty Facts, Open Products Facts und opengtindb.org; weitere frei nutzbare Dienste werden bei der Umsetzung geprüft (FM-BC-5).
2. **Frei konfigurierbare Dienste** (FM-BC-6): Ein neuer Dienst mit JSON-Antwort wird in den Einstellungen angelegt – Adresse, Schlüssel, Zuordnung der Felder – ohne Programmierung und ohne neues Image.

Nachladbare Programm-Plugins (JAR-Dateien) sind bewusst nicht vorgesehen; die konfigurierbaren Dienste decken den Bedarf ohne deren Risiken.

### 8.4 Annahmen in dieser Fassung

Diese Punkte sind neu entstanden. N1 ist bestätigt; N2 bis N5 sind Annahmen, die gelten, solange ihnen nicht widersprochen wird.

| Nr. | Thema | Annahme |
|---|---|---|
| N1 | Umfang „übrige Nährstoffe“ | **bestätigt:** die Angaben der Nährwerttabelle – Fett, gesättigte Fettsäuren, Kohlenhydrate, Zucker, Ballaststoffe, Eiweiß, Salz (FM-NU-1); keine Vitamine und Mineralstoffe |
| N2 | Nährwerte eines Rezepts aus den Zutaten berechnen | als **Kann** vorgesehen (FM-NU-6) |
| N3 | QR-Codes auch für Bestandssätze und Lagerorte | als **Kann** vorgesehen (FM-QR-8) |
| N4 | Etikettenformate | vier gängige A4-Bögen und Normalpapier mitgeliefert, weitere frei anlegbar (FM-QR-5) |
| N5 | Biometrie | entsperrt die App, ersetzt nicht die erste Anmeldung; während Kochen und Einkauf keine erneute Sperre (A00.11) |
| N6 | Texterkennung der Kassenbons | im Gerät, ohne Cloud-Dienst (E15); ein Dienst im Internet oder ein Sprachmodell liest keine Bons – der bisherige Ablauf mit Claude Code bleibt über die API möglich (API-SCRIPT-5) |
| N7 | Verhältnis Bon ↔ Verbuchen | der Bon ersetzt das Verbuchen nicht, er füllt Mengen und Preise vor; gebucht und übernommen wird erst nach Bestätigung (FM-RC-9, FM-RC-10). Ist der Einkauf schon gebucht, liefert der Bon nur noch die Preise |
| N8 | Was als Preis zählt | Preis je Bestandseinheit, Pfand ausgenommen, Rabatte der Zeile eingerechnet und als Aktionspreis gekennzeichnet; Rabatte auf den ganzen Einkauf werden nicht verteilt (FM-PR-1, FM-RC-3) |
| N9 | Preis-Chart | im Web am Lebensmittel mit Pflege (W04.9), in der App nur lesend aus Zettel und Scan (A08.10) |
| N10 | Bonbilder | 90 Tage nach dem Übernehmen aufbewahrt, dann gelöscht; einstellbar (FM-RC-11). Zahlungs- und Kassendaten des Bons werden nicht als Text gespeichert |
| N11 | Beispielbons | entwickelt wird gegen nachgebaute Bons ohne echte Daten (öffentliches Repository); echte Bons der eigenen Märkte dienen dem Praxistest nach M5 und bleiben außerhalb des Repositories |

### 8.5 Nachtrag vom 19.12.2026: Kassenbon und Preisverlauf

Das Lastenheft verlangt seit dem 19.12.2026 in 2.1.3 und 2.2.7: Scan bzw. Foto und Texterkennung eines Kassenbons, Vergleich mit dem Einkaufszettel, Übernahme der aktuellen Preise, gespeicherte Preishistorie und ein Preis-Chart je Lebensmittel.

**Wie zuverlässig liest man einen Kassenbon?** Die Zeichen eines sauber fotografierten oder digitalen Bons werden gut erkannt. Die Schwierigkeit liegt danach: Jede Kette druckt anders, Mengen stehen mal vor, mal nach dem Artikel, Rabatte und Pfand sind eigene Zeilen, und die Artikeltexte sind abgekürzt („GUT&G.H-MILCH“). Ein Thermobon, der zerknittert oder blass ist, liefert einzelne falsche Ziffern – bei Preisen genau das, was nicht passieren darf.

**Festlegungen (E15, E16):**

1. **Erkennen im Gerät, deuten im Server.** Die App erkennt den Text mit dem gebündelten Modell, das Web im Browser; ein digitaler Bon (PDF mit Text) wird ohne Erkennung exakt gelesen. Der Server setzt die Textstücke zu Zeilen zusammen und deutet sie – eine Implementierung, getestet mit aufgezeichneten Bons (FM-RC-2, FM-RC-3). Kein Cloud-Dienst; das Server-Image bleibt frei von Erkennungssoftware.
2. **Der Bon ist ein Vorschlag.** Summen- und Zeilenprüfung zeigen Lesefehler (FM-RC-4); jede Zeile ist korrigierbar; ohne Bestätigung wird nichts gebucht und kein Preis übernommen (FM-RC-10).
3. **Zuordnung wird gelernt.** Welcher Artikeltext welcher Stätte welches Lebensmittel ist, bestätigt der Benutzer einmal; danach sitzt die Zeile über den Alias (FM-RC-5, FM-RC-6). Der erste Bon einer Stätte macht Arbeit, die folgenden kaum noch.
4. **Ein Weg zum Buchen.** Der Bon füllt das vorhandene „Einkauf verbuchen“ mit Mengen und Preisen (W13.6, A08.5); es gibt keine zweite Buchungslogik (FM-RC-9).
5. **Preise als eigene Einträge.** Jeder Einkauf mit Preis, jeder übernommene Bon und jeder von Hand erfasste Preis ist ein Eintrag im Preisverlauf (FM-PR); die importierten Grocy-Einkäufe füllen ihn von Anfang an (FM-IMP-3).

**Meilensteine:** Der Preisverlauf entsteht mit den Einkaufsbuchungen in M2 und wird in M3 aus Grocy gefüllt. Der Kassenbon folgt in M5 nach dem Einkaufszettel. Die Annahmen dazu stehen als N6 bis N11 in 8.4.

**Was nur der Praxistest zeigt:** wie gut die Erkennung mit den Bons der eigenen Märkte und der eigenen Kamera ist und ob die Deutung deren Formate trifft. Dafür werden nach M5 echte Bons erfasst und ausgewertet; bis dahin gilt der Punkt als „wartet auf Praxistest“.
