# Betriebshandbuch

[English](../en/operations.md) | Deutsch

## Überblick

GrocMan läuft als Docker-Compose-Stack. Die Datei [`deploy/docker-compose.yml`](../../deploy/docker-compose.yml) ist
eigenständig: Sie lässt sich in das Compose-Plugin von openmediavault einfügen oder mit `docker compose` auf jedem
Docker-Rechner verwenden. Alle Einstellungen, die hier nicht aufgeführt sind, werden in der Oberfläche gepflegt.

| Container | Zweck | Veröffentlicht |
|---|---|---|
| `grocman-app` | Backend mit Weboberfläche und APK-Download, Image `ghcr.io/<owner>/grocman` | Port `GROCMAN_HTTP_PORT` (Standard 8080) |
| `grocman-db` | MariaDB 12.3 (LTS), Volume `grocman-db` | nein |
| `grocman-backup` | Tägliche Datenbanksicherung in das Volume `grocman-backup`, Image `ghcr.io/<owner>/grocman-backup` | nein |

Alle Container teilen sich das Netz `grocman`. Die Datenbank ist nur innerhalb dieses Netzes erreichbar.

## Installation

### Voraussetzungen

- openmediavault mit dem Plugin **openmediavault-compose** oder ein beliebiger Rechner mit Docker Engine und
  Docker Compose v2.
- Etwa 1 GB freier Arbeitsspeicher für die App (`GROCMAN_APP_MEMORY`) zuzüglich Datenbank.
- Ein freier Port auf dem Server, Standard 8080. Auf einem NAS ist dieser Port oft schon belegt (z. B. durch eine
  andere Weboberfläche); dann mit `GROCMAN_HTTP_PORT` einen anderen wählen, z. B. `8090`.
