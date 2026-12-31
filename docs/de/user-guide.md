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

„Bestand“ zeigt, was im Haus ist: jedes Lebensmittel mit der Menge, dem Ort und der Fälligkeit. Hinter jeder Zeile
stehen Bestandssätze. Ein Bestandssatz, kurz Satz, ist Ware, die in allem gleich ist: gleicher Lagerort, gleiche
Fälligkeit, gleicher Zustand, zusammen gekauft. Drei Packungen aus zwei Einkäufen sind deshalb mindestens zwei Sätze.
Zum Ansehen ist das Recht „Bestand ansehen“ nötig; alles, was den Bestand ändert, braucht „Bestand buchen“ und fehlt
ohne dieses Recht auf der Seite.

**Die Liste.** Unter „Anzeigen“ wählen Sie die Anordnung: „Je Lebensmittel“ hat eine Zeile je Lebensmittel, die Sie zu
ihren Sätzen aufklappen; „Einzelne Sätze“ zeigt jeden Satz in einer eigenen Zeile.

- **Menge.** In Klammern steht die zweite Einheit, wenn das Lebensmittel eine hat. Darunter steht, wie viel davon in
  einem Zustand wie „gekocht“ ist, und, wenn ein Filter nur einen Teil übrig lässt, wie viel es insgesamt ist.
- **Fälligkeit** und **Kühlen ab.** Bei einem Lebensmittel zählt der früheste Tag seiner Sätze. Ohne Datum läuft Bestand
  nie ab. „gekühlt“ steht bei einem Satz, der schon in einer Kühlung oder einem Gefrierschrank liegt.
- **Wert.** Was der Bestand gekostet hat.
- **Weitere Spalten**, etwa Produktgruppe, Zustand, Einkaufsstätte und „Gekauft am“, sind anfangs ausgeblendet.

**Status.** Die Spalte sagt, worum Sie sich kümmern sollten:

- **Läuft ab.** Die Fälligkeit ist nah. Wie viele Tage vorher das beginnt, steht in den Einstellungen unter „Bestand &
  Haltbarkeit“, getrennt für Mindesthaltbarkeits- und Verbrauchsdatum.
- **Abgelaufen.** Der Tag ist vorbei. Beim einzelnen Satz steht daneben, welches Datum es war, „MHD“ oder
  „Verbrauchsdatum“; in der Anordnung „Je Lebensmittel“ klappen Sie dafür die Zeile auf. Nach dem Verbrauchsdatum steht
  zusätzlich „Entsorgen“ da. Was abgelaufen ist, zählt nicht mehr zu „Läuft ab“.
- **Zu kühlen.** Der Tag, ab dem gekühlt werden soll, ist erreicht oder nah, und der Satz liegt an einem Lagerort vom
  Typ „Normal“. Sobald er in einer Kühlung oder einem Gefrierschrank liegt, verschwindet der Hinweis.
- **Geöffnet.** Der Satz ist angebrochen.
- **Unter Mindestbestand.** Es ist weniger da, als beim Lebensmittel als Minimum steht; die Zeile nennt das Minimum und
  was fehlt. Bestand untergeordneter Lebensmittel zählt mit, Bestand nach dem Verbrauchsdatum nicht. Geöffneter zählt
  mit, solange beim Lebensmittel „Geöffnetes zählt nicht zum Mindestbestand“ nicht angekreuzt ist.
- **Nicht vorrätig.** Es ist gar nichts da. Auch zu entsorgende Ware ist noch Bestand. Gerichte bekommen diesen Status
  nie.

**Suchen und filtern.** Die Suche findet Name und Barcode. Bei „Zustand“, „Kennzeichen“ und „Status“ können Sie mehrere
Werte wählen; gezeigt wird, was einen davon hat. Frisches finden Sie unter „Ohne Zustand“. Die Zahl hinter einem Status
sagt, wie oft er unter den übrigen Filtern vorkommt, unabhängig davon, welchen Status Sie gewählt haben. Lebensmittel
ohne Bestand erscheinen nur, wenn Sie nach „Nicht vorrätig“ oder „Unter Mindestbestand“ filtern, und nie zusammen mit
einem Filter, der Sätze betrifft (Lagerort, Lagerort-Typ, Zustand, Einkaufsstätte). Öffnet eine andere Seite die Liste
mit ihren Filtern, sagt das ein Hinweis, und „Mit meinen Filtern zeigen“ führt zu Ihren eigenen zurück.

**Summen.** Unter der Liste stehen die Zahl der Lebensmittel und der Bestandssätze und der „Warenwert“ von allem, was
die Filter übrig lassen, auch auf den übrigen Seiten. Sätze ohne eigenen Preis zählen mit dem letzten bekannten Preis
ihres Lebensmittels; ist auch keiner bekannt, fehlen sie im Warenwert. Beides steht mit der Zahl der Sätze darunter,
damit Sie sehen, wie weit Sie dem Wert trauen können.

**Buchen.** „Bestand buchen“ über der Liste bucht einen Einkauf ein. Die übrigen Buchungen beginnen in der Zeile (die
Dialoge beschreiben W19 und W20):

- **An einem Lebensmittel:** „Verbrauchen“, wenn Bestand da ist, und mit dem Recht „Stammdaten ansehen“ auch „Details“,
  das seine Seite öffnet (W04).
- **An einem Satz:** „Verbrauchen“, „Öffnen“ (nur solange er ungeöffnet ist), „Verderb“, „Umlagern“ und „Trennen“.
- **Im Menü eines Satzes:** unter „Zustand ändern“ die Aktionen, die für dieses Lebensmittel in seinem jetzigen Zustand
  gepflegt sind (W09), ohne inaktive und ohne solche, die in einen inaktiven Zustand führen, und unter „Angaben ändern“
  Menge, Fälligkeit, „Kühlen ab“, Behälterart und Tara und die Notiz.
- **Für mehrere Zeilen:** Markieren Sie sie. „Etiketten drucken“ setzt für jedes Lebensmittel ein Etikett auf Ihre
  Druckliste und öffnet sie (W27). „Mischen“ erscheint, sobald mindestens zwei Sätze desselben Lebensmittels im selben
  Zustand markiert sind.

**Viele Sätze auf einmal ändern.** „Tabellarisch bearbeiten“ öffnet die Bestandssätze als Tabelle, die Sie wie die der
Lebensmittel bedienen; beschrieben ist sie am Ende von W06.

**Bestand aus Grocy.** Ein importierter Satz ist genau das, was in Grocy steht; GrocMan schlägt nichts dazu vor. Sie
buchen mit ihm wie mit jedem anderen. Die Buchung des Imports selbst lässt sich nicht zurücknehmen: Stimmt eine Menge
nicht, korrigieren Sie den Satz mit „Menge korrigieren“. Ein importierter Satz bringt seinen Preis mit, wenn Grocy einen
kennt; frühere Buchungen und der Preisverlauf werden nicht übernommen.

Was ein weiterer Import mit den schon importierten Sätzen macht, hängt davon ab, was Sie dort wählen:

- **„Aktualisieren“** gleicht sie an Grocy an und schließt die, die es in Grocy nicht mehr gibt. Was der Import dabei
  nicht sicher deuten kann, lässt er stehen und meldet es.
- **„Unverändert lassen“** ändert keinen von ihnen; nur Neues kommt hinzu.
- **Sätze, an denen Sie seither etwas gebucht haben,** ändert er in keinem Fall. Eine stornierte Buchung zählt dabei
  nicht, und auch Behälterart, Tara und Notiz sind keine Buchung: Haben Sie nur diese eingetragen, folgt der Satz weiter
  Grocy, behält aber Ihre Einträge.

### W19 Dialoge Verbrauch, Verderb, Öffnen

