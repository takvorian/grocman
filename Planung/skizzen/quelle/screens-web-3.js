// Web wireframes part 3: booking dialogs, journal, keys, settings, users, texts, Grocy import
const dlg = (t, h, f, w) => `<div class="modal" style="width:${w || 400}px;border:1px solid var(--line)"><header>${t}<span class="sp"></span><span class="mut">✕</span></header><div class="bd">${h}</div><footer>${f}</footer></div>`;
const entryPick = rows => tbl(['', 'Bestandssatz', '>Menge', 'MHD'], rows);
const radio = on => `<span class="box ${on ? 'on' : ''}" style="border-radius:50%">${on ? '●' : ''}</span>`;

scr('W19', 1300, 560, 'Dialoge Verbrauch, Verderb, Öffnen', `
<div class="row" style="padding:18px;gap:16px">
${dlg(ACT.consume + ' Verbrauch buchen', `
 ${inp('Lebensmittel (Suche oder Barcode)', '<b>Penne, Vollkorn</b> <span class="mut small">Bestand 1.250 g</span>')}
 <div class="row">${inp('Menge', '250', 90)}${sel('Einheit', 'g', 90)}<div class="f" style="flex:1"><label>Schnellwahl</label><div>${chip('125 g', 'o')} ${chip('250 g', 'acc')} ${chip('1 Packung', 'o')} ${chip('alles', 'o')}</div></div></div>
 <h3>Aus welchem Bestandssatz? (Vorschlag: geöffnet, dann frühestes MHD)</h3>
 ${entryPick([[radio(true), 'Küche Vorratsschrank · geöffnet', '250 g', '03/2028'], [radio(false), 'Regal 1 Fach 2 LU', '1.000 g', '06/2028']])}
 <div class="row mt">${sel('Buchungsschlüssel', chip('Kochen', 'ok'), 0)}${inp('Rezept (optional)', '–')}</div>${inp('Notiz', '')}
 <div class="small mut">Reicht ein Bestandssatz nicht, wird der Rest aus dem nächsten gebucht.</div>`,
 btn('Abbrechen') + btn('Verbrauch buchen', 'p'))}
${dlg(ACT.spoil + ' Verderb buchen', `
 ${inp('Lebensmittel (Suche oder Barcode)', '<b>Hähnchenbrust</b> <span class="mut small">Bestand 400 g</span>')}
 <h3>Bestandssatz</h3>
 ${entryPick([[radio(true), '❄ Kühlschrank · Verbrauchsdatum', '400 g', '<span class="bad">17.12.</span>']])}
 <div class="row mt">${inp('Menge', '400', 90)}${sel('Einheit', 'g', 90)}<div class="f" style="flex:1"><label>&nbsp;</label><div>${chk('gesamten Bestandssatz', true)}</div></div></div>
 <div class="f"><label>Buchungsschlüssel (Verderbgrund) – Pflicht</label><div>${chip('abgelaufen', 'bad')} ${chip('Schimmel', 'o')} ${chip('heruntergefallen', 'o')} ${chip('schmeckt nicht', 'o')} ${chip('Sonstiges', 'o')}</div></div>
 ${inp('Notiz', 'roch unangenehm')}
 <div class="note">Wert des Verderbs: 3,99 €. Verderb erscheint im Journal getrennt vom Verbrauch und in der Auswertung „Verderb je Monat“.</div>`,
 btn('Abbrechen') + btn('Verderb buchen', 'p'))}
${dlg(ACT.open + ' Öffnen', `
 ${inp('Lebensmittel (Suche oder Barcode)', '<b>Schmand</b> <span class="mut small">Bestand 400 g, 2 Becher</span>')}
 <h3>Bestandssatz</h3>
 ${entryPick([[radio(true), '❄ Kühlschrank', '200 g', '02.01.'], [radio(false), '❄ Kühlschrank', '200 g', '09.01.']])}
 <div class="row mt">${inp('Menge öffnen', '200', 110)}${sel('Einheit', 'g', 90)}<div class="f" style="flex:1"><label>&nbsp;</label><div class="small mut">Teilmenge trennt den Bestandssatz</div></div></div>
 <div class="row">${inp('neues MHD (min. von MHD und heute + 5 Tage)', '23.12.2026', 0, 'auto')}</div>
 <div>${chk('an den Verbrauchsort umlagern', true)}</div>
 <div class="row mt">${sel('Ziel-Lagerort', '❄ Kühlschrank <span class="mut small">(Verbrauchsort, unverändert)</span>')}</div>
 <div class="small mut">Vorgaben aus dem Lebensmittel: „Haltbarkeit nach dem Öffnen 5 Tage“, „beim Öffnen umlagern“.</div>`,
 btn('Abbrechen') + btn('Öffnen', 'p'))}
</div>`);

