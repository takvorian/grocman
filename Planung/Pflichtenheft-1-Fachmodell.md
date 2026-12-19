# GrocMan – Pflichtenheft Teil 1: Fachmodell und Fachregeln

Zurück zur [Übersicht](Pflichtenheft.md)

Dieses Dokument legt Daten und Regeln fest. Die Dialoge in Teil 2 und 3 und die API in Teil 4 setzen genau diese Regeln um; sie stehen deshalb nur hier.

**Konventionen für alle Tabellen**

- Namen englisch, `snake_case`, Einzahl (`product`, `stock_entry`).
- Jede Tabelle hat `id` (BIGINT, Sequenz), `version` (optimistische Sperre), `created_at`, `created_by`, `updated_at`, `updated_by`.
- Mengen: DECIMAL(15,4). Faktoren: DECIMAL(18,6). Preise: DECIMAL(12,4) je Bestandseinheit. Datum ohne Uhrzeit für MHD, Zeitpunkte in UTC.
- Stammdaten mit Verwendung werden nicht gelöscht, sondern deaktiviert (`active = false`); Löschen ist nur ohne Verwendung möglich.
- Fremdschlüssel und Eindeutigkeiten werden in der Datenbank erzwungen, nicht nur im Code.

---

## 1. Mengeneinheiten und Umrechnung (FM-U)

### Tabellen

| Tabelle | Felder (Auszug) |
|---|---|
| `unit` | `name`, `name_plural`, `abbreviation`, `kind` (WEIGHT, VOLUME, COUNT, PACKAGE, KITCHEN), `decimals` (Anzeige, 0–3), `description`, `active` |
| `unit_conversion` | `from_unit_id`, `to_unit_id`, `factor` (1 from = factor × to), `product_id` (leer = global), `product_barcode_id` (leer = nicht barcode-spezifisch), `note` |

### Regeln

- **FM-U-1** Eine Umrechnung hat eine von drei Geltungen: **global** (ohne Lebensmittel), **Lebensmittel** (`product_id`), **Barcode** (`product_barcode_id`, das Lebensmittel ergibt sich daraus). Je Geltung und Einheitenpaar gibt es höchstens eine Umrechnung, unabhängig von der Richtung.
- **FM-U-2** Jede Umrechnung gilt in beide Richtungen.
- **FM-U-3** Auflösung für „Menge von Einheit A nach Einheit B für Lebensmittel P (und Barcode C)“: Für jedes Einheitenpaar gilt die speziellste vorhandene Umrechnung in der Reihenfolge Barcode C → Lebensmittel P → übergeordnetes Lebensmittel von P → global. Über die so gewählten Umrechnungen wird der kürzeste Weg von A nach B gesucht (Verkettung, z. B. Packung → g → kg).
- **FM-U-4** Gibt es keinen Weg, schlägt die Umrechnung mit einem fachlichen Fehler fehl (`CONVERSION_NOT_FOUND`, mit A, B, Lebensmittel). Es wird nie geschätzt und nie stillschweigend 1:1 gerechnet. Die Oberflächen bieten dann „Umrechnung anlegen“ an.
- **FM-U-5** Bestände werden immer in der Bestandseinheit des Lebensmittels gespeichert. Jede Buchung merkt sich zusätzlich Menge und Einheit, wie sie eingegeben wurden.
- **FM-U-6** Die Bestandseinheit eines Lebensmittels mit Bestand oder Buchungen lässt sich nur ändern, wenn eine Umrechnung alt → neu existiert; Bestandssätze werden dann in derselben Transaktion umgerechnet. Buchungen bleiben unverändert (sie tragen ihre Einheit selbst).
- **FM-U-7** Mitgeliefert: g, kg, ml, l, Stück, Packung, Dose, Glas, Flasche, Bund, Knolle, Zehe, Portion, EL, TL, Tasse, Prise mit den globalen Umrechnungen kg↔g, l↔ml, EL = 15 ml, TL = 5 ml, Tasse = 250 ml. Knolle ↔ Zehe ist keine globale Umrechnung, sondern wird je Lebensmittel gepflegt (z. B. Knoblauch: 1 Knolle = 10 Zehen).
- **FM-U-8** Beim Anzeigen einer Menge wird zusätzlich eine „sprechende“ Zweiteinheit gezeigt, wenn sie sich umrechnen lässt (z. B. `740 g ≈ 9 Stück`, `2 Packungen = 1.000 g`).

Beispiel (W07): Penne, Bestandseinheit g. Barcode 4311…: 1 Packung = 500 g. Barcode 8076…: 1 Packung = 1.000 g. Ein Einkauf „1 Packung“ mit gescanntem Barcode 8076… bucht 1.000 g; ohne Barcode ist „Packung“ für Penne nicht umrechenbar und die Oberfläche verlangt Gramm oder einen Barcode.

---

## 2. Lagerorte, Einkaufsstätten, Produktgruppen (FM-L)

| Tabelle | Felder (Auszug) |
|---|---|
| `location` | `name`, `description`, `type` (NORMAL, COOLING, FREEZER), `sort_order`, `active` |
| `store` | `name`, `description`, `logo_file_id`, `color` (Hintergrund, wenn kein Logo), `receipt_text` (Erkennungstext auf dem Kassenbon, FM-L-4), `sort_order`, `active` |
| `product_group` | `name`, `description`, `sort_order` (Standardreihenfolge), `active` |
| `store_product_group_order` | `store_id`, `product_group_id`, `sort_order` (eigene Reihenfolge je Einkaufsstätte) |

- **FM-L-1** Lagerort-Typ `COOLING` (Kühlung): Bestände dort zählen zur Resteverwertung (FM-S-6) und gelten als gekühlt (FM-CH-3). Typ `FREEZER` (Gefrier): beim Ein- und Auslagern wird das MHD neu vorgeschlagen (FM-BK-12).
- **FM-L-2** Einkaufsstätten haben ein kleines Logo (PNG, JPEG, SVG; wird auf höchstens 256 px Kantenlänge verkleinert). Ohne Logo zeigt die Oberfläche den Namen auf der gewählten Farbe.
- **FM-L-3** Produktgruppen haben eine Standardreihenfolge. Je Einkaufsstätte kann eine eigene Reihenfolge gespeichert werden; fehlt sie, gilt die Standardreihenfolge. Lebensmittel ohne Produktgruppe erscheinen am Ende unter „Ohne Gruppe“.
- **FM-L-4** Eine Einkaufsstätte kann einen Erkennungstext für Kassenbons tragen (z. B. „REWE Markt“). Steht er im Kopf eines erfassten Bons, wird der Bon dieser Stätte zugeordnet (FM-RC-3); ohne Erkennungstext gilt der Name.

---

## 3. Lebensmittel und Barcodes (FM-P)

### Tabelle `product`

| Bereich | Felder |
|---|---|
| Allgemein | `name` (eindeutig), `description`, `kind` (FOOD = Lebensmittel, DISH = gekochtes Gericht, FM-CK-9), `product_group_id`, `parent_product_id`, `picture_file_id`, `label_text` (Kurztext fürs Etikett, FM-QR-3), `active` |
| Verhalten | `stock_tracked` (Bestand führen), `check_stock_in_recipes`, `freezable`, `opened_counts_as_missing` (Geöffnetes zählt nicht zum Mindestbestand) |
| Einheiten | `stock_unit_id`, `purchase_unit_id`, `consume_unit_id`, `quick_consume_amount`, `min_stock_amount`, `default_container_type_id` und `tare_weight` (Vorschläge für die Tara, FM-CT) |
| Nährwerte | `nutrition_ref_amount` + `nutrition_ref_unit_id` (Bezugsmenge, Vorgabe 100 g), `energy_kcal`, `fat`, `saturated_fat`, `carbohydrates`, `sugar`, `fibre`, `protein`, `salt` (FM-NU) |
| Kennzeichen | beliebig viele Schlüssel über `product_key` (FM-K-4) |
| Lagerung | `default_location_id`, `consume_location_id` (Verbrauchsort), `move_on_open` |
| Haltbarkeit | `due_type` (BEST_BEFORE = MHD, USE_BY = Verbrauchsdatum), `default_due_days`, `due_days_after_open`, `due_days_after_freezing`, `due_days_after_thawing` |
| Kühlen | `chill_mode` (NONE, DAYS_BEFORE_DUE, DAYS_AFTER_PURCHASE), `chill_days` |
| Einkauf | `default_store_id` |

### Tabelle `product_barcode`

`product_id`, `barcode` (eindeutig), `amount`, `unit_id` (Inhalt der Packung), `store_id`, `last_price`, `note`.

### Regeln

- **FM-P-1** Ein Lebensmittel braucht mindestens Name und Bestandseinheit. Alle anderen Felder haben Vorgaben aus den Einstellungen oder bleiben leer.
- **FM-P-2** Übergeordnete Lebensmittel (wie in Grocy): Bestand der untergeordneten zählt beim übergeordneten mit (Mindestbestand, Rezeptprüfung). Nur eine Ebene; ein übergeordnetes Lebensmittel kann selbst Bestand haben.
- **FM-P-3** `stock_tracked = false` („nicht geführt“, z. B. Salz, Öl): kein Bestand, keine Abbuchung; in Rezepten zulässig; beim Wochenbedarf landet es auf der Prüfliste (FM-SH-7).
- **FM-P-4** Ein Barcode gehört zu genau einem Lebensmittel. Inhalt und Einheit am Barcode erzeugen bzw. pflegen die barcode-spezifische Umrechnung „1 Einkaufseinheit = Inhalt“ (FM-U-1). Ein Lebensmittel kann beliebig viele Barcodes haben.
- **FM-P-5** Neuanlage mit Barcode-Suche: Das Backend fragt die eingestellten Dienste nacheinander ab (FM-BC) und liefert einen Vorschlag; übernommen wird nichts ohne Bestätigung des Formulars. Ist der Barcode schon bekannt, führt die Suche zum vorhandenen Lebensmittel. Gibt es ein Lebensmittel mit ähnlichem Namen, wird „Barcode dort anhängen“ angeboten.
- **FM-P-6** Bei der Neuanlage können Bestandssätze mit angelegt werden (Menge, Einheit, Lagerort, MHD, Kühlen ab, geöffnet, Preis, Einkaufsstätte). Sie werden als Buchung `PURCHASE` oder `INVENTORY` (wählbar, Vorgabe `INVENTORY` mit Schlüssel „Anfangsbestand“) in derselben Transaktion gebucht.
- **FM-P-7** Massenpflege: Mehrere Lebensmittel werden in einer Transaktion geändert; schlägt eine Prüfung fehl, wird nichts gespeichert und die Antwort nennt je Zeile und Feld den Fehler.
- **FM-P-8** Löschen nur ohne Bestand, Buchungen, Rezeptzuordnung und Einkaufsposition; sonst deaktivieren. Deaktivierte Lebensmittel erscheinen nicht in Auswahllisten, bleiben aber in Journal und Rezepten lesbar.
- **FM-P-9** Bilder werden beim Hochladen auf höchstens 1.024 px verkleinert; aus der Barcode-Suche kann das Bild des Dienstes übernommen werden (wird kopiert, nicht verlinkt).

