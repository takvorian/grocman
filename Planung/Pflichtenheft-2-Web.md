# GrocMan – Pflichtenheft Teil 2: Web-Oberfläche

Zurück zur [Übersicht](Pflichtenheft.md) · Fachregeln: [Teil 1](Pflichtenheft-1-Fachmodell.md)

Die Web-Oberfläche enthält **jede** Funktion des Systems. Die Skizzen zeigen Aufbau und Inhalte, nicht das endgültige Design. Fachregeln stehen in Teil 1 und werden hier nur verwiesen (`FM-…`).

## 0. Gemeinsamer Rahmen (W00)

- **W00.1** Aufbau: Navigation links, Kopfzeile mit Pfad, globaler Suche, Hinweis-Glocke, Sprachumschalter und Benutzermenü, darunter der Inhalt. Unter 1.024 px klappt die Navigation zu einem Menü ein.
- **W00.2** Navigation: Start · Bestand · Buchen (Verbrauch, Verderb, Öffnen, Umlagern, Trennen, Mischen, Zustand, Einkauf einbuchen) · Einkauf · Inventur · Rezepte · Wochenplan · Journal · Stammdaten (Lebensmittel, Mengeneinheiten, Lagerorte & Behälter, Aktionen & Zustände, Einkaufsstätten, Produktgruppen, Schlüssel, Etiketten) · Einstellungen. Punkte ohne Leserecht werden ausgeblendet.
- **W00.3** Sprachumschalter wechselt sofort alle Texte, Zahlen- und Datumsformate (Q-I18N-3); die Wahl wird am Benutzer gespeichert.
- **W00.4** Globale Suche: Tippen sucht Lebensmittel und Rezepte; ein Barcode oder der QR-Code eines Lebensmittels (auch vom Handscanner, FM-QR-2) öffnet das Lebensmittel mit den Schnellaktionen bzw. bei unbekanntem Barcode die Neuanlage (W05). Jede Lebensmittel-Auswahl in den Dialogen nimmt Barcode und QR-Code ebenso an.
- **W00.5** Glocke: offene Hinweise (FM-N) mit Schnellaktion; Zähler in der Kopfzeile.
- **W00.6** Tabellen: Sortieren per Spaltenkopf, Spaltenauswahl, Seitenweises Laden, CSV-Export; Filter und Spalten werden je Benutzer gemerkt (Q-UX-2).
- **W00.7** Formulare prüfen beim Verlassen des Feldes und beim Speichern; Fehler stehen am Feld. Ungespeicherte Änderungen führen beim Verlassen der Seite zu einer Rückfrage.
- **W00.8** Nach jeder Buchung: Bestätigung mit „Rückgängig“ (Q-UX-5).
- **W00.9** Buchungs-Piktogramme (überall gleich): 🍽 Verbrauch · 📂 Öffnen · 🗑 Verderb · ⇄ Umlagern · 🔥 Zustand ändern · ✂ Trennen · ⊕ Mischen · ↶ Storno · 🛒 auf den Einkaufszettel. Die endgültigen Symbole kommen aus einem einheitlichen Symbolsatz; jedes hat einen Hinweistext.

---

## W01 Anmeldung

![W01](skizzen/W01.png)

- **W01.1** Benutzername, Passwort, „Angemeldet bleiben“, Sprachumschalter (wirkt schon hier), Link zum APK-Download.
- **W01.2** Fehlermeldung ohne Hinweis, ob Benutzername oder Passwort falsch war; Sperre nach Q-SEC-4.
- **W01.3** Erstanmeldung des Administrators erzwingt ein neues Passwort (Q-SEC-8).

## W02 Start

![W02](skizzen/W02.png)

- **W02.1** Kacheln mit Zählern: abgelaufen, läuft ab, muss in die Kühlung, unter Mindestbestand, Positionen auf dem Einkaufszettel. Klick öffnet die passend gefilterte Liste.
- **W02.2** „Heute im Wochenplan“: Mahlzeiten des Tages mit Verfügbarkeit und „Kochen“ (startet W18).
- **W02.3** „Hinweise“: offene Hinweise mit Schnellaktion (z. B. „In Kühlschrank“ lagert direkt um, FM-CH-4).
- **W02.4** „Resteverwertung · in Kühlung“ nach FM-S-6; „Letzte Buchungen“ mit Absprung ins Journal.
- **W02.5** Schnellzugriff oben rechts: Verbrauch, Einkauf einbuchen, Lebensmittel anlegen.

## W03 Bestandsübersicht

![W03](skizzen/W03.png)

