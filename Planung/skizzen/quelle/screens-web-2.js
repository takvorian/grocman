// Web wireframes part 2: inventory, shopping, recipes, meal plan, cooking
const selIn = (v, w) => sel('', v, w).replace('class="f"', `class="f" style="margin:0;width:${w}px"`);

scr('W11', 1280, 640, 'Inventur', web('inv', 'Inventur › Nr. 12', `
${head('Inventur Nr. 12 ' + chip('offen', 'warn'), btn('Pausieren') + btn('Abbrechen', 'd') + btn('Abschließen & buchen', 'p'))}
<div class="row">
 <div style="width:250px">
  ${card('Umfang', `<div class="f"><label>Art</label><div>${chip('Lagerort', 'acc')} ${chip('Lebensmittel', 'o')} ${chip('Produktgruppe', 'o')}</div></div>
   ${sel('Lagerort', 'Regal 1 Fach 4 LU')}<div class="small mut">gestartet 18.12. 11:40 · andreas</div>
   <div class="mt small">5 von 14 gezählt</div><div class="bar"><i style="width:36%"></i></div>
   <div class="mt">${chk('nur offene zeigen', false)}</div>`)}
  <div class="mt">${card('Inventuren', `<div class="small"><div class="row"><span class="col b">Nr. 12 · Regal 1 Fach 4 LU</span>${chip('offen', 'warn')}</div><div class="row mt"><span class="col">Nr. 11 · Kühlschrank</span>${chip('gebucht', 'ok')}</div><div class="row mt"><span class="col">Nr. 10 · Gruppe Konserven</span>${chip('gebucht', 'ok')}</div></div><div class="mt">${btn('＋ Neue Inventur', 's')}</div>`)}</div>
 </div>
 <div class="col">
  ${tbl(['Lebensmittel', 'Bestandssatz', '>Soll', '>Ist', 'Einh.', '>Brutto', '>Tara', '>Differenz', 'Status', ''], [
   ['<b>Mung Dal</b>', 'MHD 31.12.2027 · geöffnet', '850', '!790', 'g', '~1.135', '~345', '<span class="bad b">−60</span>', chip('gezählt', 'ok'), '↶'],
   ['<b>Chana Dal</b>', 'MHD 30.06.2027', '500', '!500', 'g', '~–', '~–', '0', chip('gezählt', 'ok'), '↶'],
   ['<b>Rote Linsen</b>', 'MHD 31.03.2027 · geöffnet', '320', '!410', 'g', '~755', '~345', '<span class="ok b">+90</span>', chip('gezählt', 'ok'), '↶'],
   ['<b>Rote Linsen</b>', 'MHD 31.10.2027', '500', '!0', 'g', '~–', '~–', '<span class="bad b">−500</span>', chip('fehlt', 'bad'), '↶'],
   ['<b>Basmatireis</b>', 'MHD 02/2028', '1.000', '!1.000', 'g', '~–', '~–', '0', chip('gezählt', 'ok'), '↶'],
   { cls: 'sel', cells: ['<b>Vollkornreis</b>', 'MHD 11/2027 · geöffnet', '640', '~<span class="mut">Ist …</span>', 'g', '~<span class="mut">Brutto</span>', '~345', '', chip('offen'), btn('=', 's') + btn('∅', 's')] },
   ['<b>Kichererbsen, getr.</b>', 'MHD 09/2027', '500', '~', 'g', '~', '~–', '', chip('offen'), btn('=', 's') + btn('∅', 's')],
   ['<b>Kidneybohnen, getr.</b>', 'MHD 05/2027', '250', '~', 'g', '~', '~–', '', chip('offen'), btn('=', 's') + btn('∅', 's')],
   ['<b>Quinoa</b>', 'MHD 01/2028', '400', '~', 'g', '~', '~–', '', chip('offen'), btn('=', 's') + btn('∅', 's')],
   ['<b>Couscous</b> ' + chip('neu erfasst', 'acc'), 'MHD 08/2027 · Fund', '0', '!250', 'g', '~–', '~–', '<span class="ok b">+250</span>', chip('gezählt', 'ok'), '↶'],
  ])}
  <div class="row c mt">${btn('＋ Nicht erfassten Bestand hinzufügen', 's')}<span class="sp"></span><span class="small mut">Differenzen bisher: −560 g / +340 g · Buchungsschlüssel</span>${selIn('Zählkorrektur', 150)}</div>
  <div class="note mt">„=“ übernimmt das Soll, „∅“ meldet „nicht da“. Brutto − Tara = Ist. Die Tara wird am Bestandssatz gemerkt (Behälter), Vorschlag aus dem Lebensmittel. Während einer offenen Inventur sind Buchungen auf die betroffenen Bestandssätze weiter möglich; das Soll wird beim Zählen neu gelesen. Erst „Abschließen &amp; buchen“ erzeugt die Korrekturbuchungen.</div>
 </div>
</div>`));

