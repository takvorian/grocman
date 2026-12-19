/**
 * D10 and the licence of the repository (GPL-3.0): fails when package-lock.json contains
 *  - a package of PrimeTek's proprietary line: @primeui/*, primevue from version 5, or any package of the
 *    PrimeVue/OpenVue family (primevue, @primevue/*, openvue, @openvue/*, @openuxkit/*) under another licence than MIT;
 *  - any package whose licence is not on the list of GPL-3.0-compatible licences below.
 */
import { readFileSync } from 'node:fs';

const GPL_COMPATIBLE = new Set([
  'MIT', 'ISC', 'Apache-2.0', 'BSD-2-Clause', 'BSD-3-Clause', '0BSD', 'MPL-2.0', 'BlueOak-1.0.0', 'Python-2.0', 'CC0-1.0',
]);
const PROPRIETARY_SCOPE = '@primeui/';
const PRIMEVUE = 'primevue';
const FIRST_PROPRIETARY_PRIMEVUE_MAJOR = 5;
const FAMILY = [/^primevue$/, /^@primevue\//, /^openvue$/, /^@openvue\//, /^@openuxkit\//];
const FAMILY_LICENCE = 'MIT';

const lock = JSON.parse(readFileSync('package-lock.json', 'utf8'));
const problems = [];
for (const [path, entry] of Object.entries(lock.packages)) {
  if (path === '') {
    continue;
  }
  const name = entry.name ?? path.substring(path.lastIndexOf('node_modules/') + 'node_modules/'.length);
  const licence = entry.license ?? 'UNKNOWN';
  const major = Number.parseInt(String(entry.version).split('.')[0], 10);
  if (name.startsWith(PROPRIETARY_SCOPE)) {
    problems.push(`${name}@${entry.version}: proprietary PrimeUI package (D10)`);
  }
  if (name === PRIMEVUE && major >= FIRST_PROPRIETARY_PRIMEVUE_MAJOR) {
    problems.push(`${name}@${entry.version}: PrimeVue 5 or later is proprietary (D10)`);
  }
  if (FAMILY.some((pattern) => pattern.test(name)) && licence !== FAMILY_LICENCE) {
    problems.push(`${name}@${entry.version}: licence ${licence}, D10 requires MIT`);
  }
  if (!GPL_COMPATIBLE.has(licence)) {
    problems.push(`${name}@${entry.version}: licence ${licence} is not on the GPL-3.0-compatible list`);
  }
}
if (problems.length > 0) {
  console.error(`Dependency check failed:\n  ${problems.join('\n  ')}`);
  process.exitCode = 1;
} else {
  console.log(`Dependency check passed (${Object.keys(lock.packages).length - 1} packages).`);
}
