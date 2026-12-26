import { describe, expect, it } from 'vitest';
import { labelFormats } from '@/test/labels/labelsServer';
import { emptySheet, placesOf, placesPerSheet, runsOf } from './places';

const [small, beside] = labelFormats() as [ReturnType<typeof labelFormats>[0], ReturnType<typeof labelFormats>[0]];

describe('places of a sheet (W27.2, W27.3, FM-QR-5)', () => {
  it('FM-QR-5: each place from the margins, sizes and gaps of the format, row by row', () => {
    expect(placesPerSheet(beside)).toBe(65);
    const places = placesOf(beside, emptySheet(beside, 1));
    expect(places).toHaveLength(65);
    expect(places[0]).toMatchObject({ position: 1, row: 1, column: 1, x: 4.75, y: 10.7 });
    expect(places[6]).toMatchObject({ position: 7, row: 2, column: 2 });
    expect(places[6]?.x).toBeCloseTo(4.75 + 38.1 + 2.5);
    expect(places[6]?.y).toBeCloseTo(10.7 + 21.2);
  });

  it('W27.3: used, printed and free places; neighbours with the same content are one run', () => {
    const label = (position: number, productId: number) => ({ position, productId, lines: [] });
    const places = placesOf(small, { number: 1, skipped: 2, free: 19, labels: [label(3, 1), label(4, 1), label(5, 2)] });
    expect(places.slice(0, 6).map(({ state }) => state)).toEqual(['skipped', 'skipped', 'label', 'label', 'label', 'free']);
    expect(runsOf(places).map(({ state, from, to, productId }) => [state, from, to, productId])).toEqual([
      ['skipped', 1, 2, undefined], ['label', 3, 4, 1], ['label', 5, 5, 2], ['free', 6, 24, undefined]]);
  });
});
