// @vitest-environment node
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

/**
 * W00, H6: the global notice is fixed at the top right, where the header has the language switch and the user menu.
 * Layout is seen only in a browser; here the rule that keeps it below the header is checked in the component's styles.
 */
describe('notice area placement (W00, H6)', () => {
  it('W00: the notices start below the header, so they never cover its controls', () => {
    const source = readFileSync(resolve(import.meta.dirname, 'NoticeArea.vue'), 'utf8');
    expect(source).toMatch(/\.notice-area\s*\{[^}]*position:\s*fixed;[^}]*inset:\s*calc\(var\(--app-header-height\)\s*\+/);
  });
});
