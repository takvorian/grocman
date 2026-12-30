# Recherche: Grocy-API für den Import (M3, FM-IMP-1 bis FM-IMP-3, FM-QR-7)

Stand 30.12.2026. Für alle, die den Import schreiben. Jede Aussage trägt ihre Quelle:

- **[B]**: beobachtet an der Testinstanz `deploy/grocy-test` (Grocy 4.8.0); steht es in den Aufzeichnungen `backend/src/test/resources/importing/grocy/`, ist die Datei genannt.
- **[Q]**: im Quelltext von Grocy gelesen (github.com/grocy/grocy); ohne Angabe Version 4.8.0, Pfade ab der Wurzel des Repositorys.
- **[F]**: Folgerung daraus, keine Aussage von Grocy.

In Tabellen gilt die Quelle in der Überschrift für alle Zeilen, wenn die Zeile keine eigene nennt.

## 0. Das Wichtigste

1. **Der Bestand lässt sich nicht aus dem Journal ableiten.** Schon ein stornierter Einkauf, von dem verbraucht worden war, hinterlässt einen Verbrauch ohne Zugang (4.5). Bestand (`stock`) und Journal (`stock_log`) sind getrennt zu übernehmen.
2. **`stock_id` ist kein Schlüssel.** Mehrere Bestandszeilen können dieselbe haben, und manche Bestandszeile hat eine, die im Journal nie vorkommt (4.1). Schlüssel einer Bestandszeile ist `stock.id`.
3. **Grocy kann negative Bestandsmengen enthalten** (4.4). Die Testinstanz enthält eine.
4. Ein falscher Pfad unter `/api` antwortet mit **200 und leerem Inhalt**, ein falscher Schlüssel mit 401 und leerem Inhalt. „Status 2xx“ beweist also nichts; erst JSON mit `grocy_version` (2.2).
5. **Immer `order=id` senden.** Ohne diese Angabe hängt die Reihenfolge von den Filtern ab (3.2).
6. Mengen und Preise sind je **heutiger Bestandseinheit** des Produkts, auch in alten Journalzeilen; Zeiten sind Ortszeit ohne Zone (3.3, 4.6).
7. Etiketten von Bestandssätzen heißen `grcy:p:<Produkt>:<stock_id>`. GrocMan erkennt heute nur `grcy:p:<Produkt>` (6).

## 1. Version

- Verwendet: Grocy **4.8.0** vom 18.12.2026, `db_version` 261, PHP 8.5.13, SQLite 3.55.0 (`system-info.json`) [B]. Image `lscr.io/linuxserver/grocy:4.8.0`, mit Digest festgelegt.
- Neueste Version ist 4.8.1 vom 20.12.2026 (GitHub, Releases). Ein Image davon wurde nicht gefunden: LinuxServer hat sein Image für veraltet erklärt und nach 4.8.0 eingestellt (README des Images); das README von Grocy 4.8.1 nennt kein Docker-Image mehr. Der Unterschied 4.8.0 → 4.8.1 besteht aus Migrationen, die Trigger für SQLite 3.54.0 und 3.54.1 umordnen, einer neuen Migration 0262 für denselben Zweck und aktualisierten Abhängigkeiten; an API und Daten ändert er nichts [Q, `git diff v4.8.0 v4.8.1`].
- Der Client erfährt die Version mit `GET /api/system/info`: `grocy_version.Version` und `.ReleaseDate`, dazu `db_version` (Nummer der letzten Migration) [B].

| Ab Version | Änderung, die den Import betrifft [Q, `changelog/`, `migrations/`] |
|---|---|
| 3.0.0 (22.12.2020) | Barcodes in eigener Entität `product_barcodes`, `due_type`; `stock` und `stock_log` über `/objects` lesbar; Mengen und Preise je Bestandseinheit |
| 3.1.0 | `should_not_be_frozen` (Migration 0146) |
| 3.2.0 | `treat_opened_as_out_of_stock` (0161) |
| 3.3.0 | `no_own_stock` (0180), `default_consume_location_id` (0187), beide Richtungen jeder Umrechnung gespeichert (0188) |
| 3.3.1 | `move_on_open` (0190) |
| **4.0.0** (29.7.2023) | **Zahlen als JSON-Zahlen, vorher als Zeichenketten**; `products.qu_factor_purchase_to_stock` entfällt zugunsten von Umrechnungen; neu `qu_id_consume` (0210), `auto_reprint_stock_label` (0212), `quick_open_amount` (0214), `qu_id_price` (0219), `active` an Lagerorten, Einkaufsstätten, Einheiten und Gruppen (0218); leere Texte kommen als `null` |
| 4.4.0 | `disable_open`, `default_purchase_price_type` (0248), `recipes_pos.round_up` (0249) |
| 4.7.1 | Schlüssel funktioniert auch, wenn Grocy in einem Unterverzeichnis liegt |

Ältere Versionen als 4.8.0 wurden nicht ausgeführt.

## 2. Anmeldung und „Verbindung prüfen“

### 2.1 Schlüssel

