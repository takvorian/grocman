# GrocMan

[English](README.md) | Deutsch

GrocMan (GMS, Grocery Management System) verwaltet den Lebensmittelvorrat eines Haushalts: was in Vorratsschrank,
Kühlschrank und Tiefkühler liegt, was eingekauft werden muss, was sich daraus kochen lässt. Es löst Grocy ab und
wird die Cookbook-App aufnehmen (Rezepte, Wochenplan, Kochen).

GrocMan besteht aus drei Teilen, die nur über eine REST-API miteinander sprechen:

- **Backend**: Spring Boot (Java 25) mit MariaDB; liefert auch die Weboberfläche und die Android-App zum Herunterladen aus.
- **Weboberfläche**: Vue 3 für PC und Tablet.
- **Android-App**: Kotlin und Jetpack Compose, zum Scannen, Kochen und Einkaufen.

## Stand

GrocMan ist in Entwicklung. Der laufende Meilenstein ist **M0 (Fundament)**.

| Teil | Stand |
|---|---|
| Backend | Fundament: Anmeldung, Benutzer, Rollen, Zugriffstoken, Texte, Einstellungen, Schlüssel, Dateiablage, OpenAPI-Beschreibung; liefert die Weboberfläche und das APK aus. |
| Docker-Image, Compose-Stacks und CI | Vorhanden: ein Image mit Backend, Weboberfläche und APK, von GitHub Actions nach GHCR veröffentlicht (dieses README, [Betriebshandbuch](docs/de/operations.md)). |
| Weboberfläche | Rahmen mit Anmeldung, Passwortwechsel, Navigation und Sprachwechsel (Meilenstein M0). |
| Android-App | Rahmen mit Anmeldung, Entsperren und Navigation (Meilenstein M0). |
| Funktionen (Bestand, Einkauf, Rezepte, …) | Geplant (Meilensteine M1 bis M9). |

## Aufbau des Repositorys

| Verzeichnis | Inhalt |
|---|---|
| `backend/` | Spring-Boot-Anwendung (Gradle), `Dockerfile` des Images |
| `web/` | Vue-Anwendung |
| `android/` | Android-App |
| `e2e/` | Ende-zu-Ende-Tests (Playwright) |
| `deploy/` | `docker-compose.yml` (Betrieb), `docker-compose.dev.yml` (Test-Stack), `docker-compose.e2e.yml` (Stack der Ende-zu-Ende-Tests), `.env.example`, `backup/` (Sicherungs-Image) |
| `docs/` | Dokumentation auf Englisch (`docs/en`) und Deutsch (`docs/de`) |
| `schema/` | JSON-Schemas für Rezept und Wochenplan (geplant) |
| `scripts/` | Hilfsskripte: `check-docs.sh` prüft die Dokumentation, `build-image.sh` und `smoke-test-image.sh` bauen und prüfen das Image, `e2e.sh` führt die Ende-zu-Ende-Tests aus |
| `.github/` | GitHub-Actions-Workflow `ci.yml` |
| `Planung/` | Pflichtenheft (deutsch) |

## Entwicklung

### Voraussetzungen

- JDK 25 (Backend), Node 24 (Weboberfläche), JDK 21 und das Android SDK (App)
- Docker mit Docker Compose (für die Integrationstests, das Image und den Test-Stack)

### Backend

Im Verzeichnis `backend/` ausführen:

| Befehl | Zweck |
|---|---|
| `./gradlew bootJar` | Baut das ausführbare JAR in `build/libs/` |
| `./gradlew clean check` | Alle Tests gegen H2, MariaDB und PostgreSQL, Abdeckungsschwellen |
| `./gradlew updateOpenApi` | Schreibt den API-Vertrag `openapi/openapi.json` neu |
| `./gradlew bootRun --args='--spring.profiles.active=dev'` | Startet das Backend mit einer H2-Datenbank im Speicher auf Port 8080 |

### Test-Stack

Der Test-Stack startet die App mit MariaDB, Adminer (Datenbankoberfläche) und Mailpit (fängt alle Mails ab). Er
verwendet feste Entwicklungs-Zugangsdaten und ein eigenes Volume und Netz. Das Image entsteht aus der
Weboberfläche, dem APK (freiwillig; ohne es antwortet der Download mit 404) und dem JAR:

```sh
(cd web && npm ci && npm run build)
(cd android && ./gradlew assembleDebug)
(cd backend && ./gradlew bootJar)
docker compose -f deploy/docker-compose.dev.yml up -d --build
```

| Dienst | Adresse |
|---|---|
| App | http://localhost:18080 (Weboberfläche; Anmeldung als `admin` / `admin-dev`; Health: `/actuator/health`, API-Beschreibung: `/swagger-ui`, APK: `/download/grocman.apk`) |
| Adminer | http://localhost:18081 (Server `db`, Benutzer `grocman`, Passwort `grocman-dev`, Datenbank `grocman`) |
| Mailpit | http://localhost:18025 |

Beenden mit `docker compose -f deploy/docker-compose.dev.yml down`; mit `-v` werden auch die Daten gelöscht. Die Ports
lassen sich mit `GROCMAN_DEV_HTTP_PORT`, `GROCMAN_DEV_ADMINER_PORT` und `GROCMAN_DEV_MAILPIT_PORT` ändern. Test- und
Betriebs-Stack verwenden dieselben Containernamen und können nicht gleichzeitig auf einem Rechner laufen.

### Images