scr('W20', 1300, 720, 'Dialoge Umlagern, Trennen, Mischen, Zustand ändern', `
<div class="row wrap" style="padding:18px;gap:16px">
${dlg(ACT.move + ' Umlagern', `
 ${inp('Bestandssatz', '<b>Eier</b> · 6 Stück · Küche Vorratsschrank · MHD 07.01.')}
 <div class="row">${inp('Menge', '6', 90)}${sel('Einheit', 'Stück', 100)}${sel('Ziel-Lagerort', '❄ Kühlschrank')}</div>
 <div class="note mb">Ziel ist ein Kühl-Lagerort: „Kühlen ab 20.12.“ gilt damit als erledigt.</div>
 <div class="small mut">Gefrier-Lagerort als Ziel/Quelle: MHD wird nach „Haltbarkeit nach Einfrieren/Auftauen“ neu vorgeschlagen und ist änderbar. Teilmenge trennt den Bestandssatz.</div>`,
 btn('Abbrechen') + btn('Umlagern', 'p'), 610)}
${dlg(ACT.split + ' Trennen', `
 ${inp('Bestandssatz', '<b>Mung Dal</b> · 850 g · Regal 1 Fach 4 LU · MHD 31.12.2027')}
 ${tbl(['Teil', '>Menge', 'Lagerort', 'geöffnet', '>Tara'], [
   ['Rest (bleibt)', '<b>600 g</b>', 'Regal 1 Fach 4 LU', chk('', false), '–'],
   ['Neu 1', '~250 g', '~Küche Vorratsschrank', chk('', true), '~345 g'],
 ])}
 <div class="mt">${btn('＋ weiterer Teil', 's')} <span class="small mut">MHD, Preis je Einheit und Einkaufsdatum gehen auf alle Teile über.</span></div>`,
 btn('Abbrechen') + btn('Trennen', 'p'), 610)}
${dlg(ACT.merge + ' Mischen', `
 <div class="small mut mb">Bestandssätze desselben Lebensmittels und Zustands zusammenführen (z. B. zwei Packungen in ein Glas).</div>
 ${tbl(['', 'Bestandssatz', '>Menge', 'MHD', 'geöffnet'], [
   [chk('', true), 'Rote Linsen · Regal 1 Fach 4 LU', '410 g', '31.03.2027', 'ja'],
   [chk('', true), 'Rote Linsen · Regal 1 Fach 4 LU', '500 g', '31.10.2027', 'nein'],
   [chk('', false), 'Rote Linsen · Küche Vorratsschrank', '80 g', '31.03.2027', 'ja'],
 ])}
 <div class="row mt">${inp('Ergebnis', '<b>910 g</b>', 110)}${sel('Lagerort', 'Regal 1 Fach 4 LU')}${inp('MHD (frühestes)', '31.03.2027', 130, 'auto')}${inp('Tara', '345 g', 90)}</div>
 <div class="small mut">Ergebnis gilt als geöffnet, sobald ein Teil geöffnet ist. Preis: gewichteter Durchschnitt. Das MHD darf überschrieben werden.</div>`,
 btn('Abbrechen') + btn('Mischen', 'p'), 610)}
${dlg(ACT.state + ' Zustand ändern', `
 ${inp('Bestandssatz', '<b>Eier</b> · 4 Stück · ❄ Kühlschrank · MHD 28.12.')}
 <div class="f"><label>Aktion (für dieses Lebensmittel gepflegt)</label><div>${chip('🔥 Kochen → gekocht', 'acc')} ${chip('weitere Aktionen in den Stammdaten', 'o')}</div></div>
 <div class="row">${inp('Menge', '3', 90)}${sel('Einheit', 'Stück', 100)}${inp('Ergebnis-Menge (Faktor 1)', '3 Stück', 170, 'auto')}</div>
 <div class="row">${inp('neues MHD (heute + 14 Tage)', '01.01.2027', 190, 'auto')}${sel('Ziel-Lagerort', '❄ Kühlschrank', 0, 'auto')}</div>
 <div class="note">Ergebnis: neuer Bestandssatz „Ei, gekocht“ (3 Stück), der frische Bestandssatz sinkt auf 1 Stück. Journal: Buchungstyp „Zustandsänderung“ mit Aus- und Zugang.</div>`,
 btn('Abbrechen') + btn('Zustand ändern', 'p'), 610)}
</div>`);

