# GrocMan – Pflichtenheft Teil 4: REST-API

Zurück zur [Übersicht](Pflichtenheft.md) · Fachregeln: [Teil 1](Pflichtenheft-1-Fachmodell.md)

Die REST-API ist die einzige Schnittstelle zum Backend: Web-Oberfläche, Android-App und Skripte (Claude Code, Wochenplan) benutzen dieselben Endpunkte. Maßgeblich ist die aus dem Code erzeugte OpenAPI-Beschreibung; dieses Dokument legt Konventionen und Umfang fest. Namen einzelner Felder dürfen bei der Umsetzung präzisiert werden, solange Konventionen und Fachregeln eingehalten sind.

## 1. Konventionen (API-C)

- **API-C-1** Basis `/api/v1`, JSON (UTF-8), Feldnamen `camelCase`, Datum `YYYY-MM-DD`, Zeitpunkte ISO 8601 in UTC, Dezimalzahlen als JSON-Zahl mit Punkt.
- **API-C-2** Anmeldung: Sitzungs-Cookie + `X-XSRF-TOKEN` (Web) oder `Authorization: Bearer <Token>` (App, Skripte), siehe Q-SEC-2/3.
- **API-C-3** Ressourcen im Plural, englisch (`/products`, `/stock-entries`). `GET` Liste/Einzel, `POST` anlegen (201 + `Location`), `PUT` vollständig ersetzen, `PATCH` teilweise ändern, `DELETE` löschen (204).
- **API-C-4** Listen: `page`, `size` (Vorgabe 50, höchstens 500), `sort=feld,asc|desc`, Filter als Abfrageparameter; Antwort `{ content, page, size, totalElements }`.
- **API-C-5** Fehler als Problem-Details (RFC 9457) mit stabilem `code` (z. B. `CONVERSION_NOT_FOUND`, `INSUFFICIENT_STOCK`, `REVERSAL_BLOCKED`, `VALIDATION_FAILED`), `detail` in der Sprache aus `Accept-Language` und – bei Prüfungen – `errors[{ field, code, message }]`. Statuscodes: 400 Prüfung, 401, 403, 404, 409 Konflikt (Version, Eindeutigkeit, fachlicher Zustand), 422 fachlich nicht ausführbar.
- **API-C-6** Optimistische Sperre: Ressourcen liefern `version`; `PUT`/`PATCH`/`DELETE` verlangen sie (Feld oder `If-Match`), sonst 409 bei veraltetem Stand.
- **API-C-7** `Idempotency-Key` (UUID) bei allen buchenden `POST`-Aufrufen; Wiederholung liefert das erste Ergebnis (FM-BK-6).
- **API-C-8** Verweise in Antworten enthalten Nummer und Anzeigename (`{ "id": 12, "name": "Kühlschrank" }`), damit Clients keine Zusatzabfragen brauchen. In Anfragen genügt die Nummer; Skript-Endpunkte akzeptieren zusätzlich Namen (API-SCRIPT).
- **API-C-9** Mengen immer als Paar `amount` + `unit` (Nummer oder Kürzel). Bestandsantworten enthalten die Menge in Bestandseinheit und, wenn umrechenbar, in der Einkaufs-/Zweiteinheit.
- **API-C-10** Dateien: `POST /files` (multipart) liefert eine Nummer, `GET /files/{id}` den Inhalt mit Cache-Kopfzeilen.
- **API-C-11** Jeder Endpunkt prüft das nötige Recht (Q-SEC-5); die OpenAPI-Beschreibung nennt es.
- **API-C-12** Dokumentation unter `/swagger-ui`, Beschreibung unter `/v3/api-docs`; der Build legt `openapi.json` ab, aus dem der TypeScript-Client und die Kotlin-DTOs erzeugt werden. Ein Test bricht, wenn die abgelegte Beschreibung nicht zum Code passt.

## 2. Endpunkte

