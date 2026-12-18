# Betriebshandbuch

[English](../en/operations.md) | Deutsch

## Überblick

GrocMan läuft als Docker-Compose-Stack. Die Datei [`deploy/docker-compose.yml`](../../deploy/docker-compose.yml) ist
eigenständig: Sie lässt sich in das Compose-Plugin von openmediavault einfügen oder mit `docker compose` auf jedem
Docker-Rechner verwenden. Alle Einstellungen, die hier nicht aufgeführt sind, werden in der Oberfläche gepflegt.

| Container | Zweck | Veröffentlicht |
|---|---|---|
| `grocman-app` | Backend (später auch Weboberfläche und APK-Download), Image `ghcr.io/takvorian/grocman` | Port `GROCMAN_HTTP_PORT` (Standard 8080) |
| `grocman-db` | MariaDB 12.3 (LTS), Volume `grocman-db` | nein |
| `grocman-backup` | Tägliche Datenbanksicherung in das Volume `grocman-backup` | nein |

Alle Container teilen sich das Netz `grocman`. Die Datenbank ist nur innerhalb dieses Netzes erreichbar.

## Installation

### Voraussetzungen

- openmediavault mit dem Plugin **openmediavault-compose** oder ein beliebiger Rechner mit Docker Engine und
  Docker Compose v2.
- Etwa 1 GB freier Arbeitsspeicher für die App (`GROCMAN_APP_MEMORY`) zuzüglich Datenbank.
- Das Image wird von `ghcr.io/takvorian/grocman` geladen. Veröffentlicht wird es von den CI-Workflows, die innerhalb
  von Meilenstein M0 geplant sind. Ist das Paket nicht öffentlich, einmalig auf dem Server mit `docker login ghcr.io`
  und einem Token anmelden, das nur das Recht `read:packages` hat.

### openmediavault mit dem Compose-Plugin

1. **System > Plugins**: `openmediavault-compose` installieren.
2. **Dienste > Compose > Einstellungen**: einen freigegebenen Ordner für die Compose-Dateien wählen und speichern.
3. **Dienste > Compose > Dateien**: eine neue Datei anlegen.
   - **Name**: `grocman`
   - **Datei**: der Inhalt von `deploy/docker-compose.yml`, unverändert.
   - **Umgebung**: der Betriebsteil von [`deploy/.env.example`](../../deploy/.env.example). Jedes `change-me` durch
     einen eigenen Wert ersetzen, z. B. erzeugt mit `openssl rand -base64 32`. Ein `$` im Wert als `$$` schreiben.
4. Speichern, die Datei auswählen und **Up** drücken.
5. Warten, bis alle drei Container gesund sind (**Dienste > Compose > Container** oder `docker ps`). Der erste Start
   legt das Datenbankschema an und dauert bis zu einer Minute.
6. `http://<server>:<GROCMAN_HTTP_PORT>/actuator/health` aufrufen, z. B. `http://nas.example.org:8080/actuator/health`.
   Die Antwort lautet `{"status":"UP", ...}`.

Fehlt eine Pflichtvariable, startet das Plugin den Stack nicht und nennt die Variable.

### Andere Docker-Rechner

`deploy/docker-compose.yml` und `deploy/.env.example` in ein Verzeichnis kopieren, `.env.example` in `.env`
umbenennen, die Werte eintragen und starten:

```sh
docker compose up -d
```

### Erste Anmeldung

Mit dem Benutzer `GROCMAN_ADMIN_USERNAME` (Standard `admin`) und dem Passwort `GROCMAN_ADMIN_PASSWORD` anmelden.
Danach muss sofort ein neues Passwort gewählt werden. Der Administrator wird nur beim allerersten Start angelegt;
spätere Änderungen der beiden Variablen wirken nicht mehr. Die Anmeldung kommt innerhalb von Meilenstein M0, die
Weboberfläche später in M0.

## Konfiguration

### Variablen

Variablen von `deploy/docker-compose.yml`. Pflichtvariablen haben keinen Standardwert; ohne sie startet der Stack nicht.

