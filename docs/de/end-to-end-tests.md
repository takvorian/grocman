# Ende-zu-Ende-Tests

[English](../en/end-to-end-tests.md) | Deutsch

Die Tests in `e2e/` (Playwright, Chromium) verwenden das vollständige Image wie ein Benutzer, in einem echten Browser.
Sie decken die Hauptabläufe ab; Regeln und Sonderfälle werden in `backend/` und `web/` getestet.

## Tests ausführen

Im Wurzelverzeichnis des Repositorys (unter Windows in Git Bash); nötig sind Docker mit Compose und Node 24:

```sh
(cd web && npm ci && npm run build)
(cd backend && ./gradlew bootJar)
sh scripts/build-image.sh --apk none grocman:local
sh scripts/e2e.sh
```

`scripts/e2e.sh` baut das Image nie: Nach einer Änderung der Anwendung ist es neu zu bauen. Das Skript installiert die
Pakete von `e2e/` und den Browser, wenn sie fehlen, startet den Stack `deploy/docker-compose.e2e.yml`, wartet, bis die
Anwendung bereit ist, führt die Tests aus, entfernt den Stack und endet mit dem Exit-Code der Tests. Jeder Start ist eine
frische Installation: Die Datenbank liegt im Arbeitsspeicher. Der Stack hat ein eigenes Projekt, eigene Container
(`grocman-e2e-app`, `grocman-e2e-db`) und einen eigenen Port und kann deshalb neben dem Test-Stack laufen.

| Aufruf | Wirkung |
|---|---|
| `sh scripts/e2e.sh grocman:mine` | Testet ein anderes Image (auch mit `GROCMAN_E2E_IMAGE`) |
| `sh scripts/e2e.sh --keep` | Lässt den Stack laufen und verwendet einen, der schon läuft |
| `sh scripts/e2e.sh --stop` | Entfernt einen Stack, der behalten wurde oder übrig geblieben ist |
| `sh scripts/e2e.sh -- signIn --workers 1` | Gibt alles nach `--` an `playwright test` weiter |

`GROCMAN_E2E_HTTP_PORT` ändert den Port (Standard 18090). Lint, Typen und Lizenzen prüft `npm run check` in `e2e/` ohne
Stack.

## Einen Fehler untersuchen

Ein fehlgeschlagener Test hinterlässt Trace, Bildschirmfoto und Video in `e2e/test-results/` und das Protokoll des Stacks
in `e2e/test-results/stack.log`. Der Bericht zeigt sie zusammen:

```sh
cd e2e
npx playwright show-report
```

Für die Arbeit an einem Test den Stack behalten und Playwright direkt in `e2e/` aufrufen:

```sh
sh scripts/e2e.sh --keep
cd e2e
npx playwright test signIn --headed
npx playwright test signIn --debug
npx playwright test --ui
```

Nach `--keep` mit einem anderen Port für diese Aufrufe `GROCMAN_E2E_URL` setzen, z. B. `http://127.0.0.1:18095`. In der CI sind
Bericht und Traces eines fehlgeschlagenen Laufs das Artefakt `e2e-reports`.

## Einen Ablauf ergänzen

Je Ablauf eine Datei `e2e/tests/<ablauf>.spec.ts`; sie importiert `test` und `expect` aus `e2e/support/test.ts`. Dateien,
Worker und Wiederholungen müssen nirgends eingetragen werden.

| Fixture | Zweck |
|---|---|
| `users` | `signedIn({ permissions, language })` legt einen Benutzer mit eigener Rolle an und meldet die Seite an; `create` und `createNew` für Tests der Anmeldung |
| `app` | Der Rahmen jeder Seite auf Englisch: Navigation, Sprache, Abmelden; `app.in('de')` auf Deutsch |
| `t` | Der englische Text eines Schlüssels: `t('web.login.submit')`, mit Platzhaltern `t('web.home.welcome', [name])` |
| `texts` | Die Texte aller Sprachen, auch die Meldungen des Servers (`server.…`) |
| `masterData` | Einheiten, Lagerorte, Produktgruppen, Einkaufsstätten, Lebensmittel und Barcodes, über die API angelegt |
| `administrator` | Die API mit der Sitzung des Administrators, um Daten vorzubereiten und zurückzulesen |

- Der Name eines Tests beginnt mit seinen Kennungen: `Q-QA-5 W04.4: …`.
- Ein Test legt an, was er braucht, unter eigenen Namen (`e2e/support/unique.ts`) und verlässt sich weder auf andere Tests
  noch auf eine leere Datenbank. Daten, um die es im Ablauf nicht geht, kommen aus der API: eine Methode in
  `e2e/support/masterData.ts` oder ein neues Fixture in `e2e/support/test.ts` ergänzen.
- Elemente über Rolle und zugänglichen Namen finden, nie über CSS-Klassen. Namen sind Texte der Anwendung und werden mit
  ihrem Schlüssel angegeben; ESLint lehnt ausgeschriebene ab. Ausgeschrieben wird nur, was der Test selbst eingibt.
- Nie eine Zeit lang warten, sondern auf das, was der Benutzer sieht (`await expect(…).toBeVisible()`).
- Der Administrator meldet sich nur in `e2e/tests/administrator.setup.ts` an; kein Test ändert diesen Benutzer.
- Es gibt keine Wiederholungen: Ein Test, der ab und zu fehlschlägt, hat einen Fehler.
