/** Fails when package-lock.json contains a package whose licence is not on this list of GPL-3.0-compatible licences. */
import { readFileSync } from 'node:fs';

const GPL_COMPATIBLE = new Set(['MIT', 'ISC', 'Apache-2.0', 'BSD-2-Clause', 'BSD-3-Clause', '0BSD', 'BlueOak-1.0.0']);

const { packages } = JSON.parse(readFileSync(new URL('../package-lock.json', import.meta.url), 'utf8'));
const dependencies = Object.entries(packages).filter(([path]) => path !== '');
const problems = dependencies.filter(([, { license }]) => !GPL_COMPATIBLE.has(license))
  .map(([path, { version, license }]) => `${path}@${version}: licence ${license ?? 'unknown'}`);
if (problems.length > 0) {
  console.error(`Not known to be compatible with GPL-3.0:\n  ${problems.join('\n  ')}`);
  process.exitCode = 1;
} else {
  console.log(`Licences of ${dependencies.length} packages are compatible with GPL-3.0.`);
}
