# Recherche: Barcode-Dienste für M1-B5 (FM-BC-5), Nachprüfung

Stand: 22.12.2026. Alle Angaben stammen, wenn nicht anders vermerkt, aus den in Abschnitt 5 genannten Seiten, gelesen an diesem Tag.
Kennzeichnung:

- **[live]**: eigene Abfrage am 22.12.2026 mit `User-Agent: barcode-api-evaluation/1.0`
- **[18.12.]**: aus der früheren Recherche `Barcode-Dienste.md` im selben Ordner, hier nicht erneut geprüft
- **[Folgerung]**: eigene Einschätzung, keine Aussage des Dienstes. Das gilt auch für alle Aussagen zum Lizenzrecht; sie sind keine Rechtsberatung.

Verhältnis zur Recherche vom 18.12.2026: Dieses Dokument prüft sie nach und ergänzt sie. Berichtigt werden drei Punkte:

1. opengtindb.org nennt sehr wohl eine Lizenz (GNU FDL, auf der Startseite).
2. Die Überschreitung des Limits bei Open Food Facts wird laut Quelltext des Servers mit HTTP 429 beantwortet.
3. USDA FoodData Central wird nicht mehr als eingebauter Anbieter empfohlen.

## 1. Kurzfassung

| Dienst | Schnittstelle | Schlüssel / Registrierung | Limits | Lizenz und Pflichten | Empfehlung |
|---|---|---|---|---|---|
| Open Food Facts | REST/JSON, v3 (aktuell v3.6); v2 veraltet | keiner; eigener User-Agent mit Kontakt | 15 Produktabfragen/min je IP | ODbL 1.0, Inhalte DbCL 1.0, Bilder CC BY-SA 3.0; Quelle, Lizenz und Link nennen | **eingebaut** |
| Open Beauty Facts | wie oben, eigene Adresse | wie oben | nicht eigens genannt; wie oben annehmen | wie oben | **eingebaut** |
| Open Products Facts | wie oben, eigene Adresse | wie oben | wie oben | wie oben | **eingebaut** |
| Open Pet Food Facts | wie oben, eigene Adresse | wie oben | wie oben | wie oben | **eingebaut** (gleiche Klasse, fast kein Aufwand) |
| opengtindb.org | HTTP GET, Textformat `schlüssel=wert` | Kennung je Benutzer: Spende ab 35 € (privat) oder Vertrag | privat 500/Tag „mit einer Abfrageverzögerung“ | GNU FDL je Datensatz | **eingebaut, ab Werk aus**, nur mit eigener Kennung; Erreichbarkeit derzeit zweifelhaft |
| USDA FoodData Central | REST/JSON v1 | kostenloser Schlüssel je Installation | 1.000/h je IP | CC0, Quellenangabe erbeten | frei konfigurierbar (FM-BC-6); fast nur US-Artikel |
| UPCitemdb (FREE) | REST/JSON | keiner | 100/Tag, 6/min je IP | keine Datenlizenz; Bedingungen regeln nur bezahlte Pläne | frei konfigurierbar, auf eigene Verantwortung; schlechte Daten |
| EAN-Search.org | JSON/XML | Token, kostenpflichtig | ab 19 €/Monat für 5.000 | keine Regelung zum Speichern | frei konfigurierbar (nur mit eigenem Abo) |
| Go-UPC | REST/JSON | Schlüssel, kostenpflichtig | ab 74,95/Monat (Währung nicht genannt) | Daten nach Vertragsende löschen | frei konfigurierbar, Löschpflicht beachten |
| Barcode Lookup | REST/JSON v3 | Schlüssel, kostenpflichtig | ab 99 $/Monat; Testkonto | Daten samt Zwischenspeicher nach Vertragsende löschen | frei konfigurierbar, Löschpflicht beachten |
| UPCDatabase.org | REST | Token nach Registrierung | nicht ermittelt | Bedingungen schweigen zur Weiterverwendung | nicht mitliefern |
| eandata.com | Feed nach Freischaltung | Konto mit Freischaltung | „limited basis“ | „not to be reproduced without prior permission“ | nicht nutzbar |
| FatSecret | REST/JSON | Schlüssel; Barcode nur ab „Premier Free“ | – | kostenlos nur US-Daten; Zwischenspeichern höchstens 24 h | nicht nutzbar |
| Nutritionix | REST/JSON | Schlüssel | kein kostenloser Zugang mehr | – | nicht nutzbar |
| Verified by GS1 | Webseite; API nur über GS1-Mitgliedsorganisation | – | 30 Einzelabfragen/24 h | – | nicht nutzbar |
| Wikidata (P3962) | SPARQL/JSON | keiner | nicht ermittelt | CC0 | nicht sinnvoll: nur 3.237 GTIN-Angaben weltweit |
| brocade.io | – | – | – | – | eingestellt |

**Ergebnis:** Kein weiterer Dienst eignet sich als mitgelieferter Anbieter. Die vier Open-…-Facts-Datenbanken lassen sich mit einer, höchstens zwei Abfragen gemeinsam durchsuchen.

## 2. Mitgelieferte Dienste

### 2.1 Open Food Facts

#### Schnittstelle

| Punkt | Stand |
|---|---|
| Version | v3, zuletzt v3.6: „Current — recommended for all new integrations“. v2: „Deprecated — still supported for backward compatibility“. v0/v1: „Legacy — not recommended“ |
| Stabilität | „API v3 is under active development, and the API and corresponding product schema may change frequently.“ Bei brechenden Änderungen steigt die Versionsnummer; für ältere Nummern wird versucht, die alte Form zu liefern |
| Adresse | `https://world.openfoodfacts.org/api/v3.6/product/{barcode}` |
| `fields` | Komma-Liste der gewünschten Felder; ohne Angabe kommt alles |
| `lc`, `cc`, `tags_lc` | Sprache des Benutzers, Land, Sprache der Taxonomie-Namen |
| `product_type` | `food` (Vorgabe des Servers), `beauty`, `petfood`, `product` oder `all` |
| Kompression | gzip wird geliefert [live] |
| Antwortzeit | 0,22–0,34 s je Abfrage [live] |