Jede Änderung am Bestand ist eine Buchung. Sie öffnen einen Buchungsdialog in der Zeile auf der Seite „Bestand“, dann
stehen Lebensmittel und Satz schon fest, oder über „Buchungen“ in der Navigation; dort bleibt die Seite nach dem Buchen
für die nächste Buchung stehen. Nötig ist das Recht „Bestand buchen“. Dieser Abschnitt beschreibt, was für alle
Buchungen gilt, und danach Verbrauch, Verderb, Öffnen, Einkauf und die Korrektur eines Satzes; die übrigen stehen in
W20.

**Das Lebensmittel wählen.** Geben Sie Namen oder Barcode ein und drücken Sie „Suchen“, oder scannen Sie eine Packung
oder ein eigenes Etikett: mit dem Handscanner, wo immer der Fokus steht, oder mit der Kamera (siehe „Scannen mit der
Kamera“). Ein einziger Treffer ist sofort gewählt, sonst wählen Sie aus der Liste. Angeboten werden nur Lebensmittel,
für die Bestand geführt wird. Findet sich nichts, bietet die Seite „Lebensmittel anlegen“ an, wenn Sie Stammdaten
bearbeiten dürfen; beim Mischen und bei einem Zustandswechsel nicht. Ein Scan bucht nie, und er ersetzt nichts, was Sie
schon eingegeben haben: Wird er nicht verwendet, sagt das die Seite.

**Menge und Einheit.** Zur Wahl stehen die Einheiten, die sich in die Bestandseinheit des Lebensmittels umrechnen
lassen, für einen Satz auch die seiner Packung. Fehlt eine, fehlt die Umrechnung (W07).

**Schlüssel, Notiz, Zeitpunkt.** Der Schlüssel sagt, warum gebucht wird; bei Verderb und Korrekturen heißt das Feld
„Grund“. Ein als Vorgabe festgelegter Schlüssel ist schon gewählt. Bei Verderb und Korrekturen ist er in der
Auslieferung Pflicht. Ein leerer Zeitpunkt heißt jetzt; tragen Sie einen früheren ein, wenn Sie etwas nachtragen. In der
Zukunft darf er nicht liegen.

**Was der Dialog vorher zeigt.** Während Sie etwas eingeben, zeigt der Dialog, was die Buchung ändern würde. Felder mit
dem Zusatz „Vorschlag“ hat GrocMan gefüllt: Sie folgen Ihren Eingaben, bis Sie sie selbst ändern. Gebucht werden immer
die Angaben, die beim Klick in den Feldern standen. Hat sich ein Vorschlag gerade noch geändert, bucht der Klick nichts,
die Seite nennt die geänderten Felder, und Sie klicken nach dem Prüfen noch einmal. Was es bedeutet, ein vorgeschlagenes
Datum zu leeren, steht am Feld: Beim Einkauf läuft die Ware dann nie ab, beim Öffnen, Umlagern und bei einem
Zustandswechsel behält der Satz seine Fälligkeit.

**Wenn etwas dazwischenkommt.**

- **Nicht genug da.** Der Dialog nennt, was verfügbar ist und was fehlt; „Verfügbare Menge übernehmen“ trägt ein, was da
  ist. Gibt es Bestand in anderen Zuständen, sagt er auch das.
- **Nicht zum Einfrieren vorgesehen.** Soll ein solches Lebensmittel in einen Gefrierschrank, müssen Sie „Trotzdem
  einfrieren“ ankreuzen.
- **Jemand anderes war schneller.** Beim Umlagern, Trennen, Mischen, bei einem Zustandswechsel und bei einer Korrektur
  wird nur der Satz gebucht, den der Dialog zeigt: Hat er sich inzwischen geändert, zeigt der Dialog ihn zuerst, wie er
  jetzt ist, und Ihre Eingaben bleiben. Verbrauch, Verderb und Öffnen prüfen das nicht, sondern buchen den Satz, wie er
  in diesem Moment ist. Der ganze Satz heißt bei Verderb und Öffnen: alles, was beim Buchen noch darin ist, auch wenn
  der Dialog eine andere Menge gezeigt hat; „Alles“ beim Verbrauch trägt dagegen eine Menge ein, und genau diese wird
  gebucht. Reicht der Bestand nicht mehr, wird nichts gebucht. Ist der Satz aufgebraucht, wählen Sie einen anderen.
- **Der Server antwortet nicht.** Dann weiß niemand, ob gebucht wurde. Buchen Sie dieselbe Eingabe unverändert noch
  einmal, wird sicher nicht doppelt gebucht. Eine geänderte Eingabe wäre eine zusätzliche Buchung; sehen Sie dafür
  zuerst im Bestand nach. Die Seite sagt jeweils, welcher der beiden Fälle vorliegt.

**Rückgängig.** Nach dem Buchen steht unten 10 Sekunden lang, was gebucht wurde, solange Zeiger oder Fokus darauf sind,
auch länger. „Rückgängig“ nimmt die Buchung zurück; dazu ist das Recht „Buchungen stornieren“ nötig. Später geht das im
Journal (W21).

**Verbrauchen.** Geben Sie die Menge ein oder nehmen Sie eine der Schnellwahlen: die Schnellverbrauchsmenge des
Lebensmittels, eine Packung oder „Alles“. Wenn Sie keinen Satz wählen, gilt die Reihenfolge „zuerst verbrauchen“:
Geöffnetes zuerst, dann die früheste Fälligkeit, dann der älteste Einkauf, gleich an welchem Lagerort. Der Dialog zeigt
an jedem Satz, wie viel entnommen wird und wie viel bleibt.

- **Nur Frisches.** Bestand in einem Zustand wie „gekocht“ wird so nicht angetastet. Wählen Sie dafür den Satz.
- **Ein bestimmter Satz.** Reicht er nicht, wird der Rest aus dem nächsten Satz im selben Zustand genommen, solange das
  angekreuzt ist.
- **Abgelaufenes.** Es wird mitgenommen, aber der Dialog warnt: Nach dem Mindesthaltbarkeitsdatum sollten Sie prüfen,
  nach dem Verbrauchsdatum nicht mehr verzehren.

**Verderb.** Was Sie wegwerfen, buchen Sie hier und nicht als Verbrauch: Beides wird getrennt gezählt, und der Dialog
zeigt, was der Verlust wert ist. Eine Buchung betrifft genau einen Satz; „Der ganze Bestandssatz“ ist angekreuzt, und
ohne das Kreuz geben Sie eine Menge ein.

**Öffnen.** Wählbar sind ungeöffnete Sätze. Öffnen Sie nur einen Teil, wird er ein eigener Satz, und der Rest bleibt
ungeöffnet.

- **Fälligkeit.** Hat das Lebensmittel „Tage nach dem Öffnen“, wird der Tag vorgeschlagen, der sich daraus ergibt, aber
  nie ein späterer als bisher. In einem Gefrierschrank ändert das Öffnen nichts daran.
- **Umlagern.** Hat das Lebensmittel einen Verbrauchsort, kann der Satz dabei gleich dorthin; ob das angekreuzt ist,
  steht beim Lebensmittel. Sonst können Sie einen anderen Lagerort wählen.

**Einkauf.** „Bestand buchen“ auf der Seite „Bestand“ und „Einkauf einbuchen“ unter „Buchungen“ nehmen Ware eines
Lebensmittels in den Bestand auf. Unterscheiden sich Packungen, etwa in der Fälligkeit, fügen Sie mit „Weiterer Satz“
einen weiteren hinzu. Einkaufsstätte und Einkaufsdatum gelten für alle.

- **Menge.** Darunter steht, wie viel in den Bestand kommt und was eine Einheit davon kostet.
- **Preis.** Gemeint ist der Preis der ganzen Menge. Der Vorschlag kommt aus früheren Preisen, zuerst von derselben
  Einkaufsstätte, und am Feld steht, woher. Der gebuchte Preis erscheint im Reiter „Preise“ des Lebensmittels (W04) und
  verschwindet dort wieder, wenn der Einkauf storniert wird. Auch bei einem gekauften Gericht können Sie einen Preis
  eintragen, und er bleibt am Satz; für Gerichte gibt es aber keinen Vorschlag und keinen Preisverlauf.