- Kopfzeile `GROCY-API-KEY: <Schlüssel>`. Derselbe Name geht als Abfrageparameter [B]; er stünde dann in Protokollen von Proxys, also nicht verwenden [F].
- Der Benutzer legt den Schlüssel in Grocy unter „API-Schlüssel verwalten“ an (`/manageapikeys`); er läuft in der Vorgabe nie ab (`2999-12-31 23:59:59`) und hat die Rechte seines Benutzers [Q, `services/ApiKeyService.php`].
- `/api/objects/…` verlangt nur einen gültigen Schlüssel, `/api/users` das Recht `USERS_READ` [Q, `controllers/Api/`]. Ein Schlüssel eines Benutzers ohne dieses Recht liest also alles außer den Benutzernamen [F, nicht beobachtet].
- Ist in Grocy `DISABLE_AUTH` gesetzt, gilt jeder Schlüssel [Q, `middleware/Auth/`].

### 2.2 Antworten, an denen sich die Fälle unterscheiden

| Fall | Antwort [B] | Datei |
|---|---|---|
| richtig | 200, `application/json`, Objekt mit `grocy_version` | `system-info.json` |
| falscher oder fehlender Schlüssel | **401, `text/html`, leerer Inhalt** | `error-wrong-key.txt` |
| unbekannter Pfad unter `/api` | **200, `text/html`, leerer Inhalt** | – |
| Pfad außerhalb von `/api` | 404 mit HTML-Seite von Grocy; ohne Anmeldung 302 nach `/login` [Q] | – |
| Startadresse `/` | 302 | – |
| unbekannter Datensatz | 404 `{"error_message":"Object not found"}` | `error-unknown-object.json` |
| unbekannte oder nicht freigegebene Entität | 400 `{"error_message":"Entity does not exist or is not exposed"}` | `error-unknown-entity.json` |
| unbekanntes Feld in Filter oder Sortierung | **500** mit `error_message` und `error_details` (Aufrufliste) | – |

- Vorschlag für die Prüfung [F]: `GET <Adresse>/api/system/info`. 200 mit JSON und `grocy_version.Version` → Grocy; 401 → Schlüssel falsch; alles andere → „dort antwortet kein Grocy“. Umleitungen nicht folgen, damit der Schlüssel an keine andere Adresse geht.
- Jede Antwort setzt `Set-Cookie`-Zeilen, die Sitzungs-Cookies löschen; ein Client ohne Cookies ignoriert sie [B].
- Grocy kann in einem Unterverzeichnis liegen (`BASE_PATH`); die eingegebene Adresse ist mit ihrem Pfad zu übernehmen [Q].
- Nach einem Update führt Grocy die Migrationen erst beim Aufruf der Startseite aus [Q, `controllers/SystemController.php`]. Meldet die Instanz eine andere `db_version` als erwartet, einmal die Oberfläche öffnen [F].

## 3. Datensätze lesen

### 3.1 Pfade

`GET /api/objects/{entität}` liefert alle Zeilen als JSON-Liste, `GET /api/objects/{entität}/{id}` eine Zeile. `sessions` und `api_keys` sind gesperrt (400) [B]. Die einzelne Zeile hat immer eine Eigenschaft `userfields`; in Listen gibt es sie nur, wenn der Haushalt für die Entität eigene Felder angelegt hat (`objects-products.json`) [B, Q].

### 3.2 Blättern, Sortieren, Filtern

- `limit`, `offset`, `order=<feld>` oder `<feld>:asc|desc`, `query[]=<feld><operator><wert>` mit `=`, `!=`, `~` (enthält), `!~`, `<`, `>`, `<=`, `>=`, `§` (regulärer Ausdruck); mehrere `query[]` gelten zusammen [Q, `controllers/Api/BaseApiController.php`].
- **Ohne `limit` kommt alles auf einmal**, eine Höchstzahl gibt es nicht [Q]. Hinter dem Ende kommt `[]` (`objects-stock-log-page-behind-the-end.json`), ebenso bei `limit=abc` [B].
- **Ohne `order` ist die Reihenfolge nicht festgelegt.** Beobachtet: `stock` gefiltert nach Produkt 11 kam in der Folge 53, 41 [B].
- Es gibt keine Gesamtzahl in der Antwort.
- **Während Grocy benutzt wird, ist nichts eingefroren**: Jede Anfrage liest für sich. Journalzeilen ändern sich nachträglich (Stornieren, Zusammenführen, Wechsel der Bestandseinheit, Löschen eines Produkts) [Q].
- Vorschlag [F]: `order=id:asc&limit=1000&query[]=id>N` statt `offset`, weil eine gelöschte Zeile sonst eine andere überspringen lässt. Vor und nach dem Lesen `GET /api/system/db-changed-time` abfragen; hat sich der Wert geändert, neu lesen oder warnen. Das Lesen selbst ändert ihn nicht [B; Q, `services/ApiKeyService.php` stellt ihn eigens zurück]. Er hat nur Sekundengenauigkeit.

### 3.3 Darstellung der Werte

