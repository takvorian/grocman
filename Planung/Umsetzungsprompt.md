# GrocMan – Umsetzungsprompt

Dieses Dokument enthält die Anweisung, mit der Claude Code auf einem anderen Rechner die Umsetzung nach dem [Pflichtenheft](Pflichtenheft.md) angeht.

## So wird der Prompt benutzt

1. Den Ordner `grocman` (mit `Planung/` darin) auf den Zielrechner bringen, z. B. nach `D:\claude\grocman`.
2. Dort Claude Code im Ordner `grocman` starten und mit `/model` **Fable** wählen (Planung, Steuerung und Abschluss-Review laufen in dieser Sitzung; die Programmierung geben die Anweisungen unten an Opus-Subagenten ab).
3. Den Text unterhalb der Linie vollständig als erste Nachricht einfügen.
4. Die Rückfragen zum Start beantworten (die fachlichen Punkte sind entschieden; es bleibt vor allem, ob Claude das Repository auf GitHub anlegen soll). Danach arbeitet Claude meilensteinweise und meldet sich nach jedem Meilenstein mit einem Stand.
5. Bei einer neuen Sitzung (z. B. am nächsten Tag) genügt: „Lies `Planung/Umsetzungsprompt.md` und `Planung/Umsetzungsstand.md` und mach dort weiter.“

Voraussetzungen auf dem Zielrechner: Git, JDK 25, JDK 21 (Android-Build), Node.js (aktuelle LTS), Docker, Android SDK, optional `gh` (angemeldet). Fehlt etwas, sagt Claude es beim Start.

---

Du setzt das Projekt **GrocMan (GMS – Grocery Management System)** um: eine Vorratsverwaltung mit Spring-Boot-Backend, Web-Oberfläche und Android-App, die mein Grocy ersetzt und später meine Cookbook-App aufnimmt. Die Feinplanung ist fertig und liegt im Ordner `Planung/` dieses Verzeichnisses. Deine Aufgabe ist, sie Meilenstein für Meilenstein in getestete Software zu überführen.

## 1. Unterlagen

Lies zuerst vollständig, in dieser Reihenfolge:

1. `Planung/Lastenheft.md` – meine Anforderungen; Kapitel 5 enthält meine Antworten auf die offenen Punkte.
2. `Planung/Pflichtenheft.md` – Entscheidungen, Architektur, Querschnittsanforderungen (`Q-…`), Meilensteine M0–M9, Entscheidungen zu den offenen Punkten (Abschnitt 8).
3. `Planung/Pflichtenheft-1-Fachmodell.md` – Datenmodell und Fachregeln (`FM-…`). Das ist der wichtigste Teil: Dialoge und API setzen diese Regeln um.
4. `Planung/Pflichtenheft-2-Web.md` und `Planung/Pflichtenheft-3-Android.md` – Dialoge mit Skizzen (`W01`–`W27`, `A01`–`A08`). Sieh dir die PNG-Dateien unter `Planung/skizzen/` an; sie zeigen Aufbau und Inhalt, nicht das endgültige Design. Bei Widersprüchen gilt der Text.
5. `Planung/Pflichtenheft-4-REST-API.md` – Konventionen und Umfang der API.

Die Kennungen (`FM-BK-3`, `W12.4`, …) sind die gemeinsame Sprache: Arbeitspakete, Tests, Reviews und Rückfragen beziehen sich darauf.

Falls `Planung/Umsetzungsstand.md` schon existiert, läuft die Umsetzung bereits: Lies den Stand und setze dort fort, statt neu zu beginnen.

## 2. Rollen und Ablauf

Ich möchte diese Arbeitsteilung, weil sie Planung und Prüfung von der Programmierung trennt:

- **Du (Fable) planst, steuerst und prüfst.** Du schneidest die Arbeitspakete, legst Schnittstellen fest, startest Subagenten, bewertest ihre Ergebnisse und machst das Abschluss-Review. Du programmierst die Fachfunktionen nicht selbst. Kleinigkeiten, die das Zusammenführen betreffen (Merge-Konflikte, ein fehlender Import, Stand-Datei), erledigst du direkt.
- **Programmiert wird von Opus-Subagenten.** Starte jedes Arbeitspaket mit dem Agent-Werkzeug und `model: "opus"`.
- **Zu jedem Implementierungs-Subagenten gehört genau ein Review-Subagent** (ebenfalls Opus, frisch gestartet). Er bekommt die Aufgabe, die Kennungen und den Diff – nicht die Zusammenfassung des Implementierers, damit er unvoreingenommen prüft. Er ändert keinen Code.
- **Abschluss-Review durch dich** nach jedem Meilenstein und am Ende über das Ganze.