- **Lagerort und Fälligkeit** werden aus den Angaben des Lebensmittels vorgeschlagen. Ein Datum, das Sie leeren, wird
  leer gebucht.
- **Schon geöffnet, Behälterart, Tara und Notiz** sind freiwillig.
- **Scannen.** Eine gescannte Packung füllt einen Satz mit einer Packung; dieselbe noch einmal erhöht um eine, eine
  andere Packung desselben Lebensmittels wird ein weiterer Satz. Haben Sie in einem Satz die Menge selbst geändert oder
  einen Preis eingetragen, bleibt er, wie er ist, und die nächste gleiche Packung wird ein weiterer Satz. „Nicht diese
  Packung“ löst den Satz wieder von ihr.

**Einen Satz korrigieren.** Stimmt der Bestand nicht mit dem Regal überein, wählen Sie im Menü des Satzes „Menge
korrigieren“ und geben ein, was Sie gezählt haben, nicht den Unterschied. Bei 0 ist der Satz aufgebraucht und verlässt
den Bestand. „Fälligkeit ändern“ und „„Kühlen ab“ ändern“ berichtigen ein Datum; leer heißt, dass der Satz nie ablaufen
oder an keinem Tag gekühlt werden soll.

- **Mehr als eingegeben.** Ändert die Korrektur noch etwas anderes, etwa „Kühlen ab“ zusammen mit der Fälligkeit, zeigt
  der Dialog das, bevor er bucht.
- **Behälterart, Tara und Notiz** werden einfach gespeichert. Das ist keine Buchung: Es steht nicht im Journal und lässt
  sich nicht mit „Rückgängig“ zurücknehmen.
- **Preis, Einkaufsdatum und Einkaufsstätte** lassen sich so nicht ändern. Stornieren Sie den Einkauf im Journal und
  buchen Sie ihn neu.

### W20 Dialoge Umlagern, Trennen, Mischen, Zustand ändern

Diese Buchungen ändern, wo Bestand liegt, wie er aufgeteilt ist oder in welchem Zustand er ist. Sie beginnen in der
Zeile auf der Seite „Bestand“ oder unter „Buchungen“. Wie Sie das Lebensmittel wählen, was „Vorschlag“ bedeutet und was
bei fehlender Antwort zu tun ist, steht in W19. Auch hier gilt: Wer nur einen Teil eines Satzes nimmt, macht daraus
einen eigenen Satz; der Rest bleibt, wie er war.

**Umlagern.** Wählen Sie den Satz und unter „Neuer Lagerort“ das Ziel. „Den ganzen Satz umlagern“ ist angekreuzt; ohne
das Kreuz geben Sie eine Menge ein.

- **In einen Gefrierschrank oder heraus.** Beim Einfrieren und beim Auftauen wird eine neue Fälligkeit vorgeschlagen,
  wenn beim Lebensmittel steht, wie viele Tage es danach hält.
- **Kühlen.** Hat der Satz einen Tag unter „Kühlen ab“, sagt der Dialog, ob er am neuen Ort gekühlt wird oder ab wann er
  dort zu kühlen ist.
- **Gleiche Ware am Ziel.** Sie bleibt ein eigener Satz. Zusammenlegen können Sie beide mit „Mischen“.

**Trennen.** Ein Satz wird aufgeteilt, etwa eine große Packung in Portionen für verschiedene Behälter. Sie geben nur an,
was herauskommt: je Teil Menge, Lagerort, Fälligkeit, ob er geöffnet ist, Behälterart und Tara. „Weiterer Teil“ fügt
einen hinzu, und „Was bleibt“ zeigt den Rest. Etwas muss bleiben: Wer alles woanders haben will, lagert um. Ein leeres
Fälligkeitsfeld heißt hier, anders als beim Umlagern, dass der Teil nie abläuft.

**Mischen.** Aus mindestens zwei Sätzen desselben Lebensmittels im selben Zustand wird einer, etwa wenn Sie den Rest
einer Packung zur neuen in die Dose schütten. An einem Satz, der nicht passt, steht der Grund. Unter „In diesen
Behälter“ wählen Sie den Satz, der bleibt, zuerst den mit der größten Menge; die anderen verlassen den Bestand. Der
Dialog zeigt, was dabei herauskommt:

- **Behälter, Tara und Notiz** sind die des gewählten Satzes. Die Notizen der übrigen gehen verloren.
- **Lagerort.** Vorgeschlagen wird der des gewählten Satzes.
- **Fälligkeit.** „Die früheste“ ist gewählt; „Die späteste“ und „Ein eigenes Datum“ gehen auch. Hat nur ein Teil der
  Sätze ein Datum, zählt das vorhandene.
- **Kühlen ab.** Vorgeschlagen wird der früheste Tag der Sätze oder, wenn das Lebensmittel eine Zahl von Tagen vor der
  Fälligkeit nennt, der Tag, der zur neuen Fälligkeit passt. Sie können ihn ändern oder leeren.
- **Geöffnet.** Ist einer der Sätze geöffnet, ist es auch das Ergebnis. Sonst können Sie es ankreuzen.
- **Einkaufsdatum.** Es gilt das früheste.
- **Einkaufsstätte und Barcode** bleiben nur, wenn alle Sätze darin übereinstimmen; sonst werden sie geleert.
- **Preis.** Das Ergebnis bekommt den Mittelwert nach Menge. Fehlt einem Satz der Preis, hat das Ergebnis keinen; der
  Dialog nennt diese Sätze, damit Sie sie herausnehmen können.

**Zustand ändern.** Hier buchen Sie, was mit einem Lebensmittel geschieht: kochen, einfrieren, auftauen. Unter „Aktion“
stehen nur die Zustandswechsel, die für dieses Lebensmittel in seinem jetzigen Zustand gepflegt sind. Ist für diesen
Zustand gar keiner gepflegt, sagt der Dialog das, und „Zustandswechsel pflegen“ führt dorthin, wo Sie einen anlegen
(W09), sofern Sie diese Seite öffnen dürfen. Fehlt nur ein bestimmter, öffnen Sie „Aktionen & Zustände“ selbst. Eine
Aktion, die nicht geht, weil sie oder ihr Zustand inaktiv ist, bleibt mit diesem Grund sichtbar.

- **Ergebnis-Menge.** Die Menge danach, vorgeschlagen aus dem Mengenfaktor des Zustandswechsels. Geben Sie ein, was es
  wirklich geworden ist.
- **Lagerort, Fälligkeit und „Kühlen ab“** werden aus dem Zustandswechsel vorgeschlagen. Seine Tage gehen denen des
  Lebensmittels fürs Einfrieren und Auftauen vor. Ist sein Ziel-Lagerort inaktiv, bleibt der Bestand, wo er ist, sofern
  Sie keinen anderen wählen.
- **Wert.** Er bleibt gleich. Wird aus einer Menge weniger, kostet die Einheit entsprechend mehr.
- **Geöffnet.** Das Ergebnis gilt als ungeöffnet.

### W21 Bestandsjournal

„Journal“ zeigt jede Buchung: was wann, womit und von wem geändert wurde. Es beantwortet, wohin etwas gekommen ist und
wie viel Sie in einem Zeitraum verbraucht oder weggeworfen haben. Zum Ansehen ist das Recht „Journal ansehen“ nötig. Die
Buchungen eines einzelnen Lebensmittels stehen auch auf seiner Seite im Reiter „Journal“.

**Die Zeilen.** Die neueste Buchung steht oben. Eine Buchung, die mehrere Sätze betrifft, heißt Vorgang und hat mehrere
Zeilen; an jeder können Sie die übrigen aufklappen.

- **Zeit.** Wann es geschah. Wurde es erst später eingetragen, steht darunter, wann es erfasst wurde.
- **Menge.** Was sich geändert hat, in der Einheit, in der es eingegeben wurde, und darunter der Satz vorher und
  nachher. Bei einer Korrektur steht die gezählte Menge da, bei einem Zustandswechsel, wie viel eingesetzt wurde.
