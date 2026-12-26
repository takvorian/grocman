# Prüfanleitung M1 – Scannen mit der Kamera (Weboberfläche)

Praxistest für das, was die automatischen Tests nicht zeigen können: Sie lesen gezeichnete Codes aus einer
vorgetäuschten Kamera in Chromium unter Windows. Ob eine echte Kamera echte Packungen liest, wie lange das dauert, ob
dabei falsche Nummern entstehen und wie sich Telefon, Tablet und andere Browser verhalten, zeigt nur das Gerät
(W04.4, W05.1, W27.1, FM-QR-2; Abweichung D49). Jeder Schritt nennt das erwartete Ergebnis. Abweichungen mit Gerät,
Browser, Schritt und – bei einer falsch gelesenen Nummer – einem Foto der Packung notieren.

## Vorbereitung

- Die Kamera gibt der Browser nur über eine sichere Verbindung frei: GrocMan über `https://…` öffnen oder auf dem
  Rechner selbst über `http://localhost:…`. Über `http://` und die Netzwerkadresse des Servers fehlt die Schaltfläche
  „Mit Kamera scannen“ absichtlich (Schritt 6.1).
- Ein Benutzer mit dem Recht, Stammdaten zu ändern; zwei Lebensmittel, eines davon mit einem bekannten Barcode.
- Packungen: eine mit EAN-13 (Milch, Nudeln), eine kleine mit EAN-8, eine zerknitterte Tüte, eine glänzende Dose,
  wenn vorhanden ein Umkarton mit ITF-14 und ein Artikel mit Code 128.
- Ein gedrucktes GrocMan-Etikett (siehe `M1-Etikettendruck.md`) und, wenn vorhanden, ein altes Grocy-Etikett.
- Geräte: ein Laptop mit Kamera; ein Android-Telefon mit Chrome (dort liest der eingebaute Barcode-Leser des Browsers,
  nicht der mitgelieferte); wenn vorhanden ein iPhone oder iPad und Firefox.

**Wichtig bei jedem gelesenen Code:** die angezeigte Nummer mit der aufgedruckten vergleichen. Die Kamera ist so
gebaut, dass sie lieber nichts liest als eine falsche Nummer; ein beschädigter, zerkratzter oder halb verdeckter Code
kann trotzdem falsch gelesen werden. Jede falsche Nummer ist ein Befund.

## 1. Etiketten-Seite (W27.1)

1. „Etiketten“ öffnen, „Mit Kamera scannen“ wählen, die Kamera erlauben. **Erwartet:** Der Dialog zeigt das Livebild;
   am Telefon startet die Kamera auf der Rückseite.
2. Die Packung mit dem bekannten EAN-13 gerade und formatfüllend vor die Kamera halten. **Erwartet:** Der Code wird
   innerhalb von etwa zwei Sekunden gelesen, der Dialog schließt sich, das Lebensmittel steht auf der Druckliste, und
   die Kameraleuchte geht aus.
3. Dieselbe Packung noch einmal scannen. **Erwartet:** Die Anzahl des Lebensmittels auf der Druckliste steigt.
4. Das gedruckte GrocMan-Etikett scannen, danach das Grocy-Etikett. **Erwartet:** Das jeweilige Lebensmittel kommt auf
   die Druckliste.
5. Eine Packung scannen, die GrocMan nicht kennt. **Erwartet:** Die Seite sagt, dass der Code unbekannt ist; nichts
   kommt auf die Liste.

## 2. Barcode-Dialog eines Lebensmittels (W04.4)

1. Lebensmittel öffnen, Reiter „Barcodes“, „Barcode hinzufügen“, „Mit Kamera scannen“. Eine neue Packung scannen.
   **Erwartet:** Die Nummer steht im Feld „Barcode“ und stimmt mit der aufgedruckten überein; nach „Speichern“ steht
   sie in der Liste.
2. Im selben Dialog die Packung scannen, deren Barcode schon zu einem anderen Lebensmittel gehört. **Erwartet:** Der
   Dialog sagt, zu welchem Lebensmittel der Barcode gehört.
3. Im selben Dialog ein Etikett (QR-Code) scannen. **Erwartet:** Die Kamera bleibt offen und sagt, dass der Code
   gelesen, hier aber nicht verwendet wird.