### Nährwerte (FM-NU)

- **FM-NU-1** Je Lebensmittel werden die Angaben der Nährwerttabelle gespeichert: Brennwert (kcal; kJ wird daraus errechnet und angezeigt), Fett, davon gesättigte Fettsäuren, Kohlenhydrate, davon Zucker, Ballaststoffe, Eiweiß, Salz – jeweils in Gramm. Jeder Wert darf leer sein; leer bedeutet „unbekannt“, nicht 0.
- **FM-NU-2** Die Werte gelten für eine Bezugsmenge mit Einheit. Vorgabe ist 100 g (bei Flüssigkeiten 100 ml); möglich ist jede Einheit, also auch „je 1 Stück“ oder „je 1 Portion“. So bleiben Angaben vom Etikett (je 100 g) und aus Grocy (je Bestandseinheit) unverändert erhalten.
- **FM-NU-3** Die Barcode-Suche befüllt die Nährwerte vor, wenn der Dienst sie liefert (FM-BC-2). In der Massenpflege (W06) sind sie Spalten wie alle anderen Felder.
- **FM-NU-4** Prüfungen: Teilwerte dürfen den Oberwert nicht übersteigen (gesättigte Fettsäuren ≤ Fett, Zucker ≤ Kohlenhydrate); die Summe aus Fett, Kohlenhydraten, Ballaststoffen, Eiweiß und Salz darf die Bezugsmenge in Gramm nicht übersteigen. Verstöße sind Warnungen, keine Fehler (Etiketten sind gerundet).
- **FM-NU-5** Nährwerte einer Menge: Die Menge wird in die Bezugseinheit umgerechnet (FM-U-3). Ohne Umrechnung gilt der Wert als nicht berechenbar; es wird nie geschätzt.
- **FM-NU-6 (Kann)** „Aus Zutaten berechnen“ im Rezept: Summe der Nährwerte aller zugeordneten Zutaten geteilt durch die Portionen, mit Angabe, wie viele Zutaten eingerechnet werden konnten. Das Ergebnis ist ein Vorschlag für die Nährwerte des Rezepts und überschreibt nichts ohne Bestätigung.

### QR-Codes und Etiketten (FM-QR)

Tabelle `label_format`: `name`, `page_width`, `page_height`, `margin_top`, `margin_left`, `columns`, `rows`, `label_width`, `label_height`, `gap_horizontal`, `gap_vertical` (alle in mm), `qr_size`, `text_lines` (1–3), `font_size`, `layout` (Text unter oder neben dem Code), `show_border`, `system`, `active`.

- **FM-QR-1** Jedes Lebensmittel hat einen QR-Code mit dem Inhalt `grocman:p:<Nummer>`. Er wird aus der Nummer gebildet und nicht gespeichert; weil er keine Serveradresse enthält, bleiben gedruckte Etiketten bei einem Umzug des Servers gültig.
- **FM-QR-2** Überall, wo ein Lebensmittel eingegeben wird (Web: globale Suche und jede Lebensmittel-Auswahl, per Handscanner oder Kamera; App: jedes Lebensmittelfeld und der Scanner), wird der QR-Code wie ein Barcode angenommen. Anders als ein Barcode trägt er keine Packungsgröße; Mengen werden in der Bestandseinheit eingegeben.
- **FM-QR-3** Unter jedem Code steht ein Kurztext: `label_text` des Lebensmittels, sonst der Name. Passt der Text nicht auf das Etikett, wird er auf die Zeilenzahl des Formats umbrochen und danach mit „…“ gekürzt. Der Kurztext ist in der Massenpflege pflegbar.
- **FM-QR-4** Sammeldruck: Auswahl der Lebensmittel (Markierung in Bestandsübersicht oder Massenpflege, nach Produktgruppe, Lagerort, „ohne Barcode“, „neu seit Datum“ oder einzeln aus dem Detail), Anzahl je Lebensmittel, Etikettenformat und Startposition auf dem ersten Bogen (um angebrochene Bögen weiterzuverwenden). Das Backend erzeugt daraus ein PDF in exakten Millimetermaßen; gedruckt wird aus dem PDF-Betrachter mit 100 %.
- **FM-QR-5** Etikettenformate sind frei pflegbar (Blattgröße, Ränder, Spalten, Zeilen, Etikettengröße, Abstände, Codegröße, Schrift). Mitgeliefert: A4 mit 24 Etiketten 70 × 37 mm, 40 Etiketten 52,5 × 29,7 mm, 65 Etiketten 38,1 × 21,2 mm, 21 Etiketten 63,5 × 38,1 mm sowie „A4 Normalpapier zum Ausschneiden“ mit Schnittlinien. Jedes Format hat einen Testdruck (Rahmen aller Etiketten), um die Passung auf dem eigenen Drucker zu prüfen und die Ränder zu korrigieren.
- **FM-QR-6** Der Code hat mindestens 12 mm Kantenlänge, Fehlerkorrektur M und die vorgeschriebene Ruhezone; kleinere Etiketten lehnt die Formatpflege ab.
- **FM-QR-7** Etiketten aus Grocy bleiben lesbar: Nach dem Import löst das System auch `grcy:p:<Grocy-Nummer>` über die Importzuordnung (FM-IMP-1) zum Lebensmittel auf.
- **FM-QR-8 (Kann)** Mit derselben Druckfunktion lassen sich Codes für Bestandssätze (`grocman:s:<Nummer>`, Kurztext mit Fälligkeit) und Lagerorte (`grocman:l:<Nummer>`) drucken; der Scan wählt dann den Bestandssatz bzw. das Ziel beim Umlagern.

### Barcode-Suche (FM-BC)

- **FM-BC-1** Jeder Dienst ist ein Anbieter hinter einer gemeinsamen Schnittstelle (`BarcodeLookupProvider`: Kennung, benötigte Einstellungen, Suche nach Barcode → Vorschlag). Ein weiterer fest eingebauter Dienst ist damit eine einzelne Klasse. Aktivierung, Reihenfolge und Zugangsdaten je Anbieter sind einstellbar (Tabelle `barcode_provider`).
- **FM-BC-2** Ergebnis je Suche: Name, Marke, Inhalt als Menge + Einheit (aus Angaben wie „500 g“ erkannt und einer vorhandenen Einheit zugeordnet), Kategorie (Vorschlag für die Produktgruppe über Namensähnlichkeit), Nährwerte mit Bezugsmenge (FM-NU), Bild-Adresse, Quelle.
- **FM-BC-3** Zeitlimit je Anbieter 3 Sekunden; Fehler eines Anbieters führen zum nächsten. Antworten (auch „nicht gefunden“) werden 30 Tage zwischengespeichert (`barcode_lookup_cache`).
- **FM-BC-4** Gültig sind EAN-8, EAN-13/GTIN-13, UPC-A, GTIN-14 mit korrekter Prüfziffer; andere Codes (z. B. Markt-interne) werden ohne Suche als Barcode gespeichert.
- **FM-BC-5** Mitgelieferte Anbieter: Open Food Facts (ohne Schlüssel), Open Beauty Facts und Open Products Facts (gleiche Schnittstelle, für Drogerie- und sonstige Artikel) und opengtindb.org (Benutzerkennung in den Einstellungen). Weitere frei nutzbare Dienste werden bei der Umsetzung geprüft und, wenn ihre Nutzungsbedingungen es erlauben, als Anbieter ergänzt. Die aktuelle Schnittstellenbeschreibung jedes Dienstes ist bei der Umsetzung zu prüfen.
- **FM-BC-6** Frei konfigurierbarer Anbieter (die „Plugin-Schnittstelle“ ohne Programmierung): In den Einstellungen lassen sich beliebig viele Dienste mit JSON-Antwort anlegen – Adresse mit Platzhalter `{barcode}`, optionale Kopfzeilen (z. B. API-Schlüssel, verschlüsselt gespeichert) und je Ergebnisfeld ein JSON-Pfad (Name, Marke, Inhalt, Kategorie, Bild, Nährwerte). „Test mit Barcode“ zeigt Rohantwort und Zuordnung. Nachladbare Programm-Plugins (JAR-Dateien zur Laufzeit) sind nicht vorgesehen: Sie brächten Lade-, Versions- und Sicherheitsfragen, die für eine Haushaltsanwendung in keinem Verhältnis zum Nutzen stehen.

### Preise und Preisverlauf (FM-PR)

Tabelle `product_price`: `product_id`, `price_date`, `store_id`, `price_per_unit` (je Bestandseinheit), `unit_id` (Bestandseinheit zum Zeitpunkt), `pack_price` + `pack_amount` + `pack_unit_id` (gezahlter Preis und Inhalt der Packung, soweit bekannt), `product_barcode_id`, `discounted` (Aktionspreis), `source` (PURCHASE, RECEIPT, MANUAL, IMPORT), `stock_booking_id`, `receipt_line_id`, `excluded` (Ausreißer), `note`.

