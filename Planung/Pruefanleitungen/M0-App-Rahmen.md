# Prüfanleitung M0 – App-Rahmen (M0-A1)

Praxistest auf echten Geräten für alles, was die automatischen Tests (Robolectric, Fakes) nicht zeigen können.
Jeder Schritt nennt das erwartete Ergebnis. Abweichungen mit Gerät, Android-Version und Schritt notieren.

## Geräte und Vorbereitung

- **Gerät A:** Android 9 oder 10 (API 28/29), falls verfügbar – dort gibt es keine Displaysperre als Ausweichweg im
  Entsperrdialog.
- **Gerät B:** Android 13 oder neuer.
- Auf beiden Geräten eine Displaysperre (PIN oder Muster) und einen Fingerabdruck (oder Gesicht) einrichten.
- Backend im Heimnetz erreichbar, z. B. Teststack `http://<Rechner-IP>:18080`; für die https-Schritte ein Server
  unter `https://grocman.example.org` mit einem Zertifikat einer eigenen Zertifizierungsstelle.
- Debug-APK bauen (`./gradlew assembleDebug` in `android/`) und installieren:
  `adb install -r android/app/build/outputs/apk/debug/app-debug.apk` oder die Datei aufs Gerät kopieren und
  „Unbekannte Apps installieren“ erlauben.
  **Erwartet:** Die App „GrocMan“ erscheint im Launcher.

## 1. Erstanmeldung

1. App öffnen. **Erwartet:** Anmeldebildschirm in der Systemsprache (Deutsch oder Englisch, sonst Englisch).
2. Adresse `http://<Rechner-IP>:18080` eingeben. **Erwartet:** Hinweis, dass die Verbindung nicht verschlüsselt ist.
3. Adresse `https:/grocman.example.org` (ein Schrägstrich) eingeben und anmelden. **Erwartet:** Meldung „Adresse
   ungültig“, kein Verbindungsversuch.
4. Falsches Passwort. **Erwartet:** Meldung verrät nicht, ob Name oder Passwort falsch war.
5. Fünfmal falsch. **Erwartet:** Sperrmeldung mit Wartezeit in Minuten.
6. Mit `admin` anmelden (Teststack: Passwort `admin-dev`; Backend mit Profil `dev`: `development`). **Erwartet:** Zuerst der Passwortwechsel, danach geht es
   weiter; im Web-Profil steht ein Token mit Hersteller und Modell des Geräts.

## 2. Biometrie-Angebot

1. Nach der Anmeldung. **Erwartet:** Angebot „Mit Fingerabdruck oder Gesicht entsperren“; „Einschalten“ öffnet den
   Systemdialog, nach Bestätigung der Startbildschirm.
2. Auf einem Gerät ohne eingerichtete Biometrie anmelden. **Erwartet:** Kein Angebot; in den Einstellungen ist der
   Schalter gesperrt, mit Hinweis.

## 3. Entsperren beim Start

1. App aus der Übersicht wegwischen und neu öffnen. **Erwartet:** Sperrbildschirm und sofort der Systemdialog;
   **kein Inhalt der App blitzt vorher auf**.
2. Dialog abbrechen. **Erwartet:** Sperrbildschirm mit Hinweis; „Entsperren“ öffnet den Dialog erneut.
3. Gerät B (Android 11+): im Dialog „PIN verwenden“ / Muster wählen. **Erwartet:** Entsperren mit der Displaysperre
   klappt.
4. Gerät B, „Sperren nach“ auf **Sofort**: App in den Hintergrund und zurück, im Dialog „PIN verwenden“ wählen und
   die PIN eingeben. **Erwartet:** Die App ist entsperrt und sperrt nicht sofort wieder, obwohl der PIN-Bildschirm sie
   kurz in den Hintergrund geschickt hat.
5. Gerät A (Android 8–10): **Erwartet:** Der Dialog bietet keine PIN an, sondern „Mit Passwort anmelden“; der
   Untertitel nennt nur Fingerabdruck oder Gesicht.
