// Android wireframes: several phone frames per image
const tileA = (e, t, sub) => `<div style="flex:1;background:#fff;border:1px solid var(--line);border-radius:12px;padding:10px 4px;text-align:center"><div style="font-size:26px">${e}</div><div class="b small">${t}</div>${sub ? `<div class="small mut">${sub}</div>` : ''}</div>`;
const pin = (l, v, c) => `<div class="f"><label>${l}</label><div class="in ${c || ''}" style="min-height:34px;font-size:14px">${v || '&nbsp;'}</div></div>`;
const qty = (v, u) => `<div class="row c" style="justify-content:center;gap:14px;margin:6px 0">${ico('−', 'big')}<div class="big">${v} <span style="font-size:15px">${u}</span></div>${ico('＋', 'big')}</div>`;
const pact = (...a) => `<div class="row" style="gap:6px;justify-content:center">${a.map(x => ico(ACT[x], 'big')).join('')}</div>`;
const wiz = n => `<div class="dots">${[1, 2, 3, 4].map(i => i === n ? '<b>●</b>' : '●').join('')}</div>`;

scr('A01', 1302, 690, 'App: Anmeldung, Entsperren, Start, Scan', phones(
 phone('Erststart: Server und Anmeldung', 'GrocMan', `
  <div class="ctr" style="margin:14px 0"><img src="../logo.svg" width="78"></div>
  ${pin('Server-Adresse', 'https://grocman.example.org')}${pin('Benutzername', 'andreas')}${pin('Passwort', '••••••••')}
  <div class="row c mb"><span class="small mut col">Sprache</span><span class="lang"><span class="on">DE</span><span>EN</span></span></div>
  <div class="btn p" style="width:100%;justify-content:center;padding:10px;font-size:14px">Anmelden</div>
  <div class="small mut ctr mt">Die App speichert nur ein Geräte-Token, nicht das Passwort. Oder: QR-Code aus dem Web-Profil scannen.</div>`),
 phone('Jeder weitere Start: Entsperren mit Biometrie', 'GrocMan', `
  <div class="ctr" style="margin:26px 0 10px"><img src="../logo.svg" width="78"></div>
  <div class="ctr b" style="font-size:15px">Hallo andreas</div>
  <div class="ctr" style="font-size:64px;margin:26px 0 6px">☝️</div>
  <div class="ctr b">Mit Fingerabdruck entsperren</div>
  <div class="ctr small mut mb">Systemdialog · auch Gesichtserkennung</div>
  <div class="row" style="gap:6px;justify-content:center">${btn('Gerätesperre (PIN)')}${btn('Mit Passwort anmelden')}</div>
  <div class="note small mt">Sperrt beim Start und nach 5 Min. im Hintergrund – nicht, solange Kochen oder Einkaufszettel offen sind.</div>`),
 phone('Start: große Piktogramm-Kacheln', 'GrocMan', `
  <div class="row mb" style="gap:6px">${tileA('🍳', 'Kochen', 'Mittag: Mung Dal')}${tileA('🛒', 'Einkauf', '22 offen')}</div>
  <div class="row mb" style="gap:6px">${tileA(ACT.consume, 'Verbrauch')}${tileA(ACT.spoil, 'Verderb')}${tileA(ACT.open, 'Öffnen')}</div>
  <div class="row mb" style="gap:6px">${tileA(ACT.move, 'Umlagern')}${tileA('📋', 'Inventur')}${tileA('＋', 'Neu')}</div>
  <div class="hd">Hinweise</div>
  ${li('Eier · 6 Stück', '<span class="cool">kühlen ab 20.12.</span> · Küche Vorratsschrank', ico(ACT.move), '❄')}
  ${li('Schmand · 120 g', '<span class="warn">MHD 19.12.</span> · geöffnet', ico(ACT.consume), '⏳')}
  ${li('Hähnchenbrust · 400 g', '<span class="bad">Verbrauchsdatum 17.12.</span>', ico(ACT.spoil), '⚠')}`, { nav: 0, right: '<span>📷</span><span>🔔</span>' }),
 phone('Scan von überall: Aktionen zum Lebensmittel', 'Scan', `
  <div class="scan"><b></b><i></i></div>
  <div class="li" style="border-color:var(--acc)"><div class="col"><div class="b">Penne, Vollkorn</div><div class="small mut">4311501043271 · 1 Packung = 500 g<br>Bestand 1.250 g · 2 Bestandssätze</div></div></div>
  <div class="row mb" style="gap:6px">${tileA(ACT.consume, 'Verbrauch')}${tileA(ACT.open, 'Öffnen')}${tileA(ACT.spoil, 'Verderb')}</div>
  <div class="row" style="gap:6px">${tileA(ACT.move, 'Umlagern')}${tileA(ACT.cart, 'Zettel')}${tileA('📥', 'Einbuchen')}</div>
  <div class="small mut ctr mt">Barcode oder QR-Etikett · derselbe Scan in jedem Lebensmittelfeld (📷)<br>Unbekannter Barcode → „Lebensmittel anlegen“</div>`, { back: true }),
));

