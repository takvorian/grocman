# GrocMan – Pflichtenheft Teil 3: Android-App

Zurück zur [Übersicht](Pflichtenheft.md) · Fachregeln: [Teil 1](Pflichtenheft-1-Fachmodell.md)

Die App deckt die Arbeit dort ab, wo man keinen PC hat: in der Küche, am Vorratsregal, im Markt. Umfang nach Lastenheft 2.2: generell QR-Scan in allen Lebensmittelfeldern und Anmeldung mit Biometrie, dazu Lebensmittel anlegen, Kochen, Öffnen/Umlagern, Verbrauch/Verderb, Inventur, Einkauf. Stammdatenpflege über die Neuanlage hinaus, Rezeptbearbeitung, Wochenplan-Erstellung, Journal und Einstellungen bleiben dem Web vorbehalten.

Jede Skizze zeigt mehrere Bildschirme nebeneinander.

## 0. Gemeinsames (A00)

- **A00.1** Technik nach [Übersicht 2.2](Pflichtenheft.md): Kotlin, Jetpack Compose, eine Activity, Navigation mit Deep Links, App-Kennung `de.tiktak.grocman`, ab Android 8.0.
- **A00.2** Untere Navigation: Start · Kochen · Bestand · Einkauf · Mehr (Inventur, Lebensmittel anlegen, Meldungen, Einstellungen).
- **A00.3** Bedienung über große Piktogramm-Schaltflächen mit denselben Symbolen wie im Web (W00.9); jede hat eine Beschriftung oder Inhaltsbeschreibung (Bedienungshilfen). Mindestgröße der Tippflächen 48 dp.
- **A00.4** Der Scanner ist von überall erreichbar (Kamerasymbol in der Kopfzeile). Er erkennt EAN/UPC/GTIN und die QR-Codes von GrocMan (FM-QR-1) und Grocy (FM-QR-7) in derselben Ansicht, arbeitet ohne Cloud-Dienst und bietet Taschenlampe und Handeingabe.
- **A00.5** Texte kommen vom Server und werden zwischengespeichert, mit eingebauten Texten als Rückfall (Q-I18N-4). Sprachwechsel in den Einstellungen wirkt sofort ohne Neustart.
- **A00.6** Jede Buchung trägt einen Idempotenz-Schlüssel (FM-BK-6) und zeigt danach eine Bestätigung mit „Rückgängig“.
- **A00.7** Netzverhalten: Ohne Verbindung arbeiten Einkaufszettel und ein laufender Kochvorgang weiter (Postausgang, A03.8, A08.6); alle anderen Funktionen zeigen eine klare Meldung „keine Verbindung“ und verlieren keine Eingaben. Ein Symbol zeigt ausstehende Übertragungen.
- **A00.8** Rechte: Funktionen ohne Berechtigung werden ausgeblendet (Q-SEC-7).
- **A00.9** Helles und dunkles Farbschema nach Systemeinstellung. Hoch- und Querformat; im Kochmodus bleibt der Bildschirm an.
- **A00.10** Scan in allen Lebensmittelfeldern (Lastenheft 2.2.1): Jedes Feld, in dem ein Lebensmittel gewählt wird – Verbrauch, Verderb, Öffnen, Umlagern, Inventur-Fund, Einkaufszettel, Einbuchen, Zutat zuordnen –, hat neben der Suche ein Scan-Symbol. Der Scan eines Lebensmittel-QR-Codes oder Barcodes setzt das Feld und springt zum nächsten. Ein Barcode bringt zusätzlich seine Packungsgröße mit, der QR-Code nicht (FM-QR-2). Unbekannte Codes bieten „Lebensmittel anlegen“ (Barcode) bzw. melden „unbekanntes Etikett“ (QR). Der Baustein ist für alle Dialoge derselbe.
- **A00.11** Biometrie (Lastenheft 2.2.1, Q-SEC-11): Nach der ersten Anmeldung bietet die App „Mit Fingerabdruck oder Gesicht entsperren“ an. Danach verlangt sie beim Start und nach einer einstellbaren Zeit im Hintergrund (sofort, 1, 5, 15 Minuten; Vorgabe 5) die Entsperrung über den Systemdialog; Rückfall ist die Gerätesperre (PIN, Muster). Das Geräte-Token ist mit einem Schlüssel verschlüsselt, den das Gerät nur nach der Entsperrung freigibt. Wird am Gerät ein Fingerabdruck hinzugefügt oder die Sperre entfernt, verfällt der Schlüssel und die App verlangt die Anmeldung mit Passwort. Solange ein Kochvorgang oder der Einkaufszettel im Vordergrund ist, sperrt die App nicht neu; Timer-Meldungen und ihr „Stopp“ funktionieren auch gesperrt, der Sprung zum Schritt verlangt die Entsperrung. Ohne eingerichtete Biometrie am Gerät bleibt es bei der Anmeldung nach A01.1.

