# Prüfanleitung M3 – Handscanner in der Weboberfläche

Praxistest für das, was die automatischen Tests nicht zeigen können: Sie erzeugen die Tasten eines Scanners künstlich
und mit festen Abständen. Wie schnell der eigene Handscanner wirklich sendet, ob er zwischendurch stockt, womit er
einen Code abschließt und wie sich andere Browser und ein Passwortprogramm verhalten, zeigt nur das Gerät (W04.4,
W05.1, W19, W27.1, Q-UX-1; Abweichung D88). Jeder Schritt nennt das erwartete Ergebnis. Abweichungen mit Scanner,
Browser, Schritt und der Stelle notieren, an der der Fokus stand.

## Worum es geht

Ein Scanner tippt den Code wie eine Tastatur und drückt am Ende Enter. GrocMan erkennt einen Scan daran, dass die
Tasten höchstens 50 ms auseinander liegen. Ein erkannter Scan drückt nirgends etwas: keine Schaltfläche, keinen Link,
kein Kontrollkästchen, und er speichert nie. Entweder nimmt ihn die Stelle an, die gerade scannt (Lebensmittelwahl
einer Buchung, Barcode-Dialog, neues Lebensmittel, Etiketten-Seite), oder die Seite sagt einmal, dass er nicht
verwendet wurde.

**Bekannte Grenze:** Ein Scanner, der langsamer sendet als 50 ms je Zeichen oder mitten im Code stockt, wird nicht als
Scan erkannt. Seine Zeichen landen dann wie getippt im fokussierten Feld, und sein Enter drückt die Schaltfläche, auf
der der Fokus steht. Deshalb zuerst Abschnitt 1.

## Vorbereitung

- Der Handscanner, als Tastatur angeschlossen (USB oder Bluetooth), mit Enter als Abschluss.
- Die Anleitung des Scanners: gesucht ist die Einstellung für den Abstand zwischen den Zeichen (oft „Inter-character
  delay“, „Tastaturverzögerung“ oder „Keyboard speed“).
- Ein Benutzer mit den Rechten zum Buchen und für Stammdaten; ein Lebensmittel mit bekanntem Barcode und Bestand, eine
  Packung, die GrocMan nicht kennt, und ein gedrucktes GrocMan-Etikett.
- Wenn vorhanden: ein Passwortprogramm im Browser, Firefox und ein Scanner über Bluetooth.

## 1. Geschwindigkeit des Scanners

1. Den Zeichenabstand am Scanner auf das Minimum stellen (meist 0 ms; oft ein Konfigurationscode aus der Anleitung).
2. Bestandsseite öffnen, einmal auf die Überschrift klicken, damit kein Feld den Fokus hat, und die bekannte Packung
   scannen. **Erwartet:** Unten erscheint „Der gescannte Code wurde nicht verwendet: Hier wird im Moment nichts
   gescannt.“ Sonst ändert sich nichts.
3. Dasselbe zehnmal hintereinander, auch mit einem langen Code (Etikett, Code 128). **Erwartet:** jedes Mal dieselbe
   Meldung, nie Zeichen in einem Feld, nie eine gedrückte Schaltfläche.
4. Falls Zeichen in einem Feld landen oder etwas gedrückt wird: Der Scanner sendet zu langsam oder stockt. Notieren,
   bei welchem Code und wie oft. Mit Bluetooth-Scannern ist das wahrscheinlicher als mit Kabel.

## 2. Ein Scan drückt nichts

1. Etwas verbrauchen, sodass unten die Bestätigung mit „Rückgängig“ steht; mit Tab den Fokus auf „Rückgängig“ setzen
   und scannen. **Erwartet:** Die Buchung bleibt bestehen; die Seite sagt, dass der Code nicht verwendet wurde.
2. Ein Lebensmittel löschen wollen, bis die Rückfrage offen ist, und scannen. **Erwartet:** Die Rückfrage bleibt offen
   und unbeantwortet.
