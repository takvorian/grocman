// @vitest-environment node
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

/**
 * W00.6, Q-UX-2: a wide table scrolls inside its region, never the page. Absolutely placed content inside the table
 * (the visually hidden header of the action column) is laid out against the nearest positioned ancestor: without one
 * at the region it escapes the scroller and widens the page at 768 px. Layout is seen only in a browser; here the
 * rule that keeps it inside is checked in the component's styles.
 */
describe('DataTable scroll region (W00.6)', () => {
  it('W00.6: the scrolling region is the containing block of what it holds', () => {
    const source = readFileSync(resolve(import.meta.dirname, 'DataTable.vue'), 'utf8');
    expect(source).toMatch(/\.data-table__region\s*\{[^}]*position:\s*relative;[^}]*overflow-x:\s*auto;/);
  });

  it('Q-UX-1: the head of a number column ends where its numbers end, also when it wraps in a compact list', () => {
    const source = readFileSync(resolve(import.meta.dirname, 'DataTable.vue'), 'utf8');
    const compact = source.search(/\.data-table__table--compact \.data-table__sort\s*\{/);
    const end = source.search(/\.data-table__cell--end \.data-table__sort\s*\{\s*justify-content: flex-end;\s*text-align: end;/);
    expect(compact).toBeGreaterThan(0);
    expect(end).toBeGreaterThan(compact); // the same weight: the later rule wins
  });
});
