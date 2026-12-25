# Benutzerhandbuch

[English](../en/user-guide.md) | Deutsch

Ein Abschnitt je Dialog, nach Themen gruppiert. Die Kennungen verweisen auf das Pflichtenheft (`W..` Weboberfläche,
`A..` Android-App). Jeder Abschnitt entsteht mit dem Meilenstein, der den Dialog liefert.

## Gemeinsamer Rahmen

### W00 Gemeinsamer Rahmen der Weboberfläche

Wird mit Meilenstein M0 geschrieben.

### A00 Gemeinsames der App

Wird mit Meilenstein M0 geschrieben.

## Anmeldung und Start

### W01 Anmeldung

Wird mit Meilenstein M0 geschrieben.

### W02 Start

Wird mit Meilenstein M2 geschrieben.

### A01 Anmeldung, Entsperren, Start, Scan-Schnellaktionen

Wird mit Meilenstein M0 geschrieben (Scan-Schnellaktionen: M8).

## Bestand

### W03 Bestandsübersicht

Wird mit Meilenstein M2 geschrieben.

### W19 Dialoge Verbrauch, Verderb, Öffnen

Wird mit Meilenstein M2 geschrieben.

### W20 Dialoge Umlagern, Trennen, Mischen, Zustand ändern

Wird mit Meilenstein M2 geschrieben.

### W21 Bestandsjournal

Wird mit Meilenstein M2 geschrieben.

### A05 Öffnen und Umlagern

Wird mit Meilenstein M8 geschrieben.

### A06 Verbrauch und Verderb

Wird mit Meilenstein M8 geschrieben.

## Stammdaten

### W04 Lebensmittel – Detail

Wird mit Meilenstein M1 geschrieben.

### W05 Lebensmittel – Neuanlage mit Barcode-Suche

„Neues Lebensmittel“ in der Liste der Lebensmittel öffnet eine Seite für alles. Sie beginnt im Feld „Barcode“, das ein
Handscanner oder die Tastatur füllt.

- **Barcode.** Ein Scan sucht sofort; nach dem Tippen drücken Sie die Eingabetaste oder „Suchen“. Zuerst kommen Ihre
  eigenen Lebensmittel: Gehört der Barcode zu einem davon, führt die Seite dorthin und legt kein zweites an. Sonst
  werden die aktiven Barcode-Dienste gefragt, und die Seite sagt, was jeder geantwortet hat. Die Suche lässt sich
  jederzeit abbrechen. Sie füllt nur Felder aus, die Sie nicht selbst ausgefüllt haben; jedes davon ist mit „Aus der
  Barcode-Suche“ gekennzeichnet und änderbar. Heißt eines Ihrer Lebensmittel ähnlich, kann der Barcode stattdessen dort
  ergänzt werden.
- **Anderer Barcode.** Was die Suche ausgefüllt hat, gehört zu ihrem Barcode, ebenso der Inhalt der Packung und die
  Auswahl des Bildes: Ändern oder leeren Sie den Barcode, verschwinden sie von der Seite. Was Sie sonst eingegeben
  haben, bleibt. Berichtigen Sie den Barcode wieder, kommen sie zurück.
- **Ohne Barcode.** Lassen Sie das Feld leer und machen Sie mit dem Namen weiter.
- **Stammdaten.** Die Seite zeigt die wichtigsten Felder, „Alle Felder anzeigen“ die übrigen. Lagerorte und Haltbarkeit
  kommen vom zuletzt angelegten aktiven Lebensmittel derselben Gruppe (Gerichte zählen nicht), sonst aus den
  Einstellungen. Ihre Eingabe geht immer vor, dann die Suche, dann das letzte Lebensmittel, dann die Einstellungen.
  Gefundene Nährwerte sind eingeklappt; bitte vergleichen Sie sie mit der Packung.
- **Packungsgröße und Bild.** Menge und Einheit sagen, was in der Packung mit diesem Barcode ist. Zusammen mit der
  Einkaufseinheit werden sie zu einer Umrechnung nur für diesen Barcode; die Seite zeigt sie vor dem Speichern. Das Bild
  des Dienstes wird beim Speichern auf Ihren eigenen Server kopiert. Bis dahin sehen Sie es nur auf der Seite des
  Dienstes.
- **Speichern.** „Speichern“ öffnet das neue Lebensmittel. „Speichern & weiteres“ (Strg + Eingabe) leert die Seite für
  den nächsten Barcode. Die Eingabetaste in einem Feld speichert nie.