scr('W12', 1280, 800, 'Einkaufszettel', web('shop', 'Einkauf › Einkaufszettel', `
${head(`<span class="row c">Einkaufszettel <span style="font-size:13px;font-weight:400">${selIn('Wocheneinkauf 19.12. · offen', 250)}</span></span>`, btn('🗓 Aus Wochenplan') + btn('▼ Unter Mindestbestand') + btn('🗄 Archiv') + btn('✔ Einkauf verbuchen', 'p'))}
<div class="row">
 <div class="col">
  ${tabs(['Alle (23)', logo('A', '#00539f') + ' ALDI (14)', logo('R', '#cc071e') + ' REWE (5)', logo('dm', '#5b2a86') + ' dm (2)', logo('W', '#2e8b57') + ' Wochenmarkt (2)', 'ohne Zuordnung (0)'], 1)}
  <div class="row e mb">${inp('Lebensmittel oder freier Text', '<span class="mut">🔍 z. B. „Möhren“ oder Barcode …</span>')}${inp('Menge', '1', 70)}${sel('Einheit', 'Stück', 100)}<div class="f">${btn('＋ Auf den Zettel', 'p')}</div></div>
  ${tbl(['', '>Menge', 'Lebensmittel', 'Hinweis', '>Bestand', 'Quelle', ''], [
   'Obst & Gemüse · 3 offen',
   [chk('', false), '− <b>1 kg</b> ＋', '<b>Möhren</b>', '', '450 g', chip('Wochenplan', 'acc'), '⇄ ✎ ✕'],
   [chk('', false), '− <b>800 g</b> ＋', '<b>Spitzkohl</b>', '', '0', chip('Wochenplan', 'acc'), '⇄ ✎ ✕'],
   [chk('', false), '− <b>3 Stück</b> ＋', '<b>Paprika, rot</b>', '', '0', chip('Wochenplan', 'acc'), '⇄ ✎ ✕'],
   [chk('', true), '<s class="mut">1 Bund</s>', '<s class="mut">Petersilie</s>', '', '0', chip('manuell'), '⇄ ✎ ✕'],
   'Nudeln & Reis · 1 offen',
   [chk('', false), '− <b>2 Packungen</b> ＋ <span class="mut small">1.000 g</span>', '<b>Penne, Vollkorn</b>', 'Abend Sa + Di', '250 g', chip('Wochenplan', 'acc'), '⇄ ✎ ✕'],
   'Konserven · 2 offen',
   [chk('', false), '− <b>3 Dosen</b> ＋', '<b>Gehackte Tomaten</b>', '', '2 Dosen', chip('Mindestbestand', 'warn'), '⇄ ✎ ✕'],
   [chk('', false), '− <b>1 Dose</b> ＋', '<b>Kidneybohnen</b>', '', '0', chip('Wochenplan', 'acc'), '⇄ ✎ ✕'],
   'Milch & Eier · 2 offen',
   [chk('', false), '− <b>10 Stück</b> ＋', '<b>Eier</b>', '', '13 Stück', chip('manuell'), '⇄ ✎ ✕'],
   [chk('', false), '− <b>500 g</b> ＋', '<b>Skyr</b>', '', '0', chip('Wochenplan', 'acc'), '⇄ ✎ ✕'],
   'Haushalt · 1 offen',
   [chk('', false), '− <b>1</b> ＋', '<b>Waschmittel</b> <span class="mut small">freier Text</span>', '', '–', chip('manuell'), '⇄ ✎ ✕'],
  ])}
  <div class="small mut mt">⇄ verschiebt die Position (ganz oder teilweise) zu einer anderen Einkaufsstätte · Gruppen in der für ALDI gespeicherten Reihenfolge · Abgehaktes rutscht ans Gruppenende</div>
 </div>
 <div style="width:330px">
  ${card('Vor dem Einkauf prüfen (3)', `<div class="small mut mb">Zutaten der Woche, deren Bestand unsicher ist (nicht geführt, nicht umrechenbar oder nur noch 1 angebrochenes Stück).</div>
   <h3>❄ Kühlschrank</h3>
   <div class="li"><div class="col"><div class="b">Rote Currypaste · 1 Glas</div><div class="small mut">Curry Mi: 2 EL</div></div>${btn('fehlt', 's')}${btn('ist da', 's')}</div>
   <div class="li"><div class="col"><div class="b">Senf · 1 Glas</div><div class="small mut">Dressing Mi: 1 TL · 1 Stück, geöffnet</div></div>${btn('fehlt', 's')}${btn('ist da', 's')}</div>
   <h3>Vorrat</h3>
   <div class="li"><div class="col"><div class="b">Olivenöl · 1 Flasche</div><div class="small mut">Woche: 6 EL · nicht geführt</div></div>${btn('fehlt', 's')}${btn('ist da', 's')}</div>`)}
  <div class="mt">${card('Zusammenfassung', `<div class="small"><div class="row"><span class="col mut">Positionen offen / erledigt</span><b>22 / 1</b></div><div class="row"><span class="col mut">geschätzter Betrag</span><b>≈ 46,80 €</b></div><div class="row"><span class="col mut">zuletzt geändert</span><b>12:31 · App</b></div></div>`)}</div>
 </div>
</div>`));

