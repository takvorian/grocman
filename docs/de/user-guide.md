# Benutzerhandbuch

[English](../en/user-guide.md) | Deutsch

Ein Abschnitt je Dialog, nach Themen gruppiert. Die Kennungen verweisen auf das Pflichtenheft (`W..` Weboberfläche,
`A..` Android-App). Jeder Abschnitt entsteht mit dem Meilenstein, der den Dialog liefert.

## Gemeinsamer Rahmen

### W00 Gemeinsamer Rahmen der Weboberfläche

Links steht auf jeder Seite die Navigation, oben eine Kopfzeile mit dem Pfad zur Seite, der Glocke, der Sprachwahl und dem
Benutzermenü. Was hier steht, gilt überall; die anderen Abschnitte wiederholen es nicht.

**Navigation.** Sie zeigt nur, was Sie öffnen dürfen. Fehlt Ihnen das Recht für eine Seite, deren Adresse Sie öffnen, steht
dort „Kein Zugriff“. Ist das Fenster schmaler als 1.024 Pixel, liegt die Navigation hinter der Schaltfläche „Navigation
öffnen“. Inventur, Einkauf, Rezepte und Wochenplan kommen in späteren Versionen, ebenso eine Suche über alle Seiten.

**Sprache und Farbschema.** Die Sprachwahl in der Kopfzeile stellt sofort alle Texte, Zahlen und Datumsangaben um. Im
Benutzermenü, das Ihren Namen trägt, wählen Sie das Farbschema: „Hell“, „Dunkel“ oder „System“, das sich nach Ihrem Gerät
richtet. Beides wird bei Ihrem Benutzer gespeichert und gilt auch in anderen Browsern. Dort stehen auch „Profil“ (W23) und
„Abmelden“.

**Listen.** Alle größeren Tabellen verhalten sich gleich:

- **Sortieren.** Ein Klick auf den Kopf einer Spalte sortiert, ein zweiter kehrt die Richtung um. Nicht jede Spalte lässt
  sich sortieren.
- **Filtern.** Filter und Suche wirken sofort. „Filter zurücksetzen“ erscheint, sobald etwas die Liste einengt.
- **Spalten.** „Spalten“ blendet Spalten ein und aus. Die Spalte, die den Eintrag benennt, bleibt immer.
- **Seiten.** Unter der Liste stehen die Zahl der Einträge, „Einträge je Seite“ und die Schaltflächen zum Blättern.
- **Zeilenmenü.** Das Menü am Ende einer Zeile enthält, was Sie mit diesem Eintrag tun können.
- **„CSV exportieren“** lädt alle Einträge herunter, die zu Suche und Filtern passen, von allen Seiten und mit den sichtbaren
  Spalten, höchstens 10.000. Sind es mehr, engen Sie die Liste ein. Auf Deutsch trennt ein Semikolon die Zellen und Zahlen
  haben ein Dezimalkomma, auf Englisch sind es Komma und Dezimalpunkt. Wo ein Export mehr oder anderes enthält, sagt es der
  Abschnitt der Seite.
- **Was gemerkt wird.** Sortierung, Einträge je Seite, Spalten und Filter findet jeder Benutzer beim nächsten Besuch wieder
  vor, die Seitenzahl und den Suchtext nicht. Einige Listen merken sich keine Filter, etwa die Meldungen eines Imports.
  Öffnen Sie eine Liste über einen Link mit eigenen Filtern, zum Beispiel von der Startseite, bleiben Ihre gemerkten Filter
  unverändert.

Auf einem schmalen Bildschirm lässt sich die Tabelle seitlich verschieben; die erste Spalte bleibt dabei stehen.

**Formulare.** Ein Feld wird geprüft, wenn Sie es verlassen, und alle beim Speichern. Der Fehler steht am Feld.

- **Ungespeicherte Änderungen.** Verlassen Sie die Seite, melden Sie sich ab oder schließen Sie den Dialog, fragt GrocMan
  „Änderungen verwerfen?“. „Weiter bearbeiten“ lässt alles, wie es ist. Beim Neuladen oder Schließen des Reiters fragt der
  Browser. Läuft gerade ein Speichern, wechselt die Seite erst, wenn es fertig ist.
- **Jemand anderes war schneller.** Hat jemand den Eintrag geändert, seit Sie ihn geöffnet haben, wird Ihre Änderung nicht
  gespeichert, damit nichts überschrieben wird. „Neu laden“ zeigt den aktuellen Stand; Ihre Eingaben gehen dabei verloren.
  Notieren Sie sich vorher, was Sie noch brauchen.
- **Der Server antwortet nicht.** Ihre Eingaben bleiben stehen; versuchen Sie es noch einmal.

**Rückfragen und Meldungen.** Vor dem Löschen fragt GrocMan mit dem Namen des Eintrags nach. Was verwendet wird, lässt sich
meist nicht löschen, sondern nur deaktivieren; die Seite sagt dann, warum. Meldungen, die nicht zu einem Feld gehören,
stehen unten im Fenster.

**Nach einer Buchung** steht unten, was gebucht wurde, mit der Schaltfläche „Rückgängig“. Sie ist 10 Sekunden zu sehen
und bleibt länger, solange der Mauszeiger oder der Tastaturfokus auf der Meldung ist. „Rückgängig“ storniert die Buchung
und braucht das Recht „Buchungen stornieren“.

- **Tastatur.** Alt+Z führt zur Schaltfläche, drückt sie aber nicht. Auf dem Mac geht das nicht, während Sie in einem
  Textfeld sind.
- **Ein Grund ist Pflicht.** Verlangt Ihr Haushalt für Stornos einen Schlüssel (W22), nimmt „Rückgängig“ den Standard. Ist
  keiner festgelegt, wird nichts storniert; stornieren Sie dann im Journal (W21).
- **Spätere Buchungen.** Wurde mit demselben Bestand schon weiter gebucht, wird das Rückgängigmachen abgelehnt, und die
  Meldung nennt die späteren Buchungen.
