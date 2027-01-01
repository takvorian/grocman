# Operations guide

English | [Deutsch](../de/operations.md)

## Overview

GrocMan runs as a Docker Compose stack. The file [`deploy/docker-compose.yml`](../../deploy/docker-compose.yml) is
self-contained: it can be pasted into the openmediavault Compose plugin or used with `docker compose` on any
Docker host. All settings that are not listed here are maintained in the user interface.

| Container | Purpose | Published |
|---|---|---|
| `grocman-app` | Backend with web UI and APK download, image `ghcr.io/<owner>/grocman` | port `GROCMAN_HTTP_PORT` (default 8080) |
| `grocman-db` | MariaDB 12.3 (LTS), volume `grocman-db` | no |
| `grocman-backup` | Daily database dump into the volume `grocman-backup`, image `ghcr.io/<owner>/grocman-backup` | no |

All containers share the network `grocman`. The database is reachable only inside this network.

## Installation

### Requirements

- openmediavault with the plugin **openmediavault-compose**, or any host with Docker Engine and Docker Compose v2.
- A host with an x86-64 (amd64) processor: the images are built for `linux/amd64` only.
- About 1 GB of free memory for the app (`GROCMAN_APP_MEMORY`) plus the database.
- A free port on the host, default 8080. On a NAS this port is often taken already (e.g. by another web
  interface); then choose another one with `GROCMAN_HTTP_PORT`, e.g. `8090`.
