# Recherche: Grocy-API für den Import (M3, FM-IMP-1 bis FM-IMP-3, FM-QR-7)

Stand 30.12.2026. Für alle, die den Import schreiben. Jede Aussage trägt ihre Quelle:

- **[B]**: beobachtet an der Testinstanz `deploy/grocy-test` (Grocy 4.8.0), auch an Fällen, die danach nur zum Ausprobieren gebucht wurden; steht es in den Aufzeichnungen `backend/src/test/resources/importing/grocy/`, ist die Datei genannt.
- **[Q]**: im Quelltext von Grocy gelesen (github.com/grocy/grocy); ohne Angabe Version 4.8.0, Pfade ab der Wurzel des Repositorys.
- **[F]**: Folgerung daraus, keine Aussage von Grocy.

In Tabellen gilt die Quelle in der Überschrift für alle Zeilen, wenn die Zeile keine eigene nennt.

## 0. Das Wichtigste

1. **Der Bestand lässt sich nicht aus dem Journal ableiten.** Schon ein stornierter Einkauf, von dem verbraucht worden war, hinterlässt einen Verbrauch ohne Zugang (4.5). Bestand (`stock`) und Journal (`stock_log`) sind getrennt zu übernehmen.
2. **`stock_id` ist kein Schlüssel.** Mehrere Bestandszeilen können dieselbe haben, und manche Bestandszeile hat eine, die im Journal nie vorkommt (4.1). Schlüssel einer Bestandszeile ist `stock.id`.
3. **Grocy kann negative Bestandsmengen enthalten** (4.4). Die Testinstanz enthält eine.
4. Ein falscher Pfad unter `/api` antwortet mit **200 und leerem Inhalt**, ein falscher Schlüssel mit 401 und leerem Inhalt. „Status 2xx“ beweist also nichts; erst JSON mit `grocy_version` (2.2).
5. **Immer `order=id` senden.** Ohne diese Angabe hängt die Reihenfolge von den Filtern ab (3.2).
6. **Der Import muss 4.7.1 lesen können.** Die Aufzeichnungen aus 4.8.0 sind dafür eine tragfähige Grundlage: Dieselben Daten ergaben auf 4.7.1 dieselbe Form (1.1).
7. Mengen und Preise sind je **heutiger Bestandseinheit** des Produkts, auch in alten Journalzeilen; Zeiten sind Ortszeit ohne Zone (3.3, 4.6).
8. Etiketten von Bestandssätzen heißen `grcy:p:<Produkt>:<stock_id>`. GrocMan erkennt heute nur `grcy:p:<Produkt>` (6).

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

Ältere Versionen als 4.7.1 wurden nicht ausgeführt.

### 1.1 4.7.1 und 4.8.0 im Vergleich

Zielversion des ersten Imports ist **4.7.1** (04.09.2026, `db_version` 257). **Die Aufzeichnungen aus 4.8.0 sind dafür eine tragfähige Grundlage.**

- Beobachtet [B]: Das Image `lscr.io/linuxserver/grocy:4.7.1` gibt es (Index-Digest `sha256:93975fb6e86b4580ed0306160e604ef32e05779ad4462175bbc28d6da88bef81`). Dieselbe `seed.php` lief darauf ohne Änderung durch und ergab dieselben 34 Produkte, 45 Bestandszeilen und 106 Journalzeilen. In allen 29 JSON-Antworten sind Felder und Typen gleich, ebenso Status und Medientyp aller 31 Antworten. Der Inhalt unterscheidet sich nur in:
  - `system-info.json`: Versionen von Grocy und SQLite, `db_version`;
  - `error-unknown-picture.json`: eine Zeilennummer in der Aufrufliste;
  - den Zeilen, die Grocy selbst für den Wochenplan anlegt (Rezeptnummern ≤ 0): andere Nummern, und in 4.7.1 mehr davon (`recipes_nestings` 14 statt 4, `recipes_pos` 9 statt 7 Zeilen). Die eigenen Rezepte sind gleich.
- Quelltext [Q, `git diff v4.7.1 v4.8.0`]: Die Migrationen 0258 bis 0261 ändern Sichten und Trigger, **keine Spalte**. `BaseApiController`, `FilesApiController`, `SystemApiController` und die Anmeldung sind unverändert.