- **W03.1** Filter nach FM-S-5: Suche, Lagerort, Produktgruppe, Zustand, Einkaufsstätte, Lagerort-Typ, Kennzeichen (FM-K-4), Status (Mehrfachauswahl, mit Zählern). Kennzeichen stehen als farbige Marken am Lebensmittel.
- **W03.2** Gruppiert je Lebensmittel mit aufklappbaren Bestandssätzen oder – ohne Gruppierung – ein Satz je Zeile. Spalten: Lebensmittel (mit Produktgruppe, Zustand), Menge (mit Zweiteinheit, FM-U-8), Lagerort, Fälligkeit, Kühlen ab, Status, Wert, Aktionen.
- **W03.3** Aktionen je Bestandssatz öffnen den passenden Dialog (W19, W20) mit vorbelegtem Satz; je Lebensmittel: Verbrauch (Satzwahl nach FM-S-4), auf den Einkaufszettel, Detail.
- **W03.4** Zustandsaktionen erscheinen nur, wenn ein Wechsel gepflegt ist (FM-ST-3). „Mischen“ erscheint, wenn mindestens zwei Sätze desselben Lebensmittels und Zustands markiert sind.
- **W03.5** Lebensmittel ohne Bestand erscheinen nur mit Filter „nicht vorrätig“ oder „unter Mindestbestand“.
- **W03.6** Fußzeile mit Summen; „Bestand buchen“ öffnet das Einbuchen (Einkauf ohne Zettel, FM-BK-7).
- **W03.7** Weiteres am Bestandssatz über ein Menü: Menge korrigieren, Fälligkeit ändern, Kühlen ab ändern, Behälterart und Tara (FM-CT-2), Notiz (FM-BK-16).
- **W03.8** Markierte Lebensmittel lassen sich an den Etikettendruck übergeben (W27).

## W04 Lebensmittel – Detail

![W04](skizzen/W04.png)

- **W04.1** Reiter: Stammdaten · Einheiten & Umrechnungen · Barcodes · Zustandswechsel · Bestand · Preise · Journal. Die Zahl in Klammern zeigt die Anzahl der Einträge.
- **W04.2** Stammdaten mit allen Feldern aus FM-P, gegliedert in Allgemein (mit Kennzeichen, FM-K-4), Mengen & Einkauf (mit Behälterart, FM-CT), Lagerung, Haltbarkeit (mit „Zu kühlen ab“, FM-CH), Bild & Kennzahlen (Bestand, davon je Zustand, Durchschnittspreis, letzter Einkauf, Verbrauch der letzten 30 Tage) und Nährwerte: Bezugsmenge und die acht Werte nach FM-NU, kJ errechnet, Umrechnung auf die Bestandseinheit als Anzeige, Warnungen nach FM-NU-4, „aus Barcode-Suche übernehmen“.
- **W04.3** Einheiten & Umrechnungen: Umrechnungen dieses Lebensmittels (Geltung Lebensmittel und Barcode) bearbeiten; die geerbten globalen werden schreibgeschützt angezeigt. Ein Prüffeld rechnet eine Beispielmenge um und zeigt den Rechenweg.
- **W04.4** Barcodes: Liste mit Inhalt, Einheit, Einkaufsstätte, letztem Preis; Hinzufügen per Eingabe, Handscanner oder Kamera, mit Barcode-Suche.
- **W04.5** Zustandswechsel: die Zuweisungen dieses Lebensmittels (wie W09, gefiltert).
- **W04.6** Bestand und Journal: gefilterte Ansichten von W03 und W21.
- **W04.7** „Kopieren“ legt ein neues Lebensmittel mit denselben Stammdaten an (ohne Barcodes und Bestand). „Löschen“ nach FM-P-8, sonst Angebot „deaktivieren“.
- **W04.8** QR-Code (FM-QR-1): Anzeige des Codes mit dem Kurztext fürs Etikett (bearbeitbar, mit Vorschau der Kürzung), „Etikett drucken“ öffnet W27 mit diesem Lebensmittel.
- **W04.9** Preise: Liniendiagramm des Preisverlaufs (FM-PR-6) mit Zeitraumwahl (6 Monate, 1 Jahr, alles, frei), je Einkaufsstätte eine Linie in deren Farbe, Aktionspreise markiert, Anzeige je Bestandseinheit oder je Einkaufseinheit. Daneben die Kennzahlen letzter, niedrigster, höchster und mittlerer Preis und die Veränderung im Zeitraum. Darunter die Einträge als Tabelle mit Datum, Stätte, Packung, Quelle und Absprung zur Buchung bzw. zum Kassenbon; „Preis erfassen“ und „als Ausreißer ausschließen“ (FM-PR-3, FM-PR-4). Die Linien sind auch ohne Farbe unterscheidbar (Markierungsformen); die Tabelle ist die Textfassung des Diagramms.

## W05 Lebensmittel – Neuanlage mit Barcode-Suche

![W05](skizzen/W05.png)

