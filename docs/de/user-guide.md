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
- **Anderer Barcode.** Was die Suche ausgefüllt hat, gehört zu ihrem Barcode, ebenso die Auswahl des Bildes: Ändern oder
  leeren Sie den Barcode, verschwinden sie von der Seite. Was Sie sonst eingegeben haben, bleibt, außer Inhalt und
  Nährwerten, die zum Barcode gehören. Berichtigen Sie den Barcode wieder, kommt alles zurück, wie es war.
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

„Viele bearbeiten“ in der Liste der Lebensmittel öffnet eine Tabelle, in der sich viele Lebensmittel auf einmal ändern
lassen. Dafür ist das Recht nötig, Stammdaten zu ändern.

**Spalten.** Jedes Feld der Stammdaten hat eine Spalte: allgemeine Felder, Kennzeichen, Kurztext fürs Etikett, Mengen,
Lagerung, Haltbarkeit und Nährwerte. „Spaltenauswahl“ zeigt die Spalten eines Themas oder alle; „Spalten“ blendet
einzelne ein und aus. Eine eigene Zusammenstellung lässt sich mit „Als Auswahl speichern“ unter einem Namen behalten
und wieder löschen. Die Seite merkt sich Spalten, Reihenfolge, Filter und Seitengröße für jeden Benutzer.

**Tastatur und Maus.**

- Die Pfeiltasten führen von Zelle zu Zelle; der erste Klick geht zu einer Zelle, ein zweiter bearbeitet sie.
- Tippen ersetzt den Inhalt, F2 ergänzt ihn, Entf leert die Zelle. In „Beschreibung“ bricht Alt+Enter die Zeile um.
- Enter behält die Eingabe und geht nach unten, Tab geht zur nächsten änderbaren Zelle, Escape verwirft die Eingabe.
- Die Leertaste wechselt zwischen „Ja“ und „Nein“ und öffnet eine Auswahlliste. Wo mehrere Einträge möglich sind, fügt
  sie Einträge hinzu und entfernt sie.
- In einer Auswahlliste grenzt Tippen die Einträge ein. Was der Text genau benennt, steht zuerst, zum Beispiel „g“ für
  das Gramm; Enter und Tab übernehmen den markierten Eintrag. Ein Klick an eine andere Stelle übernimmt einen Eintrag
  nur, wenn sein Name vollständig dasteht, sonst behält die Zelle ihren Wert.
- Strg+Z oder „Rückgängig“ nimmt den letzten Schritt zurück, einen eingefügten Bereich oder ein für eine Auswahl
  gesetztes Feld als Ganzes.
- Escape und dann Tab verlässt die Tabelle.

