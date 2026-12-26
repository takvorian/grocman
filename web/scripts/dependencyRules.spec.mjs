import { spawnSync } from 'node:child_process';
import { mkdtempSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { describe, expect, it, onTestFinished } from 'vitest';
import { isAccepted, problemsOf } from './dependencyRules.mjs';

const lockOf = (name, version, license) =>
  ({ packages: { '': { name: 'web' }, 'node_modules/vue': { version: '3.5.0', license: 'MIT' }, [`node_modules/${name}`]: { version, license } } });

describe('licences of the dependencies (D10)', () => {
  it.each([
    ['MIT', true], ['Apache-2.0', true], ['BSL-1.1', false], ['UNKNOWN', false],
    ['(Unlicense OR Apache-2.0)', true], ['Unlicense OR BSL-1.1', false], ['MIT OR BSL-1.1', true],
    ['MIT AND ISC', true], ['MIT AND BSL-1.1', false], ['(BSL-1.1 AND MIT)', false],
    ['(BSL-1.1 OR (MIT AND ISC))', true], ['MIT AND (BSL-1.1 OR ISC)', true], ['MIT AND (BSL-1.1 OR Unlicense)', false],
    ['MIT OR BSL-1.1 AND BSL-1.1', true], ['BSL-1.1 AND BSL-1.1 OR MIT', true], ['BSL-1.1 AND (MIT OR ISC)', false],
  ])('D10: %s is accepted: %s', (licence, accepted) => {
    expect(isAccepted(licence)).toBe(accepted);
  });

  it.each([
    '', '(MIT', '(MIT ISC', 'MIT)', 'MIT OR', 'OR MIT', 'MIT ISC', 'MIT or ISC', '(MIT OR ISC', 'MIT OR ()', 'MIT WITH Some-exception',
    'MIT/ISC', 'MIT, ISC', 'SEE LICENSE IN LICENSE.md',
  ])('D10: "%s" cannot be understood and is not accepted', (licence) => {
    expect(isAccepted(licence)).toBe(false);
  });

  it.each([
    ['@primeui/themes', '1.0.0', 'MIT', 'proprietary PrimeUI package'],
    ['primevue', '5.0.0', 'MIT', 'PrimeVue 5 or later is proprietary'],
    ['primevue', '12.1.0', 'MIT', 'PrimeVue 5 or later is proprietary'],
    ['primevue', '4.5.0', 'Apache-2.0', 'licence Apache-2.0, D10 requires MIT'],
    ['@primevue/core', '4.5.0', 'ISC', 'licence ISC, D10 requires MIT'],
    ['openvue', '4.5.0', 'MIT OR Apache-2.0', 'licence MIT OR Apache-2.0, D10 requires MIT'],
    ['@openvue/core', '4.5.0', 'ISC', 'licence ISC, D10 requires MIT'],
    ['@openuxkit/themes', '1.0.0', 'ISC', 'licence ISC, D10 requires MIT'],
    ['other', '1.0.0', 'BSL-1.1', 'licence BSL-1.1 is not on the GPL-3.0-compatible list'],
    ['other', '1.0.0', undefined, 'licence UNKNOWN is not on the GPL-3.0-compatible list'],
  ])('D10: %s %s under %s is refused', (name, version, licence, reason) => {
    expect(problemsOf(lockOf(name, version, licence))).toEqual([expect.stringContaining(reason)]);
  });

  it.each([['primevue', '4.5.0'], ['openvue', '4.5.0'], ['@openvue/core', '5.0.0'], ['other', '7.0.0']])(
    'D10: %s %s under MIT is accepted', (name, version) => {
      expect(problemsOf(lockOf(name, version, 'MIT'))).toEqual([]);
    });

  it.each([
    ['a renamed package', 'node_modules/harmless', '@primeui/themes', '1.0.0', '@primeui/themes@1.0.0: proprietary PrimeUI package (D10)'],
    ['a renamed PrimeVue', 'node_modules/harmless', 'primevue', '5.0.0', 'primevue@5.0.0: PrimeVue 5 or later is proprietary (D10)'],
    ['a package below another', 'node_modules/vue/node_modules/@primeui/themes', undefined, '1.0.0',
      '@primeui/themes@1.0.0: proprietary PrimeUI package (D10)'],
    ['a renamed package below another', 'node_modules/vue/node_modules/harmless', '@primeui/themes', '1.0.0',
      '@primeui/themes@1.0.0: proprietary PrimeUI package (D10)'],
  ])('D10: %s is refused under its own name', (_what, path, name, version, problem) => {
    expect(problemsOf({ packages: { [path]: { name, version, license: 'MIT' } } })).toEqual([problem]);
  });

  it('D10: the check runs however its folder was reached, also through a link', () => {
    const folder = mkdtempSync(join(tmpdir(), 'grocman-licences-'));
    onTestFinished(() => rmSync(folder, { recursive: true }));
    symlinkSync(resolve('scripts'), join(folder, 'linked'), 'junction');
    for (const script of [resolve('scripts/check-dependencies.mjs'), join(folder, 'linked', 'check-dependencies.mjs')]) {
      const check = () => spawnSync(process.execPath, [script], { cwd: folder, encoding: 'utf8' });
      writeFileSync(join(folder, 'package-lock.json'), JSON.stringify(lockOf('other', '1.0.0', 'BSL-1.1')));
      expect(check()).toMatchObject({ status: 1, stderr: expect.stringContaining('other@1.0.0: licence BSL-1.1') });
      writeFileSync(join(folder, 'package-lock.json'), JSON.stringify(lockOf('other', '1.0.0', 'MIT')));
      expect(check()).toMatchObject({ status: 0, stdout: expect.stringContaining('passed (2 packages)') });
    }
  });
});
