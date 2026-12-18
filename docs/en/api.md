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

## Conventions

- Base path `/api/v1`, JSON with camelCase property names.
- Amounts and prices are JSON numbers, dates `YYYY-MM-DD`, points in time ISO 8601 in UTC.
- Lists return `{ content, page, size, totalElements }`; references to other records are `{ id, name }`.
- Errors are RFC 9457 problem details with a stable `code`; `detail` is in the language of `Accept-Language`.
  Validation errors list the fields in `errors[{ field, code, message }]`.
- Concurrent changes are detected with a `version` property; a conflict answers `409`.

## Available endpoints

| Endpoint | Purpose |
|---|---|
| `GET /actuator/health` | Health check, answers `{"status":"UP"}`; stays public |
| `GET /api/v1/system/info` | Version, database product and version, server time, default time zone; requires login once authentication is in place |

## Authentication

Planned within milestone M0: the web UI logs in with a session cookie and a CSRF token; the app and scripts use
personal access tokens in the header `Authorization: Bearer <token>`.
