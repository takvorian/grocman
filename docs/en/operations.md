# Operations guide

English | [Deutsch](../de/operations.md)

## Overview

GrocMan runs as a Docker Compose stack. The file [`deploy/docker-compose.yml`](../../deploy/docker-compose.yml) is
self-contained: it can be pasted into the openmediavault Compose plugin or used with `docker compose` on any
Docker host. All settings that are not listed here are maintained in the user interface.

| Container | Purpose | Published |
|---|---|---|
| `grocman-app` | Backend (later also web UI and APK download), image `ghcr.io/takvorian/grocman` | port `GROCMAN_HTTP_PORT` (default 8080) |
| `grocman-db` | MariaDB 12.3 (LTS), volume `grocman-db` | no |
| `grocman-backup` | Daily database dump into the volume `grocman-backup`, image `ghcr.io/takvorian/grocman-backup` | no |

All containers share the network `grocman`. The database is reachable only inside this network.

## Installation

### Requirements

- openmediavault with the plugin **openmediavault-compose**, or any host with Docker Engine and Docker Compose v2.
- About 1 GB of free memory for the app (`GROCMAN_APP_MEMORY`) plus the database.
- A free port on the host, default 8080. On a NAS this port is often taken already (e.g. by another web
  interface); then choose another one with `GROCMAN_HTTP_PORT`, e.g. `8090`.
- The images are pulled from `ghcr.io/takvorian/grocman` and `ghcr.io/takvorian/grocman-backup`, both with the
  tag `GROCMAN_VERSION`. They are not published yet; both will be published together with the first release. If
  the packages are not public, log in once on the server with `docker login ghcr.io` and a token that only has the
  scope `read:packages`.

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
6. Check `http://<server>:<GROCMAN_HTTP_PORT>/actuator/health`, e.g. `http://nas.example.org:8080/actuator/health`.
   It answers `{"groups":["liveness","readiness"],"status":"UP"}`. The web interface itself arrives later in
   milestone M0; until then the start page `/` answers with an error page (404), while `/actuator/health`,
   `/api/v1/system/info` and the API description `/swagger-ui` work.

If a required variable is missing, the plugin refuses to start the stack and names the variable.

### Troubleshooting