- **Keine Antwort.** Drücken Sie noch einmal: Storniert wird nur einmal.
- **Nach „Tabellarisch bearbeiten“** in der Bestandsübersicht (W03) macht „Rückgängig“ nur Lagerorte und Datumsangaben
  rückgängig. Behälterart, Tara und Notiz bleiben, wie sie gespeichert wurden.

**Die Glocke** sehen Sie mit dem Recht „Bestand ansehen“. Ihre Zahl sagt, wie viele Benachrichtigungen ungelesen sind:
Bestand, der zu kühlen ist, bald abläuft oder abgelaufen ist, und Lebensmittel unter ihrem Mindestbestand. Ein Klick zeigt
die neuesten 8, der Rest steht auf der Startseite (W02). Was die Glocke gezeigt hat, gilt als gelesen. Eine Benachrichtigung
verschwindet, wenn ihr Grund behoben ist.

- **„Im Bestand zeigen“** öffnet den gemeldeten Bestand, der Name das Lebensmittel.
- **Gleich erledigen.** Mit dem Recht „Bestand buchen“ hat eine Benachrichtigung eine Schaltfläche. Bei „Zu kühlen“
  nennt sie den Lagerort, etwa „In Kühlschrank“, und lagert den ganzen Bestandssatz sofort dorthin um, ohne Dialog.
  Steht kein Ziel fest, oder ist beim Umlagern ein Schlüssel Pflicht und keiner als Standard festgelegt (W22), wird
  nichts sofort gebucht, sondern der Dialog zum Umlagern geöffnet. Bei Abgelaufenem öffnet sie den Dialog für Verderb,
  bei bald Ablaufendem den für Verbrauch. Was unter dem Mindestbestand liegt, hat noch keine; sie kommt mit dem
  Einkaufszettel.
- **Aktuell.** Die Glocke wird neu gelesen, wenn Sie in diesem Reiter des Browsers den Bestand ändern, wenn Sie zu ihm
  zurückkehren und sonst alle 5 Minuten. Was andere buchen, sehen Sie also erst nach höchstens 5 Minuten.

Welche Ereignisse in der Weboberfläche gemeldet werden, legen die Einstellungen fest; einzelne bestellen Sie im Profil ab
(W23).

**Tastatur.** Jede Seite lässt sich ohne Maus bedienen. Die erste Tabulatortaste auf einer Seite führt zu „Zum Inhalt
springen“ und damit an der Navigation vorbei. Escape schließt Menüs und Dialoge. Listen mit eigener Reihenfolge ordnen Sie
mit der Leertaste am Griff eines Eintrags, den Pfeiltasten und noch einmal der Leertaste; Escape bricht ab.

**Handscanner.** Ein Scan, den GrocMan erkennt, drückt nirgends eine Schaltfläche und speichert nichts, auch nicht mit
dem Enter am Ende. Erkannt wird ein Code ab 6 Zeichen, den der Scanner schnell genug sendet und mit Enter abschließt.

- **Wo Scans angenommen werden:** im Dialog für Barcodes eines Lebensmittels (W04), beim Anlegen eines Lebensmittels (W05),
  auf der Seite „Etiketten“ (W27), bei der Wahl des Lebensmittels in den Buchungen und im Fenster der Kamera. Der Cursor
  muss dafür in keinem Feld stehen.
- **Überall sonst** bleibt alles, wie es war: Ein Feld, in das der Scanner getippt hat, bekommt seinen Inhalt zurück, und
  unten steht „Der gescannte Code wurde nicht verwendet: Hier wird im Moment nichts gescannt.“ Die Meldung nennt den Code
  nicht. Kann eine Buchung einen Scan gerade nicht annehmen, etwa weil sie schon ausgefüllt ist, sagt sie das selbst.
- **Ausnahmen.** In Passwortfeldern, im Barcode-Feld von „Test mit Barcode“ (W23) und in Suchfeldern auf Seiten, die
  keine Scans annehmen, wirkt ein Scan wie getippt, mit Enter. Wo Scans angenommen werden, gilt er auch dann, wenn der
  Cursor im Suchfeld steht; das Suchfeld bekommt seinen Inhalt zurück. Solange auf einer Seite oder in einem Dialog ein
  Passwortfeld auszufüllen ist, wird dort kein Scan angenommen.
- **Wann ein Scan doch etwas auslöst.** Zwischen den Zeichen dürfen höchstens 50 Millisekunden liegen. Ein langsamerer
  Scanner gilt als Mensch: Sein Enter kann die Schaltfläche drücken, die gerade den Fokus hat. Steht der Cursor im
  Textfeld eines gewöhnlichen Formulars, bleibt der Code dort stehen, und das Enter kann das Formular speichern. In
  einem Textfeld gilt das auch für einen Code mit weniger als 6 Zeichen, so schnell er auch kommt. Ein Scanner, der
  innerhalb eines Codes zweimal stockt, kann einmal eine Schaltfläche drücken.
- **Was Sie dagegen tun können.** Stellen Sie den Zeichenabstand des Scanners auf das Minimum. Scannen Sie nur, wo Scans
  angenommen werden, und lassen Sie den Cursor sonst in keinem Feld stehen. Schalten Sie das Enter am Ende nicht ab:
  Ohne es erkennt GrocMan keinen Scan.
- **Sehr schnelle Eingabehilfen.** Kommen zwei Tasten so schnell hintereinander und sofort danach Enter oder die
  Leertaste auf einer Schaltfläche, geht diese eine Taste verloren. Drücken Sie sie noch einmal. Tippt ein Programm
  einen Textbaustein ab 6 Zeichen so schnell und sendet gleich danach Enter, gilt er als Scan (Einfügen aus der
  Zwischenablage ist nicht betroffen): Das Feld bekommt seinen alten Inhalt zurück, und unten steht, dass der gescannte
  Code nicht verwendet wurde. Wo Scans angenommen werden, wird er als Code genommen. Lassen Sie den Textbaustein ohne
  Enter enden.

### A00 Gemeinsames der App

Die App für Android hat bisher nur ihr Grundgerüst: Anmeldung, Entsperren, eine Startseite und ihre Einstellungen. Bestand,
Kochen, Einkauf, Inventur, Benachrichtigungen und der Scanner folgen mit späteren Versionen.