**Version fest angeben (`v3.6`), nicht nur `v3`.** Am 18.12. lieferte bloßes `/api/v3/` noch die alte Nährwertform, `/api/v3.5/` die neue. Mit v3.6 ist `nutriments` leer, die Werte stehen in `nutrition` [live].

Barcodes normalisiert der Server selbst: bis 7 Ziffern (ohne führende Nullen) werden auf 8, 9 bis 12 Ziffern auf 13 aufgefüllt. Ein UPC-A kann also unverändert gesendet werden. `code` in der Antwort kann deshalb vom gesendeten Barcode abweichen. EAN-8 sind laut FAQ nicht immer eindeutig, weil Märkte sie mehrfach verwenden.

#### Gefunden [live, gekürzt]

`GET https://world.openfoodfacts.org/api/v3.6/product/4000417025005?fields=…&lc=de&cc=de` → HTTP 200

```json
{"code":"4000417025005","errors":[],"status":"success","warnings":[],
 "result":{"id":"product_found","lc_name":"Produkt gefunden","name":"Product found"},
 "product":{
  "code":"4000417025005","product_type":"food","lang":"nl","schema_version":1004,
  "product_name":"RITTER SPORT marsepein","product_name_de":"Marzipan",
  "generic_name_de":"Gefüllte, dunkle Halbbitterschokolade mit Edel-Marzipan (44%)",
  "brands":"Ritter Sport",
  "quantity":"100g","product_quantity":100,"product_quantity_unit":"g",
  "serving_size":"1 Cube (6.52 g)","serving_quantity":6.52,"serving_quantity_unit":"g",
  "categories_tags":["en:snacks","en:sweet-snacks","en:cocoa-and-its-products","en:chocolates","nl:Koeken/Chocolade/Snoep"],
  "categories_tags_de":["Imbiss","Süßer Snack","Kakao und Kakaoprodukte","Schokoladen","nl:Koeken/Chocolade/Snoep"],
  "image_front_url":"https://images.openfoodfacts.org/images/products/400/041/702/5005/front_de.169.400.jpg",
  "nutriments":{},
  "nutrition":{
   "aggregated_set":{"per":"100g","preparation":"as_sold","nutrients":{
     "energy-kcal":{"value":496,"value_computed":491.4,"unit":"kcal","source":"packaging","source_per":"100g","source_index":0},
     "fat":{"value":27,"unit":"g","source":"packaging","source_per":"100g","source_index":0},
     "salt":{"value":0.01,"value_computed":1,"unit":"g","source":"packaging","source_per":"100g","source_index":0},
     "added-sugars":{"value":52.9,"modifier":"~","unit":"g","source":"estimate","source_per":"100g","source_index":1}}},
   "input_sets":[{"per":"100g","per_quantity":100,"per_unit":"g","preparation":"as_sold","source":"packaging","nutrients":{"…":{}}}]}}}
```

#### Nicht gefunden [live]

HTTP **404**:

```json
{"code":"4099512736480","status":"failure","warnings":[],
 "errors":[{"field":{"id":"code","value":"4099512736480"},
            "impact":{"id":"failure","lc_name":"Fehlgeschlagen","name":"Failure"},
            "message":{"id":"product_not_found","lc_name":"","name":""}}],
 "result":{"id":"product_not_found","lc_name":"Produkt nicht gefunden","name":"Product not found"}}
```

#### In einer Schwesterdatenbank vorhanden [live]

Ebenfalls HTTP **404**, aber mit anderem `result.id`; `field.value` nennt die richtige Datenbank:

```json
{"code":"4066447341942","status":"failure",
 "errors":[{"field":{"id":"product_type","value":"beauty"},
            "message":{"id":"product_found_with_a_different_product_type"}}],
 "result":{"id":"product_found_with_a_different_product_type"}}
```

#### Zuordnung der Felder

| Unser Feld | Feld des Dienstes (unter `product`) | Hinweis |
|---|---|---|
| Name | `product_name_de`, sonst `product_name`, sonst `generic_name_de` | leere Zeichenkette wie „fehlt“ behandeln; `product_name` steht in der Hauptsprache `lang`, hier Niederländisch |
| Marke | `brands` | Text, mehrere durch Komma getrennt; bei Coca-Cola stand dort „COCA-COLA SERVICES SA/NV“ |
| Inhalt | `product_quantity` + `product_quantity_unit` | normalisiert auf g/ml („1,25kg“ → 1250 g); ersatzweise `quantity` selbst zerlegen |
| Kategorie | letzter übersetzter Eintrag in `categories_tags_de` (mit `lc=de`) | beobachtete Reihenfolge allgemein → speziell; Einträge mit Sprachvorsatz (`en:`, `nl:`) sind nicht übersetzt |
| Bild | `image_front_url` (400 px), `image_front_small_url` (200 px) | bevorzugt mit `lc=de` die deutsche Vorderseite, sonst andere Sprache |
| Quelle | Produktseite aus Datenbank-Adresse und `code` bilden: `https://world.openfoodfacts.org/product/{code}` | das angeforderte Feld `url` kam in v3.6 nicht zurück |
| Bezugsmenge | `nutrition.aggregated_set.per` | siehe unten |
| Brennwert (kcal) | `…nutrients.energy-kcal.value` | `energy` und `energy-kj` sind kJ |
| Fett | `…nutrients.fat.value` | g |
| davon gesättigte Fettsäuren | `…nutrients.saturated-fat.value` | g |
| Kohlenhydrate | `…nutrients.carbohydrates.value` | g |
| davon Zucker | `…nutrients.sugars.value` | g; nicht `added-sugars` |
| Ballaststoffe | `…nutrients.fiber.value` | g |
| Eiweiß | `…nutrients.proteins.value` | g |
| Salz | `…nutrients.salt.value` | g; `sodium` ist Natrium |