3. Den Fokus auf einen Eintrag der Navigation, auf eine Spaltenüberschrift der Bestandsliste und auf ein
   Kontrollkästchen setzen und jeweils scannen. **Erwartet:** keine Navigation, keine neue Sortierung, kein Haken.
4. In ein gewöhnliches Textfeld scannen, das keinen Barcode erwartet (Name eines Lagerorts). **Erwartet:** Das Feld
   hat danach wieder den Inhalt von vorher; die Seite sagt, dass der Code nicht verwendet wurde.

## 3. Stellen, die Scans annehmen

1. „Buchen“ – „Verbrauch“: die bekannte Packung scannen, egal wo der Fokus steht. **Erwartet:** Das Lebensmittel ist
   gewählt, der Fokus steht im ersten Feld der Buchung; es wurde nichts gebucht.
2. Im selben Dialog die Menge eintippen und noch einmal scannen. **Erwartet:** Der Code wird nicht übernommen, die
   Seite sagt warum; die Buchung wird erst mit der Schaltfläche gebucht.
3. „Neues Lebensmittel“: die unbekannte Packung scannen. **Erwartet:** Der Barcode steht im Feld, die Suche startet
   einmal; es wird nichts gespeichert. Dieselbe Packung noch einmal scannen. **Erwartet:** Die Seite sagt, dass das
   schon der Barcode dieses Lebensmittels ist, auch beim dritten Mal wieder.
4. Etiketten-Seite: das GrocMan-Etikett scannen. **Erwartet:** Das Lebensmittel kommt auf die Druckliste.
5. „Buchen“ – „Einkauf“: eine Packung scannen, deren Barcode einen Inhalt hat (500 g) und deren Lebensmittel eine
   Einkaufseinheit der Art Stück oder Packung hat. **Erwartet:** Vorgeschlagen wird 1 Einkaufseinheit, nicht 500 g.
   Dieselbe Packung noch einmal scannen. **Erwartet:** Aus 1 wird 2; es entsteht keine zweite Zeile.
6. Im Einkauf einen Tray scannen, dessen Barcode als Inhalt 12 Einkaufseinheiten nennt (12 Flaschen). **Erwartet:**
   Vorgeschlagen werden 12 Flaschen, nicht 1.

## 4. Passwörter und Suchfelder

1. Auf der Anmeldeseite den Fokus ins Feld „Passwort“ setzen und scannen. **Erwartet:** Die Zeichen stehen im Feld,
   das Enter sendet die Anmeldung ab (hier gewollt); nirgends auf der Seite erscheint der gescannte Text.
2. Angemeldet „Profil“ öffnen, mit dem Passwortprogramm das aktuelle Passwort einfügen lassen. **Erwartet:** Das
   Passwort erscheint nirgends lesbar auf der Seite, auch nicht in einer Meldung.
3. In das Suchfeld der Bestandsliste scannen. **Erwartet:** Der Code steht im Suchfeld und die Liste sucht danach;
   Suchfelder nehmen Scans wie getippten Text.

## 5. Tippen wie ein Mensch

1. In der Tabelle „Bestand als Tabelle bearbeiten“ schnell „7“ und Enter tippen, in der Bestandsliste per Tastatur
   zweimal schnell die Leertaste auf einer Spaltenüberschrift drücken. **Erwartet:** Beides wirkt wie getippt.
2. So schnell wie möglich zwei Zeichen und sofort Enter auf einer Schaltfläche. **Erwartet:** Höchstens dieses eine
   Enter geht verloren (D88 c); ein zweites Enter wirkt.

## Ergebnis notieren

- Scanner (Modell, Anschluss), eingestellter Zeichenabstand, Browser.
- Abschnitt 1: Wie oft von zehn Scans wurde der Scan erkannt?
- Jede Stelle, an der ein Scan etwas gedrückt, gespeichert oder in ein Feld geschrieben hat.
