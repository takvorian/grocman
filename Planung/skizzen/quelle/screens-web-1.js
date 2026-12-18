// Web wireframes part 1: login, dashboard, stock overview, master data
scr('W01', 1100, 620, 'Anmeldung', `
<div style="height:100vh;display:flex;align-items:center;justify-content:center;background:#2b2333">
 <div class="card" style="width:340px;padding:22px">
  <div class="ctr mb"><img src="../logo.svg" width="84"><div style="font-size:22px;font-weight:700">GrocMan</div><div class="mut small">Grocery Management System</div></div>
  ${inp('Benutzername', 'andreas')}${inp('Passwort', '••••••••••')}
  <div class="row c mb">${chk('Angemeldet bleiben', true)}<span class="sp"></span><span class="lang"><span class="on">DE</span><span>EN</span></span></div>
  <div class="btn p" style="width:100%;justify-content:center;padding:8px">Anmelden</div>
  <div class="small mut ctr mt">Version 1.0.0 · <u>Android-App herunterladen</u></div>
 </div>
</div>`);

scr('W02', 1280, 700, 'Start (Dashboard)', web('start', 'Start', `
${head('Guten Tag, Andreas', btn('🍽 Verbrauch') + btn('🛒 Einkauf buchen') + btn('＋ Lebensmittel', 'p'))}
<div class="row mb">
 <div class="tile"><div class="n bad">1</div>abgelaufen</div>
 <div class="tile"><div class="n warn">4</div>läuft in 5 Tagen ab</div>
 <div class="tile"><div class="n cool">1</div>muss in die Kühlung</div>
 <div class="tile"><div class="n">3</div>unter Mindestbestand</div>
 <div class="tile"><div class="n">23</div>Positionen auf dem Einkaufszettel</div>
</div>
<div class="row mb">
 <div class="col">${card('Heute im Wochenplan · Fr 18.12.', `
  <div class="row c mb"><span class="chip acc">Mittag</span><span class="b">Mung Dal mit Spinat</span><span class="mut">2 Portionen</span><span class="sp"></span>${chip('alles vorrätig', 'ok')}${btn('🍳 Kochen', 'p s')}</div>
  <div class="row c mb"><span class="chip acc">Snack</span><span class="b">Skyr mit Heidelbeeren</span><span class="mut">1 Portion</span><span class="sp"></span>${chip('alles vorrätig', 'ok')}${btn('🍳 Kochen', 's')}</div>
  <div class="row c"><span class="chip acc">Abend</span><span class="b">Vollkorn-Penne mit Hähnchen</span><span class="mut">4 Portionen</span><span class="sp"></span>${chip('1 Zutat fehlt', 'warn')}${btn('🍳 Kochen', 's')}</div>`)}
  <div class="mt">${card('Hinweise', tbl(['', 'Lebensmittel', 'Lagerort', 'Fällig', ''], [
   ['❄', '<b>Eier</b> · 6 Stück', 'Küche Vorratsschrank', '<span class="cool b">kühlen ab 20.12.</span>', btn('⇄ In Kühlschrank', 's')],
   ['⚠', '<b>Hähnchenbrust</b> · 400 g', 'Kühlschrank', '<span class="bad b">Verbrauchsdatum 17.12.</span>', btn('🗑 Verderb', 's d')],
   ['⏳', '<b>Schmand</b> · 120 g, geöffnet', 'Kühlschrank', '<span class="warn b">MHD 19.12.</span>', acts('consume', 'spoil')],
   ['⏳', '<b>Spinat</b> · 250 g', 'Kühlschrank', '<span class="warn b">MHD 20.12.</span>', acts('consume', 'spoil')],
  ]))}</div>
 </div>
 <div style="width:380px">${card('Resteverwertung · in Kühlung', `
  <div class="small mut mb">Geöffnete und bald fällige Lebensmittel an Kühl-Lagerorten. Der Wochenplan liest diese Liste per REST.</div>
  ${tbl(['Lebensmittel', '>Menge', 'MHD'], [
   ['Schmand ' + chip('geöffnet'), '120 g', '<span class="warn">19.12.</span>'], ['Spinat', '250 g', '<span class="warn">20.12.</span>'],
   ['Ei, gekocht ' + chip('gekocht', 'acc'), '3 Stück', '22.12.'], ['Feta ' + chip('geöffnet'), '80 g', '23.12.'], ['Möhren', '450 g', '27.12.'],
  ])}`)}
  <div class="mt">${card('Letzte Buchungen', tbl(['Zeit', 'Buchung', '>Menge'], [
   ['12:04', chip('Verbrauch') + ' Zwiebeln', '−160 g'], ['12:02', chip('Öffnen') + ' Schmand', '200 g'], ['gestern', chip('Einkauf', 'ok') + ' Penne', '+500 g'],
  ]))}</div>
 </div>
</div>`));