`…` steht für `nutrition.aggregated_set`.

Regeln für die Nährwerte:

- **Quelle prüfen.** Die Reihenfolge ist „manufacturer, packaging, usda, estimate“. Werte mit `source: "estimate"` nicht übernehmen, denn FM-NU-5 verbietet Schätzungen.
- **Nur `value` übernehmen.** `value_computed` ist vom Dienst gerechnet, `modifier` (z. B. `~`) kennzeichnet ungenaue Werte. Im Beispiel widersprechen sich Salz `value` 0,01 und `value_computed` 1.
- **g oder ml.** Laut Beschreibung gilt `per` für `100g`, `100ml` oder `serving`. Bei Coca-Cola (330 ml) stand dennoch `per: "100g"` mit 10,9 g Zucker. Ein zweiter Satz in `input_sets` mit `per: "100ml"` enthielt 10,6 g [live]. Empfehlung [Folgerung]: Ist `product_quantity_unit` = `ml`, zuerst einen Satz aus `input_sets` mit `per: "100ml"` und Quelle `packaging` oder `manufacturer` nehmen; sonst `aggregated_set` als „je 100 ml“ vorschlagen.
- **Weitere Bezugsmengen.** Bei Tierfutter kam `per: "1kg"` vor [live], das die Beschreibung nicht nennt. Unbekannte Werte von `per` führen zu „keine Nährwerte“, nicht zu 100 g.
- **Zubereitung.** Nur `preparation: "as_sold"` übernehmen, nicht `prepared`.
- **Unbekanntes ignorieren.** Neue Felder und Nährstoffe gelten ausdrücklich nicht als brechende Änderung.

#### Bilder

- Wenige Bilder („say up to 10“) sollen direkt vom Server geladen werden, möglichst einzeln: „please avoid fetching full image if it is not needed“. Für uns reicht die 400-px-Fassung.
- Der Bildserver ist eine eigene Adresse: `images.openfoodfacts.org`, bei den Schwesterdiensten `images.openbeautyfacts.org` usw.

#### Nutzungsbedingungen

| Frage | Antwort | Beleg |
|---|---|---|
| Unser Fall erlaubt? | ja | FAQ: „we allow use and reuse of our database, freely and without fee, to everyone and for all uses (including commercial)“ |
| Registrierung? | für Lesen nicht nötig | API: „READ operations … do not require authentication other than the custom User-Agent.“ |
| Anmeldung der Anwendung? | erbeten, nicht erzwungen | API: „Before using the API, please: … Tell us how you'll use it by filling out this short form“ |
| User-Agent | Pflicht | API: „The User-Agent should be in the form of AppName/Version (ContactEmail)“; FAQ: „You must always use a custom User-Agent“ |
| Limit | 15/min je IP für Produktabfragen | API: „15 req/min/IP address for all read product queries“ |
| Bei Überschreitung | Sperre der IP möglich, auf Anfrage aufhebbar | API, Abschnitt „Rate limits“ |
| HTTP-Status | 429 je IP (Quelltext `Display.pm`), 503 beim globalen Limit (API) | der Inhalt kann HTML statt JSON sein |
| Zwischenspeichern | keine Einschränkung gefunden | – |
| Tageslimit | keines genannt; ab einigen hundert Produkten wird der Datenexport empfohlen | API |

Lizenz und Pflichten:

- **Namensnennung**, Nutzungsbedingungen: „have to mention the licence and to attribute the authorship to Open Food Facts with a link to https://openfoodfacts.org, the appropriate local version … or the product page, when the information and data reproduced or re-used pertain to a specific product.“
- **Weitergabe unter gleichen Bedingungen**: „Derivative works must be shared under the same conditions.“ Die FAQ ist strenger formuliert: „If you combine data from Open Food Facts with other databases, then the ODbL requires that the resulting database must be released as open data as well.“
- **Was der Lizenztext dazu sagt**: Die Pflicht zur Weitergabe (ODbL 4.4) gilt für öffentlich genutzte abgeleitete Datenbanken. „Publicly“ meint „Persons other than You or under Your control …“; zur internen Nutzung heißt es: „Use of a Derivative Database internally within an organisation is not to the public“ (4.5 c).
- **Bilder** sind unter CC BY-SA 3.0 und dürfen kopiert und gespeichert werden. Nötig sind Nennung, Link zur Lizenz und Hinweis auf Änderungen. Rechte Dritter (Verpackungsgestaltung, Marken) deckt die Lizenz nicht ab: „Other rights of third parties may apply“.
- Maßgeblich ist die französische Fassung der Bedingungen.

#### Zuverlässigkeit und Tests

- Testserver: `https://world.openfoodfacts.net`, HTTP-Basic `off` / `off`. „While testing your applications, make all API requests to the staging environment.“
- In der Dokumentation genannte Barcodes: `3017620422003` (Nutella), `3274080005003`, `3168930010883`; UPC-A `034000470693`.
- Automatische Tests sollten nur gegen eigene Kopien dieser Antworten laufen, nie gegen den echten Dienst [Folgerung].
- Umfang der deutschen Seite: 445.922 Produkte (Startseite `de.openfoodfacts.org`).

