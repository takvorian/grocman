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
Pakete von `e2e/` und den Browser, wenn sie fehlen, startet den Stack `deploy/docker-compose.e2e.yml`, wartet, bis alles
bereit ist, führt die Tests aus, entfernt den Stack und endet mit dem Exit-Code der Tests. Jeder Start ist eine
frische Installation: Die Datenbank liegt im Arbeitsspeicher. Der Stack hat ein eigenes Projekt, eigene Container
(`grocman-e2e-…`) und eigene Ports und kann deshalb neben dem Test-Stack laufen.
Auf einem Rechner ist nur ein Lauf zur selben Zeit möglich; ihn zeigt der Container `grocman-e2e-lock` an, der nie gestartet
wird. Nach einem gewaltsam beendeten Lauf einmal `--stop` aufrufen.

| Aufruf | Wirkung |
|---|---|
| `sh scripts/e2e.sh grocman:mine` | Testet ein anderes Image (auch mit `GROCMAN_E2E_IMAGE`) |
| `sh scripts/e2e.sh --keep` | Lässt den Stack laufen und verwendet einen, der schon läuft |
| `sh scripts/e2e.sh --stop` | Entfernt einen Stack, der behalten wurde oder übrig geblieben ist, und die Marke eines gewaltsam beendeten Laufs; nicht, solange ein anderer Lauf aktiv ist |
| `sh scripts/e2e.sh -- signIn --workers 1` | Gibt alles nach `--` an `playwright test` weiter |

`GROCMAN_E2E_HTTP_PORT` ändert den Port der Anwendung (Standard 18090), `GROCMAN_E2E_MAIL_PORT` den der Mails (Standard
18091); beide sind nur auf diesem Rechner offen. Lint, Typen und Lizenzen prüft `npm run check` in `e2e/` ohne Stack.

## Keine Anfrage und keine Mail ins Internet

Anwendung, Datenbank, Ersatzdienste und Mail-Fänger liegen in einem Docker-Netz ohne Weg nach außen (`internal`); nur der
Container `grocman-e2e-gateway` veröffentlicht Ports und reicht Verbindungen an die Anwendung und an die Oberfläche des
Mail-Fängers weiter. Barcodes werden bei einem Ersatzdienst im selben
Netz gesucht: `grocman-e2e-product-service`, ein nginx, der mit den Dateien aus `e2e/product-service/` antwortet. Vor allen
Abläufen deaktiviert `e2e/tests/barcodeServices.setup.ts` die mitgelieferten Dienste, trägt den Ersatzdienst so ein, wie
es ein Administrator täte, und prüft, dass kein anderer Dienst aktiv ist. Kein Test darf einen mitgelieferten Dienst
aktivieren.

Der Ersatzdienst kennt die 13-stelligen Barcodes, die mit `21` (Linsen mit Bild) oder `22` (Haferdrink) beginnen; jeder
andere Barcode ist ihm unbekannt. `lentilsOfService()`, `oatDrinkOfService()` und `barcodeUnknownToService()` in
`e2e/support/productService.ts` geben jedem Test einen eigenen Barcode und das, was der Ersatzdienst dazu sagt.
`docker logs grocman-e2e-product-service` zeigt, wonach er gefragt wurde.

Der Import liest von einem zweiten Ersatzdienst, `grocman-e2e-grocy` (`e2e/grocy/`, ein kleiner Server auf Node ohne
Pakete), nie von einem echten Grocy. Er antwortet mit den Aufzeichnungen eines echten, die auch die Tests des Backends
verwenden (`backend/src/test/resources/importing/grocy/`, nur lesbar eingehängt): jede aufgezeichnete Tabelle mit Filter,
Reihenfolge und Begrenzung, das Bild und Grocys Antworten auf einen falschen Schlüssel oder eine unbekannte Tabelle. Eine
Anfrage, für die er nicht gemacht ist, beantwortet er mit 501. `npm run check` vergleicht ihn ohne Stack mit den
Aufzeichnungen. Die Adresse wählt den Haushalt:

| Adresse | Haushalt |
|---|---|
| `http://grocy:8080` | Der aufgezeichnete |
| `http://grocy:8080/households/<Marke>` | Der aufgezeichnete und einige eigene Datensätze des Tests, deren Namen mit seiner Marke enden |
| `http://grocy:8080/households/<Marke>/later` | Derselbe nach Änderungen in Grocy: ein Lebensmittel umbenannt, eines neu, eines weg, Bestand geändert, und die Dateien aller Bilder verloren |
| `http://grocy:8080/households/<Marke>/empty` | Der spätere ohne jeden Bestand, auch ohne den aufgezeichneten |