scr('W21', 1280, 700, 'Bestandsjournal', web('jour', 'Journal', `
${head('Bestandsjournal', btn('⤓ CSV') + btn('▦ Spalten'))}
<div class="card mb"><div class="row e wrap">${inp('Zeitraum', '01.12.2026 – 18.12.2026', 200)}${inp('Lebensmittel', '<span class="mut">alle</span>', 180)}${sel('Lagerort', 'Alle', 150)}${sel('Benutzer', 'Alle', 120)}${sel('Quelle', 'Alle', 110)}${sel('Schlüssel', 'Alle', 130)}
 <div class="f">${chk('stornierte zeigen', true)}</div></div>
 <div class="row c"><span class="small mut">Buchungstyp:</span>${chip('Alle', 'acc')}${chip('Einkauf', 'o')}${chip('Verbrauch', 'o')}${chip('Verderb', 'o')}${chip('Öffnen', 'o')}${chip('Umlagern', 'o')}${chip('Trennen', 'o')}${chip('Mischen', 'o')}${chip('Zustandsänderung', 'o')}${chip('Inventur', 'o')}${chip('Storno', 'o')}</div></div>
${tbl(['Zeit', 'Buchungstyp', 'Schlüssel', 'Lebensmittel', '>Menge', 'Lagerort', 'Bezug', 'Benutzer', 'Quelle', ''], [
 ['18.12. 12:04', chip('Verbrauch'), chip('Kochen', 'ok'), '<b>Zwiebeln</b>', '−160 g', 'Speisekammer', 'Rezept Mung Dal · Schritt 1', 'andreas', 'App', ACT.undo],
 ['18.12. 12:02', chip('Öffnen'), '–', '<b>Schmand</b>', '200 g', '❄ Kühlschrank', 'MHD 02.01. → 23.12.', 'andreas', 'App', ACT.undo],
 ['18.12. 11:52', chip('Inventur', 'warn'), chip('Zählkorrektur', 'warn'), '<b>Mung Dal</b>', '−60 g', 'Regal 1 Fach 4 LU', 'Inventur Nr. 12', 'andreas', 'Web', ACT.undo],
 ['17.12. 19:20', chip('Zustandsänderung', 'acc'), chip('Kochen', 'ok'), '<b>Eier</b> → Ei, gekocht', '3 Stück', '❄ Kühlschrank', 'MHD 28.12. → 31.12.', 'andreas', 'Web', ACT.undo],
 ['17.12. 18:41', chip('Verderb', 'bad'), chip('Schimmel', 'bad'), '<b>Frischkäse</b>', '−90 g', '❄ Kühlschrank', 'Wert 0,62 €', 'andreas', 'App', ACT.undo],
 ['17.12. 18:40', chip('Umlagern', 'cool'), '–', '<b>Erbsen, TK</b>', '600 g', 'Kühlschrank → Gefriertruhe', '', 'andreas', 'App', ACT.undo],
 { cls: 'child', cells: ['<s>16.12. 20:11</s>', chip('Verbrauch'), chip('Snack'), '<s>Erdnussbutter</s>', '<s>−1 Glas</s>', 'Küche Vorratsschrank', 'storniert 16.12. 20:12', 'andreas', 'App', ''] },
 ['14.12. 17:30', chip('Einkauf', 'ok'), chip('Wocheneinkauf', 'ok'), '<b>Penne, Vollkorn</b>', '+500 g', 'Regal 1 Fach 2 LU', 'Einkaufszettel 12.12.', 'wochenplan', 'API', ACT.undo],
 ['14.12. 17:30', chip('Einkauf', 'ok'), chip('Wocheneinkauf', 'ok'), '<b>Eier</b>', '+10 Stück', 'Küche Vorratsschrank', 'Einkaufszettel 12.12.', 'wochenplan', 'API', ACT.undo],
 ['13.12. 09:15', chip('Mischen'), '–', '<b>Rote Linsen</b>', '910 g', 'Regal 1 Fach 4 LU', '2 Bestandssätze → 1', 'andreas', 'Web', ACT.undo],
])}
<div class="row c mt small mut"><span>312 Buchungen im Zeitraum · Verbrauch 14,2 kg · Verderb 0,4 kg (3,10 €)</span><span class="sp"></span><span>‹ 1 2 3 … 32 ›</span></div>
<div class="note mt">${ACT.undo} storniert eine Buchung über eine Gegenbuchung; das Journal selbst wird nie geändert oder gelöscht. Buchungen einer Aktion (z. B. Mischen, Rezeptschritt) hängen zusammen und werden gemeinsam storniert.</div>`));