- **Bezug.** Was sich noch geändert hat: Fälligkeit, „Kühlen ab“, dazu der Wert und die Notiz.
- **Benutzer.** Darunter die Quelle, etwa „Web“ oder „Import des Bestands“.

**Filter.** Zeitraum, Buchungstyp (auch mehrere), Lebensmittel, Schlüssel, Lagerort, Benutzer, Quelle und Stornos. Eine
Umlagerung finden Sie unter beiden Lagerorten. „Stornierte Vorgänge und Stornos ausblenden“ lässt nur übrig, was noch
gilt.

**Summen.** Unter der Liste stehen Wert und Mengen von allem, was die Filter übrig lassen, auf allen Seiten zusammen:

- **Zugänge:** Einkäufe und Bestand, der ohne Einkauf als neuer Satz dazukam, etwa der Anfangsbestand.
- **Verbrauch** und **Verderb**, getrennt.
- **Korrekturen nach oben** und **nach unten:** was in einem vorhandenen Satz beim Zählen mehr oder weniger da war als
  verzeichnet.

Nicht mit zählen stornierte Vorgänge und ihre Stornos, Buchungen, die Bestand nur bewegen, öffnen, teilen, mischen oder
seinen Zustand ändern, und der aus Grocy übernommene Bestand, denn am Tag des Imports kam nichts ins Haus. Zeilen ohne
Preis fehlen im Wert, nicht in der Menge; ihre Zahl steht dabei.

**Stornieren.** „Stornieren“ an der Zeile nimmt den ganzen Vorgang mit allen Zeilen zurück; der Bestand ist danach
wieder, wie er vorher war. Der Vorgang bleibt durchgestrichen stehen, und Vorgang und Storno verweisen aufeinander.
Nötig ist das Recht „Buchungen stornieren“. Der Knopf steht nur an Zeilen, deren Vorgang sich stornieren lässt. Fehlt er
an einem Vorgang, der noch nicht storniert ist, nennt das Journal den Grund nicht; es ist einer von diesen:

- **Spätere Buchungen haben denselben Bestand geändert.** Filtern Sie das Journal nach dem Lebensmittel, um sie zu
  finden, und stornieren Sie zuerst diese, die neueste zuerst; danach ist der Knopf auch hier da. Mit Links genannt
  werden sie nur, wenn erst der Versuch daran scheitert: im Dialog, wenn sie nach dem Laden der Liste dazukamen, und bei
  „Rückgängig“ in der Bestätigung einer Buchung.
- **Ein Storno** lässt sich nicht stornieren. Buchen Sie neu.
- **Übernommener Bestand aus Grocy.** Berichtigen Sie ihn mit einer Korrektur (W19).
- **Die Bestandseinheit des Lebensmittels wurde inzwischen geändert.** Die alte Menge passt dann nicht mehr zum Satz.

**Ausgeben.** „CSV exportieren“ gibt alle Zeilen aus, die die Filter übrig lassen, höchstens 10.000. Sind es mehr,
wählen Sie einen kürzeren Zeitraum. Die Zeiten stehen darin in der Zeitzone der Installation und daneben in UTC.

### A05 Öffnen und Umlagern

Wird mit Meilenstein M8 geschrieben.

### A06 Verbrauch und Verderb

Wird mit Meilenstein M8 geschrieben.

## Stammdaten

### Scannen mit der Kamera

„Mit Kamera scannen“ liest einen Code mit der Kamera Ihres Geräts. Die Schaltfläche steht neben dem Barcode-Feld, wenn
Sie einem Lebensmittel einen Barcode hinzufügen oder ein neues Lebensmittel anlegen, und neben der Suche auf der Seite
der Etiketten. Drücken Sie sie, erlauben Sie die Kamera, falls Ihr Browser fragt, und halten Sie den Code so davor, dass
er ganz im Bild ist. Er wird von selbst gelesen, das Fenster schließt sich, und die Seite macht genauso weiter wie nach
einem Scan mit dem Handscanner.

- **Codes:** EAN-13, EAN-8, UPC-A, Code 128, ITF-14 und QR-Codes. Ein Code, der an der Stelle nicht passt, etwa Ihr
  eigenes Etikett, wo ein Barcode verlangt ist, wird genannt, und die Kamera läuft weiter. Den kurzen UPC-E liest die
  Kamera nicht; tippen Sie seine Nummer ein oder nehmen Sie einen Handscanner.
- **Mehrere Kameras:** Zuerst wird die verwendet, die von Ihnen weg zeigt; eine andere wählen Sie unter dem Bild.
- **Mit der Packung vergleichen:** Die Kamera ist darauf ausgelegt, lieber nichts zu lesen als einen falschen Code. Ein
  beschädigter, zerkratzter oder teilweise verdeckter Code kann trotzdem falsch gelesen werden; vergleichen Sie daher das
  Gelesene mit der Packung.
- **Nicht gelesen?** Halten Sie den Code gerade, nicht schräg, und so nah, dass er einen guten Teil des Bildes füllt; die
  hellen Flächen links und rechts der Striche müssen zu sehen sein. Codes mit niedrigen Strichen und kleine ITF-Codes
  müssen noch näher heran; Codes mit sehr niedrigen Strichen werden unter Umständen gar nicht gelesen. Codes auf
  zerknitterten Verpackungen werden oft nicht gelesen; es hilft, die Tüte glatt zu streichen. Von den ITF-Codes auf
  Umkartons zählen nur solche mit 14 Ziffern und richtiger Prüfziffer.
- **Wieder aus:** Die Kamera ist nur an, solange das Fenster offen ist. Sie hält an, solange sein Reiter verborgen ist,
  und startet wieder, wenn Sie zurückkehren. Das Bild verlässt Ihren Browser nie.
- **Keine Schaltfläche?** Browser erlauben die Kamera nur auf Seiten, die über HTTPS oder auf demselben Rechner über
  `localhost` geöffnet wurden. Was Ihr Administrator tun kann, steht im Betriebshandbuch. Gibt es kein Bild, sagt das
  Fenster, warum und was hilft.

### W04 Lebensmittel – Detail

Die Seite eines Lebensmittels zeigt seinen Namen, seine Kennzeichen und in Reitern alles, was dazugehört. Die Zahl an
einem Reiter sagt, wie viele Einträge er hat. „Kopieren“ öffnet ein neues Lebensmittel mit denselben Stammdaten, ohne
Bild, Umrechnungen, Barcodes, Zustandswechsel, Preise, Bestand und Kurztext; stammen Daten von einem Barcode-Dienst,
wird das auch für die Kopie festgehalten. Gelingt das nicht, sagt es die Seite und bietet einen neuen Versuch an; ist
das Original gelöscht, lässt es sich nicht mehr nachholen.

- **Stammdaten.** Alle Felder, das Bild und die Kennzahlen; mehr zu diesen weiter unten. Was geschieht, wenn Sie die
  Bestandseinheit ändern, steht in W07. Stammen Daten oder Bild von einem Barcode-Dienst, nennt ein kleiner Block am
  Ende den Dienst, den Tag und die Lizenz, mit Links zu deren Seiten.
- **Einheiten & Umrechnungen.** Was eine Einheit dieses Lebensmittels enthält, zum Beispiel 1 Packung = 500 g; mehr dazu
  weiter unten.
- **Barcodes.** Die Barcodes dieses Lebensmittels und was in ihren Packungen ist; mehr dazu weiter unten.
- **Zustandswechsel.** Was eine Aktion wie Einfrieren oder Auftauen aus diesem Lebensmittel macht (siehe W09).
  „Zustandswechsel hinzufügen“ legt einen an; das Menü einer Zeile bearbeitet ihn, übernimmt ihn für weitere
  Lebensmittel („Auch für …“) oder löscht ihn. Ein inaktives Lebensmittel bekommt keine neuen.