- **FM-PR-1** Ein Preiseintrag ist eine Beobachtung: Lebensmittel, Datum, Einkaufsstätte (soweit bekannt) und Preis je Bestandseinheit in der Währung der Installation (Q-NF-5). Pfand gehört nicht zum Preis. Ein Rabatt, der einer Bonzeile zugeordnet ist (FM-RC-3), ist eingerechnet und setzt `discounted`.
- **FM-PR-2** Jede Zeile einer Einkaufsbuchung (FM-BK-7) mit Preis erzeugt in derselben Transaktion einen Preiseintrag mit Quelle `PURCHASE` (Einkaufsdatum, Einkaufsstätte, Barcode). Wird der Vorgang storniert (FM-BK-3), entfällt der Eintrag. Andere Buchungstypen erzeugen keine Preiseinträge. Der Grocy-Import legt für importierte Einkäufe mit Preis Einträge mit Quelle `IMPORT` an (FM-IMP-3).
- **FM-PR-3** Preise aus einem Kassenbon, die ohne Einkaufsbuchung übernommen werden (FM-RC-9), entstehen mit Quelle `RECEIPT`. Preise lassen sich am Lebensmittel auch von Hand erfassen (`MANUAL`, z. B. aus einem Prospekt); nur diese Einträge sind änderbar und löschbar.
- **FM-PR-4** Jeder Eintrag lässt sich als Ausreißer ausschließen (`excluded`, z. B. ein Tippfehler in einer alten Buchung). Ausgeschlossene Einträge bleiben sichtbar, zählen aber nicht für Verlauf, Kennzahlen und „letzter Preis“.
- **FM-PR-5** „Letzter Preis“ eines Lebensmittels ist der jüngste nicht ausgeschlossene Eintrag (bei gleichem Datum der zuletzt erfasste), wahlweise je Einkaufsstätte. Er gilt für den Warenwert nach FM-S-7 und als Preisvorschlag beim Einbuchen (FM-BK-7, FM-SH-9). `product_barcode.last_price` bleibt der letzte Preis der Packung dieses Barcodes.
- **FM-PR-6** Preisverlauf: Für ein Lebensmittel und einen Zeitraum liefert das System die Einträge – je Einkaufsstätte unterscheidbar, Aktionspreise gekennzeichnet – und die Kennzahlen letzter, niedrigster, höchster und mittlerer Preis sowie die Veränderung gegenüber dem ersten Eintrag des Zeitraums. Angezeigt wird je Bestandseinheit oder umgerechnet auf die Einkaufseinheit (FM-U). Ein Eintrag in einer früheren Bestandseinheit wird umgerechnet, wenn eine Umrechnung besteht, sonst getrennt ausgewiesen.
- **FM-PR-7 (Kann)** Ein übergeordnetes Lebensmittel (FM-P-2) zeigt wahlweise die Einträge seiner untergeordneten mit, je Lebensmittel unterscheidbar, soweit die Bestandseinheiten umrechenbar sind.
- **FM-PR-8** Die Historie wird nicht gekürzt. Mit einem Lebensmittel (FM-P-8) werden seine Preiseinträge gelöscht. Gerichte (`kind = DISH`) haben keine Preise.
- **FM-PR-9** Rechte: Den Preisverlauf liest, wer das Lebensmittel lesen darf (`MASTERDATA_READ`); Preise von Hand erfassen und Einträge ausschließen verlangt `MASTERDATA_WRITE`.

---

## 4. Zustände, Aktionen, Zustandswechsel (FM-ST)

| Tabelle | Felder (Auszug) |
|---|---|
| `state` | `name` (z. B. „gekocht“), `color`, `active` |
| `action` | `name` (z. B. „Kochen“), `icon` (aus fester Auswahl), `default_state_id`, `active` |
| `product_transition` | `product_id`, `action_id`, `from_state_id` (leer = frisch), `to_state_id`, `due_mode` (KEEP, REPLACE, EARLIEST), `due_days`, `target_location_id`, `yield_factor` (Standard 1) |

- **FM-ST-1** Zustände und Aktionen sind frei pflegbar. Ein Zustandswechsel verbindet für **ein** Lebensmittel eine Aktion mit Ausgangs- und Zielzustand. Je Lebensmittel, Aktion und Ausgangszustand gibt es höchstens einen Wechsel.
- **FM-ST-2** Der Zustand hängt am Bestandssatz (`stock_entry.state_id`). Angezeigt wird „Lebensmittel, Zustand“ (z. B. „Ei, gekocht“). Stammdaten, Mindestbestand und Einkauf beziehen sich immer auf das Lebensmittel.
- **FM-ST-3** Eine Aktion wird bei einem Bestandssatz nur angeboten, wenn es für dessen Lebensmittel und aktuellen Zustand einen Wechsel gibt.
- **FM-ST-4** Ausführung für Menge x: Der Ausgangssatz sinkt um x (Teilmenge trennt). Es entsteht ein neuer Bestandssatz mit Zielzustand und Menge x × `yield_factor`. Neues Fälligkeitsdatum nach `due_mode`: KEEP = unverändert, REPLACE = heute + `due_days`, EARLIEST = das frühere von altem Datum und heute + `due_days`. Lagerort = `target_location_id`, sonst unverändert. Der neue Satz gilt als nicht geöffnet. Der Wert bleibt erhalten (Preis je Einheit = alter Wert ÷ neue Menge). Alle Vorschläge sind im Dialog änderbar.
- **FM-ST-5** Bestandssummen eines Lebensmittels enthalten alle Zustände; die Übersicht weist Zustände getrennt aus („13 Stück, davon 3 gekocht“).
- **FM-ST-6** Rezeptzutaten können einen Zustand verlangen (FM-R-3). Ohne Zustandsangabe werden nur frische Bestandssätze (ohne Zustand) herangezogen.

Beispiel: Eier, Aktion „Kochen“, frisch → gekocht, REPLACE 14 Tage, Ziel Kühlschrank. Drei von vier Eiern kochen: frischer Satz 4 → 1 Stück, neuer Satz „Ei, gekocht“ 3 Stück, MHD heute + 14 Tage.

---

## 5. Bestand (FM-S)

### Tabelle `stock_entry` (Bestandssatz)

`product_id`, `state_id`, `amount` (Bestandseinheit), `location_id`, `due_date` (MHD bzw. Verbrauchsdatum), `chill_from`, `purchased_on`, `price_per_unit`, `store_id`, `product_barcode_id`, `opened`, `opened_on`, `frozen_on`, `container_type_id`, `tare_weight`, `note`, `closed_at`, `external_ref`.

- **FM-S-1** Ein Bestandssatz ist eine Menge eines Lebensmittels mit einheitlichem Zustand, Lagerort, Fälligkeitsdatum und Öffnungszustand. Unterscheidet sich eines davon, sind es zwei Sätze.
- **FM-S-2** Sinkt die Menge auf 0, wird der Satz geschlossen (`closed_at`), nicht gelöscht. Geschlossene Sätze erscheinen nur im Journal. Negative Mengen sind nicht möglich.
- **FM-S-3** Status eines Satzes (berechnet, nicht gespeichert): `EXPIRED` (Fälligkeit < heute), `EXPIRING` (Fälligkeit ≤ heute + Vorlauf aus den Einstellungen, getrennt für MHD und Verbrauchsdatum), `TO_CHILL` (FM-CH-2), `OPENED`. Status eines Lebensmittels: `BELOW_MIN` (Summe < Mindestbestand; Geöffnetes zählt nach `opened_counts_as_missing` nicht mit), `OUT_OF_STOCK`.
- **FM-S-4** Vorschlagsreihenfolge für Entnahmen („zuerst verbrauchen“): geöffnete Sätze, dann frühestes Fälligkeitsdatum (ohne Datum zuletzt), dann ältestes Einkaufsdatum, dann kleinste Nummer. Der Benutzer kann jeden anderen Satz wählen.
- **FM-S-5** Bestandsübersicht filtert nach Suche (Name, Barcode), Lagerort, Lagerort-Typ, Produktgruppe, Zustand, Einkaufsstätte und Status; gruppiert wahlweise je Lebensmittel (mit aufklappbaren Sätzen) oder zeigt Sätze einzeln. Summen: Anzahl Lebensmittel, Sätze, Warenwert.
- **FM-S-6** Resteverwertung: alle offenen Bestandssätze an Lagerorten vom Typ `COOLING`, sortiert nach Fälligkeit, mit Kennzeichen geöffnet/Zustand/abgelaufen. Sätze mit überschrittenem **Verbrauchsdatum** werden mit dem Hinweis „entsorgen“ geliefert und nie als verwertbar. Diese Liste ersetzt die bisherige Restemeldung an den Wochenplan-Prompt und steht per REST bereit (API-STOCK).
- **FM-S-7** Warenwert = Menge × Preis je Einheit; ohne Preis gilt der letzte bekannte Preis des Lebensmittels (FM-PR-5), sonst 0.

### Zu kühlen ab (FM-CH)

- **FM-CH-1** Beim Einbuchen wird `chill_from` vorgeschlagen: `DAYS_BEFORE_DUE` → Fälligkeit − `chill_days`; `DAYS_AFTER_PURCHASE` → Einkaufsdatum + `chill_days`; `NONE` → leer. Das Datum ist am Bestandssatz änderbar.
- **FM-CH-2** Ein Satz ist „zu kühlen“ (`TO_CHILL`), wenn `chill_from` gesetzt ist, `chill_from` − Vorwarnzeit ≤ heute gilt und sein Lagerort den Typ `NORMAL` hat.
- **FM-CH-3** Mit dem Umlagern an einen Lagerort vom Typ `COOLING` oder `FREEZER` entfällt der Status von selbst; wird der Satz wieder an einen normalen Lagerort gelegt, lebt er wieder auf. Es gibt kein gesondertes „erledigt“-Kennzeichen.
- **FM-CH-4** Für jeden Satz, der den Status erreicht, entsteht einmalig ein Hinweis (FM-N) mit der Schnellaktion „in die Kühlung umlagern“ (Ziel: Verbrauchsort, wenn dieser ein Kühl-Lagerort ist, sonst Auswahl).

### Behälterarten und Tara (FM-CT)

Tabelle `container_type`: `name` (z. B. „Bügelglas 1 l“), `tare_weight` (Gramm), `capacity_amount` + `capacity_unit_id` (optional), `note`, `sort_order`, `active`.