6. Mehrmals einen falschen Finger auflegen, bis der Sensor gesperrt ist. **Erwartet:** Eigene Meldung „Zu viele
   Versuche …“ (vorübergehend), nach weiteren Fehlversuchen die Meldung zur dauerhaften Sperre; die App bleibt gesperrt
   und stürzt nicht ab; „Stattdessen mit Passwort anmelden“ funktioniert.

## 4. Sperrzeiten im Hintergrund (in Echtzeit)

1. Einstellungen → „Sperren nach“ 1 Minute. App 30 Sekunden in den Hintergrund. **Erwartet:** Kein Dialog bei Rückkehr.
2. Mehr als 1 Minute im Hintergrund. **Erwartet:** Sperrbildschirm bei Rückkehr, **kein Aufblitzen des Inhalts**.
3. „Sofort“: kurz in den Hintergrund. **Erwartet:** Jedes Mal Sperrbildschirm.
4. 5 Minuten (Standard) und 15 Minuten ebenso prüfen, einmal mit ausgeschaltetem Bildschirm (Tiefschlaf).
   **Erwartet:** Gesperrt nach Ablauf, nicht vorher.
5. Eine Eingabe auf einer Unterseite machen (z. B. Einstellungen offen lassen), sperren lassen, entsperren.
   **Erwartet:** Dieselbe Seite mit derselben Eingabe.
6. Gesperrt, mit Hardware-Tastatur (Bluetooth oder USB): mehrmals Tab drücken. **Erwartet:** Der Fokus wandert nur
   zwischen den Schaltflächen des Sperrbildschirms, nie in die (verdeckte) App; TalkBack liest keinen App-Inhalt vor.

## 5. Dialog und Drehen

1. Einstellungen → „Abmelden“ antippen, die Rückfrage offen lassen, App länger als die Sperrzeit in den Hintergrund,
   zurückkehren. **Erwartet:** Nur der Sperrbildschirm, keine Rückfrage darüber, nichts davon bedienbar. Nach dem
   Entsperren erscheinen die Einstellungen mit der Rückfrage wieder; abgemeldet wurde nicht.
2. Gesperrt die Zurück-Taste bzw. Zurück-Geste. **Erwartet:** Die App geht in den Hintergrund; nach dem Entsperren
   ist dieselbe Seite offen wie vorher.
3. Dasselbe auf einem Gerät mit **Android 8, 9 oder 10** (dort beendet Zurück sonst die Aktivität). **Erwartet:**
   Ebenso: die App geht in den Hintergrund, beim Zurückkehren Sperrbildschirm, nach dem Entsperren dieselbe Seite mit
   derselben Eingabe; die App startet nicht neu auf „Start“.
4. Link (in M0 noch ohne Wirkung; die volle Prüfung kommt mit der ersten Funktion mit Link, z. B. Etikett scannen):
   `adb shell am start -a android.intent.action.VIEW -d grocman:p:1 -n de.tiktak.grocman/.MainActivity`, einmal
   angemeldet, einmal gesperrt, einmal abgemeldet. **Erwartet heute:** Es öffnet sich keine andere Seite, die App
   zeigt „Start“ (bzw. Sperr- oder Anmeldebildschirm), kein Absturz; nach dem Abmelden und erneuten Anmelden öffnet
   sich nichts nachträglich. **Später:** Gesperrt öffnet sich die Seite erst nach dem Entsperren, abgemeldet wird der
   Link verworfen.

5. Sperrdialog offen, Gerät drehen. **Erwartet:** Dialog bleibt oder erscheint neu, keine doppelte Anfrage, kein
   Absturz.
6. Sperrdialog offen, App in den Hintergrund und zurück. **Erwartet:** Weiterhin gesperrt, Dialog erneut möglich.

## 6. Schlüssel ungültig

1. Neuen Fingerabdruck in den Android-Einstellungen anlegen, App öffnen. **Erwartet:** Meldung „Schlüssel ungültig“,
   Anmeldung mit Passwort; nach der neuen Anmeldung ist im Web-Profil das alte Token widerrufen.
2. Alle Fingerabdrücke entfernen. **Erwartet:** Ebenso Anmeldung mit Passwort (oder Meldung „kein Fingerabdruck mehr
   eingerichtet“), kein Absturz, keine Schleife.
3. Displaysperre ganz entfernen. **Erwartet:** Ebenso; danach kein Biometrie-Angebot mehr.

