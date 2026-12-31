/**
 * Checks the production build in dist/ (run after `vite build`): no font format but woff2 (H11), no address of
 * another server that the browser could load at runtime (no CDN, no telemetry; XML namespace names and the error
 * reference link inside Vue are text constants, never loaded) and the start-up budget (M1-W0 (1)): the JavaScript
 * loaded before the first page (the entry chunk of index.html and the chunks it imports statically) holds only what
 * the shell, the sign-in and the password pages need; the features bring their own components and API operations
 * in chunks of their own. Measured after M1-W0: 386.7 kB. The budget leaves about 10 % for the shell to grow
 * (notifications, scanner). Measured against it (M1-W0 rework): the whole UI kit in the entry (no `sideEffects`
 * in package.json) gives 447.7 kB, the Aura tokens of all components 459.1 kB, so each fails at once; all API
 * operations in the entry (the SDK not split) give only 396.1 kB (+9.4 kB today, growing with the API) and stay
 * within it: not the budget but tools/apiOperationModules.spec.ts guards that split (the split itself, and that
 * vite.config.ts builds with it). Raise the budget only for code the start really needs.
 * 430 kB instead of 425 kB since M3-W2: the guard against scans must hold from the first key on every page (W04.4), or a scan,
 * or a password typed right after the load, would press something.
 */
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { extname, join, relative } from 'node:path';

const DIST = 'dist';
const FORBIDDEN_FONTS = new Set(['.ttf', '.otf', '.eot', '.woff']);
const TEXT_FILES = new Set(['.html', '.js', '.css', '.svg', '.json']);
const URL = /\bhttps?:\/\/[^\s"'`)<>\\]+/g;
const ALLOWED_URL = /^https?:\/\/(www\.w3\.org\/|vuejs\.org\/error-reference\/)/;
const START_UP_BUDGET_BYTES = 430 * 1000;
const ENTRY_SCRIPT = /<script type="module"[^>]*\ssrc="\/([^"]+\.js)"/;
const STATIC_IMPORT = /(?:\bfrom|\bimport)\s*["']\.\/([\w.-]+\.js)["']/g;

/** The entry chunk and every chunk it imports statically (dynamic imports load later). */
function startUpChunks() {
  const entry = ENTRY_SCRIPT.exec(readFileSync(join(DIST, 'index.html'), 'utf8'))?.[1];
  if (entry === undefined) {
    return undefined;
  }
  const found = new Set();
  const pending = [entry];
  while (pending.length > 0) {
    const chunk = pending.pop();
    if (!found.has(chunk)) {
      found.add(chunk);
      const directory = chunk.substring(0, chunk.lastIndexOf('/') + 1);
      for (const [, imported] of readFileSync(join(DIST, chunk), 'utf8').matchAll(STATIC_IMPORT)) {
        pending.push(`${directory}${imported}`);
      }
    }
  }
  return [...found];
}

function kilobytes(bytes) {
  return `${(bytes / 1000).toFixed(2)} kB`;
}

const files = readdirSync(DIST, { recursive: true }).map((entry) => join(DIST, String(entry)))
  .filter((path) => statSync(path).isFile());
const problems = [];
for (const file of files) {
  const name = relative(DIST, file).replaceAll('\\', '/');
  const extension = extname(file).toLowerCase();
  if (FORBIDDEN_FONTS.has(extension)) {
    problems.push(`${name}: font format ${extension}; ship woff2 only`);
  }
  if (TEXT_FILES.has(extension)) {
    const content = readFileSync(file, 'utf8');
    if (extension === '.svg' && content.includes('<font')) {
      problems.push(`${name}: SVG font; ship woff2 only`);
    }
    for (const [url] of content.matchAll(URL)) {
      if (!ALLOWED_URL.test(url)) {
        problems.push(`${name}: external address ${url}`);
      }
    }
  }
}
let startUpBytes = 0;
if (files.length === 0) {
  problems.push('dist/ is empty: run the build first');
} else {
  const chunks = startUpChunks();
  if (chunks === undefined) {
    problems.push('index.html: no module script');
  } else {
    startUpBytes = chunks.reduce((sum, chunk) => sum + statSync(join(DIST, chunk)).size, 0);
    if (startUpBytes > START_UP_BUDGET_BYTES) {
      problems.push(`start-up JavaScript ${kilobytes(startUpBytes)} exceeds the budget of ${kilobytes(START_UP_BUDGET_BYTES)} `
        + `(${chunks.join(', ')}): a feature's code is in the entry chunk`);
    }
  }
}
if (problems.length > 0) {
  console.error(`Bundle check failed:\n  ${problems.join('\n  ')}`);
  process.exitCode = 1;
} else {
  console.log(`Bundle check passed (${files.length} files, no fonts but woff2, no external addresses, start-up `
    + `JavaScript ${kilobytes(startUpBytes)} of ${kilobytes(START_UP_BUDGET_BYTES)}).`);
}
