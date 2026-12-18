# GrocMan (GMS – Grocery Management System)

Household stock management that replaces Grocy and will absorb the Cookbook app.
Monorepo: `backend/` (Spring Boot, Java 25), `web/` (Vue 3, TypeScript), `android/` (Kotlin, Jetpack Compose),
`deploy/`, `docs/`, `schema/`, `scripts/`, `Planung/` (German specification).

## Specification and identifiers

The specification is in `Planung/` (German). It is the source of truth; code, tests and reviews refer to its identifiers.

| File | Content | Identifiers |
|---|---|---|
| `Planung/Pflichtenheft.md` | decisions, architecture, cross-cutting requirements, milestones | `Q-…`, `E1`–`E14`, `M0`–`M9` |
| `Planung/Pflichtenheft-1-Fachmodell.md` | data model and business rules (most important) | `FM-…` |
| `Planung/Pflichtenheft-2-Web.md` | web dialogs, sketches `Planung/skizzen/W*.png` | `W00`–`W27` |
| `Planung/Pflichtenheft-3-Android.md` | app dialogs, sketches `Planung/skizzen/A*.png` | `A00`–`A08` |
| `Planung/Pflichtenheft-4-REST-API.md` | API conventions and scope | `API-…` |
| `Planung/Umsetzungsstand.md` | progress per milestone and work package | |
| `Planung/Abweichungen.md` | every deliberate deviation from the specification | |

- Sketches show structure and content, not the final design. If text and sketch disagree, the text wins.
- Never change the specification silently and never build something else silently. A deviation goes into
  `Planung/Abweichungen.md` (identifier, problem, chosen solution, reason).
- Every test of a business rule carries the identifier in its name or in a comment (`FM-BK-3`, `W12.4`, …).

## Rules for all code

- Source code is English throughout: identifiers, comments, logs, tables, columns, commit messages.
- Clean code: short functions, descriptive names, no magic values, no duplication. Compiler warnings are errors.
- **No user-facing text in code.** Texts live in the database (`ui_text`); the shipped defaults are the property files in
  `backend/src/main/resources/i18n/`. English is the fallback, German the translation. Every key exists in both.
- Package and application id: `de.tiktak.grocman`. Java in `src/main/java`, Kotlin in `src/main/kotlin` / `src/test/kotlin`.
- No native SQL, no database-specific functions. JPQL/Criteria only. Schema only through Liquibase with abstract types.
- Coverage thresholds are enforced by the build (Q-QA-2) and are never lowered. Exclusions only as listed in Q-QA-2.
  Never weaken a test, comment out a check or add an exclusion to get green; report "not done" instead.
- The repository is public: no secrets, keystores, tokens, passwords or addresses of real systems. Use `example.org`.
- README and documentation exist in English and German with the same content.
- Docker: every service has a fixed `container_name` of the form `grocman-<service>`.

## Text keys (Q-I18N)

- Key = `<scope>.<area>.<element>[.<detail>]`, camelCase segments, e.g. `web.login.submit`, `server.error.VALIDATION_FAILED`.
- Scopes: `web.` (web UI), `android.` (app), `server.` (error messages, e-mails), `common.` (shared by web and app:
  enum labels `common.enum.<EnumName>.<VALUE>`, permission names, units of display).
- `GET /api/v1/i18n/{locale}?scope=web|android` returns the scope plus `common.`. Without login only
  `web.login.*`, `android.login.*` and `common.app.*` are delivered.
- Default texts are split per backend module so that parallel work does not collide:
  `i18n/<module>_en.properties` and `i18n/<module>_de.properties` (e.g. `i18n/security_en.properties`).
- Placeholders are `{0}`, `{1}` … and must be the same set in every language.
- Enum values are never shown raw; the client builds the key `common.enum.<EnumName>.<VALUE>`.

## Backend conventions

- Modular monolith. Modules are packages under `de.tiktak.grocman`: `common`, `security`, `i18n`, `settings`, `files`,
  `keys`, `masterdata`, `labels`, `stock`, `inventory`, `shopping`, `recipe`, `mealplan`, `cooking`, `notification`,
  `barcode`, `importing`. Each has `api` (controllers, DTOs), `domain` (entities, services, rules) and `persistence`
  (repositories). A module uses other modules only through their services, never through their repositories or
  entities' repositories. ArchUnit tests enforce this (`ArchitectureTest`; a new module adds its name to `MODULES`).
  `common` holds the shared building blocks: `common.domain` (`BaseEntity`, `CurrentUserProvider`,
  `OptimisticLocking`), `common.error` (`ErrorCodes`, `GrocmanException` and subclasses, `GlobalExceptionHandler`),
  `common.api` (`PageQuery`, `Paging`, `PageResponse`, `Ref`), `common.text` (`MessageResolver`).
  The current time only comes from the injected `java.time.Clock` (UTC); never call `now()` without it.