- **W05.1** Schritt 1 Barcode: Eingabe, Handscanner oder Kamera; „Suchen“ ruft die Barcode-Suche (FM-BC, FM-P-5). Das Ergebnis nennt die Quelle; vorbefüllte Felder sind grün markiert und überschreibbar. Der Schritt ist überspringbar.
- **W05.2** Schritt 2 Stammdaten: die wichtigsten Felder; „Alle Felder anzeigen“ blendet den Rest von W04 ein. Vorgaben aus den Einstellungen und – wenn vorhanden – aus dem zuletzt angelegten Lebensmittel derselben Produktgruppe (Lagerorte, Haltbarkeit). Die Nährwerte aus der Barcode-Suche stehen aufklappbar dabei und werden mit übernommen (FM-NU-3).
- **W05.3** Schritt 3 Barcode & Packungsgröße: Inhalt und Einheit des Barcodes, daraus die barcode-spezifische Umrechnung (FM-P-4); Bild aus der Suche übernehmen.
- **W05.4** Schritt 4 Anfangsbestand (optional): beliebig viele Bestandssätze (FM-P-6).
- **W05.5** „Speichern“ öffnet das Detail, „Speichern & weiteres“ leert das Formular für den nächsten Barcode.
- **W05.6** Wird die Neuanlage aus einem anderen Dialog aufgerufen (Rezept, Zuordnungsliste, Einkauf verbuchen), kehrt sie nach dem Speichern dorthin zurück (FM-R-6).

## W06 Lebensmittel – Massenpflege

![W06](skizzen/W06.png)

- **W06.1** Tabelle aller Lebensmittel mit bearbeitbaren Zellen für alle Stammdatenfelder einschließlich Nährwerten, Kurztext fürs Etikett und Kennzeichen; Spalten wählbar, gespeicherte Spaltensätze (z. B. „Nährwerte“, „Lagerung“). Auswahllisten für Verweise (Gruppe, Einheit, Lagerort, Stätte, Behälterart).
- **W06.2** Tastatur: Tab/Enter zur nächsten Zelle, Pfeiltasten, Strg+Z, Einfügen eines Zellbereichs aus der Zwischenablage (z. B. aus einer Tabellenkalkulation).
- **W06.3** Mehrfachauswahl von Zeilen und „Feld für Auswahl setzen“ (auch Kennzeichen hinzufügen/entfernen); „Etiketten drucken“ übergibt die Auswahl an W27.
- **W06.4** Geänderte Zellen sind markiert; ein Zähler zeigt offene Änderungen. „Speichern“ sendet alles in einer Transaktion (FM-P-7), „Verwerfen“ stellt den geladenen Stand wieder her. Fehler werden an der Zelle angezeigt.
- **W06.5** CSV-Export der gefilterten Tabelle und CSV-Import (gleiches Format; Zuordnung über Name oder Nummer; Vorschau der Änderungen vor dem Speichern).
- **W06.6** Dieselbe Tabellenpflege gibt es für **Bestandssätze** (Fälligkeit, Kühlen ab, Lagerort, Behälterart, Tara, Notiz; Änderungen werden als Buchungen nach FM-BK-11/16 geführt) – erreichbar aus W03 („Tabellarisch bearbeiten“).

## W07 Mengeneinheiten und Umrechnungen

![W07](skizzen/W07.png)

- **W07.1** Liste der Einheiten (Bezeichnung, Plural, Kürzel, Art, Nachkommastellen, aktiv); Bearbeiten rechts.
- **W07.2** Zur gewählten Einheit alle Umrechnungen mit Geltung (global, Lebensmittel, Barcode), filterbar; Anlegen und Bearbeiten nach FM-U-1.
- **W07.3** Globale Umrechnungen aller Einheiten in einer eigenen Liste.
- **W07.4** Der Hinweis nennt die Auflösungsreihenfolge (FM-U-3). Löschen einer Einheit nur ohne Verwendung.

## W08 Lagerorte und Behälterarten

![W08](skizzen/W08.png)

- **W08.1** Liste mit Typ (Normal, Kühlung, Gefrier), Beschreibung, Anzahl Bestandssätze, „Verbrauchsort für n Lebensmittel“, aktiv; Reihenfolge per Ziehen.
- **W08.2** Der Typ lässt sich ändern; beim Wechsel auf/von Kühlung oder Gefrier erklärt ein Hinweis die Folgen (FM-L-1) – bestehende Fälligkeiten werden nicht nachträglich umgerechnet.
- **W08.3** Löschen nur ohne Bestand und Verwendung; sonst deaktivieren.
- **W08.4** Behälterarten (FM-CT): Bezeichnung, Leergewicht in Gramm, optional Fassungsvermögen, Notiz, Anzahl Bestandssätze, aktiv; Reihenfolge per Ziehen. Eine geänderte Tara wirkt auf neue Zuordnungen; für bestehende Bestandssätze fragt der Dialog, ob sie mitgeändert werden sollen (nur Sätze, deren Tara nicht von Hand überschrieben wurde).

## W09 Aktionen, Zustände, Zustandswechsel

![W09](skizzen/W09.png)

