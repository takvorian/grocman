# End-to-end tests

English | [Deutsch](../de/end-to-end-tests.md)

The tests in `e2e/` (Playwright, Chromium) use the complete image as a user does, in a real browser. They cover the
main flows; rules and special cases are tested in `backend/` and `web/`.

## Running the tests

From the repository root (Git Bash on Windows); needs Docker with Compose and Node 24:

```sh
(cd web && npm ci && npm run build)
(cd backend && ./gradlew bootJar)
sh scripts/build-image.sh --apk none grocman:local
sh scripts/e2e.sh
```

`scripts/e2e.sh` never builds the image: after a change of the application, build it again. The script installs the
packages of `e2e/` and the browser if they are missing, starts the stack `deploy/docker-compose.e2e.yml`, waits until the
application is healthy, runs the tests, removes the stack and ends with the exit code of the tests. Every start is a
fresh installation: the database lives in memory. The stack has its own project, containers (`grocman-e2e-…`)
and port, so it can run beside the test stack. Only one run at a time is possible on a machine; the
container `grocman-e2e-lock`, which is never started, marks it. After a run that was killed, call `--stop` once.

| Call | Effect |
|---|---|
| `sh scripts/e2e.sh grocman:mine` | Tests another image (also with `GROCMAN_E2E_IMAGE`) |
| `sh scripts/e2e.sh --keep` | Leaves the stack running, and uses one that is running already |
| `sh scripts/e2e.sh --stop` | Removes a stack that was kept or left behind, and the mark of a killed run; not while another run is active |
| `sh scripts/e2e.sh -- signIn --workers 1` | Passes everything after `--` to `playwright test` |

`GROCMAN_E2E_HTTP_PORT` changes the port (default 18090). Lint, types and licences are checked without a stack by
`npm run check` in `e2e/`.

## No request to the internet

Application and database are in a Docker network without a way out; only the container `grocman-e2e-gateway` publishes the
port and passes connections on to the application. Barcodes are looked up at a stand-in in the same network:
`grocman-e2e-product-service`, an nginx that answers with the files of `e2e/product-service/`. Before all flows
`e2e/tests/barcodeServices.setup.ts` deactivates the shipped services, enters the stand-in as an administrator would and
checks that no other service is active. No test may activate a shipped service.

The stand-in knows the 13-digit barcodes that begin with `21` (lentils with a picture) or `22` (oat drink); every other
barcode is unknown to it. `lentilsOfService()`, `oatDrinkOfService()` and `barcodeUnknownToService()` in
`e2e/support/productService.ts` give a barcode of its own to every test, and what the stand-in says about it.
`docker logs grocman-e2e-product-service` lists what it was asked.

## Debugging a failure

A failed test leaves a trace, a screenshot and a video in `e2e/test-results/`. The report in `e2e/playwright-report/` shows
them with the failed step:

```sh
cd e2e
npx playwright show-report
```

The log of the application and the database is not part of the report: when a run fails, the script writes it to
`e2e/test-results/stack.log` after the tests. Both folders belong to the last run; the next one replaces them.

For work on a test, keep the stack and call Playwright directly in `e2e/`:

```sh
sh scripts/e2e.sh --keep
cd e2e
npx playwright test signIn --headed
npx playwright test signIn --debug
npx playwright test --ui
```

Only one run at a time works against a kept stack too: do not start a second `npx playwright test` beside another one.

After `--keep` with another port, set `GROCMAN_E2E_URL` for these calls, e.g. `http://127.0.0.1:18095`. In CI the report, the
traces and `stack.log` of a failed or cancelled run are the artifact `e2e-reports`.

## Adding a flow

One file `e2e/tests/<flow>.spec.ts` per flow; it imports `test` and `expect` from `e2e/support/test.ts`. Files, workers and
reruns need no registration.

| Fixture | Purpose |
|---|---|
| `users` | `signedIn({ permissions, language })` creates a user with a role of its own and signs the page in; `create` and `createNew` for tests of the sign-in |
| `app` | The frame of every page in English: navigation, language, sign-out, and its parts by text key (`field`, `button`, `dialog`, `region`, `tab`, `row`); `app.in('de')` in German |
| `t` | The English text of a key: `t('web.login.submit')`, with placeholders `t('web.home.welcome', [name])` |
| `texts` | The texts of all languages, also the messages of the server (`server.…`) |
| `masterData` | Units, conversions, locations, product groups, stores, products and barcodes, created through the API; `shippedUnit('GRAM')` finds a unit of the installation |
| `administrator` | The API with the administrator's session, to prepare data and to read it back |

- The name of a test starts with its identifiers: `Q-QA-5 W04.4: …`.
- A test creates what it needs under names of its own (`e2e/support/unique.ts`) and does not rely on other tests or on an
  empty database. Data the flow is not about comes from the API: add a method to `e2e/support/masterData.ts` or a new
  fixture to `e2e/support/test.ts`.
- Find elements by role and accessible name, never by CSS class. Names are texts of the application and are given by their
  key. Only what the test enters itself is written out, made unique by `uniqueName` or `uniqueMark`.
- ESLint (`e2e/eslint/no-written-text.js`) refuses written texts where a text of the page is expected, also in arrays,
  concatenations, conditions, `new RegExp` and behind a constant of the same file. It cannot see a text that arrives through
  a parameter, a loop, a property of an object, the result of a function or a constant of another file, nor one compared with
  `toBe` or `toEqual`: reviews have to find those.
- Whoever creates or orders product groups on a page does it in `withProductGroupsAlone` (`e2e/support/exclusive.ts`): an
  order names every group there is, so a group of another test would make the server refuse it.
  It must not be used inside itself, and `masterData.productGroup` uses it already.
- The contents of a PDF are read with `readPdf` (`e2e/support/pdf.ts`): pages with their size, texts and drawn shapes with
  their place. `labelSheet.spec.ts` measures size and place of every text and QR code on the sheet against the numbers of
  the format (heights inside a label against the preview), and that labels of one product carry the same code and those of
  another product a different one. It does not decode the codes, nor check the quiet zone, the font or a printout.
- A menu of a table row is opened with `app.chooseRowAction`: when the table's own region scrolls, the menu closes, so the
  helper waits until the scrolling to the button is over. Scrolling the page does not close it.
- Expected numbers, prices and dates come from `numberIn`, `priceIn` and `dateIn` in `e2e/support/formats.ts`, not from `Intl`.
- Never wait for a time. Wait for what the user sees (`await expect(…).toBeVisible()`).
- The administrator signs in only in `e2e/tests/administrator.setup.ts`; no test changes this user.
- There are no retries: a test that fails now and then has a defect.