scr('W13', 1280, 700, 'Einkauf verbuchen', web('shop', 'Einkauf › Einkaufszettel › Verbuchen', `
${head('Einkauf verbuchen · Wocheneinkauf 19.12.', btn('Zurück zum Zettel') + btn('6 Positionen buchen', 'p'))}
<div class="row c mb">${sel('Einkaufsdatum', '19.12.2026', 150)}${sel('Buchungsschlüssel', 'Wocheneinkauf', 170)}<div class="f">${btn('📷 Barcode scannen (ordnet Zeile zu, setzt Packungsgröße)')}</div><span class="sp"></span><div class="f small mut">Vorschläge: Standard-Lagerort, Menge vom Zettel, MHD = heute + MHD-Tage</div></div>
${tbl(['', 'Lebensmittel', '>Zettel', '>Ist-Menge', 'Einheit', 'Lagerort', 'MHD', 'Kühlen ab', '>Preis', 'Stätte'], [
 'Abgehakt – wird gebucht',
 [chk('', true), '<b>Möhren</b>', '1 kg', '~1', '~kg <span class="mut small">= 1.000 g</span>', '~❄ Kühlschrank', '~02.01.2027', '–', '~0,99 €', logo('A', '#00539f')],
 [chk('', true), '<b>Penne, Vollkorn</b>', '2 Pck.', '!1', '~Packung <span class="mut small">= 1.000 g · Barcode 8076…</span>', '~Regal 1 Fach 2 LU', '~10.06.2028', '–', '~1,79 €', logo('A', '#00539f')],
 [chk('', true), '<b>Eier</b>', '10 St.', '~10', '~Stück', '~Küche Vorratsschrank', '~12.01.2027', '~02.01.2027', '~2,19 €', logo('A', '#00539f')],
 [chk('', true), '<b>Hackfleisch, Rind</b>', '400 g', '!800', '~g', '!🧊 Gefriertruhe', '!19.03.2027 <span class="mut small">eingefroren</span>', '–', '~6,58 €', logo('A', '#00539f')],
 [chk('', true), '<b>Skyr</b>', '500 g', '~500', '~g', '~❄ Kühlschrank', '~08.01.2027', '–', '~1,29 €', logo('A', '#00539f')],
 [chk('', true), '<b>Gehackte Tomaten</b>', '3 Dosen', '~3', '~Dose', '~Speisekammer', '~31.12.2028', '–', '~1,77 €', logo('A', '#00539f')],
 'Abgehakt – ohne Lebensmittelstamm',
 [chk('', false), '<b>Waschmittel</b> <span class="mut small">freier Text</span>', '1', '', '', '<span class="mut">wird nicht gebucht</span>', '', '', '', logo('dm', '#5b2a86') + ' ' + btn('＋ anlegen', 's')],
 'Nicht abgehakt – bleibt offen',
 [chk('', false), '<span class="mut">Spitzkohl</span>', '800 g', '', '', '<span class="mut">nicht bekommen</span>', '', '', '', logo('A', '#00539f')],
])}
<div class="row c mt">${chk('offene Positionen auf einen neuen Einkaufszettel übertragen', true)}${chk('diesen Zettel danach archivieren', true)}<span class="sp"></span><span class="small mut">Summe 14,61 €</span></div>
<div class="note mt">Jede Zeile lässt sich teilen (z. B. 800 g Hack: 400 g Kühlschrank, 400 g Gefriertruhe). Kräftig gelb = vom Vorschlag abweichend. Die Buchung erzeugt je Zeile einen Bestandssatz und einen Journaleintrag „Einkauf“.</div>`));