---

## A01 Anmeldung, Entsperren, Start, Scan-Schnellaktionen

![A01](skizzen/A01.png)

- **A01.1** Erststart: Server-Adresse, Benutzername, Passwort, Sprache – oder QR-Code aus dem Web-Profil scannen (enthält Adresse und ein einmaliges Anmeldetoken). Die App erhält ein Geräte-Token (Q-SEC-3) und speichert es verschlüsselt; das Passwort wird nicht gespeichert. Anschließend folgt das Angebot, die Biometrie einzurichten (A00.11); bei späteren Starts erscheint statt der Anmeldung nur die Entsperrung.
- **A01.2** Wird das Token widerrufen oder läuft es ab, führt die App zur Anmeldung zurück; der Postausgang bleibt erhalten.
- **A01.3** Start: Kacheln Kochen (mit nächster Mahlzeit), Einkauf (offene Positionen), Verbrauch, Verderb, Öffnen, Umlagern, Inventur, Neu. Darunter offene Hinweise mit Schnellaktion (z. B. Eier in die Kühlung umlagern).
- **A01.4** Scan-Schnellaktionen: Nach dem Scan zeigt die App das Lebensmittel mit Packungsgröße und Bestand und die Aktionen Verbrauch, Öffnen, Verderb, Umlagern, auf den Zettel, Einbuchen. Unbekannter Barcode führt zu „Lebensmittel anlegen“ (A02) mit dem Barcode. „Preisverlauf“ zeigt die Preise des Lebensmittels (A08.10).
- **A01.5** Meldungen: Hinweise nach FM-N-3 als Systemmeldungen (Kanal „Vorrat“), abschaltbar je Ereignis; Tippen öffnet den betroffenen Bestandssatz.
- **A01.6** Einstellungen der App: Server, Abmelden, Sprache, Farbschema, Biometrie ein/aus und Sperrzeit, Meldungen, Signalton der Timer, Postausgang ansehen.

## A02 Lebensmittel anlegen (Barcode und Assistent)

![A02](skizzen/A02.png)

- **A02.1** Start mit dem Scanner; Suche der Artikelmerkmale wie im Web (FM-P-5, FM-BC). Bekannter Barcode → direkt zum Lebensmittel. „Ohne Barcode“ überspringt den Scan.
- **A02.2** Assistent in vier Seiten, Wischen oder „Weiter/Zurück“, Fortschrittspunkte:
  1. **Was ist es?** Bild, Bezeichnung, Produktgruppe, Einkaufsstätte. Bei ähnlichem vorhandenen Lebensmittel: „Barcode dort anhängen“ statt Neuanlage.
  2. **Einheiten und Packung:** Bestandseinheit, Inhalt dieser Packung als barcode-spezifische Umrechnung (FM-P-4), Mindestbestand, Energie.
  3. **Lagerung und Haltbarkeit:** Standard-Lagerort, Verbrauchsort, beim Öffnen umlagern, MHD-Vorschlag, nach Öffnen, zu kühlen ab.
  4. **Bestand:** optional gleich einbuchen (Menge in Packungen oder Bestandseinheit, Lagerort, MHD, Preis, geöffnet; weitere Bestandssätze).
- **A02.3** Vorbefüllte Felder aus der Barcode-Suche sind markiert. Vorgaben für Seite 3 kommen aus dem zuletzt angelegten Lebensmittel derselben Produktgruppe, sonst aus den Einstellungen.
- **A02.4** Pflicht sind nur Bezeichnung und Bestandseinheit; „Speichern“ ist ab Seite 1 über das Menü möglich. Verlassen mit Eingaben fragt nach.
- **A02.5** Foto aufnehmen als Produktbild (wird verkleinert hochgeladen).

## A03 Kochen – Auswahl, Zutaten, Schritt, Timer

![A03](skizzen/A03.png)