### 2.2 Open Beauty Facts, Open Products Facts, Open Pet Food Facts

| | Adresse | Produkte auf der deutschen Seite | `product_type` |
|---|---|---|---|
| Open Beauty Facts | `https://world.openbeautyfacts.org` | 8.175 | `beauty` |
| Open Products Facts | `https://world.openproductsfacts.org` | 5.063 | `product` |
| Open Pet Food Facts | `https://world.openpetfoodfacts.org` | nicht ermittelt | `petfood` |

- **Gleiche Schnittstelle**: dieselben Pfade, Versionen, Felder und Fehlerantworten [live, alle drei].
- **Gleiche Bedingungen**: Der Text der Nutzungsbedingungen ist im Abschnitt zur Weiterverwendung wortgleich mit Open Food Facts. Er nennt auch auf den Schwesterseiten „Open Food Facts“ als Urheber und Linkziel.
- **Abdeckung ist dünn.** 8.175 Kosmetik- und 5.063 sonstige Produkte für Deutschland sind wenig; bei Drogerieartikeln ist oft mit „nicht gefunden“ zu rechnen [Folgerung].
- **Nährwerte ignorieren.** Kosmetik lieferte leere, Tierfutter überwiegend Null- oder andere Werte (`crude-protein` usw.) [live].
- **Kategorien** sind dort oft unübersetzt oder ungeordnet (`deocreme`, `drogerie-produkt`, `fr:Cosmétique`).

Gefunden, Open Beauty Facts v3.6 [live, gekürzt], HTTP 200:

```json
{"code":"4066447341942","status":"success","result":{"id":"product_found"},"errors":[],"warnings":[],
 "product":{"product_type":"beauty","lang":"de","brands":"Balea",
  "product_name":"Deocreme mit Natron und Zink","product_name_de":"Deocreme mit Natron und Zink","generic_name_de":"",
  "quantity":"50 ml","product_quantity":50,"product_quantity_unit":"ml",
  "categories_tags_de":["deocreme","drogerie-produkt","fr:Cosmétique"],
  "image_front_url":"https://images.openbeautyfacts.org/images/products/406/644/734/1942/front_de.7.400.jpg",
  "nutrition":{"input_sets":[]}}}
```

Nicht gefunden: gleiche Antwort wie in 2.1, HTTP 404 [live, Beauty und Products]. Die Feldzuordnung ist die aus 2.1 ohne Nährwerte.

#### Die richtige Datenbank finden

Jedes Produkt hat genau einen `product_type`. Der Dienst bietet dafür zwei Wege:

1. **`product_type=all`**: Liegt das Produkt woanders, antwortet der Server mit **302** auf die richtige Adresse. Mit `lc=de` führte das zu `https://world-de.openbeautyfacts.org/…`, also einer weiteren Rechneradresse. Mit Weiterleitung dauerte es 0,68 s [live].
2. **Ohne `product_type`**: 404 mit `product_found_with_a_different_product_type` und dem Typ in `field.value`; danach gezielt die richtige Datenbank fragen.

Empfehlung [Folgerung]: Weg 2. Er kommt ohne Weiterleitung auf wechselnde Rechnernamen aus und passt zu einzeln abschaltbaren Anbietern. Meldet der erste Dienst dagegen `product_not_found`, kennt keine der vier Datenbanken den Barcode; die übrigen müssen nicht gefragt werden. Das ergibt sich aus dem Quelltext (`APIProductRead.pm` prüft den Typ erst nach dem Laden), ist aber nicht dokumentiert.

### 2.3 opengtindb.org

#### Zustand

- Die Startseite ist erreichbar und meldet: „… ist die OpenGTIN-DB derzeit nur noch lesend zugreifbar.“
- Die Seiten `api.php`, `userid.php` und `faq.php` antworten mit 404 und sind auf der Startseite nicht mehr verlinkt. Gelesen wurden sie im Webarchiv (Stände vom 21.08. und 17.10.2026).
- **Eigene Abfragen blieben am 22.12. ohne Antwort.** Drei Versuche liefen nach je 21 s in eine Zeitüberschreitung beim Verbindungsaufbau, nachdem fünf Seitenaufrufe vorausgegangen waren. Ob das eine Sperre der IP oder ein Ausfall ist, ist offen.
- Am 18.12. dauerte eine Antwort rund 6 s, auch danach folgten Zeitüberschreitungen [18.12.].

#### Abfrage

```
https://opengtindb.org/?ean={barcode}&cmd=query&queryid={kennung}
```

- Dokumentiert ist `http://`; `https` funktionierte am 18.12. und wird auch von Barcode Buddy verwendet.
- `ean` ist acht- oder dreizehnstellig. UPC-A muss mit einer 0 auf 13 Stellen ergänzt, GTIN-14 mit führender 0 auf 13 gekürzt werden. Andere GTIN-14 nicht senden.

#### Antwort

`text/plain`, Zeilen `schlüssel=wert`. Zuerst `error=N`, dann je Datensatz ein Block, getrennt durch `---`. Mehrere Datensätze sind nach Relevanz sortiert. Reihenfolge und Zahl der Felder sind nicht festgelegt.

Gefunden (Beispiel der archivierten Dokumentation, **keine echte Antwort**):

```
error=0
---
name=Natürliches Mineralwasser
detailname=Bad Vilbeler RIED Quelle
vendor=H. Kroner GmbH & CO. KG
maincat=Getränke, Alkohol
subcat=
contents=19
pack=1
descr=Natürliches Mineralwasser mit Kohlensäure versetzt
origin=Deutschland
validated=25 %
---
```