| Art | Form in 4.8.0 [B] | Hinweis |
|---|---|---|
| Zahl | JSON-Zahl: `6`, `1.5`, `0.16666666666666666` | Gleitkommawerte mit bis zu 17 Stellen; eine Spalte schickt mal ganze, mal gebrochene Zahlen. Bis 3.3.2 Zeichenketten [Q, `changelog/70_4.0.0_2023-07-29.md`] |
| Ja/Nein | `0` oder `1`, nie `true`/`false` | |
| Datum | `"2035-05-31"` | `"2999-12-31"` heißt „nie“ |
| Zeitpunkt | `"2026-12-30 01:03:33"` | **Ortszeit des Servers ohne Zone**; die Zone nennt `GET /api/system/time` in `timezone` (`system-time.json`). In der doppelten Stunde der Zeitumstellung mehrdeutig [F] |
| leer | `null` | auch leere Zeichenketten werden `null` [Q, `services/DatabaseService.php`] |
| Text | UTF-8, Umlaute als `\u00fc` | mögliche Leerzeichen am Rand: `"Zwiebeln \"rot\" "` |

- Alle Texte gehen beim Schreiben durch HTMLPurifier; spitze Klammern in Namen verschwinden (`Zwiebeln "rot" <mild>` wurde zu `Zwiebeln "rot" ` mit Leerzeichen am Ende) [B].
- `description` von Produkten, Rezepten und Einkaufszetteln ist HTML, darin aber `&` statt `&amp;` [B, `objects-products.json`, Produkt 20].

### 3.4 Verweise

Grocy hat **keine Fremdschlüssel** [Q, `migrations/`]. Verweise auf gelöschte Zeilen kommen vor; in den Aufzeichnungen: Produkt 24 → Gruppe 10; Bestand und Journal von Produkt 21 → Lagerort 8 und Einkaufsstätte 6; Journalzeile 9 → Benutzer 3 [B]. Auch eine benutzte Einheit ließ sich löschen (204) [B]. Wird ein Produkt gelöscht, verschwinden Bestand, Journal, Barcodes und Umrechnungen mit [Q; für das Journal B].

## 4. Bestand und Journal

### 4.1 Was einen Bestandssatz ausmacht

- `stock.id` ist die Nummer der Zeile, `stock_id` eine Kennung aus 13 Hexadezimalziffern (PHP `uniqid`), bei „Etikett je Einheit“ mit `x` davor [B].
- Das Journal verweist mit `stock_id` auf den Satz; nur die Zeilen einer Bearbeitung nennen zusätzlich `stock_row_id` = `stock.id` [B].
- Die Beziehung ist in beiden Richtungen nicht eindeutig:

| Vorgang | Folge für `stock_id` | Quelle |
|---|---|---|
| Teilmenge umlagern | neue Zeile am Ziel mit **derselben** `stock_id` | [B] Produkt 4 |
| Verbrauch stornieren | Teilmenge kommt als zusätzliche Zeile mit **derselben** `stock_id` zurück | [B] Produkt 14 |
| Teilmenge öffnen | der geöffnete Teil behält die `stock_id`, der **ungeöffnete Rest erhält eine neue, die in keiner Journalzeile steht** | [B] Produkte 3, 10, 13, 17 |
| zwei völlig gleiche Einkäufe | Grocy fasst sie zu einer Zeile zusammen und **schreibt die `stock_id` im Journal um** (`CompactStockEntries`, nach Einkauf und Bearbeitung) | [B] Produkt 26, [Q] |
| Produkte zusammenführen | `product_id` und Menge der Journalzeilen werden umgeschrieben, der Preis nicht umgerechnet | [B] Produkt 26, [Q] |

In der Testinstanz haben 4 Kennungen mehrere Bestandszeilen, und 4 von 40 Bestandszeilen haben eine Kennung ohne Journalzeile [B].

### 4.2 Felder von `stock`

| Feld | Typ | Bedeutung, Besonderes [B, `objects-stock.json`] |
|---|---|---|
| `id` | Zahl | Nummer der Zeile |
| `product_id` | Zahl | |
| `amount` | Zahl | je Bestandseinheit, ohne Tara; **kann negativ sein** (4.4) |
| `best_before_date` | Datum | `2999-12-31` = nie. Mit `due_type` 2 ist es das Verbrauchsdatum |
| `purchased_date` | Datum | rückdatierbar |
| `stock_id` | Text | siehe 4.1 |
| `price` | Zahl/`null` | je Bestandseinheit. `null` = unbekannt; `0` kommt ebenfalls ohne Preisangabe vor (4.6) |
| `open` | 0/1 | |
| `opened_date` | Datum/`null` | Tag des Öffnens, ohne Uhrzeit |
| `location_id` | Zahl | kann auf Gelöschtes zeigen |
| `shopping_location_id` | Zahl/`null` | wie oben |
| `note` | Text/`null` | |
| `row_created_timestamp` | Zeitpunkt | Anlage der **Zeile**, nicht der Einkauf |

Ein Einfrierdatum gibt es nicht. Verbrauchte Sätze werden gelöscht, nicht mit Menge 0 behalten [Q, B].

### 4.3 Felder von `stock_log`