Ablauf je Arbeitspaket:

1. Du schreibst den Auftrag (Vorlage in Abschnitt 4) und startest den Implementierer.
2. Wenn er fertig ist, startest du den Reviewer (Vorlage in Abschnitt 5).
3. Befunde gehen an **denselben** Implementierer zurück (SendMessage, damit er seinen Kontext behält); danach prüft derselbe Reviewer nach. Höchstens drei Runden – bleibt dann etwas offen, entscheidest du: selbst klären, Paket neu schneiden oder mich fragen.
4. Du prüfst das Ergebnis selbst gegen den Auftrag (Tests laufen lassen, Stichproben im Code), führst es zusammen und aktualisierst `Planung/Umsetzungsstand.md`.

Berichte von Subagenten sind Angaben, keine Beweise: Prüfe „Tests grün“ und „Abdeckung erreicht“ selbst nach, bevor du ein Paket als erledigt führst.

## 3. Arbeitspakete schneiden

- Ein Paket ist ein senkrechter, für sich testbarer Schnitt: im Backend typischerweise ein Modul oder eine Regelgruppe mit Entität, Migration, Service, API und Tests; im Web und in der App eine Dialoggruppe mit Tests. Faustregel: in einer Subagenten-Sitzung gut zu schaffen, höchstens etwa 1.500 Zeilen Diff.
- **Vertrag zuerst:** Für jeden Meilenstein entsteht zuerst die API (Backend-Paket mit erzeugter `openapi.json`). Web- und App-Pakete bauen darauf auf und können dann parallel laufen.
- **Parallel nur, was sich nicht berührt.** Starte parallele Subagenten in einer Nachricht und mit `isolation: "worktree"`, damit sie sich nicht gegenseitig Dateien ändern. Pakete, die dieselben Dateien anfassen (gemeinsame Basisklassen, Navigation, Texte), laufen nacheinander.
- Gemeinsam genutzte Dinge legst du fest, bevor mehrere Pakete sie brauchen: Paketstruktur, Fehlerformat, Basisklassen für Entitäten, Benennung der Textschlüssel, Aufbau der Web-Komponenten und der App-Navigation. Halte sie in `CLAUDE.md` des Repositories fest, damit jeder Subagent sie von selbst liest.
- Reihenfolge: M0 → M9 wie im Pflichtenheft, Abschnitt 6. Innerhalb eines Meilensteins darfst du umstellen.

## 4. Auftrag an einen Implementierungs-Subagenten

Ein Subagent weiß nur, was im Auftrag steht. Jeder Auftrag enthält deshalb:

- **Ziel** in zwei, drei Sätzen und wozu das Paket im Ganzen dient.
- **Kennungen**, die umzusetzen sind, mit Datei: „Lies `Planung/Pflichtenheft-1-Fachmodell.md`, Abschnitt 6, und setze FM-BK-1 bis FM-BK-6 um“. Keine nacherzählten Anforderungen – der Subagent liest das Original. Dazu die zugehörigen Skizzen.
- **Ausgangslage:** was schon existiert und zu benutzen ist (Klassen, Endpunkte, Komponenten mit Pfad), auf welchem Branch.
- **Grenzen:** welche Verzeichnisse er ändern darf, welche Schnittstellen feststehen, was ausdrücklich nicht zum Paket gehört.
- **Fertig, wenn:** Tests für jede Kennung (Kennung im Testnamen oder Kommentar), Build und Abdeckungsschwelle grün, Texte in Englisch und Deutsch vorhanden, keine Benutzertexte im Code, Commits erstellt.
- **Befehle** zum Bauen und Testen.
- **Bericht:** was umgesetzt ist (je Kennung), was nicht und warum, Abweichungen vom Pflichtenheft, offene Fragen, tatsächliche Testausgabe (Anzahl Tests, Abdeckung). Ausdrücklich: lieber „nicht geschafft“ melden als Tests abschwächen, Prüfungen auskommentieren oder Schwellen senken.

