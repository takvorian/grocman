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
- Ein Rechner mit x86-64-Prozessor (amd64): Die Images werden nur für `linux/amd64` gebaut.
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
| `GROCMAN_SMTP_HOST` | nein | – | Vorgabe der Einstellung „Mailserver“, siehe [E-Mails](#e-mails); ohne Mailserver werden keine E-Mails versendet |
| `GROCMAN_SMTP_PORT` | nein | `587` | Vorgabe der Einstellung „Port“ des Mailservers |
| `GROCMAN_SMTP_SECURITY` | nein | `STARTTLS` | Vorgabe der Einstellung „Verschlüsselung“: `NONE`, `STARTTLS` oder `TLS` |
| `GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE` | nein | – | Pfad im Container zu einer PEM-Datei mit Zertifikaten, denen für den Mailserver zusätzlich vertraut wird, siehe [E-Mails](#e-mails) |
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

Betrieben wird GrocMan mit MariaDB (so liefert es die Compose-Datei) oder PostgreSQL; gegen beide laufen alle
Integrationstests. H2, die Datenbank im Speicher des Profils `dev`, ist nur für Tests und Entwicklung gedacht: Ihre
Fremdschlüssel sehen die noch nicht festgeschriebenen Zeilen einer gleichzeitig laufenden Transaktion nicht, sodass
zwei gleichzeitige Änderungen einen Verweis auf einen gelöschten Datensatz hinterlassen können, den MariaDB und
PostgreSQL ablehnen.

Der Test-Stack `deploy/docker-compose.dev.yml` verwendet feste Entwicklungs-Zugangsdaten. Seine einzigen Variablen
sind `GROCMAN_DEV_HTTP_PORT` (Standard `18080`), `GROCMAN_DEV_ADMINER_PORT` (`18081`), `GROCMAN_DEV_MAILPIT_PORT`
(`18025`) und `GROCMAN_INSTALL_LANGUAGE`. Er übergibt der App `GROCMAN_SMTP_HOST`,
`GROCMAN_SMTP_PORT` und `GROCMAN_SMTP_SECURITY`, sodass jede E-Mail an Mailpit geht, sobald eine Absenderadresse
eingetragen ist.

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

### Kamera der Web-Oberfläche

Die Web-Oberfläche liest Barcodes und Etiketten mit der Kamera des Geräts. Browser erlauben eine Kamera nur auf Seiten,
die über HTTPS oder auf demselben Rechner über `http://localhost` geöffnet wurden. Über einfaches HTTP, den üblichen Fall
im Heimnetz, fehlt deshalb die Schaltfläche „Mit Kamera scannen“; Tippen und Handscanner funktionieren überall. Um die
Kamera zu verwenden, setzen Sie einen Reverse Proxy mit einem Zertifikat, dem das Gerät vertraut, vor GrocMan (siehe
oben) und öffnen Sie die Web-Oberfläche über dessen Adresse. Der Proxy darf die Kamera nicht mit einem Header
`Permissions-Policy` verbieten. Das Bild bleibt im Browser: Nichts davon wird gespeichert oder an einen Server gesendet.
Die Android-App wird mit einem eigenen Scanner scannen und hängt nicht davon ab.

### Barcode-Suche

Wird ein neues Produkt über einen Barcode angelegt, fragt der Server nacheinander Barcode-Dienste nach Name, Marke,
Inhalt, Kategorie, Nährwerten und einem Bild. Verwaltet werden die Dienste mit der Berechtigung, Einstellungen zu
ändern, auf der Seite „Einstellungen → Barcode-Suche“ oder über die REST-Ressource `/api/v1/barcode-providers`. Soll
der Server nichts ins Internet senden, deaktiviere alle Dienste: Produkte werden dann von Hand angelegt.

- **Die Seite:** Die Liste zeigt die Dienste in der Reihenfolge, in der sie gefragt werden. Ändere sie durch Ziehen,
  mit den Pfeilschaltflächen oder mit der Tastatur: Leertaste auf dem Griff, Pfeiltasten, Leertaste. Das Menü einer
  Zeile testet, aktiviert und deaktiviert einen Dienst und löscht einen eigenen; ein Klick auf den Namen öffnet seine
  Einstellungen.
- **Test mit Barcode:** Der Test fragt den Dienst mit seinen gespeicherten Einstellungen, auch wenn er inaktiv ist.
  Speichere Änderungen, bevor du sie testest.
- **Zugangsdaten:** Ein gespeicherter Schlüssel oder Wert einer Kopfzeile wird nie angezeigt, nur „Gespeichert“. „Ändern“
  ersetzt ihn, „Entfernen“ löscht den Schlüssel; beides gilt, sobald du speicherst. Der Wert einer
  Kopfzeile wird mit ihr gelöscht. Benennst du eine Kopfzeile um, gib ihren Wert neu ein; erhält sie den Namen einer
  entfernten, übernimmt sie deren gespeicherten Wert.

- **Mitgelieferte Dienste:** Open Food Facts, Open Beauty Facts, Open Products Facts und Open Pet Food Facts, alle
  aktiv, ohne Schlüssel. Sie lassen sich deaktivieren und umsortieren, nicht löschen.
- **Was ein Dienst erfährt:** den Barcode, die öffentliche Adresse deines Internetanschlusses sowie Name und Version
  von GrocMan mit einem Kontakt, voreingestellt ist die Adresse des Projekts. Trage beim Dienst einen anderen Kontakt
  ein, wenn du selbst erreichbar sein willst. Gesendet werden nur EAN- und UPC-Codes mit richtiger Prüfziffer.
- **Grenzen:** Ein Dienst hat 3 Sekunden Zeit zu antworten, dann wird der nächste gefragt. Open Food Facts erlaubt 15
  Anfragen pro Minute; GrocMan zählt alle vier Dienste zusammen, sendet nicht mehr und pausiert, wenn ein Dienst darum
  bittet. Antworten werden 30 Tage aufbewahrt, Fehler nie. Mehrere gleichzeitige Anfragen zum selben Barcode zählen
  einmal.
- **Inhalt:** Er wird nur übernommen, wenn der ganze Text verstanden wird, etwa `500 g`, `4 x 125 g` oder
  `100 g x 4`. Bei einem Bruch (`1/2 l`), einem Bereich (`1-2 kg`) oder einer ungefähren Angabe wird nur der Text
  gezeigt. Dasselbe gilt für `1.500 g`: Das kann 1,5 g wie auch 1500 g heißen; `1.500 kg` können nur anderthalb sein.
- **Eigene Dienste:** jeder Dienst, der eine `GET`-Anfrage mit JSON beantwortet: eine Adresse mit `{barcode}`,
  wahlweise Kopfzeilen der Anfrage und je Wert ein Pfad, etwa `$.product.name` oder `$.items[0].title`. Ein Pfad für den Namen
  ist nötig. Verlangt der Dienst seinen Schlüssel in der Adresse, schreibe dort `{key}` und gib den Schlüssel getrennt
  ein. Schreibe den Schlüssel nie in die Adresse selbst: Die Adresse wird angezeigt, der Schlüssel nicht. Schlüssel
  und Werte der Kopfzeilen werden mit `GROCMAN_SECRET_KEY` verschlüsselt gespeichert; führt die Adresse zu einem anderen
  Server, müssen sie neu eingegeben werden. Ändert sich `GROCMAN_SECRET_KEY`, zeigt der Dienst, welche
  Werte fehlen, und wird nicht gefragt, bis du sie neu eingibst; seine anderen Einstellungen lassen sich weiter ändern,
  und er lässt sich abschalten. Der Test mit einem Barcode zeigt die Rohantwort neben den daraus gelesenen Werten.
  Schlüssel und Werte der Kopfzeilen erscheinen dort als `***`, auch wenn ein solcher Wert ein gewöhnliches Wort der Antwort
  ist.
- **Dienste, die Zugangsdaten wiederholen:** Enthält ein Wert der Antwort den Schlüssel oder den Wert einer Kopfzeile mit
  Zugangsdaten, lässt die Suche ihn weg; ohne seinen Namen gilt das Produkt als nicht gefunden. Als Kopfzeile
  mit Zugangsdaten gilt eine, deren Name `auth`, `cookie`, `credential`, `key`, `passwd`, `password`, `pwd`,
  `secret`, `session`, `signature` oder `token` enthält; jeder Teil ihres Werts zählt, etwa beide Werte eines Cookies.
  Werte mit weniger als 4 Zeichen werden weder verdeckt noch weggelassen: Verwende keinen so kurzen Wert als Geheimnis.
- **Welche Adressen erlaubt sind:** Ein eigener Dienst darf im Heimnetz stehen, auch auf demselben Rechner,
  wenn du dessen Adresse in diesem Netz einträgst. `localhost`, Link-Local-Adressen und die bekannten Adressen,
  unter denen Cloud-Rechner Zugangsdaten herausgeben, werden nie gefragt. Bilder werden nur aus dem Internet oder vom
  Server des eigenen Dienstes geladen. Weiterleitungen wird nicht gefolgt; gib die endgültige Adresse ein.

**Lizenzen:** Die Daten der Dienste von Open Food Facts stehen unter der [Open Database License (ODbL)
1.0](https://opendatacommons.org/licenses/odbl/1-0/), ihre Bilder unter [CC BY-SA
3.0](https://creativecommons.org/licenses/by-sa/3.0/). GrocMan speichert Dienst, Produktseite und Lizenz beim Produkt
und bei einem übernommenen Bild; eine Kopie des Produkts behält die Herkunft ihrer Daten. Innerhalb des Haushalts ist
sonst nichts nötig. Wenn du Daten oder Bilder veröffentlichst, nenne die Quelle und behalte die Lizenz bei. Für eigene
Dienste gelten deren Nutzungsbedingungen; prüfe, ob sie das Speichern der Daten erlauben.

### E-Mails

GrocMan versendet E-Mails über einen Mailserver (SMTP) deiner Wahl, etwa den deines Mailanbieters. Die Einstellungen
haben den Vorsatz `notifications.` in der REST-Ressource `/api/v1/settings` und verlangen das Recht, Einstellungen zu
ändern.

- **Nötig:** Mailserver (`smtpHost`) und Absenderadresse (`senderAddress`). Ohne sie werden keine E-Mails versendet.
- **Verschlüsselung** (`smtpSecurity`): `STARTTLS` (meist Port 587) oder `TLS` (meist Port 465). Bietet der Server die
  gewählte Verschlüsselung nicht an, wird nichts gesendet, auch nicht das Passwort. Das Zertifikat muss von einer
  öffentlichen Zertifizierungsstelle oder aus der unten beschriebenen Datei stammen und den Server so nennen, wie du ihn
  eingetragen hast. Mit `NONE` gehen Passwort und E-Mails unverschlüsselt über das Netz und sind unterwegs lesbar: Verwende
  es nur für einen Server neben GrocMan.
- **Mailserver mit eigenem Zertifikat** (selbst signiert oder von einer privaten Zertifizierungsstelle): Exportiere das
  Zertifikat, zum Beispiel mit
  `openssl s_client -connect mail.example.org:587 -starttls smtp -showcerts </dev/null | openssl x509 > mail-server.pem`
  (Port 465: ohne `-starttls smtp`), und vergleiche seinen Fingerabdruck (`openssl x509 -in mail-server.pem -noout -fingerprint -sha256`)
  mit dem, den der Mailserver selbst anzeigt. Bei einer privaten Zertifizierungsstelle nimm stattdessen deren Zertifikat.
  Binde die Datei nur lesbar in den Container `grocman-app` ein (auskommentiertes Beispiel in `deploy/docker-compose.yml`)
  und setze `GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE` auf ihren Pfad im Container, etwa `/app/mail-server.pem`. Sie darf
  mehrere Zertifikate hintereinander enthalten, aber nur Zertifikate, keinen privaten Schlüssel. Ihnen wird zusätzlich zu den öffentlichen vertraut und nur für den
  Mailserver; der Name wird weiterhin geprüft. Die Datei wird beim Start gelesen: Starte GrocMan nach einer Änderung neu.
- **Anmeldung:** Benutzername (`smtpUsername`) und Passwort (`smtpPassword`); ohne Benutzernamen meldet sich GrocMan nicht
  an. Das Passwort wird mit `GROCMAN_SECRET_KEY` verschlüsselt gespeichert und nie angezeigt. Es gehört zu seinem Server:
  Änderst du Server, Port oder Verschlüsselung, gib es im selben Schritt neu ein oder lösche es vorher.
- **Umgebung:** `GROCMAN_SMTP_HOST`, `GROCMAN_SMTP_PORT` und `GROCMAN_SMTP_SECURITY` sind nur Vorgaben. Ein in den
  Einstellungen gespeicherter Wert geht vor, eine zurückgesetzte Einstellung kehrt zu ihnen zurück. Mit einem ungültigen
  Wert, etwa einem Servernamen mit Port oder einer Zertifikatsdatei, die fehlt oder kein Zertifikat enthält, startet
  GrocMan nicht; das Log nennt die Variable.
- **Adresse des Servers:** Jede Adresse ist erlaubt, auch im Heimnetz. Im Container ist `localhost` der Container selbst;
  für einen Mailserver auf demselben Rechner trage dessen Adresse in deinem Netz ein. Wer Einstellungen
  ändern darf, kann deshalb an der Testmail erkennen, ob ein Port im Netz des Servers offen, geschlossen oder stumm ist:
  Gib dieses Recht nur Personen, die das wissen dürfen.
- **Testmail:** `POST /api/v1/notifications/test-mail` sendet mit den gespeicherten Einstellungen eine E-Mail an den
  angemeldeten Benutzer, dessen Profil eine E-Mail-Adresse braucht, und nennt den Grund, wenn es nicht gelingt. Im Log
  stehen die Art des Fehlers und der Antwortcode des Mailservers, nie Benutzername, Passwort oder der Text des Servers.
- **Zeitlimit:** Ein Mailserver hat für alles zusammen 25 Sekunden.
- **Empfänger:** `mailRecipients` enthält die Nummern der Benutzer, die E-Mails erhalten. Jeder Benutzer kann einzelne
  Ereignisse abbestellen (`user.unsubscribedNotifications` in `/api/v1/me/settings`).

### Benachrichtigungen per E-Mail

GrocMan meldet den Benutzern in `mailRecipients` Bestand, der zu kühlen ist, bald abläuft oder abgelaufen ist, und
Produkte unter ihrem Mindestbestand. Auch diese Einstellungen haben den Vorsatz `notifications.`; welche Ereignisse
überhaupt per E-Mail gemeldet werden, stellst du je Ereignis ein, etwa `expiringChannels` mit `EMAIL`.

- **Tägliche E-Mail:** Ab `dailyMailTime` in der Zeitzone der Installation (`general.timeZone`) erhält jeder Empfänger eine
  E-Mail mit allem, was dann offen ist und ihm noch nicht gemeldet wurde. Gibt es nichts Neues, kommt keine E-Mail.
  Lief GrocMan zu dieser Zeit nicht, folgt die E-Mail noch am selben Tag. Es gibt höchstens eine pro Tag, auch wenn du
  die Uhrzeit im Lauf des Tages änderst.
- **Zu kühlen sofort:** Mit `toChillAtOnce` folgt eine E-Mail über neuen zu kühlenden Bestand innerhalb weniger Minuten.
  Die tägliche E-Mail wiederholt sie nicht.
- **Mailserver nicht erreichbar oder überlastet:** GrocMan versucht es nach 5, 15, 45 und 135 Minuten erneut und gibt die
  E-Mail dann auf. Was dann noch offen ist, steht in der nächsten täglichen E-Mail.
- **Vom Mailserver abgelehnt** (Anmeldung, Verschlüsselung, Absender, Adresse des Benutzers, Inhalt): Die E-Mail wird am
  selben Tag nicht erneut versucht. Korrigiere die Einstellungen oder die Adresse und prüfe sie mit der Testmail; was
  noch offen ist, steht in der nächsten täglichen E-Mail. Manche Mailserver lehnen die Adresse des Benutzers ab, obwohl
  nur die Anmeldung fehlt („relay access denied“).
- **Nie doppelt:** Bricht die Verbindung ab oder läuft die Zeit ab, nachdem die ganze E-Mail übergeben war, kann sie
  angekommen sein und wird nicht noch einmal gesendet. Nur dann ist eine E-Mail endgültig verloren; alles andere wird
  nachgeholt.
- **Ohne Mailserver** wird nichts gesendet und auch nichts angesammelt: Sobald einer eingetragen ist, nennt die nächste
  E-Mail nur, was zu diesem Zeitpunkt offen ist.
- Das Log nennt die Nummern der E-Mail und des Benutzers und die Art des Fehlers, nie eine Adresse.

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
| Backend | jeder Push, Pull Requests aus Forks | `./gradlew clean check bootJar` in `backend/`: Tests mit H2, MariaDB und PostgreSQL, Abdeckungsschwellen |
| Web | jeder Push, Pull Requests aus Forks | `npm ci` und `npm run check` in `web/`: Lint, Typen, Tests, Build nach `web/dist` |
| Android | jeder Push, Pull Requests aus Forks | `./gradlew check assembleDebug` in `android/`: Lint, Tests, Abdeckung, Debug-APK |
| Dokumentation | jeder Push, Pull Requests aus Forks | `sh scripts/check-docs.sh` |
| Sicherungs-Image | jeder Push, Pull Requests aus Forks | baut `deploy/backup` und führt darin `bash deploy/backup/test.sh` aus |
| Vollständiges Image | jeder Push, Pull Requests aus Forks | `sh scripts/build-image.sh --apk debug` mit JAR, Weboberfläche und Debug-APK, danach `bash scripts/smoke-test-image.sh`: startet es mit einer Datenbank und prüft Health, Weboberfläche mit ihren Headern, Texte, APK-Download und dass die API geschlossen bleibt |
| Ende-zu-Ende-Tests | jeder Push, Pull Requests aus Forks | `npm run check` in `e2e/`, danach `sh scripts/e2e.sh` gegen das Image des Jobs davor; Bericht und Traces bleiben bei einem Fehler erhalten (siehe [Ende-zu-Ende-Tests](end-to-end-tests.md)) |
| Signiertes Release-APK | Push auf `main`, Versions-Tag `v*` | Umgebung `release`: `./gradlew assembleRelease` mit dem Signaturschlüssel aus den Secrets; Artefakt `apk-release` |
| Images veröffentlichen | Push auf `main`, Versions-Tag `v*`, Signaturschlüssel vorhanden | Umgebung `release`: baut das Image mit dem Release-APK, prüft es mit dem Smoke-Test und schiebt `ghcr.io/<owner>/grocman` und `ghcr.io/<owner>/grocman-backup` |

- Jeder Push auf einen Branch des Repositorys wird getestet. Ein Pull Request ist durch den Push seines Branches
  getestet; nur ein Pull Request aus einem Fork führt die Tests selbst aus, so läuft nichts doppelt. Pull Requests
  sehen die Secrets nie und veröffentlichen nichts.
- Die beiden Release-Jobs laufen in der GitHub-Umgebung `release`, die die Signatur-Secrets enthält (siehe
  [Signaturschlüssel der App](#signaturschlüssel-der-app)). Sie stellen keinen gemeinsamen Cache wieder her und
  speichern keinen, und Gradle läuft ohne Build-Cache, damit nichts aus dem Lauf eines Branches in das Release-APK
  gelangt.
- Ohne die vier Signatur-Secrets baut ein Push auf `main` nur das Debug-APK und veröffentlicht nichts; die
  Job-Zusammenfassung sagt das. Ein Versions-Tag `v*` ohne sie schlägt fehl.
- Die Images werden nur für `linux/amd64` gebaut; ARM-Rechner (z. B. ein Raspberry Pi) werden nicht unterstützt.
- Ein GitHub-Release wird nicht angelegt: Releases entstehen von Hand.

### Image-Tags

Beide Images erhalten immer dieselben Tags (`scripts/image-tags.sh`):

| Ereignis | Tags | Versions-Label |
|---|---|---|
| Push auf `main` | `latest`, kurzer Commit-SHA (z. B. `3c049b8`) | `main-<sha>` |
| Tag `v1.2.3` | `1.2.3`, `1.2` | `1.2.3` |
| Tag `v1.2.3-rc.1` (Vorabversion) | `1.2.3-rc.1` | `1.2.3-rc.1` |

Nur der Lauf von `main` schiebt das Commit-Tag; ein Versions-Tag fügt seine Versions-Tags hinzu. Die Images tragen
die OCI-Labels Quelle, Dokumentation, Revision, Erstellungszeit, Lizenz `GPL-3.0-or-later` und Version. Der
Versionscode der App ist die Zahl der Commits in der Historie des gebauten Commits (`git rev-list --count HEAD`), so
installiert sich jeder neuere Commit von `main` als Update.

### Image lokal bauen

Im Wurzelverzeichnis des Repositorys (unter Windows in Git Bash); der Build-Kontext ist das Wurzelverzeichnis, und
`backend/Dockerfile.dockerignore` lässt nur das JAR, `web/dist` und die APKs durch:

```sh
(cd web && npm ci && npm run build)
(cd android && ./gradlew assembleDebug)
(cd backend && ./gradlew bootJar)
sh scripts/build-image.sh --apk debug grocman:local
bash scripts/smoke-test-image.sh grocman:local android/app/build/outputs/apk/debug/app-debug.apk
```

`--apk` wählt das APK: `debug` (Standard), `release` (das signierte `app-release.apk`) oder `none` (der Download
antwortet mit 404); fehlt das gewählte APK, bricht der Build ab. Das Skript gibt aus, welche Weboberfläche und
welches APK (Pfad, Größe, Änderungszeit) in das Image kommen, damit ein altes Build-Ergebnis auffällt. Weboberfläche
und APK sind im Image für alle lesbar (Dateien `0644`, Verzeichnisse `0755`), gleich welche Dateirechte der Rechner
hat. Der Test-Stack `deploy/docker-compose.dev.yml` baut dasselbe Image aus denselben Ergebnissen, mit dem Debug-APK,
wenn eines gebaut wurde, und nie mit einem Release-APK.

### Signaturschlüssel der App

Android installiert ein Update einer App nur, wenn es mit demselben Schlüssel signiert ist wie die installierte
Version. Der hier erzeugte Schlüssel signiert deshalb von nun an jedes APK von GrocMan. Geht er verloren, lässt sich
kein neues APK mehr über eine vorhandene App installieren: Jedes Telefon müsste die App deinstallieren und verlöre
ihre lokalen Daten. Gelangt er an Dritte, können sie eine App bauen, die Android als Update annimmt. Die
Keystore-Datei und ihre Passwörter in einem Passwortmanager und an einem zweiten sicheren Ort aufbewahren, für
immer, und nie committen (das Repository ist öffentlich).

Die Befehle sind für Git Bash (Windows) oder eine Linux-Shell, außerhalb des Repositorys, mit `keytool` aus einem JDK
und der GitHub CLI `gh`, angemeldet mit dem Konto des Repositorys.

1. Den Keystore einmalig anlegen (er fragt nach Passwort und Namen; bei PKCS12 hat der Schlüssel dasselbe Passwort
   wie der Keystore):

   ```sh
   keytool -genkeypair -v -keystore grocman-release.jks -storetype PKCS12 -alias grocman -keyalg RSA -keysize 4096 -validity 10000
   base64 -w0 grocman-release.jks > grocman-release.jks.b64
   ```

2. Die Umgebung anlegen: GitHub **Settings > Environments > New environment**, Name `release`. Unter
   **Deployment branches and tags** **Selected branches and tags** wählen und die Branch-Regel `main` und die
   Tag-Regel `v*` hinzufügen.
3. Die vier Secrets als Umgebungs-Secrets von `release` speichern (**Settings > Environments > release > Add
   environment secret** oder mit `gh`, das nach jedem nicht angegebenen Wert fragt):

   ```sh
   gh secret set GROCMAN_KEYSTORE_BASE64 --env release < grocman-release.jks.b64
   gh secret set GROCMAN_KEYSTORE_PASSWORD --env release
   gh secret set GROCMAN_KEY_ALIAS --env release --body grocman
   gh secret set GROCMAN_KEY_PASSWORD --env release
   ```

| Secret | Wert |
|---|---|
| `GROCMAN_KEYSTORE_BASE64` | Inhalt von `grocman-release.jks.b64` |
| `GROCMAN_KEYSTORE_PASSWORD` | Passwort des Keystores |
| `GROCMAN_KEY_ALIAS` | `grocman` (der Alias aus Schritt 1) |
| `GROCMAN_KEY_PASSWORD` | Passwort des Schlüssels; bei PKCS12 das Keystore-Passwort |

4. `grocman-release.jks.b64` löschen; `grocman-release.jks` nur an den oben genannten sicheren Orten aufbewahren.

In Windows PowerShell statt `base64` und `gh secret set … < …` diese beiden Befehle verwenden (PowerShell kennt kein
`<`, `>` schreibt eine Bytereihenfolge-Markierung oder UTF-16 und Zeilenumbrüche, und .NET löst einen relativen Pfad
gegen den Ordner des Prozesses auf, nicht gegen den aktuellen):

```powershell
[IO.File]::WriteAllText("$PWD\grocman-release.jks.b64", [Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\grocman-release.jks")))
Get-Content -Raw grocman-release.jks.b64 | gh secret set GROCMAN_KEYSTORE_BASE64 --env release
```

Wird die Umgebung nicht angelegt, legt GitHub `release` beim ersten Lauf ohne jede Regel an, und gleichnamige
Repository-Secrets werden ebenfalls verwendet. Das Release funktioniert dann trotzdem, aber ein Lauf jedes Branches,
dessen Workflow-Datei geändert wurde, könnte den Signaturschlüssel lesen; mit der Regel erhalten ihn nur Läufe für
`main` und `v*`-Tags. Den Signaturschlüssel nie als Repository-Secret speichern.

Wer an die Secrets kommt: Die Regel lässt jeden Lauf für ein Tag `v*` zu, und jeder mit Schreibrecht auf das
Repository kann ein solches Tag auf jeden Commit setzen, auch auf einen, dessen Workflow-Datei er geändert hat; dieser
Lauf erhält die Secrets der Umgebung. Für ein Repository mit nur einem Eigentümer genügt die Regel der Umgebung. Mit
Mitwirkenden zusätzlich die Versions-Tags einschränken oder eine Freigabe verlangen:

- Tag-Ruleset: **Settings > Rules > Rulesets > New ruleset > New tag ruleset**, Name `release-tags`, **Enforcement
  status** **Active**, **Target tags** **Add target > Include by pattern** `v*`, die Regeln **Restrict creations**,
  **Restrict updates** und **Restrict deletions**, den Eigentümer in die **Bypass list**, dann **Create**.
- Erforderliche Prüfer: **Settings > Environments > release**, **Required reviewers** ankreuzen, den Eigentümer
  hinzufügen, dann **Save protection rules**; jeder Lauf der beiden Release-Jobs wartet dann auf diese Freigabe.

Unabhängig vom Signaturschlüssel kann jeder Workflow auf dem Branch eines Mitwirkenden `packages: write` anfordern und
ohne die Signatur-Secrets Images in die Pakete des Kontos schieben; so funktioniert das Token von GitHub Actions, nur
die Wahl der Mitwirkenden verhindert es. Der Versionscode der App ist die Zahl der Commits des gebauten Commits: Ein
Tag auf einem älteren Commit oder ein umgeschriebenes `main` ergibt einen kleineren Code, und Telefone lehnen ein
solches APK als Downgrade ab; nur Commits von `main` taggen, die neuer sind als der zuletzt veröffentlichte Build, und
`main` nie umschreiben.

Die CI dekodiert den Keystore mit `scripts/decode-keystore.sh` in eine temporäre Datei außerhalb des
Arbeitsverzeichnisses: Zeichen außerhalb des Base64-Alphabets (Zeilenumbrüche, Bytereihenfolge-Markierung) werden
verworfen, und ein Wert, der sich nicht mit Passwort und Alias als Keystore öffnen lässt, lässt den Job mit einer
Meldung fehlschlagen, die die Secrets nennt, nie ihren Inhalt. Gradle erhält die Datei als `GROCMAN_KEYSTORE_FILE`
und die Passwörter als Umgebungsvariablen (`android/app/build.gradle.kts`); die Datei wird am Ende des Jobs
gelöscht, auch nach einem Fehler. Ein lokaler Release-Build liest dieselben vier Variablen.

### Pakete veröffentlichen

Nach dem ersten erfolgreichen Lauf auf `main` gibt es beide Pakete unter dem GitHub-Konto, zunächst privat:

1. GitHub: Profil oder Organisation > **Packages** > `grocman` > **Package settings** > **Change visibility** >
   **Public**. Ebenso für `grocman-backup`.
2. Auf dem Server `GROCMAN_IMAGE_OWNER` auf das GitHub-Konto in Kleinbuchstaben setzen und `GROCMAN_VERSION=latest`
   lassen oder eine Version setzen; danach **Pull** und **Up** (siehe [Update](#update)).

Privat gebliebene Pakete brauchen `docker login ghcr.io` auf dem Server (siehe [Voraussetzungen](#voraussetzungen)).

## Import aus Grocy

GrocMan übernimmt deine Daten aus Grocy auf der Seite „Einstellungen → Import“; nötig ist die Berechtigung, Einstellungen zu
ändern. **Grocy wird nur gelesen, nie geändert.** Du kannst es weiter benutzen, bis du mit dem Ergebnis zufrieden bist.

Was du brauchst:

- **Grocy 4.0.0 oder neuer.** Aktualisiere ein älteres zuerst. Eine Version, die neuer ist als die, mit denen GrocMan
  getestet wurde, wird als Hinweis gemeldet; der Import ist möglich.
- **Einen API-Schlüssel von Grocy:** Öffne in Grocy das Menü hinter dem Schraubenschlüssel oben rechts, „API-Schlüssel
  verwalten“, und lege einen an. GrocMan speichert ihn verschlüsselt mit `GROCMAN_SECRET_KEY` und zeigt ihn nie wieder. Er
  gehört zu seiner Adresse: Änderst du die Adresse, gib den Schlüssel neu ein.
- **Eine Adresse, die der GrocMan-Server erreicht,** etwa `https://grocy.example.org` oder Adresse und Port von Grocy in
  deinem Heimnetz, mit dem Pfad, unter dem Grocy liegt, falls es einen gibt. Weiterleitungen werden nicht verfolgt; trage
  die endgültige Adresse ein.
- **Nicht `localhost`,** auch wenn beide auf demselben Rechner laufen: Im Container ist das der Container selbst. „Mit
  bestimmten Adressen verbindet sich GrocMan nie“ (`ADDRESS_REFUSED`) heißt: Manche Adressen werden immer abgelehnt, etwa
  `localhost` und andere Loopback-Adressen, Link-Local-Adressen oder Adressen, unter denen Cloud-Anbieter Zugangsdaten
  ausgeben; ebenso reservierte, Dokumentations- und Multicast-Adressen. Ein Name oder
  eine Adresse im Heimnetz geht, auch für ein Grocy auf demselben Rechner (die Adresse, die der Rechner im Heimnetz hat),
  und eine öffentliche Adresse geht auch.

Vor dem ersten Import:

1. **Sichere GrocMan** (siehe [Sicherung](#sicherung)). Ein Import lässt sich nicht rückgängig machen; der Weg zurück ist die
   Sicherung.
2. **Vergleiche die Einheiten.** Einheiten haben in Grocy keine Abkürzung: GrocMan vergleicht den Namen, den eine Einheit in
   Grocy hat, mit den Namen und den Abkürzungen der eigenen Einheiten. „Gramm“ oder „g“ in Grocy wird als die Einheit „Gramm“
   mit der Abkürzung „g“ erkannt; „Gram“ nicht, daraus wird eine zweite Einheit. Benenne sie vorher in GrocMan oder in Grocy
   um. Lagerorte, Einkaufsstätten und Produktgruppen werden am Namen erkannt.

Der Import geht in vier Schritten:

1. **Verbindung:** Adresse und Schlüssel speichern, dann „Verbindung prüfen“. Wähle, was importiert wird und was mit
   Datensätzen geschieht, die ein früherer Import angelegt hat.
2. **Vorschau:** zeigt, was angelegt, geändert und ausgelassen würde, mit Hinweisen und mit Rückfragen, auf die Grocy keine
   Antwort hat, etwa nach der Art einer Einheit. Geändert wird nichts. Lies die Vorschau nach einer Änderung der
   Einstellungen neu ein; deine Antworten bleiben erhalten.
3. **Import:** läuft auf dem Server, auch wenn du die Seite schließt. Es läuft immer nur ein Import. Eine Stufe wird ganz
   gespeichert oder gar nicht, außer den Produktbildern, die einzeln gespeichert werden: Starte den Import nach einem Fehler
   oder einem Neustart von GrocMan noch einmal.
4. **Protokoll:** Anzahlen, Warnungen und Fehler. Die Protokolle aller Importe bleiben unter „Einstellungen → System“,
   „Importprotokolle anzeigen“, abrufbar.

**Was importiert wird:** derzeit die Stammdaten, also Einheiten mit ihren Umrechnungen, Lagerorte, Einkaufsstätten,
Produktgruppen, Produkte und deren Barcodes, und als eigene Auswahl die Produktbilder. Auch der aktuelle
Bestand ist eine eigene Auswahl. Die Historie von Grocy (Journal, Preishistorie) wird nicht importiert: Beide beginnen in
GrocMan mit dem Umstieg.

**Bestand, der schon da ist:** Der erste Import des Bestands fügt den Bestand aus Grocy zu dem hinzu, den GrocMan schon hat;
er ersetzt ihn nicht. Vorschau und Protokoll warnen und nennen, wie viele Produkte das betrifft. Importiere den Bestand
deshalb, bevor du in GrocMan Bestand buchst, oder berichtige die betroffenen Produkte danach mit einer Korrektur.

**Barcodes:**

- Ein Barcode gehört zu einem Produkt. Groß- und Kleinschreibung und Leerzeichen machen für GrocMan keinen Unterschied,
  führende Nullen nur bei Nummern mit 12 bis 14 Stellen nicht (12345670 und 00000012345670 sind zwei Barcodes). Sind mehrere
  Barcodes aus Grocy für GrocMan derselbe, übernimmt es den ersten, und das Protokoll nennt die übrigen.
- Der Inhalt eines Barcodes wird übernommen, wie ihn Grocy hat, etwa „500 g“ oder „12 Dosen“. Nur wenn er dem widerspricht,
  was das Produkt selbst über seine Packung sagt (der Barcode der einzelnen Flasche eines Produkts, das im Kasten gekauft
  wird), kommt der Barcode ohne Inhalt; das Protokoll nennt ihn, damit du prüfen kannst, auf welcher Packung er ist. Wo
  Grocy keinen Inhalt nennt oder einen, der sich nicht übernehmen lässt, bleibt der Inhalt, den ein Barcode in GrocMan hat,
  auch bei „Aktualisieren“; ein Inhalt, den du später in Grocy entfernst, wird in GrocMan also nicht entfernt.
- Preise werden nicht importiert. Der letzte Preis eines Barcodes ergibt sich aus den in GrocMan gebuchten Einkäufen.
- Ein Produkt, das GrocMan schon vorher hatte, bekommt vom Import keine Barcodes.

**Produktbilder:** Die Produkte müssen im selben Lauf oder früher importiert worden sein. GrocMan liest die Bilder einzeln,
verkleinert sie und lässt aus, was es nicht verwenden kann; das Protokoll sagt, warum. Ein Bild, das du in GrocMan gesetzt oder
entfernt hast, wird nie ersetzt. Ein weiterer Import liest nur, was neu ist, und das erkennt GrocMan am Dateinamen in
Grocy: Ein Bild, das in Grocy unter demselben Dateinamen ersetzt wurde, bemerkt es nicht. Kommt bei zehn Bildern eines
Laufs keine vollständige Antwort innerhalb der Zeit, holt der Import keine weiteren, und das Protokoll sagt, wie viele er
nicht mehr abgefragt hat. Der nächste Import beginnt mit ihnen; Bilder, die nicht rechtzeitig kamen oder wegen
einer abgebrochenen Verbindung, eines überlasteten Grocy oder eines Fehlers in Grocy ausblieben, sind nach allen anderen an
der Reihe. So halten einige, die nie ankommen, keines der anderen auf.

**Erneut importieren** legt nichts doppelt an, denn GrocMan merkt sich, welcher Datensatz woher kam. Neue Datensätze
kommen in jedem Fall hinzu; für die, die ein früherer Import angelegt hat, wählst du:

- **„Aktualisieren“** überschreibt, was Grocy über sie weiß, etwa Namen und Beschreibungen, mit den Werten, die Grocy jetzt
  hat, auch wo du sie in GrocMan bearbeitet hast.
- **„Unverändert lassen“** ändert nichts an ihnen.

Datensätze, die GrocMan schon vorher hatte, werden nur zugeordnet und nie geändert, egal was du wählst. Ein Datensatz, den ein
Import angelegt hat und den du in GrocMan gelöscht hast, wird vom nächsten Import wieder angelegt. Deine Antworten werden
gemerkt und wieder vorgeschlagen. Was es in Grocy nicht mehr gibt, bleibt in GrocMan; nur Bestand,
den ein Import angelegt hat, gilt dann als aufgebraucht, außer in GrocMan wurde darauf gebucht, du hast „Unverändert
lassen“ gewählt, oder es ist nicht sicher, wie viel von dem Produkt in Grocy da ist (das Protokoll nennt Produkt und Grund).

**Warnung vor einer anderen Adresse:** GrocMan erkennt importierte Datensätze an ihren Nummern in Grocy. Weicht die Adresse
von der des letzten abgeschlossenen Imports der Stammdaten ab, warnen Vorschau und Protokoll. Hat ein Import von einer
anderen Adresse Datensätze gespeichert, warnen sie an jeder Adresse, bis ein Import der Stammdaten abgeschlossen ist.
Ist es dasselbe Grocy unter einer neuen Adresse, mach weiter. Ist es ein anderes Grocy, starte den Import nicht: Seine
Nummern meinen andere Datensätze, und beide würden vermischt.
