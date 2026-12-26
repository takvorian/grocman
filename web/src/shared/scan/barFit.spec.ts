import { describe, expect, it } from 'vitest';
import { ean13, ean8 } from '@/test/scan/drawnCodes';
import { eanWidths, misfitOf } from './barFit';

const LIGHT_BEFORE = 10;
/** A row as sharp as a camera can see it: a pixel at an edge is as dark as the part of it that the bar covers. */
function rowOf(bars: string, module: number): Float32Array {
  const points = 50;
  const all = `${'0'.repeat(LIGHT_BEFORE)}${bars}${'0'.repeat(LIGHT_BEFORE)}`;
  return Float32Array.from({ length: Math.floor(all.length * module) }, (_, x) =>
    Array.from({ length: points }, (_point, index) => (all[Math.floor((x + index / points) / module)] === '1' ? -1 : 1))
      .reduce((sum, depth) => sum + depth, 0) / points);
}

describe('the edges of an EAN compared with its number (FM-P-4)', () => {
  it.each([
    ['EAN-13', '4001234567891', ean13('4001234567891')], ['EAN-8', '40123455', ean8('40123455')],
  ])('FM-P-4: %s: a pixel wider than half a module blurs nothing, and another number does not fit', (_format, text, bars) => {
    for (const module of [1.6, 1.85, 2.3]) {
      const misfit = (number: string): number =>
        misfitOf(eanWidths(number), rowOf(bars, module), (LIGHT_BEFORE - 1) * module, (LIGHT_BEFORE + bars.length + 1) * module, module);
      expect(misfit(text)).toBeLessThan(0.1);
      expect(misfit(`${text.slice(0, -1)}${(Number(text.at(-1)) + 1) % 10}`)).toBeGreaterThan(0.6);
    }
  });

  it('FM-P-4: a row with more or fewer edges than the number has does not fit at all', () => {
    const [text, module] = ['40123455', 3];
    const bars = ean8(text);
    const misfit = (row: string): number =>
      misfitOf(eanWidths(text), rowOf(row, module), (LIGHT_BEFORE - 1) * module, (LIGHT_BEFORE + bars.length + 1) * module, module);
    expect(misfit(bars)).toBeLessThan(0.1);
    expect(misfit(bars.replace('000', '010'))).toBe(Infinity);
    expect(misfit(bars.replace('101', '111'))).toBe(Infinity);
  });
});