scr('W22', 1280, 680, 'Schlüsselpflege', web('md-key', 'Stammdaten › Schlüssel', `
${head('Schlüssel', btn('＋ Schlüsselart', 'p'))}
<div class="row">
 <div style="width:480px">${tbl(['Schlüsselart', 'gilt für', '>Anzahl', 'Pflicht'], [
  ['<b>Einkaufsart</b>', chip('Einkauf', 'ok'), '4', chk('', false)],
  ['<b>Verbrauchsgrund</b>', chip('Verbrauch'), '5', chk('', false)],
  { cls: 'sel', cells: ['<b>Verderbgrund</b>', chip('Verderb', 'bad'), '5', chk('', true)] },
  ['<b>Inventurgrund</b>', chip('Inventur', 'warn'), '4', chk('', true)],
  ['<b>Umlagerungsgrund</b>', chip('Umlagern', 'cool') + ' ' + chip('Trennen') + ' ' + chip('Mischen'), '2', chk('', false)],
  ['<b>Zustandsgrund</b>', chip('Zustandsänderung', 'acc'), '2', chk('', false)],
  ['<b>Stornogrund</b>', chip('Storno'), '3', chk('', false)],
  ['<b>Kennzeichen</b>', '🏷 Lebensmittel', '3', '–'],
 ])}
 <div class="note mt">Je Buchungstyp gibt es höchstens eine Schlüsselart; eine Schlüsselart kann für mehrere Buchungstypen gelten. Schlüsselarten „für Lebensmittel“ liefern farbige Kennzeichen (z. B. Grundvorrat, Bio). Mitgelieferte Arten lassen sich umbenennen, aber nicht löschen.</div></div>
 <div class="col">${card('Schlüsselart „Verderbgrund“', `<div class="row">${inp('Bezeichnung', 'Verderbgrund')}${sel('Buchungstyp', 'Verderb', 170)}<div class="f"><label>&nbsp;</label><div>${chk('Schlüssel ist bei der Buchung Pflicht', true)}</div></div></div>
  ${tbl(['', 'Bezeichnung', 'Farbe', 'Vorschau', 'Standard', '>Buchungen', 'aktiv', ''], [
   ['<span class="drag">⋮⋮</span>', '~abgelaufen', '<span class="logo-s" style="background:#c0392b;width:18px;height:18px"></span> #C0392B', chip('abgelaufen', 'bad'), radio(true), '14', chk('', true), '✕'],
   ['<span class="drag">⋮⋮</span>', '~Schimmel', '<span class="logo-s" style="background:#6b8e23;width:18px;height:18px"></span> #6B8E23', '<span class="chip" style="background:#e5edd3;color:#44591a">Schimmel</span>', radio(false), '6', chk('', true), '✕'],
   ['<span class="drag">⋮⋮</span>', '~heruntergefallen', '<span class="logo-s" style="background:#d98200;width:18px;height:18px"></span> #D98200', chip('heruntergefallen', 'warn'), radio(false), '2', chk('', true), '✕'],
   ['<span class="drag">⋮⋮</span>', '~schmeckt nicht', '<span class="logo-s" style="background:#7a3e8e;width:18px;height:18px"></span> #7A3E8E', chip('schmeckt nicht', 'acc'), radio(false), '1', chk('', true), '✕'],
   ['<span class="drag">⋮⋮</span>', '~Sonstiges', '<span class="logo-s" style="background:#6b7280;width:18px;height:18px"></span> #6B7280', chip('Sonstiges'), radio(false), '3', chk('', true), '✕'],
  ])}
  <div class="row c mt">${btn('＋ Schlüssel', 's')}<span class="sp"></span><span class="small mut">Schlüssel mit Buchungen werden nur deaktiviert, nicht gelöscht.</span>${btn('Speichern', 'p')}</div>`)}</div>
</div>`));