Nicht gefunden: laut Fehlertabelle `error=1`; die genaue Form wurde nicht gesehen. Die echte Antwort bei erschöpftem Limit war `\nerror=5\n---\n` mit HTTP 200 [18.12.], beginnt also mit einer Leerzeile.

| Code | Bedeutung | Behandlung |
|---|---|---|
| 0 | gefunden | Ergebnis |
| 1 | nicht gefunden | „nicht gefunden“, zwischenspeichern |
| 2, 3 | Prüfziffer / Format falsch | sollte durch FM-BC-4 nicht vorkommen |
| 4 | interne EAN | „nicht gefunden“ |
| 5 | Limit überschritten | Fehler, nicht zwischenspeichern |
| 13 | Kennung fehlt oder ist falsch | Fehler, in den Einstellungen anzeigen |
| 6–12, 14 | Schreibfunktionen, unbekannter Befehl | Fehler |

**Zeichensatz:** angegeben ist ISO-8859-1. Auf der Startseite stehen aber richtige und doppelt kodierte Texte („GewÃ¼rzgurken“) nebeneinander. Je Datensatz erst streng als UTF-8 lesen, bei Fehlern als ISO-8859-1 [Folgerung].

| Unser Feld | Feld des Dienstes | Hinweis |
|---|---|---|
| Name | `detailname`, sonst `name` | `name` ist nur die Warenart („Gewürzgurken“) |
| Marke | `vendor` | häufig Firma mit Anschrift statt Marke |
| Inhalt | – | nur manchmal im Text, z. B. „…, 580g“ am Ende von `detailname` |
| Kategorie | `subcat`, sonst `maincat` | feste deutsche Liste mit 26 Hauptkategorien |
| Nährwerte | – | nicht vorhanden |
| Bild | – | nicht vorhanden |
| Quelle | fester Text „opengtindb.org“ | keine Produktadresse dokumentiert |

#### Kennung

- **Privat**: „für maximal 500 Abfragen pro Tag und mit einer Abfrageverzögerung“. Nötig sind eine Spende von mindestens 35 € an „Küste gegen Plastik“ und der Nachweis per E-Mail; die Kennung kommt typischerweise innerhalb einer Woche.
- **Unbenutzte Kennungen** werden gelöscht: „wird die UserID über einen längeren Zeitraum nicht verwendet, so wird diese gelöscht!“
- **Gewerblich**: Vertrag, mindestens 10.000 Abfragen/Tag, etwa 190 € zzgl. MwSt. für sechs Monate.
- **Test**: öffentliche Kennung `400000000`. Sie wird von allen geteilt und liefert bald nur noch Fehler 5. Sie eignet sich nicht als Vorgabe.
- Ob diese Wege bei abgeschalteten Seiten noch gelten, ist offen.

#### Bedingungen

- Startseite: „Die hier enthaltenen Datensätze stehen unter der GNU-Lizenz für freie Dokumentation (GNU FDL). Diese Lizenz erlaubt es, Datensätze aus der Datenbank anderswo zu verwenden, ohne die Zustimmung der jeweiligen Urheber einholen zu müssen. Dafür sind jedoch die Lizenzbedingungen der GNU FDL zu beachten. Als Dokument im Sinne der Lizenz gilt jeder einzelne Datensatz dieser Datenbank.“ Eine Version ist nicht genannt.
- Die FDL knüpft ihre Pflichten an Kopieren und Verbreiten: Lizenztext und Hinweise müssen mitgegeben werden. Für die Anzeige im eigenen Haushalt ist das unkritisch, eine Quellenangabe genügt [Folgerung].
- Impressum (Archiv): „The data from these page have to be used only for the supposed purpose.“
- Eine Regel zum Zwischenspeichern wurde nicht gefunden.

## 3. Weitere Kandidaten

### 3.1 Für FM-BC-6 geeignet

Die JSON-Pfade sind in üblicher JSONPath-Schreibweise angegeben. „Live“ geprüft wurden nur USDA und UPCitemdb.

**USDA FoodData Central** — aktiv, CC0 („No permission is needed for their use“)

- Der Schlüssel ist kostenlos, darf aber nicht veröffentlicht werden: „Any API keys discovered online … will be deactivated“. Also je Installation ein eigener, kein mitgelieferter.
- Limit: 1.000 Abfragen/Stunde je IP, danach 429 und eine Stunde Sperre. `DEMO_KEY`: 30/Stunde, 50/Tag.
- Fast nur US-Artikel. Ritter Sport `4000417025005` ergab keinen Treffer [live].
- Die Suche nach GTIN ist nicht dokumentiert; es ist eine Volltextsuche. Der Treffer müsste gegen `gtinUpc` geprüft werden, was FM-BC-6 nicht vorsieht. UPC-A muss zwölfstellig gesendet werden [18.12.].

```
Adresse:    https://api.nal.usda.gov/fdc/v1/foods/search?query={barcode}&dataType=Branded&pageSize=1
Kopfzeile:  X-Api-Key: <eigener Schlüssel>          (live geprüft)
Name        $.foods[0].description
Marke       $.foods[0].brandName
Inhalt      $.foods[0].packageWeight                ("22 oz/624 g")
Kategorie   $.foods[0].foodCategory                 (englisch)
Nährwerte   $.foods[0].foodNutrients[?(@.nutrientNumber=='208')].value     je 100 g
            208 kcal, 204 Fett, 606 gesättigte Fettsäuren, 205 Kohlenhydrate,
            269 Zucker, 291 Ballaststoffe, 203 Eiweiß, 307 Natrium in mg (kein Salz)
```

**UPCitemdb, Plan FREE** — aktiv, ohne Schlüssel