Die drei letzten erzeugt `e2e/grocy/household.ts` im Speicher. Zu den eigenen Datensätzen des Tests gehören Barcodes
(einer mit einem Zeichen, das GrocMan ablehnt), Bestand (eine Menge ist später keine Zahl) und Lebensmittel mit Bild,
darunter eines, dessen Bild Grocy nicht hat. Für GrocMan ist jeder Haushalt ein eigenes Grocy; davon lebt der Ablauf über
eine andere Adresse. Keiner lässt eine Anfrage unbeantwortet: GrocMan wartet bis zu 30 Sekunden auf ein Bild, das prüfen
deshalb nur die Tests des Backends; eine Aufzeichnung wird nie geändert.
`docker logs grocman-e2e-grocy` zeigt, wonach er gefragt wurde, nie den Schlüssel. Nach einer Änderung in `e2e/grocy/` den
Container eines behaltenen Stacks neu starten (`docker restart grocman-e2e-grocy`).

Mails gehen an den Mail-Fänger `grocman-e2e-mailpit` im selben Netz (`GROCMAN_SMTP_HOST`); er zeigt sie unter
http://127.0.0.1:18091 und gibt keine weiter: Es ist kein Server zum Weiterleiten eingetragen, ein Empfänger außerhalb
von `example.org` wird abgelehnt, und er sucht weder nach neuen Versionen noch fragt er einen Namensserver.
`e2e/tests/notifications.setup.ts` setzt einmal den Absender, ohne den die Anwendung nichts sendet, und die Uhrzeit der
täglichen Mail auf 23:59, damit während der Tests nur Mails „sofort“ hinausgehen. Eine Runde am Tag ist anders, die
erste nach 23:59:00: Eine Mail, auf die ein Test gerade dann wartet, hat den Betreff der täglichen Mail, und der Test
schlägt fehl. Die Vorbereitung nimmt auch Benutzer gewaltsam beendeter Läufe aus der Liste der Empfänger; sie erkennt
sie an Benutzername und Adresse (`e2e-<Marke>@example.org`) und lässt alle anderen darin. Der Stack sucht alle 2
Sekunden statt jede Minute nach fälligen Mails (`GROCMAN_NOTIFICATION_MAIL_INTERVAL`); sonst unterscheidet ihn nichts
von einer Installation.

Benachrichtigungen betreffen den Bestand aller Tests, und wer Mails bekommt, ist eine einzige Liste der Installation.
Tests, die gleichzeitig laufen oder vorher auf einem behaltenen Stack liefen, bleiben so getrennt: Jeder Benutzer eines
Tests hat eine eigene Adresse, das Fixture `mailRecipients` trägt die Benutzer eines Tests in die Liste ein und nimmt
sie an seinem Ende heraus, immer nur ein Test zur selben Zeit, und ein Test betrachtet nur Mails an seine Benutzer, die
sein Lebensmittel nennen. Alle anderen Tests geben ihrem Bestand ein weit entferntes Fälligkeitsdatum oder keines,
damit er nie als bald ablaufend gemeldet wird. Lebensmittel mit einem Mindestbestand (`bulkEditing`, `languageSwitch`)
meldet der Abgleich eine Minute nach dem Start und dann jede Stunde als darunter, und das bleibt offen: Mails an einen
Test entstehen daraus keine, aber sie zählen an der Glocke mit und belegen Plätze in den Listen (die Startseite zeigt
zuerst die 6 neuesten, die Glocke die 8 neuesten). `Notifications` öffnet deshalb die ganze Liste der Startseite und
erwartet von der Glocke nur, was sicher ist: mindestens die eigenen als ungelesen, und weniger, sobald ihr geöffnetes
Fenster sie gezeigt hat. Wer Bestand fällig werden lässt, tut es in `withNotificationsAlone`
(`e2e/support/exclusive.ts`), von der ersten Buchung, bis alle eigenen Benachrichtigungen erledigt sind: Sonst
verdrängen die anderer Tests sie an der Glocke. Ein Import tut dasselbe: Sechs Lebensmittel des aufgezeichneten Grocy
haben einen Mindestbestand, und ein Teil seines Bestands ist bald oder war längst fällig. Das Fixture `grocy` verbraucht
deshalb den importierten Bestand und gibt den sechs genug davon, gleich nach jedem Lauf oder am Ende von `settledAfter`,
bevor ein anderer Test auf die Glocke sehen darf. Das Zeitlimit des Tests schneidet das nicht ab: Das Fixture wartet nach
dem Test darauf, höchstens `SETTLING_MILLISECONDS`.

## Einen Fehler untersuchen

Ein fehlgeschlagener Test hinterlässt Trace, Bildschirmfoto und Video in `e2e/test-results/`. Der Bericht in
`e2e/playwright-report/` zeigt sie beim fehlgeschlagenen Schritt:

```sh
cd e2e
npx playwright show-report
```

Das Protokoll der Container gehört nicht zum Bericht: Schlägt ein Lauf fehl, schreibt es das Skript nach den
Tests in `e2e/test-results/stack.log`. Beide Ordner gehören zum letzten Lauf; der nächste ersetzt sie.

Für die Arbeit an einem Test den Stack behalten und Playwright direkt in `e2e/` aufrufen:

```sh
sh scripts/e2e.sh --keep
cd e2e
npx playwright test signIn --headed
npx playwright test signIn --debug
npx playwright test --ui
```

Auch gegen einen behaltenen Stack geht nur ein Lauf zur selben Zeit: kein zweites `npx playwright test` neben einem
anderen starten.

Nach `--keep` mit einem anderen Port für diese Aufrufe `GROCMAN_E2E_URL` setzen, z. B. `http://127.0.0.1:18095`, und
`GROCMAN_E2E_MAIL_URL` für einen anderen Port der Mails. In der CI sind
Bericht, Traces und `stack.log` eines fehlgeschlagenen oder abgebrochenen Laufs das Artefakt `e2e-reports`.

## Einen Ablauf ergänzen

Je Ablauf eine Datei `e2e/tests/<ablauf>.spec.ts`; sie importiert `test` und `expect` aus `e2e/support/test.ts`. Dateien,
Worker und Wiederholungen müssen nirgends eingetragen werden.

| Fixture | Zweck |
|---|---|
| `users` | `signedIn({ permissions, language })` legt einen Benutzer mit eigener Rolle an und meldet die Seite an; `create` und `createNew` für Tests der Anmeldung |
| `app` | Der Rahmen jeder Seite auf Englisch: Navigation, Sprache, Abmelden, und ihre Teile nach Textschlüssel (`field`, `button`, `dialog`, `region`, `tab`, `row`); `app.in('de')` auf Deutsch |
| `t` | Der englische Text eines Schlüssels: `t('web.login.submit')`, mit Platzhaltern `t('web.home.welcome', [name])` |
| `texts` | Die Texte aller Sprachen, auch die Meldungen des Servers (`server.…`) |
| `masterData` | Einheiten, Umrechnungen, Lagerorte, Produktgruppen, Einkaufsstätten, Lebensmittel und Barcodes, über die API angelegt; `shippedUnit('GRAM')` findet eine Einheit der Installation |
| `stock` | Bestand, über die API gebucht: `purchase`, `consume`, `spoil` |
| `grocy` | Der Import vom Ersatzdienst über die API: `import(household, situation)`, `settledAfter(household, action)` um mehrere Importe von Bestand, `runs()`, `run(id)`, `messages(id)` |
| `mails` | Die abgefangenen Mails: `mailsTo(user)` mit Absender, Betreff, Zeilen; auf eine warten mit `expect.poll` |
| `mailRecipients` | `add(user)` macht Benutzer des Tests bis zu seinem Ende zu Empfängern von Mails |
| `clock` | Tag und Uhrzeit in der Zeitzone der Installation, die der Server nennt: `today()`, `at(instant)` |
| `administrator` | Die API mit der Sitzung des Administrators, um Daten vorzubereiten und zurückzulesen |

- Der Name eines Tests beginnt mit seinen Kennungen: `Q-QA-5 W04.4: …`.
- Ein Test legt an, was er braucht, unter eigenen Namen (`e2e/support/unique.ts`) und verlässt sich weder auf andere Tests
  noch auf eine leere Datenbank. Daten, um die es im Ablauf nicht geht, kommen aus der API: eine Methode in
  `e2e/support/masterData.ts` oder ein neues Fixture in `e2e/support/test.ts` ergänzen.
- Elemente über Rolle und zugänglichen Namen finden, nie über CSS-Klassen. Namen sind Texte der Anwendung und werden mit
  ihrem Schlüssel angegeben. Ausgeschrieben wird nur, was der Test selbst eingibt, mit `uniqueName` oder `uniqueMark`
  eindeutig gemacht.
- ESLint (`e2e/eslint/no-written-text.js`) lehnt ausgeschriebene Texte ab, wo ein Text der Seite erwartet wird, auch in
  Arrays, Verkettungen, Bedingungen, `new RegExp` und hinter einer Konstante derselben Datei. Nicht erkennen kann es einen
  Text, der über einen Parameter, eine Schleife, eine Eigenschaft eines Objekts, das Ergebnis einer Funktion oder eine Konstante
  einer anderen Datei kommt, und keinen, der mit `toBe` oder `toEqual` verglichen wird: Die muss das Review finden.