- **Bestand.** Die Bestandssätze dieses Lebensmittels, ein Satz je Zeile, mit denselben Angaben und Buchungen wie auf
  der Seite „Bestand“ (W03). Die Zahl am Reiter sagt, wie viele Sätze gerade da sind; nach einer Änderung fehlt sie, bis
  der Server die neue genannt hat. Über der Liste stehen „Bestand buchen“ und, solange etwas da ist, „Verbrauchen“. Wird
  für das Lebensmittel kein Bestand geführt oder ist es inaktiv, steht statt „Bestand buchen“ der Grund da; was von
  einem inaktiven noch da ist, lässt sich trotzdem verbrauchen. Bestand über- und untergeordneter Lebensmittel ist nicht
  dabei; Links führen zu ihm. Den Reiter gibt es nur mit dem Recht „Bestand ansehen“.
- **Preise.** Was das Lebensmittel wann und wo gekostet hat; mehr dazu weiter unten.
- **Journal.** Die Buchungen dieses Lebensmittels, wie die Seite „Journal“ sie zeigt, mit Summen und Storno (W21). Die
  Zahl am Reiter zählt ihre Zeilen. Für den Reiter genügt das Recht „Bestand ansehen“ oder „Journal ansehen“. „Im
  Journal öffnen“ führt mit diesem Lebensmittel als Filter zur Seite und steht nur da, wenn Sie diese öffnen dürfen,
  also mit „Journal ansehen“. Anders als dort merkt sich der Reiter Ihre Filter nicht; das gilt auch für den Reiter
  „Bestand“.
- **QR-Code.** Der Code, der für dieses Lebensmittel steht, der Kurztext für sein Etikett und eine Vorschau im
  Vorgabeformat. Klicken Sie auf den Stift, um den Text zu ändern: Die Vorschau folgt beim Tippen und sagt, wenn der Text
  gekürzt wird. Ohne Text zeigt das Etikett den Namen. „Etikett drucken“ setzt ein Etikett auf Ihre Druckliste und öffnet
  „QR-Etiketten drucken“ (W27). Solange ein geänderter Text nicht gespeichert ist, ist der Knopf gesperrt, denn ein
  Etikett zeigt immer den gespeicherten Text. Kommt die Antwort des Servers nicht an, sagt der Reiter, dass das Etikett
  dazugekommen sein kann oder nicht: Sehen Sie dann zuerst auf der Druckliste nach.

Der Kurztext wird für sich gespeichert: Was Sie in den Stammdaten eingegeben und noch nicht gespeichert haben, bleibt.
Hat jemand anderes den Kurztext inzwischen geändert, wählen Sie zwischen dessen Text und Ihrem.

**Kennzahlen.** Sie stehen im Reiter „Stammdaten“ unterhalb der Felder, neben dem Bild oder auf schmalen Bildschirmen
darunter, wenn Sie das Recht „Bestand ansehen“ haben. Sie gelten für dieses Lebensmittel allein, ohne die
untergeordneten. „Einzelne Bestandssätze“ führt zum Reiter „Bestand“.

- **Bestand** und **Geöffnet.** Wie viel da ist, bei Bedarf je Zustand, und wie viel davon angebrochen ist.
- **Warenwert.** Darunter steht, wie viele Sätze nur mit dem letzten bekannten Preis zählen und wie viele fehlen, weil
  kein Preis bekannt ist.
- **Durchschnittspreis.** Der Mittelwert des Preisverlaufs. Der Zeitraum und die Zahl der Preise stehen darunter,
  ebenso, wie viele Preise sich nicht umrechnen ließen und deshalb nicht mitzählen. Sehr kleine Preise stehen je
  Kilogramm oder Liter da; die Zahl der nicht umgerechneten fehlt dann.
- **Letzter Einkauf.** Tag, Menge, Preis und Einkaufsstätte, mit einem Link zur Buchung. Stornierte Einkäufe zählen
  nicht.
- **Verbrauch** und **Verderb.** Heute und in den 29 Tagen davor; 0 heißt, dass nichts gebucht wurde. Was sich nicht in
  die Bestandseinheit umrechnen lässt, steht getrennt daneben.

Was sich nicht berechnen lässt, steht als Wort da, etwa „nicht bekannt“, nie als 0. Bei einem Gericht zeigen die
Kennzahlen weder Warenwert noch Durchschnittspreis, auch wenn ein gekauftes mit seinem Preis auf der Seite „Bestand“ zum
Warenwert zählt; ein letzter Einkauf erscheint nur, wenn es einen gab.

**Einheiten & Umrechnungen.** Die erste Tabelle führt die Umrechnungen dieses Lebensmittels auf, zum Beispiel „1 Stück =
60 g“. „Neue Umrechnung“ legt eine an: Wählen Sie die beiden Einheiten und geben Sie an, wie viele der zweiten eine der
ersten ergeben. Sie gilt für dieses und die untergeordneten Lebensmittel, in beide Richtungen. Das Menü einer Zeile
bearbeitet oder löscht sie. Weiter unten stehen, nur zum Lesen, die Umrechnungen, die vom übergeordneten Lebensmittel
geerbt sind, falls es eines gibt, und die globalen, die für alle Lebensmittel gelten, etwa 1 kg = 1.000 g; Links führen
dorthin, wo sie geändert werden.

- **Welche gilt.** Die speziellere geht vor: zuerst die Umrechnung des Barcodes, um den es geht, dann die des
  Lebensmittels, dann die des übergeordneten Lebensmittels und zuletzt die globale. Sagen die globalen Umrechnungen, dass
  eine Packung 500 g enthält, und dieses Lebensmittel 400 g, zählen hier 400 g. Umrechnungen werden verkettet: Aus
  „1 Packung = 500 g“ und „1 kg = 1.000 g“ ergibt sich, wie viele Packungen ein Kilogramm sind.
- **Zeilen mit Barcode.** Sie ergeben sich aus dem Inhalt dieses Barcodes und werden hier nur angezeigt. Klicken Sie auf
  den Barcode, um zu ihm zu kommen, und ändern Sie dort seinen Inhalt.
- **Umrechnung prüfen.** Geben Sie eine Menge und zwei Einheiten ein, und „Umrechnen“ zeigt das Ergebnis und den Rechenweg
  Schritt für Schritt, mit der Ebene, von der jede Umrechnung stammt. Meinen Sie die Packung eines bestimmten Barcodes,
  wählen Sie auch ihn. Es wird nichts geändert. Gibt es keine Umrechnung, öffnet „Umrechnung anlegen“ eine neue, in der
  beide Einheiten schon eingetragen sind.

**Barcodes.** Die Tabelle zeigt jeden Barcode mit seinem Inhalt, der Umrechnung, die sich daraus ergibt, oder dem Grund,
warum es keine gibt, der Einkaufsstätte, dem letzten Preis und einem Hinweis. Ein Lebensmittel kann mehrere Barcodes
haben, zum Beispiel für Packungen verschiedener Größe.

- **Einen hinzufügen.** „Barcode hinzufügen“ öffnet den Dialog. Tippen Sie den Barcode ein oder scannen Sie ihn mit einem
  Handscanner: Das geht, wo immer der Fokus steht, und der nächste Scan ersetzt ihn. Wenn Sie die Eingabetaste drücken
  oder das Feld verlassen und nach jedem Scan sieht die Seite nach, ob eines Ihrer Lebensmittel den Barcode schon hat.
  Barcode-Dienste werden hier nicht gefragt, sondern beim Anlegen eines Lebensmittels (W05). Die Eingabetaste speichert
  in keinem Feld.
- **„Dieser Barcode gehört zu …“.** Ein Barcode gehört nur zu einem Lebensmittel. Der Dialog nennt das Lebensmittel, das
  ihn hat, und ein Link führt dorthin. Soll der Barcode umziehen, löschen Sie ihn zuerst dort. Groß- und
  Kleinschreibung machen keinen Unterschied, und ein Barcode aus 12 Ziffern ist mit einer oder zwei Nullen davor
  derselbe. Der Code eines gedruckten QR-Etiketts ist kein Barcode und wird abgelehnt.