- 100 Abfragen/Tag und 6/min, „primarily considered on a per IP basis“; danach 429.
- Die Bedingungen erlauben die Nutzung „solely for Customer’s operations“ und regeln sonst nur bezahlte Pläne. Eine Datenlizenz und eine Regel zum Speichern fehlen. Bilder sind Verweise auf fremde Händler [18.12.] und sollten nicht kopiert werden.
- Datenqualität schlecht: Ritter Sport erschien als „… 100g/3.52oz (Pack of 2)“ in „Food Storage > Candy Buckets“, ohne Inhalt und Bild [live].
- Nicht gefunden: HTTP **200** mit `"total":0,"items":[]` [live].

```
Adresse:    https://api.upcitemdb.com/prod/trial/lookup?upc={barcode}
Name        $.items[0].title
Marke       $.items[0].brand
Inhalt      $.items[0].size        (oft leer)
Kategorie   $.items[0].category
Bild        $.items[0].images[0]
```

**EAN-Search.org** — aktiv, kostenpflichtig (Test 100 Abfragen: 1 € im ersten Monat, danach 9 €/Monat; Pro 19 €/Monat)

```
Adresse:    https://api.ean-search.org/api?token=<Token>&op=barcode-lookup&format=json&ean={barcode}
Name        $[0].name
Kategorie   $[0].categoryName
```

**Go-UPC** — aktiv, kostenpflichtig. „Upon termination, please delete all previously received Product Data.“

```
Adresse:    https://go-upc.com/api/v1/code/{barcode}
Kopfzeile:  Authorization: Bearer <Schlüssel>
Name        $.product.name
Marke       $.product.brand
Kategorie   $.product.category
Bild        $.product.imageUrl
```

**Barcode Lookup** — aktiv, kostenpflichtig. Nach Vertragsende sind alle Daten zu löschen, „including any cached and backed up Product Data“. Nährwerte kommen als ein Text, nicht als Einzelwerte.

```
Adresse:    https://api.barcodelookup.com/v3/products?barcode={barcode}&key=<Schlüssel>
Name        $.products[0].title
Marke       $.products[0].brand
Inhalt      $.products[0].size
Kategorie   $.products[0].category
Bild        $.products[0].images[0]
```

### 3.2 Nicht geeignet

| Dienst | Grund |
|---|---|
| Verified by GS1 | 30 Einzelabfragen je 24 h auf der Webseite; Schnittstelle nur über eine GS1-Mitgliedsorganisation. Die Bedingungen von GS1 UK beschränken auf „your own internal purposes“ und untersagen dauerhafte Kopien, soweit nicht erlaubt. Für GS1 Germany nichts gefunden |
| FatSecret | Barcode erst ab „Premier Free“, dort nur US-Daten. Nicht gekennzeichnete Inhalte sind nach 24 h zu löschen oder neu abzurufen; das widerspricht den 30 Tagen aus FM-BC-3 |
| Nutritionix | „we are no longer able to maintain a public free-access tier“ |
| eandata.com | Konto muss freigeschaltet werden; Inhalte „not to be reproduced without prior permission“ |
| UPCDatabase.org | Token nach Registrierung; Limits und Weiterverwendung nicht geklärt |
| Wikidata | CC0, aber nur 3.237 GTIN-Angaben (Eigenschaft P3962) [live] |
| brocade.io (Nachfolger von Datakick) | Rechnername wird nicht aufgelöst [live]; Quelltext bei GitHub archiviert |
| WISEPIM Open Data | prüft nur Prüfziffer und Länderkennung, liefert keine Produkte |
| 2s.io | Bezahlung je Abruf in Kryptowährung; Datenquelle sind selbst die Open-…-Facts-Datenbanken |
| Barcode Buddy Federation | gemeinsame Namensdatenbank dieses Programms; Bedingungen für fremde Programme nicht gefunden |
| Bundeslebensmittelschlüssel 4.0 | laut Presse seit Dezember 2025 kostenlos, enthält aber Durchschnittswerte ohne Barcodes. Allenfalls später für unverpackte Lebensmittel interessant |

Eine offene deutsche Barcode-Datenbank außer opengtindb.org wurde nicht gefunden. Barcode Buddy (Ergänzung zu Grocy) bindet zusätzlich niederländische Supermärkte und Discogs ein, aber keinen weiteren deutschen Dienst.

## 4. Folgen für die Umsetzung

### 4.1 Was die Bedingungen verlangen

1. **User-Agent mit Kontakt.** Form: `GrocMan/<Version> (<Kontakt>)`, bei jeder Abfrage und beim Bildabruf. Empfehlung: eine feste Kontaktadresse des Projekts als Vorgabe, durch eine Einstellung überschreibbar. Die E-Mail des Haushalts darf nicht ungefragt gesendet werden.
   - **Der Eigentümer muss entscheiden**, welche Adresse das ist. Der Dienst verlangt „ContactEmail“; ob eine Projekt-URL genügt, ist nicht dokumentiert.
2. **Meldung der Anwendung.** Der Eigentümer sollte das Formular von Open Food Facts einmal für das Projekt ausfüllen. Pflicht ist es nicht.
3. **Quellenangabe.** Je Lebensmittel müssen Quelle, Produktadresse und Lizenz gespeichert werden, nicht nur im Zwischenspeicher. Anzuzeigen sind sie:
   - beim Vorschlag (W05.1, A02.1),
   - am Lebensmittel (W04), solange übernommene Daten oder das Bild dort stehen,
   - in einer Übersicht der Datenquellen (Einstellungen oder „Über“).

   Textvorschlag Daten: „Daten: Open Food Facts (Link zur Produktseite), Lizenz ODbL 1.0“. Bild: „Foto: Open Food Facts, CC BY-SA 3.0, verkleinert“, mit Link zur Lizenz. Für opengtindb.org: „Daten: opengtindb.org, GNU FDL“.
