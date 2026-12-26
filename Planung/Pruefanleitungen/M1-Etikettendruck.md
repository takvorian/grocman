# Prüfanleitung M1 – Etikettendruck

Praxistest für das, was die automatischen Tests nicht zeigen können: Sie lesen das PDF zurück und dekodieren die Codes
aus einer Bildschirmdarstellung, aber sie drucken nicht. Ob der Drucker maßhaltig druckt, ob die Etiketten auf dem
Bogen sitzen und ob Telefon und Handscanner die gedruckten Codes lesen, zeigt nur Papier (FM-QR-4 bis FM-QR-6, W27.4).
Jeder Schritt nennt das erwartete Ergebnis. Abweichungen mit Drucker, Programm, Format und Schritt notieren.

## Vorbereitung

- Musterdateien: `.tools/praxistest/etiketten/` im Projektordner (nicht im Repository). Je Format gibt es eine
  Testseite (`…-test-page.pdf`, nur Rahmen) und einen Sammeldruck (`…-batch.pdf`, Codes mit kurzen und langen Texten,
  Start auf Platz 2, zwei Seiten). Sobald die Seite „Etiketten“ der Weboberfläche fertig ist (M1-W6), gilt
  zusätzlich Abschnitt 5.
- Etikettenbogen des Formats, das im Haushalt benutzt wird, dazu Normalpapier A4.
- Lineal oder Messschieber mit Millimeterteilung.
- Telefon mit einer beliebigen QR-Scanner-App; der Handscanner mit einem geöffneten Texteditor.

| Datei beginnt mit | Format | Etikett | Rand oben / links | Code | Spanne über alle Spalten / Zeilen |
|---|---|---|---|---|---|
| `A4_70_X_37` | A4 · 24 Etiketten | 70 × 37 mm | 0,5 / 0 mm | 20 mm | 210,0 / 296,0 mm |
| `A4_52_5_X_29_7` | A4 · 40 Etiketten | 52,5 × 29,7 mm | 0 / 0 mm | 13 mm | 210,0 / 297,0 mm |
| `A4_38_1_X_21_2` | A4 · 65 Etiketten | 38,1 × 21,2 mm | 10,7 / 4,75 mm | 14 mm | 200,5 / 275,6 mm |
| `A4_63_5_X_38_1` | A4 · 21 Etiketten | 63,5 × 38,1 mm | 15,15 / 7,25 mm | 20 mm | 195,5 / 266,7 mm |
| `A4_PLAIN_PAPER` | A4 Normalpapier zum Ausschneiden | 63 × 34 mm | 12,5 / 10,5 mm | 18 mm | 189,0 / 272,0 mm |

Die Spanne reicht von der linken Kante der ersten bis zur rechten Kante der letzten Spalte bzw. von der Oberkante der
ersten bis zur Unterkante der letzten Zeile. Bei den beiden Formaten ohne Rand liegen die äußeren Rahmenlinien auf der
Blattkante; dort druckt kein Drucker, sie fehlen also zu Recht.

## 1. Maßhaltigkeit auf Normalpapier

1. Die Testseite des eigenen Formats öffnen und drucken, im Druckdialog „Tatsächliche Größe“ bzw. 100 %, nicht „An
   Seite anpassen“. **Erwartet:** Das Programm schlägt die tatsächliche Größe von selbst vor (das PDF verlangt sie);
   wenn nicht, Programm und Vorgabe notieren.
2. Einen Rahmen in der Blattmitte messen. **Erwartet:** Breite und Höhe wie in der Tabelle, auf 0,5 mm genau.
3. Die Spanne über alle Spalten und über alle Zeilen messen (bei randlosen Formaten von der zweiten bis zur vorletzten
   Linie und die fehlenden Etiketten abziehen). **Erwartet:** wie in der Tabelle, auf 1 mm genau. Ist die Spanne
   gleichmäßig zu klein oder zu groß, skaliert der Drucker: Druckdialog und Treibereinstellungen prüfen.
4. Den Abstand des ersten Rahmens von der oberen und der linken Blattkante messen. **Erwartet:** die Ränder der
   Tabelle, auf 1 mm genau.

## 2. Lage auf dem Etikettenbogen

1. Die gedruckte Testseite deckungsgleich auf einen Etikettenbogen legen und beides gegen ein Fenster halten.
   **Erwartet:** Die Rahmen liegen auf den Stanzlinien.
