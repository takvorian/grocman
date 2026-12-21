# Prüfanleitung M0 – Weboberfläche

Praxistest für alles, was die automatischen Tests (Vitest mit jsdom) und der Durchlauf im ferngesteuerten Chrome
nicht zeigen können: echter Screenreader, Bedienung mit dem Finger, erzwungene Farben, Zwischenablage, Kopplung mit
der echten App. Jeder Schritt nennt das erwartete Ergebnis. Abweichungen mit Browser, Gerät und Schritt notieren.

## Vorbereitung

- Teststack starten (Repository-Wurzel, nach den drei Builds aus `CLAUDE.md`):
  `docker compose -f deploy/docker-compose.dev.yml up -d --build`; Weboberfläche `http://localhost:18080`, Anmeldung
  `admin` / `admin-dev`, danach der erzwungene Passwortwechsel.
- Einen zweiten Benutzer mit der Rolle „Haushalt“ anlegen (Einstellungen › Benutzer).
- Für Abschnitt 2 ein Tablet oder Telefon im selben Netz: `http://<Rechner-IP>:18080`.
- Für Abschnitt 1 unter Windows NVDA (kostenlos) mit Firefox oder Chrome; alternativ der Sprachausgabe-Assistent von
  Windows mit Edge.

## 1. Screenreader

1. Anmeldeseite öffnen, mit Tab durch die Felder. **Erwartet:** Jedes Feld wird mit seiner Beschriftung
   angesagt; „Angemeldet bleiben“ als Kontrollkästchen mit Zustand.
2. Mit falschem Passwort anmelden. **Erwartet:** Die Fehlermeldung wird von selbst vorgelesen, ohne dass der Fokus
   springt.
3. Erzwungener Passwortwechsel, leer absenden. **Erwartet:** Der Fokus steht im ersten Feld; angesagt werden
   Beschriftung, Hinweis zu den Passwortregeln (nur am Feld „Neues Passwort“) und die Fehlermeldung.
4. Nach der Anmeldung: Navigation mit Tab und Pfeiltasten. **Erwartet:** Die Hauptnavigation ist als Navigation mit
   Namen erkennbar, der aktuelle Eintrag als „aktuelle Seite“; „Zum Inhalt springen“ ist der erste Tab-Stopp.
5. Sprache in der Kopfzeile umschalten. **Erwartet:** Kein Neuladen; die Seite wird in der neuen Sprache
   vorgelesen (Stimme wechselt, wenn der Screenreader das unterstützt).
6. Einstellungen › Benutzer: Tabelle lesen. **Erwartet:** Spaltenköpfe werden zu jeder Zelle angesagt, die
   Sortierung einer Spalte als „aufsteigend/absteigend“; das Zeilenmenü nennt den Benutzer, zu dem es gehört.
7. Einen Benutzer löschen. **Erwartet:** Der Dialog wird mit Titel und Frage angesagt, der Fokus bleibt im Dialog,
   Escape schließt ihn, und der Fokus kehrt zum Zeilenmenü zurück.
8. Einstellungen › Texte: einen Text in der Tabelle bearbeiten, mit Enter speichern. **Erwartet:** „Gespeichert“
   wird angesagt; bei einem Text mit fehlendem Platzhalter die Fehlermeldung.
9. Einstellungen › Schlüssel: Reihenfolge der Schlüssel mit der Tastatur ändern (Griff fokussieren, Leertaste,
   Pfeiltasten, Leertaste). **Erwartet:** Aufnehmen, jede neue Position („…, Position 2 von 5.“) und Ablegen werden
   angesagt; Escape bricht ab und sagt das an.
10. Eine Fehlermeldung des Servers auslösen (Backend-Container kurz stoppen, dann speichern). **Erwartet:** Die
    Meldung im Hinweisbereich wird vorgelesen; sie ist mit Tab erreichbar und lässt sich schließen.

## 2. Bedienung mit dem Finger (Tablet, Telefon)

1. Anmelden, Navigation öffnen (bei schmaler Breite über die Menüschaltfläche). **Erwartet:** Alle Ziele sind
   bequem zu treffen (mindestens etwa 44 px), nichts liegt übereinander.
2. Listen (Benutzer, Texte) seitlich wischen. **Erwartet:** Die Tabelle rollt in ihrem Bereich, die erste Spalte
   bleibt stehen, die Seite selbst rollt nicht seitlich.
3. Schlüssel per Finger umsortieren (Griff halten und ziehen). **Erwartet:** Die Zeile folgt dem Finger, die Seite
   rollt dabei nicht mit; Loslassen außerhalb der Liste bricht ab.
4. Ein Farbfeld (Einstellungen › Schlüssel) und, wo vorhanden, ein Zeitfeld antippen. **Erwartet:** Die Eingabe ist mit der
   Bildschirmtastatur möglich, das Feld wird nicht von der Tastatur verdeckt.
5. Benutzermenü öffnen, während eine Meldung im Hinweisbereich steht. **Erwartet:** Alle Einträge des Menüs sind
   sichtbar und antippbar.
6. Gerät drehen (hoch und quer). **Erwartet:** Layout passt sich an, Eingaben bleiben erhalten.

## 3. Erzwungene Farben und Kontrast

1. Windows: Einstellungen › Barrierefreiheit › Kontrastdesigns, ein Design einschalten; die Weboberfläche neu laden.
   **Erwartet:** Text, Feldränder, Fokusrahmen, Symbole und der Zustand von Kontrollkästchen und Schaltern sind
   sichtbar; die aktive Registerkarte und der aktuelle Navigationseintrag sind erkennbar; nichts ist nur durch eine
   Farbe unterschieden.
2. Farbschema „Dunkel“ und „Hell“ im Benutzermenü durchschalten. **Erwartet:** Kein Text auf gleichfarbigem Grund,
   auch nicht in Meldungen, Abzeichen (aktiv/inaktiv) und im QR-Code-Dialog.
3. Browser-Zoom 200 % bei 1.280 px Breite. **Erwartet:** Kein abgeschnittener Text, keine waagerechte Bildlaufleiste
   außer in Tabellen.

## 4. Zwischenablage und Kopplung

1. Profil › Zugriffstoken › „Token erzeugen“, dann „Token kopieren“. **Erwartet:** Das Token steht in der Zwischenablage (in einen
   Editor einfügen); nach dem Schließen des Dialogs ist es nirgends mehr sichtbar.
2. Profil › „Anmeldung in der App“ › „QR-Code anzeigen“. **Erwartet:** QR-Code mit Ablaufzeit; mit der GrocMan-App gescannt, ist die App ohne
   Passworteingabe angemeldet (siehe `M0-App-Rahmen.md`), und im Profil steht das neue Token mit Gerätenamen.
3. Denselben QR-Code ein zweites Mal scannen. **Erwartet:** Die App meldet, dass der Code nicht mehr gilt.
4. Fünf Minuten warten, dann scannen. **Erwartet:** Abgelaufen; im Web bietet der Dialog einen neuen Code an.

## 5. Sperre nach Fehlversuchen

1. Fünfmal mit falschem Passwort anmelden. **Erwartet:** Sperrmeldung mit Wartezeit.
2. Die Wartezeit abwarten, mit richtigem Passwort anmelden. **Erwartet:** Anmeldung gelingt. (Der Ablauf der Sperre
   wurde nur in automatischen Tests mit gestellter Uhr geprüft.)

## 6. Download der App

1. Auf dem Telefon `http://<Rechner-IP>:18080/download/grocman.apk` öffnen. **Erwartet:** Download startet ohne
   Anmeldung; die Datei lässt sich installieren.