- Wer auf einer Seite Produktgruppen anlegt oder ordnet, tut es in `withProductGroupsAlone` (`e2e/support/exclusive.ts`):
  Eine Reihenfolge nennt alle vorhandenen Gruppen, mit der Gruppe eines anderen Tests würde der Server sie ablehnen.
  Der Aufruf darf nicht in sich selbst stehen, und `masterData.productGroup` verwendet ihn bereits. Das Zeitlimit eines
  solchen Tests lässt Platz für `PRODUCT_GROUPS_WAIT_MILLISECONDS`.
- Wer importiert, tut es in `withImportsAlone` (`e2e/support/exclusive.ts`), vom Speichern der Adresse bis zum Ende
  seines letzten Imports: Es läuft nur ein Import zur selben Zeit, und die Adresse ist eine einzige Einstellung. Jeder
  Lauf steht außerdem in `withNotificationsAlone` und `withProductGroupsAlone`; dafür sorgen `ImportPage`
  (`e2e/support/importPage.ts`) und das Fixture `grocy`, immer in dieser Reihenfolge. Ein solcher Test ruft
  `leaveTimeForImports` in `test.beforeEach` auf: Er wartet höchstens 10 Minuten auf die Importe anderer, mit
  `--repeat-each <n>` n-mal so lange, denn wer wartet, kommt nicht der Reihe nach dran. Die Wartezeiten für die
  Benachrichtigungen (5 Minuten) und die Produktgruppen (2 Minuten) wachsen nicht: die Abläufe des Imports wiederholen,
  nicht die ganze Suite. Erwartete Werte, Zähler und Hinweise kommen aus `Household`
  (`e2e/support/household.ts`), das die Aufzeichnungen liest, und aus dem, was GrocMan vorher hatte
  (`grocy.before()`); welche Datensätze Grocy nicht mehr hat, folgt dabei aus den Adressen der früheren Läufe. Jeder
  Hinweis einer Vorschau und jede Meldung eines Laufs wird mit Datensatz und Argumenten verglichen: Eine, die der
  Haushalt nicht erklärt, lässt den Test scheitern. Auf einem behaltenen Stack sind die aufgezeichneten Datensätze schon da: Wer
  neue braucht, nimmt `Household.of(mark)`.
- Den Inhalt eines PDFs liest `readPdf` (`e2e/support/pdf.ts`): Seiten mit ihrer Größe, Texte und gezeichnete Formen mit
  ihrem Ort. `labelSheet.spec.ts` misst Größe und Ort jedes Textes und QR-Codes auf dem Bogen an den Zahlen des Formats
  (Höhen innerhalb eines Etiketts an der Vorschau) und prüft, dass Etiketten eines Lebensmittels denselben Code tragen und
  die eines anderen einen anderen. Er liest die Codes nicht aus und prüft weder Ruhezone noch Schrift noch einen Ausdruck.
- Gebucht wird in den Dialogen mit `BookingDialog` (`e2e/support/booking.ts`: `input`, `effects`, `expectChoices`,
  `book`), meist aus einer Zeile heraus geöffnet mit `StockPage` (`e2e/support/stockPage.ts`), deren `expectEntries`
  alle Einträge eines Lebensmittels nennt und ihre Zellen liest, oder unter „Buchen“ mit `BookingPage`. Vor dem Buchen
  vergleichen, was der Dialog ankündigt. `JournalPage` und `Notifications` leisten dasselbe für das Journal, die Glocke
  und die Startseite; `csvRecords` (`e2e/support/csv.ts`) liest eine exportierte Datei.
- Das Menü einer Tabellenzeile öffnet `app.chooseRowAction`: Es schließt sich, wenn der eigene Bereich der Tabelle rollt,
  deshalb wartet der Helfer, bis das Rollen zum Knopf vorbei ist. Rollen der Seite schließt es nicht.
- Erwartete Zahlen, Preise und Daten kommen aus `numberIn`, `priceIn`, `dateIn` und `dateTimeIn` in
  `e2e/support/formats.ts`, Daten in Mails aus `mailDateIn`, nicht aus `Intl`.
- Einen Scan des Handscanners ahmt `scan` nach (`e2e/support/scanner.ts`); sein Kommentar sagt, was das nicht beweist,
  vor allem nicht das Timing eines echten Scanners.
- Nie eine Zeit lang warten, sondern auf das, was der Benutzer sieht (`await expect(…).toBeVisible()`).
- Der Administrator meldet sich nur in `e2e/tests/administrator.setup.ts` an; kein Test ändert diesen Benutzer.
- Es gibt keine Wiederholungen: Ein Test, der ab und zu fehlschlägt, hat einen Fehler.