- Entities extend `common.domain.BaseEntity`: `id` (BIGINT from a sequence `<table>_seq`, increment 50; the table
  name is the entity name in `snake_case`), `version` (optimistic lock), `created_at`, `created_by`, `updated_at`,
  `updated_by` (filled automatically; user id or `null` = system). Tables: English, `snake_case`, singular.
  Liquibase types: `BIGINT` ids, `DATETIME(6)` for `Instant`, `DATE` for `LocalDate`.
  Amounts `DECIMAL(15,4)`, factors `DECIMAL(18,6)`, prices `DECIMAL(12,4)`; `Instant` (UTC) for points in time,
  `LocalDate` for dates, `BigDecimal` for amounts and prices. Foreign keys and uniqueness are enforced in the database.
- Liquibase: master `db/changelog/db.changelog-master.yaml` includes one file per change,
  `db/changelog/<module>/<nnn>-<name>.yaml`; changeSet id `<module>-<nnn>-<n>`, author `grocman`. Abstract types only.
  A changeSet that has been merged to `main` is never edited; add a new one.
- API: base `/api/v1`, JSON camelCase. DTOs are records named `…Request` / `…Response`; entities never leave the
  service layer boundary of the API. Mappers are hand-written classes named `…Mapper`.
  Lists return `{ content, page, size, totalElements }`. References are `{ id, name }`.
- Errors: RFC 9457 problem details with a stable `code`, `detail` in the language of `Accept-Language`, and for
  validation `errors[{ field, code, message }]`. Business errors are exceptions carrying code, HTTP status and
  arguments (`NotFoundException` 404, `ConflictException` 409, `BusinessRuleException` 422, `ValidationException`
  400); codes are constants in `ErrorCodes`; the text comes from `server.error.<CODE>`, field texts from
  `server.validation.<CODE>`. Never return error bodies by hand.
- Lists: `@ParameterObject PageQuery query` plus `Paging.toPageable(query, sortableFields)`; return
  `PageResponse.of(page, mapper::toResponse)`. `PUT`/`PATCH`/`DELETE` check the version with `OptimisticLocking`.
- Security: every controller method declares its permission with `@PreAuthorize("hasAuthority('…')")` or is marked
  as public/authenticated-only with the annotations in `security`; an ArchUnit test rejects unannotated endpoints.
- Every user action that changes several records runs in one transaction: `@Transactional` (Spring) on the domain
  service method, never in `api`. Optimistic locking conflicts return 409.
- `backend/openapi/openapi.json` is the committed API contract. A test fails when it does not match the code;
  regenerate it with the Gradle task documented below. Web and app clients are generated from this file.
- Tests: unit tests `*Test`; integration tests `*IT` are annotated `@IntegrationTest` (`testsupport`) and run
  against H2, MariaDB and PostgreSQL (Testcontainers). They share one database per JVM: use unique values.

## Web conventions

- Vue 3 with `<script setup lang="ts">`, Pinia, Vue Router, vue-i18n, PrimeVue. The web app is a pure REST client.
- Layout: `web/src/app` (shell, router, global stores), `web/src/features/<module>` (views, components, stores),
  `web/src/shared` (reusable components, composables, i18n), `web/src/api` (generated client and its wrapper).
- No literal text in templates or scripts: always `t('web.…')`. ESLint and a key-consistency test check this.
- Numbers, dates and amounts are formatted with the shared formatters of `web/src/shared`, never by hand.
- Tests with Vitest and Testing Library next to the source (`*.spec.ts`).

## Android conventions

- Single activity, Compose, Hilt, Retrofit + kotlinx.serialization, Room, WorkManager, DataStore.
- Layout: `de.tiktak.grocman.core.*` (network, storage, security, i18n, ui) and `de.tiktak.grocman.feature.<name>`.
- Default texts in `values/` and `values-de/` are generated from the backend property files (`android.*`, `common.*`);
  server texts override them at runtime (Q-I18N-4). No literal text in composables.
- ViewModels, repositories and business logic are covered ≥ 90 % (Kover); Compose screens are tested with Compose UI
  tests for the main flows.

## Build and test

The commands are filled in by the work packages that create each part. Local machine settings (JDK paths, caches,
Android SDK) are not in git; if the main checkout has `.tools/env.ps1` / `.tools/env.sh`, load it first.

| Part | Command | Notes |
|---|---|---|
| Backend | in `backend/`: `./gradlew clean check` (all), `./gradlew test` (unit + `*IT` on H2), `./gradlew integrationTestMariadb integrationTestPostgres`, `./gradlew updateOpenApi`, `./gradlew bootRun --args='--spring.profiles.active=dev'` | JDK 25; Docker for Testcontainers |
| Web | _to be added in M0_ | Node 24 |
| Android | _to be added in M0_ | JDK 21 |
| Stack | _to be added in M0_ | `deploy/docker-compose.dev.yml` |

## Git

- One branch per milestone (`m0`, `m1`, …), one sub-branch or worktree per work package (`m0-b1-backend-skeleton`; not `m0/…`, git cannot hold both `m0` and `m0/x`).
- Small commits with English messages. Merge after the review has passed.
- Push, releases and repository settings only after the owner has confirmed.

## Workflows for Claude Code (recipe import, meal plan, shopping)

_To be written in M9 (Q-DOC-3, API-SCRIPT-4); successor of the workflows in the Cookbook repository._