- **Navigation.** Unten stehen „Start“ und „Mehr“, im Querformat am linken Rand. Unter „Mehr“ finden Sie die „Einstellungen“.
  Weitere Einträge erscheinen mit ihren Funktionen, und nur, wenn Sie das Recht dafür haben.
- **Sprache.** Deutsch und Englisch sind eingebaut; ist der Server erreichbar, kommen seine übrigen aktiven Sprachen dazu.
  Die Wahl wirkt sofort und wird in Ihrem Profil gespeichert. Gelingt das nicht, gilt sie nur auf diesem Gerät, und die App
  sagt das. Texte, die auf dem Server geändert wurden (W25), übernimmt die App von dort.
- **Farbschema.** „Wie das System“, „Hell“ oder „Dunkel“; die Wahl gilt nur auf diesem Gerät.
- **Server.** Die Einstellungen zeigen, mit welchem Server und als wer Sie angemeldet sind. Um den Server zu wechseln,
  melden Sie sich ab.
- **Verbindung.** Die App spricht nur mit Ihrem eigenen Server. Hat er ein Zertifikat einer eigenen Zertifizierungsstelle,
  installieren Sie deren Zertifikat auf dem Gerät; die App vertraut ihm dann. Ohne https überträgt sie alles unverschlüsselt.

