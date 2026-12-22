# API

[English](../en/api.md) | Deutsch

Weboberfläche, Android-App und Skripte verwenden dieselbe REST-API. Alles, was die Oberflächen können, ist auch über
sie erreichbar.

## Beschreibung und Swagger-UI

| Was | Wo |
|---|---|
| Interaktive Dokumentation (Swagger-UI) | `http://<server>:<port>/swagger-ui` |
| OpenAPI-Beschreibung des laufenden Servers | `http://<server>:<port>/v3/api-docs` |
| Im Repository abgelegter API-Vertrag | [`backend/openapi/openapi.json`](../../backend/openapi/openapi.json) |

Der abgelegte Vertrag ist die Quelle für die erzeugten Clients von Web und App. Ein Test schlägt fehl, wenn er nicht
mehr zum Code passt; `./gradlew updateOpenApi` (in `backend/`) schreibt ihn neu.

Heute sind beide Adressen ohne Anmeldung erreichbar. Kommt in Meilenstein M0: Wie jeder Endpunkt außer Health-Check
und Anmeldung erfordern `/swagger-ui` und `/v3/api-docs` einen angemeldeten Benutzer (Q-SEC-1).

## Konventionen

- Basispfad `/api/v1`, JSON mit Eigenschaftsnamen in camelCase.
- Mengen und Preise sind JSON-Zahlen, Daten `YYYY-MM-DD` (z. B. `2026-12-18`), Zeitpunkte ISO 8601 in UTC.
- Listen liefern `{ content, page, size, totalElements }`; Verweise auf andere Datensätze sind `{ id, name }`.
- Fehler sind Problem-Details nach RFC 9457 mit einem festen `code`; `detail` steht in der Sprache von
  `Accept-Language`. Antworten, die an bestimmten Feldern liegen, nennen sie in
  `errors[{ field, code, message }]`: Prüffehler (`400`) und Konflikte wie ein bereits vergebener Name
  (`409 NAME_NOT_UNIQUE`) oder inzwischen geänderte Einstellungen (`409 CONCURRENT_MODIFICATION`).
- Gleichzeitige Änderungen werden über die Eigenschaft `version` erkannt; ein Konflikt antwortet mit `409`.

## Vorhandene Endpunkte

| Endpunkt | Zweck |
|---|---|
| `GET /actuator/health` | Health-Check, antwortet `{"groups":["liveness","readiness"],"status":"UP"}`; bleibt öffentlich |
| `GET /api/v1/system/info` | Version, Datenbankprodukt und -version, Serverzeit, Standard-Zeitzone; erfordert einen angemeldeten Benutzer, sobald die Anmeldung in M0 kommt |

## Anmeldung

Kommt in Meilenstein M0: Die Weboberfläche meldet sich mit einem Sitzungs-Cookie und einem CSRF-Token an;
App und Skripte verwenden persönliche Zugriffstoken im Header `Authorization: Bearer <token>`.