- **A03.1** Rezeptauswahl wie in der Cookbook-App: Reiter „Wochenplan“ (Tage mit Mahlzeiten, heute zuerst, Reste als Verweis, Blättern zwischen Wochen) und „Rezepte“ (Suche, Kategorien).
- **A03.2** Zutatenübersicht: Portionen wählen, je Zutat Bedarf, Lagerort und Bestand, Warnungen (fehlt, läuft ab, nur in anderem Zustand vorrätig) und die Piktogramm-Aktionen Verbrauch, Öffnen, Verderb, Zustand ändern, Storno (FM-CK-4). „Kochen starten“ legt den Kochvorgang an (FM-CK-1) bzw. setzt einen laufenden fort.
- **A03.3** Schrittanzeige: ein Schritt je Seite in großer Schrift, Blättern durch Wischen (wie Cookbook), Fortschrittsbalken, Mengen umgerechnet und hervorgehoben. Darunter die Zutaten des Schritts mit denselben Aktionen.
- **A03.4** Am Schritt: Timer starten (Dauer des Schritts vorbelegt), Notiz, Sprachnotiz, Zutatenübersicht. Ein laufender Timer steht in der Kopfzeile; Tippen öffnet die Timer.
- **A03.5** „Schritt abschließen“ zeigt den Buchungsvorschlag (A04.1), bucht und blättert weiter. Ohne buchende Zutaten wird sofort abgeschlossen.
- **A03.6** Timer (FM-CK-10): mehrere gleichzeitig, je mit Name, Bezug zum Schritt, Start, Pause, Zurücksetzen, Löschen; neuer Timer mit Vorschlag aus dem aktuellen Schritt. Laufende Timer erscheinen als dauerhafte Meldung mit Restzeit.
- **A03.7** Ablauf eines Timers: Signalton (einstellbar) und Vibration bis „Stopp“, Meldung mit „Stopp“ und „+1 Min.“, auch bei gesperrtem Gerät und geschlossener App (exakter Alarm). Tippen auf die Meldung springt zum Rezeptschritt.
- **A03.8** Ohne Netz: Das Rezept des laufenden Kochvorgangs ist vollständig lokal; Schrittabschlüsse und Buchungen gehen in den Postausgang und werden später in Reihenfolge übertragen. Bestandsangaben sind dann als „Stand von …“ gekennzeichnet.
- **A03.9** Lebensmittel öffnen und umlagern, Verderb buchen und Zustand ändern sind aus dem Kochmodus direkt möglich (Lastenheft 2.2.3), ohne ihn zu verlassen (untere Blätter).

## A04 Kochen – Schrittabschluss, Notiz, Timer-Meldung, Rezeptabschluss

![A04](skizzen/A04.png)

- **A04.1** Schrittabschluss (FM-CK-3): Liste der vorgeschlagenen Abbuchungen mit Haken, Menge änderbar, Bestandssatz wählbar. Bereits in der Übersicht Gebuchtes ist als „gebucht“ gekennzeichnet und nicht angehakt. „Buchen & weiter“ / „Ohne Buchung“.
- **A04.2** Angebrochenes Gebinde: Angebot, den Rest als geöffnet an den Verbrauchsort umzulagern (FM-CK-5).
- **A04.3** Notiz (FM-CK-11): tippen oder sprechen. Beim Sprechen erscheint der erkannte Text laufend; nach dem Ende lässt er sich korrigieren, neu sprechen oder mit einem Tipp speichern. Die Aufnahme wird als befristete Sicherung mitgespeichert, wenn das Gerät gleichzeitiges Aufnehmen und Erkennen erlaubt und die Einstellung es vorsieht; ein Symbol an der Notiz zeigt, dass sie noch abspielbar ist. Vorhandene Notizen des Schritts werden angezeigt. Mikrofonberechtigung wird erst bei der ersten Sprachnotiz erfragt.
- **A04.4** Timer-Meldung auf dem Sperrbildschirm mit Aktionen; mehrere laufende Timer werden zusammengefasst.
- **A04.5** Rezept abschließen (FM-CK-8): Rückfrage mit den ausstehenden Buchungen und „Alle abschließen“. Darunter „Einlagern“ (FM-CK-9): gekochte Portionen, davon einlagern (−/＋), Lagerort als Marken, Verbrauchsdatum, Behälterart.
- **A04.6** Reste essen (FM-MP-8): Im Wochenplan-Reiter zeigt eine Reste-Mahlzeit das eingelagerte Gericht; „Gegessen“ bucht die Portionen ab.

## A05 Öffnen und Umlagern

![A05](skizzen/A05.png)

