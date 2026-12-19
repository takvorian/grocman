/**
 * Checks the production build in dist/ (run after `vite build`): no font format but woff2 (H11) and no address of
 * another server that the browser could load at runtime (no CDN, no telemetry). XML namespace names and the error
 * reference link inside Vue are text constants, never loaded.
 */
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { extname, join, relative } from 'node:path';

const DIST = 'dist';
const FORBIDDEN_FONTS = new Set(['.ttf', '.otf', '.eot', '.woff']);
const TEXT_FILES = new Set(['.html', '.js', '.css', '.svg', '.json']);
const URL = /\bhttps?:\/\/[^\s"'`)<>\\]+/g;
const ALLOWED_URL = /^https?:\/\/(www\.w3\.org\/|vuejs\.org\/error-reference\/)/;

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
if (files.length === 0) {
  problems.push('dist/ is empty: run the build first');
}
if (problems.length > 0) {
  console.error(`Bundle check failed:\n  ${problems.join('\n  ')}`);
  process.exitCode = 1;
} else {
  console.log(`Bundle check passed (${files.length} files, no fonts but woff2, no external addresses).`);
}
