
Ich bin mit Grocy aktuell aus verschiedenen Gründen unzufrieden. Sowohl die Handy-App als auch das Webinterface sind unpraktisch und bieten nicht alle Funktionen, die ich mir vorstelle. Aus diesem Grund soll eine neue App entstehen: GrocMan (GMS - Grocery Management System). Als Symbol eine Zwiebel mit geöffnetem Maul im Pac-Man-Stil.

# 1. Architektur

Die Anwendung soll aus mehreren Teilen bestehen:

## 1.1 Backend

- SpringBoot-Anwendung der aktuellen Version, Java 25 LTS
- Aktuelle MariaDB-Datenbank, aber es sollen sämtliche Datenbanken unterstützt werden, die Hibernate unterstützt.
- REST-Api
- ...

## 1.2 Web-Frontend

- Entscheidung über die Technologie fällt anhand der Anforderungen nach Ausarbeitung und Vergleich verschiedener Technologien (z.B. Thymeleaf, VaadinFlow, Angular, Vue, React, ...) mit Vor- und Nachteilen
- Kommunikation mit Backend via REST-Api
- Soll jede Funktionalität enthalten (Stammdatenpflege, operative Dialoge, ...)
- ...

## 1.3 Android-App

- Auch hier wird über die Technologie anhand der Anforderungen nach Ausarbeitung und Vergleich verschiedener Technologien mit Vor- und Nachteilen entschieden
- Kommunikation mit Backend via Rest-Api
- Umfang wird noch festgelegt
- ...

# 2. Funktionalität

## 2.1 Web-Frontend/Backend

### 2.1.1 Pflege Stammdaten

- Lebensmitteldatenstamm ähnlich wie Grocy, Import 1:1 aus Grocy möglich
- Neuanlage: Barcode-Suche (EAN/GTIN/...) auf z.B. opengtindb.org usw und Vorbefüllung der dadurch bekannten Werte
- Nicht nur produktspezifische Umrechnung von Mengeneinheiten, sondern auch barcode-spezifische
- Mengeneinheitenpflege wie Grocy
- Lagerorte wie Grocy
- Zustandswechsel: frei pflegbare Aktionen und Zustände, die Lebensmitteln zugeordnet werden können. z.B. Aktion: Kochen, Zustand: gekocht. Zuweisung zu Ei: Aktion kochen -> verwandelt Ei in Ei, gekocht mit eigener Haltbarkeit (Hintergrund: Ein gekochtes Ei ist länger haltbar als ein frisches)
- Zusätzlich zum MHD ein "zu Kühlen ab" zum Beispiel für Eier. Meldung bzw. Email, wenn Eier in den Kühlschrank müssen
- Möglichkeit der Anlage von Bestandssätzen bei Neuanlage Produkt
- Änderung der Werte nicht nur auf Detailseiten, sondern auch tabellarisch bzw. Massenpflege
- Anlage über REST-Api
- Neben "Gefrierstandort" auch "Kühlstandort", so dass die in Kühlung befindlichen Lebensmittel für die Resteverwertung herangezogen werden können (soll Restemeldung an Wochenplan-Prompt ersetzen)
- Pflege der Einkaufstätten mit kleinem Logo
- QR-Code je Lebensmittel (wie Grocy)
- Sammeldruckmöglichkeit der QR-Codes auf verschiedene Blattformate mit Kurztext unter jedem Code, damit Zuordnung leichter fällt.
- Außer dem Brennwert auch die übrigen Nährstoffe speichern
- ...

### 2.1.2 Inventur

- Inventur pro Lagerort, Lebensmittel, Lebensmittelgruppe
- ...

### 2.1.3 Einkauf

- Einkaufszettel, der mittelfristig den Einkaufszettel des Wochenplanes ersetzen soll: Abhaken, Mengenänderung, ...
- Vor Einkauf: Setzen von Produkten auf Einkaufszettel
- Nach Einkauf: Buchung der Positionen auf die Lagerorte: Vorschlag Standardlagerort, Menge -> Buchung tatsächlicher Lagerort, Istmenge
- Archivierung der Einkaufszettel
- Anlage über REST-Api
- Gruppiert nach Produktgruppen
- Manuelle Sortierung der Produktgruppen ermöglichen und speichern
- Zuweisung der Lebensmittel zu einer Einkaufsstätte
- Scan und OCR eines Kassenbons und Vergleich mit Einkaufszettel, sowie Übernahme der aktuellen Preise. Die Historie der Preise soll gespeichert werden, so dass bei jedem Lebensmittel ein Preis-Chart zu sehen ist.
- ...