- **FM-CT-1** Eine Behälterart ist ein Stammsatz mit Leergewicht. Sie steht für alle baugleichen Behälter; einzelne Behälter werden nicht geführt (keine Nummer, kein eigenes Etikett, keine Belegung).
- **FM-CT-2** Am Bestandssatz kann eine Behälterart gewählt werden; sie setzt dessen Tara. Die Tara bleibt am Satz überschreibbar (anderer Deckel, Sonderbehälter). Vorschlag beim Einbuchen: Behälterart des Lebensmittels, sonst dessen Tara, sonst leer. Umfüllen in einen anderen Behälter ist eine Änderung am Satz ohne Buchung.
- **FM-CT-3** Zum Wiegen gilt: **ein Behälter = ein Bestandssatz.** Die Tara gehört zum Satz, und Brutto − Tara ergibt nur dann dessen Menge, wenn sonst nichts im Behälter ist. Zwei Sätze in einem Behälter lassen sich nicht getrennt wiegen; wer zusammenschüttet, bucht deshalb „Mischen“ (FM-BK-14) und hat danach einen Satz mit einer Tara und einem Fälligkeitsdatum.
- **FM-CT-4** Beim Mischen gelten Behälterart und Tara des Zielsatzes (des Behälters, in den geschüttet wird). Beim Trennen erhält jeder Teil seine eigene Behälterart bzw. Tara. Beim Umlagern bleiben sie erhalten.
- **FM-CT-5** Ohne Tara ist das Wiegen nicht gesperrt: Die Inventur verlangt dann das Leergewicht (einmalig, wird gemerkt) oder die direkte Mengeneingabe.

---

## 6. Buchungen und Journal (FM-BK)

### Tabellen

| Tabelle | Felder (Auszug) |
|---|---|
| `stock_transaction` (ein Vorgang) | `type`, `key_id`, `occurred_at`, `user_id`, `source` (WEB, ANDROID, API, IMPORT, SYSTEM), `note`, `reference_type` + `reference_id` (Rezeptschritt, Kochvorgang, Einkaufsposition, Inventur), `reverses_transaction_id`, `reversed_by_transaction_id` |
| `stock_booking` (eine Zeile) | `transaction_id`, `product_id`, `stock_entry_id`, `amount` (mit Vorzeichen, Bestandseinheit), `unit_id` (Bestandseinheit zum Zeitpunkt), `entered_amount`, `entered_unit_id`, `price_per_unit`, `location_from_id`, `location_to_id`, `state_from_id`, `state_to_id`, `due_date_old`, `due_date_new`, `opened_old`, `opened_new` |

Buchungstypen: `PURCHASE` (Einkauf), `CONSUME` (Verbrauch), `SPOIL` (Verderb), `OPEN` (Öffnen), `TRANSFER` (Umlagern), `SPLIT` (Trennen), `MERGE` (Mischen), `STATE_CHANGE` (Zustandsänderung), `INVENTORY` (Inventur/Korrektur), `PRODUCE` (Ergebnis einlagern), `REVERSAL` (Storno).

### Allgemeine Regeln

- **FM-BK-1** Jede Benutzeraktion ist genau ein Vorgang mit einer oder mehreren Zeilen, gebucht in einer Transaktion. Bestandssätze werden ausschließlich über Vorgänge verändert (Ausnahme: Notiz, Behälterart und Tara am Satz).
- **FM-BK-2** Vorgänge und Zeilen werden nie geändert oder gelöscht.
- **FM-BK-3** Storno: Ein Vorgang wird als Ganzes durch einen Gegenvorgang (`REVERSAL`) aufgehoben, der jede Zeile umkehrt und die betroffenen Sätze in den vorherigen Zustand bringt. Storno ist nur möglich, wenn kein späterer, nicht stornierter Vorgang einen der betroffenen Sätze verändert hat; andernfalls Fehler `REVERSAL_BLOCKED` mit Liste der späteren Vorgänge. Ein Storno selbst ist nicht stornierbar; stattdessen wird neu gebucht.
- **FM-BK-4** Jeder Buchungstyp hat höchstens eine Schlüsselart (FM-K). Ist sie als Pflicht markiert, muss die Buchung einen Schlüssel tragen; sonst gilt der als Standard markierte Schlüssel als Vorschlag.
- **FM-BK-5** `occurred_at` ist der fachliche Zeitpunkt (Vorgabe: jetzt; rückdatierbar, nicht in die Zukunft). Offline erfasste Buchungen der App tragen den Zeitpunkt der Erfassung.
- **FM-BK-6** Buchungen aus der App und über die API tragen einen vom Client erzeugten Schlüssel (`Idempotency-Key`); eine Wiederholung mit demselben Schlüssel bucht nicht doppelt, sondern liefert das erste Ergebnis.

### Regeln je Buchungstyp

- **FM-BK-7 Einkauf** (`PURCHASE`): Eingabe Lebensmittel, Menge + Einheit (optional Barcode für die Umrechnung), Lagerort (Vorschlag Standard-Lagerort), Fälligkeit (Vorschlag heute + `default_due_days`), Kühlen ab (FM-CH-1), Preis (für die eingegebene Menge; gespeichert je Bestandseinheit), Einkaufsstätte, Einkaufsdatum. Es entsteht immer ein neuer Bestandssatz. Ist der Lagerort ein Gefrier-Lagerort, gilt FM-BK-12. Der Preis wird am Barcode als letzter Preis gemerkt und in den Preisverlauf geschrieben (FM-PR-2); fehlt die Eingabe, wird der letzte Preis des Lebensmittels an dieser Einkaufsstätte vorgeschlagen (FM-PR-5).
- **FM-BK-8 Verbrauch** (`CONSUME`): Eingabe Lebensmittel bzw. Bestandssatz, Menge + Einheit, optional Rezeptbezug. Ohne Satzwahl wird nach FM-S-4 entnommen; reicht ein Satz nicht, folgt der nächste (mehrere Zeilen). Reicht der Gesamtbestand nicht, Fehler `INSUFFICIENT_STOCK` mit verfügbarer Menge; der Dialog bietet „verfügbare Menge buchen“.
- **FM-BK-9 Verderb** (`SPOIL`): wie Verbrauch, aber immer für einen gewählten Bestandssatz; Schlüssel (Verderbgrund) ist in der Auslieferung Pflicht. Auswertung getrennt vom Verbrauch (Menge und Wert).
- **FM-BK-10 Öffnen** (`OPEN`): Für Menge x eines ungeöffneten Satzes; Teilmenge trennt. Der geöffnete Teil erhält `opened = true`, `opened_on = heute`, Fälligkeit = das frühere von alter Fälligkeit und heute + `due_days_after_open` (wenn gepflegt). Ist `move_on_open` gesetzt und ein Verbrauchsort gepflegt, wird der geöffnete Teil im selben Vorgang dorthin umgelagert (abwählbar).
- **FM-BK-11 Umlagern** (`TRANSFER`): Menge x eines Satzes an einen anderen Lagerort; Teilmenge trennt. Gibt es am Ziel einen in allen Merkmalen gleichen Satz, wird **nicht** automatisch zusammengeführt (das ist „Mischen“).
- **FM-BK-12 Gefrier-Regeln beim Einkauf und Umlagern**: Nach `FREEZER` (von außerhalb): Fälligkeit-Vorschlag heute + `due_days_after_freezing` (wenn gepflegt), `frozen_on = heute`; bei `freezable = false` Warnung mit Bestätigung. Aus `FREEZER` heraus: Vorschlag heute + `due_days_after_thawing` (wenn gepflegt), `frozen_on` wird geleert. Vorschläge sind änderbar.
- **FM-BK-13 Trennen** (`SPLIT`): Ein Satz wird in zwei oder mehr Teile zerlegt; die Summe der Teile ist die bisherige Menge. Teile erben alle Merkmale; je Teil sind Lagerort, „geöffnet“, Behälterart und Tara änderbar.
- **FM-BK-14 Mischen** (`MERGE`): Zwei oder mehr Sätze **desselben Lebensmittels und Zustands** werden zu einem. Der Benutzer wählt den Zielsatz (Vorgabe: größte Menge). Ergebnis: Menge = Summe; Fälligkeit = früheste (im Dialog wählbar: früheste, späteste oder ein eigenes Datum – etwa wenn ein kleiner alter Rest in eine neue Packung wandert); `chill_from` = frühestes; geöffnet, wenn einer geöffnet war (`opened_on` = frühestes); Einkaufsdatum = frühestes; Preis = mengengewichteter Durchschnitt; Lagerort wählbar (Vorgabe Zielsatz); Behälterart und Tara vom Zielsatz (FM-CT-4). Die übrigen Sätze werden geschlossen. Verschiedene Lebensmittel lassen sich nicht mischen.
- **FM-BK-15 Zustandsänderung** (`STATE_CHANGE`): nach FM-ST-4.
- **FM-BK-16 Inventur** (`INVENTORY`): Korrektur der Menge eines Satzes um eine Differenz oder Anlage eines gefundenen Satzes (FM-INV). Auch für Anfangsbestand (FM-P-6) und Einzelkorrektur aus der Bestandsübersicht („Menge korrigieren“, „MHD ändern“ als Korrektur mit Differenz 0 und geändertem Datum).
- **FM-BK-17 Ergebnis einlagern** (`PRODUCE`): Zugang eines Bestandssatzes aus einem Kochvorgang (FM-CK-9), mit Bezug auf den Kochvorgang.

### Journal

- **FM-BK-18** Das Journal zeigt Zeilen mit Vorgangsdaten, filterbar nach Zeitraum, Buchungstyp, Schlüssel, Lebensmittel, Lagerort, Benutzer, Quelle, „storniert“. Summen für den gefilterten Zeitraum: Zugang, Verbrauch, Verderb (Menge je Einheit und Wert). Export als CSV.

---

## 7. Schlüssel (FM-K)

| Tabelle | Felder |
|---|---|
| `key_type` (Schlüsselart) | `name`, `usage` (BOOKING = für Buchungen, PRODUCT = Kennzeichen an Lebensmitteln), `system` (mitgeliefert), `required` (Pflicht bei der Buchung) |
| `key_type_booking_type` | `key_type_id`, `booking_type` (je Buchungstyp höchstens eine Schlüsselart) |
| `booking_key` (Schlüssel) | `key_type_id`, `name`, `color` (Hex), `sort_order`, `is_default`, `active` |
| `product_key` | `product_id`, `key_id` (Kennzeichen eines Lebensmittels) |

