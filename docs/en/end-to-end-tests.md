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
packages of `e2e/` and the browser if they are missing, starts the stack `deploy/docker-compose.e2e.yml`, waits until
all of it is healthy, runs the tests, removes the stack and ends with the exit code of the tests. Every start is a fresh
installation: the database lives in memory. The stack has its own project, containers (`grocman-e2e-…`) and ports, so it
can run beside the test stack. Only one run at a time is possible on a machine; the container `grocman-e2e-lock`, which
is never started, marks it. After a run that was killed, call `--stop` once.

| Call | Effect |
|---|---|
| `sh scripts/e2e.sh grocman:mine` | Tests another image (also with `GROCMAN_E2E_IMAGE`) |
| `sh scripts/e2e.sh --keep` | Leaves the stack running, and uses one that is running already |
| `sh scripts/e2e.sh --stop` | Removes a stack that was kept or left behind, and the mark of a killed run; not while another run is active |
| `sh scripts/e2e.sh -- signIn --workers 1` | Passes everything after `--` to `playwright test` |

`GROCMAN_E2E_HTTP_PORT` changes the port of the application (default 18090), `GROCMAN_E2E_MAIL_PORT` that of the mails
(default 18091); both are open on this machine only. Lint, types and licences are checked without a stack by
`npm run check` in `e2e/`.

## No request and no mail to the internet

Application, database, stand-ins and mail catcher are in a Docker network without a way out (`internal`); only the
container `grocman-e2e-gateway` publishes ports, and passes connections on to the application and to the interface of
the mail catcher. Barcodes are looked up at a stand-in in the same network:
`grocman-e2e-product-service`, an nginx that answers with the files of `e2e/product-service/`. Before all flows
`e2e/tests/barcodeServices.setup.ts` deactivates the shipped services, enters the stand-in as an administrator would and
checks that no other service is active. No test may activate a shipped service.

The stand-in knows the 13-digit barcodes that begin with `21` (lentils with a picture) or `22` (oat drink); every other
barcode is unknown to it. `lentilsOfService()`, `oatDrinkOfService()` and `barcodeUnknownToService()` in
`e2e/support/productService.ts` give a barcode of its own to every test, and what the stand-in says about it.
`docker logs grocman-e2e-product-service` lists what it was asked.

The import reads from a second stand-in, `grocman-e2e-grocy` (`e2e/grocy/`, a small server on Node without packages),
never from a real Grocy. It answers with the recordings of a real one that the backend's tests use
(`backend/src/test/resources/importing/grocy/`, mounted read-only): every recorded table with filter, order and limit,
the picture, and Grocy's answers to a wrong key or an unknown table. A request it was not made for is answered with 501.
`npm run check` compares it with the recordings, without a stack. The address chooses the household:

| Address | Household |
|---|---|
| `http://grocy:8080` | The recorded one |
| `http://grocy:8080/households/<mark>` | The recorded one and a few records of the test's own, whose names end with its mark |
| `http://grocy:8080/households/<mark>/later` | The same after changes in Grocy: a product renamed, one new, one gone, stock changed, and the files of all pictures lost |
| `http://grocy:8080/households/<mark>/empty` | The later one with nothing in stock any more, not even the recorded stock |

`e2e/grocy/household.ts` makes the last three in memory. The test's own records include barcodes (one with a character
GrocMan refuses), stock (later one amount is no number) and products with a picture, one of them a picture Grocy does not
have. To GrocMan every household is a Grocy of its own, which is how the flow about another address works. None of them
lets a request go unanswered: GrocMan waits up to 30 seconds for a picture, so only the backend's tests check that; no
recording is ever changed. `docker logs grocman-e2e-grocy` lists what it was asked, never the key. After a change in
`e2e/grocy/` restart the container of a kept stack (`docker restart grocman-e2e-grocy`).

Mails go to the mail catcher `grocman-e2e-mailpit` in the same network (`GROCMAN_SMTP_HOST`); it shows them at
http://127.0.0.1:18091 and passes none on: no server to relay or forward to is configured, a recipient outside
`example.org` is refused, and it neither looks for new versions nor asks a name server.
`e2e/tests/notifications.setup.ts` sets the sender once, which the application needs before it sends anything, and the
time of the daily mail at 23:59, so that during the tests only mails "at once" go out. One round a day is different, the
first after 23:59:00: a mail a test waits for just then has the subject of the daily mail, and the test fails. The
set-up also takes users of killed runs out of the list of recipients; it knows them by user name and address
(`e2e-<mark>@example.org`) and leaves everybody else on it. The stack looks for due mails every 2 seconds instead of
every minute (`GROCMAN_NOTIFICATION_MAIL_INTERVAL`); nothing else differs from an installation.