scr('W14', 1280, 640, 'Rezeptbibliothek', web('rec', 'Rezepte › Bibliothek', `
${head('Rezepte', btn('⚠ Offene Zuordnungen (7)') + btn('⤒ Importieren') + btn('＋ Rezept', 'p'))}
<div class="card mb"><div class="row e">${inp('Suche', '<span class="mut">Titel, Zutat …</span>', 240)}${sel('Art', 'Sammlung', 130)}${sel('Sortierung', 'zuletzt gekocht', 160)}
 <div class="f" style="flex:1"><label>Kategorien</label><div>${chip('Alle', 'acc')} ${chip('Indisch', 'o')} ${chip('Pasta', 'o')} ${chip('Suppe', 'o')} ${chip('Salat', 'o')} ${chip('Backen', 'o')} ${chip('Frühstück', 'o')} ${chip('+17', 'o')}</div></div>
 <div class="f">${chk('nur mit Bestand kochbar', false)}</div></div></div>
${tbl(['Titel', 'Kategorien', '>Port.', '>kcal/Port.', 'Zutaten vorrätig', 'Varianten', 'zuletzt gekocht', ''], [
 ['<b>Mung Dal mit Spinat</b>', chip('Indisch') + ' ' + chip('Dal'), '4', '410', '<span class="ok b">9 / 9</span>', '2', '11.12.2026', '🍳 ✎'],
 ['<b>Aloo Gobi Masala</b>', chip('Indisch'), '4', '330', '<span class="warn b">7 / 9</span> <span class="small mut">Blumenkohl, Koriander</span>', '1', '02.12.2026', '🍳 ✎'],
 ['<b>Vollkorn-Penne mit Hähnchen</b>', chip('Pasta'), '4', '520', '<span class="warn b">8 / 9</span> <span class="small mut">Hähnchenbrust abgelaufen</span>', '–', '27.11.2026', '🍳 ✎'],
 ['<b>Linsensuppe</b>', chip('Suppe'), '6', '290', '<span class="ok b">8 / 8</span>', '–', '20.11.2026', '🍳 ✎'],
 ['<b>Shakshuka</b>', chip('Frühstück'), '2', '380', '<span class="ok b">7 / 7</span>', '–', '14.11.2026', '🍳 ✎'],
 ['<b>Chili sin Carne</b>', chip('Eintopf'), '6', '360', '<span class="bad b">5 / 10</span>', '1', '–', '🍳 ✎'],
 ['<b>Bananenbrot</b> <span class="mut small">⚠ 2 Zutaten ohne Zuordnung</span>', chip('Backen'), '12', '210', '<span class="mut">unbekannt</span>', '–', '–', '🍳 ✎'],
])}
<div class="row c mt small mut"><span>142 Rezepte</span><span class="sp"></span><span>‹ 1 2 3 … 15 ›</span></div>`));

