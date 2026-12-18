// Merges the planning documents into one printable HTML file.
// Usage: node build-html.mjs <planningDir> <outputHtml> <path to marked ESM module>
import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

const [planningDir, outputHtml, markedModule] = process.argv.slice(2);
const { marked } = await import(pathToFileURL(markedModule).href);

const PARTS = [
  { id: 'kurzfassung', file: 'pdf-quelle/Kurzfassung.md' },
  { id: 'teil-0', file: 'Pflichtenheft.md' },
  { id: 'teil-1', file: 'Pflichtenheft-1-Fachmodell.md' },
  { id: 'teil-2', file: 'Pflichtenheft-2-Web.md' },
  { id: 'teil-3', file: 'Pflichtenheft-3-Android.md' },
  { id: 'teil-4', file: 'Pflichtenheft-4-REST-API.md' },
  { id: 'umsetzungsprompt', file: 'Umsetzungsprompt.md' },
  { id: 'lastenheft', file: 'Lastenheft.md', title: 'Anhang: Lastenheft', demoteHeadings: true },
];
const LINK_TARGETS = Object.fromEntries(PARTS.map(p => [p.file, '#' + p.id]));
const BACK_LINK_LINE = /^Zurück zur \[Übersicht\].*$/m;

const fileUrl = relativePath => pathToFileURL(join(planningDir, relativePath)).href;

function prepareMarkdown(part) {
  let text = readFileSync(join(planningDir, part.file), 'utf8').replace(BACK_LINK_LINE, '');
  if (part.demoteHeadings) text = text.replace(/^(#{1,5}) /gm, '#$1 ');
  if (part.title) text = `# ${part.title}\n\n${text}`;
  return text;
}

function rewriteLinks(html) {
  return html
    .replace(/href="([^"#:]+\.md)"/g, (match, target) => LINK_TARGETS[target] ? `href="${LINK_TARGETS[target]}"` : match)
    .replace(/src="(?!https?:|file:)([^"]+)"/g, (match, target) => `src="${fileUrl(target)}"`);
}

const stripTags = html => html.replace(/<[^>]+>/g, '');

// Adds ids to h1/h2 and collects them for the table of contents.
function addHeadingIds(html, part, toc) {
  let counter = 0;
  let firstTopHeading = true;
  return html.replace(/<h([12])>([\s\S]*?)<\/h\1>/g, (match, level, inner) => {
    let id = `${part.id}-${++counter}`;
    if (level === '1' && firstTopHeading) { id = part.id; firstTopHeading = false; }
    toc.push({ level: Number(level), id, text: stripTags(inner) });
    return `<h${level} id="${id}">${inner}</h${level}>`;
  });
}

const toc = [];
const sections = PARTS.map(part => {
  const html = rewriteLinks(marked.parse(prepareMarkdown(part), { gfm: true }));
  return `<section class="part">${addHeadingIds(html, part, toc)}</section>`;
});

const tocHtml = toc.map(e => `<li class="l${e.level}"><a href="#${e.id}">${e.text}</a></li>`).join('\n');
const cover = `<div class="cover">
  <img src="${fileUrl('skizzen/logo.svg')}" alt="">
  <div class="title">GrocMan</div>
  <div class="sub">Grocery Management System – Planung</div>
  <div class="meta">Pflichtenheft und Feinplanung mit Dialogskizzen · Umsetzungsprompt · Lastenheft<br>
  Stand 18.12.2026 · Entwurf zur Abnahme</div>
</div>`;

const css = readFileSync(join(planningDir, 'pdf-quelle/pdf.css'), 'utf8');
writeFileSync(outputHtml, `<!DOCTYPE html>
<html lang="de"><head><meta charset="utf-8"><title>GrocMan – Planung</title><style>${css}</style></head>
<body>
${cover}
<section class="toc"><h1>Inhalt</h1><ol>${tocHtml}</ol></section>
${sections.join('\n')}
</body></html>`, 'utf8');
console.log(`${toc.length} headings, ${sections.length} parts -> ${outputHtml}`);