scr('W23', 1280, 780, 'Einstellungen', web('set', 'Einstellungen', `
${head('Einstellungen', btn('Speichern', 'p'))}
${tabs(['Allgemein', 'Bestand & Haltbarkeit', 'Benachrichtigungen', 'Barcode-Suche', 'Benutzer & Rollen', 'Sprachen & Texte', 'Import', 'System'], 2)}
<div class="row">
 <div class="col">${card('E-Mail-Versand', `<div class="row">${inp('SMTP-Server', 'smtp.example.org')}${inp('Port', '587', 70)}${sel('Verschlüsselung', 'STARTTLS', 130)}</div>
  <div class="row">${inp('Benutzer', 'grocman@example.org')}${inp('Passwort', '•••••••••••• <span class="mut small">gespeichert</span>')}</div>
  <div class="row">${inp('Absender', 'GrocMan &lt;grocman@example.org&gt;')}<div class="f"><label>&nbsp;</label>${btn('Testmail senden')}</div></div>`)}
  <div class="mt">${card('Hinweise', tbl(['Ereignis', 'Web', 'E-Mail', 'App', 'Vorlauf'], [
   ['<b>Zu kühlen</b>, Bestand nicht in Kühlung', chk('', true), chk('', true), chk('', true), '~2 Tage'],
   ['<b>MHD</b> läuft ab', chk('', true), chk('', true), chk('', false), '~5 Tage'],
   ['<b>Verbrauchsdatum</b> läuft ab', chk('', true), chk('', true), chk('', true), '~2 Tage'],
   ['<b>Abgelaufen</b>', chk('', true), chk('', true), chk('', false), '–'],
   ['<b>Mindestbestand</b> unterschritten', chk('', true), chk('', false), chk('', false), '–'],
   ['<b>Offene Zutaten-Zuordnungen</b> nach Import', chk('', true), chk('', false), chk('', false), '–'],
  ]))}</div>
 </div>
 <div style="width:400px">${card('Zustellung', `<div class="row">${inp('Tägliche Sammelmail um', '07:00', 150)}${sel('Zeitzone', 'Europe/Berlin')}</div>
  <div>${chk('eine Sammelmail statt einzelner Mails', true)}</div><div class="mt">${chk('„Zu kühlen“ zusätzlich sofort melden', true)}</div>
  <h3 class="mt">Empfänger</h3>
  ${tbl(['Benutzer', 'E-Mail', 'erhält'], [['andreas', 'a…@example.org', chk('', true)], ['familie', 'f…@example.org', chk('', false)]])}
  <div class="note mt">Jeder Benutzer kann in seinem Profil einzelne Hinweise abbestellen. Die App holt Meldungen im Hintergrund ab (kein Cloud-Push-Dienst nötig).</div>`)}
  <div class="mt">${card('Vorschau Sammelmail', `<div class="small"><b>GrocMan: 1 × kühlen, 3 × läuft ab</b><br>❄ Eier (6 Stück, Küche Vorratsschrank) – kühlen ab 20.12.<br>⏳ Schmand (120 g) – MHD 19.12.<br>⏳ Spinat (250 g) – MHD 20.12. …</div>`)}</div>
 </div>
</div>`));