### Anmeldung und Benutzer (API-AUTH)

| Methode und Pfad | Zweck |
|---|---|
| `POST /auth/login`, `POST /auth/logout` | Web-Sitzung |
| `POST /auth/tokens` | App-Anmeldung: Benutzername, Passwort, Gerätename → Token (einmalig sichtbar) |
| `POST /auth/pairing`, `POST /auth/pairing/redeem` | QR-Anmeldung der App (A01.1) |
| `GET /me`, `PATCH /me`, `PUT /me/password` | eigenes Profil, Rechte, Einstellungen |
| `GET/POST/DELETE /me/tokens` | eigene Zugriffstoken |
| `/users`, `/users/{id}/tokens`, `/roles`, `GET /permissions` | Benutzerverwaltung (`USER_ADMIN`) |

### Texte, Einstellungen, Schlüssel (API-BASE)

| Methode und Pfad | Zweck |
|---|---|
| `GET /i18n/languages`, `GET /i18n/{locale}?scope=` | Sprachen und Texte (ohne Anmeldung nur der Bereich der Anmeldeseite) |
| `/i18n/texts` (Liste, `PATCH` mehrere, `POST …/reset`), `POST /i18n/languages`, Export/Import | Textpflege (W25) |
| `GET/PUT /settings`, `POST /settings/mail/test`, `POST /settings/barcode/test` | Einstellungen (W23) |
| `/key-types` (Filter `usage`), `/key-types/{id}/keys`, `GET /booking-types` | Schlüssel und Kennzeichen (W22, FM-K-4); `booking-types` liefert je Buchungstyp Schlüsselart, Pflicht und Schlüssel |
| `/barcode-providers`, `PUT /barcode-providers/order`, `POST /barcode-providers/{id}/test` | Anbieter der Barcode-Suche einschließlich frei konfigurierbarer Dienste (FM-BC-1, FM-BC-6) |

### Stammdaten (API-MD)

| Methode und Pfad | Zweck |
|---|---|
| `/units`, `/unit-conversions` (Filter `productId`, `barcodeId`, `scope`) | Mengeneinheiten, Umrechnungen |
| `GET /unit-conversions/resolve?amount=&from=&to=&productId=&barcode=` | Umrechnung mit Rechenweg (FM-U-3) |
| `/locations`, `PUT /locations/order` | Lagerorte |
| `/container-types`, `PUT /container-types/order` | Behälterarten mit Leergewicht (FM-CT) |
| `/stores`, `PUT /stores/{id}/logo`, `PUT /stores/order` | Einkaufsstätten |
| `/product-groups`, `GET/PUT /product-groups/order?storeId=`, `DELETE` derselben | Produktgruppen und Reihenfolge je Stätte |
| `/states`, `/actions`, `/product-transitions` | Zustände, Aktionen, Zustandswechsel |
| `/products` (Suche `q`, Filter u. a. `keyId`, `kind`), `/products/{id}` | Lebensmittel mit Nährwerten (`nutrition`, FM-NU) und Kennzeichen (`keyIds[]`); `POST` nimmt optional `barcodes[]` und `initialStock[]` (FM-P-6) |
| `GET /products/{id}/nutrition?amount=&unit=` | Nährwerte einer Menge (FM-NU-5) |
| `PATCH /products` | Massenpflege: Liste von `{ id, version, felder… }` in einer Transaktion (FM-P-7) |
| `GET /products/export`, `POST /products/import` (CSV, mit `dryRun`) | W06.5 |
| `/products/{id}/barcodes`, `GET /barcodes/{code}` | Barcodes; der zweite liefert Lebensmittel, Packungsgröße, Bestand |
| `GET /products/{id}/prices?from=&to=&storeId=&unit=`, `POST /products/{id}/prices`, `PATCH`/`DELETE /products/{id}/prices/{priceId}` | Preisverlauf mit Kennzahlen (FM-PR-6); Preis von Hand erfassen, ändern, löschen, als Ausreißer ausschließen (FM-PR-3, FM-PR-4) |
| `GET /barcode-lookup/{code}` | Suche bei externen Diensten (FM-BC), liefert Vorschlag (mit Nährwerten) und Quelle |
| `GET /scan?code=` | löst einen gescannten Code auf: Barcode, `grocman:p:…`, `grcy:p:…` (FM-QR-2, FM-QR-7) → Lebensmittel, ggf. Packungsgröße, Bestandssatz oder Lagerort |
| `GET /products/{id}/qr-code?format=svg\|png` | QR-Code eines Lebensmittels (FM-QR-1) |
| `/label-formats`, `GET /label-formats/{id}/test-page` | Etikettenformate, Testdruck als PDF (FM-QR-5) |
| `POST /labels` | Sammeldruck: `{ formatId, startPosition, items[{ productId, copies }] }` → PDF (FM-QR-4); `?preview=true` liefert die Belegung als JSON für die Vorschau |