4. **Weitergabe unter gleicher Lizenz.** Solange der Haushalt die Daten nur selbst nutzt, entsteht nach dem Lizenztext keine Pflicht, die eigene Datenbank offenzulegen [Folgerung]. Bei Veröffentlichung oder Weitergabe von Datenbank, Export oder Bildern gelten ODbL, CC BY-SA und FDL. Das gehört als Hinweis in die Dokumentation. **Im Repository und im Image dürfen keine Produktdaten mitgeliefert werden**, außer kleinen Testantworten mit Quellenangabe.
5. **Bilder** von Open … Facts dürfen kopiert werden (FM-P-9). Bilder von opengtindb gibt es nicht. Bei frei konfigurierten Diensten sind die Bildrechte meist ungeklärt; die Oberfläche sollte vor der Übernahme darauf hinweisen.
6. **Limits und Zwischenspeicher.**
   - Kein Dienst der Open-…-Facts-Familie begrenzt die Speicherdauer; 30 Tage sind zulässig und senken die Last.
   - 15 Abfragen/min reichen, wenn je Barcode höchstens zwei gesendet werden. Vier Abfragen je unbekanntem Barcode würden das Limit bei schneller Erfassung (4 Artikel/min) schon erreichen, falls es für alle Dienste gemeinsam zählt.
   - Nach 429 oder 503 nicht sofort wiederholen, sondern den Dienst kurz aussetzen.
7. **Kennungen in Adressen.** Bei opengtindb, EAN-Search und Barcode Lookup steht der Schlüssel in der URL. Adressen dürfen deshalb nie mit Parametern protokolliert oder in Fehlermeldungen gezeigt werden (Q-SEC-9).

### 4.2 Wo die Spezifikation nicht passt

Jeder Punkt braucht eine Entscheidung oder einen Eintrag in `Planung/Abweichungen.md`.

| Regel | Problem | Vorschlag |
|---|---|---|
| FM-BC-1, FM-BC-3 | „nacheinander“ kostet bei vier gleichartigen Datenbanken vier Abfragen, obwohl die erste Antwort bereits nennt, wo das Produkt liegt | Anbieter bleiben einzeln schaltbar. Antwort „anderer Produkttyp“ führt direkt zum genannten Anbieter, wenn er aktiv ist; „nicht gefunden“ gilt für alle vier |
| FM-BC-3 | „Antworten … werden 30 Tage zwischengespeichert“ unterscheidet nicht zwischen „nicht gefunden“ und Fehler | nur gefunden und nicht gefunden speichern; nie Zeitüberschreitung, 429, 5xx, `error=5`, `error=13` oder „anderer Produkttyp“ |
| FM-BC-3 | „nicht gefunden“ bleibt 30 Tage gültig, auch wenn das Produkt am nächsten Tag eingetragen wird | Knopf „erneut suchen“, der den Zwischenspeicher übergeht |
| FM-BC-3 | 3 s sind für opengtindb zu knapp: rund 6 s am 18.12., keine Verbindung am 22.12., dazu die angekündigte „Abfrageverzögerung“ | Zeitlimit je Anbieter einstellbar; opengtindb an letzter Stelle |
| FM-BC-4 | opengtindb nimmt nur 8 oder 13 Stellen; GTIN-14 bezeichnet oft einen Karton statt des Artikels | Umformung je Anbieter; GTIN-14 mit Kennziffer 1–8 nicht auf 13 Stellen kürzen |
| FM-BC-5 | nennt Open Pet Food Facts nicht; opengtindb ist ohne Spende nicht nutzbar, die Beschreibung ist offline | Tierfutter ergänzen. opengtindb ab Werk ausgeschaltet, mit Hinweis auf die Bedingungen für die Kennung. Zu entscheiden: jetzt bauen oder zurückstellen, bis der Dienst wieder erreichbar ist |
| FM-BC-6 | nur Kopfzeilen werden verschlüsselt gespeichert, mehrere Dienste erwarten den Schlüssel aber in der Adresse | zusätzlicher Platzhalter `{key}` mit verschlüsselt gespeichertem Wert |
| FM-BC-6 | „nicht gefunden“ kommt teils als HTTP 200 mit leerer Liste | leerer Name = nicht gefunden |
| FM-BC-6 | USDA braucht Filter im JSON-Pfad, Natrium → Salz (× 2,5 ÷ 1000) und einen Vergleich des Barcodes | JSONPath mit Filtern unterstützen; Umrechnungsfaktor und Prüffeld für den Barcode als Kann oder bewusst weglassen |
| FM-BC-2 | „Marke“ ist teils der Hersteller, die Kategorie teils unübersetzt | nur als Vorschlag anzeigen; unübersetzte Einträge überspringen |
| FM-BC-2 | „Quelle“ allein reicht für die Namensnennung nicht | Produktadresse und Lizenz mitführen, auch am Bild |
| FM-NU-2 | `per` kann bei Getränken fälschlich `100g` sein | Regel aus 2.1; die Bezugsmenge bleibt im Formular änderbar |
| FM-NU-1 | nur kcal wird gespeichert; manche Produkte haben nur kJ | kcal = kJ ÷ 4,184, wenn `energy-kcal.value` fehlt und `energy-kj.value` vorliegt; `value_computed` nicht verwenden |
| FM-NU-5 | der Dienst mischt geschätzte Werte unter | `source: "estimate"` verwerfen |
| FM-P-9 | „kopiert, nicht verlinkt“ passt, der Abruf ist aber eine weitere Anfrage an einen anderen Rechner | nur auf die bekannten Bildserver zugreifen, Größe und Zeit begrenzen; erst bei Übernahme laden |

