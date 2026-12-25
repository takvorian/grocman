import { describe, expect, it } from 'vitest';
import { readSource } from '@/test/sources';

const LEAST_CONTRAST = 3;
const tokens = readSource('shared/ui/tokens.css');

function token(name: string): string {
  return new RegExp(`${name}: (#[0-9a-f]{6});`).exec(tokens)?.[1] ?? '';
}

/** Relative luminance of `#rrggbb` (WCAG 2). */
function luminance(color: string): number {
  const [red = 0, green = 0, blue = 0] = [1, 3, 5].map((at) => Number.parseInt(color.slice(at, at + 2), 16) / 255)
    .map((part) => (part <= 0.04045 ? part / 12.92 : ((part + 0.055) / 1.055) ** 2.4));
  return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
}

function contrast(one: string, other: string): number {
  const [dark = 0, light = 0] = [luminance(one), luminance(other)].sort((left, right) => left - right);
  return (light + 0.05) / (dark + 0.05);
}

describe('the sheet of the preview (W27.2, W27.3)', () => {
  it('W27.2, Q-UX-6: the edges of the labels to click are seen on the paper, in both schemes', () => {
    const paper = token('--app-paper');
    expect(contrast(token('--app-paper-line'), paper)).toBeGreaterThanOrEqual(LEAST_CONTRAST);
    expect(tokens.match(/--app-paper(?:-line)?:/g)).toHaveLength(2); // the dark scheme has none of its own
    const sheet = readSource('features/labels/SheetPreview.vue');
    expect(sheet).toMatch(/\.sheet-preview__place \{[^}]*outline: 1px dashed var\(--app-paper-line\);/);
    expect(sheet).toMatch(/\.sheet-preview__place--label \{[^}]*outline: 1px solid var\(--app-paper-line\);/);
  });
});