const dur = v => `<span style="white-space:nowrap;display:inline-flex;align-items:center;gap:4px">⏱ <span class="in" style="width:44px;min-height:22px">${v}</span> Min.</span>`;
scr('W15', 1280, 1050, 'Rezept bearbeiten', web('rec', 'Rezepte › Mung Dal mit Spinat › Bearbeiten', `
${head('Mung Dal mit Spinat', btn('Variante ableiten') + btn('Abbrechen') + btn('Speichern', 'p'))}
<div class="card mb"><div class="row">${inp('Titel', 'Mung Dal mit Spinat')}${inp('Portionen', '4', 80)}${inp('kcal / Port.', '410', 90)}${inp('Eiweiß g', '24', 70)}${inp('KH g', '52', 70)}${inp('Fett g', '9', 70)}${inp('Kategorien', chip('Indisch') + ' ' + chip('Dal') + ' <span class="mut">＋</span>', 220)}</div>
 <div class="row">${inp('Beschreibung', 'Mildes Dal, gut zum Vorkochen.')}${inp('Quelle', 'https://shibaskitchen.de/mung-dal …', 330)}${sel('Ergebnis einlagern als (optional)', '–', 220)}</div></div>
<div class="row">
 <div style="width:590px">${card('Zutaten', tbl(['', '>Menge', 'Einh.', 'Zutat (Rezepttext)', 'Lebensmittel', 'Notiz'], [
   ['<span class="drag">⋮⋮</span>', '~200', '~g', '~Mung Dal', chip('Mung Dal', 'ok'), '~gewaschen'],
   ['<span class="drag">⋮⋮</span>', '~2', '~Stück', '~Zwiebeln', chip('Zwiebeln', 'ok') + ' <span class="mut small">≈ 160 g</span>', '~'],
   ['<span class="drag">⋮⋮</span>', '~2', '~Zehe', '~Knoblauch', chip('Knoblauch', 'ok'), '~'],
   ['<span class="drag">⋮⋮</span>', '~250', '~g', '~Blattspinat', chip('Spinat', 'ok'), '~frisch oder TK'],
   ['<span class="drag">⋮⋮</span>', '~1', '~Dose', '~gehackte Tomaten', chip('Gehackte Tomaten', 'ok'), '~'],
   ['<span class="drag">⋮⋮</span>', '~2', '~Stück', '~Eier, hart gekocht', chip('Eier', 'ok') + ' ' + chip('gekocht', 'acc'), '~zum Servieren'],
   ['<span class="drag">⋮⋮</span>', '~1', '~TL', '~Kurkuma', chip('ohne Lebensmittel', 'o'), '~'],
   ['<span class="drag">⋮⋮</span>', '~1', '~TL', '~Salz', chip('ohne Lebensmittel', 'o'), '~'],
   ['<span class="drag">⋮⋮</span>', '~1', '~EL', '~Ghee', chip('nicht zugeordnet', 'warn') + ' ' + btn('▾', 's') + btn('＋', 's'), '~'],
  ]) + `<div class="mt">${btn('＋ Zutat', 's')} <span class="small mut">„▾“ ordnet zu, „＋“ öffnet die Lebensmittel-Neuanlage mit vorbelegtem Namen und kehrt nach dem Speichern hierher zurück. Ein Zustand am Lebensmittel („gekocht“) verlangt Bestand in diesem Zustand.</span></div>`)}</div>
 <div class="col">${card('Schritte', `
  <div class="step"><span class="drag">⋮⋮</span><span class="num">1</span><div class="col w"><div class="in ta">Vorbereiten: {{2}} Zwiebeln fein würfeln, {{2}} Knoblauchzehen pressen.</div><div class="row c wrap mt small">${chip('Zwiebeln · ganz', 'acc')}${chip('Knoblauch · ganz', 'acc')}<span class="mut">＋ Zutat</span><span class="sp"></span>${dur('–')}</div></div><span class="mut">✕</span></div>
  <div class="step"><span class="drag">⋮⋮</span><span class="num">2</span><div class="col w"><div class="in ta">Vorbereiten: {{200 g}} Mung Dal waschen, bis das Wasser klar bleibt.</div><div class="row c wrap mt small">${chip('Mung Dal · ganz', 'acc')}<span class="mut">＋ Zutat</span><span class="sp"></span>${dur('–')}</div></div><span class="mut">✕</span></div>
  <div class="step"><span class="drag">⋮⋮</span><span class="num">3</span><div class="col w"><div class="in ta">{{1 EL}} Ghee erhitzen, Zwiebeln und Knoblauch glasig dünsten, {{1 TL}} Kurkuma und {{½ TL}} vom Salz zugeben.</div><div class="row c wrap mt small">${chip('Ghee · ganz', 'acc')}${chip('Kurkuma · ganz', 'acc')}${chip('Salz · 0,5 TL', 'warn')}${chip('Zwiebeln · nur Verweis', 'o')}<span class="sp"></span>${dur('5')}</div></div><span class="mut">✕</span></div>
  <div class="step"><span class="drag">⋮⋮</span><span class="num">4</span><div class="col w"><div class="in ta">Dal, Tomaten und 600 ml Wasser zugeben, zugedeckt köcheln lassen.</div><div class="row c wrap mt small">${chip('Gehackte Tomaten · ganz', 'acc')}${chip('Mung Dal · nur Verweis', 'o')}<span class="sp"></span>${dur('25')}</div></div><span class="mut">✕</span></div>
  <div class="step"><span class="drag">⋮⋮</span><span class="num">5</span><div class="col w"><div class="in ta">{{250 g}} Spinat unterheben, mit dem restlichen Salz abschmecken, mit den Eiern servieren.</div><div class="row c wrap mt small">${chip('Spinat · ganz', 'acc')}${chip('Salz · Rest', 'warn')}${chip('Eier · ganz', 'acc')}<span class="sp"></span>${dur('3')}</div></div><span class="mut">✕</span></div>
  ${btn('＋ Schritt', 's')}
  <div class="note mt">Je Schritt und Zutat: „ganz“, eine Teilmenge, „Rest“ oder „nur Verweis“ (wird angezeigt, bucht aber nichts). Vorschlag beim Anlegen: erste Nennung „ganz“, spätere „nur Verweis“. {{…}} markiert Mengen, die mit den Portionen wachsen.</div>`)}</div>
</div>`));