2. Sind alle Rahmen gleichmäßig verschoben, den Versatz in mm notieren (nach rechts/links, nach oben/unten). Er wird
   am Format als Rand oben bzw. links korrigiert (Seite „Etiketten“ › Formate, ab M1-W6); danach die Schritte ab 1.1
   wiederholen.
3. Wächst der Versatz von einer Blattseite zur anderen, stimmt der Maßstab nicht: zurück zu Abschnitt 1.

## 3. Sammeldruck auf dem Etikettenbogen

1. Den Sammeldruck des Formats auf einen Etikettenbogen drucken (100 %), nur Seite 1. **Erwartet:** Das erste
   Etikett bleibt leer, ab dem zweiten ist jedes belegt.
2. Code und Text ansehen. **Erwartet:** Jeder Code sitzt mit weißem Rand rundum ganz auf seinem Etikett; kein Text
   reicht über die Stanzlinie; der lange Text ist auf die Zeilenzahl des Formats umbrochen und endet mit „…“.
3. Die Kante eines Codes messen (ohne den weißen Rand). **Erwartet:** das Maß der Tabelle, mindestens 12 mm.
4. Bei den randlosen Formaten die äußeren Etiketten ansehen. **Erwartet:** Nichts ist abgeschnitten. Fehlt außen ein
   Stück Text oder Code, den Druckerrand notieren (wie viele mm druckt der Drucker am Rand nicht?).
5. Seite 2 auf Normalpapier drucken. **Erwartet:** Sie beginnt oben links, ohne leeren Platz.

## 4. Lesen der gedruckten Codes

1. Drei verschiedene Codes mit dem Telefon lesen, aus etwa 15 cm Abstand. **Erwartet:** Der gelesene Text beginnt
   mit `grocman:p:` und endet mit einer Nummer; gleiche Texte auf den Etiketten ergeben dieselbe Nummer.
2. Dasselbe mit dem Handscanner in einen Texteditor. **Erwartet:** derselbe Text, gefolgt von einem Zeilenwechsel.
   Schreibt der Scanner `ö` statt `:` oder vertauscht er `y` und `z`, steht er auf einer anderen Tastaturbelegung als
   der Rechner: Belegung notieren.
3. Ein Etikett auf ein rundes Glas kleben (oder das Papier um ein Glas legen) und lesen. **Erwartet:** lesbar. Wenn
   nicht, Durchmesser des Glases und Format notieren.
4. Ein Etikett auf eine Gefrierdose kleben, einen Tag ins Gefrierfach legen und mit Reif darauf lesen. **Erwartet:**
   Nach dem Abwischen lesbar; das Etikett hält.
5. Den kleinsten Code (40er- oder 65er-Bogen, falls vorhanden) bei schwachem Licht lesen. **Erwartet:** lesbar; wenn
   nur mit Mühe, notieren, damit das Format einen größeren Code bekommt.

## 5. Druck aus der Weboberfläche (ab M1-W6)

1. Drei Lebensmittel mit unterschiedlich langen Namen in die Druckliste legen, eines davon mit eigenem Kurztext, und
   Kopien eintragen. **Erwartet:** Die Vorschau zeigt den Bogen im richtigen Seitenverhältnis und jeden Text so
   gekürzt, wie er gedruckt wird.
2. In der Vorschau den ersten freien Platz eines angebrochenen Bogens anklicken, „PDF erzeugen“. **Erwartet:** Das
   PDF öffnet in einem neuen Reiter, der Hinweis auf 100 % steht daneben, und der Ausdruck beginnt genau auf dem
   gewählten Platz.
3. Nach dem Druck fragt der Dialog, ob die Druckliste geleert werden soll. **Erwartet:** „Nein“ lässt sie stehen,
   auch nach Ab- und Anmelden.
4. Ein gedrucktes Etikett in der Weboberfläche (Suche) und in der App scannen. **Erwartet:** Das Lebensmittel wird
   gefunden, wie mit einem Barcode.

## Ergebnis

| Abschnitt | Format | Drucker, Programm | in Ordnung? | Abweichung |
|---|---|---|---|---|
| 1 Maßhaltigkeit | | | | |
| 2 Lage | | | | |
| 3 Sammeldruck | | | | |
| 4 Lesen (Telefon, Handscanner) | | | | |
| 5 Weboberfläche | | | | |