## 3. Neues Lebensmittel (W05.1)

1. „Neues Lebensmittel“, „Mit Kamera scannen“, eine Packung scannen. **Erwartet:** Der Barcode steht im Feld, die
   Suche startet einmal, und die Felder werden gefüllt wie nach einem Scan mit dem Handscanner.
2. Etwas eintippen, die Kamera öffnen und die Zurück-Taste des Browsers (am Telefon: die Zurück-Geste) benutzen.
   **Erwartet:** Die Frage „Änderungen verwerfen?“ erscheint; solange sie offen ist, wird kein Code übernommen. Nach
   „Abbrechen“ der Frage liest die Kamera weiter.

## 4. Schwierige Codes

1. Der Reihe nach scannen: den kleinen EAN-8, die zerknitterte Tüte, die glänzende Dose, eine Packung bei schwachem
   Licht, eine leicht schräg gehaltene Packung. **Erwartet:** Jeder Code wird richtig gelesen oder gar nicht; näher
   und gerader halten hilft. Stark zerknitterte Codes und Codes mit sehr niedrigen Strichen werden oft nicht gelesen;
   die Tüte glatt streichen hilft. Notieren, was nicht gelesen wurde.
2. Einen Code scannen und dabei die rechte Hälfte mit dem Daumen verdecken; danach einen Code mit einem Strich quer
   durch (Kugelschreiber auf einem Ausdruck, senkrecht über alle Striche). **Erwartet:** Es wird nichts gelesen. Eine
   übernommene Nummer mit der aufgedruckten vergleichen und, wenn sie abweicht, mit Foto notieren.
3. Wenn vorhanden: einen ITF-14 auf einem Umkarton und einen Code 128 scannen. **Erwartet:** Sie werden gelesen, wenn
   sie groß genug im Bild sind; ITF-Codes anderer Länge und UPC-E werden mit der Kamera absichtlich nicht gelesen
   (D49), mit dem Handscanner schon.

## 5. Kamera aus, Störungen

1. Bei offenem Dialog den Tab wechseln oder das Telefon sperren. **Erwartet:** Die Kameraleuchte geht aus; bei der
   Rückkehr geht sie wieder an und der Dialog liest weiter.
2. Den Dialog mit „Abbrechen“, mit Escape und mit dem Schließen-Kreuz beenden. **Erwartet:** Die Leuchte ist jedes Mal
   aus, der Fokus steht wieder auf „Mit Kamera scannen“.
3. Die Kamera-Erlaubnis im Browser entziehen und den Dialog öffnen. **Erwartet:** Ein verständlicher Text; nach dem
   Erlauben in den Browser-Einstellungen funktioniert „Erneut versuchen“.
4. In einem anderen Programm einen Videoanruf starten und dann scannen. **Erwartet:** Eine verständliche Meldung, dass
   die Kamera belegt ist.
5. Am Laptop mit zwei Kameras (eingebaut und extern): im Dialog die Kamera wechseln, die gewählte abziehen, „Erneut
   versuchen“. **Erwartet:** Die andere Kamera übernimmt.

## 6. Ohne sichere Verbindung, andere Geräte

1. GrocMan über `http://` und die Netzwerkadresse des Servers öffnen. **Erwartet:** An keiner der drei Stellen gibt es
   „Mit Kamera scannen“; alles andere funktioniert, Tippen und Handscanner eingeschlossen.
2. Die Abschnitte 1, 2.1 und 4 am Android-Telefon mit Chrome wiederholen. **Erwartet:** wie oben. Hier liest der
   Barcode-Leser des Browsers selbst; besonders auf falsch gelesene Nummern achten (Schritt 4.2).
3. Wenn vorhanden: Abschnitt 1 mit iPhone oder iPad und mit Firefox wiederholen. **Erwartet:** wie oben; diese Browser
   wurden bisher gar nicht geprüft.

## Ergebnis

| Schritt | Gerät / Browser | In Ordnung? | Bemerkung |
|---|---|---|---|
| 1 Etiketten-Seite | | | |
| 2 Barcode-Dialog | | | |
| 3 Neues Lebensmittel | | | |
| 4 Schwierige Codes | | | |
| 5 Kamera aus, Störungen | | | |
| 6 Ohne sichere Verbindung, andere Geräte | | | |