scr('W16', 1280, 720, 'Rezeptimport und offene Zutaten-Zuordnungen', web('rec', 'Rezepte › Import', `
${head('Rezeptimport')}
<div class="row mb">
 <div class="col">${card('Von Webseite', `<div class="row e">${inp('Adresse (schema.org-Rezept, z. B. Chefkoch)', 'https://www.chefkoch.de/rezepte/…')}<div class="f">${btn('Importieren', 'p')}</div></div>`)}</div>
 <div class="col">${card('Text einfügen', `<div class="row e">${inp('Rezepttext', '<span class="mut">Zutaten und Zubereitung hier einfügen …</span>')}<div class="f">${btn('Erkennen')}</div></div>`)}</div>
 <div style="width:330px">${card('PDF / Screenshot', `<div class="small">Über Claude Code: Datei lesen, JSON nach <code>schema/recipe.schema.json</code> erzeugen und per <code>POST /api/v1/recipes</code> senden.</div>`)}</div>
</div>
${card('Offene Zutaten-Zuordnungen (7 Zutaten in 5 Rezepten)', `
 <div class="row c mb">${chip('Alle 7', 'acc')}${chip('mit Vorschlag 4', 'o')}${chip('ohne Vorschlag 3', 'o')}<span class="sp"></span>${btn('Alle Vorschläge ≥ 90 % übernehmen', 's')}</div>
 ${tbl(['Zutat (Rezepttext)', 'kommt vor in', 'Vorschlag', 'Zuordnung', ''], [
  ['<b>Ghee</b> <span class="mut small">EL</span>', '3 Rezepte <span class="mut small">Mung Dal …, Aloo Gobi …</span>', '<span class="mut">kein Treffer</span>', selIn('Lebensmittel wählen …', 220), btn('＋ Lebensmittel anlegen', 's') + btn('ohne Lebensmittel', 's')],
  ['<b>Karotten</b> <span class="mut small">g, Stück</span>', '2 Rezepte', chip('Möhren · 94 %', 'ok'), selIn('Möhren', 220), btn('✓ Übernehmen', 'p s') + btn('ohne Lebensmittel', 's')],
  ['<b>Passierte Tomaten</b> <span class="mut small">ml</span>', '1 Rezept', chip('Passata · 91 %', 'ok'), selIn('Passata', 220), btn('✓ Übernehmen', 'p s') + btn('ohne Lebensmittel', 's')],
  ['<b>reife Bananen</b> <span class="mut small">Stück</span>', '1 Rezept <span class="mut small">Bananenbrot</span>', chip('Bananen · 88 %', 'warn'), selIn('Bananen', 220), btn('✓ Übernehmen', 'p s') + btn('ohne Lebensmittel', 's')],
  ['<b>Backnatron</b> <span class="mut small">TL</span>', '1 Rezept <span class="mut small">Bananenbrot</span>', '<span class="mut">kein Treffer</span>', selIn('Lebensmittel wählen …', 220), btn('＋ Lebensmittel anlegen', 's') + btn('ohne Lebensmittel', 's')],
  ['<b>Garam Masala</b> <span class="mut small">TL</span>', '4 Rezepte', '<span class="mut">kein Treffer</span>', selIn('Lebensmittel wählen …', 220), btn('＋ Lebensmittel anlegen', 's') + btn('ohne Lebensmittel', 's')],
  ['<b>Zwiebel, rot</b> <span class="mut small">Stück</span>', '1 Rezept', chip('Zwiebeln · 72 %', 'warn'), selIn('Zwiebeln', 220), btn('✓ Übernehmen', 'p s') + btn('＋ anlegen', 's')],
 ])}
 <div class="note mt">Eine Zuordnung gilt für alle Rezepte mit dieser Schreibweise und wird als Alias gemerkt: künftige Importe ordnen „Karotten“ selbst zu. „Ohne Lebensmittel“ lässt die Zutat als freien Text stehen (kein Bestand, keine Abbuchung) – auch das wird gemerkt.</div>`)}`));