scr('W03', 1280, 740, 'Bestandsübersicht', web('stock', 'Bestand › Übersicht', `
${head('Bestandsübersicht', btn('⤓ Export') + btn('▦ Spalten') + btn('＋ Bestand buchen', 'p'))}
<div class="card mb"><div class="row e wrap">
 ${inp('Suche', '<span class="mut">Name, Barcode …</span>', 200)}${sel('Lagerort', 'Alle', 170)}${sel('Produktgruppe', 'Alle', 150)}${sel('Zustand', 'Alle', 120)}${sel('Einkaufsstätte', 'Alle', 130)}
 <div class="f" style="flex:1"><label>Lagerort-Typ</label><div>${chip('Alle', 'acc')} ${chip('❄ Kühlung', 'o')} ${chip('🧊 Gefrier', 'o')} ${chip('Normal', 'o')}</div></div>
</div><div class="row c"><span class="small mut">Status:</span>${chip('abgelaufen 1', 'bad')}${chip('läuft ab 4', 'warn')}${chip('zu kühlen 1', 'cool')}${chip('geöffnet 6', 'o')}${chip('unter Mindestbestand 3', 'o')}${chip('nicht vorrätig', 'o')}<span class="sp"></span>${chk('nach Lebensmittel gruppieren', true)}</div></div>
${tbl(['Lebensmittel', '>Menge', 'Lagerort', 'MHD', 'Kühlen ab', 'Status', '>Wert', 'Aktionen'], [
 ['▾ <b>Eier</b> <span class="mut small">Milch & Eier</span>', '<b>13 Stück</b>', '2 Lagerorte', '22.12.', '20.12.', chip('zu kühlen', 'cool'), '4,10 €', acts('consume', 'cart', 'edit')],
 { cls: 'child', cells: ['Charge 14.12. · ALDI', '6 Stück', 'Küche Vorratsschrank', '07.01.', '<span class="cool b">20.12.</span>', chip('zu kühlen', 'cool'), '1,90 €', acts('consume', 'open', 'spoil', 'move', 'state', 'split')] },
 { cls: 'child', cells: ['Charge 05.12. · ALDI', '4 Stück', '❄ Kühlschrank', '28.12.', '<span class="mut">gekühlt</span>', '', '1,25 €', acts('consume', 'open', 'spoil', 'move', 'state', 'split')] },
 { cls: 'child', cells: ['Charge 05.12. ' + chip('gekocht', 'acc'), '3 Stück', '❄ Kühlschrank', '22.12.', '–', '', '0,95 €', acts('consume', 'spoil', 'move', 'split')] },
 ['▸ <b>Hähnchenbrust</b> <span class="mut small">Fleisch</span>', '<b>400 g</b>', '❄ Kühlschrank', '<span class="bad b">17.12.</span>', '–', chip('abgelaufen · Verbrauchsdatum', 'bad'), '3,99 €', acts('consume', 'cart', 'edit')],
 ['▸ <b>Schmand</b> <span class="mut small">Milch & Eier</span>', '<b>120 g</b>', '❄ Kühlschrank', '<span class="warn b">19.12.</span>', '–', chip('läuft ab', 'warn') + ' ' + chip('geöffnet'), '0,45 €', acts('consume', 'cart', 'edit')],
 ['▸ <b>Penne, Vollkorn</b> <span class="mut small">Nudeln & Reis</span>', '<b>1.250 g</b>', '2 Lagerorte', '03/2028', '–', chip('geöffnet'), '3,10 €', acts('consume', 'cart', 'edit')],
 ['▸ <b>Mung Dal</b> <span class="mut small">Hülsenfrüchte</span>', '<b>850 g</b>', 'Regal 1 Fach 4 LU', '31.12.2027', '–', '', '4,20 €', acts('consume', 'cart', 'edit')],
 ['▸ <b>Gehackte Tomaten</b> <span class="mut small">Konserven</span>', '<b>2 Dosen</b> <span class="mut small">800 g</span>', 'Speisekammer', '08/2028', '–', chip('unter Mindestbestand', 'o') + ' <span class="mut small">min. 4</span>', '1,58 €', acts('consume', 'cart', 'edit')],
 ['▸ <b>Erbsen, TK</b> <span class="mut small">Tiefkühl</span>', '<b>600 g</b>', '🧊 Gefriertruhe', '11/2027', '–', '', '1,49 €', acts('consume', 'cart', 'edit')],
 ['▸ <b>Zwiebeln</b> <span class="mut small">Gemüse</span>', '<b>740 g</b> <span class="mut small">≈ 9 Stück</span>', 'Speisekammer', '15.01.', '–', '', '0,90 €', acts('consume', 'cart', 'edit')],
])}
<div class="row c mt small mut"><span>87 Lebensmittel · 132 Bestandssätze · Warenwert 412,60 €</span><span class="sp"></span><span>‹ 1 2 3 … 9 ›</span></div>
<div class="note mt">Piktogramme: ${ACT.consume} Verbrauch · ${ACT.open} Öffnen · ${ACT.spoil} Verderb · ${ACT.move} Umlagern · ${ACT.state} Zustand ändern · ${ACT.split} Trennen · ${ACT.cart} auf Einkaufszettel · ${ACT.edit} Detail</div>`));

