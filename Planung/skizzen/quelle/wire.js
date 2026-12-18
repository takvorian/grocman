// GrocMan wireframe helpers. Screens register themselves with scr(id, width, height, title, html).
const S = {};
function scr(id, w, h, title, html) { S[id] = { w, h, title, html }; }

const NAV = [
  ['start', '🏠 Start'], ['stock', '📦 Bestand'], ['book', '↔ Buchen'], ['shop', '🛒 Einkauf'], ['inv', '📋 Inventur'],
  ['rec', '📖 Rezepte'], ['plan', '🗓 Wochenplan'], ['jour', '🧾 Journal'], ['-'],
  ['md', '🗂 Stammdaten'], ['md-prod', 'Lebensmittel', 1], ['md-unit', 'Mengeneinheiten', 1], ['md-loc', 'Lagerorte & Behälter', 1],
  ['md-state', 'Aktionen & Zustände', 1], ['md-store', 'Einkaufsstätten', 1], ['md-grp', 'Produktgruppen', 1], ['md-key', 'Schlüssel', 1], ['md-label', 'Etiketten', 1], ['-'],
  ['set', '⚙ Einstellungen'],
];

function web(active, crumb, body, overlay) {
  const nav = NAV.map(n => n[0] === '-' ? '<div class="sep"></div>'
    : `<a class="${n[2] ? 'sub ' : ''}${n[0] === active ? 'on' : ''}">${n[1]}</a>`).join('');
  return `<div class="app"><div class="side"><div class="brand"><img src="../logo.svg">GrocMan</div>${nav}</div>
  <div class="main"><div class="top"><span class="crumb">${crumb}</span><span class="sp"></span>
  <span class="in plh" style="width:210px">🔍 Suche / Barcode …</span><span>🔔<sup class="bad b">3</sup></span>
  <span class="lang"><span class="on">DE</span><span>EN</span></span><span class="user"><span class="avatar">AB</span>andreas ▾</span></div>
  <div class="content">${body}</div></div></div>${overlay || ''}`;
}
function tbl(heads, rows, style) {
  const th = heads.map(h => h.startsWith('>') ? `<th class="r">${h.slice(1)}</th>` : `<th>${h}</th>`).join('');
  const tr = rows.map(r => {
    if (typeof r === 'string') return `<tr class="grp"><td colspan="${heads.length}">${r}</td></tr>`;
    const cls = r.cls || ''; const cells = r.cells || r;
    return `<tr class="${cls}">${cells.map((c, i) => {
      let k = heads[i] && heads[i].startsWith('>') ? 'r' : '';
      if (typeof c === 'string' && c.startsWith('~')) { k += ' edit'; c = c.slice(1); }
      if (typeof c === 'string' && c.startsWith('!')) { k += ' dirty'; c = c.slice(1); }
      return `<td class="${k}">${c}</td>`;
    }).join('')}</tr>`;
  }).join('');
  return `<div class="tw" style="${style || ''}"><table><thead><tr>${th}</tr></thead><tbody>${tr}</tbody></table></div>`;
}
const btn = (t, c) => `<span class="btn ${c || ''}">${t}</span>`;
const ico = (e, c) => `<span class="ico ${c || ''}">${e}</span>`;
const chip = (t, c) => `<span class="chip ${c || ''}">${t}</span>`;
const inp = (l, v, w, c) => `<div class="f" style="${w ? 'width:' + w + 'px' : 'flex:1'}"><label>${l}</label><div class="in ${c || ''}">${v || '&nbsp;'}</div></div>`;
const sel = (l, v, w, c) => inp(l, `<span>${v}</span><span class="mut">▾</span>`, w, c);
const chk = (l, on) => `<span class="chk"><span class="box ${on ? 'on' : ''}">${on ? '✓' : ''}</span>${l}</span>`;
const tabs = (ts, a) => `<div class="tabs">${ts.map((t, i) => `<span class="${i === a ? 'on' : ''}">${t}</span>`).join('')}</div>`;
const card = (t, h, st) => `<div class="card" style="${st || ''}">${t ? `<h2>${t}</h2>` : ''}${h}</div>`;
const modal = (t, h, f, w) => `<div class="dim"><div class="modal" style="width:${w || 560}px"><header>${t}<span class="sp"></span><span class="mut">✕</span></header><div class="bd">${h}</div><footer>${f}</footer></div></div>`;
const head = (t, right) => `<div class="row c mb"><h1>${t}</h1><span class="sp"></span>${right || ''}</div>`;
const logo = (t, bg) => `<span class="logo-s" style="background:${bg}">${t}</span>`;
// decorative QR code placeholder (not scannable), deterministic per seed
function qr(size, seed) {
  const n = 21, last = n - 7;
  const inCorner = (x, y, margin) => (x < 7 + margin && y < 7 + margin) || (x >= last - margin && y < 7 + margin) || (x < 7 + margin && y >= last - margin);
  let state = (seed || 7) * 9301 + 49297;
  const cells = [];
  for (let y = 0; y < n; y++) {
    for (let x = 0; x < n; x++) {
      let on;
      if (inCorner(x, y, 0)) {
        const fx = x < 7 ? x : x - last, fy = y < 7 ? y : y - last;
        on = fx === 0 || fx === 6 || fy === 0 || fy === 6 || (fx >= 2 && fx <= 4 && fy >= 2 && fy <= 4);
      } else if (inCorner(x, y, 1)) {
        on = false;
      } else {
        state = (state * 1103515245 + 12345) & 0x7fffffff;
        on = (state >> 16) % 2 === 0;
      }
      if (on) cells.push(`<rect x="${x}" y="${y}" width="1.02" height="1.02"/>`);
    }
  }
  return `<svg width="${size}" height="${size}" viewBox="-1 -1 ${n + 2} ${n + 2}" shape-rendering="crispEdges" style="flex:none"><rect x="-1" y="-1" width="${n + 2}" height="${n + 2}" fill="#fff"/>${cells.join('')}</svg>`;
}
// stock action pictograms used everywhere
const ACT = { consume: '🍽', open: '📂', spoil: '🗑', move: '⇄', state: '🔥', split: '✂', merge: '⊕', undo: '↶', edit: '✎', cart: '🛒', note: '📝', mic: '🎤', timer: '⏱' };
const acts = (...a) => a.map(x => ico(ACT[x])).join('');

const PNAV = [['🏠', 'Start'], ['🍳', 'Kochen'], ['📦', 'Bestand'], ['🛒', 'Einkauf'], ['☰', 'Mehr']];
function phone(cap, title, body, o) {
  o = o || {};
  const nav = o.nav === undefined ? '' : `<div class="bnav">${PNAV.map((n, i) => `<span class="${i === o.nav ? 'on' : ''}"><b>${n[0]}</b>${n[1]}</span>`).join('')}</div>`;
  const foot = o.foot ? `<div class="foot">${o.foot}</div>` : '';
  return `<div class="phw"><div class="ph"><div class="bar0"><span>12:30</span><span>▂▄▆ 🔋</span></div>
  <div class="appbar">${o.back ? '<span>←</span>' : ''}<span>${title}</span><span class="sp"></span>${o.right || ''}</div>
  <div class="body">${body}</div>${foot}${nav}${o.over || ''}</div><div class="cap">${cap}</div></div>`;
}
const phones = (...p) => `<div class="phones">${p.join('')}</div>`;
const li = (main, sub, right, left) => `<div class="li">${left || ''}<div class="col"><div class="b">${main}</div>${sub ? `<div class="small mut">${sub}</div>` : ''}</div>${right || ''}</div>`;