### 2.1.4 Rezepte

#### 2.1.4.1 Rezeptbibliothek

- Mittelfristig soll die Cookbook-App im GMS aufgehen
- Rezeptanlage mit Rezeptschritten
- Schnellabsprung zur Anlage von Lebensmitteln, falls Zutaten noch nicht bekannt
- Zuordnung Rezeptzutaten -> Lebensmittelstamm
- Unbekannte Zutaten sollen aber auch ohne Lebensmittelstamm angegeben werden
- Rezeptimport analog Cookbook-App
- Rezeptanlage über REST-Api
- Info über fehlenden Lebensmittelstamm beim Rezeptimport -> gesammelte Liste, die man dann abarbeiten kann
- ...

#### 2.1.4.2 Kochen

- Mittelfristig soll die Cookbook-App im GMS aufgehen
- Wochenplanübersicht analog Cookbook-App
- Erstellung Wochenplan
- Anlage Wochenplan über REST-Api
- Möglichkeit des Einblendens, Einstellens, Startens und Stoppens eines Timers bzw. mehrerer Timer
- Übersichtliche Darstellung der Rezeptschritte mit Möglichkeit des Abschlusses eines Rezeptschrittes -> führt zum Abbuchen der Zutaten aus dem Bestand. An der Stelle muss es auch möglich sein, Bestandssätze als geöffnet zu markieren und zum Verbrauchsort umzulagern
- Bei Abschluss Rezept Prüfung, ob alle Schritte abgeschlossen sind mit Rückfrage "Alle abschließen"
- ...

### 2.1.5 Verbrauch, Verderb und Öffnen

- Verbrauch/Verderb/Öffnen von Lebensmitteln buchen
- REST-Api
- ...

### 2.1.6 Umlagern, Mischen, Trennen, Zustandsänderung

- Möglichkeit, Bestände umzulagern
- Möglichkeit, Bestände zu trennen
- Möglichkeit, Bestände zu mischen
- Möglichkeit, Zustände von Beständen zu ändern
- REST-Api
- ...

### 2.1.7 Bestandsübersicht

- Sinnvolle Filterkriterien
- Sprung in Detailsicht
- REST-Api
- ...

### 2.1.8 Bestandsjournal

- Übersicht über alle Buchungen
- Buchungsschlüssel je Buchungstyp
- Sinnvolle Filterkriterien
- REST-Api
- ...

### 2.1.9 Pflege Schlüssel

- Schlüsselarten mit Bezeichnung
- Schlüssel mit Bezeichnung und Farbe
- ...

### 2.1.10 Einstellungen

- Alle Settings pflegbar
- ...

## 2.2 Android-App

### 2.2.1 Generell

- Scan Lebensmittel-QR-Code in allen Lebensmitteleingabefeldern
- Login mit Biometrie
- ...

### 2.2.2 Anlage eines Lebensmittels

- Anlage via Barcode -> suche der Artikelmerkmale analog zu Webinterface
- Anlage per Wizard (seitenweise)
- ...

### 2.2.3 Kochen

- Rezeptauswahl und Wochenplan (analog Cookbook-App)
- Rezeptschrittanzeige mit Blättermöglichkeit (analog Cookbook-App)
- Abbuchen der Bestände nach Bestätigung des Rezeptschrittes
- Anzeige (mehrerer) Timer mit Start, Pause, Reset und Meldung sowie Signalton nach Ablauf
- Klick auf Meldung springt zum Rezeptschritt
- Möglichkeit, Lebensmittel zu öffnen und umzulagern
- Möglichkeit, Verderb zu buchen
- Möglichkeit, Zustand zu ändern, sofern gepflegt für das Lebensmittel
- Alles über kleine Piktogramm-Buttons
- Buchungen auch in Zutatenübersicht. Wenn Artikel in Übersicht gebucht, dann nicht noch einmal bei Schrittabschluss
- Eingabe von Notizen bzw. Sprachaufnahme -> wird gespeichert und kann später im Wochenplan bzw. Rezept abgerufen werden
- ...