scr('W04', 1280, 950, 'Lebensmittel – Detail', web('md-prod', 'Stammdaten › Lebensmittel › Eier', `
${head('Eier ' + chip('aktiv', 'ok') + ' ' + chip('Grundvorrat', 'cool') + ' ' + chip('Bio', 'ok'), btn('⎘ Kopieren') + btn('Löschen', 'd') + btn('Speichern', 'p'))}
${tabs(['Stammdaten', 'Einheiten & Umrechnungen (3)', 'Barcodes (2)', 'Zustandswechsel (1)', 'Bestand (3)', 'Journal'], 0)}
<div class="row">
 <div class="col">
  ${card('Allgemein', `<div class="row">${inp('Bezeichnung', 'Eier')}${sel('Produktgruppe', 'Milch & Eier', 170)}${sel('Übergeordnetes Lebensmittel', '–', 190)}</div>
   ${inp('Beschreibung', 'Größe M, Freiland', 0, 'ta')}
   <div class="row c mb"><span class="small mut">Kennzeichen</span>${chip('Grundvorrat ✕', 'cool')}${chip('Bio ✕', 'ok')}${chip('＋', 'o')}</div>
   <div>${chk('aktiv', true)}${chk('Bestand führen', true)}${chk('in Rezepten Bestand prüfen', true)}${chk('darf eingefroren werden', false)}</div>`)}
  <div class="mt">${card('Mengen & Einkauf', `<div class="row">${sel('Bestandseinheit', 'Stück', 120)}${sel('Einkaufseinheit', 'Packung', 120)}${sel('Verbrauchseinheit', 'Stück', 130)}${inp('Mindestbestand', '6 Stück', 120)}${inp('Schnellverbrauch', '1 Stück', 120)}</div>
   <div class="row">${sel('Einkaufsstätte (Standard)', logo('A', '#00539f') + ' ALDI', 190)}${sel('Behälterart (Vorschlag)', '–', 170)}${inp('Tara (Vorschlag)', '– g', 110)}<div class="col"></div></div>`)}</div>
  <div class="mt">${card('Lagerung', `<div class="row">${sel('Standard-Lagerort', 'Küche Vorratsschrank')}${sel('Verbrauchsort', '❄ Kühlschrank')}</div>
   <div>${chk('beim Öffnen an den Verbrauchsort umlagern', true)}</div>`)}</div>
 </div>
 <div style="width:420px">
  ${card('Haltbarkeit', `<div class="row">${sel('Fälligkeitsart', 'Mindesthaltbarkeit (MHD)')}${inp('MHD-Vorschlag', '24 Tage', 120)}</div>
   <div class="row">${inp('nach dem Öffnen', '– Tage')}${inp('nach Einfrieren', '– Tage')}${inp('nach Auftauen', '– Tage')}</div>
   <h3 class="mt">Zu kühlen ab</h3>
   <div class="row">${sel('Berechnung', 'Tage vor MHD')}${inp('Tage', '10', 70)}${inp('Vorwarnung', '2 Tage', 100)}</div>
   <div class="note">Beim Einbuchen wird „Kühlen ab“ = MHD − 10 Tage vorgeschlagen. Liegt der Bestand dann nicht an einem Kühl-Lagerort, erscheint ein Hinweis und es geht eine E-Mail raus.</div>`)}
  <div class="mt">${card('Bild & Kennzahlen', `<div class="row"><div style="width:96px;height:96px;border:1px dashed #b8bec9;border-radius:6px;display:flex;align-items:center;justify-content:center;font-size:40px">🥚</div>
   <div class="col small"><div class="row"><span class="mut col">Bestand</span><b>13 Stück</b></div><div class="row"><span class="mut col">davon gekocht</span><b>3 Stück</b></div><div class="row"><span class="mut col">Ø Preis</span><b>0,32 €/Stück</b></div><div class="row"><span class="mut col">Letzter Einkauf</span><b>14.12. · ALDI</b></div><div class="row"><span class="mut col">Verbrauch 30 Tage</span><b>22 Stück</b></div></div></div>`)}</div>
  <div class="mt">${card('QR-Code & Etikett', `<div class="row c">${qr(84, 3)}<div class="col">${inp('Kurztext fürs Etikett', 'Eier M Freiland', 0)}<div class="small mut mb">Inhalt: <code>grocman:p:42</code></div>${btn('🖨 Etikett drucken', 's')}</div></div>`)}</div>
 </div>
</div>
<div class="mt">${card('Nährwerte', `<div class="row e">${inp('Bezugsmenge', '100', 80)}${sel('Einheit', 'g', 70)}${inp('Brennwert kcal', '155', 105)}${inp('= kJ', '649', 70, 'auto')}${inp('Fett g', '11,0', 70)}${inp('dav. gesättigt g', '3,3', 105)}${inp('Kohlenhydrate g', '1,1', 110)}${inp('dav. Zucker g', '1,1', 95)}${inp('Ballaststoffe g', '0', 100)}${inp('Eiweiß g', '13,0', 75)}${inp('Salz g', '0,36', 70)}</div>
 <div class="small mut">Leer = unbekannt. Umrechnung auf die Bestandseinheit über „1 Stück = 60 g“: 1 Stück ≈ 93 kcal. Werte lassen sich aus der Barcode-Suche übernehmen.</div>`)}</div>`));