- **A05.1** Lebensmittelwahl per Scan oder Suche; Vorschlagsliste mit zuletzt benutzten Lebensmitteln.
- **A05.2** Öffnen (FM-BK-10): Bestandssatz (Vorschlag nach FM-S-4 unter den ungeöffneten), Menge in Packungen oder Bestandseinheit, automatisches Umlagern an den Verbrauchsort (Ziel änderbar), neues Fälligkeitsdatum als Vorschlag. Schaltflächen „Öffnen & umlagern“ und „Nur öffnen“.
- **A05.3** Umlagern (FM-BK-11, FM-BK-12): Bestandssatz, Menge, Ziel-Lagerort als große Marken (zuletzt benutzte und Verbrauchsort zuerst), Hinweise zu Kühlung und Gefrier.
- **A05.4** Weitere Aktionen am Bestandssatz: Trennen, Mischen („in diesen Behälter schütten“, mit Wahl des Fälligkeitsdatums), Zustand ändern (wenn gepflegt), Behälterart und Tara ändern – gleiche Regeln wie W20 und FM-CT.
- **A05.5** Lagerort- und Bestandssatz-Scan **(Kann, FM-QR-8)**: Lagerorte und Bestandssätze können einen QR-Code tragen (Druck über W27); der Scan wählt das Ziel bzw. den Satz.

## A06 Verbrauch und Verderb

![A06](skizzen/A06.png)

- **A06.1** Verbrauch (FM-BK-8): Lebensmittel per Scan/Suche, Menge mit −/＋ und Schnellwahl (½, 1, alles, andere Einheit), Bestandssatz-Vorschlag, Schlüssel.
- **A06.2** Verderb (FM-BK-9): Bestandssatz, Menge (Vorgabe ganzer Satz), Grund als Pflicht, Notiz, optional Foto (wird als Anhang an den Vorgang gespeichert).
- **A06.3** Schnellverbrauch aus der Bestandsliste: Wischen nach rechts bucht die Schnellverbrauchsmenge, Wischen nach links öffnet „Verderb“.
- **A06.4** Reiter „Bestand“: durchsuchbare Bestandsliste mit den Filtern Lagerort, Status und Zustand; Tippen zeigt die Bestandssätze mit allen Aktionen.

## A07 Inventur mit Taragewicht

![A07](skizzen/A07.png)

- **A07.1** Offene Inventuren fortsetzen (auch im Web begonnene, FM-INV-6) oder neue beginnen: je Lagerort, Lebensmittel oder Produktgruppe.
- **A07.2** Zählliste mit Fortschritt; gezählte Zeilen zeigen Ist und Differenz. Scan springt zur Zeile; „＋“ ergänzt einen Fund (FM-INV-4).
- **A07.3** Zählen: Reiter „Wiegen“ (Brutto eingeben, Tara wird abgezogen, Ist und Differenz groß angezeigt) und „Menge direkt“. Schaltflächen „= Soll“, „nicht da“, „MHD ändern“, „Überspringen“, „Übernehmen ›“ (weiter zur nächsten Zeile).
- **A07.4** Taragewichterfassung: Die Tara kommt vom Bestandssatz, sonst als Vorschlag von der Behälterart bzw. vom Lebensmittel (FM-CT-2). In der Zählzeile lässt sich die Behälterart wählen (Liste mit Leergewicht) oder das Leergewicht von Hand erfassen; beides wird am Bestandssatz gespeichert (FM-INV-2). Bei Einheiten ohne Gewichtsbezug entfällt der Reiter „Wiegen“.
- **A07.5** „Abschließen & buchen“ mit Zusammenfassung und Schlüssel (FM-INV-5).

## A08 Einkauf

![A08](skizzen/A08.png)