const cell = (t, sub, c) => `<div class="b">${t}</div>${sub ? `<span class="small mut">${sub}</span>` : ''}${c ? '<br>' + c : ''}`;
const rest = (t, from) => `<div class="mut">↻ Rest<br>${t}</div><span class="small mut">von ${from}</span>`;
const add = '<span class="mut">＋</span>';
scr('W17', 1280, 700, 'Wochenplan', web('plan', 'Wochenplan › 19.12.–25.12.2026', `
${head('Wochenplan · Sa 19.12. – Fr 25.12.2026 <span class="mut small">v113</span>', btn('‹') + btn('Diese Woche') + btn('›') + btn('⎘ Woche kopieren') + btn('🛒 Einkaufszettel erzeugen', 'p'))}
<div class="row">
 <div class="col">${tbl(['', 'Sa 19.12.', 'So 20.12.', 'Mo 21.12.', 'Di 22.12.', 'Mi 23.12.', 'Do 24.12.', 'Fr 25.12.'], [
  ['<b>Frühstück</b>', cell('Shakshuka', '4 Port.'), cell('Pancakes', '4 Port.'), add, add, add, add, add],
  ['<b>Mittag</b>', cell('Linsensuppe', '6 Port.', chip('vorrätig', 'ok')), rest('Linsensuppe', 'Sa'), cell('Mung Dal<br>mit Spinat', '2 Port.', chip('vorrätig', 'ok')), rest('Mung Dal', 'Mo'), cell('Salat mit<br>Feta', '1 Port.', chip('1 fehlt', 'warn')), add, rest('Curry', 'Mi')],
  ['<b>Snack</b>', cell('Skyr mit<br>Heidelbeeren'), cell('Apfel, Nüsse'), cell('Skyr mit<br>Heidelbeeren'), cell('Ei, gekocht', '', chip('Kühlung', 'cool')), cell('Apfel, Nüsse'), add, add],
  ['<b>Abend</b>', cell('Vollkorn-Penne<br>mit Hähnchen', '4 Port.', chip('1 fehlt', 'warn')), cell('Brotzeit', 'freier Text'), cell('Chili sin<br>Carne', '6 Port.', chip('5 fehlen', 'bad')), rest('Chili', 'Mo'), cell('Rotes Curry', '4 Port.', chip('3 fehlen', 'warn')), cell('Raclette', 'freier Text'), rest('Chili', 'Mo')],
 ])}
 <div class="row mt">
  <div class="col">${card('Bedarf der Woche', `<div class="small"><div class="row"><span class="col mut">Zutaten gesamt</span><b>41</b></div><div class="row"><span class="col mut">davon vorrätig</span><b class="ok">27</b></div><div class="row"><span class="col mut">fehlen (→ Einkaufszettel)</span><b class="warn">11</b></div><div class="row"><span class="col mut">vor dem Einkauf prüfen</span><b>3</b></div></div>`)}</div>
  <div class="col">${card('Verbraucht ablaufende Vorräte', `<div class="small">Spinat (MHD 20.12.) → Mo Mittag · Schmand (19.12.) → Sa Abend · Feta, geöffnet → Mi Mittag<br><span class="mut">Noch offen: Hähnchenbrust (Verbrauchsdatum überschritten → entsorgen)</span></div>`)}</div>
 </div></div>
 <div style="width:250px">${card('Rezept einplanen', `${inp('', '<span class="mut">🔍 Rezept suchen …</span>')}
  <div class="li"><span class="drag">⋮⋮</span><div class="col"><div class="b">Aloo Gobi Masala</div><div class="small mut">4 Port. · 7/9 vorrätig</div></div></div>
  <div class="li"><span class="drag">⋮⋮</span><div class="col"><div class="b">Linsensuppe</div><div class="small mut">6 Port. · alles vorrätig</div></div></div>
  <div class="li"><span class="drag">⋮⋮</span><div class="col"><div class="b">Shakshuka</div><div class="small mut">2 Port. · alles vorrätig</div></div></div>
  <div class="small mut">Rezept in eine Zelle ziehen. Klick auf eine Zelle: Portionen, „Rest von …“, freier Text, Kochen starten, entfernen.</div>
  <div class="mt">${chk('Vorschläge nach Resteverwertung sortieren', true)}</div>`)}</div>
</div>`));