### Bestand und Buchungen (API-STOCK)

| Methode und Pfad | Zweck |
|---|---|
| `GET /stock` | Bestandsübersicht je Lebensmittel (Filter nach FM-S-5, `grouped=true|false`) |
| `GET /stock-entries`, `GET /stock-entries/{id}`, `PATCH /stock-entries/{id}` (Notiz, Behälterart, Tara) | Bestandssätze |
| `GET /stock/expiring?days=` | ablaufende und abgelaufene Sätze einzeln (ersetzt `grocy.ps1 -Expiring`) |
| `GET /stock/leftovers` | Resteverwertung (FM-S-6) |
| `GET /stock/summary` | Zähler für die Startseite |
| `POST /stock/purchases` | Einkauf (eine oder mehrere Zeilen) |
| `POST /stock/consumptions`, `POST /stock/spoilages` | Verbrauch, Verderb |
| `POST /stock/openings`, `/stock/transfers`, `/stock/splits`, `/stock/merges`, `/stock/state-changes`, `/stock/corrections` | übrige Buchungstypen |
| `POST /stock/…?preview=true` | liefert den Vorschlag (Satzwahl, Fälligkeit, Ziel) ohne zu buchen |
| `GET /stock-transactions` (Filter nach FM-BK-18), `GET /stock-transactions/{id}`, `GET /stock-transactions/export` | Journal |
| `POST /stock-transactions/{id}/reversal` | Storno (FM-BK-3) |

Jede buchende Antwort enthält den Vorgang mit seinen Zeilen und den neuen Stand der betroffenen Bestandssätze.

### Inventur (API-INV)

| Methode und Pfad | Zweck |
|---|---|
| `GET/POST /inventories`, `GET /inventories/{id}` | Liste, Start (Umfang), Stand mit Zeilen |
| `PUT /inventories/{id}/lines/{lineId}` | Zählen (Ist oder Brutto/Tara, Status) |
| `POST /inventories/{id}/lines` | Fund ergänzen |
| `POST /inventories/{id}/book`, `POST /inventories/{id}/cancel` | Abschluss mit Schlüssel, Abbruch |

### Einkauf (API-SHOP)