**Kopieren und Einfügen.** Strg+C kopiert den Inhalt einer Zelle. Strg+V fügt einen Bereich aus einer
Tabellenkalkulation ab der aktuellen Zelle ein. Zahlen werden in der Sprache der Oberfläche gelesen: auf Deutsch mit
Dezimalkomma, auf Englisch mit Dezimalpunkt. Gruppen, Einheiten, Lagerorte und andere Auswahlen werden mit ihrem Namen
angegeben, Einheiten auch mit ihrer Abkürzung, mehrere Kennzeichen durch Kommas getrennt; ein Kennzeichen, dessen Name
selbst ein Komma, ein Semikolon oder ein Anführungszeichen enthält, wird in Anführungszeichen (") kopiert. Eingefügte
Zellen werden gemeinsam beurteilt, nach dem, was alle zusammen aus den Lebensmitteln machen. Die Zeile über der
Tabelle nennt, wie viele Zellen eingefügt wurden, außerhalb der Tabelle lagen oder nicht änderbar waren. Was sich
nicht lesen lässt, bleibt wie eingefügt in seiner Zelle stehen und ist als Fehler markiert.

**Ein Feld für viele Lebensmittel.** Wählen Sie Zeilen in der ersten Spalte aus, mit der Umschalttaste einen Bereich
oder alle Zeilen dieser Seite. Wählen Sie dann über der Tabelle das Feld und den neuen Wert und drücken Sie „Auf
Auswahl anwenden“. Kennzeichen lassen sich hinzufügen, entfernen oder ersetzen. Die Auswahl gilt nur auf der gezeigten
Seite und endet beim Blättern. Ein ungültiger Wert wird an seinem Feld abgelehnt und nirgends gesetzt. Leert die
Änderung auch andere Zellen, nennt die Zeile über der Tabelle deren Zahl, auch wenn ihre Spalten ausgeblendet sind.

**Zellen, die sich nicht ändern lassen,** sind schraffiert und nennen den Grund:

- die Tage der Haltbarkeit, solange das Lebensmittel nicht abläuft;
- die Tage für das Kühlen, solange kein Kühlen gewählt ist;
- der Mindestbestand und die Einstellung für geöffnete Packungen, solange kein Bestand geführt wird;
- das übergeordnete Lebensmittel, solange das Lebensmittel selbst anderen übergeordnet ist, denn es gibt nur eine
  Ebene.

Ein Wert, der nach einer Änderung nicht mehr möglich ist, wird mit ihr geleert, zum Beispiel die Tage, wenn „Läuft
nicht ab“ auf „Ja“ wechselt. Wird die Änderung zurückgenommen, kommt er wieder.

**Speichern.** Geänderte Zellen sind markiert und werden gezählt; sie bleiben beim Suchen, Sortieren und Blättern
offen, und „Nur geänderte zeigen“ zeigt ihre Lebensmittel. „Speichern“ sendet alle zusammen: Entweder wird alles
gespeichert oder nichts. Stimmt etwas nicht, nennt eine Liste über der Tabelle die Zellen, und jeder Eintrag führt zu
seiner Zelle. Der Server prüft in mehreren Schritten, deshalb kann eine Korrektur weitere Zellen melden. Unplausible
Nährwerte werden gespeichert, aber danach genannt. Zusammen speichern lassen sich höchstens 500 Lebensmittel. Bei mehr
fragt die Seite zuerst und speichert die ersten 500; die übrigen bleiben offen, bis Sie erneut speichern, und wird ein
späterer Schritt abgelehnt, bleiben die früheren gespeichert.

**Hat jemand anderes dieselben Lebensmittel geändert,** wird nichts gespeichert. Die Tabelle zeigt dann deren
aktuellen Stand mit Ihren Änderungen darüber. Jeder Wert von anderen, den das Speichern ersetzen würde, wird mit
diesem Wert aufgeführt: Übernehmen Sie den anderen Wert oder speichern Sie erneut. Die Liste nennt auch Werte, die
eine Ihrer Änderungen leert, zum Beispiel Tage, die jemand anderes eingetragen hat, während Sie „Läuft nicht ab“ auf
„Ja“ gesetzt haben; um sie zu behalten, nehmen Sie Ihre eigene Änderung zurück. Eine Zelle bleibt aufgeführt, bis sie
den Wert des anderen zeigt oder gespeichert ist, auch wenn Sie einen Schritt rückgängig machen oder etwas anderes
eingeben. Solange es solche Zellen gibt, fragt „Speichern“ zuerst nach und nennt ihre Zahl. Es zählt der Wert, den
die Zelle zeigte, als Sie Ihre Eingabe begonnen haben: Ein Wert, den Sie schon gesehen oder übernommen hatten, wird
ohne Rückfrage ersetzt. Das gilt auch, wenn die Tabelle das Lebensmittel neu liest, während Sie tippen. Eine Eingabe,
die auch andere gespeichert haben, ist erledigt: Sie ist keine offene Änderung mehr und kommt nicht wieder, wenn der
Wert erneut geändert wird. Bekommt ein Speichern keine Antwort und hat eine Zelle danach nicht Ihren Wert, lässt sich
der Grund nicht erkennen: Die Liste sagt, dass die Antwort verloren ging und welchen Wert die Zelle jetzt hat, und
„Speichern“ fragt dann ebenfalls nach.

Die Tabelle kann auch neu gelesen werden, während Sie darin arbeiten, zum Beispiel nach einer Suche. Die Zelle, in der
Sie sind, eine Eingabe, die Sie gerade tippen, und die ausgewählten Zeilen bleiben bei ihren Lebensmitteln, wo auch
immer diese dann stehen. Ist das Lebensmittel nicht mehr auf der Seite, ist keine Zelle gewählt, bis Sie zu einer gehen,
und eine Eingabe, die Sie noch nicht bestätigt hatten, wird nicht übernommen; die Zeile über der Tabelle nennt sie.

Umgekehrt kann ein Wert von jemand anderem eine Ihrer Eingaben ausschließen, zum Beispiel Tage, die Sie eingetragen
haben, während „Läuft nicht ab“ auf „Ja“ gesetzt wurde. Eine solche Eingabe wird nicht gesendet. Sie wird mit dem, was
Sie eingegeben hatten, und dem Wert, der sie ausschließt, aufgeführt, auch nach einem späteren Speichern, bis Sie sie
ausblenden. Ändern Sie den anderen Wert zurück, ist Ihre Eingabe wieder eine offene Änderung.

Die Änderungen an einem inzwischen gelöschten Lebensmittel lassen sich nur verwerfen. Lässt sich der aktuelle Stand
nicht lesen, sagt die Seite das und bietet „Erneut versuchen“ an; Ihre Änderungen bleiben.

**Als CSV exportieren.** „CSV exportieren“ lädt die Lebensmittel herunter, die Suche und Filter der Tabelle finden, von
allen Seiten und in der Reihenfolge der Tabelle, höchstens 2.000. Die Datei enthält jedes Feld, gleich welche Spalten
gezeigt werden. Sie enthält nur, was gespeichert ist; bei offenen Änderungen sagt der Dialog das. Auf Deutsch sind die
Zellen durch Semikolons getrennt und Zahlen haben ein Dezimalkomma, auf Englisch durch Kommas mit Dezimalpunkt. Beide
Dateien lassen sich in jeder Sprache importieren.

**Aus CSV importieren.** Speichern oder verwerfen Sie offene Änderungen zuerst; vorher beginnt der Import nicht, und es
geht nichts verloren.

1. „CSV importieren“, die Datei wählen (höchstens 10 MiB und 2.000 Lebensmittel), „Datei prüfen“. Geändert wird dabei
   noch nichts.
2. Die Vorschau sagt, wie viele Lebensmittel neu, geändert oder unverändert wären und wie viele Zeilen abgelehnt
   werden. Sie nennt jedes geänderte Feld mit altem und neuem Wert. Abgelehnte Zeilen stehen zuerst, mit der Zelle und
   dem Grund. „Zeilen zeigen“ zeigt eine Art von Zeilen allein. Hinweise auf unplausible Nährwerte lehnen nichts ab.
3. „Importieren“ übernimmt die ganze Datei oder nichts: Solange eine Zeile abgelehnt wird, lässt sich nichts
   importieren. Korrigieren und speichern Sie die Datei und wählen Sie sie im selben Dialog erneut, auch unter
   demselben Namen; „Datei prüfen“ liest dann den neuen Inhalt.

Eine Zeile ändert das Lebensmittel mit ihrer Nummer in der Spalte `id` oder, ohne Nummer, das mit ihrem Namen; sonst
legt sie ein Lebensmittel an. Eine Spalte, die in der Datei fehlt, lässt ihr Feld unverändert, eine leere Zelle leert
es. Ändert jemand Lebensmittel zwischen der Vorschau und „Importieren“, zeigt die Seite zuerst die neue Vorschau und
importiert nichts, bis Sie erneut „Importieren“ drücken. Geht die Antwort des Servers verloren, liest die Seite die
Lebensmittel neu und sagt, was sie weiß. „Abbrechen“ beendet eine laufende Prüfung. Ein laufender Import lässt sich
nicht abbrechen: Das Verlassen der Seite wartet auf ihn, und die nächste Seite sagt, wie er ausgegangen ist.

**Etiketten drucken.** „Etiketten drucken“ setzt für jedes ausgewählte Lebensmittel ein Etikett auf Ihre Druckliste und
öffnet die Seite zum Drucken. Lebensmittel, die schon auf der Liste stehen, bekommen eines mehr. Etiketten zeigen nur,
was gespeichert ist: Bei offenen Änderungen fragt die Seite und speichert zuerst alle. Lässt sich eines der
Lebensmittel nicht hinzufügen, wird es genannt, und es kommt keines hinzu.

**Verlassen.** „Änderungen verwerfen“, das Verlassen der Seite, das Abmelden und das Schließen des Tabs fragen zuerst
nach, solange Änderungen offen oder ausgeschlossene Eingaben noch aufgeführt sind.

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