| Feld | Typ | Bedeutung, Besonderes [B, `objects-stock-log.json`] |
|---|---|---|
| `id` | Zahl | fortlaufend, Reihenfolge der Buchungen |
| `product_id`, `stock_id`, `location_id`, `shopping_location_id`, `purchased_date`, `best_before_date`, `price`, `note` | wie `stock` | Stand des Satzes bei der Buchung |
| `amount` | Zahl | Vorzeichen je Art, siehe 4.4 |
| `used_date` | Datum/`null` | nur bei Abgängen; Tag der Buchung |
| `spoiled` | 0/1 | 1 nur bei verdorbenem Verbrauch |
| `transaction_type` | Text | die neun Werte aus 4.4 [Q, `services/StockService.php`, Konstanten] |
| `undone`, `undone_timestamp` | 0/1, Zeitpunkt/`null` | storniert, siehe 4.5 |
| `opened_date` | Datum/`null` | gefüllt, sobald der Satz offen war |
| `recipe_id` | Zahl/`null` | Verbrauch durch ein Rezept |
| `correlation_id` | Text/`null` | verbindet die zwei Zeilen einer Umlagerung oder Bearbeitung |
| `transaction_id` | Text | verbindet alle Zeilen eines Vorgangs |
| `stock_row_id` | Zahl/`null` | nur bei `stock-edit-…` |
| `user_id` | Zahl | wer gebucht hat; kann auf einen gelöschten Benutzer zeigen |
| `row_created_timestamp` | Zeitpunkt | **Zeit der Buchung**; Grocy lässt sie nicht wählen |

### 4.4 Was jede Art schreibt

Alle neun Arten kommen in den Aufzeichnungen vor (100 Zeilen).

| `transaction_type` | Zeilen gültig / storniert [B] | Menge | Besonderes |
|---|---|---|---|
| `purchase` | 36 / 1 | positiv | „Etikett je Einheit“: eine Zeile und ein Satz je Einheit, gemeinsame `transaction_id` |
| `consume` | 22 / 3 | negativ | eine Zeile je angebrochenem Satz; `spoiled` = 1 für Verderb: **einen Typ `spoiled` gibt es nicht** |
| `inventory-correction` | 6 / 2 | positiv oder negativ | mehr: neuer Satz mit letztem Preis; weniger: Abgänge wie beim Verbrauch, je Satz eine Zeile |
| `transfer_from`, `transfer_to` | je 6 / 2 | negativ / positiv | Paar mit einer `correlation_id`; alter Ort und alte Fälligkeit / neuer Ort und neue Fälligkeit (Einfrieren, Auftauen) |
| `product-opened` | 5 / 2 | **positiv, ändert den Bestand aber nicht** | `best_before_date` ist die **alte** Fälligkeit; die neue steht in keiner Zeile. „Beim Öffnen umlagern“ ergänzt ein `transfer_…`-Paar in derselben `transaction_id` |
| `stock-edit-old`, `stock-edit-new` | je 2 / 1 | beide positiv: **vorher und nachher, keine Differenz** | Paar mit `correlation_id` und `stock_row_id`; geändert sein können Menge, Fälligkeit, Preis, Ort, Einkaufsstätte, offen, Einkaufsdatum, Notiz |
| `self-production` | 1 / 0 | positiv | Ergebnis eines Rezepts; `note` = Name des Rezepts, Preis = Kosten je Portion; eigene `transaction_id`, also nicht mit dem Verbrauch der Zutaten verbunden. `recipe_id` ist hier `null`. Nicht stornierbar (400 „This booking cannot be undone“) |

**Negative Menge** [B]: Produkt 12 hatte an einem Lagerort 2 geöffnete Flaschen mit derselben `stock_id` wie die Kellerflaschen. 3 weitere wurden dorthin umgelagert, die Umlagerung storniert. Grocy zog die 3 von der falschen Zeile ab: Zeile 18 steht auf −1, eine Zeile mit 3 blieb stehen. Nur die Summe (12) stimmt. Ursache: `UndoBooking` sucht die Zeile allein über `stock_id` und Lagerort [Q].

### 4.5 Stornieren, und ob das Journal genügt

- Eine Stornierung schreibt **keine Gegenbuchung**: Die Zeile bekommt `undone` = 1 und `undone_timestamp`, Paare gemeinsam [B].
- **Bestand allein aus dem Journal: nein.**
  - Je Satz geht es nicht (4.1).
  - Je Produkt stimmte die Summe der gültigen Zeilen (ohne `product-opened`, Bearbeitungen als Differenz) in der Testinstanz für alle Produkte mit dem Bestand überein [B]. Verlassen kann man sich darauf nicht: 5 gekauft, 2 verbraucht, dann der Einkauf storniert. Grocy nimmt das an und löscht den Satz; im Journal bleibt der gültige Verbrauch von −2 bei Bestand 0 [B, in einer weggeworfenen Instanz]. Die Sperre „nachfolgende Buchungen“ greift nur bei Buchungen mit `correlation_id` [Q, `UndoBooking`].
- Weitere Lücken: neue Fälligkeit nach dem Öffnen; neue `stock_id` des Rests; Zusammenfassen gleicher Sätze ohne Zeile; gelöschte Produkte samt Journal [B, Q].

### 4.6 Einheiten und Preise