- **W09.1** Zustände (Bezeichnung, Farbe) und Aktionen (Bezeichnung, Symbol aus fester Auswahl, Zustand als Vorschlag) frei pflegbar.
- **W09.2** Zustandswechsel je Lebensmittel: Lebensmittel, Aktion, von Zustand (leer = frisch), nach Zustand, neue Haltbarkeit (Art und Tage), Ziel-Lagerort, Mengenfaktor (FM-ST-1, FM-ST-4).
- **W09.3** Eine Zuweisung lässt sich auf mehrere Lebensmittel kopieren („auch für …“).

## W10 Einkaufsstätten und Produktgruppen

![W10](skizzen/W10.png)

- **W10.1** Einkaufsstätten mit Logo-Upload (FM-L-2), Farbe, Beschreibung, Erkennungstext für Kassenbons (FM-L-4), Reihenfolge, aktiv.
- **W10.2** Produktgruppen anlegen, umbenennen, deaktivieren.
- **W10.3** Reihenfolge der Produktgruppen per Ziehen: Auswahl „Standardreihenfolge“ oder eine Einkaufsstätte (eigene Reihenfolge); „auf Standard zurücksetzen“ löscht die eigene Reihenfolge (FM-L-3). Gespeichert wird beim Loslassen.
- **W10.4** Kassenbon-Aliasse je Einkaufsstätte: Liste „Artikeltext → Lebensmittel (Packung)“ mit Suche; ändern und löschen (FM-RC-6).

## W11 Inventur

![W11](skizzen/W11.png)

- **W11.1** Links: Umfang der laufenden Inventur, Fortschritt, Liste der Inventuren (offen, gebucht) und „Neue Inventur“ (Art und Auswahl nach FM-INV-1).
- **W11.2** Zähltabelle je Bestandssatz: Soll, Ist, Einheit, Brutto, Tara, Differenz, Status. Eingabe von Ist **oder** Brutto (dann Ist = Brutto − Tara, FM-INV-2); die Tara lässt sich über die Behälterart setzen. Schaltflächen „= Soll“ und „nicht da“.
- **W11.3** „Nicht erfassten Bestand hinzufügen“ ergänzt einen Fund (FM-INV-4). Ein gescannter Barcode springt zur Zeile des Lebensmittels.
- **W11.4** „Abschließen & buchen“ zeigt die Zusammenfassung (Differenzen, nicht gezählte Zeilen) und bucht nach FM-INV-5 mit dem gewählten Schlüssel. „Pausieren“ verlässt die Inventur ohne Buchung; „Abbrechen“ verwirft sie nach Rückfrage.

## W12 Einkaufszettel

![W12](skizzen/W12.png)

- **W12.1** Auswahl des Einkaufszettels (offene Zettel mit Kennzeichnung des Standardzettels, neuer Zettel, Umbenennen, „als Standard“, FM-SH-1); Reiter je Einkaufsstätte mit Zähler, dazu „Alle“ und „ohne Zuordnung“.
- **W12.2** Hinzufügen: Lebensmittel suchen (Name, Barcode) oder freien Text eingeben, Menge und Einheit; Zusammenfassen nach FM-SH-2.
- **W12.3** Liste gruppiert nach Produktgruppen in der Reihenfolge der Stätte (FM-SH-4). Je Position: Abhaken, Menge −/＋ und direkte Eingabe, Hinweis, aktueller Bestand, Quelle, Verschieben (ganz oder Teilmenge, FM-SH-3), Bearbeiten, Entfernen.
- **W12.4** „Vor dem Einkauf prüfen“ nach FM-SH-7 mit „fehlt“ / „ist da“.
- **W12.5** „Aus Wochenplan“ (Planauswahl, FM-SH-6), „Unter Mindestbestand“ (FM-SH-8), „Archiv“ (FM-SH-10), „Kassenbon“ (W28), „Einkauf verbuchen“ (W13).
- **W12.6** Änderungen aus der App erscheinen ohne Neuladen (Abfrage alle 15 Sekunden, solange die Seite sichtbar ist).
- **W12.7** Druckansicht je Einkaufsstätte.
- **W12.8 (Kann)** Je Position der letzte Preis an dieser Einkaufsstätte und am Fuß die voraussichtliche Summe des Zettels (FM-PR-5); Positionen ohne Preis sind gezählt, nicht geschätzt.

## W13 Einkauf verbuchen

![W13](skizzen/W13.png)