| Unterschied | Folge für den Import |
|---|---|
| 0259 räumt beim Update einmalig Zeilen auf, deren Produkt oder Rezept es nicht mehr gibt (Bestand, Journal, Barcodes, Umrechnungen, Rezeptzeilen, Wochenplan, Einkaufszettel, eigene Felder) [Q] | In 4.7.1 können solche verwaisten Zeilen **noch vorhanden** sein. Der Import muss sie erkennen, auslassen und zählen, statt zu scheitern [F]. Die Aufzeichnungen enthalten keine |
| **„Produkt kopieren“ scheitert in 4.7.1**, wenn das Produkt für zwei seiner Einheiten (Einkauf, Verbrauch oder Preis gegen Bestand) eine eigene Umrechnung hat, und lässt eine halbe Kopie zurück: `CopyProduct` legt erst das Produkt an, ein Trigger dazu die 1:1-Umrechnungen; das Kopieren der richtigen stößt dann auf „QU conversion already exists“, und nichts wird zurückgenommen. 4.8.0 löscht die 1:1 vorher [Q, `services/StockService.php` beider Versionen, `changelog/84_4.8.0_2026-12-18.md`]. An 4.7.1 beim Review beobachtet: `POST /stock/products/12/copy` → 400, danach gibt es „Kopie von Apfelsaft“ nur mit 1 Kasten = 1 Flasche und 1 Milliliter = 1 Flasche | Ein Bestand aus 4.7.1 kann solche Produkte enthalten, auch nach einem Update: Ihre Umrechnungen sind falsch, die richtigen fehlen. Siehe Frage 11 |
| Verbrauchen und Öffnen prüfen in 4.8.0 nur den eigenen Bestand, in 4.7.1 den einschließlich der Unterprodukte [Q] | keine: In beiden Fällen steht in der Zeile das Produkt, von dem genommen wurde |
| `/stock/volatile`, `/stock/shoppinglist/copy`, `location_id` beim Öffnen [Q] | keine, der Import benutzt sie nicht |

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
| unbekannter Pfad unter `/api`, Schlüssel richtig | **200, `text/html`, leerer Inhalt** | – |
| unbekannter Pfad unter `/api`, Schlüssel falsch oder fehlend | 401, wie oben | – |
| vorhandene Seite außerhalb von `/api` (`/stockoverview`), ohne Anmeldung | 302 nach `/login` | – |
| unbekannter Pfad außerhalb von `/api` (`/foo`), ohne Anmeldung | 404 mit HTML-Seite von Grocy | – |
| Startadresse `/` | 302 | – |
| unbekannter Datensatz | 404 `{"error_message":"Object not found"}` | `error-unknown-object.json` |
| unbekannte oder nicht freigegebene Entität | 400 `{"error_message":"Entity does not exist or is not exposed"}` | `error-unknown-entity.json` |
| unbekanntes Feld in Filter oder Sortierung | **500** mit `error_message` und `error_details` (Aufrufliste) | – |

- Vorschlag für die Prüfung [F]: `GET <Adresse>/api/system/info`, Umleitungen nicht folgen, damit der Schlüssel an keine andere Adresse geht. Was ein Client daraus schließen kann:

| Antwort | Was feststeht | Was die Meldung sagen darf |
|---|---|---|
| 200, JSON mit `grocy_version.Version` | Adresse und Schlüssel stimmen | „Verbunden mit Grocy <Version>“ |
| 401 | nur, dass die Anmeldung abgelehnt wurde. Das kann Grocy sein, aber auch ein Proxy mit eigener Anmeldung davor, und auch der Pfad kann falsch sein: Grocy prüft den Schlüssel vor dem Pfad | „Der Server hat den Zugang abgelehnt. Schlüssel und Adresse prüfen; steht vor Grocy eine eigene Anmeldung, muss sie `/api` durchlassen“ |
| 200 ohne dieses JSON | Dort antwortet etwas, aber nicht diese Schnittstelle. Eine Anmeldeseite eines Proxys sieht genauso aus | „Unter dieser Adresse antwortet kein Grocy“ |
| 3xx | Die Adresse leitet um (http → https, Anmeldung eines Proxys) | „Die Adresse leitet um“, mit Ziel ohne Abfrageteil |
| anderes, keine Verbindung | nichts über den Schlüssel | Status bzw. Netzfehler nennen |

- Ein 401 von Grocy selbst hat leeren Inhalt und löscht mit `Set-Cookie` das Cookie `grocy_session_access_token` [B, 4.7.1]. Das ist ein Indiz für Grocy, kein Beweis: Ein Proxy kann die Zeile entfernen, und in 4.0.0 hieß das Cookie noch `grocy_session` [Q].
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
| Zeitpunkt | `"2026-12-30 01:03:33"` | **Ortszeit des Servers ohne Zone**; die Zone nennt `GET /api/system/time` in `timezone` (`system-time.json`). In der doppelten Stunde der Zeitumstellung mehrdeutig [F]. Zwei Uhren, siehe unten |
| leer | `null` | auch leere Zeichenketten werden `null` [Q, `services/DatabaseService.php`] |
| Text | UTF-8, Umlaute als `\u00fc` | mögliche Leerzeichen am Rand: `"Zwiebeln \"rot\" "` |

- **Zwei Uhren**: Fast alle Zeitpunkte (`row_created_timestamp`, auch die Zeit der Buchung) setzt SQLite mit `datetime('now', 'localtime')`; `undone_timestamp`, `used_date` und `opened_date` setzt PHP [Q]. `GET /api/system/time` nennt beide als `time_local_sqlite3` und `time_local`, dazu `time_utc` und `timezone` (die von PHP). In den Aufzeichnungen sind sie gleich; stehen Betriebssystem und PHP auf verschiedenen Zonen, weichen sie ab. Zu vergleichen ist `time_local_sqlite3` mit `time_local`: Bei mehr als wenigen Sekunden Abstand gilt `timezone` nicht für die Buchungszeiten; deren heutiger Abstand zu UTC ist `time_local_sqlite3` − `time_utc` [F].
- Zahlen sind Gleitkommawerte mit ihren Resten: Von 1 blieben nach Entnahme von 0,99999 als Bestand `9.9999999999545e-06`, also auch **Exponentenschreibweise** [B].
- Alle Texte gehen beim Schreiben durch HTMLPurifier; spitze Klammern in Namen verschwinden (`Zwiebeln "rot" <mild>` wurde zu `Zwiebeln "rot" ` mit Leerzeichen am Ende) [B].
- Längen begrenzt Grocy nicht: Die Spalten sind `TEXT` ohne Höchstlänge, die Eingabefelder der Stammdaten haben kein `maxlength` [Q]; ein Produktname mit 300, ein Lagerortname mit 300, eine Beschreibung mit 20.007 und eine Notiz mit 3.000 Zeichen wurden angenommen [B].
- `description` von Produkten, Rezepten und Einkaufszetteln ist HTML, darin aber `&` statt `&amp;` [B, `objects-products.json`, Produkt 20].

