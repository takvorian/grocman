# GrocMan

English | [Deutsch](README.de.md)

GrocMan (GMS, Grocery Management System) manages the food stock of a household: what is in the pantry, fridge and
freezer, what has to be bought, what can be cooked. It replaces Grocy and will absorb the Cookbook app (recipes,
meal plan, cooking).

GrocMan consists of three parts that talk to each other only through a REST API:

- **Backend**: Spring Boot (Java 25) with MariaDB; also delivers the web UI and the Android app for download.
- **Web UI**: Vue 3 for PC and tablet.
- **Android app**: Kotlin and Jetpack Compose, for scanning, cooking and shopping.

## Status

GrocMan is in development. The current milestone is **M0 (foundation)**.

| Part | State |
|---|---|
| Backend | Foundation: sign-in, users, roles, access tokens, texts, settings, keys, file store, OpenAPI description; delivers the web UI and the APK. |
| Docker image, Compose stacks and CI | Available: one image with backend, web UI and APK, published to GHCR by GitHub Actions (this README, [operations guide](docs/en/operations.md)). |
| Web UI | Frame with sign-in, password change, navigation and language switch (milestone M0). |
| Android app | Frame with sign-in, unlock and navigation (milestone M0). |
| Functions (stock, shopping, recipes, …) | Planned (milestones M1 to M9). |

## Repository layout

| Directory | Content |
|---|---|
| `backend/` | Spring Boot application (Gradle), `Dockerfile` of the image |
| `web/` | Vue application |
| `android/` | Android app |
| `e2e/` | End-to-end tests (Playwright) |
| `deploy/` | `docker-compose.yml` (production), `docker-compose.dev.yml` (test stack), `docker-compose.e2e.yml` (stack of the end-to-end tests), `.env.example`, `backup/` (backup image) |
| `docs/` | Documentation in English (`docs/en`) and German (`docs/de`) |
| `schema/` | JSON schemas for recipe and meal plan (planned) |
| `scripts/` | Helper scripts: `check-docs.sh` checks the documentation, `build-image.sh` and `smoke-test-image.sh` build and test the image, `e2e.sh` runs the end-to-end tests |
| `.github/` | GitHub Actions workflow `ci.yml` |
| `Planung/` | Specification (German) |

## Development

### Prerequisites

- JDK 25 (backend), Node 24 (web UI), JDK 21 and the Android SDK (app)
- Docker with Docker Compose (for the integration tests, the image and the test stack)

### Backend

Run in `backend/`:

| Command | Purpose |
|---|---|
| `./gradlew bootJar` | Builds the executable jar in `build/libs/` |
| `./gradlew clean check` | All tests against H2, MariaDB and PostgreSQL, coverage thresholds |
| `./gradlew updateOpenApi` | Rewrites the API contract `openapi/openapi.json` |
| `./gradlew bootRun --args='--spring.profiles.active=dev'` | Starts the backend with an in-memory H2 database on port 8080 |

### Test stack

The test stack runs the app with MariaDB, Adminer (database UI) and Mailpit (catches all mail). It uses fixed
development credentials and its own volume and network. The image is built from the web UI, the APK (optional;
without it the download answers 404) and the jar:

```sh
(cd web && npm ci && npm run build)
(cd android && ./gradlew assembleDebug)
(cd backend && ./gradlew bootJar)
docker compose -f deploy/docker-compose.dev.yml up -d --build
```

| Service | Address |
|---|---|
| App | http://localhost:18080 (web UI; sign in as `admin` / `admin-dev`; health: `/actuator/health`, API description: `/swagger-ui`, APK: `/download/grocman.apk`) |
| Adminer | http://localhost:18081 (server `db`, user `grocman`, password `grocman-dev`, database `grocman`) |
| Mailpit | http://localhost:18025 |

Stop with `docker compose -f deploy/docker-compose.dev.yml down`; add `-v` to delete the data as well. Ports can be
changed with `GROCMAN_DEV_HTTP_PORT`, `GROCMAN_DEV_ADMINER_PORT` and `GROCMAN_DEV_MAILPIT_PORT`. The test stack and
the production stack use the same container names and cannot run at the same time on one machine.

### Images