scr('W05', 1280, 760, 'Lebensmittel – Neuanlage mit Barcode-Suche', web('md-prod', 'Stammdaten › Lebensmittel › Neu', `
${head('Neues Lebensmittel', btn('Abbrechen') + btn('Speichern & weiteres') + btn('Speichern', 'p'))}
${card('1 · Barcode-Suche', `<div class="row e">${inp('Barcode (EAN/GTIN) – tippen, scannen oder Kamera', '4311501043271', 330)}<div class="f">${btn('🔍 Suchen', 'p')}</div><div class="f">${btn('📷 Kamera')}</div>
  <div class="col note"><b>Gefunden bei Open Food Facts:</b> „Vollkorn Penne Rigate“, Marke GUT&amp;GÜNSTIG, 500 g. Grün markierte Felder wurden vorbefüllt und können überschrieben werden. <span class="mut">Weitere Quellen: opengtindb.org (kein Treffer)</span></div></div>`)}
<div class="row mt">
 <div class="col">
  ${card('2 · Stammdaten', `<div class="row">${inp('Bezeichnung', 'Penne, Vollkorn', 0, 'auto')}${sel('Produktgruppe', 'Nudeln & Reis', 170, 'auto')}</div>
   <div class="row">${sel('Bestandseinheit', 'g', 110)}${sel('Einkaufseinheit', 'Packung', 120)}${inp('Mindestbestand', '500 g', 120)}${sel('Einkaufsstätte', logo('E', '#ffd400') + ' EDEKA', 160)}</div>
   <div class="row">${sel('Standard-Lagerort', 'Regal 1 Fach 2 LU')}${sel('Verbrauchsort', 'Küche Vorratsschrank')}${inp('MHD-Vorschlag', '540 Tage', 120)}</div>
   <div class="row">${inp('Energie je 100 g', '348 kcal', 130, 'auto')}${inp('Marke (Notiz)', 'GUT&GÜNSTIG', 0, 'auto')}</div>
   <div class="small mut">Alle weiteren Felder (Haltbarkeit nach Öffnen, Kühlen ab, Tara …) stehen nach dem Speichern auf der Detailseite bereit. ${btn('Alle Felder anzeigen', 's')}</div>`)}
 </div>
 <div style="width:430px">
  ${card('3 · Barcode & Packungsgröße', `<div class="row">${inp('Barcode', '4311501043271')}${inp('Inhalt', '500', 70, 'auto')}${sel('Einheit', 'g', 80, 'auto')}</div>
   <h3>Barcode-spezifische Umrechnung</h3>
   <div class="row e">${inp('', '1', 50)}${sel('', 'Packung', 110)}<div class="f">=</div>${inp('', '500', 70, 'auto')}${sel('', 'g', 70)}<div class="f">${chk('nur für diesen Barcode', true)}</div></div>
   <div class="small mut">Andere Barcodes desselben Lebensmittels dürfen andere Packungsgrößen haben (z. B. 1 Packung = 1.000 g).</div>
   <div style="text-align:center;margin-top:6px"><div style="display:inline-block;border:1px dashed #b8bec9;border-radius:6px;padding:8px 26px;font-size:34px">🍝</div><div class="small mut">Bild aus Barcode-Suche übernehmen ${chk('', true)}</div></div>`)}
 </div>
</div>
<div class="mt">${card('4 · Anfangsbestand (optional)', tbl(['>Menge', 'Einheit', 'Lagerort', 'MHD', 'Kühlen ab', 'geöffnet', '>Preis', 'Einkaufsstätte', ''], [
  ['~2', '~Packung <span class="mut small">= 1.000 g</span>', '~Regal 1 Fach 2 LU', '~10.06.2028', '–', chk('', false), '~1,58 €', '~EDEKA', '✕'],
  ['~300', '~g', '~Küche Vorratsschrank', '~31.03.2028', '–', chk('', true), '~–', '~–', '✕'],
 ]) + `<div class="mt">${btn('＋ Bestandssatz', 's')} <span class="small mut">Beim Speichern entstehen Buchungen vom Typ „Einkauf“ bzw. „Inventur (Anfangsbestand)“ mit wählbarem Schlüssel.</span></div>`)}</div>`));