### 3.4 Verweise

Grocy hat **keine Fremdschlüssel** [Q, `migrations/`]. Verweise auf gelöschte Zeilen kommen vor; in den Aufzeichnungen: Produkt 24 → Gruppe 10; Bestand und Journal von Produkt 21 → Lagerort 8 und Einkaufsstätte 6; Journalzeile 9 → Benutzer 3 [B]. Auch eine benutzte Einheit und der Standardlagerort eines Produkts mit Bestand ließen sich löschen (204); Produkt und Bestandszeile zeigen danach beide auf den gelöschten Ort [B]. Wird ein Produkt gelöscht, verschwinden Bestand, Journal, Barcodes und Umrechnungen mit [Q; für das Journal B].

## 4. Bestand und Journal

### 4.1 Was einen Bestandssatz ausmacht

- `stock.id` ist die Nummer der Zeile, `stock_id` eine Kennung aus 13 Hexadezimalziffern (PHP `uniqid`), bei „Etikett je Einheit“ mit `x` davor [B].
- Das Journal verweist mit `stock_id` auf den Satz; nur die Zeilen einer Bearbeitung nennen zusätzlich `stock_row_id` = `stock.id` [B].
- Die Beziehung ist in beiden Richtungen nicht eindeutig:

| Vorgang | Folge für `stock_id` | Quelle |
|---|---|---|
| Teilmenge umlagern | neue Zeile am Ziel mit **derselben** `stock_id` | [B] Produkt 4 |
| Verbrauch stornieren | Teilmenge kommt als zusätzliche Zeile mit **derselben** `stock_id` zurück | [B] Produkt 14 |
| Teilmenge öffnen | der geöffnete Teil behält die `stock_id`, der **ungeöffnete Rest erhält eine neue, die in keiner Journalzeile steht** | [B] Produkte 3, 10, 13, 17, 36 |
| zwei völlig gleiche Einkäufe | Grocy fasst sie zu einer Zeile zusammen und **schreibt die `stock_id` im Journal um** (`CompactStockEntries`, nach Einkauf und Bearbeitung) | [B] Produkt 26, [Q] |
| Produkte zusammenführen | `product_id` und Menge der Journalzeilen werden umgeschrieben, der Preis nicht umgerechnet | [B] Produkt 26, [Q] |

In der Testinstanz haben 4 Kennungen mehrere Bestandszeilen, und 5 von 45 Bestandszeilen haben eine Kennung ohne Journalzeile [B].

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
| `open` | 0/1 | **allein maßgeblich** dafür, ob der Satz offen ist |
| `opened_date` | Datum/`null` | Tag des Öffnens, ohne Uhrzeit. **Kann bei `open` = 0 gefüllt sein** (4.5): nie daraus auf „offen“ schließen |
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

Alle neun Arten kommen in den Aufzeichnungen vor (106 Zeilen).

| `transaction_type` | Zeilen gültig / storniert [B] | Menge | Besonderes |
|---|---|---|---|
| `purchase` | 40 / 1 | positiv | „Etikett je Einheit“: eine Zeile und ein Satz je Einheit, gemeinsame `transaction_id` |
| `consume` | 23 / 3 | negativ | eine Zeile je angebrochenem Satz, bei „Unterprodukte erlauben“ mit `product_id`, Einheit und Preis **des Unterprodukts** (siehe unten); `spoiled` = 1 für Verderb: **einen Typ `spoiled` gibt es nicht** |
| `inventory-correction` | 6 / 2 | positiv oder negativ | mehr: neuer Satz mit letztem Preis; weniger: Abgänge wie beim Verbrauch, je Satz eine Zeile |
| `transfer_from`, `transfer_to` | je 6 / 2 | negativ / positiv | Paar mit einer `correlation_id`; alter Ort und alte Fälligkeit / neuer Ort und neue Fälligkeit (Einfrieren, Auftauen) |
| `product-opened` | 6 / 2 | **positiv, ändert den Bestand aber nicht** | `best_before_date` ist die **alte** Fälligkeit; zur neuen siehe unten |
| `stock-edit-old`, `stock-edit-new` | je 2 / 1 | beide positiv: **vorher und nachher, keine Differenz** | Paar mit `correlation_id` und `stock_row_id`; geändert sein können Menge, Fälligkeit, Preis, Ort, Einkaufsstätte, offen, Einkaufsdatum, Notiz |
| `self-production` | 1 / 0 | positiv | Ergebnis eines Rezepts; `note` = Name des Rezepts, Preis = Kosten je Portion; eigene `transaction_id`, also nicht mit dem Verbrauch der Zutaten verbunden. `recipe_id` ist hier `null`. Nicht stornierbar (400 „This booking cannot be undone“) |

**Neue Fälligkeit nach dem Öffnen**: Die Zeile `product-opened` nennt sie nie. Sie steht

- im Bestand, solange der geöffnete Satz da ist;
- bei „Beim Öffnen umlagern“ im Journal, wenn das Öffnen wirklich umgelagert hat: Es ergänzt dann in derselben `transaction_id` ein `transfer_…`-Paar, und **beide** Zeilen tragen schon die neue Fälligkeit (Zeilen 35/36 und 39/40, Produkt 13) [B];
- in jeder späteren Zeile desselben Satzes, weil jede Buchung den Stand des Satzes abschreibt [Q].