- **FM-K-1** Schlüsselarten haben eine Bezeichnung und eine Verwendung. Arten für Buchungen gelten für einen oder mehrere Buchungstypen; Arten für Lebensmittel liefern Kennzeichen (FM-K-4). Schlüssel haben Bezeichnung und Farbe und werden überall als farbige Marke dargestellt.
- **FM-K-2** Mitgeliefert (umbenennbar, nicht löschbar): Einkaufsart (Einkauf: Wocheneinkauf, Einzelkauf, Geschenk, Anfangsbestand), Verbrauchsgrund (Verbrauch: Kochen, Snack, verschenkt, Sonstiges), Verderbgrund (Verderb, Pflicht: abgelaufen, Schimmel, heruntergefallen, schmeckt nicht, Sonstiges), Inventurgrund (Inventur, Pflicht: Zählkorrektur, Schwund, Fund, Anfangsbestand), Umlagerungsgrund (Umlagern, Trennen, Mischen, Öffnen), Zustandsgrund (Zustandsänderung), Stornogrund (Storno: Fehleingabe, doppelt gebucht, Sonstiges).
- **FM-K-3** Schlüssel mit Buchungen oder Lebensmitteln werden nur deaktiviert. Je Schlüsselart ist höchstens ein Schlüssel Standard.
- **FM-K-4** Kennzeichen an Lebensmitteln: Ein Lebensmittel kann beliebig viele Schlüssel aus Schlüsselarten der Verwendung `PRODUCT` tragen. Sie erscheinen als farbige Marken neben dem Namen (Bestandsübersicht, Detail, Massenpflege, Einkaufszettel, App), sind Filter in Bestandsübersicht, Massenpflege und API und lassen sich in der Massenpflege für mehrere Lebensmittel setzen. Mitgeliefert ist die Schlüsselart „Kennzeichen“ mit den Beispielen Grundvorrat, Notvorrat und Bio (umbenennbar, löschbar); weitere Arten sind frei anlegbar. Die Verwendung ist so angelegt, dass später weitere Ziele (z. B. Rezepte) dazukommen können.

---

## 8. Inventur (FM-INV)

| Tabelle | Felder (Auszug) |
|---|---|
| `inventory` | `number`, `scope_type` (LOCATION, PRODUCT, PRODUCT_GROUP), `scope_id`, `status` (OPEN, BOOKED, CANCELLED), `started_at`, `booked_at`, `key_id` |
| `inventory_line` | `inventory_id`, `stock_entry_id` (leer bei Fund), `product_id`, `location_id`, `expected_amount`, `counted_amount`, `gross_weight`, `tare_weight`, `status` (PENDING, COUNTED, MISSING, SKIPPED), `counted_at`, `counted_by`, Felder für Funde (`due_date`, `opened`, `state_id`) |

- **FM-INV-1** Eine Inventur umfasst alle offenen Bestandssätze eines Lagerorts, eines Lebensmittels oder einer Produktgruppe. Beim Start entsteht je Satz eine Zeile. Mehrere Inventuren können gleichzeitig offen sein, solange sich ihre Sätze nicht überschneiden.
- **FM-INV-2** Zählen: Ist-Menge direkt oder als Brutto − Tara (nur bei Gewichtseinheiten bzw. wenn in Gramm umrechenbar). Die Tara kommt vom Bestandssatz, sonst als Vorschlag von der Behälterart bzw. Tara des Lebensmittels (FM-CT-2), und wird beim Zählen am Satz gemerkt; die Behälterart ist in der Zählzeile wählbar. „= Soll“ übernimmt das Soll, „nicht da“ setzt Ist = 0.
- **FM-INV-3** Das Soll einer Zeile wird im Moment des Zählens aus dem Bestandssatz gelesen und gespeichert (`expected_amount`). Buchungen sind während der Inventur weiter möglich.
- **FM-INV-4** Nicht erfasste Bestände („Fund“) werden als Zeile ohne Bestandssatz ergänzt (Lebensmittel, Menge, Fälligkeit, geöffnet, Zustand).
- **FM-INV-5** Abschluss: Für jede gezählte Zeile wird die Differenz Ist − Soll (zum Zählzeitpunkt) als Inventurbuchung auf die **aktuelle** Menge angewendet; zwischenzeitliche Buchungen bleiben so erhalten. Würde die Menge negativ, wird auf 0 korrigiert und die Zeile im Ergebnis markiert. Funde erzeugen neue Bestandssätze. Nicht gezählte Zeilen bleiben unverändert (Rückfrage mit Anzahl vor dem Abschluss). Alles in einem Vorgang, also gemeinsam stornierbar.
- **FM-INV-6** Eine Inventur kann im Web begonnen und in der App fortgesetzt werden (und umgekehrt); der Zählstand liegt im Server.

---

## 9. Einkauf (FM-SH)

| Tabelle | Felder (Auszug) |
|---|---|
| `shopping_list` | `name`, `status` (OPEN, ARCHIVED), `is_default`, `meal_plan_id`, `shopping_date`, `archived_at` |
| `shopping_list_item` | `shopping_list_id`, `product_id` (leer = freier Text), `free_text`, `amount`, `unit_id`, `store_id`, `product_group_id` (bei freiem Text wählbar), `status` (TO_CHECK, OPEN, DONE, DISMISSED, BOOKED, SKIPPED), `source` (MANUAL, MEAL_PLAN, MIN_STOCK, RECEIPT), `hint` (wofür), `check_reason`, `amount_overridden`, `done_at`, `stock_transaction_id` |

- **FM-SH-1** Es kann mehrere offene Einkaufszettel geben (z. B. Wocheneinkauf und Drogerie); genau einer ist Standard. Neue Positionen, „Aus Wochenplan“, „Unter Mindestbestand“ und Aufrufe per REST ohne Zettelangabe landen auf dem Standardzettel; in den Oberflächen ist das Ziel wählbar. Wird der Standardzettel archiviert, wird der älteste offene Zettel Standard; gibt es keinen, entsteht ein leerer.
- **FM-SH-2** Eine Position ist ein Lebensmittel oder freier Text mit Menge und Einheit (Vorgabe: Einkaufseinheit, sonst Bestandseinheit). Gleiche Lebensmittel mit gleicher Einkaufsstätte werden beim Hinzufügen zusammengefasst (Mengen addiert, Hinweise verkettet).
- **FM-SH-3** Jede Position gehört zu einer Einkaufsstätte (Vorgabe aus dem Lebensmittel, sonst „ohne Zuordnung“). Positionen lassen sich ganz oder mit einer Teilmenge zu einer anderen Stätte verschieben; eine Teilmenge teilt die Position.
- **FM-SH-4** Anzeige je Einkaufsstätte, gruppiert nach Produktgruppen in der Reihenfolge nach FM-L-3, innerhalb der Gruppe alphabetisch; Abgehaktes am Gruppenende.
- **FM-SH-5** Abhaken setzt `DONE`, erneutes Tippen wieder `OPEN`. Mengenänderung jederzeit; bei Positionen aus dem Wochenplan wird `amount_overridden` gesetzt.
- **FM-SH-6** „Aus Wochenplan“ (auch per REST): Für alle frisch gekochten Mahlzeiten des Plans wird der Bedarf je Lebensmittel (und Zustand) in Bestandseinheit summiert. Abgezogen werden der verwertbare Bestand (ohne Sätze mit überschrittenem Verbrauchsdatum) und Mengen, die schon auf offenen Zetteln stehen. Was fehlt, kommt als Position mit Quelle `MEAL_PLAN` und Hinweis (Mahlzeiten) auf den Zettel, aufgerundet auf die Einkaufseinheit, wenn umrechenbar. Ein erneuter Lauf aktualisiert diese Positionen, ohne manuell geänderte Mengen (`amount_overridden`) und Erledigtes anzutasten.
- **FM-SH-7** Prüfliste „Vor dem Einkauf prüfen“ (`TO_CHECK`): Beim Lauf nach FM-SH-6 kommen statt fester Positionen auf die Prüfliste: Zutaten ohne Lebensmittel, nicht geführte Lebensmittel, nicht umrechenbare Mengen, sowie Lebensmittel in Stück-/Gebindeeinheiten, von denen höchstens 1 Einheit und diese geöffnet vorhanden ist. Jede Zeile nennt Grund und Bedarf („Curry Mi: 2 EL“). „Fehlt“ macht daraus eine offene Position, „ist da“ setzt `DISMISSED`. Die Prüfliste ist nach Lagerort-Typ des Verbrauchsorts gruppiert (Kühlung, Vorrat).
- **FM-SH-8** „Unter Mindestbestand“: Für alle Lebensmittel mit Status `BELOW_MIN` wird die Differenz zum Mindestbestand (abzüglich bereits notierter Mengen) mit Quelle `MIN_STOCK` ergänzt.
- **FM-SH-9** Verbuchen nach dem Einkauf: Für jede abgehakte Position mit Lebensmittel wird eine Einkaufsbuchung vorgeschlagen (Lagerort = Standard-Lagerort, Menge = Zettelmenge, Fälligkeit und Kühlen ab nach FM-BK-7). Je Zeile änderbar: Ist-Menge, Einheit, Lagerort, Fälligkeit, Kühlen ab, Preis; Zeilen lassen sich teilen (zwei Lagerorte). Ein gescannter Barcode ordnet die Zeile zu und setzt die Packungsgröße. Gebuchte Positionen erhalten `BOOKED` und den Verweis auf den Vorgang; abgehakte Positionen ohne Lebensmittel bleiben unverbucht (`SKIPPED`), mit Absprung „Lebensmittel anlegen“.
- **FM-SH-10** Nach dem Verbuchen wird der Zettel archiviert (abwählbar); offene Positionen wandern auf Wunsch auf einen neuen Zettel. Archivierte Zettel sind unveränderlich und im Archiv einsehbar (Datum, Positionen, Summe).
- **FM-SH-11** Die App hält offene Einkaufszettel lokal vor und arbeitet ohne Netz weiter (Abhaken, Menge, Verschieben, Hinzufügen). Änderungen werden als einzelne Operationen in einen Postausgang gelegt und beim nächsten Kontakt in Reihenfolge übertragen. Konfliktregel je Position: die spätere Änderung gewinnt; eine im Server inzwischen gelöschte oder gebuchte Position verwirft die lokale Änderung mit Hinweis.

### Kassenbon (FM-RC)

