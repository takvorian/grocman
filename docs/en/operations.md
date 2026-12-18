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
| `grocman-backup` | Daily database dump into the volume `grocman-backup` | no |

All containers share the network `grocman`. The database is reachable only inside this network.

## Installation

### Requirements

- openmediavault with the plugin **openmediavault-compose**, or any host with Docker Engine and Docker Compose v2.
- About 1 GB of free memory for the app (`GROCMAN_APP_MEMORY`) plus the database.
- The image is pulled from `ghcr.io/takvorian/grocman`. Publishing the image is done by the CI workflows, which
  are planned within milestone M0. If the package is not public, log in once on the server with
  `docker login ghcr.io` and a token that only has the scope `read:packages`.

### openmediavault with the Compose plugin

1. **System > Plugins**: install `openmediavault-compose`.
2. **Services > Compose > Settings**: select a shared folder for the Compose files and save.
3. **Services > Compose > Files**: create a new file.
   - **Name**: `grocman`
   - **File**: the content of `deploy/docker-compose.yml`, unchanged.
   - **Environment**: the production block of [`deploy/.env.example`](../../deploy/.env.example). Replace every
     `change-me` with your own value, e.g. generated with `openssl rand -base64 32`. Write a `$` in a value as `$$`.
4. Save, select the file and press **Up**.
5. Wait until all three containers are healthy (**Services > Compose > Containers**, or `docker ps`). The first
   start creates the database schema and takes up to a minute.
6. Check `http://<server>:<GROCMAN_HTTP_PORT>/actuator/health`, e.g. `http://nas.example.org:8080/actuator/health`.
   It answers `{"status":"UP", ...}`.

If a required variable is missing, the plugin refuses to start the stack and names the variable.

### Other Docker hosts

Copy `deploy/docker-compose.yml` and `deploy/.env.example` into one directory, rename `.env.example` to `.env`,
fill in the values and run:

```sh
docker compose up -d
```

### First login

Log in with the user `GROCMAN_ADMIN_USERNAME` (default `admin`) and the password `GROCMAN_ADMIN_PASSWORD`. You must
choose a new password immediately. The administrator is created only at the very first start; changing the two
variables later has no effect. Login arrives within milestone M0, the web UI later in M0.

## Configuration

### Variables

Variables of `deploy/docker-compose.yml`. "Required" variables have no default; the stack does not start without them.

| Variable | Required | Default | Meaning |
|---|---|---|---|
| `GROCMAN_VERSION` | no | `latest` | Image tag of `ghcr.io/takvorian/grocman`, e.g. a release version |
| `GROCMAN_HTTP_PORT` | no | `8080` | Host port of the web UI and the API |
| `GROCMAN_APP_MEMORY` | no | `1g` | Memory limit of the app container; the Java heap takes 75 % of it |
| `GROCMAN_DB_PASSWORD` | yes | – | Password of the database user `grocman` (app, database, backup) |
| `GROCMAN_DB_ROOT_PASSWORD` | yes | – | Password of the database user `root`; only for administration |
| `GROCMAN_ADMIN_USERNAME` | no | `admin` | User name of the administrator created at the first start |
| `GROCMAN_ADMIN_PASSWORD` | yes | – | Initial password of that administrator; must be changed at the first login |
| `GROCMAN_INSTALL_LANGUAGE` | no | `en` | Language of the data created at the first start (units, roles, keys): `en` or `de` |
| `GROCMAN_FORWARD_HEADERS_STRATEGY` | no | `none` | `native` behind a reverse proxy, see below |
| `GROCMAN_SECRET_KEY` | yes | – | Key for encrypted settings (SMTP password, keys of external services); used from milestone M0 (settings) |
| `GROCMAN_BACKUP_TIME` | no | `03:00` | Time of the daily dump (`HH:MM`) |
| `GROCMAN_BACKUP_TIME_ZONE` | no | `Europe/Berlin` | Time zone of `GROCMAN_BACKUP_TIME` and of the file names |
| `GROCMAN_BACKUP_KEEP_DAYS` | no | `14` | Dumps older than this number of days are deleted |

The Compose file sets the database connection of the app itself (`GROCMAN_DB_URL`, `GROCMAN_DB_USER`). The app
listens on port 8080 inside the container; change `GROCMAN_HTTP_PORT` to use a different port on the host.
The time zone of the household is a setting in the user interface, not a container variable.