- **W13.1** Drei Abschnitte: abgehakt mit Lebensmittel (wird gebucht), abgehakt ohne Lebensmittel (wird nicht gebucht, Absprung „anlegen“), nicht abgehakt (bleibt offen).
- **W13.2** Je Zeile die Vorschläge nach FM-SH-9, alle änderbar; Abweichungen vom Vorschlag sind markiert. Zeile teilen für mehrere Lagerorte. Zeilen lassen sich einzeln abwählen.
- **W13.3** Barcode scannen ordnet die Zeile zu und setzt die Packungsgröße des Barcodes.
- **W13.4** Kopf: Einkaufsdatum, Schlüssel. Fuß: „offene Positionen übertragen“, „Zettel archivieren“, Summe der Preise.
- **W13.5** „Buchen“ erzeugt die Einkaufsbuchungen in einer Transaktion; das Ergebnis nennt Anzahl und bietet „Rückgängig“.
- **W13.6** Mit Kassenbon (W28): Die Zeilen tragen Menge und Preis vom Bon, als Abweichung vom Vorschlag markiert; Bonzeilen, die nicht auf dem Zettel standen, erscheinen als weitere Zeilen, Zeilen mit der Entscheidung „nur Preis“ in einem eigenen Abschnitt ohne Lagerort. Einkaufsdatum und Einkaufsstätte kommen vom Bon; der Fuß stellt die Summe der Preise der Bonsumme gegenüber. „Buchen“ übernimmt Bon und Buchung gemeinsam (FM-RC-9).

## W14 Rezeptbibliothek

![W14](skizzen/W14.png)

- **W14.1** Suche in Titel und Zutaten, Filter nach Art (Sammlung, Wochenplan-Rezepte), Kategorien, „nur mit Bestand kochbar“; Sortierung nach Titel, zuletzt gekocht, angelegt.
- **W14.2** Je Rezept: Kategorien, Portionen, kcal, vorrätige Zutaten (FM-R-10) mit den fehlenden beim Überfahren, Varianten, zuletzt gekocht, Warnung bei offenen Zuordnungen.
- **W14.3** Aktionen: Kochen (W18), Bearbeiten (W15), Variante ableiten, in Wochenplan einplanen, Löschen.
- **W14.4** Rezeptansicht (Lesemodus) wie in Cookbook: Zutaten mit Bestand, Schritte, Notizen (Text; solange die Sicherungsaufnahme existiert, abspielbar mit „Text geprüft“, FM-CK-11), Portionenumrechnung, Vergleich mit dem Basisrezept.
- **W14.5** Kopfschaltflächen: „Offene Zuordnungen (n)“ und „Importieren“ führen zu W16.

## W15 Rezept bearbeiten

![W15](skizzen/W15.png)

- **W15.1** Kopf: Titel, Portionen, Nährwerte (mit „aus Zutaten berechnen“, FM-NU-6, Kann), Kategorien, Beschreibung, Quelle, Bild sowie das Gericht als Lebensmittel für das Einlagern (FM-CK-9; wird sonst beim ersten Einlagern angelegt).
- **W15.2** Zutaten: Menge, Einheit, Rezepttext, Lebensmittel (Auswahl mit Suche), Zustand, Notiz; Reihenfolge per Ziehen. Status je Zutat: zugeordnet, ohne Lebensmittel, nicht zugeordnet (FM-R-2). „Anlegen“ nach FM-R-6.
- **W15.3** Schritte: Text mit `{{…}}`-Marken (werden farbig hervorgehoben; eine Schaltfläche markiert die Auswahl), Dauer, Zutaten des Schritts mit Modus ganz/Teilmenge/Rest/nur Verweis (FM-R-8); Reihenfolge per Ziehen.
- **W15.4** Prüfungen beim Speichern: Teilmengen einer Zutat dürfen ihre Menge nicht übersteigen; Hinweis (kein Fehler), wenn eine zugeordnete Zutat in keinem Schritt buchend vorkommt.
- **W15.5** „Variante ableiten“ wie in Cookbook.

## W16 Rezeptimport und offene Zutaten-Zuordnungen

![W16](skizzen/W16.png)

- **W16.1** Import von Webseite (Adresse) und aus eingefügtem Text; Ergebnis wird als Entwurf im Editor (W15) geöffnet und erst dort gespeichert. PDF/Screenshot über Claude Code (FM-R-7), mit Hinweis auf das Schema.
- **W16.2** Liste der offenen Zutaten-Zuordnungen nach FM-R-5: Zutat, betroffene Rezepte (aufklappbar), Vorschlag mit Prozent, Auswahl, Aktionen „Übernehmen“, „Lebensmittel anlegen“, „ohne Lebensmittel“.
- **W16.3** „Alle Vorschläge ≥ 90 % übernehmen“ nach Rückfrage mit Liste.
- **W16.4** Reiter „Aliasse“: alle gemerkten Zuordnungen einsehen, ändern, löschen.

## W17 Wochenplan

![W17](skizzen/W17.png)

- **W17.1** Wochenraster Tage × Mahlzeiten, Blättern zwischen Wochen, „Diese Woche“.
- **W17.2** Rechts Rezeptsuche; Rezept in eine Zelle ziehen (auf Tablets: Zelle antippen → Rezept wählen). Zellmenü: Portionen, „Rest von …“, freier Text, Kochen starten, in Sammlung übernehmen (bei Planrezepten), entfernen. Einträge lassen sich zwischen Zellen ziehen.
- **W17.3** Je Eintrag Verfügbarkeit (FM-MP-4); gekochte Mahlzeiten sind abgehakt.
- **W17.4** Unten: Bedarf der Woche (gesamt, vorrätig, fehlend, zu prüfen) und „Verbraucht ablaufende Vorräte“ (FM-MP-6).
- **W17.5** „Einkaufszettel erzeugen“ (FM-MP-5) mit Vorschau der Positionen und der Prüfliste; „Woche kopieren“.
- **W17.6** Notizen eines Eintrags sind aus der Zelle abrufbar (FM-CK-11).
- **W17.7** Reste-Einträge zeigen, ob das Gericht im Bestand liegt (Lagerort, Verbrauchsdatum); „Gegessen“ bucht die Portionen ab (FM-MP-8).