- **Inhalt.** Menge und Einheit sagen, was eine Packung mit diesem Barcode enthält; geben Sie beides an oder keines von
  beiden. Hat das Lebensmittel eine Einkaufseinheit wie „Packung“, wird aus dem Inhalt die Umrechnung „1 Packung =
  Inhalt“. Sie gehört zu diesem Barcode: Sie ändert sich mit dem Inhalt, wird mit dem Barcode gelöscht und gilt nicht für
  andere Packungen. Ohne Einkaufseinheit geht das nur, wenn die Bestandseinheit selbst eine Packungseinheit ist, etwa
  Dose oder Glas.
- **Wenn sich der Inhalt nicht umrechnen lässt.** Hat das Lebensmittel keine Einkaufseinheit und lässt sich der Inhalt
  nicht in seine Bestandseinheit umrechnen, sagt das ein Hinweis unter der Tabelle und führt zur Einkaufseinheit und zu
  den Umrechnungen.
- **Einkaufsstätte, letzter Preis, Hinweis.** Alle drei sind freiwillig. Der Preis ist der einer Packung.

Das Menü einer Zeile bearbeitet oder löscht einen Barcode. Für Änderungen in beiden Reitern ist das Recht nötig,
Stammdaten zu ändern; ohne es lassen sie sich ansehen, und Umrechnungen lassen sich prüfen.

**Preise.** Der Reiter „Preise“ zeigt, was ein Lebensmittel wann und wo gekostet hat: ein Diagramm mit einer Linie je
Einkaufsstätte, daneben die Kennzahlen und darunter jeder erfasste Preis in der Tabelle. Die Tabelle enthält alles, was
das Diagramm zeigt; solange sie durchsucht oder gefiltert ist, sagt die Seite das und bietet an, wieder alle Preise zu
zeigen.

- **Zeitraum:** 6 Monate, 1 Jahr, alles oder eigene Tage mit „Von … bis“. Zuerst ist 1 Jahr gewählt; in den
  Einstellungen lässt sich das noch nicht ändern, das kommt später. Gibt es in einem Zeitraum keine Preise, bietet die
  Seite die aller Zeiträume an.
- **Preise je:** die Einheit, auf die die Preise umgerechnet werden, zuerst die Bestandseinheit. Liegt ein angezeigter
  Preis, auch ein ausgeschlossener, darin unter 0,10 €, etwa je Gramm oder Milliliter, wählt die Seite von selbst
  Kilogramm oder Liter, weil so kleine Preise gerundet sind; Ihre eigene Wahl geht immer vor. Je Kilogramm oder Liter
  lassen sich Packungen aller Größen am besten vergleichen. Hat das Lebensmittel keine Umrechnung in die gewählte
  Einheit, sagt die Seite das. Einzelne Preise, die sich nicht umrechnen lassen, fehlen im Diagramm und zählen nicht;
  die Tabelle zeigt sie in der Einheit, in der sie erfasst wurden.
- **Einkaufsstätte:** Diagramm, Kennzahlen und Tabelle für eine Einkaufsstätte allein.
- **Diagramm:** Jede Einkaufsstätte hat eine eigene Farbe, Markierung und Linienart; die Legende nennt sie. Ein Ring um
  eine Markierung bedeutet einen Aktionspreis, ein Kreuz einen ausgeschlossenen Preis. Zeigen Sie auf eine Markierung,
  erscheint der Preis mit allen Angaben.
- **Kennzahlen:** der letzte, niedrigste, höchste und mittlere Preis und die Veränderung vom ersten zum letzten Preis
  des Zeitraums. Die Veränderung in Geld ist gerundet; deshalb kann 0,00 € neben einem Prozentwert stehen, der nicht 0
  ist.

**Was „je Packung“ bedeutet.** Wurde ein Lebensmittel in Packungen verschiedener Größe gekauft, ist der Preis je Packung
nicht einfach der bezahlte. Gemeint ist die Packung, die das Lebensmittel bei seinen Einheiten beschreibt, und jede
andere Packung wird darauf umgerechnet: Enthält eine Packung 500 g und haben Sie 2,40 € für 1.000 g bezahlt, ist der
Preis je Packung 1,20 €. Sagt das Lebensmittel nicht, was seine Packung enthält, bleibt jeder Preis der der gekauften
Packung, und Packungen verschiedener Größe lassen sich nicht vergleichen. Wählen Sie dann stattdessen ein Gewicht oder
ein Volumen.

**Einen Preis erfassen.** „Preis erfassen“ fragt nach dem Datum, das nicht in der Zukunft liegen darf, der
Einkaufsstätte, dem Preis der ganzen Packung und dem, was die Packung enthielt. Wählen Sie einen Barcode des
Lebensmittels, wird der Inhalt seiner Packung als Menge und Einheit eingetragen; beides lässt sich ändern. Preise werden
ohne Pfand eingegeben. Aktionspreise lassen sich kennzeichnen, und ein Hinweis kann dabeistehen.

**Berichtigen, löschen, ausschließen.** Das Menü einer Zeile berichtigt oder löscht einen Preis, der von Hand erfasst
wurde. Preise aus anderen Quellen lassen sich nur ausschließen. „Als Ausreißer ausschließen“ passt für einen Preis, der
das Bild verfälschen würde, zum Beispiel einen Tippfehler: Er bleibt sichtbar, zählt aber nicht mehr, weder für die
Kennzahlen noch für die Linien. „Wieder einbeziehen“ nimmt das zurück.

Ein Gericht hat keine Preise; sein Reiter sagt das. Für Änderungen ist das Recht nötig, Stammdaten zu ändern; ohne es
lassen sich die Preise ansehen.

### W05 Lebensmittel – Neuanlage mit Barcode-Suche

„Neues Lebensmittel“ in der Liste der Lebensmittel öffnet eine Seite für alles. Sie beginnt im Feld „Barcode“, das ein
Handscanner, die Tastatur oder die Kamera füllt.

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

**Bestandssätze als Tabelle.** Auf dieselbe Weise lassen sich viele Bestandssätze auf einmal ändern. „Tabellarisch
bearbeiten“ auf der Seite „Bestand“ (W03) öffnet die Tabelle; dafür ist das Recht „Bestand buchen“ nötig. Von den
Filtern der Bestandsseite kommen nur der Lagerort und ein einzelner gewählter Zustand mit, der Suchtext und „Ohne
Zustand“ nicht. Die Tabelle hat eigene Filter, mit denen Sie sie weiter eingrenzen.

- **Was sich ändern lässt:** Fälligkeit, „Kühlen ab“, Lagerort, Behälterart, Tara und Notiz. Menge, Zustand, „Geöffnet“
  und „Gekauft am“ werden nur angezeigt; eine Menge korrigieren Sie am einzelnen Satz (W19). Unter dem Namen stehen
  Menge, Lagerort, Zustand und Fälligkeit, damit sich Sätze desselben Lebensmittels unterscheiden lassen.
- **Vor dem Speichern.** „Prüfen und speichern“ speichert noch nichts, sondern öffnet ein Fenster. Es zeigt für genau
  Ihre Eingaben, was mit jedem Satz geschieht, auch was Sie nicht eingegeben haben, etwa eine neue Fälligkeit durch das
  Einfrieren. Hier wählen Sie auch Schlüssel und Zeitpunkt und bestätigen, was nicht zum Einfrieren vorgesehen ist. Erst
  „Speichern und buchen“ in diesem Fenster sendet etwas, und erst, wenn das Ergebnis zu Ihren Eingaben dasteht. Haben
  Sie nur Behälterart, Tara oder Notiz geändert, heißt der Knopf „Speichern“.
- **Höchstens 500 Sätze** werden zusammen gespeichert, alle oder keiner. Haben Sie mehr geändert, sagt das Fenster das
  und speichert die ersten 500; die Änderungen der übrigen bleiben offen, bis Sie erneut speichern.
