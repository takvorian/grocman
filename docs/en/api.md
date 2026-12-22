# API

English | [Deutsch](../de/api.md)

The web UI, the Android app and scripts use the same REST API. Everything the user interfaces can do is available
through it.

## Description and Swagger UI

| What | Where |
|---|---|
| Interactive documentation (Swagger UI) | `http://<server>:<port>/swagger-ui` |
| OpenAPI description of the running server | `http://<server>:<port>/v3/api-docs` |
| Committed API contract | [`backend/openapi/openapi.json`](../../backend/openapi/openapi.json) |

The committed contract is the source for the generated web and app clients. A test fails when it no longer matches
the code; `./gradlew updateOpenApi` (in `backend/`) rewrites it.

Today both addresses are open without login. Arriving in milestone M0: like every endpoint except the health check
and the sign-in, `/swagger-ui` and `/v3/api-docs` require a signed-in user (Q-SEC-1).

## Conventions

- Base path `/api/v1`, JSON with camelCase property names.
- Amounts and prices are JSON numbers, dates `YYYY-MM-DD` (e.g. `2026-12-18`), points in time ISO 8601 in UTC.
- Lists return `{ content, page, size, totalElements }`; references to other records are `{ id, name }`.
- Errors are RFC 9457 problem details with a stable `code`; `detail` is in the language of `Accept-Language`.
  Answers caused by certain fields list them in `errors[{ field, code, message }]`: validation errors (`400`) and
  conflicts such as a name already used (`409 NAME_NOT_UNIQUE`) or settings changed meanwhile
  (`409 CONCURRENT_MODIFICATION`).
- Concurrent changes are detected with a `version` property; a conflict answers `409`.

## Available endpoints

| Endpoint | Purpose |
|---|---|
| `GET /actuator/health` | Health check, answers `{"groups":["liveness","readiness"],"status":"UP"}`; stays public |
| `GET /api/v1/system/info` | Version, database product and version, server time, default time zone; requires a signed-in user once authentication arrives in M0 |

## Authentication

Arriving in milestone M0: the web UI logs in with a session cookie and a CSRF token; the app and scripts use
personal access tokens in the header `Authorization: Bearer <token>`.