scr('W06', 1280, 760, 'Lebensmittel – Massenpflege', web('md-prod', 'Stammdaten › Lebensmittel › Massenpflege', `
${head('Lebensmittel · Massenpflege', btn('☰ Listenansicht') + btn('▦ Spalten (9/24)') + btn('⤓ CSV') + btn('⤒ CSV-Import'))}
<div class="card mb"><div class="row e">
 ${inp('Suche', 'Vollkorn', 190)}${sel('Produktgruppe', 'Alle', 150)}${sel('Lagerort', 'Alle', 150)}
 <div class="f" style="flex:1"><label>3 Zeilen ausgewählt – Feld für Auswahl setzen</label><div class="row c">${sel('', 'Produktgruppe', 160).replace('class="f"', 'class="f" data-x')}<span>=</span>${sel('', 'Nudeln & Reis', 160)}${btn('Anwenden', 's')}</div></div>
 <div class="f"><label>&nbsp;</label><div class="row c"><span class="warn b" style="white-space:nowrap">5 Änderungen offen</span>${btn('Verwerfen')}${btn('Speichern', 'p')}</div></div>
</div></div>
${tbl(['', 'Bezeichnung', 'Produktgruppe', 'Einheit', 'Lagerort', 'Verbrauchsort', '>Mind.', '>MHD-Tage', '>n. Öffnen', 'Stätte', 'aktiv'], [
 { cls: 'sel', cells: [chk('', true), '~Penne, Vollkorn', '!Nudeln & Reis', '~g', '~Regal 1 Fach 2 LU', '~Küche Vorratsschrank', '~500', '~540', '~–', '~EDEKA', chk('', true)] },
 { cls: 'sel', cells: [chk('', true), '~Spaghetti, Vollkorn', '!Nudeln & Reis', '~g', '~Regal 1 Fach 2 LU', '~Küche Vorratsschrank', '~500', '~540', '~–', '~ALDI', chk('', true)] },
 { cls: 'sel', cells: [chk('', true), '~Makkaroni, Vollkorn', '!Nudeln & Reis', '~g', '~Regal 1 Fach 2 LU', '~Küche Vorratsschrank', '~–', '~540', '~–', '~ALDI', chk('', true)] },
 [chk('', false), '~Vollkornmehl, Weizen', '~Mehl & Backen', '~g', '~Regal 1 Fach 3 LU', '~Küche Vorratsschrank', '!1000', '~180', '!60', '~ALDI', chk('', true)],
 [chk('', false), '~Vollkornreis', '~Nudeln & Reis', '~g', '~Regal 1 Fach 4 LU', '~Küche Vorratsschrank', '~500', '~365', '~–', '~dm', chk('', true)],
 [chk('', false), '~Vollkorntoast', '~Brot', '~Scheibe', '~Küche Brotkasten', '~Küche Brotkasten', '~–', '~7', '~5', '~REWE', chk('', true)],
 [chk('', false), '~Vollkorn-Couscous', '~Nudeln & Reis', '~g', '~Regal 1 Fach 4 LU', '~Küche Vorratsschrank', '~–', '~365', '~–', '~dm', chk('', false)],
])}
<div class="row c mt small mut"><span>7 von 87 Lebensmitteln</span><span class="sp"></span><span>Tab/Enter wechselt die Zelle · Strg+Z macht die letzte Änderung rückgängig · Strg+V fügt Zellbereiche ein</span></div>
<div class="note mt">Gelb = bearbeitbare Zelle, kräftig gelb = geändert und noch nicht gespeichert. „Speichern“ sendet alle Änderungen in einer Transaktion (<code>PATCH /api/v1/products</code>); fehlerhafte Zellen werden rot markiert und nichts wird gespeichert.</div>`));

