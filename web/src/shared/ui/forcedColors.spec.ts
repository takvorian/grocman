// @vitest-environment node
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

/**
 * N4: icons are CSS masks painted with a background colour, and the selected language is a filled background; forced
 * colours (Windows contrast themes) remove backgrounds. Whether they then show is seen only in a browser in that mode;
 * here the rules that keep them are checked in the styles of the components.
 */
function forcedColorsBlock(file: string): string {
  const source = readFileSync(resolve(import.meta.dirname, file), 'utf8');
  const start = source.indexOf('@media (forced-colors: active)');
  expect(start).toBeGreaterThan(-1);
  return source.slice(start);
}

describe('forced colours (N4, Q-UX-6)', () => {
  it('N4: icons keep a system colour of their own', () => {
    const block = forcedColorsBlock('UiIcon.vue');
    expect(block).toMatch(/\.ui-icon\s*\{[^}]*forced-color-adjust:\s*none;[^}]*background-color:\s*CanvasText;/);
    expect(block).toMatch(/button \.ui-icon[^{]*\{[^}]*background-color:\s*ButtonText;/);
  });

  it('N4: the selected language is marked with the system highlight', () => {
    const block = forcedColorsBlock('UiSegmented.vue');
    expect(block).toMatch(/:checked \+ \.ui-segmented__label\s*\{[^}]*forced-color-adjust:\s*none;[^}]*background:\s*Highlight;[^}]*color:\s*HighlightText;/);
  });

  it('Q-UX-6, N4: the tick of a check box takes the system colour instead of the one chosen for its fill', () => {
    const block = forcedColorsBlock('UiCheckbox.vue');
    expect(block).toMatch(/\.ui-checkbox \.p-checkbox-icon\s*\{[^}]*forced-color-adjust:\s*auto;/);
    expect(block).toMatch(/\.p-disabled \.p-checkbox-box \.p-checkbox-icon\s*\{[^}]*color:\s*GrayText;/);
  });

  it('W09.1, N4: the focus ring of a symbol to choose has a system colour, also on the chosen one', () => {
    expect(forcedColorsBlock('UiIconChoice.vue'))
      .toMatch(/__input:focus-visible \+ \.ui-icon-choice__tile\s*\{[^}]*outline-color:\s*CanvasText;/);
  });

  it('W04.9, N4: lines and markers of a chart keep an edge in a system colour, so does the ring of a marked point', () => {
    expect(forcedColorsBlock('UiTimeChart.vue')).toMatch(/\.ui-time-chart__casing,[^{]*\{[^}]*stroke:\s*CanvasText;/);
    expect(forcedColorsBlock('UiTimeChart.vue')).toMatch(/\.ui-time-chart__mark,[^{]*\{[^}]*stroke:\s*CanvasText;/);
    expect(forcedColorsBlock('UiChartMarker.vue')).toMatch(/\.ui-chart-marker__mark,[^{]*\{[^}]*stroke:\s*CanvasText;/);
  });
});