scr('A02', 1624, 690, 'App: Lebensmittel anlegen (Barcode + Wizard)', phones(
 phone('Barcode scannen', 'Lebensmittel anlegen', `
  <div class="scan"><b></b><i></i></div>
  <div class="ctr small mut mb">Barcode in den Rahmen halten</div>
  ${pin('oder Barcode eintippen', '4311501043271')}
  <div class="note small"><b>Gefunden (Open Food Facts):</b><br>Vollkorn Penne Rigate · GUT&amp;GÜNSTIG · 500 g</div>
  <div class="small mut ctr mt">Barcode schon bekannt → direkt zum Lebensmittel</div>`, { back: true, foot: btn('Ohne Barcode') + btn('Weiter', 'p') }),
 phone('Seite 1/4: Was ist es?', 'Lebensmittel anlegen', `
  ${wiz(1)}<div class="ctr" style="font-size:44px;margin:6px 0">🍝</div>
  ${pin('Bezeichnung', 'Penne, Vollkorn', 'auto')}${pin('Produktgruppe', 'Nudeln &amp; Reis ▾', 'auto')}${pin('Einkaufsstätte', 'EDEKA ▾')}
  <div class="small mut">Grün = aus der Barcode-Suche vorbefüllt.</div>
  <div class="note small mt">Ähnlich vorhanden: „Penne“ – <u>Barcode dort anhängen</u></div>`, { back: true, foot: btn('Zurück') + btn('Weiter', 'p') }),
 phone('Seite 2/4: Einheiten und Packung', 'Lebensmittel anlegen', `
  ${wiz(2)}
  ${pin('Bestandseinheit', 'g ▾')}
  <div class="hd">Diese Packung (Barcode)</div>
  <div class="row">${pin('1 Packung =', '500', 'auto')}${pin('Einheit', 'g ▾', 'auto')}</div>
  <div class="small mut mb">Gilt nur für diesen Barcode. Andere Packungsgrößen bekommen eine eigene Umrechnung.</div>
  ${pin('Mindestbestand', '500 g')}${pin('Energie je 100 g', '348 kcal', 'auto')}`, { back: true, foot: btn('Zurück') + btn('Weiter', 'p') }),
 phone('Seite 3/4: Lagerung und Haltbarkeit', 'Lebensmittel anlegen', `
  ${wiz(3)}
  ${pin('Standard-Lagerort', 'Regal 1 Fach 2 LU ▾')}${pin('Verbrauchsort', 'Küche Vorratsschrank ▾')}
  <div class="mb">${chk('beim Öffnen dorthin umlagern', true)}</div>
  <div class="row">${pin('MHD-Vorschlag', '540 Tage')}${pin('nach Öffnen', '– Tage')}</div>
  ${pin('Zu kühlen ab', 'nie ▾')}
  <div class="small mut">Vorschläge stammen aus der Produktgruppe „Nudeln &amp; Reis“.</div>`, { back: true, foot: btn('Zurück') + btn('Weiter', 'p') }),
 phone('Seite 4/4: Bestand gleich einbuchen', 'Lebensmittel anlegen', `
  ${wiz(4)}
  <div class="mb">${chk('Bestand jetzt einbuchen', true)}</div>
  ${qty('2', 'Packungen')}<div class="ctr small mut mb">= 1.000 g</div>
  ${pin('Lagerort', 'Regal 1 Fach 2 LU ▾')}
  <div class="row">${pin('MHD', '10.06.2028 📅')}${pin('Preis', '1,58 €')}</div>
  <div class="mb">${chk('geöffnet', false)}</div>
  <div class="small mut">＋ weiterer Bestandssatz</div>`, { back: true, foot: btn('Zurück') + btn('Speichern', 'p') }),
));