scr('W18', 1280, 800, 'Kochen', web('plan', 'Wochenplan › Mo 21.12. › Mittag › Kochen', `
${head('Mung Dal mit Spinat <span class="mut small">Mo 21.12. · Mittag</span>', `<span class="row c">Portionen ${btn('−', 's')}<b style="font-size:16px">2</b>${btn('＋', 's')}</span>` + btn('📝 Notiz') + btn('Abbrechen') + btn('✔ Rezept abschließen', 'p'))}
<div class="bar mb"><i style="width:40%"></i></div>
<div class="row">
 <div style="width:440px">${card('Zutaten · 2 Portionen', tbl(['Zutat', '>Menge', '>Bestand', ''], [
   ['<s class="mut">Zwiebeln</s> ' + chip('gebucht', 'ok'), '<s class="mut">1 Stück</s>', '660 g', ico(ACT.undo)],
   ['<s class="mut">Knoblauch</s> ' + chip('gebucht', 'ok'), '<s class="mut">1 Zehe</s>', '9 Zehen', ico(ACT.undo)],
   ['<s class="mut">Mung Dal</s> ' + chip('gebucht', 'ok'), '<s class="mut">100 g</s>', '690 g', ico(ACT.undo)],
   { cls: 'sel', cells: ['<b>Ghee</b>', '<b>0,5 EL</b>', '<span class="mut">≈ 180 g</span>', acts('consume', 'open', 'spoil')] },
   { cls: 'sel', cells: ['<b>Kurkuma</b> <span class="mut small">ohne Bestand</span>', '<b>0,5 TL</b>', '–', ''] },
   { cls: 'sel', cells: ['<b>Salz</b> <span class="mut small">ohne Bestand</span>', '<b>0,5 TL</b>', '–', ''] },
   ['Gehackte Tomaten', '0,5 Dose', '2 Dosen', acts('consume', 'open', 'spoil')],
   ['Spinat <span class="warn small">MHD 20.12.</span>', '125 g', '250 g', acts('consume', 'open', 'spoil', 'state')],
  ]) + `<div class="small mut mt">${ACT.consume} jetzt abbuchen · ${ACT.open} öffnen und an den Verbrauchsort umlagern · ${ACT.spoil} Verderb · ${ACT.state} Zustand ändern. Hier Gebuchtes wird beim Schrittabschluss nicht noch einmal gebucht.</div>`)}</div>
 <div class="col">
  <div class="step done"><span class="num">✓</span><div class="col w">Vorbereiten: <b>1</b> Zwiebel fein würfeln, <b>1</b> Knoblauchzehe pressen.</div></div>
  <div class="step done"><span class="num">✓</span><div class="col w">Vorbereiten: <b>100 g</b> Mung Dal waschen, bis das Wasser klar bleibt.</div></div>
  <div class="step cur"><span class="num">3</span><div class="col w"><div style="font-size:17px;line-height:1.45"><b>½ EL</b> Ghee erhitzen, Zwiebeln und Knoblauch glasig dünsten, <b>½ TL</b> Kurkuma und <b>¼ TL</b> vom Salz zugeben.</div>
   <div class="card mt" style="background:#faf6fc"><h3>Beim Abschluss wird gebucht</h3>
    <div class="row c"><span class="col w"><b>Ghee</b> · 7 g <span class="mut small">(0,5 EL) aus „Küche Vorratsschrank“, geöffnet, MHD 03/2027</span></span>${btn('ändern', 's')}${btn('nicht buchen', 's')}</div>
    <div class="small mut">Kurkuma, Salz: ohne Lebensmittel – keine Buchung.</div></div>
   <div class="row c mt">${btn('⏱ 5 Min.')}${btn('📝 Notiz')}<span class="sp"></span>${btn('‹')}${btn('✔ Schritt abschließen', 'p')}</div></div></div>
  <div class="step"><span class="num">4</span><div class="col w">Dal, Tomaten und 300 ml Wasser zugeben, zugedeckt köcheln lassen. <span class="mut small">⏱ 25 Min.</span></div></div>
  <div class="step"><span class="num">5</span><div class="col w"><b>125 g</b> Spinat unterheben, mit dem restlichen Salz abschmecken. <span class="mut small">⏱ 3 Min.</span></div></div>
 </div>
 <div style="width:205px">
  <h3>Timer</h3>
  <div class="timer"><div class="row c"><span class="col small b">Reis (Reiskocher)</span><span class="mut">✕</span></div><div class="t">12:48</div><div class="bar mb"><i style="width:36%"></i></div>${btn('⏸ Pause', 's')} ${btn('↺ Reset', 's')}</div>
  <div class="timer ring"><div class="row c"><span class="col small b">Eier kochen 🔔</span><span class="mut">✕</span></div><div class="t bad">00:00</div><div class="small mb">abgelaufen vor 0:20 · <u>zum Schritt</u></div>${btn('Stopp', 's p')} ${btn('+1 Min.', 's')}</div>
  <div class="timer" style="border-style:dashed"><div class="row c">${inp('', '<span class="mut">Name</span>')}${inp('', '05:00', 70)}</div>${btn('▶ Start', 's')}</div>
  <div class="small mut">Timer laufen weiter, wenn man die Seite wechselt oder neu lädt. Ablauf: Ton + Browser-Benachrichtigung; Klick springt zum Schritt.</div>
 </div>
</div>`));