scr('W24', 1280, 660, 'Benutzer und Rollen', web('set', 'Einstellungen › Benutzer & Rollen', `
${head('Benutzer & Rollen', btn('＋ Rolle') + btn('＋ Benutzer', 'p'))}
<div class="row">
 <div class="col">${card('Benutzer', tbl(['Benutzername', 'E-Mail', 'Rollen', 'Spr.', 'zuletzt', 'aktiv', ''], [
   ['<b>andreas</b>', 'a…@example.org', chip('Administrator', 'acc'), 'DE', '18.12. 11:38', chk('', true), '✎'],
   ['<b>familie</b>', 'f…@example.org', chip('Haushalt'), 'DE', '17.12. 18:02', chk('', true), '✎'],
   ['<b>gast</b>', '–', chip('Nur lesen'), 'EN', '–', chk('', false), '✎'],
   ['<b>wochenplan</b> <span class="mut small">technisch</span>', '–', chip('API-Client'), '–', '14.12. 17:30', chk('', true), '✎'],
  ]))}
  <div class="mt">${card('Zugriffstoken von „wochenplan“', tbl(['Bezeichnung', 'erstellt', 'zuletzt benutzt', 'läuft ab', ''], [
   ['Claude Code PC', '01.12.2026', '14.12. 17:30', 'nie', btn('Widerrufen', 's d')], ['Android Pixel (andreas)', '02.12.2026', '18.12. 12:04', '02.12.2027', btn('Widerrufen', 's d')],
  ]) + `<div class="mt">${btn('＋ Token erzeugen', 's')} <span class="small mut">Das Token wird nur einmal angezeigt; gespeichert wird ein Hash.</span></div>`)}</div>
 </div>
 <div style="width:470px">${card('Rolle „Haushalt“', `${inp('Bezeichnung', 'Haushalt')}
  ${tbl(['Bereich', 'lesen', 'schreiben'], [
   ['Bestand buchen (Verbrauch, Verderb, Öffnen …)', chk('', true), chk('', true)],
   ['Einkaufszettel', chk('', true), chk('', true)], ['Inventur', chk('', true), chk('', true)],
   ['Rezepte', chk('', true), chk('', true)], ['Wochenplan & Kochen', chk('', true), chk('', true)],
   ['Stammdaten (Lebensmittel, Einheiten …)', chk('', true), chk('', false)],
   ['Schlüssel', chk('', true), chk('', false)], ['Journal', chk('', true), '–'], ['Buchungen stornieren', '–', chk('', true)],
   ['Einstellungen, Texte, Import', chk('', false), chk('', false)], ['Benutzer & Rollen', chk('', false), chk('', false)],
  ])}
  <div class="row mt"><span class="small mut col">Mitgeliefert: Administrator, Haushalt, Nur lesen, API-Client. „Administrator“ ist nicht änderbar.</span>${btn('Speichern', 'p')}</div>`)}</div>
</div>`));

scr('W25', 1280, 640, 'Sprachen und Texte', web('set', 'Einstellungen › Sprachen & Texte', `
${head('Sprachen & Texte', btn('⤓ Export') + btn('⤒ Import') + btn('＋ Sprache') + btn('Speichern', 'p'))}
<div class="card mb"><div class="row e">${inp('Suche in Schlüssel und Text', 'kühlen', 260)}${sel('Bereich', 'Alle', 150)}${sel('Oberfläche', 'Alle (Web, App, Server)', 190)}
 <div class="f" style="flex:1"><label>Sprachen</label><div>${chip('English (en) · Rückfall', 'acc')} ${chip('Deutsch (de) · Standard', 'acc')} ${chip('Français (fr) · 12 %', 'o')}</div></div>
 <div class="f">${chk('nur fehlende', false)}${chk('nur geänderte', false)}</div></div></div>
${tbl(['Textschlüssel', 'English (en)', 'Deutsch (de)', 'Status'], [
 ['<code>stock.chillFrom.label</code>', '~Chill from', '~Kühlen ab', chip('Standard')],
 ['<code>stock.status.toChill</code>', '~to be chilled', '!muss in die Kühlung', chip('geändert', 'warn') + ' ↶'],
 ['<code>notification.chill.subject</code>', '~GrocMan: {0} item(s) need chilling', '~GrocMan: {0} × kühlen', chip('Standard')],
 ['<code>notification.chill.line</code>', '~{0} ({1}, {2}) – chill from {3}', '~{0} ({1}, {2}) – kühlen ab {3}', chip('Standard')],
 ['<code>location.type.COOLING</code>', '~Cooling', '~Kühlung', chip('Standard')],
 ['<code>product.chill.mode.BEFORE_DUE</code>', '~days before best-before date', '~Tage vor MHD', chip('Standard')],
 ['<code>android.transfer.chilled.hint</code>', '~Chill reminder is done', '~<span class="bad">(fehlt – Rückfall auf Englisch)</span>', chip('fehlt', 'bad')],
])}
<div class="row c mt small mut"><span>7 von 1.284 Texten</span><span class="sp"></span><span>Platzhalter {0}, {1} … müssen in allen Sprachen vorkommen (wird beim Speichern geprüft)</span></div>
<div class="note mt">Alle Oberflächentexte liegen in der Datenbank. Updates ergänzen neue Schlüssel und aktualisieren unveränderte Standardtexte; geänderte Texte bleiben erhalten (↶ setzt auf den Standard zurück). Web und App laden die Texte beim Start und beim Sprachwechsel neu – ohne Neustart.</div>`));