| Tabelle | Felder (Auszug) |
|---|---|
| `receipt` | `shopping_list_id`, `store_id`, `purchased_at` (Datum und Uhrzeit laut Bon), `total_amount`, `status` (DRAFT, CONFIRMED, DISCARDED), `stock_transaction_id`, `confirmed_at` |
| `receipt_file` | `receipt_id`, `position`, `file_id` (Foto oder PDF; mehrere Teile bei langen Bons) |
| `receipt_line` | `receipt_id`, `position`, `kind` (ARTICLE, DEPOSIT, DISCOUNT, OTHER), `raw_text`, `article_text`, `quantity` (Anzahl oder Gewicht laut Bon), `quantity_unit_id` (leer = Stück bzw. Packungen), `unit_price`, `discount_amount`, `line_amount` (gezahlter Betrag nach Rabatt, ohne Pfand), `product_id`, `product_barcode_id`, `shopping_list_item_id`, `match` (ALIAS, SUGGESTED, MANUAL, NONE), `decision` (BOOK, PRICE_ONLY, IGNORE; leer = offen), `booked_amount` + `booked_unit_id` |
| `receipt_alias` | `store_id`, `article_key` (normalisierter Artikeltext), `product_id`, `product_barcode_id` (Packung, soweit bekannt) |

- **FM-RC-1** Ein Kassenbon wird erfasst als Foto (App), als Datei (Web: JPEG, PNG oder PDF, bei langen Bons mehrere Teile in Reihenfolge) oder als bereits strukturierte Zeilen über die API (API-SCRIPT-5). Er gehört zu einer Einkaufsstätte und zu genau einem Einkaufszettel – wählbar unter den offenen und den in den letzten 14 Tagen archivierten; Vorgabe ist der Zettel mit den meisten Treffern, sonst der Standardzettel. Status: `DRAFT` (erfasst, in Bearbeitung), `CONFIRMED` (übernommen), `DISCARDED`. Ein Entwurf lässt sich auf einem anderen Gerät fortsetzen (in der App fotografiert, am PC übernommen).
- **FM-RC-2** Texterkennung (E15): Bilder werden im Gerät erkannt – in der App mit dem gebündelten Modell, im Web im Browser –, ohne Cloud-Dienst. Ein PDF mit Textebene (digitaler Bon) liest der Server direkt aus; ein PDF ohne Text wird mit Hinweis abgelehnt. Der Server erhält die Datei und die erkannten Textstücke mit ihrer Lage auf dem Bild. Das Zusammensetzen zu Zeilen und die Deutung (FM-RC-3) geschehen nur im Server, für alle Wege gleich.
- **FM-RC-3** Deutung: Kopf (Einkaufsstätte über den Erkennungstext nach FM-L-4, Datum, Uhrzeit), Artikelzeilen (Artikeltext, Anzahl oder Gewicht, Einzelpreis, Betrag), Mengen- und Gewichtszeilen, die zu einem Artikel gehören („3 x 0,89“, „0,486 kg x 2,99 EUR/kg“), Pfand und Leergut, Rabatte und die Summe. Die Erkennungswörter (Summe, Pfand, Rabatt …) sind je Sprache einstellbar (FM-SET). Ein Rabatt gehört zur Artikelzeile davor; Rabatte auf den ganzen Einkauf (Coupon, Treuepunkte) werden ausgewiesen, aber nicht auf Artikel verteilt. Was sich nicht deuten lässt, bleibt als Zeile „Sonstiges“ sichtbar und lässt sich von Hand zur Artikelzeile machen; nichts wird stillschweigend verworfen. Alles nach der Summe (Zahlung, Karte, Kassendaten) wird nicht als Text gespeichert.
- **FM-RC-4** Prüfungen: Anzahl × Einzelpreis muss den Betrag der Zeile ergeben, die Summe der Zeilen die Bonsumme. Abweichungen werden an der Zeile bzw. am Bon markiert (Hinweis auf einen Lesefehler), sperren aber nichts. Ein zweiter Bon mit gleicher Stätte, gleichem Zeitpunkt und gleicher Summe führt zur Rückfrage „schon erfasst“.
- **FM-RC-5** Zuordnung Artikeltext → Lebensmittel als Vorschlag in dieser Reihenfolge: Alias der Einkaufsstätte, Alias einer anderen Stätte, Positionen des Zettels dieser Stätte nach Namensähnlichkeit, Lebensmittelnamen nach Ähnlichkeit. Ein Treffer über einen Alias gilt als sicher; ein Treffer über Ähnlichkeit ist als unsicher markiert und muss bestätigt werden. Zuordnen lässt sich auch über die Suche oder den Scan des Barcodes bzw. QR-Etiketts der Ware.
- **FM-RC-6** Aliasse (`receipt_alias`): Bestätigt oder ändert der Benutzer eine Zuordnung, merkt sich das System „Artikeltext dieser Stätte → Lebensmittel“, bei Zuordnung über einen Barcode auch die Packung. Der Artikeltext wird dafür normalisiert (Groß- und Kleinschreibung, Leerzeichen, Satzzeichen). Je Stätte und Artikeltext gibt es einen Alias; er ist pflegbar (W10.4).
- **FM-RC-7** Menge und Preis: Bei Gewichtsware gilt das Gewicht des Bons. Sonst ist die Menge Anzahl × Packungsinhalt – aus dem Barcode des Alias (FM-P-4), ersatzweise aus der Einkaufseinheit des Lebensmittels; sie ist änderbar. Preis je Bestandseinheit = Betrag der Zeile (nach Rabatt, ohne Pfand) ÷ Menge in Bestandseinheit. Fehlt die Umrechnung, wird kein Preis übernommen; die Zeile nennt den Grund und führt zur Umrechnungspflege.
- **FM-RC-8** Vergleich mit dem Einkaufszettel in vier Gruppen: (a) auf Zettel und Bon – mit notierter und gekaufter Menge, Abweichungen markiert; (b) auf dem Bon, nicht auf dem Zettel; (c) auf dem Zettel, nicht auf dem Bon; (d) Bonzeilen ohne Lebensmittel. Pfand, Rabatte und Sonstiges stehen getrennt darunter.
- **FM-RC-9** Übernehmen in einer Transaktion; je Artikelzeile mit Lebensmittel eine Entscheidung: „buchen“ – Einkaufsbuchung nach FM-SH-9 mit Menge und Preis vom Bon (nur geführte Lebensmittel; Vorgabe, wenn die Position noch nicht gebucht ist), „nur Preis“ – Preiseintrag ohne Buchung (FM-PR-3; Vorgabe für nicht geführte Lebensmittel und für schon gebuchte Positionen) oder „ignorieren“. Positionen der Gruppe (a) werden dabei erledigt wie in FM-SH-9, Zeilen der Gruppe (b) kommen als Position mit Quelle `RECEIPT` auf den Zettel, Positionen der Gruppe (c) bleiben offen (FM-SH-10). Einkaufsdatum und Einkaufsstätte kommen vom Bon. Zeilen der Gruppe (d) bleiben ohne Wirkung; „Lebensmittel anlegen“ führt zur Neuanlage und zurück zur Zeile.
- **FM-RC-10** Ohne Bestätigung wird nichts gebucht und kein Preis übernommen. Wird der Einkaufsvorgang storniert (FM-BK-3), geht der Bon zurück auf `DRAFT` und alle seine Preiseinträge entfallen.
- **FM-RC-11** Die Dateien liegen in der Dateiablage (E6). Nach dem Übernehmen werden sie für die eingestellte Frist aufbewahrt (Vorgabe 90 Tage; wählbar „sofort löschen“ und „dauerhaft“) und danach gelöscht, beim Verwerfen sofort. Zeilen und Preise bleiben erhalten.
- **FM-RC-12** Archiv: Übernommene Bons sind mit Stätte, Datum, Summe, Zeilen, Zuordnungen und dem Verweis auf Einkaufszettel und Buchungsvorgang einsehbar; das Archiv der Einkaufszettel (FM-SH-10) zeigt den zugehörigen Bon.
- **FM-RC-13** Rechte: Bons lesen mit `SHOPPING_READ`; erfassen, zuordnen und Preise übernehmen mit `SHOPPING_WRITE`; Zeilen buchen zusätzlich mit `STOCK_BOOK`.

---

## 10. Rezepte (FM-R)

Grundlage ist das Modell der Cookbook-App (Rezept, Zutaten, Schritte, Kategorien, Varianten, Notizen, Portionenumrechnung über `{{…}}`-Marken), erweitert um die Verbindung zum Lebensmittelstamm.

| Tabelle | Felder (Auszug) |
|---|---|
| `recipe` | `title`, `description`, `servings`, Nährwerte je Portion (`kcal`, `protein_grams`, `carbs_grams`, `fat_grams`), `kind` (STANDARD, MEAL_PLAN), `base_recipe_id`, `source_type`, `source_ref`, `source_url`, `result_product_id` (Gericht als Lebensmittel, FM-CK-9), `picture_file_id` |
| `category`, `recipe_category` | wie Cookbook |
| `ingredient` | `recipe_id`, `position`, `quantity`, `unit_text`, `unit_id`, `name`, `note`, `product_id`, `state_id`, `mapping_status` (MAPPED, UNMAPPED, FREE) |
| `step` | `recipe_id`, `position`, `text`, `duration_minutes` |
| `step_ingredient` | `step_id`, `ingredient_id`, `mode` (FULL, PARTIAL, REST, REFERENCE), `quantity`, `unit_id` |
| `ingredient_alias` | `normalized_name` (eindeutig), `product_id`, `state_id`, `free` (bewusst ohne Lebensmittel) |
| `step_note` | `recipe_id`, `step_id`, `step_text_snapshot`, `text`, `audio_file_id`, `audio_expires_at`, `text_reviewed`, `input_method` (TYPED, DICTATED), `cooking_session_id` |