scr('A03', 1302, 690, 'App: Kochen – Auswahl, Zutaten, Schritt, Timer', phones(
 phone('Wochenplan und Rezeptauswahl', 'Kochen', `
  ${tabs(['Wochenplan', 'Rezepte'], 0)}
  <div class="hd">Heute · Mo 21.12.</div>
  ${li('Mung Dal mit Spinat', 'Mittag · 2 Portionen · alles vorrätig', '<span class="mut">›</span>', '🍲')}
  ${li('Skyr mit Heidelbeeren', 'Snack · 1 Portion', '<span class="mut">›</span>', '🥣')}
  ${li('Chili sin Carne', 'Abend · 6 Portionen · <span class="bad">5 fehlen</span>', '<span class="mut">›</span>', '🌶')}
  <div class="hd">Morgen · Di 22.12.</div>
  ${li('Rest: Mung Dal', 'Mittag · von Mo', '', '↻')}
  ${li('Ei, gekocht', 'Snack · aus Kühlung', '<span class="mut">›</span>', '🥚')}
  <div class="ctr small mut">‹ Vorwoche · nächste Woche ›</div>`, { nav: 1 }),
 phone('Zutatenübersicht mit Buchungs-Piktogrammen', 'Mung Dal mit Spinat', `
  <div class="row c mb"><span class="col small mut">Portionen</span>${ico('−')}<b style="font-size:16px;margin:0 6px">2</b>${ico('＋')}</div>
  ${li('<s class="mut">1 Zwiebel</s>', 'gebucht · 80 g', ico(ACT.undo))}
  ${li('100 g Mung Dal', 'Regal 1 Fach 4 LU · 850 g da', ico(ACT.consume) + ico(ACT.open) + ico(ACT.spoil))}
  ${li('125 g Spinat', '<span class="warn">MHD 20.12.</span> · 250 g da', ico(ACT.consume) + ico(ACT.open) + ico(ACT.spoil))}
  ${li('0,5 Dose Tomaten', 'Speisekammer · 2 Dosen da', ico(ACT.consume) + ico(ACT.open) + ico(ACT.spoil))}
  ${li('2 Eier, gekocht', '<span class="bad">nur frisch vorrätig</span>', ico(ACT.state))}
  ${li('0,5 TL Kurkuma', 'ohne Bestand', '')}`, { back: true, right: '<span>📝</span>', foot: btn('Kochen starten', 'p') }),
 phone('Rezeptschritt (wischen zum Blättern)', 'Schritt 3 von 5', `
  <div class="bar mb"><i style="width:50%"></i></div>
  <div style="font-size:18px;line-height:1.4;margin-bottom:10px"><b>½ EL</b> Ghee erhitzen, Zwiebeln und Knoblauch glasig dünsten, <b>½ TL</b> Kurkuma und <b>¼ TL</b> vom Salz zugeben.</div>
  <div class="hd">Zutaten dieses Schritts</div>
  ${li('0,5 EL Ghee', 'Küche Vorratsschrank · geöffnet', ico(ACT.consume) + ico(ACT.open) + ico(ACT.spoil))}
  ${li('0,5 TL Kurkuma · ¼ TL Salz', 'ohne Bestand', '')}
  <div class="row" style="gap:6px;justify-content:center;margin-top:8px">${ico(ACT.timer, 'big')}${ico(ACT.note, 'big')}${ico(ACT.mic, 'big')}${ico('🧾', 'big')}</div>
  <div class="ctr small mut">Timer 5 Min. · Notiz · Sprachnotiz · Zutaten</div>
  <div class="dots mt">●●<b>●</b>●●</div>`, { back: true, right: '<span class="chip" style="background:#fff;color:var(--acc)">⏱ 12:48</span>', foot: btn('‹') + btn('✔ Schritt abschließen', 'p') }),
 phone('Timer (mehrere, laufen im Hintergrund)', 'Timer', `
  <div class="timer"><div class="row c"><span class="col b">Reis (Reiskocher)</span><span class="small mut">Schritt 2</span></div><div class="t">12:48</div><div class="bar mb"><i style="width:36%"></i></div><div class="row" style="gap:6px">${btn('⏸ Pause')}${btn('↺ Reset')}${btn('✕')}</div></div>
  <div class="timer ring"><div class="row c"><span class="col b">Eier kochen 🔔</span><span class="small mut">Schritt 1</span></div><div class="t bad">00:00</div><div class="row" style="gap:6px">${btn('Stopp', 'p')}${btn('+1 Min.')}${btn('zum Schritt')}</div></div>
  <div class="timer" style="border-style:dashed"><div class="row">${pin('Name', 'Dal köcheln')}${pin('Dauer', '25:00')}</div>${btn('▶ Start', 'p')} <span class="small mut">Vorschlag aus Schritt 4</span></div>`, { back: true }),
));