| Symptom | Cause and solution |
|---|---|
| The plugin refuses to start the stack and names a variable | A required variable is empty: fill it in. |
| `grocman-app` restarts again and again; `docker logs grocman-app` contains `No user exists and GROCMAN_ADMIN_PASSWORD is not set` | First start without `GROCMAN_ADMIN_PASSWORD`: set it and press **Up** again. |
| `docker logs grocman-app` contains `GROCMAN_ADMIN_PASSWORD breaks the password rules` | Choose a password with at least 8 characters, at most 72 bytes, not equal to the user name. |
| The port is already in use | Set `GROCMAN_HTTP_PORT` to a free port. |
| `grocman-backup` is unhealthy | `docker logs grocman-backup` shows the reason; see [Backup](#backup). |

The two messages about `GROCMAN_ADMIN_PASSWORD` arrive with the login within milestone M0.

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
After the first login, remove the value of `GROCMAN_ADMIN_PASSWORD` from the environment. Login arrives within
milestone M0, the web UI later in M0.

## Configuration

### Variables

Variables of `deploy/docker-compose.yml`. "Required" variables have no default; the stack does not start without them.

| Variable | Required | Default | Meaning |
|---|---|---|---|
| `GROCMAN_VERSION` | no | `latest` | Tag of both images, `ghcr.io/takvorian/grocman` and `ghcr.io/takvorian/grocman-backup`, e.g. a release version |
| `GROCMAN_HTTP_PORT` | no | `8080` | Host port of the web UI and the API |
| `GROCMAN_APP_MEMORY` | no | `1g` | Memory limit of the app container; the Java heap takes 60 % of it |
| `GROCMAN_DB_PASSWORD` | yes | – | Password of the database user `grocman` (app, database, backup) |
| `GROCMAN_DB_ROOT_PASSWORD` | yes | – | Password of the database user `root`; only for administration |
| `GROCMAN_ADMIN_USERNAME` | no | `admin` | User name of the administrator created at the first start |
| `GROCMAN_ADMIN_PASSWORD` | first start | – | Initial password of that administrator: at least 8 characters, at most 72 bytes, not equal to the user name; must be changed at the first login |
| `GROCMAN_INSTALL_LANGUAGE` | no | `en` | First start only: names the data created then (units, roles, keys) and becomes the default language of the installation. A regional tag resolves to the shipped language (`de-DE` → `de`); a language without shipped texts (shipped: `en`, `de`) is created empty and shows English texts until it is translated. Later changes have no effect |
| `GROCMAN_FORWARD_HEADERS_STRATEGY` | no | `none` | `native` behind a reverse proxy, see below |
| `GROCMAN_SECRET_KEY` | yes | – | Key for encrypted settings (SMTP password, keys of external services), at least 32 characters; generate it randomly (e.g. `openssl rand -base64 32`), never use a passphrase, because the key derivation does not slow down guessing; the application does not start without it. With another key, stored secrets count as not set (one warning each in the log) and must be entered again |
| `GROCMAN_BACKUP_TIME` | no | `03:00` | Time of the daily dump (`HH:MM`, 00:00 to 23:59) |
| `GROCMAN_BACKUP_TIME_ZONE` | no | `Europe/Berlin` | Time zone of `GROCMAN_BACKUP_TIME` and of the file names |
| `GROCMAN_BACKUP_KEEP_DAYS` | no | `14` | Number of days for which dumps are kept besides today's (1 to 9999), see [Backup](#backup) |

The Compose file sets the database connection of the app itself (`GROCMAN_DB_URL`, `GROCMAN_DB_USER`). The app
always listens on port 8080 inside the container; the port on the host is `GROCMAN_HTTP_PORT`. `GROCMAN_PORT` is
only for running the jar without Docker. The time zone of the household is a setting in the user interface, not a
container variable. With MariaDB the app adds `useServerPrepStmts=true` to `GROCMAN_DB_URL`; a URL that sets
`useServerPrepStmts=false` itself is kept, but then uploads of files with many NUL, quote or backslash bytes can
exceed the server's `max_allowed_packet` and fail, and the app logs a warning at start.

The test stack `deploy/docker-compose.dev.yml` uses fixed development credentials. Its only variables are
`GROCMAN_DEV_HTTP_PORT` (default `18080`), `GROCMAN_DEV_ADMINER_PORT` (`18081`), `GROCMAN_DEV_MAILPIT_PORT`
(`18025`) and `GROCMAN_INSTALL_LANGUAGE`. It passes `GROCMAN_SMTP_HOST` and `GROCMAN_SMTP_PORT` (Mailpit) to the app;
they are used from milestone M2.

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

The backup runs in its own image `ghcr.io/takvorian/grocman-backup`: the image `mariadb:12.3` (for its client
tools) plus the script [`deploy/backup/backup.sh`](../../deploy/backup/backup.sh). On the server it shares its layers
with `grocman-db`, so it needs almost no extra disk space. It is not published yet; it will be published together
with the app image with the first release, under the same version. Run on its own with `docker run`, the image
needs `-e MYSQL_PWD=<password>`, a volume at `/backup` and `--tmpfs /var/lib/mysql`; without the last option
Docker leaves an anonymous volume behind, because the MariaDB base image declares one there. To build both images locally and run the tests of the backup rules (schedule
including daylight saving time days, retention, back-off; no database needed), run from the repository root:

```sh
(cd backend && ./gradlew bootJar)
docker build -t grocman:local backend
docker build -t grocman-backup:local deploy/backup
bash deploy/backup/test.sh
```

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

With `GROCMAN_VERSION=latest` every pull brings the newest release. To stay on a version, set `GROCMAN_VERSION` to
it and change it deliberately. Going back to an older version requires restoring the dump made before the update,
because the database may already have been changed.

Both images always carry the same tags. If a tag exists for only one of them, **Pull** fails for the whole stack:
set `GROCMAN_VERSION` to a version that exists for both.

New MariaDB patch releases of the 12.3 line arrive with **Pull** as well; `grocman-db` upgrades its system tables
by itself.

## Import from Grocy

Planned for milestone M3 (dialog W26).