Ohne Umlagern und ohne spätere Buchung eines verbrauchten Satzes gibt es sie nicht (Zeile 105, Produkt 36).

**Unterprodukt genommen** [B]: Verlangt waren 750 g „Linsen“ (34), genommen wurde das zuerst fällige Unterprodukt „Rote Linsen“ (35), das in Beuteln zu 500 g geführt wird. Zeile 103 lautet auf Produkt 35 und −1,5; dass das Oberprodukt verlangt war, steht nirgends. Für den Import ist die Zeile richtig, wie sie ist. Geöffnetes geht vor: Zeile 98 (Käse, 10) nimmt trotz der Erlaubnis vom Oberprodukt selbst, weil dort noch ein Teil offen war (4.5).

**Negative Menge** [B]: Produkt 12 hatte an einem Lagerort 2 geöffnete Flaschen mit derselben `stock_id` wie die Kellerflaschen. 3 weitere wurden dorthin umgelagert, die Umlagerung storniert. Grocy zog die 3 von der falschen Zeile ab: Zeile 18 steht auf −1, eine Zeile mit 3 blieb stehen. Nur die Summe (12) stimmt. Ursache: `UndoBooking` sucht die Zeile allein über `stock_id` und Lagerort [Q].

### 4.5 Stornieren, und ob das Journal genügt

- Eine Stornierung schreibt **keine Gegenbuchung**: Die Zeile bekommt `undone` = 1 und `undone_timestamp`, Paare gemeinsam [B].
- **Bestand allein aus dem Journal: nein.**
  - Je Satz geht es nicht (4.1).
  - Je Produkt stimmte die Summe der gültigen Zeilen (ohne `product-opened`, Bearbeitungen als Differenz) in der Testinstanz für alle Produkte mit dem Bestand überein [B]. Verlassen kann man sich darauf nicht: 5 gekauft, 2 verbraucht, dann der Einkauf storniert. Grocy nimmt das an und löscht den Satz; im Journal bleibt der gültige Verbrauch von −2 bei Bestand 0 [B, in einer weggeworfenen Instanz]. Die Sperre „nachfolgende Buchungen“ greift nur bei Buchungen mit `correlation_id` [Q, `UndoBooking`].
- **Stornieren stellt den alten Zustand nicht immer her** [B, in einer weggeworfenen Instanz, wenn keine Zeile genannt ist; Ursachen Q, `UndoBooking`]:

| Vorgang | Ergebnis |
|---|---|
| 5 gekauft, 2 geöffnet, Einkauf storniert | Die 3 ungeöffneten bleiben im Bestand, unter einer `stock_id` ohne Journalzeile und ohne gültigen Einkauf: **Bestand zu hoch**. Der geöffnete Teil ist weg, seine Zeile `product-opened` gilt weiter |
| ganzen Satz umgelagert, storniert | Der Satz liegt am **Standardlagerort des Produkts**, nicht am Ausgangsort: Die neue Zeile entsteht ohne `location_id`, ein Trigger füllt den Standard ein. Nur eine Teilmenge kommt an den richtigen Ort zurück |
| dasselbe mit geöffnetem Satz | dazu `open` = 0 bei gefülltem `opened_date` |
| Öffnen über zwei Zeilen mit gleicher `stock_id` und gleicher Menge storniert | Nur eine Zeile wird wieder geschlossen, die andere bleibt offen (Zeilen 92 und 93; der Verbrauch in Zeile 98 trifft deshalb Geöffnetes) |
| Bearbeitung storniert, die auch die Einkaufsstätte änderte | Menge, Fälligkeit, Preis, Ort, „offen“, Einkaufsdatum und Notiz kommen zurück, die **neue Einkaufsstätte bleibt** |

- Weitere Lücken: neue Fälligkeit nach dem Öffnen, soweit 4.4 sie nicht nennt; neue `stock_id` des Rests; Zusammenfassen gleicher Sätze ohne Zeile; gelöschte Produkte samt Journal [B, Q].

### 4.6 Einheiten und Preise

- Mengen und Preise in `stock` und `stock_log` gelten je **Bestandseinheit, und zwar der heutigen**: Wechselt sie, rechnet ein Trigger alle alten Zeilen um. Produkt 25 (Butter) wurde als 2 Packungen zu 2,50 gekauft und steht nach dem Wechsel als 500 g zu 0,01 im Journal [B].
- In welcher Einheit eingegeben wurde, ist nirgends gespeichert [Q].
- Die Oberfläche rundet den Preis je Bestandseinheit beim Einkauf auf die eingestellten Nachkommastellen (Vorgabe 2) [Q, `public/viewjs/purchase.js`]. **Bei Bestandseinheit Gramm wird daraus leicht 0**; solche Preise sind verloren. Der Fall steht in Journalzeile 4.
- Fehlt einem Produkt jeder Preis, bucht eine Inventur nach oben `0` statt `null` [B, Produkt 20].
- Eine nachträgliche Preisänderung ändert die Zeile `purchase` nicht; der neue Preis steht nur in `stock-edit-new`.
- **Grocys eigener Preisverlauf ist kein Vorbild** (Sicht `products_price_history`, `GET /stock/products/{id}/price-history`). Er nimmt gültige Zugänge (`purchase`, `inventory-correction`, `self-production`), deren `stock_id` nie bearbeitet wurde, und für jede je bearbeitete `stock_id` stattdessen **genau eine** Zeile: die `stock-edit-new` mit der höchsten Nummer, ohne auf `undone` zu achten. Danach fallen stornierte Zeilen und Preise bis 0 heraus [Q]. Beobachtet [B]:

| Vorgang | Preisverlauf |
|---|---|
| 5 zu 1 gekauft, 2 davon umgelagert, Preis des umgelagerten Teils auf 3 | nur 3; die 5 zu 1 sind verschwunden |
| zweimal 5 zu 1 gekauft (zusammengefasst), einmal auf 2 bearbeitet | vorher zwei Einträge, danach einer |
| 5 zu 1 gekauft, auf 2 bearbeitet, Bearbeitung storniert | **leer**, obwohl der Einkauf zu 1 gilt |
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
- Welche Richtung eingegeben wurde, zeigt meist die Nummer: Den Kehrwert legt ein Trigger unmittelbar danach an, die eingegebene Richtung hat also die **kleinere `id`** (19/20: Flasche → Liter 0,75 eingegeben, Liter → Flasche 1,3333333333333333 errechnet; ebenso bei den selbst erzeugten, 9/10 und 17/18). Grocy verlässt sich beim Kopieren eines Produkts selbst darauf (`MIN(id)`) [Q]. Ausnahme: Wird später die Gegenrichtung bearbeitet, trägt die kleinere Nummer den gerundeten Wert (aus 3 und 0,3333333333333333 wurde nach Eingabe von 0,3 in der Gegenrichtung 3,3333333333333335) [B].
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
| `default_best_before_days_after_open` | Tage; 0 = keine Regel; **gilt auch bei „nie“** (Produkt 36: −1 und 60) | Tage nach Öffnen; bei „läuft nie ab“ abgelehnt (D35) |
| `default_best_before_days_after_freezing` | Tage; **−1 = nie**; 0 = keine Regel nur beim Umlagern in einen Gefrierort. Wird ohne Datum direkt dorthin eingekauft, heißt 0 „heute fällig“ [B] | Tage nach Einfrieren; −1 **keine** |
| `default_best_before_days_after_thawing` | Tage; 0 | Tage nach Auftauen |
| `should_not_be_frozen` | 0/1 | nicht einfrierbar (umgekehrt) |
| `enable_tare_weight_handling`, `tare_weight` | 0/1, Zahl | Tara; Gewicht nur gültig, wenn der Schalter 1 ist |
| `parent_product_id` | Zahl/`null` | übergeordnetes Lebensmittel; **mehrere Ebenen möglich**, siehe unten |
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

**Ebenen**: Grocy sagt, es unterstütze eine Ebene, setzt sie aber nur in einem Fall durch: Ein Produkt, das selbst Unterprodukte hat, bekommt beim Ändern kein übergeordnetes mehr (Trigger `enfore_product_nesting_level`, nur `BEFORE UPDATE`) [Q]. Anlegen prüft nichts, und beim Ändern lässt sich ein Produkt wählen, das selbst ein übergeordnetes hat (204) [B]. In den Aufzeichnungen: Nüsse (31) ← Haselnüsse (32) ← Haselnüsse, gemahlen (33). GrocMan lehnt zwei Ebenen ab (FM-P-2).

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