scr('W26', 1280, 720, 'Import aus Grocy', web('set', 'Einstellungen › Import › Grocy', `
${head('Import aus Grocy')}
<div class="row c mb">${chip('1 Verbindung', 'ok')}<span class="mut">›</span>${chip('2 Vorschau', 'acc')}<span class="mut">›</span>${chip('3 Import')}<span class="mut">›</span>${chip('4 Protokoll')}</div>
<div class="row">
 <div style="width:380px">${card('Verbindung', `${inp('Grocy-Adresse', 'http://grocy.example.org:9283')}${inp('API-Schlüssel', '•••••••••••••••• <span class="ok small">✓ Grocy 4.x erreichbar</span>')}
  <div class="f"><label>Umfang</label><div>${chk('Stammdaten', true)}<br>${chk('Bestand (Bestandssätze)', true)}<br>${chk('Bestandsjournal', true)}<br>${chk('Einkaufszettel', true)}<br>${chk('Rezepte & Wochenplan', false)}<br>${chk('Produktbilder', true)}</div></div>
  <div class="f"><label>Bei erneutem Import</label><div>${radio(true)} vorhandene aktualisieren &nbsp; ${radio(false)} überspringen</div></div>
  <div class="note">Grocy wird nur gelesen. Jeder importierte Datensatz merkt sich seine Grocy-Nummer; ein zweiter Lauf legt nichts doppelt an.</div>`)}</div>
 <div class="col">${card('Vorschau', tbl(['Grocy', 'GrocMan', '>Datensätze', '>neu', '>ändern', 'Hinweise'], [
   ['products', 'Lebensmittel', '87', '87', '0', chip('ok', 'ok')],
   ['product_barcodes', 'Barcodes', '34', '34', '0', chip('ok', 'ok')],
   ['quantity_units', 'Mengeneinheiten', '13', '11', '2', '<span class="small">2 zugeordnet</span>'],
   ['quantity_unit_conversions', 'Umrechnungen', '41', '41', '0', chip('ok', 'ok')],
   ['locations', 'Lagerorte', '11', '11', '0', '<span class="small warn">Typ prüfen</span>'],
   ['shopping_locations', 'Einkaufsstätten', '5', '5', '0', '<span class="small">ohne Logo</span>'],
   ['product_groups', 'Produktgruppen', '12', '12', '0', chip('ok', 'ok')],
   ['stock', 'Bestandssätze', '132', '132', '0', chip('ok', 'ok')],
   ['stock_log', 'Journal', '1.906', '1.906', '0', '<span class="small">Typen neu</span>'],
   ['shopping_lists / shopping_list', 'Einkaufszettel', '1 / 9', '10', '0', chip('ok', 'ok')],
   ['chores, batteries, tasks, equipment', '–', '–', '–', '–', '<span class="small mut">entfällt</span>'],
  ]) + `<div class="small mut mt">Hinweise: Vorhandene Einheiten (g, Stück) werden zugeordnet statt doppelt angelegt. Grocy kennt den Lagerort-Typ „Kühlung“ nicht – er wird hier gewählt. Journal-Buchungstypen werden auf die GrocMan-Typen umgeschlüsselt.</div><div class="row c mt">${sel('Lagerort „Kühlschrank“ importieren als', '❄ Kühlung', 260)}<span class="sp"></span>${btn('Zurück')}${btn('Import starten', 'p')}</div>`)}</div>
</div>`));