- **FM-R-1** Rezepte werden von Hand angelegt, importiert (FM-R-7) oder per REST gesendet. Schritte sind einzelne Handgriffe mit optionaler Dauer.
- **FM-R-2** Eine Zutat hat immer ihren Rezepttext (`name`, Menge, Einheit als Text). Zusätzlich ist sie entweder einem Lebensmittel zugeordnet (`MAPPED`), bewusst ohne Lebensmittel (`FREE`, z. B. Wasser, Salz) oder noch offen (`UNMAPPED`). Rezepte mit offenen Zutaten sind vollständig benutzbar; offene Zutaten buchen nichts.
- **FM-R-3** Eine zugeordnete Zutat kann einen Zustand verlangen („Ei, gekocht“). Die Einheit der Zutat wird einer Mengeneinheit zugeordnet, wenn der Text einer Bezeichnung oder Abkürzung entspricht.
- **FM-R-4** Zuordnung über Aliasse: Der normalisierte Zutatenname (Kleinschreibung, ohne Klammerzusätze und Mengenwörter, Umlaute vereinheitlicht) wird gegen `ingredient_alias` und Lebensmittelnamen (auch Singular/Plural) geprüft. Nur ein exakter Treffer ordnet automatisch zu. Ähnliche Namen werden als Vorschlag mit Prozentwert angeboten, aber nie automatisch übernommen.
- **FM-R-5** Jede Entscheidung in der Liste „Offene Zutaten-Zuordnungen“ (zuordnen, Lebensmittel anlegen, ohne Lebensmittel) gilt für alle Rezepte mit diesem normalisierten Namen und wird als Alias gemerkt. Die Liste zeigt je Name die betroffenen Rezepte und lässt sich als Ganzes abarbeiten.
- **FM-R-6** Schnellabsprung: Aus Rezept-Editor und Zuordnungsliste öffnet „Lebensmittel anlegen“ die Neuanlage mit vorbelegtem Namen und kehrt nach dem Speichern mit gesetzter Zuordnung zurück; ungespeicherte Eingaben im Editor bleiben erhalten.
- **FM-R-7** Import wie in Cookbook: Webseiten mit schema.org-Rezeptdaten, eingefügter Text (Zutaten/Schritte werden erkannt), sowie PDF/Screenshot über Claude Code, das JSON nach `schema/recipe.schema.json` an die API sendet. Nach jedem Import läuft die Zuordnung (FM-R-4); die Antwort nennt die offenen Zutaten.
- **FM-R-8** Zutat je Schritt (`step_ingredient.mode`): `FULL` (ganze Zutat wird in diesem Schritt verbraucht), `PARTIAL` (Teilmenge), `REST` (was nach den Teilmengen übrig ist), `REFERENCE` (nur Anzeige, keine Buchung). Vorgabe beim Anlegen und beim Import alter Daten: erste Nennung `FULL`, weitere `REFERENCE`. Zutaten, die in keinem Schritt buchend vorkommen, werden beim Rezeptabschluss gebucht.
- **FM-R-9** Varianten („Variante ableiten“) und der Vergleich der Zutaten mit dem Basisrezept bleiben wie in Cookbook.
- **FM-R-10** Die Bibliothek zeigt je Rezept, wie viele zugeordnete Zutaten für die Standard-Portionenzahl vorrätig sind, und filtert „mit Bestand kochbar“.
- **FM-R-11** Das JSON-Schema für Rezepte bleibt abwärtskompatibel zu Cookbook (`ingredientPositions` wird nach FM-R-8 übersetzt) und wird um `steps[].ingredients[{position, mode, quantity, unit}]` sowie optional `ingredients[].product` (Name oder Nummer) und `ingredients[].state` erweitert.

---

## 11. Wochenplan (FM-MP)

| Tabelle | Felder (Auszug) |
|---|---|
| `meal_plan` | `week_start`, `week_end`, `version` |
| `meal_plan_entry` | `meal_plan_id`, `entry_date`, `slot` (BREAKFAST, LUNCH, SNACK, DINNER), `servings`, `recipe_id` **oder** `free_text` **oder** `leftover_of_entry_id` |

- **FM-MP-1** Ein Wochenplan gilt für eine Woche (Beginn nach Einstellung, Vorgabe Samstag). Je Tag und Mahlzeit gibt es höchstens einen Eintrag: ein Rezept mit Portionen, ein freier Text („Brotzeit“) oder der Rest einer anderen Mahlzeit desselben Plans.
- **FM-MP-2** Erstellung in der Oberfläche durch Ziehen von Rezepten in die Zellen; Einträge lassen sich verschieben, kopieren, entfernen; „Woche kopieren“ übernimmt einen Plan in eine andere Woche.
- **FM-MP-3** `PUT /api/v1/meal-plans/{weekStart}` nimmt einen ganzen Plan entgegen (Format wie Cookbook, `schema/meal-plan.schema.json`): mitgeschickte Rezepte werden als `kind = MEAL_PLAN` getrennt von der Sammlung angelegt, ein erneuter Aufruf aktualisiert den Plan, Notizen und Kochvorgänge bleiben erhalten. „In Rezeptsammlung übernehmen“ kopiert ein Planrezept.
- **FM-MP-4** Je Eintrag wird die Verfügbarkeit angezeigt (alles vorrätig / n fehlen). Die Summen berücksichtigen, dass mehrere Mahlzeiten dasselbe Lebensmittel brauchen (in Reihenfolge der Tage).
- **FM-MP-5** „Einkaufszettel erzeugen“ führt FM-SH-6/7 für den Plan aus.
- **FM-MP-6** Der Plan zeigt, welche ablaufenden Bestände er verbraucht und welche offen bleiben (Grundlage: Bestandssätze mit Status `EXPIRING`/`EXPIRED` und Resteverwertung). Rezeptvorschläge lassen sich danach sortieren, wie viele solcher Bestände sie verbrauchen.
- **FM-MP-7** Die Wochenübersicht in Web und App entspricht der Cookbook-App: Tage mit Mahlzeiten, Reste als Verweis, Absprung zum Kochen.
- **FM-MP-8** Reste-Mahlzeiten und eingelagerte Gerichte: Ein Eintrag „Rest von …“ zeigt, ob das Gericht dazu im Bestand liegt (FM-CK-9), mit Lagerort und Verbrauchsdatum. „Gegessen“ am Eintrag schlägt die Verbrauchsbuchung der Portionen aus diesem Bestand vor und hakt die Mahlzeit ab.

---

## 12. Kochen (FM-CK)

| Tabelle | Felder (Auszug) |
|---|---|
| `cooking_session` | `recipe_id`, `meal_plan_entry_id`, `servings`, `status` (ACTIVE, FINISHED, CANCELLED), `started_at`, `finished_at`, `user_id` |
| `cooking_session_step` | `cooking_session_id`, `step_id`, `completed_at`, `stock_transaction_id` |
| `cooking_session_ingredient` | `cooking_session_id`, `ingredient_id`, `required_amount` (Bestandseinheit), `booked_amount`, `skipped` |

- **FM-CK-1** „Kochen“ startet einen Kochvorgang für ein Rezept mit einer Portionenzahl (Vorgabe aus Wochenplan bzw. Rezept). Mengen der Zutaten und `{{…}}`-Marken in den Schritten werden mit dem Faktor Portionen ÷ Rezeptportionen umgerechnet. Der Vorgang liegt im Server und kann auf einem anderen Gerät fortgesetzt werden.
- **FM-CK-2** Der Bedarf je Zutat wird in die Bestandseinheit des Lebensmittels umgerechnet (FM-U-3). Ist das nicht möglich, bleibt die Zutat „nicht umrechenbar“: Sie wird angezeigt, die Buchung verlangt eine von Hand eingegebene Menge oder wird übersprungen.
- **FM-CK-3** Schritt abschließen: Für alle Zutaten des Schritts mit Modus `FULL`, `PARTIAL` oder `REST`, die noch nicht (vollständig) gebucht sind, schlägt das System Verbrauchsbuchungen vor (Satzwahl nach FM-S-4, Zustand nach FM-ST-6). Der Benutzer sieht den Vorschlag vor dem Buchen und kann je Zutat Menge und Bestandssatz ändern oder „nicht buchen“ wählen. Bestätigen bucht alle Zeilen als einen Vorgang mit Bezug auf Schritt und Kochvorgang und markiert den Schritt als erledigt.
- **FM-CK-4** In der Zutatenübersicht und am Schritt stehen je Zutat die Piktogramm-Aktionen bereit: Verbrauch (sofort abbuchen), Öffnen (mit Umlagern an den Verbrauchsort), Verderb, Zustand ändern (wenn gepflegt), Storno der eigenen Buchung. Was hier gebucht wurde, zählt als `booked_amount` und wird beim Schrittabschluss nicht noch einmal vorgeschlagen (nur eine verbleibende Restmenge).
- **FM-CK-5** Angebrochene Gebinde: Wird aus einem ungeöffneten Bestandssatz nur ein Teil verbraucht, bietet der Abschluss an, den Rest als geöffnet zu markieren und an den Verbrauchsort umzulagern (Vorgabe nach `move_on_open`).
- **FM-CK-6** Fehlt Bestand, wird die verfügbare Menge vorgeschlagen und der Fehlbetrag angezeigt; der Schritt lässt sich trotzdem abschließen.
- **FM-CK-7** Schritte können in beliebiger Reihenfolge abgeschlossen und wieder geöffnet werden; das Wiederöffnen storniert die Buchungen des Schritts (Rückfrage).
- **FM-CK-8** Rezept abschließen: Sind Schritte offen oder Zutaten ungebucht, erscheint die Rückfrage mit der Liste der ausstehenden Buchungen und „Alle abschließen“. Danach ist der Vorgang `FINISHED`; im Wochenplan gilt die Mahlzeit als gekocht. „Abbrechen“ beendet den Vorgang und lässt bereits Gebuchtes stehen (mit Angebot, es zu stornieren).
- **FM-CK-9** Ergebnis einlagern: Der Rezeptabschluss fragt „gekocht n Portionen, davon einlagern m“. Vorgabe für m: die Portionen der Reste-Mahlzeiten, die im Wochenplan auf diese Mahlzeit verweisen, sonst 0. Bei m > 0 entsteht ein Zugang (`PRODUCE`, FM-BK-17) des Gerichts als Bestandssatz – z. B. „Mung Dal mit Spinat, 2 Portionen, Kühlschrank, zu verbrauchen bis …“.
  - Das Gericht ist ein Lebensmittel der Art `DISH`, verknüpft mit dem Rezept (`result_product_id`). Fehlt es, legt der Abschluss es mit einer Bestätigung an: Name wie das Rezept, Produktgruppe „Gerichte“, Bestandseinheit Portion, Fälligkeitsart Verbrauchsdatum, Haltbarkeit und Lagerort aus den Einstellungen (Vorgabe 3 Tage, Kühl-Lagerort), Nährwerte je Portion aus dem Rezept.
  - Lagerort, Verbrauchsdatum und Behälterart sind im Abschluss änderbar; Einlagern im Gefrier-Lagerort folgt FM-BK-12. Der Wert des Satzes ist der Wert der Verbrauchsbuchungen des Kochvorgangs, anteilig auf die eingelagerten Portionen.
  - Gerichte haben keinen Mindestbestand, erscheinen nicht in der Bedarfsermittlung und nicht in der Lebensmittel-Auswahl des Einkaufszettels; in Bestandsübersicht, Resteverwertung (FM-S-6), Buchungen und Journal verhalten sie sich wie jedes Lebensmittel.