**Inhalt und Kaufeinheit**: In Grocy hat jeder Barcode seine eigene Einheit, das Produkt eine Einkaufseinheit; beide dürfen verschiedene Packungen meinen. Apfelsaft (12) wird im Kasten gekauft (1 Kasten = 6 Flaschen), Barcode `2000000000060` klebt am Kasten, `2000000000077` an der Flasche (Inhalt 1 Flasche) [B]. GrocMan versteht den Inhalt als „1 Kaufeinheit = Inhalt“ (FM-P-4, D40; `BarcodeConversions`) und legte für den zweiten **„1 Kasten = 1 Flasche“** an; sie ginge für diesen Barcode der richtigen vor (FM-U-3). Ebenso würde aus einem Inhalt von 0,75 l an der Flasche „1 Kasten = 0,75 l“. Wege dazu: Frage 33.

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
- `meal_plan`: `day`, `type` (`recipe`, `product`, `note`), dazu `recipe_id` und `recipe_servings`, `product_id`, `product_amount` und `product_qu_id` oder `note`; `done`, `section_id`.
- `meal_plan_sections`: `name`, `sort_number` (ganze Zahl oder `null`, nach ihr ordnet Grocy die Abschnitte eines Tages) und `time_info` (freier Text oder `null`, im Formular „Zeit“; Grocy zeigt ihn unter dem Namen und wertet ihn nicht aus) [Q]. Immer vorhanden ist der Abschnitt −1 ohne Namen mit `sort_number` −1, „ohne Abschnitt“ [B, `objects-meal-plan-sections.json`]; eigene Abschnitte enthält die Testinstanz nicht.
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
- Buchungen: eingegebene Menge und Einheit, Barcode, Buchungsschlüssel, neue Fälligkeit nach dem Öffnen außer in den Fällen von 4.4, Einfrierdatum, wer storniert hat.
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
- PHP darf in diesem Image je Anfrage 256 MB belegen (`/etc/php85/conf.d/grocy.ini`, bestätigt mit `php-fpm85 -i`) [B]. Ob ein noch viel größeres Journal in einer Antwort daran scheitert, wurde nicht geprüft; seitenweises Lesen vermeidet die Frage. Auf einem kleinen Heimserver dauert es länger, wie viel, ist unbekannt.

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
| 8 | Preiseinträge: Welche Zeilen belegen einen wirklich gezahlten Preis, und was heißt ein bearbeiteter? (4.6) | Nicht Grocys Preisverlauf übernehmen. Beleg ist jede gültige Zeile `purchase` mit Preis > 0, je Zeile ein Eintrag; `inventory-correction` (letzter Preis, nicht gezahlt) und `self-production` (errechnet) keiner, wie FM-PR-2. Eine gültige Bearbeitung, die den Preis ändert, kann eine Berichtigung des Einkaufs sein: Regel unter der Tabelle |
| 9 | Preis `0` (gerundet oder unbekannt) | als „kein Preis“ übernehmen und zählen. Wirklich Geschenktes verliert so die 0 |
| 10 | Art und Abkürzung neuer Einheiten | Vorschau fragt ab; Vorschlag: Art aus der Umrechnung zu einer bekannten Einheit, sonst Packung; Abkürzung = Name; fehlende Mehrzahl = Name |
| 11 | Selbst erzeugte 1:1-Umrechnungen (5.2), auch an halben Kopien aus 4.7.1 (1.1) | Keine 1:1 zwischen zwei verschiedenen Einheiten ist vorausgewählt, gleich welcher Art; die Vorschau zeigt alle, der Benutzer kreuzt an, was gemeint ist. Fehlt dem Produkt danach der Weg von der Einkaufs- zur Bestandseinheit, sagt sie das |
| 12 | Doppelte Richtung, nur eine wird gespeichert | je Paar die Richtung, die ohne Runden in 6 Nachkommastellen passt; passen beide oder keine, die mit der kleineren `id`. „Faktor ≥ 1“ wäre falsch: Bei 19/20 ist 0,75 genau und 1,3333333333333333 gerundet |
| 13 | `last_price` des Barcodes: Einzel- oder Gesamtpreis (5.5) | nicht übernehmen; GrocMan leitet ihn ohnehin aus Einkäufen ab (D62) |
| 14 | Barcodes, die GrocMan ablehnt oder für gleich hält (D40) | den ersten nach `id` übernehmen, die anderen ins Protokoll |
| 15 | Barcode ohne `amount` | Barcode ohne Inhalt übernehmen, keine Umrechnung |
| 16 | Namen, die für GrocMan gleich sind (`Keller`, `keller`) | in der Vorschau zusammenlegen oder umbenennen lassen; Vorgabe: Stammdaten zusammenlegen, Produkte mit Zusatz „(2)“ |
| 17 | Verweise auf Gelöschtes; auch der Standardlagerort des Produkts kann gelöscht sein (3.4) | Gruppe und Einkaufsstätte leer. Lagerort eines Bestands: Standardlagerort des Produkts; gibt es auch den nicht mehr, ein Lagerort, den die Vorschau einmal für alle solchen Fälle abfragt, vorher ist der Import dieser Stufe nicht möglich. Fehlende Einheit: Produkt nicht übernehmen, Hinweis. Verwaiste Zeilen ohne Produkt (1.1): auslassen und zählen |
| 18 | „Nie“: `2999-12-31`, −1 | wie D35: kein Datum; `default_best_before_days` = −1 → „läuft nie ab“. Nach dem Einfrieren −1 hat keine Entsprechung: leer lassen, Hinweis |
| 19 | 0 bei Tagen | nach Öffnen, Einfrieren, Auftauen: leer. `default_best_before_days` = 0 ebenfalls leer (in Grocy zugleich „heute“ und „nicht gepflegt“) |
| 20 | `no_own_stock`, `disable_open`, `cumulate_…`, `hide_on_stock_overview`, `quick_open_amount`, `qu_id_price` | entfallen, im Protokoll je Feld gezählt; mit `no_own_stock` nicht „Bestand nicht geführt“ setzen |
| 21 | `treat_opened_as_out_of_stock` ist in Grocy meist nur wegen der Vorgabe 1 | übernehmen, wie es ist, sonst ändern sich die Mindestbestands-Meldungen; in der Vorschau sagen |
| 22 | Kalorien in kJ (`ENERGY_UNIT`) | umrechnen wie bei Etiketten; `0` übernehmen, `null` leer |
| 23 | Beschreibungen in HTML | in reinen Text wandeln (Absätze und Listen als Zeilen) |
| 24 | Zeitzone der Zeitpunkte, zwei Uhren (3.3) | `timezone` aus `/system/time`, wenn `time_local_sqlite3` und `time_local` höchstens wenige Sekunden auseinanderliegen; sonst in der Vorschau nach der Zone der Buchungszeiten fragen. In der doppelten Stunde die frühere |
| 25 | Benutzer der Buchungen | Vorschau ordnet Grocy-Benutzer GrocMan-Benutzern zu; ohne Zuordnung leer |
| 26 | Einkaufszettel: Menge in Bestandseinheit | in `qu_id` umrechnen, wenn ein Weg besteht, sonst in der Bestandseinheit. Zettel 1 wird nicht von selbst Standard: abfragen |
| 27 | Etiketten von Bestandssätzen und DataMatrix (FM-QR-7) | erledigt: Von Grocy gedruckte Etiketten gibt es im Haushalt des ersten Imports nicht (Auskunft vom 30.12.2026). Mehr als das heutige `grcy:p:<Nummer>` ist nicht nötig |
| 28 | Älteste unterstützte Version | 4.0.0 der Form nach; ausgeführt wurden nur 4.7.1 und 4.8.0. Ältere mit klarer Meldung ablehnen, statt Zeichenketten als Zahlen zu lesen |
| 29 | Bilder über 10 MiB oder unlesbar | Produkt ohne Bild, Hinweis |
| 30 | Zwei Ebenen übergeordneter Produkte (5.4); GrocMan lehnt sie ab (FM-P-2) | das unterste Produkt an das oberste hängen (33 → 31), in der Vorschau nennen. So zählt sein Bestand weiter beim obersten mit, beim mittleren nicht mehr. Ein Kreis: alle ohne übergeordnetes |
| 31 | Genauigkeit: Grocy rechnet mit Gleitkommazahlen, GrocMan nimmt Mengen mit 4, Faktoren mit 6 und Packungspreise mit 4 Nachkommastellen (`DECIMAL(12,4)`) und lehnt mehr ab. 0,00079 je g passt nicht | Der Import rundet selbst, kaufmännisch, und meldet, wenn mehr als ein Rest unter 0,0001 verloren geht. Bestand oder Journalzeile, die auf 0 rundet: auslassen und zählen (ein offener Satz braucht eine Menge > 0). Preiseintrag aus **Menge × Preis** der Zeile, nie aus dem Preis je Gramm: 2.500 g zu 0,00079 → 1,975 für 2.500 g; rundet der Betrag oder der Preis je Einheit auf 0, kein Eintrag. Der Preis am Bestandssatz hat 16 Nachkommastellen und passt |
| 32 | „Nie“ zusammen mit Tagen nach dem Öffnen oder mit datierten Sätzen (Produkt 36: −1 und 60; geöffneter Satz mit Datum, ungeöffneter mit `2036-07-31`). GrocMan lehnt Tage und Fälligkeit bei „läuft nie ab“ ab (D35) | „läuft nie ab“ nur setzen, wenn alle anderen Tage leer sind und kein offener Satz ein Datum hat. Sonst „Tage bis fällig“ leer lassen und die übrigen Tage übernehmen: Ein leeres Datum heißt auch dann „läuft nie ab“, und das Öffnen schlägt weiter 60 Tage vor. In der Vorschau nennen |
| 33 | Barcode an einer anderen Packung als der Kaufeinheit (5.5) | Ungefragt übernehmen, wenn der Inhalt in der Kaufeinheit steht oder genau einer Kaufeinheit nach den übrigen Umrechnungen des Produkts entspricht; ein Inhalt in einer Maßeinheit (500 g je Packung) auch dann, wenn das Produkt sonst keinen Weg von der Kaufeinheit zu ihr hat. Gibt es einen und weicht er ab: in der Vorschau zeigen. Dafür drei Wege, unter der Tabelle |
| 34 | Zweiter Import des Journals: Grocy ändert alte Zeilen (Storno setzt `undone`, ein Einheitenwechsel Menge und Preis, Zusammenfassen `stock_id`, Zusammenführen `product_id`; mit einem Produkt verschwinden seine Zeilen). „Nur Neues“ ließe eine später stornierte Buchung samt Preis weiterzählen | jedes Mal das ganze Journal lesen (50.000 Zeilen unter 1 s) und nach `stock_log.id` abgleichen: jetzt Storniertes samt Preiseintrag entfernen, Geändertes ersetzen, Neues ergänzen; Verschwundenes behalten und nennen. Das geht, weil importierte Vorgänge den Bestand nicht bewegen (Nr. 1). Bei „überspringen“ (FM-IMP-1) wenigstens die Zahl der geänderten Zeilen melden. **Die Nummer gilt nur für dieselbe Datenbank** [F, nicht beobachtet]: Nach dem Einspielen einer Sicherung oder in einer neuen Instanz kann sie eine andere Buchung bezeichnen. Deshalb zuerst einige früher importierte Zeilen, alte und die jüngsten, nach `id` und `row_created_timestamp` vergleichen und bei einer Abweichung abbrechen, ohne etwas zu ändern; eine fehlende Zeile ist noch keine Abweichung (gelöschtes Produkt), fehlen alle, schon |
| 35 | Globale Umrechnungen, die GrocMan mitbringt (kg → g 1.000, l → ml 1.000, EL 15 ml, TL 5 ml, Tasse 250 ml), mit anderem Faktor in Grocy; je Paar gibt es nur eine (FM-U-1) | gleicher Faktor: zuordnen. Anderer: GrocMans Wert bleibt, die Vorschau zeigt beide und lässt den von Grocy wählen. Vergleichen über den Weg, nicht nur das Paar: EL → l 0,02 widerspricht EL → ml 15 ebenso |
| 36 | Längen: GrocMan begrenzt, Grocy nicht (3.3). Namen von Produkten, Orten, Einkaufsstätten, Gruppen und Einheiten 100, Abkürzung 20, Barcode 64, Produktbeschreibung 2.000, übrige Beschreibungen und Notizen 500 Zeichen | Namen nicht still kürzen: in der Vorschau ändern lassen, Vorschlag die ersten 100 Zeichen, eindeutig gemacht. Beschreibungen (nach dem Umwandeln aus HTML) und Notizen kürzen und im Protokoll nennen. Zu lange Barcodes auslassen, Hinweis |