The test stack `deploy/docker-compose.dev.yml` uses fixed development credentials. Its only variables are
`GROCMAN_DEV_HTTP_PORT` (default `18080`), `GROCMAN_DEV_ADMINER_PORT` (`18081`), `GROCMAN_DEV_MAILPIT_PORT`
(`18025`) and `GROCMAN_INSTALL_LANGUAGE`. It passes `GROCMAN_SMTP_HOST` and `GROCMAN_SMTP_PORT` (Mailpit) to the app;
they are used from milestone M2.

### Reverse proxy

GrocMan itself speaks plain HTTP. For access from outside the home network put a reverse proxy with HTTPS in front
of it (e.g. `https://grocman.example.org`) and set `GROCMAN_FORWARD_HEADERS_STRATEGY=native`, so that the app
takes the original address and protocol from the `X-Forwarded-*` headers. Without a proxy keep `none`.

## Backup

The container `grocman-backup` dumps the database every day at `GROCMAN_BACKUP_TIME` into the volume
`grocman-backup`:

- File name `grocman-<YYYY-MM-DD>_<HHMMSS>.sql.gz` (gzip-compressed SQL, readable with any MariaDB client).
- Dumps older than `GROCMAN_BACKUP_KEEP_DAYS` days are deleted after each successful dump.
- The log (`docker logs grocman-backup`) shows `Backup ok: <file>` or `BACKUP FAILED`. A failed dump leaves no file.
- Images, voice notes and all other files are stored in the database and are part of the dump.

Commands (on openmediavault via SSH as `root`):

| Purpose | Command |
|---|---|
| Dump immediately | `docker exec grocman-backup backup-now` |
| List dumps | `docker exec grocman-backup ls -l /backup` |
| Directory of the volume on the host | `docker volume inspect grocman-backup --format '{{.Mountpoint}}'` |
| Copy a dump out of the volume | `docker cp grocman-backup:/backup/<file> .` |

The volume lies on the same disk as the database. Copy its directory regularly to another disk or machine
(e.g. with an openmediavault rsync job). Keep the values of the variables, especially `GROCMAN_SECRET_KEY`, in a
safe place apart from the server: without the key, encrypted settings in a restored database cannot be read.

## Restore

A restore replaces the whole database with the content of a dump. All changes made after the dump are lost.

### Restore into the running installation

1. List the dumps and choose one: `docker exec grocman-backup ls -l /backup`
2. Stop the app: `docker stop grocman-app`
3. Empty the database:
   `docker exec grocman-backup mariadb --host=db --user=grocman -e 'DROP DATABASE grocman; CREATE DATABASE grocman'`
4. Load the dump (replace `<file>`):
   `docker exec grocman-backup bash -c 'zcat /backup/<file> | mariadb --host=db --user=grocman grocman'`
5. Start the app: `docker start grocman-app`
6. Check that it becomes healthy: `docker inspect --format '{{.State.Health.Status}}' grocman-app` shows `healthy`.

The backup container already knows the database password, so no password has to be typed.

### Restore on a new server

1. Install GrocMan as described under [Installation](#installation), with the same `GROCMAN_SECRET_KEY` as before.
   The other passwords may be new.
2. Wait until `grocman-app` is healthy.
3. Copy the dump into the backup volume: `docker cp <file> grocman-backup:/backup/`
4. Continue with steps 2 to 6 of the previous section.

## Update

1. Create a dump: `docker exec grocman-backup backup-now`
2. openmediavault: select the file under **Services > Compose > Files** and press **Pull**, then **Up**.
   Other hosts: `docker compose pull` and `docker compose up -d`.
3. Wait until `grocman-app` is healthy. Database changes are applied automatically at start.

With `GROCMAN_VERSION=latest` every pull brings the newest release. To stay on a version, set `GROCMAN_VERSION` to
it and change it deliberately. Going back to an older version requires restoring the dump made before the update,
because the database may already have been changed.

New MariaDB patch releases of the 12.3 line arrive with **Pull** as well; `grocman-db` upgrades its system tables
by itself.

## Import from Grocy

Planned for milestone M3 (dialog W26).