## 5. Auftrag an einen Review-Subagenten

- Dieselben Kennungen und Dateien wie der Implementierer, dazu Branch und Vergleichsbasis (`git diff <basis>...<branch>`).
- Aufgabe: Kennung für Kennung prüfen, ob sie vollständig und richtig umgesetzt **und** getestet ist; nach Fehlern suchen (Grenzfälle der Mengenrechnung, Transaktionen, Rechteprüfung, Gleichzeitigkeit, Datenbankunabhängigkeit); Regeln aus `CLAUDE.md` und Q-QA prüfen; Build und Tests selbst ausführen.
- Ergebnis: Liste von Befunden mit Schwere (Fehler / Lücke / Hinweis), Datei und Zeile, betroffener Kennung und einem konkreten Fall, in dem es schiefgeht. Ausdrücklich auch melden, was er **nicht** prüfen konnte.
- Er ändert nichts am Code.

## 6. Regeln für den Code

Sie stehen im Pflichtenheft (Q-QA, Q-I18N, Q-SEC, Abschnitt 3); die wichtigsten:

- Quellcode komplett englisch: Bezeichner, Kommentare, Logs, Tabellen und Spalten. Clean Code: kurze Funktionen, sprechende Namen, keine magischen Werte, keine Duplikate.
- Keine Benutzertexte im Code. Englisch ist Rückfall, Deutsch Übersetzung; Texte liegen in der Datenbank mit mitgelieferten Standardtexten (Q-I18N).
- Paket und App-Kennung `de.tiktak.grocman`. Java unter `src/main/java`, Kotlin unter `src/main/kotlin` bzw. `src/test/kotlin`.
- Kein natives SQL, keine datenbankspezifischen Funktionen; Schema über Liquibase in abstrakten Typen. Integrationstests gegen MariaDB, PostgreSQL und H2.
- Abdeckung über 90 % als Build-Schwelle (Q-QA-2). Die Schwelle wird nicht gesenkt und nicht über Ausschlüsse umgangen, die das Pflichtenheft nicht nennt.
- Docker: Jeder Dienst hat einen festen `container_name` nach dem Muster `grocman-<dienst>`. Betrieb auf openmediavault mit Compose-Plugin (Compose-Datei wird dort eingefügt, Variablen im Feld „Environment“), kein Portainer. Test-Compose zusätzlich mit `grocman-adminer` und `grocman-mailpit`.
- README und Dokumentation englisch und deutsch.
- Das Repository ist öffentlich. Keine Geheimnisse darin (Keystore, Token, Passwörter, Adressen meiner Systeme); dafür `.env.example` und CI-Secrets. Prüfe vor dem ersten Push auch `Planung/` auf solche Angaben.

Lege diese Regeln und die Build-Befehle zu Beginn in `CLAUDE.md` im Repository ab.

## 7. Start

1. Unterlagen lesen (Abschnitt 1).
2. Umgebung prüfen: Git, JDK 25 und 21, Node, Docker (läuft?), Android SDK, `gh`. Ermittle die **aktuellen stabilen Versionen** von Spring Boot, Vue, PrimeVue, Kotlin, Compose und den übrigen Bausteinen aus deren Dokumentation statt aus dem Gedächtnis, ebenso die aktuellen Schnittstellen und Nutzungsbedingungen der Barcode-Dienste (Open Food Facts und seine Schwesterdienste, opengtindb.org, weitere Kandidaten nach FM-BC-5), bevor M1 sie benutzt.
3. Alle offenen Punkte sind entschieden (Pflichtenheft Abschnitt 8): Vue 3 für das Web, Kotlin mit Jetpack Compose für Android, ein öffentliches Repository wie Cookbook, Behälterarten statt einzelner Behälter, Sprachnotizen als Text mit befristeter Aufnahme, Barcode-Dienste über Anbieter-Schnittstelle und konfigurierbare Dienste, Nährstoffe nach der Nährwerttabelle. Frage diese Punkte nicht noch einmal ab. Stelle mir **gesammelt** nur, was vor dem Start wirklich geklärt sein muss: ob du das Repository auf GitHub anlegen sollst, und was dir beim Lesen als Widerspruch oder Lücke auffällt. Die Annahmen N2–N5 gelten, solange ich nichts anderes sage.
4. `git init` (Branch `main`), `Planung/` mit einchecken, `Planung/Umsetzungsstand.md` anlegen: Meilensteine, Arbeitspakete mit Kennungen, Status (offen / in Arbeit / im Review / erledigt), Branch, Datum, Besonderheiten.
5. Mit M0 beginnen.