- **A08.1** Auswahl der Einkaufsstätte über große Schaltflächen mit Logo (ohne Logo: Name auf Farbe) und Zähler der offenen Positionen; dazu „Alle Stätten“ und die Prüfliste „Vor dem Einkauf prüfen“ (FM-SH-7).
- **A08.2** Einkaufszettel der Stätte, gruppiert nach Produktgruppen in der gespeicherten Reihenfolge (FM-SH-4). Tippen hakt ab, Abgehaktes rutscht ans Gruppenende; lang drücken öffnet Menge und Verschieben.
- **A08.3** Mengenänderung mit −/＋; Verschieben zu einer anderen Einkaufsstätte ganz oder mit Teilmenge (FM-SH-3); Entfernen.
- **A08.4** „Auf den Zettel“: Suche nach Lebensmitteln oder freier Text, Liste „unter Mindestbestand“; der Scan eines Barcodes setzt das Lebensmittel mit seiner Packungsgröße auf den Zettel, der Scan eines QR-Etiketts (z. B. am leeren Vorratsglas) mit der Einkaufseinheit.
- **A08.5** „Einkauf beenden“: Abgehaktes verbuchen (wie W13, als Liste mit je einer Karte pro Position: Menge, Lagerort, MHD, Preis; Scan setzt die Packungsgröße) oder „später am PC verbuchen“.
- **A08.6** Offline-Betrieb und Abgleich nach FM-SH-11; der Bildschirm bleibt im Einkaufszettel an. Mehrere Geräte sehen Änderungen der anderen nach dem nächsten Abgleich (bei Verbindung alle 15 Sekunden).
- **A08.7** Mehrere offene Zettel (FM-SH-1): Auswahl in der Kopfzeile, der Standardzettel ist vorgewählt und gekennzeichnet; „Auf den Zettel“ aus anderen Dialogen nimmt den Standardzettel.
- **A08.8** Kassenbon fotografieren (aus „Einkauf beenden“ und aus dem Menü des Zettels): Kamera mit Rahmenhilfe; lange Bons in mehreren Aufnahmen von oben nach unten; jede Aufnahme lässt sich prüfen, wiederholen und zuschneiden. Die Texterkennung läuft im Gerät ohne Cloud-Dienst (FM-RC-2). Ohne Verbindung bleibt die Aufnahme im Gerät und wird beim nächsten Kontakt übertragen (A00.7).
- **A08.9** Vergleich mit dem Einkaufszettel als Liste in den Gruppen nach FM-RC-8, je Zeile eine Karte: Artikeltext, Lebensmittel (Vorschlag sicher oder unsicher, Suche, Scan der Ware nach A00.10), Menge, Betrag, Preis je Einheit mit Veränderung zum letzten Preis und die Entscheidung buchen · nur Preis · ignorieren. Der Kopf zeigt Einkaufsstätte, Datum, Summe und die Hinweise nach FM-RC-4; Tippen auf eine Karte zeigt den zugehörigen Ausschnitt des Fotos. „Übernehmen“ führt ins Verbuchen (A08.5) mit Mengen und Preisen des Bons bzw. übernimmt nur die Preise (FM-RC-9); „später am PC“ lässt den Entwurf für W28 stehen.
- **A08.10** Preisverlauf (nur lesend): Aus einer Position des Zettels und aus den Scan-Schnellaktionen (A01.4) zeigt die App den letzten Preis je Einkaufsstätte und den Verlauf als Diagramm mit Zeitraumwahl (FM-PR-6), darunter die Einträge als Liste.

---

## Abgleich mit Lastenheft 2.2

| Lastenheft | Umsetzung |
|---|---|
| 2.2.1 Scan des Lebensmittel-QR-Codes in allen Lebensmitteleingabefeldern | A00.4, A00.10 |
| 2.2.1 Login mit Biometrie | A00.11, A01.1, A01.6 |
| 2.2.2 Anlage per Barcode, Wizard seitenweise | A02 |
| 2.2.3 Rezeptauswahl und Wochenplan, Schrittanzeige mit Blättern | A03.1, A03.3 |
| 2.2.3 Abbuchen nach Bestätigung des Schritts | A03.5, A04.1 |
| 2.2.3 mehrere Timer mit Start, Pause, Reset, Meldung, Signalton; Klick springt zum Schritt | A03.6, A03.7, A04.4 |
| 2.2.3 Öffnen, Umlagern, Verderb, Zustand über Piktogramm-Schaltflächen | A03.2, A03.9 |
| 2.2.3 Buchungen in der Zutatenübersicht, kein doppeltes Buchen | A03.2, A04.1 |
| 2.2.3 Notizen und Sprachaufnahme, später abrufbar | A04.3, W14.4, W17.6 |
| 2.2.4 Öffnen mit automatischem Umlagern, manuelles Umlagern | A05 |
| 2.2.5 Verbrauch, Verderb | A06 |
| 2.2.6 Inventur je Produkt/Lagerort, Tara | A07 |
| 2.2.7 Einkaufszettel, Setzen von Produkten, je Stätte gruppiert, große Logo-Buttons, Verschieben auch von Teilmengen | A08 |
| 2.2.7 Kassenbon fotografieren, Vergleich mit dem Einkaufszettel, Preise übernehmen, Preis-Chart je Lebensmittel | A08.8–A08.10, FM-RC, FM-PR |