Ein Barcode, der gescannt wird, während Sie noch ein Lebensmittel eingeben, geht nicht verloren: Er steht oben und wird
nach „Speichern & weiteres“ gesucht. Ein Scan, der kein Barcode ist, etwa eines Ihrer eigenen Etiketten, wird sofort
abgelehnt. Können Bild oder Herkunft der Daten nicht übernommen werden, ist das Lebensmittel trotzdem gespeichert, und
die Seite sagt, was fehlt, und bietet einen neuen Versuch an; ist gerade dann Ihre Sitzung abgelaufen, tut sie das,
sobald Sie sich im selben Tab wieder angemeldet haben. Antwortet der Server auf ein Speichern nicht, speichern Sie
einfach noch einmal: Die Seite fragt zuerst, ob das Lebensmittel angelegt wurde. Wurde es das und haben Sie seitdem
etwas geändert, sagt die Seite, dass diese Änderungen nicht gespeichert sind, und führt zu dem Lebensmittel.

### W06 Lebensmittel – Massenpflege

Wird mit Meilenstein M1 geschrieben.

### W07 Mengeneinheiten und Umrechnungen

Wird mit Meilenstein M1 geschrieben.

### W08 Lagerorte und Behälterarten

Wird mit Meilenstein M1 geschrieben.

### W09 Aktionen, Zustände, Zustandswechsel

Wird mit Meilenstein M1 geschrieben.

### W10 Einkaufsstätten und Produktgruppen

Wird mit Meilenstein M1 geschrieben.

### W27 QR-Etiketten drucken

Ein Etikett trägt einen QR-Code, der für das Lebensmittel steht, und einen kurzen Text. Auf dieser Seite gescannt, findet
der Code das Lebensmittel. „Stammdaten“ → „Etiketten“ sammelt, was gedruckt werden soll:

1. Füllen Sie die Druckliste: nach dem Namen suchen, einen Barcode oder den Code eines Etiketts eingeben (ein
   Handscanner funktioniert überall auf der Seite) oder „Hinzufügen nach …“ für alles aus einer Produktgruppe, einem
   Lagerort oder mit einem Kennzeichen, alles ohne Barcode oder alles, was seit einem Datum neu ist.
2. Prüfen Sie Kurztext und Anzahl der Etiketten. Der Kurztext wird am Lebensmittel gespeichert; ohne ihn wird der Name
   gedruckt. Zum Ändern ist das Recht „Stammdaten bearbeiten“ nötig.
3. Wählen Sie das Format. Ist der Bogen angebrochen, klicken Sie in der Vorschau auf sein erstes freies Etikett.
4. „PDF erzeugen“ öffnet das PDF in einem neuen Reiter. Drucken Sie es mit 100 % (tatsächlicher Größe), ohne Anpassung
   an die Seite.

Die Liste bleibt, bis Sie sie leeren; nach dem Erzeugen des PDFs werden Sie gefragt. Wird sie gleichzeitig in einem
anderen Reiter geändert, wird nichts überschrieben: Die Seite sagt es und zeigt den aktuellen Stand.

„Formate pflegen“ und der Reiter „Etiketten“ der Einstellungen enthalten die Etikettenformate: Größe des Blatts, Ränder,
Spalten und Zeilen, Abstände, Größe von Etikett, Code und Schrift. Um gekaufte Etiketten einzurichten, kopieren Sie ein
ähnliches Format, drucken dessen Testseite (nur Rahmen) auf Normalpapier, halten sie gegen die Etiketten und berichtigen
die Ränder. Der Reiter legt auch das Vorgabeformat fest.

### A02 Lebensmittel anlegen (Barcode und Assistent)

Wird mit Meilenstein M8 geschrieben.

## Inventur

### W11 Inventur

Wird mit Meilenstein M4 geschrieben.

### A07 Inventur mit Taragewicht

Wird mit Meilenstein M4 geschrieben.

## Einkauf

### W12 Einkaufszettel

Wird mit Meilenstein M5 geschrieben.

### W13 Einkauf verbuchen

Wird mit Meilenstein M5 geschrieben.

### A08 Einkauf

Wird mit Meilenstein M5 geschrieben.

## Rezepte

### W14 Rezeptbibliothek

Wird mit Meilenstein M6 geschrieben.

### W15 Rezept bearbeiten

Wird mit Meilenstein M6 geschrieben.

### W16 Rezeptimport und offene Zutaten-Zuordnungen

Wird mit Meilenstein M6 geschrieben.

## Wochenplan und Kochen

### W17 Wochenplan

Wird mit Meilenstein M7 geschrieben.

### W18 Kochen

Wird mit Meilenstein M7 geschrieben.

### A03 Kochen – Auswahl, Zutaten, Schritt, Timer

Wird mit Meilenstein M7 geschrieben.

### A04 Kochen – Schrittabschluss, Notiz, Timer-Meldung, Rezeptabschluss

Wird mit Meilenstein M7 geschrieben.

## Verwaltung

### W22 Schlüssel

Wird mit Meilenstein M0 geschrieben.

### W23 Einstellungen

Wird mit Meilenstein M0 geschrieben.

### W24 Benutzer und Rollen

Wird mit Meilenstein M0 geschrieben.

### W25 Sprachen und Texte

Wird mit Meilenstein M0 geschrieben.

### W26 Import aus Grocy (und Cookbook)

Wird mit Meilenstein M3 geschrieben (Cookbook: M6).