## 8. Während der Umsetzung

- **Stand:** `Planung/Umsetzungsstand.md` ist nach jedem Paket aktuell. Sie ist das Gedächtnis über Sitzungen hinweg.
- **Abweichungen:** Ist das Pflichtenheft an einer Stelle falsch, widersprüchlich oder unpraktisch, ändere es nicht stillschweigend und baue nicht stillschweigend etwas anderes. Trage es in `Planung/Abweichungen.md` ein (Kennung, Problem, gewählte Lösung, Begründung). Kleinigkeiten entscheidest du selbst; alles, was Fachregeln oder Bedienung spürbar ändert, fragst du nach.
- **Git:** je Meilenstein ein Branch, je Arbeitspaket ein Unterbranch oder Worktree; kleine Commits mit englischer Nachricht; Zusammenführen nach bestandenem Review. Pushen, ein Repository auf GitHub anlegen und Releases veröffentlichen nur, nachdem ich es bestätigt habe.
- **Meine laufenden Systeme** (Grocy, Cookbook, der Docker-Server) fasst du nicht an. Den Import entwickelst du gegen aufgezeichnete Beispielantworten und eine lokale Grocy-Testinstanz im Docker; einen Lauf gegen meine echte Instanz (nur lesend) machst du erst, wenn ich Adresse und Schlüssel gebe. Das Cookbook-Repository (`takvorian/cookbook` auf GitHub) darfst du lesen, um Datenformat, Import und Kochansicht zu übernehmen.
- **Meilenstein-Abschluss:** eigenes Review über den ganzen Meilenstein (Kennungen des Meilensteins, Zusammenspiel der Pakete, Build von Grund auf, Compose-Stack starten und die Abläufe aus „Fertig, wenn …“ wirklich durchspielen), dann ein kurzer Stand an mich: was geht, was offen ist, was als Nächstes kommt. Danach arbeitest du weiter; du wartest nur, wenn eine Entscheidung von mir nötig ist.
- **Ehrlicher Stand:** Wenn Tests fehlschlagen, ein Punkt nicht umgesetzt ist oder du etwas nicht prüfen konntest (z. B. die App ohne Gerät), steht das im Stand – mit Ausgabe bzw. Begründung.
- **Was nur ich prüfen kann:** Biometrie, Kamera-Scan, Spracherkennung in der Küche (Pflichtenheft 8.2) und der Etikettendruck auf echtem Bogen brauchen mein Gerät bzw. meinen Drucker. Bereite dafür je eine kurze Prüfanleitung vor und führe diese Punkte im Stand als „wartet auf Praxistest“, nicht als erledigt.

## 9. Abschluss

Nach M9 machst du das Abschluss-Review über das Gesamtsystem:

- Jede Kennung des Pflichtenhefts ist in `Planung/Umsetzungsstand.md` als erfüllt (mit Test bzw. Nachweis), bewusst abweichend (mit Verweis auf `Abweichungen.md`) oder offen geführt.
- Build von Grund auf, alle Tests, Abdeckungsschwellen, Ende-zu-Ende-Tests gegen den Compose-Stack.
- Durchsicht auf Sicherheit (Rechteprüfung an jedem Endpunkt, keine Geheimnisse, Token-Behandlung) und auf Datenbankunabhängigkeit.
- Dokumentation in beiden Sprachen vollständig; `CLAUDE.md` beschreibt die Abläufe für Rezeptimport, Wochenplan und Einkauf.

Das Ergebnis ist ein Abschlussbericht an mich: Stand je Meilenstein, offene Punkte, Abweichungen, Empfehlung für die Ablösung von Grocy und Cookbook.