- Mengen und Preise in `stock` und `stock_log` gelten je **Bestandseinheit, und zwar der heutigen**: Wechselt sie, rechnet ein Trigger alle alten Zeilen um. Produkt 25 (Butter) wurde als 2 Packungen zu 2,50 gekauft und steht nach dem Wechsel als 500 g zu 0,01 im Journal [B].
- In welcher Einheit eingegeben wurde, ist nirgends gespeichert [Q].
- Die Oberfläche rundet den Preis je Bestandseinheit beim Einkauf auf die eingestellten Nachkommastellen (Vorgabe 2) [Q, `public/viewjs/purchase.js`]. **Bei Bestandseinheit Gramm wird daraus leicht 0**; solche Preise sind verloren. Der Fall steht in Journalzeile 4.
- Fehlt einem Produkt jeder Preis, bucht eine Inventur nach oben `0` statt `null` [B, Produkt 20].
- Der Preis eines nachträglich bearbeiteten Einkaufs steht nur in der jüngsten Zeile `stock-edit-new`; Grocys eigener Preisverlauf verwendet sie [Q, Sicht `products_price_history`].
- Tara: In `stock` und `stock_log` steht die Nettomenge, obwohl mit Glas gewogen wurde [B, Produkt 6].

## 5. Übrige Entitäten

`id` und `row_created_timestamp` (Zeit der Anlage) hat jede Entität; sie fehlen in den Tabellen. Namen sind in Grocy eindeutig, aber **mit Unterscheidung von Groß- und Kleinschreibung**: `Keller` und `keller` bestehen nebeneinander, Leerzeichen am Rand bleiben [B]. GrocMan vergleicht strenger.

### 5.1 `quantity_units` → `unit` [B]

| Feld | Typ | Bedeutung, Besonderes |
|---|---|---|
| `name` | Text | |
| `name_plural` | Text/`null` | kann fehlen (Einheit 14); in GrocMan Pflicht |
| `plural_forms` | Text/`null` | nur für Sprachen mit mehreren Mehrzahlformen; keine Entsprechung |
| `description` | Text/`null` | |
| `active` | 0/1 | |

Abkürzung, Art (Gewicht, Volumen, Anzahl, Packung) und Nachkommastellen kennt Grocy nicht. In einer deutschen Instanz sind „Stück“ (id 2) und „Packung“ (id 3) schon vorhanden.

### 5.2 `quantity_unit_conversions` → `unit_conversion` [B]

| Feld | Typ | Bedeutung, Besonderes |
|---|---|---|
| `from_qu_id`, `to_qu_id` | Zahl | |
| `factor` | Zahl | 1 `from` = `factor` `to` |
| `product_id` | Zahl/`null` | `null` = für alle |

- **Jede Umrechnung steht zweimal da**, die Gegenrichtung als gerundeter Kehrwert (0,16666666666666666 zu 6). GrocMan speichert ein Paar einmal.
- Weicht beim Anlegen eines Produkts die Einkaufs-, Verbrauchs- oder Preiseinheit ab und fehlt eine Umrechnung, erzeugt Grocy **selbst eine 1:1** (Umrechnungen 9/10: 1 Packung = 1 Liter; 17/18: **1 Milliliter = 1 Flasche**, was offenkundig falsch ist). Von einer gewollten ist sie nicht zu unterscheiden.
- `quantity_unit_conversions_resolved` liefert je Produkt alle ableitbaren Faktoren (alle mit `id` −1); nützlich zum Vergleichen, nicht zum Übernehmen.

### 5.3 `locations`, `shopping_locations`, `product_groups` [B]

| Entität | Felder außer `name`, `description`, `active` | Besonderes |
|---|---|---|
| `locations` → `location` | `is_freezer` 0/1 | kein Merkmal „Kühlung“ |
| `shopping_locations` → `store` | keine | kein Logo, keine Farbe |
| `product_groups` → `product_group` | keine | keine Reihenfolge |

### 5.4 `products` → `product` [B für Typ und Werte, Q für Vorgaben (`migrations/`)]