Notifications are about the stock of all tests, and who gets mails is one list for the whole installation. Tests that
run at the same time, or before on a kept stack, stay apart like this: every user of a test has an address of its own,
the fixture `mailRecipients` adds the users of a test to the list and takes them out at its end, one test at a time,
and a test looks only at mails to its own users that name its own product. All other tests give stock a due date far
away or none, so that it is never reported as expiring. Products with a minimum stock (`bulkEditing`, `languageSwitch`)
are reported as below it by the comparison one minute after the start and then every hour, and stay open: they cause
no mail to a test, but they count at the bell and take places in the lists (the start page shows the 6 newest first,
the bell the 8 newest). `Notifications` therefore opens the whole list of the start page and expects of the bell only
what is certain: at least the own ones unread, fewer once the panel has shown them. Whoever lets stock become due does
it in `withNotificationsAlone` (`e2e/support/exclusive.ts`), from the first booking until all of its own notifications
are settled: those of other tests would otherwise push them out of the bell. An import does the same: six products of
the recorded Grocy have a minimum stock, and some of its stock is due soon or was long ago. The fixture `grocy` therefore
uses up what was imported into the stock and gives the six enough of it, right after each run or at the end of
`settledAfter`, before another test may look at the bell. The time limit of the test does not cut this short: the fixture
waits for it after the test, for at most `SETTLING_MILLISECONDS`.

## Debugging a failure

A failed test leaves a trace, a screenshot and a video in `e2e/test-results/`. The report in `e2e/playwright-report/` shows
them with the failed step:

```sh
cd e2e
npx playwright show-report
```

The log of the containers is not part of the report: when a run fails, the script writes it to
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

After `--keep` with another port, set `GROCMAN_E2E_URL` for these calls, e.g. `http://127.0.0.1:18095`, and
`GROCMAN_E2E_MAIL_URL` for another port of the mails. In CI the report, the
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
| `stock` | Stock booked through the API: `purchase`, `consume`, `spoil` |
| `grocy` | The import from the stand-in through the API: `import(household, situation)`, `settledAfter(household, action)` around several imports of stock, `runs()`, `run(id)`, `messages(id)` |
| `mails` | The mails caught: `mailsTo(user)` with sender, subject and lines; wait for one with `expect.poll` |
| `mailRecipients` | `add(user)` makes users of the test recipients of mails until its end |
| `clock` | Day and time in the time zone of the installation, which the server names: `today()`, `at(instant)` |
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
  It must not be used inside itself, and `masterData.productGroup` uses it already. The time limit of such a test leaves
  room for `PRODUCT_GROUPS_WAIT_MILLISECONDS`.
- Whoever imports does it in `withImportsAlone` (`e2e/support/exclusive.ts`), from saving the address until its last
  import has ended: one import runs at a time, and the address is one setting. Each run is also in
  `withNotificationsAlone` and `withProductGroupsAlone`; `ImportPage` (`e2e/support/importPage.ts`) and the fixture
  `grocy` see to that, always in this order. Such a test calls `leaveTimeForImports` in `test.beforeEach`: it waits at
  most 10 minutes for the imports of others, with `--repeat-each <n>` n times as long, because who waits is not served
  in turn. The waits for the notifications (5 minutes) and the product groups (2 minutes) do not grow: repeat the import
  flows, not the whole suite.
  Expected values, counts and hints come from `Household` (`e2e/support/household.ts`), which reads the recordings, and
  from what GrocMan had before (`grocy.before()`), where the addresses of the earlier runs say which records Grocy no
  longer has. Every hint of a preview and every message of a run is compared with its record and its arguments: one the
  household does not explain fails the test. On a kept stack the recorded records are there already: whoever
  needs new ones takes `Household.of(mark)`.
- The contents of a PDF are read with `readPdf` (`e2e/support/pdf.ts`): pages with their size, texts and drawn shapes with
  their place. `labelSheet.spec.ts` measures size and place of every text and QR code on the sheet against the numbers of
  the format (heights inside a label against the preview), and that labels of one product carry the same code and those of
  another product a different one. It does not decode the codes, nor check the quiet zone, the font or a printout.
- Bookings are made through their dialogs with `BookingDialog` (`e2e/support/booking.ts`: `input`, `effects`,
  `expectChoices`, `book`), usually opened from a line with `StockPage` (`e2e/support/stockPage.ts`), whose
  `expectEntries` names all entries of one product and reads their cells, or under "Bookings" with `BookingPage`.
  Compare what the dialog says it will do before booking. `JournalPage` and `Notifications` do the same for the journal,
  the bell and the start page; `csvRecords` (`e2e/support/csv.ts`) reads an exported file.
- A menu of a table row is opened with `app.chooseRowAction`: when the table's own region scrolls, the menu closes, so the
  helper waits until the scrolling to the button is over. Scrolling the page does not close it.
- Expected numbers, prices and dates come from `numberIn`, `priceIn`, `dateIn` and `dateTimeIn` in
  `e2e/support/formats.ts`, dates in mails from `mailDateIn`, not from `Intl`.
- A scan of the hand scanner is simulated with `scan` (`e2e/support/scanner.ts`); its comment says what that does not
  prove, the timing of a real scanner above all.
- Never wait for a time. Wait for what the user sees (`await expect(…).toBeVisible()`).
- The administrator signs in only in `e2e/tests/administrator.setup.ts`; no test changes this user.
- There are no retries: a test that fails now and then has a defect.