## 5. Quellen

Alle gelesen am 22.12.2026.

**Open … Facts**

- https://openfoodfacts.github.io/openfoodfacts-server/api/
- https://openfoodfacts.github.io/openfoodfacts-server/api/ref-api-and-product-schema-change-log/
- https://openfoodfacts.github.io/openfoodfacts-server/api/how-to-download-images/
- https://raw.githubusercontent.com/openfoodfacts/openfoodfacts-server/main/docs/api/ref-barcode-normalization.md
- https://raw.githubusercontent.com/openfoodfacts/openfoodfacts-server/main/docs/api/ref/api-v3.yaml, dazu `parameters/` (`requested_product_type`, `lc`, `cc`, `tags_lc`) und `schemas/` (`product_nutrition_v3`, `product_nutrition_properties`, `nutrients_v3_with_source`)
- https://github.com/openfoodfacts/openfoodfacts-server, Dateien `lib/ProductOpener/APIProductRead.pm`, `Display.pm`, `Routing.pm`
- https://world.openfoodfacts.org/terms-of-use, ebenso auf openbeautyfacts.org, openproductsfacts.org und openpetfoodfacts.org
- https://world.openfoodfacts.org/faq
- Startseiten https://de.openfoodfacts.org, https://de.openbeautyfacts.org, https://de.openproductsfacts.org
- https://opendatacommons.org/licenses/odbl/1-0/ (automatisch zusammengefasst gelesen, nur kurze Zitate)
- https://creativecommons.org/licenses/by-sa/3.0/deed.en (Kurzfassung, nicht der Lizenztext)

**opengtindb.org**

- https://opengtindb.org/
- http://web.archive.org/web/20260821204103/https://opengtindb.org/api.php
- http://web.archive.org/web/20260821204114/https://opengtindb.org/userid.php
- http://web.archive.org/web/20261017170711/https://opengtindb.org/faq.php
- http://web.archive.org/web/20261017125401/https://opengtindb.org/imprint.php
- https://www.gnu.org/licenses/fdl-1.3.txt

**Weitere Dienste** (die mit * markierten Seiten wurden über ein Werkzeug gelesen, das sie zusammenfasst)

- https://fdc.nal.usda.gov/api-guide/
- https://www.upcitemdb.com/wp/docs/main/development/api-rate-limits/, https://devs.upcitemdb.com/termsofservice
- https://www.ean-search.org/ean-database-api.html *, https://www.ean-search.org/ean-api-intro.html *, https://www.ean-search.org/tos.html *
- https://go-upc.com/plans/api *, https://go-upc.com/docs *, https://go-upc.com/terms-and-conditions/ *
- https://www.barcodelookup.com/api *, https://www.barcodelookup.com/api-documentation *, https://www.barcodelookup.com/terms-and-conditions *
- https://support.gs1.org/support/solutions/articles/43000734075 *, https://www.gs1uk.org/terms-and-conditions/verified-by-GS1 *
- https://platform.fatsecret.com/api-editions *, https://platform.fatsecret.com/terms *
- https://developer.nutritionix.com/ *
- https://eandata.com/feed/ *
- https://upcdatabase.org/api *, https://upcdatabase.org/terms *
- https://www.wikidata.org/wiki/Wikidata:Licensing *, https://query.wikidata.org/sparql
- https://api.github.com/repos/EventideSystems/brocade.io
- https://wisepim.com/developers/open-data *, https://2s.io/product/gtin *
- https://github.com/Forceu/barcodebuddy, Ordner `incl/lookupProviders`
- Bundeslebensmittelschlüssel und API-Zugang bei Verified by GS1: nur Ergebnisse der Websuche

**Nicht lesbar**

- https://wiki.openfoodfacts.org/ODBL_License (Bot-Sperre)
- https://gs1.org/docs/verified-by-gs1/public-verified-by-gs1-tou.pdf (403)
- https://mcpservers.org/servers/myproduct-guru-developers (403)
- https://eandata.com/terms/ (410)

## 6. Nicht geklärt

1. **opengtindb.org**: ob die Schnittstelle noch antwortet, warum Verbindungen scheitern und ob Kennungen noch vergeben werden. Klären lässt sich das nur durch Anfrage beim Betreiber.
2. **opengtindb.org**: echte Antworten für „gefunden“ und „nicht gefunden“, die Länge der „Abfrageverzögerung“, die Version der FDL und eine Regel zum Zwischenspeichern.
3. **Open … Facts**: ob das Limit von 15/min für die vier Datenbanken gemeinsam zählt.
4. **Open … Facts**: ob eine Projekt-URL statt einer E-Mail-Adresse im User-Agent genügt.
5. **Open … Facts**: Die FAQ stellt die Pflicht zur Offenlegung bei Kombination mit anderen Daten schärfer dar als der Lizenztext. Die Einschätzung zur privaten Nutzung (4.1 Nr. 4) ist nicht vom Anbieter bestätigt; eine Nachfrage an reuse@openfoodfacts.org wäre sinnvoll.
6. **Open … Facts**: Form der 429-Antwort. Der Quelltext zeigt HTML, am 18.12. kam JSON (`"error":"rate_limited"`). Der Client darf sich auf keine der beiden verlassen.
7. **Trefferquote** für deutsche Lebensmittel und Drogerieartikel: Es wurden nur einzelne Barcodes abgefragt.
8. **GS1 Germany**: Bedingungen und Preise einer Schnittstelle.
9. **UPCDatabase.org**: Limits und Preise. **myproduct.guru**: Der Dienst tauchte in der Suche auf, seine Beschreibung war nicht lesbar.