- The images are pulled from `ghcr.io/<owner>/grocman` and `ghcr.io/<owner>/grocman-backup`, both with the tag
  `GROCMAN_VERSION`; `<owner>` is `GROCMAN_IMAGE_OWNER`, the GitHub account whose CI publishes them (see
  [Images and CI](#images-and-ci)). If the packages are not public, log in once on the server with
  `docker login ghcr.io` and a token that only has the scope `read:packages`.

### openmediavault with the Compose plugin

1. **System > Plugins**: install `openmediavault-compose`.
2. **Services > Compose > Settings**: select a shared folder for the Compose files and save.
3. **Services > Compose > Files**: create a new file.
   - **Name**: `grocman`
   - **File**: the content of `deploy/docker-compose.yml`, unchanged.
   - **Environment**: the production block of [`deploy/.env.example`](../../deploy/.env.example). Fill in every
     empty required value (see [Variables](#variables) and [Format of the values](#format-of-the-values)).
     Required secrets are empty in the example on purpose, so the stack does not start with publicly known values.
     For the very first start also set `GROCMAN_ADMIN_PASSWORD`; without it the application does not start while
     no user exists (see [Troubleshooting](#troubleshooting)).
4. Save, select the file and press **Up**.
5. Wait until all three containers are healthy (**Services > Compose > Containers**, or `docker ps`). The first
   start creates the database schema and takes up to a minute; the backup container makes its first dump right
   away.
6. Open `http://<server>:<GROCMAN_HTTP_PORT>/` in the browser, e.g. `http://nas.example.org:8080/`: the sign-in
   page appears (see [Web UI and app](#web-ui-and-app)). The health check
   `http://<server>:<GROCMAN_HTTP_PORT>/actuator/health` answers `{"groups":["liveness","readiness"],"status":"UP"}`.

If a required variable is missing, the plugin refuses to start the stack and names the variable.

### Troubleshooting

| Symptom | Cause and solution |
|---|---|
| The plugin refuses to start the stack and names a variable | A required variable is empty: fill it in. |
| `grocman-app` restarts again and again; `docker logs grocman-app` contains `No user exists and GROCMAN_ADMIN_PASSWORD is not set` | First start without `GROCMAN_ADMIN_PASSWORD`: set it and press **Up** again. |
| `docker logs grocman-app` contains `GROCMAN_ADMIN_PASSWORD breaks the password rules` | Choose a password with at least 8 characters, at most 72 bytes, not equal to the user name. |
| The port is already in use | Set `GROCMAN_HTTP_PORT` to a free port. |
| `grocman-backup` is unhealthy | `docker logs grocman-backup` shows the reason; see [Backup](#backup). |

### Other Docker hosts

Copy `deploy/docker-compose.yml` and `deploy/.env.example` into one directory, rename `.env.example` to `.env`,
fill in the values, check the file and start:

```sh
docker compose config -q
docker compose up -d
```

`docker compose config -q` prints nothing when the file is complete and names every missing required variable
otherwise. A file with values of your own can also be checked from the repository:
`docker compose --env-file <file> -f deploy/docker-compose.yml config -q`.

### First login

Log in with the user `GROCMAN_ADMIN_USERNAME` (default `admin`) and the password `GROCMAN_ADMIN_PASSWORD`. You must
choose a new password immediately. The administrator is created only at the very first start: the app refuses to
start while no user exists and `GROCMAN_ADMIN_PASSWORD` is empty, and ignores both variables once a user exists.
After the first login, remove the value of `GROCMAN_ADMIN_PASSWORD` from the environment.

## Web UI and app

- **Web UI**: `http://<server>:<GROCMAN_HTTP_PORT>/`, e.g. `http://nas.example.org:8080/`. It comes from the same
  container and address as the API; every page of it can be bookmarked and reloaded.
- **App**: the sign-in page links the APK, `http://<server>:<GROCMAN_HTTP_PORT>/download/grocman.apk`; it can be
  downloaded without sign-in. Open the link on the phone, allow the browser once to install apps, and install it.
- **App update**: every new image brings the APK built with it. Installed over the old app it keeps the app's data,
  because every published APK is signed with the same key (see [Signing key of the app](#signing-key-of-the-app)).
- An image built locally without APK answers the download with 404; everything else works.

## Configuration

### Variables

Variables of `deploy/docker-compose.yml`. "Required" variables have no default; the stack does not start without them.

| Variable | Required | Default | Meaning |
|---|---|---|---|
| `GROCMAN_IMAGE_OWNER` | yes | – | GitHub account (lower case) whose CI publishes `ghcr.io/<owner>/grocman` and `ghcr.io/<owner>/grocman-backup`; empty in the example file, the stack does not start without it |
| `GROCMAN_VERSION` | no | `latest` | Tag of both images: `latest`, a release version or a short commit SHA, see [Image tags](#image-tags) |
| `GROCMAN_HTTP_PORT` | no | `8080` | Host port of the web UI and the API |
| `GROCMAN_APP_MEMORY` | no | `1g` | Memory limit of the app container; the Java heap takes 60 % of it |
| `GROCMAN_DB_PASSWORD` | yes | – | Password of the database user `grocman` (app, database, backup) |
| `GROCMAN_DB_ROOT_PASSWORD` | yes | – | Password of the database user `root`; only for administration |
| `GROCMAN_ADMIN_USERNAME` | no | `admin` | User name of the administrator created at the first start |
| `GROCMAN_ADMIN_PASSWORD` | first start | – | Initial password of that administrator: at least 8 characters, at most 72 bytes, not equal to the user name; must be changed at the first login |
| `GROCMAN_INSTALL_LANGUAGE` | no | `en` | First start only: names the data created then (units, roles, keys) and becomes the default language of the installation. A regional tag resolves to the shipped language (`de-DE` → `de`); a language without shipped texts (shipped: `en`, `de`) is created empty and shows English texts until it is translated. Later changes have no effect |
| `GROCMAN_FORWARD_HEADERS_STRATEGY` | no | `none` | `native` behind a reverse proxy, see below |
| `GROCMAN_SECRET_KEY` | yes | – | Key for encrypted settings (SMTP password, keys of external services), at least 32 characters; generate it randomly (e.g. `openssl rand -base64 32`), never use a passphrase, because the key derivation does not slow down guessing; the application does not start without it. With another key, stored secrets count as not set (one warning each in the log) and must be entered again |
| `GROCMAN_SMTP_HOST` | no | – | Default of the setting "Mail server", see [Mails](#mails); without a mail server no mails are sent |
| `GROCMAN_SMTP_PORT` | no | `587` | Default of the setting "Port" of the mail server |
| `GROCMAN_SMTP_SECURITY` | no | `STARTTLS` | Default of the setting "Encryption": `NONE`, `STARTTLS` or `TLS` |
| `GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE` | no | – | Path inside the container of a PEM file with certificates that are also trusted for the mail server, see [Mails](#mails) |
| `GROCMAN_BACKUP_TIME` | no | `03:00` | Time of the daily dump (`HH:MM`, 00:00 to 23:59) |
| `GROCMAN_BACKUP_TIME_ZONE` | no | `Europe/Berlin` | Time zone of `GROCMAN_BACKUP_TIME` and of the file names |
| `GROCMAN_BACKUP_KEEP_DAYS` | no | `14` | Number of days for which dumps are kept besides today's (1 to 9999), see [Backup](#backup) |

The Compose file sets the database connection of the app itself (`GROCMAN_DB_URL`, `GROCMAN_DB_USER`). The app
always listens on port 8080 inside the container; the port on the host is `GROCMAN_HTTP_PORT`. `GROCMAN_PORT` is
only for running the jar without Docker. The time zone of the household is a setting in the user interface, not a
container variable. With MariaDB the app adds `useServerPrepStmts=true` to `GROCMAN_DB_URL`; a URL that sets
`useServerPrepStmts=false` itself is kept, but then uploads of files with many NUL, quote or backslash bytes can
exceed the server's `max_allowed_packet` and fail, and the app logs a warning at start.

GrocMan is run on MariaDB (as the Compose file ships it) or PostgreSQL; all integration tests run against both.
H2, the in-memory database of profile `dev`, is for tests and development only: its foreign keys do not see the
uncommitted rows of a transaction running at the same time, so two simultaneous changes can leave a reference to a
deleted record behind, which MariaDB and PostgreSQL refuse.

The test stack `deploy/docker-compose.dev.yml` uses fixed development credentials. Its only variables are
`GROCMAN_DEV_HTTP_PORT` (default `18080`), `GROCMAN_DEV_ADMINER_PORT` (`18081`), `GROCMAN_DEV_MAILPIT_PORT`
(`18025`) and `GROCMAN_INSTALL_LANGUAGE`. It passes `GROCMAN_SMTP_HOST`, `GROCMAN_SMTP_PORT` and
`GROCMAN_SMTP_SECURITY` to the app, so that every mail goes to Mailpit once a sender address is set.

### Format of the values

The environment uses the format of a Docker Compose `.env` file: one `<VARIABLE>=<value>` per line.

- Generate secrets from letters and digits only, e.g. with `openssl rand -hex 32` (64 characters). Then none of the
  following rules matters.
- `$` starts a reference to another variable: write a literal `$` as `$$`.
- A space followed by `#` starts a comment: `a #b` becomes `a`. Without the space, `#` is part of the value.
- Spaces around an unquoted value are removed.
- Quotes are removed: `'a b'` and `"a b"` both give `a b`. Inside single quotes `$` is taken literally and must
  not be doubled.

### Reverse proxy

GrocMan itself speaks plain HTTP. For access from outside the home network put a reverse proxy with HTTPS in front
of it (e.g. `https://grocman.example.org`) and set `GROCMAN_FORWARD_HEADERS_STRATEGY=native`, so that the app
takes the original address and protocol from the `X-Forwarded-*` headers. Without a proxy keep `none`.

### Camera of the web UI

The web UI reads barcodes and labels with the camera of the device. Browsers allow a camera only on pages opened through
HTTPS or on the same machine through `http://localhost`. Over plain HTTP, the usual case in a home network, the button
"Scan with camera" is therefore missing; typing and hand scanners work everywhere. To use the camera, put a reverse
proxy with a certificate the device trusts in front of GrocMan (see above) and open the web UI through its address. The
proxy must not forbid the camera with a header `Permissions-Policy`. The picture stays in the browser: nothing of it is
stored or sent to a server. The Android app will scan with its own scanner and does not depend on this.

### Barcode lookup

When a new product is created from a barcode, the server asks barcode services one after the other for name, brand,
content, category, nutrition values and a picture. The services are administered with the permission to change
settings, on the page "Settings → Barcode lookup" or through the REST resource `/api/v1/barcode-providers`. If the
server must not send anything to the internet, deactivate all services: products are then created by hand.

- **The page:** the list shows the services in the order in which they are asked. Change it by dragging, with the
  arrow buttons or with the keyboard: space on the handle, arrow keys, space. The menu of a row tests, activates and
  deactivates a service, and deletes an own one; a click on the name opens its settings.
- **Test with barcode:** the test asks the service with its saved settings, also while it is inactive. Save changes
  before you test them.
- **Credentials:** a stored key or header value is never shown, only "Stored". "Change" replaces it, "Remove" deletes
  the key; both take effect when you save. A header value is deleted with its header. If you rename a header, enter its
  value again; if it gets the name of a removed one, it takes over that one's stored value.

- **Shipped services:** Open Food Facts, Open Beauty Facts, Open Products Facts and Open Pet Food Facts, all active,
  without key. They can be deactivated and reordered, not deleted.
- **What a service learns:** the barcode, the public address of your internet connection and the name and version of
  GrocMan with a contact, by default the address of the project. Enter another contact at the service if you want to
  be reachable yourself. Only EAN and UPC codes with a correct check digit are sent.
- **Limits:** a service has 3 seconds to answer, then the next one is asked. Open Food Facts allows 15 requests per
  minute; GrocMan counts all four services together, does not send more, and pauses when a service asks for it.
  Answers are kept for 30 days, errors never. Several requests for the same barcode at the same time count once.
- **Content:** it is taken over only if the whole text is understood, such as `500 g`, `4 x 125 g` or `100 g x 4`.
  For a fraction (`1/2 l`), a range (`1-2 kg`) or an approximate amount only the text is shown. The same goes for
  `1.500 g`, which can mean 1.5 g as well as 1500 g; `1.500 kg` can only be one and a half.
- **Own services:** any service that answers a `GET` request with JSON: an address with `{barcode}`, optional
  request headers, and a path for each value, such as `$.product.name` or `$.items[0].title`. A path for the name is
  required. If the service wants its key in the address, write `{key}` there and enter the key separately. Never type
  the key into the address itself: the address is shown, the key is not. Keys and header values are stored encrypted
  with `GROCMAN_SECRET_KEY`; if the address changes to another server, they must be entered again. After a
  change of `GROCMAN_SECRET_KEY` the service shows which values are missing and is not asked until you enter them
  again; its other settings can still be changed, and it can be switched off. The test with a barcode shows the raw
  answer beside the values read from it. The key and header values appear there as `***`, also where a header value is
  an ordinary word of the answer.
- **Services that repeat a credential:** if a value of the answer contains the key or the value of a credential
  header, the lookup drops it; without its name the product counts as not found. A credential header is one whose
  name contains `auth`, `cookie`, `credential`, `key`, `passwd`, `password`, `pwd`, `secret`, `session`, `signature`
  or `token`; each part of its value counts, such as both values of a cookie.
  Values of fewer than 4 characters are neither hidden nor dropped: do not use such a short value as a secret.
- **Which addresses are allowed:** an own service may be in the home network, also on the same machine if you
  enter its address in that network. `localhost`, link-local addresses and the
  known addresses at which cloud hosts hand out credentials are never asked. Pictures are loaded only from
  the internet or from the server of the own service. Redirects are not followed; enter the final address.

**Licences:** the data of the Open Food Facts services are available under the [Open Database License (ODbL)
1.0](https://opendatacommons.org/licenses/odbl/1-0/), their pictures under [CC BY-SA
3.0](https://creativecommons.org/licenses/by-sa/3.0/). GrocMan stores service, product page and licence with the product
and with a picture taken over; a copy of the product keeps the origin of its data. Within the household nothing else is
needed. If you publish data or pictures, name the source and keep the licence. For own services, their terms of use
apply; check whether they allow storing the data.

### Mails

GrocMan sends mails through a mail server (SMTP) of your choice, for example that of your mail provider. The settings
have the prefix `notifications.` in the REST resource `/api/v1/settings` and need the permission to change settings.

- **Needed:** mail server (`smtpHost`) and sender address (`senderAddress`). Without them no mails are sent.
- **Encryption** (`smtpSecurity`): `STARTTLS` (usually port 587) or `TLS` (usually port 465). If the server does not offer
  the chosen encryption, nothing is sent, the password included. The certificate must come from a public authority or
  from the file described below, and name the server as you entered it. With `NONE`, password and mails travel
  unencrypted and are readable on the way: use it only for a server beside GrocMan.
- **Mail server with a certificate of its own** (self-signed or from a private authority): export the certificate, for
  example with
  `openssl s_client -connect mail.example.org:587 -starttls smtp -showcerts </dev/null | openssl x509 > mail-server.pem`
  (port 465: without `-starttls smtp`), and compare its fingerprint (`openssl x509 -in mail-server.pem -noout -fingerprint -sha256`)
  with the one shown on the mail server itself. With a private authority take the authority's certificate instead. Mount
  the file read-only into the container `grocman-app` (commented example in `deploy/docker-compose.yml`) and set
  `GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE` to its path in the container, such as `/app/mail-server.pem`. It may hold several
  certificates one after the other, but certificates only, no private key. They are trusted in addition to the public ones and only for the mail server; the
  name is still checked. The file is read at the start: restart GrocMan after changing it.
- **Sign-in:** user name (`smtpUsername`) and password (`smtpPassword`); without user name GrocMan does not sign in. The
  password is stored encrypted with `GROCMAN_SECRET_KEY` and never shown. It belongs to its server: if you change server,
  port or encryption, enter it again in the same step or delete it first.
- **Environment:** `GROCMAN_SMTP_HOST`, `GROCMAN_SMTP_PORT` and `GROCMAN_SMTP_SECURITY` are only defaults. A value saved
  in the settings wins, a setting that is reset returns to them. With an invalid value, such as a server name with a
  port, or a certificate file that is missing or holds no certificate, GrocMan does not start; the log names the variable.
- **Address of the server:** every address is allowed, also in the home network. Inside the container `localhost` is the
  container itself; for a mail server on the same machine enter the address of the machine in your network. Whoever may change
  settings can therefore tell from the test mail whether a port in the network of the server is open, closed or silent:
  give this permission only to people who may know that.
- **Test mail:** `POST /api/v1/notifications/test-mail` sends a mail with the saved settings to the signed-in user, whose
  profile needs an e-mail address, and names the reason if it fails. The log has the kind of the failure and the reply
  code of the mail server, never user name, password or the server's text.
- **Time limit:** a mail server has 25 seconds for everything together.
- **Recipients:** `mailRecipients` holds the numbers of the users who receive mails. Every user can unsubscribe from
  single events (`user.unsubscribedNotifications` in `/api/v1/me/settings`).

### Notification mails

GrocMan tells the users in `mailRecipients` about stock that is to chill, expires soon or has expired, and about products
below their minimum stock. The settings have the prefix `notifications.` as well; which events are mailed at all is set
per event, for example `expiringChannels` with `EMAIL`.

- **Daily mail:** from `dailyMailTime` on, in the time zone of the installation (`general.timeZone`), every recipient gets
  one mail with everything that is open then and has not been mailed to them yet. Without anything new there is no mail.
  If GrocMan was not running at that time, the mail follows on the same day. There is at most one per day, also when
  you change the time during the day.
- **To chill at once:** with `toChillAtOnce` a mail about new stock to chill follows within a few minutes. The daily mail
  does not repeat it.
- **Mail server down or overloaded:** GrocMan tries again after 5, 15, 45 and 135 minutes, then gives the mail up. What is
  still open then is in the next daily mail.
- **Refused by the mail server** (sign-in, encryption, sender, address of the user, content): the mail is not tried again
  on the same day. Correct the settings or the address and check them with the test mail; what is still open is in the
  next daily mail. Some mail servers refuse the address of the user although only the sign-in is missing ("relay access
  denied").
- **Never sent twice:** if the connection breaks off, or the time is up, after the whole mail has been handed over, it may
  have arrived and is not sent again. Only then is a mail lost for good; whatever else fails is made up for.
- **Without mail server** nothing is mailed, and nothing is collected either: once one is set, the next mail names only
  what is open at that time.
- The log names the number of the mail and of the user and the kind of the failure, never an address.

## Backup

Pictures, PDFs and voice notes are stored in the database, so one dump contains everything. Uploads are limited to
10 MiB per file but not in number: the database and its dumps grow with the files users upload.

The container `grocman-backup` dumps the database into the volume `grocman-backup`:

- File name `grocman-<YYYY-MM-DD>_<HHMMSS>.sql.gz`: gzip-compressed SQL with tables, data, procedures, events and
  triggers, readable with any MariaDB client. Only the owner can read the files.
- Schedule: the container checks the clock every minute and dumps whenever the daily time `GROCMAN_BACKUP_TIME` has
  passed without a dump since then. This covers the first start of a new installation (first dump right away), a
  host that was switched off or suspended at that time, and the days of a daylight saving time change: there is
  exactly one scheduled dump per calendar day.
- A failed dump leaves no file and is retried after 1, 2, 4, 8 … at most 60 minutes.
- Retention: after each successful dump, dumps whose date in the file name lies more than
  `GROCMAN_BACKUP_KEEP_DAYS` days before today are deleted. With `14` on 18 December, dumps from 4 December on are
  kept. The newest dump is never deleted, however old it is. Files with other names are never touched.
- The container is unhealthy when the last attempt failed or the newest dump is older than 26 hours.
- The log (`docker logs grocman-backup`) shows `Backup ok: <file>` or `BACKUP FAILED`, also for
  manual runs (marked `Manual:`). A failed manual run is retried by the schedule as well.
- Invalid values of `GROCMAN_BACKUP_TIME`, `GROCMAN_BACKUP_TIME_ZONE` or `GROCMAN_BACKUP_KEEP_DAYS` stop the
  container at start with a message in the log.
- Images, voice notes and all other files are stored in the database and are part of the dump.

Commands (on openmediavault via SSH as `root`):

| Purpose | Command |
|---|---|
| Dump immediately | `docker exec grocman-backup backup now` |
| List dumps | `docker exec grocman-backup ls -l /backup` |
| Directory of the volume on the host | `docker volume inspect grocman-backup --format '{{.Mountpoint}}'` |
| Copy a dump out of the volume | `docker cp grocman-backup:/backup/<file> .` |

The volume lies on the same disk as the database. Copy its directory regularly to another disk or machine
(e.g. with an openmediavault rsync job). Keep the values of the variables, especially `GROCMAN_SECRET_KEY`, in a
safe place apart from the server: without the key, encrypted settings in a restored database cannot be read.

### Backup image

The backup runs in its own image `ghcr.io/<owner>/grocman-backup`: the image `mariadb:12.3` (for its client
tools) plus the script [`deploy/backup/backup.sh`](../../deploy/backup/backup.sh). On the server it shares its layers
with `grocman-db`, so it needs almost no extra disk space. CI publishes it together with the app image, under the
same tags. Run on its own with `docker run`, the image
needs `-e MYSQL_PWD=<password>`, a volume at `/backup` and `--tmpfs /var/lib/mysql`; without the last option
Docker leaves an anonymous volume behind, because the MariaDB base image declares one there. To build the image
locally and run the tests of the backup rules (schedule including daylight saving time days, retention, back-off; no
database needed), run from the repository root:

```sh
docker build -t grocman-backup:local deploy/backup
bash deploy/backup/test.sh
```

The app image is built as described under [Building the image locally](#building-the-image-locally).

## Restore

A restore replaces the whole database with the content of a dump. All changes made after the dump are lost.

### Restore into the running installation

1. List the dumps and choose one: `docker exec grocman-backup ls -l /backup`
2. Check that the archive is complete (replace `<file>`); it must print nothing:
   `docker exec grocman-backup gzip -t /backup/<file>`
3. Stop the app: `docker stop grocman-app`
4. Empty the database:
   `docker exec grocman-backup mariadb --host=db --user=grocman -e 'DROP DATABASE grocman; CREATE DATABASE grocman'`
5. Load the dump:
   `docker exec grocman-backup bash -c 'set -o pipefail; zcat /backup/<file> | mariadb --host=db --user=grocman grocman'`
   If this prints an error, the database is incomplete: repeat steps 4 and 5 with another dump.
6. Start the app: `docker start grocman-app`
7. Check that it becomes healthy: `docker inspect --format '{{.State.Health.Status}}' grocman-app` shows `healthy`.

The backup container already knows the database password, so no password has to be typed.

### Restore on a new server

1. Install GrocMan as described under [Installation](#installation), with the same `GROCMAN_SECRET_KEY` as before.
   The other passwords may be new.
2. Wait until `grocman-app` is healthy.
3. Copy the dump into the backup volume under a name that rotation never touches:
   `docker cp <file> grocman-backup:/backup/restore.sql.gz`
4. Continue with steps 2 to 7 of the previous section, with `restore.sql.gz` as `<file>`.

## Update

1. Create a dump: `docker exec grocman-backup backup now`
2. openmediavault: select the file under **Services > Compose > Files** and press **Pull**, then **Up**;
   **Pull** fetches both images. Other hosts: `docker compose pull` and `docker compose up -d`.
3. Wait until `grocman-app` is healthy. Database changes are applied automatically at start.

With `GROCMAN_VERSION=latest` every pull brings the newest build of `main`. To stay on a version, set
`GROCMAN_VERSION` to it (e.g. `1.2.3`, or `1.2` for its newest patch release) and change it deliberately. Going back to an older version requires restoring the dump made before the update,
because the database may already have been changed.

Both images always carry the same tags. If a tag exists for only one of them, **Pull** fails for the whole stack:
set `GROCMAN_VERSION` to a version that exists for both.

New MariaDB patch releases of the 12.3 line arrive with **Pull** as well; `grocman-db` upgrades its system tables
by itself.

## Images and CI

GitHub Actions ([`.github/workflows/ci.yml`](../../.github/workflows/ci.yml)) test, build and publish everything.
Every command a job runs also runs locally the same way.

| Job | When | What |
|---|---|---|
| Backend | every push, pull requests from forks | `./gradlew clean check bootJar` in `backend/`: tests on H2, MariaDB and PostgreSQL, coverage thresholds |
| Web | every push, pull requests from forks | `npm ci` and `npm run check` in `web/`: lint, types, tests, build to `web/dist` |
| Android | every push, pull requests from forks | `./gradlew check assembleDebug` in `android/`: lint, tests, coverage, debug APK |
| Documentation | every push, pull requests from forks | `sh scripts/check-docs.sh` |
| Backup image | every push, pull requests from forks | builds `deploy/backup` and runs `bash deploy/backup/test.sh` inside it |
| Complete image | every push, pull requests from forks | `sh scripts/build-image.sh --apk debug` with jar, web UI and debug APK, then `bash scripts/smoke-test-image.sh`: starts it with a database and checks health, web UI with its headers, texts, APK download and that the API stays closed |
| End-to-end tests | every push, pull requests from forks | `npm run check` in `e2e/`, then `sh scripts/e2e.sh` against the image of the job before; report and traces are kept when it fails (see [End-to-end tests](end-to-end-tests.md)) |
| Signed release APK | push to `main`, version tag `v*` | environment `release`: `./gradlew assembleRelease` with the signing key from the secrets; artifact `apk-release` |
| Publish images | push to `main`, version tag `v*`, signing key present | environment `release`: builds the image with the release APK, smoke-tests it and pushes `ghcr.io/<owner>/grocman` and `ghcr.io/<owner>/grocman-backup` |

- Every push to a branch of the repository is tested. A pull request is tested by the push of its branch; only a
  pull request from a fork runs the tests itself, so nothing runs twice. Pull requests never see the secrets and
  publish nothing.
- The two release jobs run in the GitHub environment `release`, which holds the signing secrets (see
  [Signing key of the app](#signing-key-of-the-app)). They never restore or save a shared cache and run Gradle
  without build cache, so that nothing from a branch run gets into the release APK.
- Without the four signing secrets a push to `main` builds only the debug APK and publishes nothing; the job summary
  says so. A version tag `v*` without them fails.
- The images are built for `linux/amd64` only; ARM hosts (e.g. a Raspberry Pi) are not supported.
- No GitHub release is created: releases are made by hand.

### Image tags

Both images always get the same tags (`scripts/image-tags.sh`):

| Event | Tags | Version label |
|---|---|---|
| Push to `main` | `latest`, short commit SHA (e.g. `3c049b8`) | `main-<sha>` |
| Tag `v1.2.3` | `1.2.3`, `1.2` | `1.2.3` |
| Tag `v1.2.3-rc.1` (pre-release) | `1.2.3-rc.1` | `1.2.3-rc.1` |

Only the run of `main` pushes the commit tag; a version tag adds its version tags. The images carry the OCI labels
source, documentation, revision, creation time, licence `GPL-3.0-or-later` and version. The app's version code is the
number of commits in the history of the built commit (`git rev-list --count HEAD`), so every newer commit of `main`
installs as an update.

### Building the image locally

From the repository root (Git Bash on Windows); the build context is the repository root and
`backend/Dockerfile.dockerignore` lets only the jar, `web/dist` and the APKs through:

```sh
(cd web && npm ci && npm run build)
(cd android && ./gradlew assembleDebug)
(cd backend && ./gradlew bootJar)
sh scripts/build-image.sh --apk debug grocman:local
bash scripts/smoke-test-image.sh grocman:local android/app/build/outputs/apk/debug/app-debug.apk
```

`--apk` chooses the APK: `debug` (default), `release` (the signed `app-release.apk`) or `none` (the download
answers 404); a chosen APK that is missing stops the build. The script prints which web UI and which APK (path,
size, modification time) go into the image, so that an old build output is noticed. Web UI and APK are readable for
everyone in the image (files `0644`, directories `0755`) whatever the host's file modes are. The test stack
`deploy/docker-compose.dev.yml` builds the same image from the same outputs, with the debug APK if one was built and
never with a release APK.

### Signing key of the app

Android installs an update of an app only if it is signed with the same key as the installed version. The key
created here therefore signs every APK of GrocMan from now on. If it is lost, no new APK can be installed over an
existing app: every phone would have to uninstall the app, losing its local data. If it leaks, someone else can
build an app that Android accepts as an update. Keep the keystore file and its passwords in a password manager and
in a second safe place, forever, and never commit them (the repository is public).

The commands are for Git Bash (Windows) or a Linux shell, outside the repository, with `keytool` from a JDK and the
GitHub CLI `gh` signed in to the account of the repository.

1. Create the keystore once (it asks for the password and the name; with PKCS12 the key has the same password as
   the keystore):

   ```sh
   keytool -genkeypair -v -keystore grocman-release.jks -storetype PKCS12 -alias grocman -keyalg RSA -keysize 4096 -validity 10000
   base64 -w0 grocman-release.jks > grocman-release.jks.b64
   ```

2. Create the environment: GitHub **Settings > Environments > New environment**, name `release`. Under
   **Deployment branches and tags** choose **Selected branches and tags** and add the branch rule `main` and the tag
   rule `v*`.
3. Store the four secrets as environment secrets of `release` (**Settings > Environments > release > Add environment
   secret**, or with `gh`, which asks for each value that is not given):

   ```sh
   gh secret set GROCMAN_KEYSTORE_BASE64 --env release < grocman-release.jks.b64
   gh secret set GROCMAN_KEYSTORE_PASSWORD --env release
   gh secret set GROCMAN_KEY_ALIAS --env release --body grocman
   gh secret set GROCMAN_KEY_PASSWORD --env release
   ```

| Secret | Value |
|---|---|
| `GROCMAN_KEYSTORE_BASE64` | content of `grocman-release.jks.b64` |
| `GROCMAN_KEYSTORE_PASSWORD` | password of the keystore |
| `GROCMAN_KEY_ALIAS` | `grocman` (the alias of step 1) |
| `GROCMAN_KEY_PASSWORD` | password of the key; with PKCS12 the keystore password |

4. Delete `grocman-release.jks.b64`; keep `grocman-release.jks` only in the safe places named above.

In Windows PowerShell use these two commands instead of `base64` and `gh secret set … < …` (PowerShell has no `<`,
`>` writes a byte order mark or UTF-16 and line breaks, and .NET resolves a relative path against the process's
folder, not the current one):

```powershell
[IO.File]::WriteAllText("$PWD\grocman-release.jks.b64", [Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\grocman-release.jks")))
Get-Content -Raw grocman-release.jks.b64 | gh secret set GROCMAN_KEYSTORE_BASE64 --env release
```

If the environment is not created, GitHub creates `release` without any rule at the first run, and repository
secrets of the same names are used as well. The release still works, but then a run of any branch whose workflow
file was changed could read the signing key; with the rule only runs for `main` and `v*` tags get it. Never store the
signing key as a repository secret.

Who can reach the secrets: the rule admits every run for a tag `v*`, and anyone with write access to the repository
can create such a tag on any commit, also on one whose workflow file they changed; that run gets the environment's
secrets. For a repository with a single owner the environment rule alone is enough. With collaborators, restrict
the version tags as well, or require an approval:

- Tag ruleset: **Settings > Rules > Rulesets > New ruleset > New tag ruleset**, name `release-tags`, **Enforcement
  status** **Active**, **Target tags** **Add target > Include by pattern** `v*`, rules **Restrict creations**,
  **Restrict updates** and **Restrict deletions**, the owner in the **Bypass list**, then **Create**.
- Required reviewers: **Settings > Environments > release**, tick **Required reviewers**, add the owner, then **Save
  protection rules**; every run of the two release jobs then waits for that approval.

Independently of the signing key, any workflow on a collaborator's branch can request `packages: write` and push
images to the account's packages without the signing secrets; that is how the token of GitHub Actions works, only the
choice of collaborators prevents it. The app's version code is the number of commits of the built commit: a tag on an
older commit or a rewritten `main` gives a lower code, and phones refuse such an APK as a downgrade; tag only commits
of `main` newer than the last published build, and never rewrite `main`.

CI decodes the keystore with `scripts/decode-keystore.sh` into a temporary file outside the workspace: characters
outside the base64 alphabet (line breaks, byte order mark) are dropped, and a value that does not open as a keystore
with the password and the alias fails the job with a message that names the secrets, never their content. Gradle
gets the file as `GROCMAN_KEYSTORE_FILE` and the passwords as environment variables (`android/app/build.gradle.kts`);
the file is deleted at the end of the job, also after a failure. A local release build reads the same four
variables.

### Publishing the packages

After the first successful run on `main` both packages exist under the GitHub account, private by default:

1. GitHub: profile or organisation > **Packages** > `grocman` > **Package settings** > **Change visibility** >
   **Public**. The same for `grocman-backup`.
2. On the server set `GROCMAN_IMAGE_OWNER` to the GitHub account in lower case and keep `GROCMAN_VERSION=latest` or
   set a version; then **Pull** and **Up** (see [Update](#update)).

Packages that stay private need `docker login ghcr.io` on the server (see [Requirements](#requirements)).

## Import from Grocy

GrocMan takes over your data from Grocy on the page "Settings → Import"; it needs the permission to change settings.
**Grocy is only read, never changed.** You can go on using it until you are satisfied with the result.

What you need:

- **Grocy 4.0.0 or later.** Update an older one first. A version newer than those GrocMan was tested with is reported as
  a note; the import is possible.
- **An API key of Grocy:** in Grocy open the menu behind the wrench at the top right, "Manage API keys", and add one.
  GrocMan stores it encrypted with `GROCMAN_SECRET_KEY` and never shows it again. It belongs to its address: if you
  change the address, enter the key again.
- **An address the GrocMan server reaches,** such as `https://grocy.example.org` or the address and port of Grocy in your
  home network, with the path Grocy lies under, if any. Redirects are not followed; enter the final address.
- **Not `localhost`,** also when both run on the same machine: inside the container that is the container itself. "GrocMan
  never connects to certain addresses" (`ADDRESS_REFUSED`) means this: some addresses are always refused, such as
  `localhost` and other loopback addresses, link-local addresses, or addresses at which cloud hosts hand out credentials;
  the same goes for reserved, documentation and multicast addresses. A name or address in the home
  network works, also for a Grocy on the same machine (the address the machine has in the home network), and so does a
  public address.

Before the first import:

1. **Make a backup of GrocMan** (see [Backup](#backup)). An import cannot be undone; the way back is the backup.
2. **Compare the units.** Units in Grocy have no abbreviation: GrocMan compares the name a unit has in Grocy with the
   names and the abbreviations of its own units. "Gram" or "g" in Grocy is recognised as the unit "Gram" with the
   abbreviation "g"; "Gramm" is not and becomes a second unit. Rename it in GrocMan or in Grocy first. Locations, stores and
   product groups are recognised by their names.

The import goes in four steps:

1. **Connection:** save address and key, then "Check connection". Choose what is imported and what happens to records an
   earlier import created.
2. **Preview:** shows what would be created, changed and left out, with hints and questions Grocy has no answer to, such as
   the kind of a unit. Nothing is changed. After a change of the settings read the preview again; your answers are kept.
3. **Import:** runs on the server, also when you close the page. Only one import runs at a time. A stage is saved as a
   whole or not at all, except the product pictures, which are saved one by one: after a failure or a restart of GrocMan
   start the import again.
4. **Log:** counts, warnings and errors. The logs of all imports stay available under "Settings → System", "Show import
   logs".

**What is imported:** at present the master data, that is units with their conversions, locations, stores, product groups,
products and their barcodes, and, as a choice of its own, the product pictures. The present stock is a
choice of its own too. The history of Grocy (journal, price history) is not imported: both start in GrocMan with the
switch.

**Stock that is already there:** the first import of the stock adds the stock of Grocy to what GrocMan already has; it
does not replace it. The preview and the log warn and say how many products this concerns. So import the stock before
you book stock in GrocMan, or put the products concerned right afterwards with a correction.

**Barcodes:**

- A barcode belongs to one product. Capital and small letters and spaces make no difference to GrocMan, and neither do
  leading zeros of numbers with 12 to 14 digits (12345670 and 00000012345670 are two barcodes). If several barcodes in Grocy
  are the same to it, it takes the first one and the log names the others.
- The content of a barcode is taken over as Grocy has it, such as "500 g" or "12 cans". Only if it contradicts what the
  product itself says about its package (the barcode of the single bottle of a product bought by the crate) does the barcode
  come without content; the log names it, so that you can check which package it is on. Where Grocy names no content or one
  that cannot be taken over, the content a barcode has in GrocMan stays, also with "Update"; so a content you remove in
  Grocy later is not removed in GrocMan.
- Prices are not imported. The last price of a barcode comes from the purchases booked in GrocMan.
- A product GrocMan already had before gets no barcodes from the import.

**Product pictures:** the products have to be imported in the same run or earlier. GrocMan reads the pictures one by one,
scales them down and leaves out those it cannot use; the log says why. A picture you have set or removed in GrocMan is never
replaced. Importing again reads only what is new, and GrocMan recognises that by the file name in Grocy: a picture that was
replaced in Grocy under the same file name is not noticed. If ten pictures of a run get no complete answer in time, the
import fetches no more of them, and the log says how many it did not ask for. The next import begins with those; pictures
that did not come in time, or failed because the connection broke or Grocy was busy or had an error, come after all
others, so a few that never arrive keep none of the others back.

**Importing again** creates nothing twice, because GrocMan remembers which record came from where. New
records are added in every case; for those an earlier import created you choose:

- **"Update"** overwrites what Grocy knows about them, such as names and descriptions, with the values Grocy has now, also
  where you have edited them in GrocMan.
- **"Leave as they are"** changes nothing about them.

Records GrocMan already had before are only linked and never changed, whichever you choose. A record that an import created
and that you have deleted in GrocMan is created again by the next import. Your answers are remembered and proposed again.
What is gone in Grocy stays in GrocMan; only stock an import created is used up then, unless something was booked on it in
GrocMan, you chose "Leave as they are", or it is not certain how much of the product Grocy has (the log names the product
and the reason).

**Warning about another address:** GrocMan recognises imported records by their numbers in Grocy. If the address differs from
that of the last completed import of the master data, the preview and the log warn. Once an import from another
address has saved records, they warn at every address until an import of the master data is completed. If it is the same
Grocy at a new address, go on. If it is another Grocy, do not start the import: its numbers mean other records, and
both would be mixed up.