- Die Images werden von `ghcr.io/<owner>/grocman` und `ghcr.io/<owner>/grocman-backup` geladen, beide mit dem Tag
  `GROCMAN_VERSION`; `<owner>` ist `GROCMAN_IMAGE_OWNER`, das GitHub-Konto, dessen CI sie veröffentlicht (siehe
  [Images und CI](#images-und-ci)). Sind die Pakete nicht öffentlich, einmalig auf dem Server mit
  `docker login ghcr.io` und einem Token anmelden, das nur das Recht `read:packages` hat.

### openmediavault mit dem Compose-Plugin

1. **System > Plugins**: `openmediavault-compose` installieren.
2. **Dienste > Compose > Einstellungen**: einen freigegebenen Ordner für die Compose-Dateien wählen und speichern.
3. **Dienste > Compose > Dateien**: eine neue Datei anlegen.
   - **Name**: `grocman`
   - **Datei**: der Inhalt von `deploy/docker-compose.yml`, unverändert.
   - **Umgebung**: der Betriebsteil von [`deploy/.env.example`](../../deploy/.env.example). Jeden leeren Pflichtwert
     ausfüllen (siehe [Variablen](#variablen) und [Format der Werte](#format-der-werte)). Die Pflicht-Geheimnisse
     sind im Beispiel absichtlich leer, damit der Stack nicht mit öffentlich bekannten Werten startet.
     Für den allerersten Start auch `GROCMAN_ADMIN_PASSWORD` setzen; ohne diesen Wert startet die Anwendung nicht,
     solange es keinen Benutzer gibt (siehe [Fehlersuche](#fehlersuche)).
4. Speichern, die Datei auswählen und **Up** drücken.
5. Warten, bis alle drei Container gesund sind (**Dienste > Compose > Container** oder `docker ps`). Der erste Start
   legt das Datenbankschema an und dauert bis zu einer Minute; der Sicherungscontainer erstellt sofort die erste
   Sicherung.
6. `http://<server>:<GROCMAN_HTTP_PORT>/` im Browser öffnen, z. B. `http://nas.example.org:8080/`: Die
   Anmeldeseite erscheint (siehe [Weboberfläche und App](#weboberfläche-und-app)). Der Health-Check
   `http://<server>:<GROCMAN_HTTP_PORT>/actuator/health` antwortet `{"groups":["liveness","readiness"],"status":"UP"}`.

Fehlt eine Pflichtvariable, startet das Plugin den Stack nicht und nennt die Variable.

### Fehlersuche

| Anzeichen | Ursache und Abhilfe |
|---|---|
| Das Plugin startet den Stack nicht und nennt eine Variable | Eine Pflichtvariable ist leer: ausfüllen. |
| `grocman-app` startet immer wieder neu; `docker logs grocman-app` enthält `No user exists and GROCMAN_ADMIN_PASSWORD is not set` | Erster Start ohne `GROCMAN_ADMIN_PASSWORD`: setzen und erneut **Up** drücken. |
| `docker logs grocman-app` enthält `GROCMAN_ADMIN_PASSWORD breaks the password rules` | Ein Passwort mit mindestens 8 Zeichen, höchstens 72 Bytes, nicht gleich dem Benutzernamen wählen. |
| Der Port ist schon belegt | `GROCMAN_HTTP_PORT` auf einen freien Port setzen. |
| `grocman-backup` ist ungesund | `docker logs grocman-backup` nennt den Grund; siehe [Sicherung](#sicherung). |

### Andere Docker-Rechner

`deploy/docker-compose.yml` und `deploy/.env.example` in ein Verzeichnis kopieren, `.env.example` in `.env`
umbenennen, die Werte eintragen, die Datei prüfen und starten:

```sh
docker compose config -q
docker compose up -d
```

`docker compose config -q` gibt nichts aus, wenn die Datei vollständig ist, und nennt sonst jede fehlende
Pflichtvariable. Eine Datei mit eigenen Werten lässt sich auch im Repository prüfen:
`docker compose --env-file <datei> -f deploy/docker-compose.yml config -q`.

### Erste Anmeldung

Mit dem Benutzer `GROCMAN_ADMIN_USERNAME` (Standard `admin`) und dem Passwort `GROCMAN_ADMIN_PASSWORD` anmelden.
Danach muss sofort ein neues Passwort gewählt werden. Der Administrator wird nur beim allerersten Start angelegt:
Die App startet nicht, solange es keinen Benutzer gibt und `GROCMAN_ADMIN_PASSWORD` leer ist, und beachtet beide
Variablen nicht mehr, sobald es einen Benutzer gibt. Nach der ersten Anmeldung den Wert von
`GROCMAN_ADMIN_PASSWORD` aus der Umgebung entfernen.

## Weboberfläche und App

- **Weboberfläche**: `http://<server>:<GROCMAN_HTTP_PORT>/`, z. B. `http://nas.example.org:8080/`. Sie kommt aus
  demselben Container und unter derselben Adresse wie die API; jede ihrer Seiten lässt sich als Lesezeichen
  speichern und neu laden.
- **App**: Die Anmeldeseite verlinkt das APK, `http://<server>:<GROCMAN_HTTP_PORT>/download/grocman.apk`; es lässt
  sich ohne Anmeldung herunterladen. Den Link auf dem Telefon öffnen, dem Browser einmalig das Installieren von Apps
  erlauben und installieren.
- **App-Update**: Jedes neue Image bringt das mit ihm gebaute APK mit. Über die alte App installiert, behält es
  deren Daten, weil jedes veröffentlichte APK mit demselben Schlüssel signiert ist (siehe
  [Signaturschlüssel der App](#signaturschlüssel-der-app)).
- Ein lokal ohne APK gebautes Image beantwortet den Download mit 404; alles andere funktioniert.

## Konfiguration

### Variablen

Variablen von `deploy/docker-compose.yml`. Pflichtvariablen haben keinen Standardwert; ohne sie startet der Stack nicht.

| Variable | Pflicht | Standard | Bedeutung |
|---|---|---|---|
| `GROCMAN_IMAGE_OWNER` | ja | – | GitHub-Konto (in Kleinbuchstaben), dessen CI `ghcr.io/<owner>/grocman` und `ghcr.io/<owner>/grocman-backup` veröffentlicht; in der Beispieldatei leer, ohne ihn startet der Stack nicht |
| `GROCMAN_VERSION` | nein | `latest` | Tag beider Images: `latest`, eine Release-Version oder ein kurzer Commit-SHA, siehe [Image-Tags](#image-tags) |
| `GROCMAN_HTTP_PORT` | nein | `8080` | Port auf dem Server für Weboberfläche und API |
| `GROCMAN_APP_MEMORY` | nein | `1g` | Speichergrenze des App-Containers; der Java-Heap nimmt 60 % davon |
| `GROCMAN_DB_PASSWORD` | ja | – | Passwort des Datenbankbenutzers `grocman` (App, Datenbank, Sicherung) |
| `GROCMAN_DB_ROOT_PASSWORD` | ja | – | Passwort des Datenbankbenutzers `root`; nur für die Administration |
| `GROCMAN_ADMIN_USERNAME` | nein | `admin` | Benutzername des Administrators, der beim ersten Start angelegt wird |
| `GROCMAN_ADMIN_PASSWORD` | erster Start | – | Erstes Passwort dieses Administrators: mindestens 8 Zeichen, höchstens 72 Bytes, nicht gleich dem Benutzernamen; muss bei der ersten Anmeldung geändert werden |
| `GROCMAN_INSTALL_LANGUAGE` | nein | `en` | Nur beim ersten Start: benennt die dabei angelegten Daten (Einheiten, Rollen, Schlüssel) und wird die Standardsprache der Installation. Ein Tag mit Region wird zur mitgelieferten Sprache (`de-DE` → `de`); eine Sprache ohne mitgelieferte Texte (mitgeliefert: `en`, `de`) wird leer angelegt und zeigt englische Texte, bis sie übersetzt ist. Spätere Änderungen wirken nicht |
| `GROCMAN_FORWARD_HEADERS_STRATEGY` | nein | `none` | `native` hinter einem Reverse Proxy, siehe unten |
| `GROCMAN_SECRET_KEY` | ja | – | Schlüssel für verschlüsselte Einstellungen (SMTP-Passwort, Schlüssel externer Dienste), mindestens 32 Zeichen; zufällig erzeugen (z. B. `openssl rand -base64 32`), nie eine Passphrase verwenden, denn die Schlüsselableitung bremst das Raten nicht; ohne ihn startet die Anwendung nicht. Mit einem anderen Schlüssel gelten gespeicherte Geheimnisse als nicht gesetzt (je eine Warnung im Log) und müssen neu eingegeben werden |
| `GROCMAN_BACKUP_TIME` | nein | `03:00` | Uhrzeit der täglichen Sicherung (`HH:MM`, 00:00 bis 23:59) |
| `GROCMAN_BACKUP_TIME_ZONE` | nein | `Europe/Berlin` | Zeitzone von `GROCMAN_BACKUP_TIME` und der Dateinamen |
| `GROCMAN_BACKUP_KEEP_DAYS` | nein | `14` | Anzahl Tage, für die Sicherungen zusätzlich zur heutigen aufbewahrt werden (1 bis 9999), siehe [Sicherung](#sicherung) |

Die Datenbankverbindung der App (`GROCMAN_DB_URL`, `GROCMAN_DB_USER`) setzt die Compose-Datei selbst. Die App hört im
Container immer auf Port 8080; der Port auf dem Server ist `GROCMAN_HTTP_PORT`. `GROCMAN_PORT` ist nur für den
Betrieb des JAR ohne Docker gedacht. Die Zeitzone des Haushalts ist eine Einstellung in der Oberfläche, keine
Containervariable. Bei MariaDB hängt die App `useServerPrepStmts=true` an `GROCMAN_DB_URL` an; eine URL, die selbst
`useServerPrepStmts=false` setzt, bleibt so, dann können aber Uploads von Dateien mit vielen NUL-, Anführungszeichen-
oder Backslash-Bytes das `max_allowed_packet` des Servers überschreiten und scheitern, und die App meldet beim Start
eine Warnung.

Der Test-Stack `deploy/docker-compose.dev.yml` verwendet feste Entwicklungs-Zugangsdaten. Seine einzigen Variablen
sind `GROCMAN_DEV_HTTP_PORT` (Standard `18080`), `GROCMAN_DEV_ADMINER_PORT` (`18081`), `GROCMAN_DEV_MAILPIT_PORT`
(`18025`) und `GROCMAN_INSTALL_LANGUAGE`. Er übergibt der App `GROCMAN_SMTP_HOST` und `GROCMAN_SMTP_PORT` (Mailpit);
genutzt werden sie ab Meilenstein M2.

### Format der Werte

Die Umgebung hat das Format einer `.env`-Datei von Docker Compose: eine Zeile `<VARIABLE>=<wert>` je Variable.

- Geheimnisse nur aus Buchstaben und Ziffern erzeugen, z. B. mit `openssl rand -hex 32` (64 Zeichen). Dann spielt
  keine der folgenden Regeln eine Rolle.
- `$` leitet einen Verweis auf eine andere Variable ein: ein echtes `$` als `$$` schreiben.
- Ein Leerzeichen gefolgt von `#` beginnt einen Kommentar: `a #b` wird zu `a`. Ohne Leerzeichen gehört `#` zum Wert.
- Leerzeichen um einen Wert ohne Anführungszeichen werden entfernt.
- Anführungszeichen werden entfernt: `'a b'` und `"a b"` ergeben beide `a b`. Innerhalb einfacher Anführungszeichen
  gilt `$` wörtlich und wird nicht verdoppelt.

### Reverse Proxy

GrocMan selbst spricht einfaches HTTP. Für den Zugriff von außerhalb des Heimnetzes einen Reverse Proxy mit HTTPS
davorsetzen (z. B. `https://grocman.example.org`) und `GROCMAN_FORWARD_HEADERS_STRATEGY=native` setzen, damit die App
die ursprüngliche Adresse und das Protokoll aus den `X-Forwarded-*`-Kopfzeilen übernimmt. Ohne Proxy bleibt es bei
`none`.

## Sicherung

Bilder, PDFs und Sprachnotizen liegen in der Datenbank, eine Sicherung enthält also alles. Hochladen ist auf 10 MiB je
Datei begrenzt, aber nicht in der Anzahl: Datenbank und Sicherungen wachsen mit den Dateien, die Benutzer hochladen.

Der Container `grocman-backup` sichert die Datenbank in das Volume `grocman-backup`:

- Dateiname `grocman-<JJJJ-MM-TT>_<HHMMSS>.sql.gz`: gzip-komprimiertes SQL mit Tabellen, Daten, Prozeduren, Events
  und Triggern, mit jedem MariaDB-Client lesbar. Nur der Eigentümer kann die Dateien lesen.
- Zeitplan: Der Container prüft jede Minute die Uhr und sichert, sobald die tägliche Uhrzeit `GROCMAN_BACKUP_TIME`
  vorbei ist, ohne dass es seitdem eine Sicherung gibt. Das deckt den ersten Start einer neuen Installation ab (erste
  Sicherung sofort), einen Server, der zu dieser Zeit ausgeschaltet war oder schlief, und die Tage der
  Zeitumstellung: Es gibt genau eine planmäßige Sicherung je Kalendertag.
- Eine fehlgeschlagene Sicherung hinterlässt keine Datei und wird nach 1, 2, 4, 8 … höchstens 60 Minuten wiederholt.
- Aufbewahrung: Nach jeder erfolgreichen Sicherung werden Sicherungen gelöscht, deren Datum im Dateinamen mehr als
  `GROCMAN_BACKUP_KEEP_DAYS` Tage vor heute liegt. Mit `14` bleiben am 18. Dezember die Sicherungen ab
  dem 4. Dezember erhalten. Die neueste Sicherung wird nie gelöscht, egal wie alt sie ist. Dateien mit anderen Namen
  werden nie angefasst.
- Der Container ist ungesund, wenn der letzte Versuch fehlgeschlagen ist oder die neueste Sicherung älter als
  26 Stunden ist.
- Das Protokoll (`docker logs grocman-backup`) zeigt `Backup ok: <datei>` oder `BACKUP FAILED`, auch für
  manuelle Läufe (markiert mit `Manual:`). Ein fehlgeschlagener manueller Lauf wird ebenfalls vom Zeitplan wiederholt.
- Ungültige Werte von `GROCMAN_BACKUP_TIME`, `GROCMAN_BACKUP_TIME_ZONE` oder `GROCMAN_BACKUP_KEEP_DAYS` beenden den
  Container beim Start mit einer Meldung im Protokoll.
- Bilder, Sprachnotizen und alle anderen Dateien liegen in der Datenbank und sind Teil der Sicherung.

Befehle (auf openmediavault per SSH als `root`):

| Zweck | Befehl |
|---|---|
| Sofort sichern | `docker exec grocman-backup backup now` |
| Sicherungen auflisten | `docker exec grocman-backup ls -l /backup` |
| Verzeichnis des Volumes auf dem Server | `docker volume inspect grocman-backup --format '{{.Mountpoint}}'` |
| Eine Sicherung aus dem Volume kopieren | `docker cp grocman-backup:/backup/<datei> .` |

Das Volume liegt auf demselben Datenträger wie die Datenbank. Sein Verzeichnis regelmäßig auf einen anderen
Datenträger oder Rechner kopieren (z. B. mit einem rsync-Auftrag in openmediavault). Die Werte der Variablen,
vor allem `GROCMAN_SECRET_KEY`, getrennt vom Server sicher aufbewahren: Ohne den Schlüssel lassen sich verschlüsselte
Einstellungen einer wiederhergestellten Datenbank nicht lesen.

### Sicherungs-Image

Die Sicherung läuft in einem eigenen Image `ghcr.io/<owner>/grocman-backup`: das Image `mariadb:12.3` (wegen
seiner Client-Werkzeuge) und das Skript [`deploy/backup/backup.sh`](../../deploy/backup/backup.sh). Auf dem Server
teilt es seine Schichten mit `grocman-db` und braucht daher kaum zusätzlichen Speicherplatz. Die CI veröffentlicht
es zusammen mit dem App-Image unter denselben Tags.
Allein mit `docker run` gestartet braucht das Image `-e MYSQL_PWD=<passwort>`, ein Volume unter `/backup` und
`--tmpfs /var/lib/mysql`; ohne die letzte Option hinterlässt Docker ein anonymes Volume, weil das MariaDB-Basisimage
dort eines festlegt. Das Image lokal bauen und die Tests der Sicherungsregeln (Zeitplan einschließlich der Tage
der Zeitumstellung, Aufbewahrung, Wartezeiten; ohne Datenbank) ausführen, im Wurzelverzeichnis des Repositorys:

```sh
docker build -t grocman-backup:local deploy/backup
bash deploy/backup/test.sh
```

Das App-Image wird gebaut, wie unter [Image lokal bauen](#image-lokal-bauen) beschrieben.

## Wiederherstellung

Eine Wiederherstellung ersetzt die gesamte Datenbank durch den Inhalt einer Sicherung. Alle Änderungen nach der
Sicherung gehen verloren.

### Wiederherstellung in der laufenden Installation

1. Sicherungen auflisten und eine auswählen: `docker exec grocman-backup ls -l /backup`
2. Prüfen, dass das Archiv vollständig ist (`<datei>` ersetzen); es darf nichts ausgegeben werden:
   `docker exec grocman-backup gzip -t /backup/<datei>`
3. Die App anhalten: `docker stop grocman-app`
4. Die Datenbank leeren:
   `docker exec grocman-backup mariadb --host=db --user=grocman -e 'DROP DATABASE grocman; CREATE DATABASE grocman'`
5. Die Sicherung einspielen:
   `docker exec grocman-backup bash -c 'set -o pipefail; zcat /backup/<datei> | mariadb --host=db --user=grocman grocman'`
   Erscheint dabei ein Fehler, ist die Datenbank unvollständig: Schritte 4 und 5 mit einer anderen Sicherung
   wiederholen.
6. Die App starten: `docker start grocman-app`
7. Prüfen, dass sie gesund wird: `docker inspect --format '{{.State.Health.Status}}' grocman-app` zeigt `healthy`.

Der Sicherungscontainer kennt das Datenbankpasswort bereits; es muss nicht eingegeben werden.

### Wiederherstellung auf einem neuen Server

1. GrocMan wie unter [Installation](#installation) beschrieben einrichten, mit demselben `GROCMAN_SECRET_KEY` wie
   zuvor. Die übrigen Passwörter dürfen neu sein.
2. Warten, bis `grocman-app` gesund ist.
3. Die Sicherung unter einem Namen in das Sicherungs-Volume kopieren, den die Aufbewahrung nie anfasst:
   `docker cp <datei> grocman-backup:/backup/restore.sql.gz`
4. Mit den Schritten 2 bis 7 des vorigen Abschnitts fortfahren, mit `restore.sql.gz` als `<datei>`.

## Update

1. Eine Sicherung erstellen: `docker exec grocman-backup backup now`
2. openmediavault: die Datei unter **Dienste > Compose > Dateien** auswählen und **Pull**, danach **Up** drücken;
   **Pull** lädt beide Images. Andere Rechner: `docker compose pull` und `docker compose up -d`.
3. Warten, bis `grocman-app` gesund ist. Änderungen an der Datenbank werden beim Start automatisch ausgeführt.

Mit `GROCMAN_VERSION=latest` bringt jedes Pull den neuesten Stand von `main`. Wer auf einer Version bleiben will,
setzt `GROCMAN_VERSION` auf diese Version (z. B. `1.2.3`, oder `1.2` für ihre neueste Patch-Version) und ändert sie
bewusst. Zurück auf eine ältere Version geht es nur mit der
Sicherung von vor dem Update, weil die Datenbank bereits geändert sein kann.

Beide Images tragen immer dieselben Tags. Gibt es einen Tag nur für eines von beiden, schlägt **Pull** für den
ganzen Stack fehl: `GROCMAN_VERSION` auf eine Version setzen, die es für beide gibt.

Neue MariaDB-Patch-Versionen der Linie 12.3 kommen ebenfalls mit **Pull**; `grocman-db` aktualisiert seine
Systemtabellen selbst.

## Images und CI

GitHub Actions ([`.github/workflows/ci.yml`](../../.github/workflows/ci.yml)) testen, bauen und veröffentlichen
alles. Jeder Befehl eines Jobs läuft auch lokal genauso.

| Job | Wann | Was |
|---|---|---|
| Backend | jeder Push und Pull Request | `./gradlew clean check bootJar` in `backend/`: Tests mit H2, MariaDB und PostgreSQL, Abdeckungsschwellen |
| Web | jeder Push und Pull Request | `npm ci` und `npm run check` in `web/`: Lint, Typen, Tests, Build nach `web/dist` |
| Android | jeder Push und Pull Request | `./gradlew check assembleDebug` in `android/`: Lint, Tests, Abdeckung, Debug-APK |
| Dokumentation | jeder Push und Pull Request | `sh scripts/check-docs.sh` |
| Sicherungs-Image | jeder Push und Pull Request | baut `deploy/backup` und führt darin `bash deploy/backup/test.sh` aus |
| Vollständiges Image | jeder Push und Pull Request | `sh scripts/build-image.sh` mit JAR, Weboberfläche und Debug-APK, danach `bash scripts/smoke-test-image.sh`: startet es mit einer Datenbank und ruft `/`, `/api/v1/i18n/en?scope=web` und `/download/grocman.apk` ab |
| Signiertes Release-APK | Push auf `main`, Versions-Tag `v*` | `./gradlew assembleRelease` mit dem Signaturschlüssel aus den Secrets; Artefakt `apk-release` |
| Images veröffentlichen | Push auf `main`, Versions-Tag `v*`, Signaturschlüssel vorhanden | baut das Image mit dem Release-APK, prüft es mit dem Smoke-Test und schiebt `ghcr.io/<owner>/grocman` und `ghcr.io/<owner>/grocman-backup` |

Pull Requests sehen die Secrets nie und veröffentlichen nichts. Ohne die vier Signatur-Secrets baut ein Push auf
`main` nur das Debug-APK und veröffentlicht nichts; die Job-Zusammenfassung sagt das. Ein GitHub-Release wird nicht
angelegt: Releases entstehen von Hand.

### Image-Tags

Beide Images erhalten immer dieselben Tags (`scripts/image-tags.sh`):

| Ereignis | Tags | Versions-Label |
|---|---|---|
| Push auf `main` | `latest`, kurzer Commit-SHA (z. B. `3c049b8`) | `main-<sha>` |
| Tag `v1.2.3` | `1.2.3`, `1.2`, kurzer Commit-SHA | `1.2.3` |
| Tag `v1.2.3-rc.1` (Vorabversion) | `1.2.3-rc.1`, kurzer Commit-SHA | `1.2.3-rc.1` |

Die Images tragen die OCI-Labels Quelle, Revision, Erstellungszeit, Lizenz `GPL-3.0-or-later` und Version.

### Image lokal bauen

Im Wurzelverzeichnis des Repositorys (unter Windows in Git Bash); der Build-Kontext ist das Wurzelverzeichnis, und
`backend/Dockerfile.dockerignore` lässt nur das JAR, `web/dist` und das APK durch:

```sh
(cd web && npm ci && npm run build)
(cd android && ./gradlew assembleDebug)
(cd backend && ./gradlew bootJar)
sh scripts/build-image.sh grocman:local
bash scripts/smoke-test-image.sh grocman:local android/app/build/outputs/apk/debug/app-debug.apk
```

Der Android-Schritt ist freiwillig: Ohne APK wird das Image trotzdem gebaut, und der Download antwortet mit 404. Ein
signiertes Release-APK (`app-release.apk`) hat Vorrang vor dem Debug-APK. Der Test-Stack
`deploy/docker-compose.dev.yml` baut dasselbe Image aus denselben Ergebnissen.

### Signaturschlüssel der App

Android installiert ein Update einer App nur, wenn es mit demselben Schlüssel signiert ist wie die installierte
Version. Der hier erzeugte Schlüssel signiert deshalb von nun an jedes APK von GrocMan. Geht er verloren, lässt sich
kein neues APK mehr über eine vorhandene App installieren: Jedes Telefon müsste die App deinstallieren und verlöre
ihre lokalen Daten. Gelangt er an Dritte, können sie eine App bauen, die Android als Update annimmt. Die
Keystore-Datei und ihre Passwörter in einem Passwortmanager und an einem zweiten sicheren Ort aufbewahren, für
immer, und nie committen (das Repository ist öffentlich).

1. Den Keystore einmalig anlegen (`keytool` des JDK; es fragt nach Passwort und Namen):
   `keytool -genkeypair -v -keystore grocman-release.jks -storetype PKCS12 -alias grocman -keyalg RSA -keysize 4096 -validity 10000`
   Bei PKCS12 hat der Schlüssel dasselbe Passwort wie der Keystore.
2. Für das Secret kodieren: Git Bash oder Linux `base64 -w0 grocman-release.jks > grocman-release.jks.b64`,
   PowerShell `[Convert]::ToBase64String([IO.File]::ReadAllBytes("grocman-release.jks")) > grocman-release.jks.b64`.
3. Die vier Repository-Secrets speichern (GitHub: **Settings > Secrets and variables > Actions > New repository
   secret** oder `gh secret set <name>`, das nach dem Wert fragt):

| Secret | Wert |
|---|---|
| `GROCMAN_KEYSTORE_BASE64` | Inhalt von `grocman-release.jks.b64` (`gh secret set GROCMAN_KEYSTORE_BASE64 < grocman-release.jks.b64`) |
| `GROCMAN_KEYSTORE_PASSWORD` | Passwort des Keystores |
| `GROCMAN_KEY_ALIAS` | `grocman` (der Alias aus Schritt 1) |
| `GROCMAN_KEY_PASSWORD` | Passwort des Schlüssels; bei PKCS12 das Keystore-Passwort |

4. `grocman-release.jks.b64` löschen; `grocman-release.jks` nur an den oben genannten sicheren Orten aufbewahren.

Die CI dekodiert den Keystore in eine temporäre Datei außerhalb des Arbeitsverzeichnisses, übergibt ihren Pfad als
`GROCMAN_KEYSTORE_FILE` und die Passwörter als Umgebungsvariablen an Gradle (`android/app/build.gradle.kts`) und
löscht die Datei am Ende des Jobs, auch nach einem Fehler. Ein lokaler Release-Build liest dieselben vier
Variablen.

### Pakete veröffentlichen

Nach dem ersten erfolgreichen Lauf auf `main` gibt es beide Pakete unter dem GitHub-Konto, zunächst privat:

1. GitHub: Profil oder Organisation > **Packages** > `grocman` > **Package settings** > **Change visibility** >
   **Public**. Ebenso für `grocman-backup`.
2. Auf dem Server `GROCMAN_IMAGE_OWNER` auf das GitHub-Konto in Kleinbuchstaben setzen und `GROCMAN_VERSION=latest`
   lassen oder eine Version setzen; danach **Pull** und **Up** (siehe [Update](#update)).

Privat gebliebene Pakete brauchen `docker login ghcr.io` auf dem Server (siehe [Voraussetzungen](#voraussetzungen)).

## Import aus Grocy

Geplant für Meilenstein M3 (Dialog W26).