- **Bis zu zwei Buchungen.** Neue Lagerorte werden als Umlagerung gebucht, geänderte Datumsangaben als Korrektur. Tragen
  Sie an einem Satz, der umzieht, auch eine neue Fälligkeit ein, gehört sie zur Umlagerung. „Rückgängig“ in der
  Bestätigung nimmt beide Buchungen zurück, die Korrektur zuerst. Im Journal sind es zwei Vorgänge, die Sie einzeln
  stornieren: Betreffen beide denselben Satz, stornieren Sie zuerst die Korrektur, vorher fehlt der Knopf an der
  Umlagerung.
- **Behälterart, Tara und Notiz** werden ohne Buchung gespeichert. Sie stehen nicht im Journal, und weder „Rückgängig“
  noch ein Storno bringt die alten Werte zurück.
- **Der Server antwortet nicht.** Die Seite liest die Sätze dann neu. Enthalten sie alles, was gesendet wurde, sagt sie
  das, und Sie müssen nichts noch einmal senden; von wem die Werte stammen, sagt sie nicht. Sonst bleibt das Fenster mit
  seinen Angaben offen, und wenn Sie darin noch einmal speichern, wird nichts doppelt gebucht.
- **Jemand anderes hat einen der Sätze geändert.** Dann wird nichts gespeichert. Die Tabelle zeigt den jetzigen Stand
  mit Ihren Änderungen darüber, und bevor ein Speichern den Wert eines anderen ersetzt, fragt die Seite nach. Ist ein
  Satz inzwischen aufgebraucht, lassen sich seine Änderungen nur verwerfen.

### W07 Mengeneinheiten und Umrechnungen

„Stammdaten“ → „Mengeneinheiten“ enthält die Einheiten, in denen Sie Mengen eingeben, und wie sie ineinander umgerechnet
werden. Klicken Sie auf eine Einheit, um sie daneben anzusehen und zu bearbeiten; darunter stehen ihre Umrechnungen und
die globalen aller Einheiten. Zum Ändern ist das Recht „Stammdaten bearbeiten“ nötig.

**Eine Einheit** hat eine Bezeichnung, einen Plural und ein Kürzel wie „g“ oder „kg“. Bezeichnung und Kürzel gibt es je
nur einmal; Groß- und Kleinschreibung und Akzente machen keinen Unterschied. Ein Kürzel darf nicht nur aus Ziffern
bestehen. Die „Nachkommastellen“ werden gespeichert, die Weboberfläche richtet ihre Anzeige aber nicht danach: Mengen
erscheinen so genau, wie sie erfasst sind.

**Die Art** entscheidet, wie mit der Einheit gerechnet wird:

- **Gewicht, Volumen und Küchenmaß** sind Maße. Umrechnungen zwischen ihnen, etwa von Kilogramm nach Gramm, gelten
  überall und weichen nur einer Angabe für genau dasselbe Einheitenpaar.
- **Anzahl und Gebinde** sind Stück, Packung, Dose oder Glas: Was darin ist, hängt vom Lebensmittel und von der Packung
  ab. Eine solche Einkaufseinheit bekommt ihre Umrechnung deshalb aus dem Inhalt des Barcodes (W04).

**Umrechnungen.** „Neue Umrechnung“ bei einer Einheit und „Neue globale Umrechnung“ legen eine an, die für alle
Lebensmittel gilt. Der Faktor sagt, wie viele der zweiten Einheit eine der ersten ergeben, zum Beispiel 1000 von
Kilogramm nach Gramm. Sie gilt in beide Richtungen; für zwei Einheiten gibt es deshalb nur eine globale Umrechnung. Was
nur für ein Lebensmittel stimmt, wie das Gewicht eines Stücks, gehört auf dessen Seite oder an seinen Barcode (W04).
Hier werden diese Umrechnungen nur angezeigt; die Spalte „Geltung“ sagt, woher sie kommen.

**Welche gilt.** Gesucht wird beim Barcode, dann beim Lebensmittel, dann beim übergeordneten Lebensmittel und zuletzt
global; die speziellere geht vor. Führt keine direkt zum Ziel, werden mehrere verkettet, etwa von der Packung über Gramm
nach Kilogramm. Gibt es keinen Weg, rechnet GrocMan nicht mit einer Annahme weiter, sondern sagt, dass die Umrechnung
fehlt. Schon gebuchte Mengen ändern sich nicht, wenn Sie eine Umrechnung ändern oder löschen.

**In welchen Einheiten Sie eine Menge eingeben können.** In der Bestandseinheit und in allen aktiven Einheiten, die sich
für dieses Lebensmittel in sie umrechnen lassen. Fehlt in einem Dialog eine Einheit, legen Sie die Umrechnung an.

**Die Bestandseinheit eines Lebensmittels ändern.** Das geht auf seiner Seite in den Stammdaten:

- **Bestand.** Was noch da ist, wird beim Speichern umgerechnet; der Wert bleibt. Lässt sich ein Satz nicht umrechnen,
  wird nichts gespeichert, und Sie legen zuerst die Umrechnung an.
- **Mindestbestand und Schnellverbrauch.** Die Seite rechnet sie um, wo es geht, und fragt sonst nach der neuen Menge.
- **Frühere Buchungen** und aufgebrauchte Sätze behalten die alte Einheit. Solche Buchungen lassen sich nicht mehr
  stornieren.
- **Packungen.** Die Einheit, für die die Barcodes ihren Inhalt nennen, muss als Einkaufseinheit bleiben, sonst wüsste
  niemand mehr, was in einer Packung ist. Aus demselben Grund wird eine andere Einkaufseinheit abgelehnt, solange
  Bestand, Buchungen oder Preise in der bisherigen geführt sind und keine Umrechnung denselben Inhalt nennt.

**Nicht mehr gebraucht.** Eine verwendete Einheit lässt sich nicht löschen; als Verwendung zählt schon eine Umrechnung.
Nehmen Sie stattdessen das Kreuz bei „Aktiv“ weg: Für Neues wird sie dann nicht mehr angeboten, außer bei Lebensmitteln,
die sie selbst verwenden. Ihre Umrechnungen gelten weiter.

### W08 Lagerorte und Behälterarten

„Stammdaten“ → „Lagerorte & Behälter“ enthält oben die Lagerorte und darunter die Behälterarten, beide mit dem gewählten
Eintrag daneben. Zum Ändern ist das Recht „Stammdaten bearbeiten“ nötig.

**Lagerorte.** Wichtig ist vor allem der Typ, denn nach ihm richten sich die Buchungen:

- **Normal.** Ein Vorratsschrank oder Keller. Nur hier erscheint der Status „Zu kühlen“.
- **Kühlung.** Ein Kühlschrank. Was hier liegt, gilt als gekühlt und zählt zur Resteverwertung.
- **Gefrier.** Ein Gefrierschrank. Wer etwas hinein- oder herausbucht, friert es ein oder taut es auf: Die Fälligkeit
  wird neu vorgeschlagen, wenn das Lebensmittel dafür Tage hat, und was nicht zum Einfrieren vorgesehen ist, muss
  bestätigt werden (W19).

Ändern Sie den Typ eines Lagerorts, sagt die Seite, was das bedeutet. Die Fälligkeiten von Bestand, der schon dort
liegt, bleiben in jedem Fall. Die Liste zeigt, wie viele Bestandssätze an einem Lagerort liegen und für wie viele
Lebensmittel er der Verbrauchsort ist, also der Ort, an den Geöffnetes kommt.

**Behälterarten.** Eine Behälterart steht für alle baugleichen Behälter, zum Beispiel ein Vorratsglas. Ihr „Leergewicht
(g)“, die Tara, wird vorgeschlagen, wenn Sie die Behälterart an einem Bestandssatz wählen. Beim Wiegen ergibt sich damit
die Menge: Brutto minus Leergewicht; die Inventur mit Waage kommt später. Das Fassungsvermögen ist freiwillig und
braucht Menge und Einheit.

**Ein geändertes Leergewicht.** Haben Bestandssätze noch das alte, fragt die Seite beim Speichern „Bestandssätze
mitändern?“ und nennt ihre Zahl:

- **Sätze mitändern** gibt ihnen das neue Leergewicht. Sätze mit einem eigenen Leergewicht oder ohne eines bleiben, wie
  sie sind.
- **Sätze unverändert lassen** ändert nur die Behälterart.
- **Abbrechen** speichert nichts.

Gefragt wird nur, wer auch das Recht „Bestand buchen“ hat; sonst behalten die Sätze ihr Leergewicht. Ein Satz, der genau
in diesem Moment gebucht wird, kann das alte behalten.

**Reihenfolge.** „Reihenfolge ändern“ zeigt statt der Tabelle alle Einträge zum Verschieben: am Griff ziehen, die
Pfeilknöpfe drücken oder die Tastatur nehmen. Gespeichert wird, sobald Sie einen Eintrag ablegen; „Fertig“ führt zur
Tabelle zurück.

**Nicht mehr gebraucht.** Ein Lagerort mit Bestand oder mit Lebensmitteln, die ihn verwenden, und eine verwendete
Behälterart lassen sich nicht löschen. Dasselbe gilt für einen Lagerort, der in irgendeiner früheren Buchung vorkommt
oder das Ziel eines Zustandswechsels ist; die angezeigten Zahlen können dann alle 0 sein. Das Menü der Zeile bietet in
diesen Fällen nur „Deaktivieren“: Der Eintrag bleibt, wo er steht, wird aber nicht mehr zur Wahl angeboten. „Aktivieren“
holt ihn zurück.

### W09 Aktionen, Zustände, Zustandswechsel

„Stammdaten“ → „Aktionen & Zustände“ hat drei Listen: die Zustände (Frisches hat keinen), die Aktionen und die
Zustandswechsel. Ein Zustandswechsel sagt, was eine Aktion aus einem Lebensmittel macht: von welchem Zustand (oder frisch)
in welchen, das Fälligkeitsdatum danach, wohin das Lebensmittel kommt und wie sich die Menge ändert.

- **Fälligkeitsdatum danach.** „Unverändert“, eine Zahl von Tagen nach der Aktion oder diese Zahl von Tagen, aber nie
  später, als das Lebensmittel vorher fällig war.
- **Ziel-Lagerort.** Leer: Das Lebensmittel bleibt, wo es ist.
- **Mengenfaktor.** Die Menge nach der Aktion je Menge davor: 0,9 heißt, dass ein Zehntel verloren geht, 1, dass sich
  nichts ändert.
- **Finden.** Suchen Sie nach dem Lebensmittel und filtern Sie nach Lebensmittel, Aktion und Zustand. Die Seite merkt
  sich Sortierung und Filter.
- **Bearbeiten.** Klicken Sie auf einen Zustandswechsel, um ihn neben der Liste anzusehen und zu bearbeiten. Ein
  Lebensmittel hat nur einen Zustandswechsel für dieselbe Aktion und denselben Zustand davor; ein zweiter wird am Feld
  abgelehnt.
- **Auch für …** übernimmt einen Zustandswechsel für mehrere Lebensmittel auf einmal. Der Dialog zeigt die Werte, die er
  übernimmt. Ändert sie jemand anderes, bevor Sie bestätigen, wird nichts übernommen: Der Dialog zeigt die aktuellen
  Werte, und Sie bestätigen noch einmal. Die Suche grenzt die Liste ein; „Alle angezeigten auswählen“ und „Alle
  angezeigten abwählen“ gelten für die Lebensmittel, die sie zeigt. Lebensmittel, die für diese Aktion und diesen Zustand
  schon einen haben, werden genannt und sind nicht wählbar; überschrieben wird also nichts. Sind es viele, klappt „Alle
  anzeigen, die schon einen haben“ die ganze Liste auf. Entweder bekommen ihn alle gewählten oder keines.

Dieselben Zustandswechsel stehen auf der Seite jedes Lebensmittels im Reiter „Zustandswechsel“. Die Listen der Zustände und
Aktionen zeigen, wie oft jeder Eintrag verwendet wird; ein verwendeter lässt sich deaktivieren, aber nicht löschen. Zum
Ändern ist das Recht „Stammdaten bearbeiten“ nötig.

### W10 Einkaufsstätten und Produktgruppen

„Stammdaten“ → „Einkaufsstätten“ enthält die Läden, in denen Sie einkaufen, und darunter die Produktgruppen, nach denen
Ihre Lebensmittel geordnet sind. „Produktgruppen“ in der Navigation führt direkt zum zweiten Teil derselben Seite. Zum
Ändern ist das Recht „Stammdaten bearbeiten“ nötig.

**Einkaufsstätten.** Eine Einkaufsstätte wählen Sie bei Einkäufen, Barcodes und Preisen.

- **Farbe.** Ohne Logo erscheint die Einkaufsstätte als ihr Name auf dieser Farbe. Geben Sie sie als # mit sechs Zeichen
  ein oder wählen Sie sie aus.
- **Erkennungstext.** Eine Zeile aus dem Kopf der Kassenbons, an der ein Bon seiner Einkaufsstätte zugeordnet wird; ohne
  Erkennungstext gilt die Bezeichnung. Das Einlesen von Bons kommt später.
- **Reihenfolge ändern** ordnet die Einkaufsstätten wie die Lagerorte (W08).

**Logo.** Es lässt sich hochladen, sobald die Einkaufsstätte angelegt ist: als PNG, JPEG oder GIF mit höchstens 10 MiB.
Die Datei wird sofort beim Wählen gespeichert, nicht erst mit dem Formular, und auf höchstens 256 Pixel verkleinert.
„Logo ersetzen“ und „Logo entfernen“ gelten ebenfalls sofort; vor dem Entfernen fragt die Seite nach.

**Produktgruppen** stehen immer in ihrer Reihenfolge und lassen sich direkt in der Liste verschieben. Klicken Sie auf
eine, um Bezeichnung und Beschreibung zu ändern; daneben steht, wie viele Lebensmittel zu ihr gehören. Eine neue legen
Sie mit „Neue Produktgruppe“ an.

**Eine eigene Reihenfolge je Einkaufsstätte.** Die Reihenfolge ist für die Einkaufszettel gedacht, die später kommen:
Sie soll zum Weg durch den Markt passen.

- **Standardreihenfolge.** Sie gilt für jede Einkaufsstätte, die keine eigene hat.
- **Eine eigene anlegen.** Wählen Sie unter „Reihenfolge für“ die Einkaufsstätte und verschieben Sie eine Produktgruppe.
  Ab dann hat diese Einkaufsstätte ihre eigene Reihenfolge und folgt der Standardreihenfolge nicht mehr.
- **Noch nicht eingeordnet** steht an einer Produktgruppe, die in der eigenen Reihenfolge noch keinen Platz hat, etwa
  weil sie neu ist. Sobald Sie wieder etwas verschieben, bekommt sie den, an dem sie steht.
- **Auf Standard zurücksetzen** löscht nach einer Rückfrage die eigene Reihenfolge.

**Nicht mehr gebraucht.** Eine verwendete Einkaufsstätte oder Produktgruppe lässt sich nicht löschen, nur deaktivieren.
„Löschen“ steht deshalb nur bei nicht verwendeten im Menü der Zeile.

### W27 QR-Etiketten drucken

Ein Etikett trägt einen QR-Code, der für das Lebensmittel steht, und einen kurzen Text. Auf dieser Seite gescannt, findet
der Code das Lebensmittel. „Stammdaten“ → „Etiketten“ sammelt, was gedruckt werden soll:

1. Füllen Sie die Druckliste: nach dem Namen suchen, einen Barcode oder den Code eines Etiketts eingeben (ein
   Handscanner funktioniert überall auf der Seite, die Kamera über ihre Schaltfläche) oder „Hinzufügen nach …“ für alles
   aus einer Produktgruppe, einem Lagerort oder mit einem Kennzeichen, alles ohne Barcode oder alles, was seit einem
   Datum neu ist.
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