scr('W07', 1280, 880, 'Mengeneinheiten & Umrechnungen', web('md-unit', 'Stammdaten › Mengeneinheiten', `
${head('Mengeneinheiten', btn('＋ Einheit', 'p'))}
<div class="row">
 <div style="width:430px">${tbl(['Bezeichnung', 'Plural', 'Kürzel', 'Art', 'aktiv'], [
  { cls: 'sel', cells: ['<b>Packung</b>', 'Packungen', 'Pck.', 'Gebinde', chk('', true)] },
  ['Gramm', 'Gramm', 'g', 'Gewicht', chk('', true)], ['Kilogramm', 'Kilogramm', 'kg', 'Gewicht', chk('', true)], ['Milliliter', 'Milliliter', 'ml', 'Volumen', chk('', true)],
  ['Liter', 'Liter', 'l', 'Volumen', chk('', true)], ['Stück', 'Stück', 'St.', 'Anzahl', chk('', true)], ['Dose', 'Dosen', 'Ds.', 'Gebinde', chk('', true)],
  ['Esslöffel', 'Esslöffel', 'EL', 'Küchenmaß', chk('', true)], ['Teelöffel', 'Teelöffel', 'TL', 'Küchenmaß', chk('', true)], ['Tasse', 'Tassen', 'Tasse', 'Küchenmaß', chk('', true)],
  ['Knolle', 'Knollen', 'Kn.', 'Anzahl', chk('', true)], ['Zehe', 'Zehen', 'Zehe', 'Anzahl', chk('', true)], ['Bund', 'Bund', 'Bd.', 'Gebinde', chk('', true)], ['Prise', 'Prisen', 'Pr.', 'Küchenmaß', chk('', false)],
 ])}</div>
 <div class="col">
  ${card('Einheit „Packung“', `<div class="row">${inp('Bezeichnung', 'Packung')}${inp('Plural', 'Packungen')}${inp('Kürzel', 'Pck.', 90)}${sel('Art', 'Gebinde', 130)}</div>${inp('Beschreibung', 'Verkaufsverpackung; Inhalt je Lebensmittel bzw. Barcode verschieden', 0)}`)}
  <div class="mt">${card('Umrechnungen mit „Packung“', `<div class="row c mb">${chip('Alle', 'acc')}${chip('Global', 'o')}${chip('Lebensmittel', 'o')}${chip('Barcode', 'o')}<span class="sp"></span>${btn('＋ Umrechnung', 's')}</div>` +
   tbl(['Geltung', 'Lebensmittel', 'Barcode', '>Von', '', '>Nach', ''], [
    [chip('Barcode', 'acc'), 'Penne, Vollkorn', '4311501043271', '1 Packung', '=', '<b>500 g</b>', '✎ ✕'],
    [chip('Barcode', 'acc'), 'Penne, Vollkorn', '8076809529433', '1 Packung', '=', '<b>1.000 g</b>', '✎ ✕'],
    [chip('Lebensmittel', 'cool'), 'Eier', '–', '1 Packung', '=', '<b>10 Stück</b>', '✎ ✕'],
    [chip('Barcode', 'acc'), 'Eier', '4061458012345', '1 Packung', '=', '<b>6 Stück</b>', '✎ ✕'],
    [chip('Lebensmittel', 'cool'), 'Butter', '–', '1 Packung', '=', '<b>250 g</b>', '✎ ✕'],
   ]))}</div>
  <div class="mt">${card('Globale Umrechnungen (alle Einheiten)', tbl(['>Von', '', '>Nach', 'Hinweis'], [
    ['1 kg', '=', '<b>1.000 g</b>', ''], ['1 l', '=', '<b>1.000 ml</b>', ''], ['1 EL', '=', '<b>15 ml</b>', 'Gewicht je Lebensmittel pflegen (z. B. Öl 1 EL = 14 g)'], ['1 TL', '=', '<b>5 ml</b>', ''], ['1 Tasse', '=', '<b>250 ml</b>', ''],
   ]) + `<div class="note mt">Auflösung in dieser Reihenfolge: Barcode → Lebensmittel → übergeordnetes Lebensmittel → global. Umrechnungen gelten in beide Richtungen und werden verkettet (Packung → g → kg).</div>`)}</div>
 </div>
</div>`));

scr('W08', 1280, 700, 'Lagerorte und Behälterarten', web('md-loc', 'Stammdaten › Lagerorte & Behälter', `
${head('Lagerorte', btn('＋ Lagerort', 'p'))}
<div class="row">
 <div class="col">${tbl(['', 'Bezeichnung', 'Typ', 'Beschreibung', '>Sätze', 'Verbrauchsort für', 'aktiv'], [
  ['<span class="drag">⋮⋮</span>', '<b>Kühlschrank</b>', chip('❄ Kühlung', 'cool'), 'Küche', '24', '31 Lebensmittel', chk('', true)],
  ['<span class="drag">⋮⋮</span>', '<b>Gefriertruhe</b>', chip('🧊 Gefrier', 'acc'), 'Keller', '18', '–', chk('', true)],
  { cls: 'sel', cells: ['<span class="drag">⋮⋮</span>', '<b>Küche Vorratsschrank</b>', chip('Normal'), 'angebrochene Ware', '27', '44 Lebensmittel', chk('', true)] },
  ['<span class="drag">⋮⋮</span>', '<b>Speisekammer</b>', chip('Normal'), 'Konserven, Gemüse', '21', '–', chk('', true)],
  ['<span class="drag">⋮⋮</span>', '<b>Regal 1 Fach 1 LU</b>', chip('Normal'), 'Keller, Regal links unten', '6', '–', chk('', true)],
  ['<span class="drag">⋮⋮</span>', '<b>Regal 1 Fach 2 LU</b>', chip('Normal'), 'Nudeln', '9', '–', chk('', true)],
  ['<span class="drag">⋮⋮</span>', '<b>Regal 1 Fach 3 LU</b>', chip('Normal'), 'Mehl, Backen', '8', '–', chk('', true)],
  ['<span class="drag">⋮⋮</span>', '<b>Regal 1 Fach 4 LU</b>', chip('Normal'), 'Reis, Dals, Hülsenfrüchte', '14', '–', chk('', true)],
  ['<span class="drag">⋮⋮</span>', '<b>Küche Brotkasten</b>', chip('Normal'), '', '2', '3 Lebensmittel', chk('', true)],
 ])}</div>
 <div style="width:360px">${card('Lagerort bearbeiten', `${inp('Bezeichnung', 'Küche Vorratsschrank')}${inp('Beschreibung', 'angebrochene Ware')}
  <div class="f"><label>Typ</label><div>${chip('Normal', 'acc')} ${chip('❄ Kühlung', 'o')} ${chip('🧊 Gefrier', 'o')}</div></div>
  <div class="note mb"><b>Kühlung:</b> Bestände zählen zur Resteverwertung, „Kühlen ab“ gilt als erledigt.<br><b>Gefrier:</b> Beim Ein- und Auslagern wird das MHD nach den Regeln des Lebensmittels neu berechnet.</div>
  ${chk('aktiv', true)}<div class="row mt"><span class="sp"></span>${btn('Löschen', 'd')}${btn('Speichern', 'p')}</div>`)}</div>
</div>
<div class="row c mt mb"><h1>Behälterarten</h1><span class="sp"></span>${btn('＋ Behälterart', 'p')}</div>
<div class="row">
 <div class="col">${tbl(['', 'Bezeichnung', '>Leergewicht', '>Inhalt', 'Notiz', '>Sätze', 'aktiv'], [
  ['<span class="drag">⋮⋮</span>', '~Bügelglas 1 l', '~345 g', '~1 l', '~mit Gummiring und Bügel', '12', chk('', true)],
  ['<span class="drag">⋮⋮</span>', '~Bügelglas 0,5 l', '~262 g', '~0,5 l', '~', '7', chk('', true)],
  ['<span class="drag">⋮⋮</span>', '~Schraubglas 720 ml', '~240 g', '~720 ml', '~mit Deckel', '9', chk('', true)],
  ['<span class="drag">⋮⋮</span>', '~Vorratsdose 2,4 l', '~188 g', '~2,4 l', '~Kunststoff, mit Deckel', '5', chk('', true)],
 ])}</div>
 <div style="width:360px"><div class="note">Eine Behälterart steht für alle baugleichen Behälter. Am Bestandssatz gewählt, setzt sie dessen Tara; beim Wiegen gilt Menge = Brutto − Tara.<br><b>Ein Behälter = ein Bestandssatz:</b> Wer zusammenschüttet, bucht „Mischen“.</div></div>
</div>`));