| Feld | Werte, Vorgabe | Entsprechung in GrocMan |
|---|---|---|
| `name` | eindeutig | Name |
| `description` | HTML/`null` | Beschreibung (reiner Text) |
| `product_group_id` | Zahl/`null`, evtl. gelöscht | Warengruppe |
| `active` | 0/1 | aktiv; ein inaktives Produkt kann Bestand haben (24) |
| `location_id` | Pflicht | Standardlagerort |
| `default_consume_location_id` | Zahl/`null` | Verbrauchsort |
| `move_on_open` | 0/1 | Umlagern beim Öffnen |
| `shopping_location_id` | Zahl/`null` | Standard-Einkaufsstätte |
| `qu_id_stock` | Pflicht | Bestandseinheit |
| `qu_id_purchase` | Pflicht | Einkaufseinheit |
| `qu_id_consume` | Vorgabe Bestandseinheit | Verbrauchseinheit |
| `qu_id_price` | Vorgabe Einkaufseinheit | **keine** |
| `min_stock_amount` | Zahl, Vorgabe 0 = keiner | Mindestbestand |
| `cumulate_min_stock_amount_of_sub_products` | 0/1 | **keine**; GrocMan zählt Unterprodukte immer mit |
| `treat_opened_as_out_of_stock` | 0/1, **Vorgabe 1** | „Geöffnetes zählt als fehlend“ (dort Vorgabe nein) |
| `due_type` | 1 = Mindesthaltbarkeit, 2 = Verbrauchsdatum | Fälligkeitsart |
| `default_best_before_days` | Tage; 0 = heute bzw. keine Angabe; **−1 = nie** | Tage bis fällig / „läuft nie ab“ |
| `default_best_before_days_after_open` | Tage; 0 = keine Regel | Tage nach Öffnen |
| `default_best_before_days_after_freezing` | Tage; 0 = keine Regel; **−1 = nie** | Tage nach Einfrieren; −1 **keine** |
| `default_best_before_days_after_thawing` | Tage; 0 | Tage nach Auftauen |
| `should_not_be_frozen` | 0/1 | nicht einfrierbar (umgekehrt) |
| `enable_tare_weight_handling`, `tare_weight` | 0/1, Zahl | Tara; Gewicht nur gültig, wenn der Schalter 1 ist |
| `parent_product_id` | Zahl/`null` | übergeordnetes Lebensmittel (auch in Grocy nur eine Ebene) |
| `no_own_stock` | 0/1 | **keine** (nur Oberbegriff, Einkauf wird abgelehnt) |
| `calories` | Zahl/`null` je Bestandseinheit | Brennwert; Einheit laut `ENERGY_UNIT` in `system-config.json` (kcal oder kJ) |
| `not_check_stock_fulfillment_for_recipes` | 0/1 | „in Rezepten prüfen“ (umgekehrt) |
| `quick_consume_amount` | Zahl, Vorgabe 1 | Schnellverbrauch |
| `quick_open_amount` | Zahl, Vorgabe 1 | **keine** |
| `picture_file_name` | Text/`null` | Bild (Abschnitt 6) |
| `disable_open` | 0/1 | **keine** |
| `hide_on_stock_overview` | 0/1 | **keine** (nicht dasselbe wie „Bestand nicht geführt“) |
| `default_purchase_price_type` | 1, 2, 3 | **keine** (Vorgabe des Eingabefelds) |
| `default_stock_label_type`, `auto_reprint_stock_label` | 0/1/2, 0/1 | **keine** (Etikettendrucker; laut FM-IMP-3 ins Protokoll) |
| `userfields` | Objekt, nur mit eigenen Feldern | keine (laut FM-IMP-3 nicht Teil) |

### 5.5 `product_barcodes` → `product_barcode` [B]

| Feld | Typ | Bedeutung, Besonderes |
|---|---|---|
| `product_id` | Zahl | |
| `barcode` | Text | **eindeutig als Text**; beliebiger Inhalt, auch `MARKT-Zwiebel 1`. `2000000000091` und `02000000000091` bestehen nebeneinander, für GrocMan sind sie gleich |
| `qu_id` | Zahl | Vorgabe Bestandseinheit |
| `amount` | Zahl/`null` | Inhalt in `qu_id`; oft leer |
| `shopping_location_id` | Zahl/`null` | |
| `last_price` | Zahl/`null` | siehe unten |
| `note` | Text/`null` | |

`last_price` schreibt nur die Einkaufsseite: den Inhalt des Preisfelds, wie eingegeben [Q, `public/viewjs/purchase.js`]. Beim nächsten Einkauf mit dem Barcode liest sie ihn als **Gesamtpreis**. Ob er Einzel- oder Gesamtpreis war, ist nicht gespeichert.

### 5.6 `shopping_lists`, `shopping_list` [B]

| Entität | Felder | Besonderes |
|---|---|---|
| `shopping_lists` | `name`, `description` (HTML/`null`) | Zettel 1 ist immer da; kein Merkmal für Standard oder archiviert |
| `shopping_list` | `shopping_list_id`, `product_id`/`null`, `note`/`null`, `amount`, `qu_id`/`null`, `done` 0/1 | ohne Produkt ist `note` der Text |

**`amount` steht in der Bestandseinheit**, `qu_id` ist nur die Anzeige: 2000 mit Einheit „Packung“ bedeutet 2 Packungen Mehl (Zeile 2) [B; Q, `public/viewjs/components/productamountpicker.js`].

### 5.7 Rezepte, Wochenplan, Benutzer (optional) [B]

- `recipes`: `name`, `description` (HTML), `base_servings`, `desired_servings`, `product_id` (Ergebnis), `picture_file_name`, `not_check_shoppinglist`, `type`. **Nur `type` = `normal` sind Rezepte**; `mealplan-day`, `mealplan-week` und `mealplan-shadow` legt Grocy für den Wochenplan selbst an, mit Nummern ≤ 0.
- `recipes_pos`: `recipe_id`, `product_id`, `amount` und `qu_id`, `variable_amount` (freier Text statt Menge), `ingredient_group`, `note`, `only_check_single_unit_in_stock`, `not_check_stock_fulfillment`, `price_factor`, `round_up`. `amount` steht wie beim Einkaufszettel in der Bestandseinheit, außer `only_check_single_unit_in_stock` ist 1, dann in `qu_id` [Q, Sicht `recipes_pos_resolved`].
- `recipes_nestings`: `recipe_id` enthält `includes_recipe_id` mit `servings`; auch hier gehören Zeilen mit Nummern ≤ 0 zum Wochenplan.
- `meal_plan`: `day`, `type` (`recipe`, `product`, `note`), dazu `recipe_id` und `recipe_servings`, `product_id`, `product_amount` und `product_qu_id` oder `note`; `done`, `section_id`. Der Abschnitt −1 ohne Namen (`meal_plan_sections`) heißt „ohne Abschnitt“.
- `/api/users`: `id`, `username`, `first_name`, `last_name`, `display_name`, `picture_file_name`, keine Kennwörter. Damit lässt sich `user_id` benennen; gelöschte Benutzer fehlen (`users.json`).