Both images are built locally from the repository root, after the three builds of the test stack above. The smoke
test starts the image with a database; the last command runs the tests of the backup schedule, retention and back-off
inside the backup image (no database needed):

```sh
sh scripts/build-image.sh --apk debug grocman:local
bash scripts/smoke-test-image.sh grocman:local android/app/build/outputs/apk/debug/app-debug.apk
docker build -t grocman-backup:local deploy/backup
bash deploy/backup/test.sh
```

GitHub Actions run the same commands for every push (and for pull requests from forks) and publish both images,
for `linux/amd64` only, for `main` and version tags; see [Images and CI](docs/en/operations.md#images-and-ci), also for the signing key of the app.

### End-to-end tests

The tests in `e2e/` drive the application in a real browser against a stack of their own (ports 18090 and 18091), which
the script starts from an existing image and removes afterwards:

```sh
(cd web && npm ci && npm run build)
(cd backend && ./gradlew bootJar)
sh scripts/build-image.sh --apk none grocman:local
sh scripts/e2e.sh
```

Debugging a failure and adding a flow: [End-to-end tests](docs/en/end-to-end-tests.md).

### Documentation check

`sh scripts/check-docs.sh` checks that the English and German documentation match: same files and, section by
section, the same headings, code spans, numbers, links, table rows, list items and code blocks.

## Deployment on openmediavault

GrocMan runs as a Docker Compose stack with three containers: `grocman-app`, `grocman-db` (MariaDB) and
`grocman-backup` (daily database dump, own image `ghcr.io/<owner>/grocman-backup`). The [operations guide](docs/en/operations.md) describes every variable,
backup, restore and update in detail.

1. Install the plugin **openmediavault-compose** and select a shared folder for it under
   **Services > Compose > Settings**.
2. Under **Services > Compose > Files** create a new file named `grocman`.
3. Paste the content of [`deploy/docker-compose.yml`](deploy/docker-compose.yml) into the field **File**,
   unchanged.
4. Paste the production block of [`deploy/.env.example`](deploy/.env.example) into the field **Environment** and
   fill in the empty required values, generated for example with `openssl rand -hex 32` (letters and digits only),
   and `GROCMAN_IMAGE_OWNER` (the GitHub account that publishes the images).
   For the very first start also set `GROCMAN_ADMIN_PASSWORD`; without it the application does not start while no
   user exists. If port 8080 is already taken on the server, set `GROCMAN_HTTP_PORT` to a free port.
5. Save, select the file and press **Up**. The first start creates the database and the first backup.
6. Open `http://<server>:8080/` (or the port set in `GROCMAN_HTTP_PORT`), e.g. `http://nas.example.org:8080/`: the
   sign-in page appears, with the link to the app (`/download/grocman.apk`). The health check
   `/actuator/health` answers `{"groups":["liveness","readiness"],"status":"UP"}`.
7. First login: user `GROCMAN_ADMIN_USERNAME` (default `admin`) with the password `GROCMAN_ADMIN_PASSWORD` (at least
   8 characters, at most 72 bytes, not equal to the user name). You are asked to choose a new password right away;
   then remove `GROCMAN_ADMIN_PASSWORD` from the environment.

**Update:** create an immediate backup (`docker exec grocman-backup backup now`), then select the file and press
**Pull** (fetches both images) and **Up**. To stay on a fixed version, set `GROCMAN_VERSION` to it.

**Backup and restore:** once a day after `GROCMAN_BACKUP_TIME` (also catching up after the server was off) the
backup container writes `grocman-<date>_<time>.sql.gz` into the volume `grocman-backup`. It keeps the dumps of today
and of the last `GROCMAN_BACKUP_KEEP_DAYS` days and never deletes the newest one. Copy these files to another disk
regularly and keep the variables (especially `GROCMAN_SECRET_KEY`) in a safe place. Restoring: see the
[operations guide](docs/en/operations.md#restore).

## Documentation

- [Documentation (English)](docs/en/README.md)
- [Dokumentation (Deutsch)](docs/de/README.md)

## Licence

GrocMan is free software under the GNU General Public License, version 3 or (at your option) any later version,
see [`LICENSE`](LICENSE).