- **FM-CK-10** Timer: beliebig viele, je mit Name, Dauer, Start, Pause, Zurücksetzen, Löschen. Ein Schritt mit Dauer bietet „Timer starten“ mit vorbelegtem Namen und Bezug zum Schritt. Bei Ablauf: Signalton, Meldung, Sprung zum Schritt. Timer laufen im Gerät weiter, wenn die Ansicht gewechselt wird; im Web überstehen sie ein Neuladen (Endzeit im Browserspeicher), in der App das Sperren und Schließen (Alarm).
- **FM-CK-11** Notizen: zu einem Schritt oder zum ganzen Rezept, getippt oder gesprochen. **Die Notiz ist immer Text.** Gesprochenes wandelt die Spracherkennung des Geräts in Text; er wird vor dem Speichern angezeigt und lässt sich korrigieren. Weil die Erkennung in der Küche nicht fehlerfrei ist, wird die Aufnahme (AAC/M4A, höchstens 3 Minuten) als befristete Sicherung mitgespeichert: Sie ist an der Notiz abspielbar, bis der Text als geprüft bestätigt wird oder die Aufbewahrungsfrist abläuft (Einstellung: nie speichern / n Tage, Vorgabe 14 / immer), und wird dann gelöscht. Liefert die Erkennung nichts, bleibt die Aufnahme bis zur Prüfung erhalten und die Notiz ist als „noch abzutippen“ markiert. Notizen sind später am Rezept und im Wochenplan-Eintrag abrufbar und lassen sich löschen. Wird ein Schritt geändert oder gelöscht, bleibt die Notiz mit dem damaligen Schritttext erhalten.

---

## 13. Hinweise (FM-N)

| Tabelle | Felder |
|---|---|
| `notification` | `type` (TO_CHILL, EXPIRING, EXPIRED, BELOW_MIN, UNMAPPED_INGREDIENTS), `stock_entry_id` / `product_id`, `created_at`, `mailed_at`, `resolved_at` |
| `notification_read` | `notification_id`, `user_id`, `read_at` |

- **FM-N-1** Ein Lauf (stündlich und nach jeder Buchung für die betroffenen Sätze) erzeugt Hinweise, sobald ein Status erstmals erreicht wird, und setzt `resolved_at`, sobald er entfällt (umgelagert, verbraucht, aufgefüllt).
- **FM-N-2** Kanäle je Ereignis einstellbar: Oberfläche (Glocke und Startseite), E-Mail, App-Meldung. E-Mail als tägliche Sammelmail zur eingestellten Uhrzeit; „zu kühlen“ wahlweise zusätzlich sofort. Empfänger sind die dafür markierten Benutzer; jeder kann Ereignisse in seinem Profil abbestellen.
- **FM-N-3** Die App holt offene Hinweise im Hintergrund ab (WorkManager, etwa alle 30 Minuten und beim Öffnen) und zeigt sie als Systemmeldung mit Schnellaktion.
- **FM-N-4** E-Mail-Texte kommen aus `ui_text` in der Sprache des Empfängers.

---

## 14. Einstellungen (FM-SET)

`setting` (`key`, `value`, `scope` GLOBAL/USER, `user_id`). Alle Einstellungen sind in der Oberfläche pflegbar (W23); nur Infrastruktur (Datenbank, Port, Schlüssel für die Verschlüsselung, Erst-Administrator) kommt aus Umgebungsvariablen.

| Gruppe | Einstellungen |
|---|---|
| Allgemein | Standardsprache, Zeitzone, Währung, Wochenbeginn, Farbschema-Vorgabe |
| Bestand & Haltbarkeit | Vorlauf „läuft ab“ für MHD und Verbrauchsdatum, Vorwarnzeit „zu kühlen“, Vorgaben für neue Lebensmittel (Einheit, Lagerort), Aufrunden auf Einkaufseinheit beim Bedarf |
| Einkauf | Erkennungswörter für Kassenbons je Sprache (FM-RC-3), Aufbewahrung der Bondateien (FM-RC-11), Zeitraum-Vorgabe des Preisverlaufs (FM-PR-6) |
| Benachrichtigungen | SMTP, Absender, Uhrzeit Sammelmail, Kanäle je Ereignis, Empfänger |
| Barcode-Suche | Anbieter aktiv/Reihenfolge, Zugangsdaten je Anbieter, frei konfigurierbare Anbieter (FM-BC-6), Zeitlimit |
| Etiketten | Etikettenformate (FM-QR-5), Vorgabeformat |
| Kochen | Aufbewahrung von Sprachaufnahmen (FM-CK-11), Haltbarkeit und Lagerort eingelagerter Gerichte (FM-CK-9) |
| Benutzer & Rollen | W24 |
| Sprachen & Texte | W25 |
| Import | Grocy, Cookbook (W26) |
| System | Version, Datenbank, Sicherung (Hinweis auf Container), Protokoll der Importe |
| je Benutzer | Sprache, Farbschema, Hinweise, gemerkte Filter und Spalten |

---

## 15. Import (FM-IMP)

- **FM-IMP-1** Tabelle `import_mapping` (`source` GROCY/COOKBOOK, `entity`, `external_id`, `internal_id`): Jeder importierte Datensatz merkt sich seine Herkunft. Ein erneuter Import aktualisiert oder überspringt (wählbar) und legt nichts doppelt an.
- **FM-IMP-2** Grocy wird über seine REST-API gelesen (Adresse, API-Schlüssel), nie verändert. Ablauf: Verbindung prüfen → Vorschau mit Anzahl neu/ändern und Hinweisen → Import in einer Transaktion je Stufe → Protokoll.
- **FM-IMP-3** Abbildung Grocy → GrocMan:

| Grocy | GrocMan | Anmerkungen |
|---|---|---|
| `quantity_units` | `unit` | vorhandene Einheiten gleichen Namens werden zugeordnet statt neu angelegt |
| `quantity_unit_conversions` | `unit_conversion` | global bzw. je Lebensmittel |
| `locations` | `location` | `is_freezer` → `FREEZER`; welche Lagerorte `COOLING` sind, fragt die Vorschau ab |
| `shopping_locations` | `store` | ohne Logo |
| `product_groups` | `product_group` | Reihenfolge alphabetisch als Start |
| `products` | `product` | alle Felder mit Entsprechung (Einheiten, Lagerorte, Mindestbestand, Haltbarkeiten, Fälligkeitsart, Verbrauchsort, Umlagern beim Öffnen, Tara, Übergeordnetes, Einkaufsstätte, Bild); Kalorien werden zum Brennwert mit Bezugsmenge „1 Bestandseinheit“ (FM-NU-2); die Grocy-Nummer bleibt für alte Etiketten auflösbar (FM-QR-7); Felder für Grocys Etikettendrucker entfallen und werden im Protokoll genannt |
| `product_barcodes` | `product_barcode` + barcode-spezifische Umrechnung | Menge und Einheit des Barcodes werden zur Umrechnung |
| `stock` | `stock_entry` | Menge, Fälligkeit, Lagerort, geöffnet, Preis, Einkaufsdatum, Einkaufsstätte; kein Journalvorgang je Satz, sondern ein Importvorgang |
| `stock_log` | `stock_transaction` / `stock_booking` | Typen werden umgeschlüsselt (purchase, consume, spoiled → SPOIL, transfer, inventory-correction, product-opened, stock-edit → INVENTORY); Quelle `IMPORT`; importierte Vorgänge sind nicht stornierbar; Einkäufe mit Preis erzeugen Preiseinträge mit Quelle `IMPORT` (FM-PR-2) |
| `shopping_lists`, `shopping_list` | `shopping_list`, `shopping_list_item` | |
| `recipes`, `recipes_pos`, `meal_plan` | optional | nur wenn in Grocy gepflegt; die Rezepte des Haushalts kommen aus Cookbook |
| chores, batteries, tasks, equipment, userfields | – | nicht Teil von GrocMan |

- **FM-IMP-4** Cookbook wird über seine REST-API gelesen: Kategorien, Rezepte (mit Varianten, Quelle, Nährwerten), Wochenpläne, Notizen. Die Vorrats-Zuordnungen des Kochbuchs (Zutatname → Grocy-Produkt bzw. „nicht geführt“) werden über `import_mapping` zu Aliassen auf GrocMan-Lebensmittel; deshalb zuerst Grocy, dann Cookbook importieren. Das Kochprotokoll wird nicht übernommen.
- **FM-IMP-5** Jeder Importlauf schreibt ein Protokoll (Zeit, Benutzer, Zähler je Tabelle, Warnungen), einsehbar unter Einstellungen › System.

---

## 16. Benutzer, Dateien, Texte (technische Tabellen)

| Tabelle | Zweck |
|---|---|
| `app_user`, `role`, `role_permission`, `user_role` | Benutzer, Rollen, Rechte (Q-SEC-5) |
| `access_token` | persönliche Zugriffstoken (Hash, Bezeichnung, zuletzt benutzt, Ablauf) |
| `language`, `ui_text` | Sprachen und Texte (Q-I18N) |
| `stored_file` | Dateien (Typ, Größe, Prüfsumme, Inhalt) |
| `idempotency_record` | bereits verarbeitete Client-Schlüssel (FM-BK-6), 30 Tage aufbewahrt |
| `barcode_provider`, `barcode_lookup_cache` | Anbieter der Barcode-Suche mit Einstellungen und Zwischenspeicher (FM-BC) |
| `label_format`, `container_type`, `product_key` | siehe FM-QR, FM-CT, FM-K-4 |
| `import_mapping`, `import_run` | siehe FM-IMP |