## 6. Dateien und Etiketten

**Produktbild** [B, wenn nichts anderes steht]

- `GET /api/files/productpictures/<Base64 von picture_file_name>`; das Füllzeichen `=` darf roh, als `%3D` oder gar nicht dastehen. Ein Name ohne Base64 gibt 404 „Invalid filename“, eine fehlende Datei 404 „File not found“ (`error-unknown-picture.json`), eine unbekannte Gruppe 404 „Invalid file group“.
- Name in UTF-8, dann normales Base64; „Käse & Brot.png“ ging.
- **Enthält das Base64 einen `/`, ist die Datei nicht lesbar**: 200 mit leerem Inhalt, auch mit `%2F`. Grocys Oberfläche vermeidet das, weil sie Namen nur aus einfachen Zeichen bildet [Q].
- `Content-Type` stammt aus dem Inhalt der Datei [Q, `controllers/Api/FilesApiController.php`]; eine leere Datei kam als 200 mit `application/x-empty`. Der Import muss den Inhalt also selbst prüfen.
- Größe unbegrenzt, das Original wird unverändert gespeichert [Q]. Kleiner bekommt man es mit `?force_serve_as=picture&best_fit_width=…&best_fit_height=…` [Q].

**Etiketten („Grocycode“)** [Q, `helpers/Grocycode.php`]

- Form `grcy:<Art>:<Nummer>[:<Zusatz>]`, Art `p` Produkt, `b` Batterie, `c` Aufgabe, `r` Rezept.
- Produkt: `grcy:p:5`. **Bestandssatz: `grcy:p:5:6b344a55b4a8e`** (Produkt und `stock_id`). Grocy löst beide auf dasselbe Produkt auf [B, `/stock/products/by-barcode/`].
- Gedruckt wird in der Vorgabe **DataMatrix**, wahlweise Code 128 (`GROCYCODE_TYPE` 2D/1D), kein QR-Code [Q].
- Abgleich mit FM-QR-7: `label.domain.LabelCodes` in GrocMan verlangt genau `grcy:p:<Nummer>`; ein Etikett eines Bestandssatzes wird nicht erkannt. Der Scanner im Web liest EAN, Code 128, ITF und QR, **nicht DataMatrix** (`web/src/shared/scan/decoder.ts`).

## 7. Was die API nicht hergibt

- Einheiten: Abkürzung, Art, Nachkommastellen. Lagerorte: Kühlung. Einkaufsstätten: Logo, Farbe. Gruppen: Reihenfolge.
- Buchungen: eingegebene Menge und Einheit, Barcode, Buchungsschlüssel, neue Fälligkeit nach dem Öffnen, Einfrierdatum, wer storniert hat.
- Preise: den auf der Packung gezahlten Preis, wenn je Gramm gerundet wurde.
- Journal gelöschter Produkte. Welche 1:1-Umrechnung gewollt ist.
- Zeitzone je Zeitpunkt: nur die heutige des Servers.

## 8. Dauer und Größe

Gemessen am 30.12.2026 auf dem Entwicklungsrechner (Docker unter Windows, Datenbank im Speicher), 50.000 Zeilen in `stock_log` [B]:

| Abruf | Dauer | Größe |
|---|---|---|
| alles auf einmal | 0,74 bis 0,99 s | 23,6 MB |
| 10.000 Zeilen | 0,13 bis 0,15 s | 4,7 MB |
| 1.000 Zeilen | 0,03 s | 0,47 MB |
| 50 Seiten zu 1.000 nacheinander (`id>N`) | 4,1 s | 23,6 MB |

- Das Journal bestand aus Kopien der aufgezeichneten Zeilen, die direkt in die Datenbank geschrieben wurden, nicht aus 50.000 Buchungen über die API: Ein Trigger rechnet bei jeder neuen Zeile den Durchschnittspreis neu, und schon das direkte Einfügen war mit ihm nach über 3 Minuten nicht fertig. Für das Lesen macht das keinen Unterschied [F].
- Grocy komprimiert nicht (gleiche Größe mit `Accept-Encoding: gzip`) [B].
- PHP darf in diesem Image 128 MB belegen. Ob ein noch viel größeres Journal in einer Antwort daran scheitert, wurde nicht geprüft; seitenweises Lesen vermeidet die Frage. Auf einem kleinen Heimserver dauert es länger, wie viel, ist unbekannt.

## 9. Offene Fragen und Vorschläge

Nichts davon ist entschieden.

