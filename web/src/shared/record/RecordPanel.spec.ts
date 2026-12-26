// @vitest-environment node
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { expect, it } from 'vitest';

/** jsdom has no layout: that nothing scrolls sideways is seen only in a browser; here the rule that sees to it. */
it('W09.1, Q-UX-1: the values of a record shown as text take the width of the panel, however long one is', () => {
  const source = readFileSync(resolve(import.meta.dirname, 'RecordPanel.vue'), 'utf8');
  expect(source).toMatch(/\.record-panel__facts\s*\{[^}]*grid-template-columns:\s*max-content minmax\(0, 1fr\);/);
});