| Methode und Pfad | Zweck |
|---|---|
| `/shopping-lists` (Filter `status`), `/shopping-lists/{id}`, `GET /shopping-lists/default`, `POST /shopping-lists/{id}/make-default` | Einkaufszettel, Standardzettel (FM-SH-1), Archiv |
| `/shopping-lists/{id}/items`, `PATCH …/items/{itemId}` | Positionen (Menge, Status, Stätte, Hinweis) |
| `POST …/items/{itemId}/move` | Verschieben zu anderer Stätte, optional Teilmenge |
| `POST /shopping-lists/{id}/fill-from-meal-plan`, `…/fill-below-minimum` | FM-SH-6 bis 8 (mit `preview`) |
| `GET /shopping-lists/{id}/booking-proposal`, `POST /shopping-lists/{id}/book` | Verbuchen (FM-SH-9, FM-SH-10) |
| `GET /shopping-lists/{id}/changes?since=`, `POST /shopping-lists/{id}/operations` | Abgleich der App: Änderungen seit Zeitpunkt abholen, Postausgang als Liste von Operationen einspielen (FM-SH-11) |
| `POST /receipts`, `GET /receipts` (Filter `status`, `storeId`, Zeitraum), `GET`/`PATCH`/`DELETE /receipts/{id}` | Kassenbon erfassen – als Dateien mit den im Gerät erkannten Textstücken (multipart) oder als fertige Zeilen (JSON, API-SCRIPT-5) –, Kopf ändern, Entwurf verwerfen (FM-RC-1 bis FM-RC-4) |
| `POST /receipts/{id}/lines`, `PATCH`/`DELETE …/lines/{lineId}`, `POST …/lines/{lineId}/split` | Zeilen korrigieren, zuordnen (lernt den Alias, FM-RC-6), Entscheidung setzen |
| `GET /receipts/{id}/comparison` | Vergleich mit dem Einkaufszettel in den Gruppen nach FM-RC-8 |
| `GET /receipts/{id}/booking-proposal`, `POST /receipts/{id}/confirm` | Übernehmen: Einkaufsbuchung und Preise in einer Transaktion (FM-RC-9); dieselben Regeln wie `…/book` des Zettels, mit Mengen und Preisen des Bons |
| `/receipt-aliases` (Filter `storeId`, `productId`) | Kassenbon-Aliasse pflegen (FM-RC-6) |

### Rezepte, Wochenplan, Kochen (API-REC)

| Methode und Pfad | Zweck |
|---|---|
| `/recipes` (Suche, `kind`, `category`, `cookable`), `/recipes/{id}` | Rezepte; `POST` nach `schema/recipe.schema.json` (FM-R-11), Antwort nennt offene Zutaten |
| `POST /recipes/{id}/variant`, `POST /recipes/{id}/copy-to-library` | Variante, Planrezept in die Sammlung |
| `GET /recipes/{id}/availability?servings=` | Bedarf und Bestand je Zutat |
| `GET /recipes/{id}/nutrition` | Nährwerte je Portion aus den Zutaten berechnet, mit Anzahl eingerechneter Zutaten (FM-NU-6, Kann) |
| `/categories` | Kategorien |
| `POST /recipe-import/url`, `POST /recipe-import/text` | Import, liefert einen Entwurf (wird nicht gespeichert) |
| `GET /ingredient-mappings/open`, `/ingredient-aliases` (`PUT` je Name: Lebensmittel, Zustand oder „frei“) | offene Zuordnungen, Aliasse (FM-R-5) |
| `GET /meal-plans`, `GET/PUT/DELETE /meal-plans/{weekStart}` | Wochenplan; `PUT` nach `schema/meal-plan.schema.json` (FM-MP-3) |
| `PUT/DELETE /meal-plans/{weekStart}/entries/{date}/{slot}`, `POST /meal-plans/{weekStart}/copy` | Einträge pflegen (W17) |
| `POST /meal-plans/{weekStart}/entries/{date}/{slot}/eaten` | Reste-Mahlzeit gegessen: bucht die Portionen des eingelagerten Gerichts ab (FM-MP-8) |
| `GET /meal-plans/{weekStart}/demand` | Bedarf der Woche, ablaufende Vorräte (FM-MP-4, FM-MP-6) |
| `POST /cooking-sessions`, `GET /cooking-sessions/{id}`, `GET /cooking-sessions?status=ACTIVE` | Kochvorgang starten, Stand |
| `GET /cooking-sessions/{id}/steps/{stepId}/proposal` | Buchungsvorschlag des Schritts (FM-CK-3) |
| `POST /cooking-sessions/{id}/steps/{stepId}/complete`, `…/reopen` | Schritt abschließen (mit bestätigten Zeilen), wieder öffnen |
| `POST /cooking-sessions/{id}/ingredients/{ingredientId}/bookings` | Buchung aus der Zutatenübersicht (FM-CK-4) |
| `GET /cooking-sessions/{id}/finish-proposal`, `POST …/finish`, `POST …/cancel` | Abschluss (FM-CK-8) einschließlich Einlagern des Gerichts (`store: { servings, locationId, dueDate, containerTypeId }`, FM-CK-9) |
| `/recipes/{id}/notes`, `/notes/{id}`, `POST /notes/{id}/reviewed` | Notizen als Text, optional mit befristeter Aufnahme; „geprüft“ löscht die Aufnahme (FM-CK-11) |