## 7. Sprache

1. Einstellungen → Sprache Deutsch / English. **Erwartet:** Alle Texte wechseln sofort, ohne Neustart; die
   Systemsprache bleibt; im Web-Profil ist die Sprache gespeichert.
2. Auf dem Anmeldebildschirm umschalten. **Erwartet:** Ebenso sofort.
3. Einen Text im Web ändern, App sperren und entsperren. **Erwartet:** Der geänderte Text erscheint.

## 8. Darstellung

1. Einstellungen → Farbschema Dunkel / Hell / System; bei „System“ den Dunkelmodus umschalten. **Erwartet:** Die App
   folgt.
2. Querformat. **Erwartet:** Navigation als Leiste links, Titelleiste oben, alles bedienbar; Eingaben bleiben beim
   Drehen erhalten.
3. Schriftgröße 200 % (Android-Einstellungen). **Erwartet:** Nichts abgeschnitten oder überlappt, alles erreichbar.
4. TalkBack einschalten. **Erwartet:** Jede Schaltfläche und jedes Symbol wird mit Namen vorgelesen; Navigation ist
   möglich.

## 9. Abmelden und Token

1. Einstellungen → Abmelden → bestätigen. **Erwartet:** Anmeldebildschirm mit „abgemeldet“; im Web-Profil ist das
   Token weg.
2. Mit ausgeschaltetem WLAN abmelden. **Erwartet:** Meldung mit Tokenname; nach der nächsten Anmeldung desselben
   Benutzers am selben Server ist das Token widerrufen. Die App merkt sich höchstens die 20 neuesten solcher Tokens;
   ältere bleiben auf dem Server gültig, bis sie im Web unter „Tokens“ widerrufen werden.
3. Im Web das Token des Geräts widerrufen, in der App z. B. die Sprache ändern. **Erwartet:** Zurück zur Anmeldung
   mit „Sitzung beendet“.
4. Auf einer Unterseite etwas eingeben (z. B. Einstellungen offen), abmelden, mit einem **anderen Benutzer**
   anmelden. **Erwartet:** Startseite mit dem Namen des neuen Benutzers; nichts aus der vorigen Sitzung erscheint
   (keine Unterseite, keine Eingabe, keine Meldung, keine Rechte des vorigen Benutzers in der Navigation).

## 10. Prozessende

1. Mit Entwickleroptionen „Aktivitäten nicht speichern“ oder `adb shell am kill de.tiktak.grocman` (App im
   Hintergrund) den Prozess beenden, App wieder öffnen. **Erwartet:** Gesperrt (bei eingeschaltetem Entsperren) bzw.
   angemeldet; kein Absturz, kein Datenverlust der Einstellungen.

## 11. http und https am Heimserver

1. `http://<Rechner-IP>:18080`. **Erwartet:** Anmeldung klappt, Hinweis „nicht verschlüsselt“.
2. `https://grocman.example.org` mit Zertifikat einer eigenen Zertifizierungsstelle, deren Zertifikat **nicht**
   installiert ist. **Erwartet:** Verständliche Fehlermeldung, keine Anmeldung.
3. Dasselbe CA-Zertifikat unter Android-Einstellungen → Sicherheit → „Zertifikat installieren“ (CA) installieren.
   **Erwartet:** Anmeldung klappt ohne Hinweis.
4. Einen Server (oder Proxy), der `https://…` auf `http://…` umleitet. **Erwartet:** Die App folgt der Umleitung
   nicht; die Anmeldung schlägt mit einer Fehlermeldung (mit Statuscode 301/302/307/308) fehl, Passwort und Token
   gehen nicht unverschlüsselt hinaus.

## 12. Sicherung und Gerätewechsel

1. Android-Sicherung bzw. Gerätewechsel (Daten übertragen) auf ein zweites Gerät. **Erwartet:** Die App startet dort
   ohne Sitzung (Anmeldebildschirm); es wird kein Token übertragen (Sicherung ist abgeschaltet).

## Ergebnis

| Schritt | Gerät A (Android 9/10) | Gerät B (Android 13+) | Bemerkung |
|---|---|---|---|
| 1–12 | | | |