### Zu Frage 8: wann ein bearbeiteter Preis als gezahlter gilt [F]

1. **Erkennen.** Eine gültige Bearbeitung mit geändertem Preis gilt als Berichtigung, wenn sie alles betraf, was von der `stock_id` da war: Die Menge in `stock-edit-old` ist gleich der Summe aller gültigen Zeilen dieser `stock_id` mit **kleinerer `id`**. In der Summe
   - zählt `product-opened` nicht;
   - heben sich die zwei Zeilen einer Umlagerung auf (`transfer_from` ist kein Abgang);
   - zählt eine frühere Bearbeitung mit ihrer Differenz (nachher − vorher);
   - zählen `inventory-correction` nach oben wie nach unten und `consume` mit ihrem Vorzeichen.

   Verglichen wird mit einer kleinen Toleranz (etwa 0,0001) wegen der Gleitkommareste (3.3).
2. **Wirkung.** Der neue Preis gilt für die **früheren** Einkäufe dieser `stock_id`, nicht für spätere, die Grocy erst danach mit ihr zusammengefasst hat. Bei mehreren erkannten Bearbeitungen gilt die jüngste.
3. **Menge des Eintrags.** Zum berichtigten Preis gehört die berichtigte Menge: Menge des Einkaufs plus die Differenzen der Bearbeitungen bis einschließlich dieser. Abgänge und Inventuren ändern sie nicht. Bei mehreren Einkäufen kommt die Differenz zum jüngsten von ihnen; der Preis je Einheit ist für alle derselbe. Bliebe keine Menge über 0, gilt die Menge der Zeile. Betrag = diese Menge × neuer Preis (Frage 31).
4. **Nicht erkannt**: Der Preis des Einkaufs bleibt, mit Hinweis. Erfunden wird nichts.