### Hinweise, Import, System (API-SYS)

| Methode und Pfad | Zweck |
|---|---|
| `GET /notifications?since=&unread=`, `POST /notifications/{id}/read` | Hinweise für Glocke und App |
| `POST /imports/grocy/preview`, `POST /imports/grocy/run`, ebenso `/imports/cookbook/…`, `GET /imports/runs` | Import (FM-IMP) |
| `GET /system/info` | Version, Datenbank, Zeit |
| `GET /actuator/health` (außerhalb `/api/v1`) | Health-Check |

## 3. Skript-Schnittstelle (API-SCRIPT)

Die bisherigen Abläufe mit Claude Code (Rezepte aus PDF, Wochenplan senden, Einkauf vom Kassenbon, Bestand lesen) bleiben erhalten und laufen künftig gegen GrocMan.

- **API-SCRIPT-1** `scripts/grocman.ps1` ersetzt `cookbook.ps1` und `grocy.ps1` mit den Schaltern `-Recipe <json>`, `-MealPlan <json>`, `-Stock`, `-Expiring -Days n`, `-Leftovers`, `-Products`, `-Purchase <json>`, `-Inventory <json>`, `-ShoppingList`, `-FillShoppingList <weekStart>`, `-Receipt <json>`. Adresse und Token kommen aus `git config grocman.url` / `grocman.token`.
- **API-SCRIPT-2** Für Skripte akzeptieren `POST /stock/purchases` und `POST /stock/corrections` Lebensmittel, Einheit, Lagerort und Einkaufsstätte auch als Namen bzw. Kürzel. Nicht eindeutig auflösbare Namen führen zu 422 mit Kandidatenliste, nie zu einer Buchung auf Verdacht.
- **API-SCRIPT-3** Die JSON-Schemas `schema/recipe.schema.json` und `schema/meal-plan.schema.json` sind abwärtskompatibel zu denen des Cookbook-Repositories (FM-R-11, FM-MP-3); ein Test spielt die Beispiel-Dateien beider Fassungen ein.
- **API-SCRIPT-4** `CLAUDE.md` im Repository beschreibt diese Abläufe neu (Q-DOC-3), einschließlich der Regeln aus dem Cookbook-Repository für den Rezeptimport (Mise en place, Mengenmarken, Umluft), die unverändert gelten.
- **API-SCRIPT-5** Der Ablauf „Einkauf vom Kassenbon“ kann den Bon strukturiert übergeben: `POST /receipts` nimmt statt Dateien die fertigen Zeilen nach `schema/receipt.schema.json` (Einkaufsstätte, Datum, Summe, Zeilen mit Artikeltext, Anzahl, Betrag, optional Lebensmittel als Name oder Barcode). Zuordnung, Vergleich und Übernehmen laufen wie bei einem fotografierten Bon (FM-RC-5 bis FM-RC-10); nicht eindeutig auflösbare Namen bleiben unzugeordnet, statt geraten zu werden (wie API-SCRIPT-2).