## W18 Kochen

![W18](skizzen/W18.png)

- **W18.1** Kopf: Rezept, Bezug zum Wochenplan, Portionen (ändert alle Mengen, solange noch nichts gebucht ist; danach mit Hinweis), Fortschritt.
- **W18.2** Links Zutaten mit Bedarf, Bestand, Status „gebucht“ und den Piktogramm-Aktionen (FM-CK-4).
- **W18.3** Mitte Schritte; der aktuelle Schritt groß mit umgerechneten Mengen, dem Buchungsvorschlag (FM-CK-3) mit „ändern“ und „nicht buchen“, Timer-Start, Notiz, „Schritt abschließen“. Erledigte Schritte sind abgehakt und lassen sich wieder öffnen (FM-CK-7).
- **W18.4** Rechts Timer (FM-CK-10): mehrere, mit Start, Pause, Zurücksetzen, Löschen, freier Timer; abgelaufene Timer blinken, spielen einen Ton und verlinken zum Schritt. Browser-Benachrichtigung nach Zustimmung.
- **W18.5** „Rezept abschließen“ nach FM-CK-8 mit Rückfrage „Alle abschließen“ und dem Abschnitt „Einlagern“: gekochte Portionen, davon einlagern, Lagerort, Verbrauchsdatum, Behälterart (FM-CK-9).
- **W18.6** Die Ansicht funktioniert am Tablet hochkant: Zutaten und Timer werden zu einklappbaren Leisten. Der Bildschirm bleibt während des Kochens an (Wake Lock, soweit der Browser es erlaubt).

## W19 Dialoge Verbrauch, Verderb, Öffnen

![W19](skizzen/W19.png)

- **W19.1** Alle drei beginnen mit der Lebensmittelwahl (Suche, Barcode) oder sind aus W03 mit dem Bestandssatz vorbelegt.
- **W19.2** Verbrauch: Menge mit Einheit und Schnellwahl (Schnellverbrauchsmenge, 1 Packung, alles), Bestandssatz-Vorschlag nach FM-S-4, Schlüssel, optional Rezept, Notiz (FM-BK-8).
- **W19.3** Verderb: Bestandssatz, Menge (Vorgabe ganzer Satz), Grund als Pflicht-Schlüssel, Notiz; zeigt den Wert (FM-BK-9).
- **W19.4** Öffnen: Bestandssatz, Menge, neues Fälligkeitsdatum als Vorschlag, „an den Verbrauchsort umlagern“ mit Ziel (FM-BK-10).
- **W19.5** Einbuchen (ohne Skizze, gleicher Aufbau): Felder nach FM-BK-7; „weiteren Satz“ für mehrere Lagerorte.

## W20 Dialoge Umlagern, Trennen, Mischen, Zustand ändern

![W20](skizzen/W20.png)

- **W20.1** Umlagern: Menge und Ziel; Hinweise zu Kühlung und Gefrier mit änderbarem Fälligkeitsvorschlag (FM-BK-11, FM-BK-12, FM-CH-3).
- **W20.2** Trennen: Teile mit Menge, Lagerort, geöffnet, Behälterart und Tara; der Rest wird mitgeführt (FM-BK-13).
- **W20.3** Mischen: Auswahl der Sätze desselben Lebensmittels und Zustands, Zielsatz („in diesen Behälter“), Ergebnisfelder als änderbare Vorschläge; Fälligkeit mit der Auswahl früheste / späteste / eigenes Datum (FM-BK-14, FM-CT-4).
- **W20.4** Zustand ändern: Aktion (nur gepflegte), Menge, Ergebnis-Menge, neues Fälligkeitsdatum, Ziel-Lagerort (FM-ST-4).

## W21 Bestandsjournal

![W21](skizzen/W21.png)

- **W21.1** Filter und Summen nach FM-BK-18; Buchungstyp und Schlüssel als farbige Marken.
- **W21.2** Spalten: Zeit, Buchungstyp, Schlüssel, Lebensmittel (mit Zustand), Menge, Lagerort (bei Umlagerung von → nach), Bezug (Rezept/Schritt, Einkaufszettel, Inventur, Fälligkeitsänderung, Wert), Benutzer, Quelle.
- **W21.3** Zeilen eines Vorgangs lassen sich zusammen aufklappen. Storno je Vorgang (FM-BK-3) mit Stornogrund; stornierte Vorgänge sind durchgestrichen und wahlweise ausgeblendet.
- **W21.4** Klick auf Lebensmittel, Rezept, Zettel oder Inventur führt dorthin.

