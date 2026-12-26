/**
 * D10 and the licence of the repository (GPL-3.0): fails when package-lock.json contains
 *  - a package of PrimeTek's proprietary line: @primeui/*, primevue from version 5, or any package of the
 *    PrimeVue/OpenVue family (primevue, @primevue/*, openvue, @openvue/*, @openuxkit/*) under another licence than MIT;
 *  - any package whose licence is not on the list of GPL-3.0-compatible licences below. Of alternatives (`A OR B`) one is
 *    enough, because the licensee chooses; of parts (`A AND B`) every one must be on it.
 */
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const GPL_COMPATIBLE = new Set([
  'MIT', 'ISC', 'Apache-2.0', 'BSD-2-Clause', 'BSD-3-Clause', '0BSD', 'MPL-2.0', 'BlueOak-1.0.0', 'Python-2.0', 'CC0-1.0',
]);
const PROPRIETARY_SCOPE = '@primeui/';
const PRIMEVUE = 'primevue';
const FIRST_PROPRIETARY_PRIMEVUE_MAJOR = 5;
const FAMILY = [/^primevue$/, /^@primevue\//, /^openvue$/, /^@openvue\//, /^@openuxkit\//];
const FAMILY_LICENCE = 'MIT';

/** Parentheses, operators and names of licences (SPDX licence expressions). */
const TOKEN = /\s*(\(|\)|[A-Za-z0-9.+:-]+)/y;

function tokensOf(expression) {
  const tokens = [];
  TOKEN.lastIndex = 0;
  while (TOKEN.lastIndex < expression.length) {
    const match = TOKEN.exec(expression);
    if (match === null) {
      return [];
    }
    tokens.push(match[1]);
  }
  return tokens;
}

/** Whether the licence, a name or an SPDX expression, may be used here. What cannot be understood may not. */
export function isAccepted(licence) {
  const tokens = tokensOf(String(licence).trimEnd());
  let next = 0;
  let isUnderstood = true;

  function operand() {
    const token = tokens[next];
    next += 1;
    if (token === '(') {
      const result = alternatives();
      isUnderstood &&= tokens[next] === ')';
      next += 1;
      return result;
    }
    isUnderstood &&= token !== undefined && !['AND', 'OR', 'WITH', ')'].includes(token);
    return GPL_COMPATIBLE.has(token);
  }
  /** `AND` binds closer than `OR`. */
  function parts() {
    let result = operand();
    while (tokens[next] === 'AND') {
      next += 1;
      result = operand() && result;
    }
    return result;
  }
  function alternatives() {
    let result = parts();
    while (tokens[next] === 'OR') {
      next += 1;
      result = parts() || result;
    }
    return result;
  }

  const result = alternatives();
  return result && isUnderstood && next === tokens.length;
}

function checkLockfile() {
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
    if (!isAccepted(licence)) {
      problems.push(`${name}@${entry.version}: licence ${licence} is not on the GPL-3.0-compatible list`);
    }
  }
  if (problems.length > 0) {
    console.error(`Dependency check failed:\n  ${problems.join('\n  ')}`);
    process.exitCode = 1;
  } else {
    console.log(`Dependency check passed (${Object.keys(lock.packages).length - 1} packages).`);
  }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  checkLockfile();
}