### 2.2.4 Öffnen/Umlagern

- Öffnen eines Lebensmittels mit automatischem Umlagern an den Verbrauchsort
- Manuelles Umlagern
- ...

### 2.2.5 Verbrauch/Verderb

- Verbrauch eines Lebensmittels buchen
- Verderb eines Lebensmittels buchen
- ...

### 2.2.6 Inventur

- Inventur manuell je Produkt/Lagerort
- Taragewichterfassung
- ...

### 2.2.7 Einkauf

- Anzeige Einkaufszettel wie Webinterface mit Mengenänderung, Abhaken
- Setzen von Produkten auf Einkaufszettel
- Anzeige pro Einkaufsstätte und dort gruppiert nach Produktgruppen wie eingestellt
- Auswahl Einkaufsstätte über große Buttons die Logo zeigen
- Verschieben von Produkten von Einkaufsstätte A zu B, auch Teilmengen
- Fotografie und OCR eines Kassenbons und Vergleich mit Einkaufszettel, sowie Übernahme der aktuellen Preise. Die Historie der Preise soll gespeichert werden, so dass bei jedem Lebensmittel ein Preis-Chart zu sehen ist.
- ...

# 3. Nicht benötigt

Im Folgenden möchte ich aufzählen, was zunächst nicht benötigt wird:

- Batterieverwaltung
- Hausarbeit
- Ausstattung
- Aufgaben
- ...

# 4. Technische Anweisungen

## 4.1 Entwicklungsrichtlinien

- Clean-Code-Prinzipien einhalten
- Quellcode und Datenbankobjekte englisch benennen
- Readme und Doku englisch und deutsch
- Oberflächen mehrsprachig machen mit Sprachenwechsel on the fly
- Texte in der Datenbank ablegen
- Benutzer- und Rollenverwaltung
- Ausreichend Unit-Tests (Code coverage > 90%)
- Deployment nach Docker
- Zu Testzwecken Docker-Deployment inkl. DB-Management-Interface-Container
- ...

## 4.2 Anweisungen für Claude

- Erstell zunächst ein Pflichtenheft bzw. eine Feinplanung mit Screenshots/Skizzen der verschiedenen Dialoge
- Zusätzlich eine Anweisung für ein Prompt auf einem anderen Rechner, so dass es anhand der Feinplanung die Umsetzung angehen kann
- Mit Fable planen, Implementierungsaufgaben an Opus-Subagents abgeben
- Pro Implementierungs-Subagent einen Review-Subagent
- Finales Review Fable
- ...

# 5. Kärung Offene Punkte

## O1 Web-Framework?

- Vue 3

## O2 Android-Technik?

- Kotlin + Compose nativ

## O3 Repository öffentlich oder privat?

- öffentlich wie Cookbook (kostenlose Actions); Keystore und Geheimnisse nur als Secrets

## O4 Lagerorte hierarchisch (Regal → Fach)?

- nein, flach wie Grocy, aber mit freier Sortierung; Inventur je Lagerort

## O5 Behälter als eigene Stammdaten (Glas 1 l = 345 g Tara)?

- Rückfrage dazu: Was passiert, wenn ich zwei Bestandssätze mit unterschiedlichem MHD in einem Vorratsbehälter mische? Hat dann jeder Bestandssatz das Tara des Behälters? Ist das so sinnvoll?
- Überlegung was Vorratsbehälter mit eigenem Tara für Konsequenzen hätte

## O6 Sprachnotizen: Audio, Text oder beides? 

- Rückfrage dazu: Wie zuverlässig ist die Texterkennung?
- Wenn Texterkennung zuverlässig, dann nur Text speichern

## O7 Fertig gekochtes Gericht als Bestand einlagern („2 Portionen Mung Dal im Kühlschrank“)? 

- Ja

## O8 Weitere Verwendung der Schlüssel (z. B. farbige Marken an Lebensmitteln)? 

- Ja

## O9 Weitere Barcode-Dienste neben Open Food Facts und opengtindb.org? 

- Wenn möglich, ja
- Plugin-Schnittstelle?

## O10 Mehrere Einkaufszettel gleichzeitig offen? 

- ja (z. B. Wocheneinkauf und Drogerie), einer ist Standard

## O11 Wochenbeginn

- Samstag (wie bisheriger Wochenplan), einstellbar