| Nr. | Frage | Vorschlag |
|---|---|---|
| 1 | Bestand und Journal widersprechen sich möglicherweise (4.5). Wie hängen sie in GrocMan zusammen? | Bestand nur aus `stock`, wie FM-IMP-3 es sagt. Das Journal als Verlauf, der den Bestand nicht verändert, mit eigenen, geschlossenen Sätzen; keine Zuordnung zu offenen Sätzen vortäuschen. Abweichungen je Produkt ins Protokoll |
| 2 | Bestandszeilen mit negativer Menge (4.4) | Zeilen gleicher `stock_id` eines Produkts verrechnen, wenn die Summe positiv ist; sonst nicht übernehmen. Beides als Hinweis in der Vorschau |
| 3 | Schlüssel in `import_mapping` für Bestand | `stock.id`, nicht `stock_id`. `stock.id` ändert sich, wenn Grocy Sätze teilt oder zusammenfasst; ein zweiter Import des Bestands sollte ihn deshalb ersetzen, nicht ergänzen. Zu entscheiden: was mit inzwischen in GrocMan Gebuchtem geschieht |
| 4 | Stornierte Buchungen (`undone` = 1): FM-IMP-3 schweigt | weglassen und zählen |
| 5 | `self-production`: fehlt in FM-IMP-3 | `PRODUCE` |
| 6 | FM-IMP-3 nennt einen Typ `spoiled` | gemeint sein kann nur `consume` mit `spoiled` = 1 → `SPOIL`; Text berichtigen |
| 7 | `stock-edit` → `INVENTORY`: Menge ist vorher/nachher, oft ändert sich nur Preis oder Ort | ein Vorgang je Paar mit der Differenz; ohne Änderung von Menge oder Datum weglassen und zählen |
| 8 | Preiseinträge bei bearbeiteten Einkäufen | wie Grocy den Preis der jüngsten gültigen `stock-edit-new` verwenden; stornierte Einkäufe ohne Preiseintrag |
| 9 | Preis `0` (gerundet oder unbekannt) | als „kein Preis“ übernehmen und zählen. Wirklich Geschenktes verliert so die 0 |
| 10 | Art und Abkürzung neuer Einheiten | Vorschau fragt ab; Vorschlag: Art aus der Umrechnung zu einer bekannten Einheit, sonst Packung; Abkürzung = Name; fehlende Mehrzahl = Name |
| 11 | Selbst erzeugte 1:1-Umrechnungen (5.2) | zwischen verschiedenen Einheiten mit Faktor 1 in der Vorschau zur Prüfung zeigen, zwischen Maßeinheit und Packung nicht vorausgewählt |
| 12 | Doppelte Richtung | je Paar die Richtung mit Faktor ≥ 1 übernehmen |
| 13 | `last_price` des Barcodes: Einzel- oder Gesamtpreis (5.5) | nicht übernehmen; GrocMan leitet ihn ohnehin aus Einkäufen ab (D62) |
| 14 | Barcodes, die GrocMan ablehnt oder für gleich hält (D40) | den ersten nach `id` übernehmen, die anderen ins Protokoll |
| 15 | Barcode ohne `amount` | Barcode ohne Inhalt übernehmen, keine Umrechnung |
| 16 | Namen, die für GrocMan gleich sind (`Keller`, `keller`) | in der Vorschau zusammenlegen oder umbenennen lassen; Vorgabe: Stammdaten zusammenlegen, Produkte mit Zusatz „(2)“ |
| 17 | Verweise auf Gelöschtes | Gruppe und Einkaufsstätte leer; fehlender Lagerort eines Bestands: Standardlagerort des Produkts; fehlende Einheit: Produkt nicht übernehmen, Hinweis |
| 18 | „Nie“: `2999-12-31`, −1 | wie D35: kein Datum; `default_best_before_days` = −1 → „läuft nie ab“. Nach dem Einfrieren −1 hat keine Entsprechung: leer lassen, Hinweis |
| 19 | 0 bei Tagen | nach Öffnen, Einfrieren, Auftauen: leer. `default_best_before_days` = 0 ebenfalls leer (in Grocy zugleich „heute“ und „nicht gepflegt“) |
| 20 | `no_own_stock`, `disable_open`, `cumulate_…`, `hide_on_stock_overview`, `quick_open_amount`, `qu_id_price` | entfallen, im Protokoll je Feld gezählt; mit `no_own_stock` nicht „Bestand nicht geführt“ setzen |
| 21 | `treat_opened_as_out_of_stock` ist in Grocy meist nur wegen der Vorgabe 1 | übernehmen, wie es ist, sonst ändern sich die Mindestbestands-Meldungen; in der Vorschau sagen |
| 22 | Kalorien in kJ (`ENERGY_UNIT`) | umrechnen wie bei Etiketten; `0` übernehmen, `null` leer |
| 23 | Beschreibungen in HTML | in reinen Text wandeln (Absätze und Listen als Zeilen) |
| 24 | Zeitzone der Zeitpunkte | `timezone` aus `/system/time`; in der doppelten Stunde die frühere |
| 25 | Benutzer der Buchungen | Vorschau ordnet Grocy-Benutzer GrocMan-Benutzern zu; ohne Zuordnung leer |
| 26 | Einkaufszettel: Menge in Bestandseinheit | in `qu_id` umrechnen, wenn ein Weg besteht, sonst in der Bestandseinheit. Zettel 1 wird nicht von selbst Standard: abfragen |
| 27 | Etiketten von Bestandssätzen und DataMatrix (FM-QR-7) | `LabelCodes` um den Zusatz erweitern und das Produkt auflösen. DataMatrix im Scanner ist eine eigene Entscheidung: ohne sie sind Grocys normale Etiketten mit GrocMan im Web nicht lesbar |
| 28 | Älteste unterstützte Version | 4.0.0; ältere mit klarer Meldung ablehnen, statt Zeichenketten als Zahlen zu lesen |
| 29 | Bilder über 10 MiB oder unlesbar | Produkt ohne Bild, Hinweis |