scr('A04', 1302, 690, 'App: Kochen – Schrittabschluss, Notiz, Timer-Meldung, Rezeptabschluss', phones(
 phone('Schritt abschließen: Abbuchung bestätigen', 'Schritt 4 von 5', `
  <div style="font-size:16px">Dal, Tomaten und 300 ml Wasser zugeben, zugedeckt köcheln lassen.</div>`, { back: true, over: `<div class="shade"></div><div class="sheet">
   <div class="b mb">Abbuchen und Schritt abschließen</div>
   ${li('Gehackte Tomaten', '0,5 Dose · Speisekammer', `<span class="in" style="width:64px">0,5 ✎</span>`, chk('', true))}
   ${li('Mung Dal', 'schon in der Übersicht gebucht', chip('gebucht', 'ok'), chk('', false))}
   <div class="note small mb">Angebrochene Dose: Rest (0,5 Dose) als <b>geöffnet</b> an den Verbrauchsort „Kühlschrank“ umlagern? ${chk('ja', true)}</div>
   <div class="row" style="gap:8px">${btn('Ohne Buchung')}<span class="sp"></span>${btn('Buchen & weiter', 'p')}</div></div>` }),
 phone('Notiz oder Sprachaufnahme zum Schritt', 'Schritt 3 von 5', `
  <div style="font-size:16px"><b>½ EL</b> Ghee erhitzen, Zwiebeln und Knoblauch glasig dünsten …</div>`, { back: true, over: `<div class="shade"></div><div class="sheet">
   <div class="b mb">Notiz zu Schritt 3</div>
   <div class="in ta mb" style="min-height:70px;font-size:14px">Nächstes Mal die Zwiebeln 3 Minuten länger.</div>
   <div class="row c mb">${ico('🎤', 'big')}<div class="col"><div class="b bad">● Aufnahme 0:07</div><div class="bar"><i style="width:30%;background:var(--bad)"></i></div></div>${ico('■', 'big')}</div>
   <div class="li"><span>▶</span><div class="col"><div class="b small">Sprachnotiz 0:12</div><div class="small mut">heute 12:14 · mit Text: „Mehr Kurkuma …“</div></div><span class="mut">✕</span></div>
   <div class="small mut mb">Aufnahmen werden als Audio gespeichert; auf Wunsch zusätzlich als erkannter Text.</div>
   <div class="row" style="gap:8px"><span class="sp"></span>${btn('Abbrechen')}${btn('Speichern', 'p')}</div></div>` }),
 phone('Timer abgelaufen: Meldung mit Ton', 'Sperrbildschirm', `
  <div class="big" style="margin:26px 0 4px">12:31</div><div class="ctr mut mb">Montag, 21. Dezember</div>
  <div class="noti"><div class="row c"><img src="../logo.svg" width="18"><span class="small mut col">GrocMan · jetzt</span>🔔</div><div class="b">Timer „Eier kochen“ ist abgelaufen</div><div class="small mut">Mung Dal mit Spinat · Schritt 1 – tippen zum Öffnen</div><div class="row mt" style="gap:14px"><span class="b" style="color:var(--acc)">STOPP</span><span class="b" style="color:var(--acc)">+1 MIN.</span></div></div>
  <div class="noti"><div class="row c"><img src="../logo.svg" width="18"><span class="small mut col">GrocMan · läuft</span></div><div class="b">Reis (Reiskocher) · 12:48</div><div class="small mut">2 Timer aktiv</div></div>
  <div class="small mut ctr">Tippen auf die Meldung springt direkt zum Rezeptschritt. Ton und Vibration bis „Stopp“.</div>`, {}),
 phone('Rezept abschließen: offene Schritte', 'Mung Dal mit Spinat', `
  <div class="bar mb"><i style="width:80%"></i></div><div style="font-size:16px">Spinat unterheben, mit dem restlichen Salz abschmecken.</div>`, { back: true, over: `<div class="shade"></div><div class="sheet">
   <div class="b mb">Rezept abschließen?</div>
   <div class="small mb">1 Schritt ist noch offen. Beim Abschluss würden gebucht:</div>
   ${li('Spinat', '125 g · Kühlschrank · MHD 20.12.', '', chk('', true))}
   <div class="note small mb">Optional: Ergebnis einlagern – 2 Portionen „Mung Dal“ in den Kühlschrank (MHD heute + 3 Tage) ${chk('', false)}</div>
   <div class="row" style="gap:8px">${btn('Zurück')}<span class="sp"></span>${btn('Alle abschließen', 'p')}</div></div>` }),
));