Beide Images werden im Wurzelverzeichnis des Repositorys gebaut, nach den drei Builds des Test-Stacks oben. Der
Smoke-Test startet das Image mit einer Datenbank; der letzte Befehl führt die Tests von Zeitplan, Aufbewahrung und
Wartezeiten der Sicherung im Sicherungs-Image aus (ohne Datenbank):

```sh
sh scripts/build-image.sh --apk debug grocman:local
bash scripts/smoke-test-image.sh grocman:local android/app/build/outputs/apk/debug/app-debug.apk
docker build -t grocman-backup:local deploy/backup
bash deploy/backup/test.sh
```

GitHub Actions führen dieselben Befehle bei jedem Push (und bei Pull Requests aus Forks) aus und veröffentlichen beide
Images, nur für `linux/amd64`, für `main` und Versions-Tags; siehe [Images und CI](docs/de/operations.md#images-und-ci),
auch zum Signaturschlüssel der App.

### Ende-zu-Ende-Tests

Die Tests in `e2e/` bedienen die Anwendung in einem echten Browser gegen einen eigenen Stack (Ports 18090 und 18091), den
das Skript aus einem vorhandenen Image startet und danach entfernt:

```sh
(cd web && npm ci && npm run build)
(cd backend && ./gradlew bootJar)
sh scripts/build-image.sh --apk none grocman:local
sh scripts/e2e.sh
```

Einen Fehler untersuchen und einen Ablauf ergänzen: [Ende-zu-Ende-Tests](docs/de/end-to-end-tests.md).

### Prüfung der Dokumentation

`sh scripts/check-docs.sh` prüft, dass die englische und die deutsche Dokumentation übereinstimmen: dieselben Dateien
und je Abschnitt dieselben Überschriften, Code-Stellen, Zahlen, Links, Tabellenzeilen, Listenpunkte und Codeblöcke.

## Betrieb auf openmediavault

GrocMan läuft als Docker-Compose-Stack mit drei Containern: `grocman-app`, `grocman-db` (MariaDB) und
`grocman-backup` (tägliche Datenbanksicherung, eigenes Image `ghcr.io/<owner>/grocman-backup`). Das [Betriebshandbuch](docs/de/operations.md) beschreibt alle
Variablen, Sicherung, Wiederherstellung und Update im Einzelnen.

1. Das Plugin **openmediavault-compose** installieren und unter **Dienste > Compose > Einstellungen** einen
   freigegebenen Ordner dafür wählen.
2. Unter **Dienste > Compose > Dateien** eine neue Datei mit dem Namen `grocman` anlegen.
3. Den Inhalt von [`deploy/docker-compose.yml`](deploy/docker-compose.yml) unverändert in das Feld **Datei**
   einfügen.
4. Den Betriebsteil von [`deploy/.env.example`](deploy/.env.example) in das Feld **Umgebung** einfügen und die leeren
   Pflichtwerte ausfüllen, zum Beispiel erzeugt mit `openssl rand -hex 32` (nur Buchstaben und Ziffern), sowie
   `GROCMAN_IMAGE_OWNER` (das GitHub-Konto, das die Images veröffentlicht). Für den
   allerersten Start auch `GROCMAN_ADMIN_PASSWORD` setzen; ohne diesen Wert startet die Anwendung nicht, solange es
   keinen Benutzer gibt. Ist Port 8080 auf dem Server schon belegt, `GROCMAN_HTTP_PORT` auf einen freien Port setzen.
5. Speichern, die Datei auswählen und **Up** drücken. Der erste Start legt die Datenbank und die erste Sicherung an.
6. `http://<server>:8080/` aufrufen (oder den Port aus `GROCMAN_HTTP_PORT`), z. B. `http://nas.example.org:8080/`:
   Die Anmeldeseite erscheint, mit dem Link zur App (`/download/grocman.apk`). Der Health-Check
   `/actuator/health` antwortet `{"groups":["liveness","readiness"],"status":"UP"}`.
7. Erste Anmeldung: Benutzer `GROCMAN_ADMIN_USERNAME` (Standard `admin`) mit dem Passwort `GROCMAN_ADMIN_PASSWORD`
   (mindestens 8 Zeichen, höchstens 72 Bytes, nicht gleich dem Benutzernamen). Danach muss sofort ein neues Passwort
   gewählt werden; anschließend `GROCMAN_ADMIN_PASSWORD` aus der Umgebung entfernen.

**Update:** eine Sicherung sofort erstellen (`docker exec grocman-backup backup now`), dann die Datei auswählen und
**Pull** (lädt beide Images) und **Up** drücken. Wer auf einer festen Version bleiben will, setzt `GROCMAN_VERSION` auf diese Version.

**Sicherung und Wiederherstellung:** einmal täglich nach `GROCMAN_BACKUP_TIME` (auch nachgeholt, wenn der Server aus
war) schreibt der Sicherungscontainer `grocman-<datum>_<uhrzeit>.sql.gz` in das Volume `grocman-backup`. Er behält
die Sicherungen von heute und den letzten `GROCMAN_BACKUP_KEEP_DAYS` Tagen und löscht nie die neueste. Diese Dateien
regelmäßig auf einen anderen Datenträger kopieren und die Variablen (vor allem `GROCMAN_SECRET_KEY`) sicher
aufbewahren. Wiederherstellung: siehe [Betriebshandbuch](docs/de/operations.md#wiederherstellung).

## Dokumentation

- [Documentation (English)](docs/en/README.md)
- [Dokumentation (Deutsch)](docs/de/README.md)

## Lizenz

GrocMan ist freie Software unter der GNU General Public License, Version 3 oder (nach Ihrer Wahl) jeder späteren
Version, siehe [`LICENSE`](LICENSE).