## W22 Schlüssel

![W22](skizzen/W22.png)

- **W22.1** Schlüsselarten mit Bezeichnung, zugeordneten Buchungstypen und „Pflicht“ (FM-K-1, FM-BK-4).
- **W22.2** Schlüssel der gewählten Art: Bezeichnung, Farbe (Farbwähler, Vorschau als Marke), Standard, Anzahl Buchungen, aktiv; Reihenfolge per Ziehen.
- **W22.3** Neue Schlüsselarten können angelegt und Buchungstypen zugeordnet werden, die noch keine Art haben; mitgelieferte Arten sind nicht löschbar (FM-K-2).
- **W22.4** Schlüsselarten für Lebensmittel (Verwendung „Kennzeichen“, FM-K-4): gleiche Pflege; statt der Anzahl Buchungen steht die Anzahl Lebensmittel, mit Absprung in die gefilterte Massenpflege.

## W23 Einstellungen

![W23](skizzen/W23.png)

- **W23.1** Reiter nach FM-SET: Allgemein · Bestand & Haltbarkeit · Einkauf · Kochen · Benachrichtigungen · Barcode-Suche · Etiketten (W27.5) · Benutzer & Rollen (W24) · Sprachen & Texte (W25) · Import (W26) · System.
- **W23.2** Benachrichtigungen (Skizze): SMTP mit „Testmail senden“, Kanäle und Vorlauf je Ereignis, Sammelmail, Empfänger, Vorschau.
- **W23.3** Barcode-Suche: Anbieter aktivieren, Reihenfolge per Ziehen, Zugangsdaten, „Test mit Barcode“. „Dienst hinzufügen“ legt einen frei konfigurierbaren Anbieter an (FM-BC-6): Bezeichnung, Adresse mit `{barcode}`, Kopfzeilen, JSON-Pfad je Feld; der Test zeigt Rohantwort und Zuordnung nebeneinander.
- **W23.4** Geheimnisse werden nie angezeigt, nur „gespeichert“ mit „Ändern“ (Q-SEC-9).
- **W23.5** Persönliche Einstellungen (Sprache, Farbschema, Hinweise, Passwort, eigene Token, QR-Code für die App-Anmeldung) liegen im Benutzermenü unter „Profil“.

## W24 Benutzer und Rollen

![W24](skizzen/W24.png)

- **W24.1** Benutzer: Benutzername, Anzeigename, E-Mail, Rollen, Sprache, aktiv, letzte Anmeldung; Passwort setzen; technische Benutzer ohne Web-Anmeldung.
- **W24.2** Zugriffstoken je Benutzer: erzeugen (Bezeichnung, Ablauf), einmalige Anzeige, widerrufen (Q-SEC-3).
- **W24.3** Rollen: Bezeichnung und Rechte nach Q-SEC-5 als Matrix lesen/schreiben; mitgelieferte Rollen nach Q-SEC-6.
- **W24.4** Der letzte aktive Administrator kann weder gelöscht noch deaktiviert oder herabgestuft werden.

## W25 Sprachen und Texte

![W25](skizzen/W25.png)

- **W25.1** Tabelle Textschlüssel × Sprachen, bearbeitbar; Filter nach Suche, Bereich, Oberfläche (Web, App, Server), „nur fehlende“, „nur geänderte“.
- **W25.2** Status je Text: Standard, geändert (mit „zurücksetzen“), fehlt. Platzhalterprüfung beim Speichern (Q-I18N-5).
- **W25.3** Sprache hinzufügen (Kürzel, Name, aktiv), Standardsprache festlegen; Fortschritt je Sprache in Prozent.
- **W25.4** Export und Import je Sprache (Properties oder JSON) zum Übersetzen außerhalb.
- **W25.5** Gespeicherte Texte wirken sofort für alle Benutzer beim nächsten Laden der Texte.

## W26 Import aus Grocy (und Cookbook)

![W26](skizzen/W26.png)

- **W26.1** Geführter Ablauf Verbindung → Vorschau → Import → Protokoll (FM-IMP-2).
- **W26.2** Verbindung: Adresse, API-Schlüssel, Umfang (Stammdaten, Bestand, Journal, Einkaufszettel, Rezepte & Wochenplan, Bilder), Verhalten bei erneutem Import.
- **W26.3** Vorschau je Tabelle: Datensätze, neu, zu ändern, Hinweise; Rückfragen, die Grocy nicht beantworten kann (welche Lagerorte sind Kühlung).
- **W26.4** Import mit Fortschritt; Protokoll mit Zählern und Warnungen, später unter „System“ einsehbar (FM-IMP-5).
- **W26.5** Derselbe Ablauf für Cookbook (Adresse, API-Schlüssel; Umfang Kategorien, Rezepte, Wochenpläne, Notizen, Zuordnungen), mit Hinweis, zuerst Grocy zu importieren (FM-IMP-4).