scr('A05', 980, 690, 'App: Öffnen und Umlagern', phones(
 phone('Lebensmittel wählen: Barcode, QR-Etikett oder Suche', 'Öffnen / Umlagern', `
  <div class="scan" style="height:130px"><b></b><i></i></div>
  ${pin('Lebensmittel', '<span class="mut">🔍 Name …</span><span>📷</span>')}
  <div class="hd">Zuletzt / am Verbrauchsort</div>
  ${li('Schmand', '2 × 200 g · Kühlschrank', '<span class="mut">›</span>')}
  ${li('Penne, Vollkorn', '1.000 g · Regal 1 Fach 2 LU', '<span class="mut">›</span>')}
  ${li('Gehackte Tomaten', '2 Dosen · Speisekammer', '<span class="mut">›</span>')}`, { nav: 2 }),
 phone('Öffnen mit automatischem Umlagern', 'Öffnen', `
  ${li('Penne, Vollkorn', 'Regal 1 Fach 2 LU · 1.000 g · MHD 06/2028', '', radio(true))}
  ${qty('1', 'Packung')}<div class="ctr small mut mb">= 500 g · Rest 500 g bleibt im Regal</div>
  <div class="li" style="border-color:var(--acc)"><span style="font-size:20px">${ACT.move}</span><div class="col"><div class="b">→ Küche Vorratsschrank</div><div class="small mut">Verbrauchsort · automatisch</div></div><span class="mut">ändern</span></div>
  ${pin('MHD nach dem Öffnen', 'unverändert 06/2028', 'auto')}
  <div class="small mut">Ein Tipp genügt: Öffnen, Trennen und Umlagern werden zusammen gebucht.</div>`, { back: true, foot: btn('Nur öffnen') + btn('Öffnen & umlagern', 'p') }),
 phone('Manuelles Umlagern', 'Umlagern', `
  ${li('Eier', 'Küche Vorratsschrank · 6 Stück · <span class="cool">kühlen ab 20.12.</span>', '', radio(true))}
  ${qty('6', 'Stück')}
  <div class="hd">Ziel-Lagerort</div>
  <div class="row wrap" style="gap:6px">${chip('❄ Kühlschrank', 'cool')}${chip('🧊 Gefriertruhe', 'o')}${chip('Küche Vorratsschrank', 'o')}${chip('Speisekammer', 'o')}${chip('Regal 1 …', 'o')}${chip('alle ▾', 'o')}</div>
  <div class="note small mt">Kühl-Lagerort: Hinweis „kühlen ab 20.12.“ wird erledigt.</div>
  <div class="hd">Weitere Aktionen</div>${pact('split', 'merge', 'state')}<div class="ctr small mut">Trennen · Mischen · Zustand</div>`, { back: true, foot: btn('Umlagern', 'p') }),
));