| Variable | Pflicht | Standard | Bedeutung |
|---|---|---|---|
| `GROCMAN_VERSION` | nein | `latest` | Image-Tag von `ghcr.io/takvorian/grocman`, z. B. eine Release-Version |
| `GROCMAN_HTTP_PORT` | nein | `8080` | Port auf dem Server für Weboberfläche und API |
| `GROCMAN_APP_MEMORY` | nein | `1g` | Speichergrenze des App-Containers; der Java-Heap nimmt 75 % davon |
| `GROCMAN_DB_PASSWORD` | ja | – | Passwort des Datenbankbenutzers `grocman` (App, Datenbank, Sicherung) |
| `GROCMAN_DB_ROOT_PASSWORD` | ja | – | Passwort des Datenbankbenutzers `root`; nur für die Administration |
| `GROCMAN_ADMIN_USERNAME` | nein | `admin` | Benutzername des Administrators, der beim ersten Start angelegt wird |
| `GROCMAN_ADMIN_PASSWORD` | ja | – | Erstes Passwort dieses Administrators; muss bei der ersten Anmeldung geändert werden |
| `GROCMAN_INSTALL_LANGUAGE` | nein | `en` | Sprache der beim ersten Start angelegten Daten (Einheiten, Rollen, Schlüssel): `en` oder `de` |
| `GROCMAN_FORWARD_HEADERS_STRATEGY` | nein | `none` | `native` hinter einem Reverse Proxy, siehe unten |
| `GROCMAN_SECRET_KEY` | ja | – | Schlüssel für verschlüsselte Einstellungen (SMTP-Passwort, Schlüssel externer Dienste); genutzt ab Meilenstein M0 (Einstellungen) |
| `GROCMAN_BACKUP_TIME` | nein | `03:00` | Uhrzeit der täglichen Sicherung (`HH:MM`) |
| `GROCMAN_BACKUP_TIME_ZONE` | nein | `Europe/Berlin` | Zeitzone von `GROCMAN_BACKUP_TIME` und der Dateinamen |
| `GROCMAN_BACKUP_KEEP_DAYS` | nein | `14` | Sicherungen, die älter als diese Anzahl Tage sind, werden gelöscht |

Die Datenbankverbindung der App (`GROCMAN_DB_URL`, `GROCMAN_DB_USER`) setzt die Compose-Datei selbst. Die App hört im
Container auf Port 8080; für einen anderen Port auf dem Server `GROCMAN_HTTP_PORT` ändern. Die Zeitzone des Haushalts
ist eine Einstellung in der Oberfläche, keine Containervariable.

Der Test-Stack `deploy/docker-compose.dev.yml` verwendet feste Entwicklungs-Zugangsdaten. Seine einzigen Variablen
sind `GROCMAN_DEV_HTTP_PORT` (Standard `18080`), `GROCMAN_DEV_ADMINER_PORT` (`18081`), `GROCMAN_DEV_MAILPIT_PORT`
(`18025`) und `GROCMAN_INSTALL_LANGUAGE`. Er übergibt der App `GROCMAN_SMTP_HOST` und `GROCMAN_SMTP_PORT` (Mailpit);
genutzt werden sie ab Meilenstein M2.

### Reverse Proxy

GrocMan selbst spricht einfaches HTTP. Für den Zugriff von außerhalb des Heimnetzes einen Reverse Proxy mit HTTPS
davorsetzen (z. B. `https://grocman.example.org`) und `GROCMAN_FORWARD_HEADERS_STRATEGY=native` setzen, damit die App
die ursprüngliche Adresse und das Protokoll aus den `X-Forwarded-*`-Kopfzeilen übernimmt. Ohne Proxy bleibt es bei
`none`.

## Sicherung

Der Container `grocman-backup` sichert die Datenbank täglich um `GROCMAN_BACKUP_TIME` in das Volume `grocman-backup`:

- Dateiname `grocman-<JJJJ-MM-TT>_<HHMMSS>.sql.gz` (gzip-komprimiertes SQL, mit jedem MariaDB-Client lesbar).
- Sicherungen, die älter als `GROCMAN_BACKUP_KEEP_DAYS` Tage sind, werden nach jeder erfolgreichen Sicherung gelöscht.
- Das Protokoll (`docker logs grocman-backup`) zeigt `Backup ok: <datei>` oder `BACKUP FAILED`. Eine fehlgeschlagene
  Sicherung hinterlässt keine Datei.
- Bilder, Sprachnotizen und alle anderen Dateien liegen in der Datenbank und sind Teil der Sicherung.

Befehle (auf openmediavault per SSH als `root`):

| Zweck | Befehl |
|---|---|
| Sofort sichern | `docker exec grocman-backup backup-now` |
| Sicherungen auflisten | `docker exec grocman-backup ls -l /backup` |
| Verzeichnis des Volumes auf dem Server | `docker volume inspect grocman-backup --format '{{.Mountpoint}}'` |
| Eine Sicherung aus dem Volume kopieren | `docker cp grocman-backup:/backup/<datei> .` |

Das Volume liegt auf demselben Datenträger wie die Datenbank. Sein Verzeichnis regelmäßig auf einen anderen
Datenträger oder Rechner kopieren (z. B. mit einem rsync-Auftrag in openmediavault). Die Werte der Variablen,
vor allem `GROCMAN_SECRET_KEY`, getrennt vom Server sicher aufbewahren: Ohne den Schlüssel lassen sich verschlüsselte
Einstellungen einer wiederhergestellten Datenbank nicht lesen.

## Wiederherstellung

Eine Wiederherstellung ersetzt die gesamte Datenbank durch den Inhalt einer Sicherung. Alle Änderungen nach der
Sicherung gehen verloren.

### Wiederherstellung in der laufenden Installation

1. Sicherungen auflisten und eine auswählen: `docker exec grocman-backup ls -l /backup`
2. Die App anhalten: `docker stop grocman-app`
3. Die Datenbank leeren:
   `docker exec grocman-backup mariadb --host=db --user=grocman -e 'DROP DATABASE grocman; CREATE DATABASE grocman'`
4. Die Sicherung einspielen (`<datei>` ersetzen):
   `docker exec grocman-backup bash -c 'zcat /backup/<datei> | mariadb --host=db --user=grocman grocman'`
5. Die App starten: `docker start grocman-app`
6. Prüfen, dass sie gesund wird: `docker inspect --format '{{.State.Health.Status}}' grocman-app` zeigt `healthy`.

Der Sicherungscontainer kennt das Datenbankpasswort bereits; es muss nicht eingegeben werden.

### Wiederherstellung auf einem neuen Server

1. GrocMan wie unter [Installation](#installation) beschrieben einrichten, mit demselben `GROCMAN_SECRET_KEY` wie
   zuvor. Die übrigen Passwörter dürfen neu sein.
2. Warten, bis `grocman-app` gesund ist.
3. Die Sicherung in das Sicherungs-Volume kopieren: `docker cp <datei> grocman-backup:/backup/`
4. Mit den Schritten 2 bis 6 des vorigen Abschnitts fortfahren.

## Update

1. Eine Sicherung erstellen: `docker exec grocman-backup backup-now`
2. openmediavault: die Datei unter **Dienste > Compose > Dateien** auswählen und **Pull**, danach **Up** drücken.
   Andere Rechner: `docker compose pull` und `docker compose up -d`.
3. Warten, bis `grocman-app` gesund ist. Änderungen an der Datenbank werden beim Start automatisch ausgeführt.

Mit `GROCMAN_VERSION=latest` bringt jedes Pull das neueste Release. Wer auf einer Version bleiben will, setzt
`GROCMAN_VERSION` auf diese Version und ändert sie bewusst. Zurück auf eine ältere Version geht es nur mit der
Sicherung von vor dem Update, weil die Datenbank bereits geändert sein kann.

Neue MariaDB-Patch-Versionen der Linie 12.3 kommen ebenfalls mit **Pull**; `grocman-db` aktualisiert seine
Systemtabellen selbst.

## Import aus Grocy

Geplant für Meilenstein M3 (Dialog W26).
