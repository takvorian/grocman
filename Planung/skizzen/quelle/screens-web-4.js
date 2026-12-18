// Web wireframes part 4: QR label printing
const LABEL_COLUMNS = 3, LABEL_ROWS = 8, LABEL_WIDTH = 132, LABEL_HEIGHT = 70, USED_LABELS = 3;
const PRINT_LIST = [
  ['Eier', 'Eier M Freiland', 2], ['Mung Dal', 'Mung Dal', 1], ['Rote Linsen', 'Rote Linsen', 1], ['Vollkornreis', 'Vollkornreis', 1],
  ['Penne, Vollkorn', 'Penne Vollkorn', 2], ['Haferflocken, zart', 'Haferflocken zart', 1], ['Kichererbsen, getrocknet', 'Kichererbsen getr.', 1],
  ['Quinoa', 'Quinoa', 1], ['Paniermehl, Vollkorn', 'Paniermehl', 1],
];
const labelBox = (inner, style) => `<div style="width:${LABEL_WIDTH}px;height:${LABEL_HEIGHT}px;box-sizing:border-box;display:flex;flex-direction:column;align-items:center;justify-content:center;${style}">${inner}</div>`;
const printedLabel = (text, seed) => labelBox(`${qr(44, seed)}<div style="font-size:9px;line-height:1.15;margin-top:2px;white-space:nowrap">${text}</div>`, 'border:1px solid #cfd4dc;background:#fff');
const usedLabel = () => labelBox('<span class="small mut">schon benutzt</span>', 'border:1px solid #cfd4dc;background:repeating-linear-gradient(45deg,#eef0f3,#eef0f3 6px,#e2e5ea 6px,#e2e5ea 12px)');
const freeLabel = () => labelBox('', 'border:1px dashed #cfd4dc;background:#fff');

function labelSheet() {
  const texts = PRINT_LIST.flatMap(([, text, copies]) => Array(copies).fill(text));
  const cells = [];
  for (let i = 0; i < LABEL_COLUMNS * LABEL_ROWS; i++) {
    const textIndex = i - USED_LABELS;
    if (i < USED_LABELS) cells.push(usedLabel());
    else if (textIndex < texts.length) cells.push(printedLabel(texts[textIndex], textIndex + 2));
    else cells.push(freeLabel());
  }
  return `<div style="width:${LABEL_COLUMNS * LABEL_WIDTH}px;display:flex;flex-wrap:wrap;box-shadow:0 1px 5px rgba(0,0,0,.25);margin:0 auto">${cells.join('')}</div>`;
}

scr('W27', 1280, 880, 'QR-Etiketten drucken', web('md-label', 'Stammdaten › Etiketten', `
${head('QR-Etiketten drucken', btn('Testdruck (nur Rahmen)') + btn('⬇ PDF erzeugen', 'p'))}
<div class="row">
 <div class="col">
  ${card('Druckliste · 9 Lebensmittel · 11 Etiketten', `<div class="row e mb">${inp('Lebensmittel suchen · Barcode oder QR-Code scannen', '<span class="mut">🔍 Name, Barcode …</span>')}<div class="f">${btn('Hinzufügen nach … ▾')}</div></div>
   <div class="small mut mb">Hinzufügen nach: Produktgruppe · Lagerort · Kennzeichen · ohne Barcode · neu seit Datum · Auswahl aus Bestandsübersicht/Massenpflege</div>
   ${tbl(['Lebensmittel', 'Kurztext fürs Etikett', '>Anzahl', ''], PRINT_LIST.map(([name, text, copies]) =>
    [`<b>${name}</b>`, (name === 'Kichererbsen, getrocknet' ? '!' : '~') + text, '~' + copies, '✕']))}
   <div class="row c mt"><span class="small mut">Der Kurztext wird am Lebensmittel gespeichert. Ohne Kurztext steht der Name unter dem Code.</span><span class="sp"></span>${btn('Liste leeren', 's')}</div>`)}
  <div class="mt">${card('Format', `<div class="row e">${sel('Etikettenformat', 'A4 · 24 Etiketten · 70 × 37 mm')}${inp('Start bei Etikett', '4', 120)}<div class="f">${btn('Formate pflegen …')}</div></div>
   <div class="row">${inp('Blatt', '210 × 297 mm', 0, 'auto')}${inp('Spalten × Zeilen', '3 × 8', 0, 'auto')}${inp('Code', '24 mm', 0, 'auto')}${inp('Text', '2 Zeilen · 7 pt · unter dem Code', 230, 'auto')}</div>
   <div class="small mut">Weitere Formate: 40 Etiketten 52,5 × 29,7 mm · 65 Etiketten 38,1 × 21,2 mm · 21 Etiketten 63,5 × 38,1 mm · A4 Normalpapier zum Ausschneiden · eigene Formate</div>`)}</div>
  <div class="note mt">Startposition: erstes freies Etikett in der Vorschau anklicken – so lassen sich angebrochene Bögen aufbrauchen. Das PDF mit <b>100 % / tatsächlicher Größe</b> drucken; der Testdruck zeigt, ob der Drucker die Etiketten trifft.</div>
 </div>
 <div style="width:440px">${card('Vorschau · Bogen 1 von 1 · 10 Etiketten bleiben frei', labelSheet())}</div>
</div>`));