## W27 QR-Etiketten drucken

![W27](skizzen/W27.png)

- **W27.1** Druckliste: Lebensmittel mit Kurztext (hier änderbar, wird am Lebensmittel gespeichert) und Anzahl Etiketten. Befüllen über Suche, Barcode oder QR-Scan, über die Auswahl aus W03/W06 oder über „Hinzufügen nach …“ (Produktgruppe, Lagerort, Kennzeichen, ohne Barcode, neu seit Datum) (FM-QR-4).
- **W27.2** Format: Auswahl des Etikettenformats mit seinen Maßen; Startposition durch Anklicken des ersten freien Etiketts auf dem Bogen. Die Anzeige nennt Etiketten gesamt und benötigte Bögen.
- **W27.3** Vorschau des Bogens im richtigen Seitenverhältnis: belegte, übersprungene und freie Plätze; jedes Etikett mit Code und Kurztext so umbrochen und gekürzt, wie es gedruckt wird (FM-QR-3). Blättern bei mehreren Bögen.
- **W27.4** „PDF erzeugen“ öffnet das PDF in einem neuen Reiter; der Hinweis „mit 100 % / tatsächlicher Größe drucken“ steht daneben. „Testdruck“ erzeugt einen Bogen nur mit Rahmen (FM-QR-5).
- **W27.5** Etikettenformate pflegen (auch unter Einstellungen › Etiketten): Blattgröße, Ränder, Spalten, Zeilen, Etikettengröße, Abstände, Codegröße, Textzeilen, Schriftgröße, Anordnung, Rahmen; Kopieren eines Formats als Ausgangspunkt; Prüfung, dass alles aufs Blatt passt und der Code die Mindestgröße hat (FM-QR-6).
- **W27.6** Die Druckliste bleibt je Benutzer erhalten, bis sie geleert wird; nach dem Erzeugen fragt der Dialog, ob sie geleert werden soll.

## W28 Kassenbon

Ohne Skizze; der Aufbau folgt W13 und W16.

- **W28.1** Einstieg über „Kassenbon“ in W12 und W13 und über die Liste der Bons unter Einkauf › Kassenbons (Entwürfe und übernommene Bons mit Stätte, Datum, Summe, Status; FM-RC-12). Erfassen: Dateien wählen oder hineinziehen (JPEG, PNG, PDF; bei langen Bons mehrere Teile in Reihenfolge), am Tablet direkt mit der Kamera. Bilder werden im Browser erkannt (FM-RC-2); währenddessen läuft eine Fortschrittsanzeige, die Seite bleibt bedienbar.
- **W28.2** Kopf: Einkaufsstätte (erkannt oder gewählt), Datum und Uhrzeit, Bonsumme, Einkaufszettel (Vorgabe nach FM-RC-1) – alles änderbar. Hinweise „Summe weicht ab“ und „schon erfasst“ nach FM-RC-4.
- **W28.3** Zweigeteilte Ansicht: links das Bonbild (vergrößerbar; die rechts gewählte Zeile ist im Bild hervorgehoben), rechts die Zeilen in den Gruppen nach FM-RC-8. Je Artikelzeile: Artikeltext, Lebensmittel (Vorschlag mit Kennzeichnung sicher oder unsicher, Suche, Eingabe von Barcode oder QR-Code, „anlegen“), Anzahl, Menge mit Einheit, Betrag, Preis je Einheit mit Veränderung zum letzten Preis (↑/↓ in Prozent) und die Entscheidung buchen · nur Preis · ignorieren (FM-RC-9).
- **W28.4** Zeilen lassen sich korrigieren (Text, Anzahl, Betrag), teilen, zusammenführen, hinzufügen und zu Pfand, Rabatt oder Sonstiges umstufen; die Prüfungen nach FM-RC-4 rechnen mit. Eine Zeile ohne Umrechnung nennt den Grund und führt zur Umrechnungspflege (FM-RC-7).
- **W28.5** Abschluss: „Weiter zum Verbuchen“ öffnet W13 mit den Daten des Bons (W13.6). Gibt es nichts zu buchen (alle Zeilen „nur Preis“ oder „ignorieren“), heißt die Schaltfläche „Preise übernehmen“ und schließt direkt ab. „Später fortsetzen“ lässt den Entwurf stehen; „Verwerfen“ löscht ihn samt Datei.
- **W28.6** Nach dem Übernehmen: Zusammenfassung (gebucht, nur Preis, offen geblieben, neu gelernte Aliasse) mit „Rückgängig“ (FM-RC-10) und Absprung zum Preisverlauf (W04.9) der Lebensmittel mit der größten Preisänderung.
- **W28.7** Ein übernommener Bon ist schreibgeschützt und zeigt Bild (bis zum Ablauf der Aufbewahrung, FM-RC-11), Zeilen, Zuordnungen, Einkaufszettel und Buchungsvorgang.