| Fall | Summe davor = alte Menge | Einträge |
|---|---|---|
| 5 zu 1, Preis auf 2, am selben Tag 5 zu 2 dazugekauft (eine `stock_id`) | 5 = 5 | 5 zu 2 und 5 zu 2 |
| 5 zu 1, Menge auf 3, dann Preis auf 2 | 5 − 2 = 3 | 3 zu 2 |
| 5 zu 1, Inventur auf 8 (zusammengefasst), dann Preis auf 2 | 5 + 3 = 8 | 5 zu 2 |
| 5 zu 1, ganz umgelagert, dann Preis auf 2 | 5 − 5 + 5 = 5 | 5 zu 2 |
| 1 zu 10, in einer Bearbeitung auf 10 zu 1 | 1 = 1 | 10 zu 1, bezahlt 10 |
| 5 zu 1, 2 umgelagert, Preis dieses Teils auf 3 | 5 ≠ 2 | 5 zu 1, Hinweis |
| 5 zu 1, 2 verbraucht, Verbrauch storniert, Preis bearbeitet | 5 ≠ 3 bzw. 2: Der Bestand bleibt in zwei Zeilen | 5 zu 1, Hinweis. **Diese Berichtigung bleibt unerkannt** |

### Zu Frage 33: drei Wege für Barcodes an verschiedenen Packungen

Beispiel Apfelsaft: Bestandseinheit Flasche, Einkaufseinheit Kasten (6 Flaschen), ein Barcode am Kasten, einer an der Flasche. GrocMan kennt je Produkt eine Packungseinheit für alle Barcodes: die Kaufeinheit, wenn sie Anzahl oder Packung ist; ohne Kaufeinheit die Bestandseinheit, aber nur der Art Packung (`BarcodeConversions`). Ein Scan beim Einkauf schlägt eine Kaufeinheit vor, ohne passende Kaufeinheit den Inhalt (`web/src/features/bookings/purchasePackages.ts`). Gelesen im Quelltext von GrocMan, nicht ausprobiert.

| Weg | Was zu tun ist | Folgen |
|---|---|---|
| **1. Barcode ohne Inhalt** | Kaufeinheit Kasten bleibt; der Barcode der Flasche kommt ohne Inhalt | Keine falsche Umrechnung. Der Scan der Flasche schlägt aber 1 Kasten vor; wer es übersieht, bucht 6 Flaschen. Der Inhalt aus Grocy geht verloren (Hinweis) |
| **2a. Keine Kaufeinheit** | Produkt ohne Kaufeinheit; Inhalte in die Bestandseinheit umschreiben: Kasten „6 Flaschen“, Flasche „1 Flasche“. Ohne Umschreiben würde am Kasten „1 Flasche = 1 Kasten“, weil Flasche eine Packung ist | Beide Scans schlagen den richtigen Inhalt vor. „1 Kasten = 6 Flaschen“ bleibt am Produkt. Beim Einkauf ohne Scan ist die Flasche vorgeschlagen statt des Kastens. Ist die Bestandseinheit eine Anzahl oder Maßeinheit, entsteht gar keine Umrechnung am Barcode; der Inhalt bleibt, auch ohne Umschreiben. Steht der Inhalt in einem Maß (0,75 l) und die Bestandseinheit ist eine Packung, entsteht „1 Flasche = 0,75 l“, was stimmt; am Kasten (4,5 l) entstünde „1 Flasche = 4,5 l“, also auch dort in Flaschen umschreiben |
| **2b. Flasche als Kaufeinheit** | Kaufeinheit ändern; Kasten umschreiben wie bei 2a, sonst „1 Flasche = 1 Kasten“ | Keine falsche Umrechnung, der Scan der Flasche stimmt. Der Scan des **Kastens schlägt aber 1 Flasche vor**, weil die Kaufeinheit dem Inhalt vorgeht |
| **3. Packungseinheit je Barcode** | GrocMan bekommt am Barcode eine eigene Packungseinheit; fehlt sie, gilt die des Produkts | Bildet Grocy genau ab, nichts geht verloren, beide Scans stimmen. Änderung des Modells: FM-P-4, D40, API, Barcode-Dialog, Einkauf und dieser Import |