scr('A06', 658, 690, 'App: Verbrauch und Verderb', phones(
 phone('Verbrauch buchen', 'Verbrauch', `
  ${li('Erdnussbutter', 'Küche Vorratsschrank · 1 Glas, geöffnet', '<span class="mut">📷</span>')}
  ${qty('1', 'Glas')}
  <div class="row wrap mb" style="gap:6px;justify-content:center">${chip('½', 'o')}${chip('1', 'acc')}${chip('alles', 'o')}${chip('in g …', 'o')}</div>
  <div class="hd">Bestandssatz (Vorschlag)</div>
  ${li('geöffnet · MHD 04/2027', 'Küche Vorratsschrank', '', radio(true))}
  ${li('MHD 09/2027', 'Speisekammer', '', radio(false))}
  <div class="hd">Schlüssel</div><div class="row wrap" style="gap:6px">${chip('Snack', 'acc')}${chip('Kochen', 'o')}${chip('verschenkt', 'o')}</div>`, { back: true, foot: btn('Verbrauch buchen', 'p') }),
 phone('Verderb buchen', 'Verderb', `
  ${li('Frischkäse', '❄ Kühlschrank · 90 g, geöffnet · <span class="bad">MHD 12.12.</span>', '<span class="mut">📷</span>')}
  ${qty('90', 'g')}
  <div class="ctr mb">${chk('gesamter Bestandssatz', true)}</div>
  <div class="hd">Grund (Pflicht)</div>
  <div class="row wrap mb" style="gap:6px">${chip('abgelaufen', 'o')}${chip('Schimmel', 'bad')}${chip('heruntergefallen', 'o')}${chip('schmeckt nicht', 'o')}${chip('Sonstiges', 'o')}</div>
  ${pin('Notiz', '')}
  <div class="row c">${ico('📷')}<span class="small mut">Foto anhängen (optional)</span></div>`, { back: true, foot: btn('Verderb buchen', 'p') }),
));

scr('A07', 980, 690, 'App: Inventur mit Taragewicht', phones(
 phone('Umfang wählen', 'Inventur', `
  <div class="hd">Offene Inventur</div>
  ${li('Nr. 12 · Regal 1 Fach 4 LU', '5 von 14 gezählt · am PC begonnen', btn('Weiter', 's p'))}
  <div class="hd">Neue Inventur</div>
  ${tabs(['Lagerort', 'Lebensmittel', 'Gruppe'], 0)}
  ${li('❄ Kühlschrank', '24 Bestandssätze', '<span class="mut">›</span>')}
  ${li('🧊 Gefriertruhe', '18 Bestandssätze', '<span class="mut">›</span>')}
  ${li('Küche Vorratsschrank', '27 Bestandssätze', '<span class="mut">›</span>')}
  ${li('Speisekammer', '21 Bestandssätze', '<span class="mut">›</span>')}`, { nav: 4 }),
 phone('Zählliste', 'Regal 1 Fach 4 LU', `
  <div class="small mut">5 von 14 gezählt</div><div class="bar mb"><i style="width:36%"></i></div>
  ${li('Mung Dal', 'Soll 850 g · <b>Ist 790 g</b> <span class="bad">−60</span>', chip('✓', 'ok'))}
  ${li('Rote Linsen', 'Soll 320 g · <b>Ist 410 g</b> <span class="ok">+90</span>', chip('✓', 'ok'))}
  ${li('Vollkornreis', 'Soll 640 g · geöffnet · MHD 11/2027', '<span class="mut">›</span>')}
  ${li('Kichererbsen, getr.', 'Soll 500 g · MHD 09/2027', '<span class="mut">›</span>')}
  ${li('Quinoa', 'Soll 400 g · MHD 01/2028', '<span class="mut">›</span>')}`, { back: true, right: '<span>📷</span><span>＋</span>', foot: btn('Abschließen & buchen', 'p') }),
 phone('Zählen: Brutto wiegen, Tara abziehen', 'Vollkornreis', `
  <div class="small mut ctr">Soll 640 g · Regal 1 Fach 4 LU · geöffnet</div>
  ${tabs(['Wiegen (Brutto − Tara)', 'Menge direkt'], 0)}
  <div class="row">${pin('Brutto (Waage)', '<b>952</b> g')}${pin('Tara', '345 g', 'auto')}</div>
  ${pin('Behälterart', '<span>Bügelglas 1 l · 345 g</span><span class="mut">▾</span>')}
  <div class="row c mb"><span class="small mut col">am Bestandssatz gemerkt</span>${btn('Leergewicht von Hand', 's')}</div>
  <div class="card ctr mb"><div class="small mut">Ist-Menge</div><div class="big">607 g</div><div class="bad b">Differenz −33 g</div></div>
  <div class="row" style="gap:6px">${btn('= Soll')}${btn('nicht da')}${btn('MHD ändern')}</div>`, { back: true, foot: btn('Überspringen') + btn('Übernehmen ›', 'p') }),
));