scr('W09', 1280, 760, 'Aktionen, Zustände und Zustandswechsel', web('md-state', 'Stammdaten › Aktionen & Zustände', `
${head('Aktionen & Zustände')}
<div class="row mb">
 <div class="col">${card('Zustände', tbl(['Bezeichnung', 'Anzeige am Lebensmittel', 'Farbe', ''], [
  ['<b>gekocht</b>', 'Ei, gekocht', chip('gekocht', 'acc'), '✎ ✕'], ['<b>aufgetaut</b>', 'Hackfleisch, aufgetaut', chip('aufgetaut', 'cool'), '✎ ✕'],
  ['<b>eingeweicht</b>', 'Kichererbsen, eingeweicht', chip('eingeweicht', 'ok'), '✎ ✕'], ['<b>geschnitten</b>', 'Möhren, geschnitten', chip('geschnitten', 'warn'), '✎ ✕'],
 ]) + `<div class="mt">${btn('＋ Zustand', 's')}</div>`)}</div>
 <div class="col">${card('Aktionen', tbl(['Symbol', 'Bezeichnung', 'führt zu Zustand (Vorschlag)', ''], [
  [ico('🔥'), '<b>Kochen</b>', 'gekocht', '✎ ✕'], [ico('💧'), '<b>Einweichen</b>', 'eingeweicht', '✎ ✕'], [ico('🔪'), '<b>Schneiden</b>', 'geschnitten', '✎ ✕'], [ico('🌡'), '<b>Auftauen</b>', 'aufgetaut', '✎ ✕'],
 ]) + `<div class="mt">${btn('＋ Aktion', 's')}</div>`)}</div>
</div>
${card('Zustandswechsel je Lebensmittel', `<div class="row c mb">${inp('', '<span class="mut">🔍 Lebensmittel filtern …</span>', 240)}<span class="sp"></span>${btn('＋ Zuweisung', 'p s')}</div>` +
 tbl(['Lebensmittel', 'Aktion', 'von Zustand', '', 'nach Zustand', 'neue Haltbarkeit', 'Ziel-Lagerort', '>Mengenfaktor', ''], [
  ['<b>Eier</b>', ico('🔥') + 'Kochen', '<span class="mut">(frisch)</span>', '→', chip('gekocht', 'acc'), 'heute + 14 Tage', '❄ Kühlschrank', '1', '✎ ✕'],
  ['<b>Kichererbsen, getrocknet</b>', ico('💧') + 'Einweichen', '<span class="mut">(frisch)</span>', '→', chip('eingeweicht', 'ok'), 'heute + 2 Tage', '❄ Kühlschrank', '2,0', '✎ ✕'],
  ['<b>Kichererbsen, getrocknet</b>', ico('🔥') + 'Kochen', chip('eingeweicht', 'ok'), '→', chip('gekocht', 'acc'), 'heute + 4 Tage', '❄ Kühlschrank', '1,2', '✎ ✕'],
  ['<b>Hackfleisch, Rind</b>', ico('🌡') + 'Auftauen', '<span class="mut">(frisch)</span>', '→', chip('aufgetaut', 'cool'), 'heute + 1 Tag', '❄ Kühlschrank', '1', '✎ ✕'],
  ['<b>Möhren</b>', ico('🔪') + 'Schneiden', '<span class="mut">(frisch)</span>', '→', chip('geschnitten', 'warn'), 'frühestes von MHD und heute + 3 Tage', '❄ Kühlschrank', '0,9', '✎ ✕'],
 ]) + `<div class="note mt">Eine Aktion steht bei einem Bestandssatz nur zur Verfügung, wenn es für Lebensmittel und aktuellen Zustand eine Zuweisung gibt. Das Lebensmittel bleibt dasselbe, der Bestandssatz bekommt den Zustand, eine eigene Haltbarkeit und wird als „Ei, gekocht“ angezeigt.</div>`)}`));