Wie Sie die App installieren und aktualisieren, steht im [Betriebshandbuch](operations.md#weboberfläche-und-app).

## Anmeldung und Start

### W01 Anmeldung

Sie melden sich mit „Benutzername“ und „Passwort“ an. Danach öffnet sich die Seite, die Sie aufgerufen hatten, sonst die
Startseite. Die Sprache lässt sich schon hier wählen; der Browser merkt sie sich.

- **„Angemeldet bleiben“.** Mit Haken bleiben Sie in diesem Browser angemeldet, bis Sie GrocMan 30 Tage nicht benutzen. Ohne
  Haken endet die Anmeldung, wenn Sie den Browser schließen, spätestens nach 12 Stunden ohne Benutzung. Setzen Sie den Haken
  nur auf einem eigenen Gerät.
- **Falsche Eingabe.** Die Meldung ist dieselbe, ob der Name oder das Passwort falsch war. Nach 5 Fehlversuchen kurz
  hintereinander ist die Anmeldung für diesen Namen 5 Minuten gesperrt; die Seite sagt, wann es weitergeht. Wer
  schon angemeldet ist, bleibt es.
- **Passwort vergessen?** Jemand mit dem Recht „Benutzer verwalten“ setzt Ihnen ein neues (W24).
- **Die App.** „Android-App herunterladen“ lädt die App von Ihrem Server; eine Anmeldung ist dafür nicht nötig.

**Das erste Passwort.** Ein Passwort, das jemand anderes für Sie gesetzt hat, müssen Sie bei der Anmeldung ersetzen. Bis
dahin zeigt GrocMan nur die Seite „Neues Passwort wählen“. Das neue Passwort braucht mindestens 8 Zeichen und höchstens
72 Byte; Umlaute und Emojis zählen als mehr als ein Byte. Es darf weder Ihr Benutzername noch das bisherige Passwort
sein. Später ändern Sie es im Profil (W23).

### W02 Start

Die Startseite zeigt, was im Haushalt Aufmerksamkeit braucht. Was Sie sehen, hängt von Ihren Rechten ab: Zahlen,
Benachrichtigungen und Reste brauchen „Bestand ansehen“.

- **Schnellzugriff.** Oben rechts stehen „Verbrauchen“, „Einkauf“ und „Lebensmittel anlegen“. Sie öffnen den Dialog, ohne
  dass Sie die Startseite verlassen, und erscheinen nur mit dem Recht, das sie brauchen.
- **Kacheln.** „Abgelaufen“, „Läuft ab“, „Zu kühlen“ und „Unter Mindestbestand“ mit ihrer Zahl. Ein Klick öffnet die
  Bestandsübersicht mit diesem Filter (W03).
- **„Benachrichtigungen“.** Dieselben wie in der Glocke (W00), mit denselben Schaltflächen. Zuerst sind es 6; „Alle
  anzeigen“ zeigt die übrigen, höchstens die neuesten 100. Die Startseite zu öffnen macht nichts gelesen; das tut „Alle als
  gelesen markieren“.
- **„Reste verwerten“.** Was in den gekühlten Lagerorten liegt und am frühesten fällig ist, 5 Einträge. Sind es mehr,
  zeigt ein Link darunter alles in gekühlten Lagerorten.
- **„Letzte Buchungen“.** Die 5 neuesten. „Zum Journal“ führt zu allen (W21) und braucht das Recht „Journal ansehen“.

Ist noch kein Bestand da, nennt die Seite die ersten Schritte: Lagerorte anlegen, Lebensmittel anlegen, den ersten Einkauf
buchen.

Die Seite liest ihre Zahlen neu, wenn Sie in diesem Reiter des Browsers buchen, wenn Sie zu ihm zurückkehren und sonst
alle 5 Minuten; Buchungen anderer erscheinen also mit etwas Verzögerung. Gelingt das nicht, bleibt das Bisherige stehen,
und ein Hinweis sagt, dass es veraltet sein kann. Der Einkaufszettel und das Essen des Tages kommen in späteren
Versionen dazu.

### A01 Anmeldung, Entsperren, Start, Scan-Schnellaktionen

**Anmelden.** Geben Sie „Server-Adresse“, „Benutzername“ und „Passwort“ ein, die Adresse so, wie Sie GrocMan im Browser
öffnen, etwa `https://grocman.example.org`. Lassen Sie `https://` weg, ergänzt die App es. Bei einer Adresse mit
`http://` warnt sie: Name und Passwort gehen dann unverschlüsselt über das Netz. Verwenden Sie das nur im eigenen
Heimnetz. Fehlversuche sperren die Anmeldung wie im Web (W01), und ein erstes Passwort müssen Sie auch hier ersetzen.

Das Passwort wird nicht gespeichert. Das Gerät bekommt ein eigenes Zugriffstoken und verwahrt es verschlüsselt; Sie bleiben
angemeldet, bis Sie sich abmelden oder jemand das Token widerruft (W24). In Ihrem Profil im Web steht es unter dem Namen des
Geräts. Verlieren Sie das Telefon, widerrufen Sie es dort.

**Entsperren mit Fingerabdruck oder Gesicht.** Kann das Gerät es, bietet die App es nach der Anmeldung an. „Jetzt nicht“
überspringt es; später schalten Sie es unter „Mehr“ → „Einstellungen“ ein und aus. Ohne diesen Schutz öffnet sich die App
ohne Rückfrage.

- **Wann gesperrt wird.** „Sperren nach Verlassen der App“: „Sofort“ oder nach 1, 5 oder 15 Minuten; voreingestellt sind 5.
- **Displaysperre.** Ab Android 11 geht statt Fingerabdruck oder Gesicht auch die Displaysperre des Geräts. Auf älteren
  Geräten melden Sie sich stattdessen mit dem Passwort an.
- **Entsperren geht nicht?** „Stattdessen mit Passwort anmelden“ meldet Sie auf dem Gerät ab und führt zur Anmeldung.
  Das bisherige Zugriffstoken bleibt auf dem Server gültig, bis Sie sich mit demselben Benutzer auf diesem Gerät wieder
  anmelden. Tun Sie das nicht, etwa weil Sie das Gerät weggeben oder verlieren, widerrufen Sie das Token in Ihrem Profil
  im Web.
- **Neuer Fingerabdruck.** Kommt auf dem Gerät ein Fingerabdruck dazu oder wird die Displaysperre entfernt, verlangt die App
  zur Sicherheit einmal das Passwort.

**Abmelden.** „Mehr“ → „Einstellungen“ → „Abmelden“ widerruft das Token auf dem Server. Ist er nicht erreichbar, sind
Sie nur auf dem Gerät abgemeldet; die App nennt das Token, das Sie dann in Ihrem Profil im Web widerrufen.

**Start.** Die Startseite begrüßt Sie bisher nur. Kacheln, Scan-Schnellaktionen und die Anmeldung mit dem QR-Code aus dem
Web-Profil kommen mit späteren Versionen.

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

- **Stammdaten.** Alle Felder und das Bild. Stammen Daten oder Bild von einem Barcode-Dienst, nennt ein kleiner Block am
  Ende den Dienst, den Tag und die Lizenz, mit Links zu deren Seiten.
- **Einheiten & Umrechnungen.** Was eine Einheit dieses Lebensmittels enthält, zum Beispiel 1 Packung = 500 g; mehr dazu
  weiter unten.
- **Barcodes.** Die Barcodes dieses Lebensmittels und was in ihren Packungen ist; mehr dazu weiter unten.
- **Zustandswechsel.** Was eine Aktion wie Einfrieren oder Auftauen aus diesem Lebensmittel macht (siehe W09).
  „Zustandswechsel hinzufügen“ legt einen an; das Menü einer Zeile bearbeitet ihn, übernimmt ihn für weitere
  Lebensmittel („Auch für …“) oder löscht ihn. Ein inaktives Lebensmittel bekommt keine neuen.
- **Preise.** Was das Lebensmittel wann und wo gekostet hat; mehr dazu weiter unten.
- **QR-Code.** Der Code, der für dieses Lebensmittel steht, der Kurztext für sein Etikett und eine Vorschau im
  Vorgabeformat. Klicken Sie auf den Stift, um den Text zu ändern: Die Vorschau folgt beim Tippen und sagt, wenn der Text
  gekürzt wird. Ohne Text zeigt das Etikett den Namen. „Etikett drucken“ setzt ein Etikett auf Ihre Druckliste und öffnet
  „QR-Etiketten drucken“ (W27). Solange ein geänderter Text nicht gespeichert ist, ist der Knopf gesperrt, denn ein
  Etikett zeigt immer den gespeicherten Text. Kommt die Antwort des Servers nicht an, sagt der Reiter, dass das Etikett
  dazugekommen sein kann oder nicht: Sehen Sie dann zuerst auf der Druckliste nach.

Der Kurztext wird für sich gespeichert: Was Sie in den Stammdaten eingegeben und noch nicht gespeichert haben, bleibt. Hat
jemand anderes den Kurztext inzwischen geändert, wählen Sie zwischen dessen Text und Ihrem.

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

- **Zeitraum:** 6 Monate, 1 Jahr, alles oder eigene Tage mit „Von … bis“. Welcher zuerst gewählt ist, steht in den
  Einstellungen unter Einkauf. Gibt es in einem Zeitraum keine Preise, bietet die Seite die aller Zeiträume an.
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

### W07 Mengeneinheiten und Umrechnungen

Wird mit Meilenstein M1 geschrieben.

### W08 Lagerorte und Behälterarten

Wird mit Meilenstein M1 geschrieben.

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

Wird mit Meilenstein M1 geschrieben.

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

Schlüssel sagen, warum oder wofür etwas geschah: ein Einkauf war der Wocheneinkauf, ein Joghurt ist verschimmelt. Sie
wählen ihn beim Buchen, und das Journal zeigt ihn. Eine zweite Sorte sind die Kennzeichen, farbige Marken an
Lebensmitteln wie „Grundvorrat“ oder „Bio“.

„Stammdaten“ → „Schlüssel“ zeigt links die Schlüsselarten. Ein Klick auf eine zeigt daneben ihre Schlüssel. Ansehen darf sie
jeder; zum Ändern ist das Recht „Schlüssel bearbeiten“ nötig.

**Schlüsselarten.** Eine Schlüsselart gilt für Buchungen oder für Lebensmittel. Für Buchungen legen Sie fest, zu welchen
Buchungstypen sie gehört; jeder Buchungstyp hat höchstens eine. Mitgeliefert sind:

| Schlüsselart | Gilt für | Pflicht |
|---|---|---|
| Einkaufsart | Einkauf | nein |
| Verbrauchsgrund | Verbrauch | nein |
| Verderbgrund | Verderb | ja |
| Inventurgrund | Inventur, auch Korrekturen | ja |
| Umlagerungsgrund | Umlagern, Trennen, Mischen, Öffnen | nein |
| Zustandsgrund | Zustandsänderung | nein |
| Stornogrund | Storno | nein |
| Kennzeichen | Lebensmittel | nein |

Umlagerungsgrund und Zustandsgrund haben anfangs keine Schlüssel. Alle lassen sich umbenennen; löschen lässt sich davon nur
„Kennzeichen“.

- **„Neue Schlüsselart“.** Angeboten werden nur Buchungstypen, die noch zu keiner gehören. Nehmen Sie den Buchungstyp sonst
  zuerst der anderen Schlüsselart weg.
- **„Schlüssel ist bei der Buchung Pflicht“** geht erst, wenn die Schlüsselart einen aktiven Schlüssel hat. Legen Sie also
  zuerst einen an.

**Schlüssel.** „Neuer Schlüssel“ legt einen an, mit Bezeichnung und Farbe; das Menü einer Zeile bearbeitet, deaktiviert oder
löscht ihn. Eine Bezeichnung gibt es je Schlüsselart nur einmal, Groß- und Kleinschreibung zählen nicht.

- **Standard.** Der Standard ist in den Buchungen vorgewählt. Je Schlüsselart gibt es höchstens einen; mitgeliefert ist
  keiner.
- **Reihenfolge.** Ziehen Sie einen Schlüssel an seinem Griff oder benutzen Sie die Tastatur (W00). Sie wird sofort
  gespeichert.
- **Löschen oder deaktivieren.** Die Seite zeigt, in wie vielen Buchungen oder Lebensmitteln ein Schlüssel vorkommt. Ein
  verwendeter lässt sich nur deaktivieren: Er wird nicht mehr angeboten, bleibt aber, wo er steht.
- **Der letzte aktive Schlüssel** einer Pflicht-Schlüsselart lässt sich weder deaktivieren noch löschen, sonst wäre keine
  Buchung mehr möglich.

### W23 Einstellungen

„Einstellungen“ hat einen Reiter je Thema. Sie sehen nur die Reiter, die Sie öffnen dürfen: „Benutzer & Rollen“ braucht das
Recht „Benutzer verwalten“, alle anderen „Einstellungen, Texte und Import“. Was nur Sie selbst betrifft, steht im Profil,
siehe unten.

- **Allgemein.** „Zeitzone“, „Währung“, „Erster Tag der Woche“ und „Vorgabe für das Farbschema“. Eine andere Währung rechnet
  gespeicherte Preise nicht um. Die Standardsprache steht unter „Sprachen & Texte“.
- **Bestand & Haltbarkeit.** Wie viele Tage im Voraus Bestand als „läuft ab“ gilt, für MHD und Verbrauchsdatum getrennt,
  und wie viele Tage im Voraus als „zu kühlen“, dazu Einheit und Lagerort für neue Lebensmittel.
- **Benachrichtigungen** und **Barcode-Suche:** siehe unten.
- **Etiketten.** Das Vorgabeformat und die Etikettenformate (W27).
- **Benutzer & Rollen** (W24), **Sprachen & Texte** (W25) und **Import** (W26).
- **System.** Version, Datenbank und Serverzeit. „Als Text kopieren“ fasst sie für eine Supportanfrage zusammen; geheime
  Angaben sind nicht dabei. „Importprotokolle anzeigen“ führt zu den Protokollen der Importe.

Die Reiter für Einkauf und Kochen kommen mit späteren Versionen.

**So verhält sich eine Seite mit Einstellungen.** Änderungen gelten erst, wenn Sie „Speichern“ drücken. Ausgenommen ist
das Löschen eines gespeicherten Passworts oder Schlüssels, siehe unten.

- **„Auf Vorgabe zurücksetzen“** nimmt den mitgelieferten Wert; auch das gilt erst nach dem Speichern.
- **Passwörter und Schlüssel** zeigt GrocMan nie an, nur „Gespeichert“ oder „Nicht gespeichert“. „Ändern“ ersetzt sie,
  „Löschen“ entfernt sie nach einer Rückfrage sofort. Bei den Diensten unter „Barcode-Suche“ heißt die Schaltfläche
  „Entfernen“; sie fragt nicht nach und wirkt erst mit dem Speichern. Ändern Sie, wohin ein solcher Wert gesendet wird,
  etwa den Mailserver, müssen Sie ihn neu eingeben: Sonst ginge er an einen fremden Server.
- **Jemand anderes hat dasselbe geändert.** Es wird nichts gespeichert. An der Einstellung steht jetzt der Wert der
  anderen Person anstelle Ihres eigenen: Geben Sie Ihren erneut ein, wenn er noch gelten soll. Ihre übrigen Änderungen
  bleiben. Speichern Sie dann noch einmal.

**Benachrichtigungen.** Oben stehen der Mailserver und der Absender, darunter die Ereignisse. Für jedes legen Sie fest, wo es
gemeldet wird: „Web“ ist die Glocke und die Startseite. „App“ hat noch keine Wirkung, weil die App noch keine
Benachrichtigungen zeigt, und „Offene Zutaten-Zuordnungen“ meldet erst etwas, wenn es Rezepte gibt. Was Sie beim Mailserver
eintragen und wann E-Mails verschickt werden, steht im [Betriebshandbuch](operations.md#e-mails).

- **Zustellung.** Die tägliche Sammelmail kommt zur eingestellten Uhrzeit und nur, wenn es Neues gibt. „Zu kühlen“ lässt sich
  zusätzlich sofort melden.
- **Empfänger.** E-Mails bekommt nur, wer hier gewählt ist, aktiv ist und eine E-Mail-Adresse hat. Anfangs ist niemand
  gewählt.
- **„Testmail senden“** schickt eine E-Mail an Ihre eigene Adresse und nennt den Grund, wenn das nicht gelingt.
- **„Vorschau der täglichen Sammelmail“** zeigt, was in der nächsten an Sie stünde, oder warum Sie keine bekämen. Gesendet
  wird nichts.

Testmail und Vorschau verwenden die gespeicherten Einstellungen. Speichern Sie also zuerst.

**Barcode-Suche.** Die Dienste, die GrocMan fragt, wenn Sie ein Lebensmittel mit einem unbekannten Barcode anlegen (W05), in
der Reihenfolge, in der sie gefragt werden. Ist keiner aktiv, wird nichts ins Internet gesendet. Mitgelieferte Dienste
lassen sich deaktivieren, aber nicht löschen; „Dienst hinzufügen“ legt einen eigenen an. „Test mit Barcode“ fragt einen
Dienst mit seinen gespeicherten Einstellungen, auch wenn er inaktiv ist, und zeigt seine Antwort. Die Einzelheiten, auch
was ein Dienst erfährt, stehen im [Betriebshandbuch](operations.md#barcode-suche).

**Ihr Profil.** Das Benutzermenü oben rechts führt zu „Profil“. Es braucht kein besonderes Recht.

- **„Persönliche Daten“.** Anzeigename und E-Mail-Adresse.
- **„Sprache und Darstellung“.** Dasselbe wie in der Kopfzeile (W00).
- **„Benachrichtigungen“.** Wählen Sie ab, was Sie nicht erfahren möchten; das gilt für Glocke und E-Mail. „E-Mails an Sie“
  sagt für jedes Ereignis, ob Ihnen dazu E-Mails gesendet werden, und wenn nicht, den ersten Grund.
- **„Passwort“.** Ein neues Passwort meldet Sie in Ihren anderen Browsern ab. Die App und Skripte behalten ihren Zugriff.
- **„Zugriffstoken“ und „Anmeldung in der App“:** siehe W24.

### W24 Benutzer und Rollen

„Einstellungen“ → „Benutzer & Rollen“ braucht das Recht „Benutzer verwalten“. Was jemand darf, sagen seine Rollen; wer
mehrere hat, darf, was eine davon erlaubt.

**Dieses Recht ist so viel wert wie alle.** Wer Benutzer verwaltet, kann sich selbst jede Rolle geben und jedes Passwort
setzen. Geben Sie es nur, wem Sie die ganze Installation anvertrauen.

**Benutzer anlegen.** „Neuer Benutzer“ braucht Benutzername, Anzeigename und mindestens eine Rolle. Der Benutzername hat 3
bis 50 Zeichen und lässt sich später nicht ändern.

- **„Erstes Passwort“.** Teilen Sie es der Person mit; sie muss es bei der ersten Anmeldung ersetzen (W01).
- **Ohne Passwort** entsteht ein technischer Benutzer, etwa für ein Skript. Er kann sich nicht im Web anmelden und arbeitet
  nur mit Zugriffstoken. In der Liste steht bei ihm unter „Web-Anmeldung“ „Nein“.

**Benutzer ändern.** Ein Klick auf den Benutzernamen öffnet ihn.

- **„Passwort setzen“** hilft, wenn jemand sein Passwort vergessen hat. Es muss bei der nächsten Anmeldung ersetzt werden.
- **„Passwort entfernen“** macht daraus einen technischen Benutzer.
- **„Aktiv“.** Ohne den Haken kann sich die Person nicht mehr anmelden, und auch ihre Zugriffstoken werden nicht mehr
  angenommen. Wer nur vorübergehend wegfällt, wird besser deaktiviert als gelöscht.
- **„Löschen“** steht oben auf der Seite des Benutzers und im Menü seiner Zeile. Seine Zugriffstoken werden mit
  gelöscht, die App und Skripte verlieren also ihren Zugang. Was die Person gebucht hat, bleibt; im Journal steht dort
  statt ihres Namens „Gelöschter Benutzer“ mit einer Nummer.
- **Was sofort geschieht.** Ein gesetztes oder entferntes Passwort und das Deaktivieren beenden alle Web-Sitzungen der
  Person. Zugriffstoken bleiben bei einem neuen Passwort gültig: Widerrufen Sie sie einzeln, wenn auch das Telefon oder ein
  Skript den Zugriff verlieren soll.
- **Ihr eigener Benutzer.** Bevor Sie sich selbst abmelden, löschen oder die Benutzerverwaltung abgeben würden, fragt die
  Seite nach. Ihr eigenes Passwort ändern Sie besser im Profil, dort bleiben Sie angemeldet.

**Der letzte Administrator bleibt.** GrocMan lehnt jede Änderung ab, nach der es keinen aktiven Benutzer mit Passwort und der
Rolle Administrator mehr gäbe. Geben Sie die Rolle zuerst jemand anderem.

**Rollen.** Mitgeliefert sind vier:

- **Administrator** hat immer alle Rechte und lässt sich nicht ändern.
- **Haushalt** darf alles außer Stammdaten bearbeiten, Einstellungen ändern und Benutzer verwalten.
- **Nur lesen** darf alles ansehen und nichts ändern.
- **API-Client** ist für Skripte: ansehen, Bestand buchen, Einkaufszettel, Rezepte und Wochenplan bearbeiten.

„Neue Rolle“ legt eine eigene an. Die Rechte stehen in einer Tabelle nach Bereich und Art; einige gelten Bereichen, die es
erst in späteren Versionen gibt. Eine Änderung wirkt bei der nächsten Aktion der Benutzer. Mitgelieferte Rollen lassen sich
nicht löschen, eigene erst, wenn niemand sie mehr hat.

**Zugriffstoken.** Mit einem Zugriffstoken arbeiten die App und Skripte ohne Passwort. Es darf, was sein Benutzer darf. Ihre
eigenen stehen in Ihrem Profil, die der anderen auf der Seite des Benutzers.

- **„Token erzeugen“.** Geben Sie ihm eine Bezeichnung und, wenn Sie möchten, einen letzten Tag. Kopieren Sie es gleich: Es
  wird nur dieses eine Mal angezeigt, danach kennt es auch GrocMan nicht mehr.
- **„Widerrufen“** wirkt sofort und lässt sich nicht rückgängig machen.
- **„Zuletzt benutzt“** hilft zu erkennen, welches niemand mehr braucht.
- **Benutzer und Rollen ändert man nur im Web.** Mit einem Zugriffstoken lassen sie sich höchstens ansehen, und es kann
  keine weiteren Zugriffstoken erzeugen. Ein verlorenes Token hinterlässt nach dem Widerruf also keinen Zugang.

**Die App mit einem QR-Code anmelden.** „QR-Code anzeigen“ in Ihrem Profil erzeugt einen Code, mit dem sich die App ohne
Passwort anmelden kann. Er gilt einmal und 5 Minuten; ein neuer Code macht den vorigen ungültig. Zeigen Sie ihn
niemandem: Wer ihn scannt, ist als Sie angemeldet. Die App kann ihn noch nicht lesen, das kommt mit einer späteren
Version; bis dahin melden Sie sich dort mit Adresse und Passwort an (A01).

### W25 Sprachen und Texte

Jeden Text der Weboberfläche und der App können Sie ändern und in weitere Sprachen übersetzen. „Einstellungen“ → „Sprachen &
Texte“ braucht das Recht „Einstellungen, Texte und Import“ und hat zwei Teile: „Texte“ und „Sprachen“.

**Texte ändern.** Die Tabelle hat eine Zeile je Text und eine Spalte je Sprache. Suchen Sie nach einem Wort, das Sie auf
einer Seite sehen, oder filtern Sie nach „Oberfläche“, „Bereich“, „Fehlende Texte“ und „Geänderte Texte“.

- **Bearbeiten.** Der Stift öffnet den Text in der Tabelle; „Speichern“ oder Strg+Enter speichert, Escape bricht ab. Jeder
  Text wird für sich gespeichert.
- **Platzhalter.** `{0}` steht für etwas, das GrocMan einsetzt, etwa einen Namen. Jeder Platzhalter muss im neuen Text
  vorkommen; andere geschweifte Klammern sind nicht erlaubt.
- **Nur Text.** Formatierungen gibt es nicht; was Sie schreiben, steht genau so auf der Seite.
- **Zurücksetzen.** Der Pfeil an einem geänderten Text holt den mitgelieferten zurück. In einer Sprache, die Sie selbst
  hinzugefügt haben, gibt es keinen mitgelieferten: Dort entfernt er die Übersetzung, und es gilt der englische Text.
- **Fehlt eine Übersetzung,** gilt der englische Text.
- **Jemand anderes war schneller.** Sie sehen beide Texte und wählen „Aktuellen Text übernehmen“ oder „Meinen Text behalten
  und erneut speichern“.

In Ihrem Browser wirkt ein geänderter Text sofort. Andere sehen ihn, wenn ihre Texte das nächste Mal geladen werden, etwa
nach der Anmeldung oder beim Neuladen der Seite.

**Viele Texte auf einmal.** „Export“ lädt alle Texte einer Sprache als Datei herunter, als Properties oder JSON; was fehlt,
ist darin leer. „Import“ liest eine solche Datei von höchstens 2 MiB wieder ein.

- **Ganz oder gar nicht.** Ist ein Text der Datei falsch, wird nichts übernommen, und die Seite nennt die falschen.
- **Überschrieben** wird jeder Text der Sprache, der in der Datei steht, auch einer, den gerade jemand geändert hat. Leere
  Texte werden übersprungen, unbekannte Schlüssel ignoriert.

**Eine Sprache hinzufügen.**

1. Unter „Sprachen“ „Sprache hinzufügen“ drücken und Kürzel, zum Beispiel `fr`, und Namen eingeben.
2. Unter „Texte“ die neue Sprache exportieren, die Datei übersetzen und wieder importieren. „Übersetzt“ in der Liste der
   Sprachen zeigt, wie weit Sie sind.

Eine aktive Sprache steht allen zur Wahl. Nehmen Sie „Aktiv“ heraus, bis die Übersetzung fertig ist, wenn das stört. Die
Standardsprache gilt nur, wo keine andere feststeht: vor der Anmeldung, wenn der Browser sich keine gemerkt hat und
keine seiner eigenen Sprachen hier aktiv ist, und in E-Mails an Benutzer, für die keine Sprache gespeichert ist. Wer
sich ohne gespeicherte Sprache anmeldet, behält die der Anmeldeseite. „Als Standardsprache festlegen“ im Zeilenmenü
wechselt sie. Englisch und die Standardsprache bleiben immer aktiv. Deutsch und Englisch lassen sich nicht löschen.
Löschen Sie eine eigene Sprache, gehen alle ihre Übersetzungen verloren.

**Bei einem Update von GrocMan** bleiben Texte, die Sie geändert haben, wie sie sind; die übrigen folgen der neuen
Version, und neue Texte kommen dazu. Texte, die es in der neuen Version nicht mehr gibt, werden gelöscht, auch
geänderte. Eigene Sprachen haben nach einem Update deshalb oft Lücken: Der Filter „Fehlende Texte“ findet sie.

### W26 Import aus Grocy (und Cookbook)

„Einstellungen“ → „Import“ übernimmt, was Sie in Grocy erfasst haben. Grocy wird dabei nur gelesen. Was Sie vorher tun
sollten, was genau übernommen wird und was ein zweiter Import tut, steht im
[Betriebshandbuch](operations.md#import-aus-grocy); dieser Abschnitt erklärt die Seite. Der Import aus Cookbook kommt mit
einer späteren Version.

Nötig ist das Recht „Einstellungen, Texte und Import“ und nur dieses: Wer importiert, ändert Stammdaten und Bestand auch ohne
die Rechte dafür.

Die Seite führt durch vier Schritte. Jeder sagt, was ihm noch fehlt.

**1. Verbindung.** Tragen Sie „Adresse von Grocy“ und „API-Schlüssel von Grocy“ ein und speichern Sie. „Verbindung
prüfen“ sagt, ob GrocMan dort lesen darf, und sonst, woran es liegt; das kann bis zu 20 Sekunden dauern. Geprüft wird,
was gespeichert ist.

- **„Was importiert wird“.** „Stammdaten“, „Bestand“ und „Produktbilder“. Bestand und Bilder brauchen die Lebensmittel
  aus demselben oder einem früheren Import. Beim Bestand kommt nur, was jetzt da ist: Die Historie von Grocy, also
  Journal und Preishistorie, wird nicht importiert.
- **„Bereits importierte Datensätze“.** „Aktualisieren“ gibt ihnen die Werte, die Grocy jetzt hat, „Unverändert lassen“
  rührt sie nicht an. Aktualisieren überschreibt auch, was Sie an ihnen in GrocMan geändert haben: Haben Sie bei einem
  importierten Lebensmittel etwa den Energiewert einer Bestandseinheit geändert, folgt er wieder Grocy. Haben Sie
  Nährwerte für eine andere Menge eingetragen, zum Beispiel für 100 g, bleiben sie, und das Protokoll sagt das.
- **Was auch „Aktualisieren“ nicht ändert.** Bestand, auf den Sie seit dem Import in GrocMan gebucht haben, bleibt, wie
  er ist. Das Protokoll nennt ihn einzeln, wenn Grocy eine andere Menge hat oder ihn nicht mehr kennt; bei gleicher
  Menge nennt es nur die Anzahl solcher Einträge. Die Notiz eines schon importierten Bestandssatzes bleibt ebenfalls,
  und ein Bild, das Sie in GrocMan gesetzt oder entfernt haben. Dasselbe gilt für Art, Abkürzung und Nachkommastellen
  einer Einheit. Datensätze, die GrocMan schon vor dem Import hatte, werden nie geändert.

**2. Vorschau.** „Vorschau einlesen“ liest alles aus Grocy und zeigt, was ein Import tun würde. Geändert wird nichts.
Das kann einige Minuten dauern.

- **Zahlen.** Für jede Art von Datensätzen, wie viele angelegt oder geändert würden, wie viele schon gleich sind und wie
  viele ausgelassen werden.
- **„Hinweise“** sagen, was nicht oder anders übernommen wird. Lesen Sie die Warnungen, bevor Sie starten.
- **„Rückfragen“** stellt GrocMan zu dem, was Grocy nicht weiß: ob an einem Lagerort gekühlt wird; von einer Einheit die
  Art, die Abkürzung, die Nachkommastellen und die Mehrzahl; ob 1 von einer Einheit wirklich dieselbe Menge ist wie 1
  von einer anderen; und wo der Bestand liegt, dessen Lagerort es in Grocy nicht mehr gibt. Meist steht schon ein
  Vorschlag im Feld; er gilt, wenn Sie ihn nicht ändern. „Noch nötige Antworten“ zählt, was Sie noch ausfüllen müssen.
- **Antworten bleiben.** Lesen Sie die Vorschau neu ein, stehen Ihre Antworten noch da. Ein späterer Import schlägt sie
  wieder vor, mit dem Hinweis „Antwort aus einem früheren Import.“

Ändern Sie die Verbindung oder die Auswahl, ist die Vorschau veraltet und muss neu eingelesen werden.

**Vorschau und Import können sich unterscheiden.** Manches lehnt GrocMan erst beim Import ab. Was davon abhängt, zählt
die Vorschau noch mit: Wird ein übergeordnetes Lebensmittel abgelehnt, war das untergeordnete vielleicht als geändert
gezählt. Gründe, die schon beim Einlesen feststehen, etwa eine fehlende Bestandseinheit, nennt die Vorschau unter
„Hinweise“. Was erst beim Import abgelehnt wurde, steht nur im Protokoll. Was dort steht, gilt.

**Vorsicht, wenn GrocMan schon Bestand hat.** Der erste Import des Bestands fügt den Bestand aus Grocy zu dem hinzu, den
es in GrocMan schon gibt. Haben Sie dieselben Vorräte vorher von Hand eingetragen, sind sie danach doppelt da. Die
Vorschau warnt davor unter „Hinweise“ und nennt die Zahl der betroffenen Lebensmittel. Rückgängig machen lässt sich der
Import nicht; klären Sie das also vor dem Start.

**3. Import.** „Import starten“ fragt noch einmal nach und nennt die Zahlen. Rückgängig machen lässt sich ein Import
nicht. Er läuft auf dem Server weiter, wenn Sie die Seite verlassen; kommen Sie zurück, zeigt sie den Fortschritt. Es
läuft immer nur einer. Bekommt der Start keine Antwort, sieht die Seite nach, ob der Import begonnen hat. Kann sie das
nicht erkennen, sagt sie es; prüfen Sie dann die Protokolle, bevor Sie noch einmal starten.

**4. Protokoll.** Was der Import getan hat, mit Warnungen und Fehlern. Filtern Sie die Meldungen nach Wichtigkeit und Art der
Datensätze. Unter „Alle Importprotokolle“, auch über „Einstellungen“ → „System“, stehen alle bisherigen Importe mit ihren
Meldungen.

**Nach dem ersten Import des Bestands** meldet sich die Glocke mit allem, was auf diesen Bestand zutrifft: abgelaufen,
läuft bald ab, zu kühlen, unter Mindestbestand. Das können viele Meldungen auf einmal sein; unterdrückt werden sie
nicht. Auch die tägliche E-Mail enthält sie, aber nur für die Benutzer, die als Empfänger gewählt sind (W23); anfangs
ist das niemand. Buchungen eines Imports lassen sich nicht stornieren und zählen nicht in den Summen des Journals.

**Wenn Bestand in Grocy nicht lesbar ist.** Hat ein Lebensmittel in Grocy eine Zeile mit einem unlesbaren Wert oder
einer Menge unter 0, weiß GrocMan nicht, was mit dem übrigen Bestand dieses Lebensmittels geschah. Einträge, die es in
Grocy nicht mehr gibt, bleiben dann in GrocMan, statt als aufgebraucht zu gelten. Das Protokoll sagt es einmal je
Lebensmittel: „Nicht der ganze Bestand dieses Produkts in Grocy ist lesbar.“ Ein Teil ist dann vielleicht doppelt
gezählt; prüfen Sie ihn, berichtigen Sie die Zeile in Grocy und importieren Sie noch einmal. Zwei Fälle schützt das
nicht:

- Ist nicht einmal lesbar, zu welchem Lebensmittel eine neue Zeile gehört, wird nur die Zeile gemeldet.
- Wird eine Zeile aus einem bekannten Grund ausgelassen, etwa weil eine Umrechnung fehlt, gilt verschwundener Bestand
  desselben Lebensmittels weiterhin als aufgebraucht.