const sb = (t, bg, n, fg) => `<div class="storebtn" style="background:${bg};color:${fg || '#fff'}">${t}<small>${n}</small></div>`;
scr('A08', 1302, 690, 'App: Einkauf', phones(
 phone('Einkaufsstätte wählen (große Logo-Buttons)', 'Einkauf', `
  <div class="row c mb"><span class="chip acc">Wocheneinkauf 19.12. ★ ▾</span><span class="small mut">Standard · 22 offen · 2 Zettel</span></div>
  ${sb('ALDI', '#00539f', '14 offen')}${sb('REWE', '#cc071e', '5 offen')}${sb('dm', '#5b2a86', '2 offen')}${sb('Wochenmarkt', '#2e8b57', '1 offen')}
  <div class="row" style="gap:6px">${btn('Alle Stätten')}${btn('Vor dem Einkauf prüfen (3)')}</div>`, { nav: 3, right: '<span>＋</span>' }),
 phone('Einkaufszettel der Stätte, nach Produktgruppen', 'ALDI · 14 offen', `
  <div class="hd">Obst &amp; Gemüse</div>
  ${li('Möhren', '', '<b>1 kg</b>', chk('', false))}
  ${li('Spitzkohl', '', '<b>800 g</b>', chk('', false))}
  ${li('<s class="mut">Petersilie</s>', '', '<s class="mut">1 Bund</s>', chk('', true))}
  <div class="hd">Nudeln &amp; Reis</div>
  ${li('Penne, Vollkorn', 'Abend Sa + Di', '<b>2 Pck.</b>', chk('', false))}
  <div class="hd">Konserven</div>
  ${li('Gehackte Tomaten', '', '<b>3 Dosen</b>', chk('', false))}
  ${li('Kidneybohnen', '', '<b>1 Dose</b>', chk('', false))}
  <div class="small mut ctr">Tippen = abhaken · lang drücken = Menge, verschieben · funktioniert offline</div>`, { back: true, right: '<span>📷</span><span>＋</span>', foot: btn('Einkauf beenden', 'p') }),
 phone('Menge ändern / zu anderer Stätte verschieben', 'ALDI · 14 offen', `
  <div class="hd">Obst &amp; Gemüse</div>${li('Möhren', '', '<b>1 kg</b>', chk('', false))}`, { back: true, over: `<div class="shade"></div><div class="sheet">
   <div class="b">Hackfleisch, Rind</div><div class="small mut mb">auf dem Zettel: 800 g · ALDI</div>
   ${qty('800', 'g')}
   <div class="hd">Verschieben nach</div>
   <div class="row wrap mb" style="gap:6px">${chip('REWE', 'bad')}${chip('dm', 'o')}${chip('Wochenmarkt', 'o')}</div>
   <div class="row">${pin('Menge verschieben', '400 g')}${pin('bleibt bei ALDI', '400 g', 'auto')}</div>
   <div class="row" style="gap:8px">${btn('Entfernen', 'd')}<span class="sp"></span>${btn('Abbrechen')}${btn('OK', 'p')}</div></div>` }),
 phone('Produkt auf den Zettel setzen', 'Auf den Zettel', `
  ${pin('Lebensmittel oder freier Text', '<span>Hafer</span><span>📷</span>')}
  ${li('Haferflocken, zart', 'Bestand 120 g · min. 500 g · ALDI', btn('＋', 's p'))}
  ${li('Haferdrink', 'Bestand 0 · dm', btn('＋', 's p'))}
  ${li('„Hafer“ als freien Text', 'ohne Lebensmittelstamm', btn('＋', 's'))}
  <div class="hd">Unter Mindestbestand</div>
  ${li('Gehackte Tomaten', '2 von 4 Dosen', chip('auf Zettel', 'ok'))}
  ${li('Skyr', '0 von 500 g', btn('＋', 's'))}
  <div class="row c mt">${ico('📷')}<span class="small mut">Barcode scannen setzt das Lebensmittel mit seiner Packungsgröße auf den Zettel</span></div>`, { back: true }),
));
