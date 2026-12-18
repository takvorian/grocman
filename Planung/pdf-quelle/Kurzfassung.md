# Kurzfassung

**Worum es geht.** GrocMan (GMS – Grocery Management System) ersetzt Grocy als Vorratsverwaltung des Haushalts und nimmt mittelfristig die Cookbook-App (Rezepte, Wochenplan, Kochen) in sich auf. Dieses Dokument fasst die gesamte Planung zusammen: Pflichtenheft mit allen Dialogskizzen, die Anweisung für die Umsetzung und im Anhang das Lastenheft.

**Was entsteht.**

- **Backend:** Spring Boot (aktuelle Version), Java 25, MariaDB als Standard, datenbankunabhängig über Hibernate und Liquibase, REST-API als einzige Schnittstelle.
- **Web-Oberfläche** mit vollem Funktionsumfang: Stammdaten, Bestand, Buchungen, Einkauf, Inventur, Rezepte, Wochenplan, Kochen, Journal, Etikettendruck, Einstellungen (27 Dialogskizzen).
- **Android-App** für Küche, Vorratsregal und Markt: Entsperren mit Biometrie, Scan von Barcode und QR-Etikett in jedem Lebensmittelfeld, Lebensmittel anlegen, Kochen mit Timern, Öffnen/Umlagern, Verbrauch/Verderb, Inventur mit Tara, Einkauf (8 Skizzen).

**Die wichtigsten Entscheidungen** (Begründung in Teil 0, Abschnitt 2 und 8):

- Web: **Vue 3 mit TypeScript**. Thymeleaf und Vaadin scheiden aus, weil die Oberfläche dann nicht über die REST-API arbeitet.
- Android: **nativ mit Kotlin und Jetpack Compose** – wegen Timern im Hintergrund, Scan, Biometrie, Spracherkennung und der Wiederverwendung aus der Cookbook-App.
- Ein öffentliches Repository, ein Docker-Image, feste Containernamen (`grocman-app`, `grocman-db`, im Test zusätzlich `grocman-adminer` und `grocman-mailpit`).
- Zustände wie „gekocht“ hängen am Bestandssatz, nicht an einem eigenen Lebensmittel.
- Gekochte Gerichte werden als Bestand eingelagert; Schlüssel dienen auch als farbige Kennzeichen an Lebensmitteln; mehrere Einkaufszettel, einer ist Standard; Wochenbeginn Samstag.
- Buchungen werden nie geändert; Korrektur nur durch Storno.
- Oberflächentexte liegen in der Datenbank, Sprachwechsel ohne Neuladen.
- Testabdeckung über 90 % als Schwelle im Build.

**Neu in dieser Fassung** (Lastenheft vom 18.12.2026 mit Kapitel 5): QR-Code je Lebensmittel mit Sammeldruck auf Etikettenbögen und Kurztext · alle Angaben der Nährwerttabelle statt nur des Brennwerts · Biometrie und QR-Scan in der App · Antworten auf die offenen Punkte O1–O11.

**Was GrocMan besser macht als Grocy.** Barcode-spezifische Packungsgrößen · Zustände mit eigener Haltbarkeit · „Zu kühlen ab“ mit Hinweis und E-Mail · Lagerort-Typ „Kühlung“ für die Resteverwertung · Massenpflege in einer Tabelle · Einkaufszettel je Einkaufsstätte mit eigener Gruppenreihenfolge und Prüfliste · Kochen Schritt für Schritt mit Abbuchung, Timern und Notizen · Trennen, Mischen und Zustandsänderung als Buchungen.

**Meilensteine.** M0 Fundament · M1 Stammdaten · M2 Bestand · M3 Grocy-Import · M4 Inventur · M5 Einkauf · M6 Rezepte · M7 Wochenplan und Kochen · M8 App-Rest · M9 Abschluss. Nach M3 ersetzt GrocMan Grocy bereits im Kern.

**Umsetzung.** Auf einem anderen Rechner mit Claude Code: Fable plant, steuert und prüft; Opus-Subagenten programmieren; zu jedem Implementierer gehört ein Review-Subagent; Abschluss-Review durch Fable (siehe „Umsetzungsprompt“).

**Entschieden nach Rückfrage** (Teil 0, Abschnitt 8; bestätigt am 18.12.2026):

- **O5 Vorratsbehälter:** Behälterarten mit Leergewicht als Stammdaten; einzelne Behälter werden nicht geführt. Ein Behälter ist ein Bestandssatz – wer zusammenschüttet, bucht „Mischen“ und hat danach einen Satz mit einer Tara.
- **O6 Sprachnotizen:** Gespeichert wird Text. Weil die Erkennung in der Küche nicht fehlerfrei ist, bleibt die Aufnahme als befristete Sicherung, bis der Text geprüft ist.
- **O9 Barcode-Dienste:** vier Dienste mitgeliefert, weitere als frei konfigurierbare JSON-Dienste in den Einstellungen; keine nachladbaren Programm-Plugins.

- **Nährstoffe:** die Angaben der Nährwerttabelle, keine Vitamine und Mineralstoffe.

Damit ist kein Punkt mehr offen, der den Start der Umsetzung aufhält. Vier Annahmen (N2–N5) gelten, solange ihnen nicht widersprochen wird.

**Aufbau dieses Dokuments.** Teil 0 Überblick, Entscheidungen, Architektur, Meilensteine · Teil 1 Fachmodell und Fachregeln · Teil 2 Web-Dialoge · Teil 3 Android-App · Teil 4 REST-API · Umsetzungsprompt · Anhang Lastenheft.