scr('W10', 1280, 720, 'Einkaufsstätten und Produktgruppen', web('md-store', 'Stammdaten › Einkaufsstätten', `
${head('Einkaufsstätten & Produktgruppen', btn('＋ Einkaufsstätte', 'p'))}
<div class="row">
 <div style="width:420px">${tbl(['', 'Logo', 'Bezeichnung', '>Lebensmittel', 'aktiv'], [
   { cls: 'sel', cells: ['<span class="drag">⋮⋮</span>', logo('A', '#00539f'), '<b>ALDI</b>', '48', chk('', true)] },
   ['<span class="drag">⋮⋮</span>', logo('R', '#cc071e'), '<b>REWE</b>', '17', chk('', true)], ['<span class="drag">⋮⋮</span>', logo('E', '#e0b400'), '<b>EDEKA</b>', '9', chk('', true)],
   ['<span class="drag">⋮⋮</span>', logo('dm', '#5b2a86'), '<b>dm</b>', '8', chk('', true)], ['<span class="drag">⋮⋮</span>', logo('W', '#2e8b57'), '<b>Wochenmarkt</b>', '5', chk('', true)],
  ])}
  <div class="mt">${card('Einkaufsstätte bearbeiten', `<div class="row">${inp('Bezeichnung', 'ALDI')}<div class="f" style="width:130px"><label>Logo (PNG/SVG, max. 256 px)</label><div class="row c"><span class="logo-s" style="background:#00539f;width:44px;height:44px;font-size:18px">A</span>${btn('Ändern', 's')}</div></div></div>${inp('Beschreibung', 'Hauptstraße, freitags')}<div class="row"><span class="sp"></span>${btn('Speichern', 'p')}</div>`)}</div>
 </div>
 <div class="col">${card('Produktgruppen – Reihenfolge auf dem Einkaufszettel', `
  <div class="row c mb">${sel('Reihenfolge für', logo('A', '#00539f') + ' ALDI (eigene Reihenfolge)', 260)}<div class="f">${btn('auf Standardreihenfolge zurücksetzen', 's')}</div><span class="sp"></span><div class="f">${btn('＋ Produktgruppe', 's')}</div></div>
  ${tbl(['', '>#', 'Produktgruppe', '>Lebensmittel', 'Beschreibung', ''], [
   ['<span class="drag">⋮⋮</span>', '1', '<b>Obst & Gemüse</b>', '21', 'Eingangsbereich', '✎'], ['<span class="drag">⋮⋮</span>', '2', '<b>Brot</b>', '3', '', '✎'],
   ['<span class="drag">⋮⋮</span>', '3', '<b>Nudeln & Reis</b>', '9', '', '✎'], ['<span class="drag">⋮⋮</span>', '4', '<b>Konserven</b>', '7', '', '✎'],
   { cls: 'sel', cells: ['<span class="drag">⋮⋮</span>', '5', '<b>Milch & Eier</b>', '11', 'Kühlregal · wird gerade gezogen', '✎'] },
   ['<span class="drag">⋮⋮</span>', '6', '<b>Fleisch</b>', '6', 'Kühlregal', '✎'], ['<span class="drag">⋮⋮</span>', '7', '<b>Tiefkühl</b>', '8', '', '✎'], ['<span class="drag">⋮⋮</span>', '8', '<b>Mehl & Backen</b>', '6', '', '✎'],
   ['<span class="drag">⋮⋮</span>', '9', '<b>Hülsenfrüchte</b>', '10', '', '✎'], ['<span class="drag">⋮⋮</span>', '10', '<b>Haushalt</b>', '6', 'ohne Bestandsführung', '✎'],
  ])}
  <div class="note mt">Die Reihenfolge wird beim Loslassen gespeichert. Es gibt eine Standardreihenfolge und je Einkaufsstätte optional eine eigene (Laufweg im Markt). Web und App zeigen den Einkaufszettel in dieser Reihenfolge.</div>`)}</div>
</div>`));
