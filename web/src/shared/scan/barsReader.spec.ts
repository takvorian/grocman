import { readFileSync } from 'node:fs';
import { gunzipSync } from 'node:zlib';
import { describe, expect, it } from 'vitest';
import { Chance, CODES, isReadable, pictureOf, readHeld, type CodeKind, type Damage, type View } from '@/test/scan/cameraPictures';
import { barsPicture, code128, ean13, ean8, itf, stacked } from '@/test/scan/drawnCodes';
import type { GreyPicture } from './greyPicture';
import { readCodes } from './libraryDecoder';

const EAN_13 = '4001234567891';
const OTHER_EAN_13 = '4012345678901';
const EAN_8 = '40123455';
const ITF_14 = '10012345678902';
const DEGREE = Math.PI / 180;

/** Pictures drawn for the review of M1-W8, in shades of grey (PGM, compressed): each was once read as another code. */
function savedPicture(name: string): GreyPicture {
  const file = gunzipSync(readFileSync(`src/test/scan/pictures/${name}.pgm.gz`));
  const [, width = 0, height = 0] = /^P5\n(\d+) (\d+)\n/.exec(file.toString('latin1', 0, 20))?.map(Number) ?? [];
  return { data: new Uint8ClampedArray(file.subarray(file.length - width * height)), width, height };
}

const VIEW: View = { width: 704, height: 420, x: 352, y: 210, angle: 0, module: 3, blur: 0.5, noise: 6 };

describe('rather no barcode than a wrong one (W04.4, W05.1, W27.1, FM-P-4)', () => {
  it('FM-P-4: thin bars are read as they are, not as in the smaller picture', () => {
    expect(readCodes(savedPicture('ean8_47789883_47129283'))).toEqual(['47789883']);
  });

  it.each(['upce_16245969_16040504', 'upce_00166012_18169018'])('FM-P-4: a UPC-E is not read: %s', (name) => {
    expect(readCodes(savedPicture(name))).toEqual([]);
  });

  it.each(['covered_ean13_6572412431559_15724126_0', 'covered_ean13_6572412431559_15724126_1'])(
    'FM-P-4: the left half of an EAN-13, the rest covered, is none, though it has the bars of a UPC-E: %s', (name) => {
      expect(readCodes(savedPicture(name))).toEqual([]);
    });

  it.each([
    'scratch_ean13_4554520579356_4554520582356_0', 'scratch_ean13_4554520579356_4554520582356_1',
    'scratch_ean8_01859652_44979652_0', 'scratch_ean8_01859652_44979652_1',
  ])('FM-P-4: a scratch over the whole height makes no other code, though every row shows the same: %s', (name) => {
    expect(readCodes(savedPicture(name))).toEqual([]);
  });

  it('FM-P-4: a scratched Code 128 whose check character fits by chance is none: its characters are not equally wide', () => {
    const scratch: Damage = (shade, across) => (across >= 0.34 && across <= 0.3605 ? 215 : shade);
    const view = { width: 800, height: 200, x: 400, y: 100, angle: 0.03, module: 3.75, blur: 0, noise: 4 };
    const bars = code128('0W05995CO2K03K'); // was read as 0W05lB5CO2K03K
    expect(readCodes(pictureOf(bars, { ...view, damage: scratch }, new Chance(10)))).toEqual([]);
    expect(readCodes(pictureOf(bars, view, new Chance(10)))).toEqual(['0W05995CO2K03K']);
  });

  /** One bar begins `by` pixels too early, where that `part` of the code ends; a module is `pixels` wide. */
  function withMovedEdge(bars: string, by: number, pixels: number, part = 1 / 4): string {
    const large = [...bars].map((bar) => bar.repeat(pixels)).join('');
    const edge = large.indexOf('01', large.length * part) + 1;
    return `${large.slice(0, edge - by)}${'1'.repeat(by)}${large.slice(edge)}`;
  }

  it.each([['EAN-13', EAN_13, ean13(EAN_13)], ['EAN-8', EAN_8, ean8(EAN_8)]])(
    'FM-P-4: %s counts only while every edge of its bars is near its place', (_format, code, bars) => {
      const moved = (by: number, pixels: number): string => withMovedEdge(bars, by, pixels);
      expect(readCodes(barsPicture(moved(2, 5), 160, 1))).toEqual([code]); // two fifths of a module
      expect(readCodes(barsPicture(moved(2, 4), 160, 1))).toEqual([]); // half a module
      const [damaged, intact] = [moved(2, 4), moved(0, 4)];
      expect(readCodes(stacked(barsPicture(damaged, 60, 1), barsPicture(intact, 160, 1)))).toEqual([code]);
      expect(readCodes(stacked(barsPicture(damaged, 160, 1), barsPicture(intact, 60, 1)))).toEqual([]); // most rows do not fit
    });

  it('FM-P-4: an edge just beyond the limit is too far from its place', () => {
    const beside = (by: number, pixels: number): GreyPicture =>
      barsPicture(withMovedEdge(ean8(EAN_8), by, pixels, 1 / 2), 160, 1);
    expect(readCodes(beside(2, 5))).toEqual([EAN_8]); // 0.40 of a module
    expect(readCodes(beside(3, 7))).toEqual([]); // 0.43
  });

  it('FM-P-4: a code is damaged when half of its rows do not fit, not only when nearly all do not', () => {
    const [damaged, intact] = [withMovedEdge(ean13(EAN_13), 2, 4), withMovedEdge(ean13(EAN_13), 0, 4)];
    const shared = (heightDamaged: number, heightIntact: number): string[] =>
      readCodes(stacked(barsPicture(damaged, heightDamaged, 1), barsPicture(intact, heightIntact, 1)));
    expect(shared(100, 80)).toEqual([]);
    expect(shared(80, 100)).toEqual([EAN_13]);
  });

  it('FM-P-4: a damaged EAN-13 is still the longer code: a shorter one that fits does not count beside it', () => {
    const damaged = barsPicture(withMovedEdge(ean13(EAN_13), 2, 4), 40, 1);
    expect(readCodes(stacked(damaged, barsPicture(ean8(EAN_8))))).toEqual([]);
  });

  it('FM-P-4: a speck in the wide gap of a large code disturbs its own row only, not those below', () => {
    const [code, module, speck] = ['40012360', 15, 4];
    const bars = ean8(code);
    const picture = pictureOf(bars, { ...VIEW, width: 1280, x: 640, module, blur: 0, noise: 0 }, new Chance(1));
    const middleOfGap = 640 + (bars.lastIndexOf('0000') + 2 - bars.length / 2) * module;
    for (let y = 0; y <= speck; y += 1) {
      picture.data.fill(0, y * picture.width + middleOfGap - speck / 2, y * picture.width + middleOfGap + speck / 2);
    }
    expect(readCodes(picture)).toEqual([code]);
  });

  it('FM-P-4: the shortest code, a Code 128 of two characters, is read', () => {
    // The bars of a row are counted with the light margin on each side, which every format demands: these 31 count as 33, so
    // `MIN_BARS` 31, 32 and 33 behave alike, and what this test guards is the real boundary, 34.
    expect(readCodes(barsPicture(code128('AB')))).toEqual(['AB']);
  });

  it('FM-P-4: a code stays damaged in the smaller picture, in which the scratches are less clear', () => {
    const [BLACK, WHITE] = [40, 215];
    const scratches: Damage = (shade, across) => {
      const isDark = (across > 0.187 && across < 0.2125) || (across > 0.283 && across < 0.301);
      return isDark ? BLACK : across > 0.923 && across < 0.9435 ? WHITE : shade;
    };
    const view = { width: 800, height: 420, x: 400, y: 210, angle: 0.0795, module: 3.123, blur: 0.216, noise: 8 };
    expect(readCodes(pictureOf(ean13('8172887126967'), { ...view, damage: scratches }, new Chance(1)))).toEqual([]);
  }); // was read as 9171087126967

  it.each([
    ['seen from the side', { slant: 0.08 }], ['seen from the other side', { slant: -0.08 }], ['around a bottle', { bend: 0.6 }],
  ])('FM-P-4: a code %s is not taken for a damaged one', (_how, view) => {
    expect(readCodes(pictureOf(ean13(EAN_13), { ...VIEW, ...view }, new Chance(1)))).toEqual([EAN_13]);
    expect(readCodes(pictureOf(ean8(EAN_8), { ...VIEW, ...view }, new Chance(1)))).toEqual([EAN_8]);
  });

  it.each([
    'ean13_3447106706783_14471063', 'ean13_9151458026171_11514589', 'ean13_6011760131747_10117606',
    'ean13_3406521768783_14065213', 'code128_VTUI1UFTU4W6_6', 'code128_5BND0PEMJ9D_01491203',
    'itf16_5111047110547960_51110471105479', 'itf20_86919509446760410197_8691950944676041',
  ])('FM-P-4: a part of a code is none, however often it is seen: %s', (name) => {
    expect(readCodes(savedPicture(name))).toEqual([]);
  });

  it.each(['3447106706783', '6011760131747', '9151458026171', '3406521768783'])(
    'FM-P-4: a tilted EAN-13 is read as itself or not at all: %s', (code) => {
      for (let degrees = 0; degrees <= 90; degrees += 5) {
        const codes = readCodes(pictureOf(ean13(code), { ...VIEW, angle: degrees * DEGREE }, new Chance(degrees)));
        expect(degrees <= 20 || degrees >= 70 ? codes : [...codes, code].slice(0, 1), `${degrees} degrees`).toEqual([code]);
      }
    });

  it('FM-P-4: a code counts only when several rows, spread over its height, show it', () => {
    expect(readCodes(barsPicture(ean13(EAN_13), 60))).toEqual([EAN_13]);
    expect(readCodes(barsPicture(ean13(EAN_13), 30))).toEqual([]); // five rows, too close together
    expect(readCodes(barsPicture(ean8(EAN_8), 40, 2))).toEqual([EAN_8]);
    const strip = barsPicture(ean13(EAN_13), 4); // so thin that one row meets it
    const two = stacked(strip, strip);
    expect(readCodes(stacked(two, strip))).toEqual([]); // far apart, but only three rows
    expect(readCodes(stacked(two, two))).toEqual([EAN_13]);
  });

  it('FM-P-4: rows that disagree give nothing, whichever is more frequent', () => {
    expect(readCodes(stacked(barsPicture(ean13(EAN_13)), barsPicture(ean13(OTHER_EAN_13), 7)))).toEqual([]);
    expect(readCodes(stacked(barsPicture(code128('ABC123')), barsPicture(code128('ABC12'), 7)))).toEqual([]);
  });

  it('FM-P-4: beside an EAN-13 a shorter code does not count, not even when only one row shows the long one', () => {
    expect(readCodes(stacked(barsPicture(ean13(EAN_13)), barsPicture(ean8(EAN_8))))).toEqual([EAN_13]);
    expect(readCodes(stacked(barsPicture(ean13(EAN_13), 7), barsPicture(ean8(EAN_8))))).toEqual([]);
  });

  it.each([
    ['EAN-8', EAN_8, ean8(EAN_8), 7, 7], ['Code 128', 'ABC123', code128('ABC123'), 10, 10],
    ['ITF-14', ITF_14, itf(ITF_14), 10, 10],
  ])('FM-P-4: %s demands its light zones on both sides', (_format, code, bars, before, after) => {
    const light = (count: number): string => '0'.repeat(count);
    expect(readCodes(barsPicture(`11${light(before + 1)}${bars}${light(after + 1)}11`, 160, 2))).toEqual([code]);
    expect(readCodes(barsPicture(`11${light(before - 1)}${bars}`, 160, 2))).toEqual([]);
    const large = [...bars].map((bar) => bar.repeat(3)).join('');
    expect(readCodes(barsPicture(`${large}${light(3 * after - 2)}111`, 160, 1))).toEqual([]);
    expect(readCodes(barsPicture(`${large}${light(3 * after + 2)}111`, 160, 1))).toEqual([code]);
  });

  it.each([
    ['EAN-8', ean8(EAN_8), 7], ['Code 128', code128('ABC123'), 10], ['ITF-14', itf(ITF_14), 9],
  ])('FM-P-4: %s at the edge of the picture could go on outside and does not count', (_format, bars, zone) => {
    const module = 2;
    const half = (bars.length * module) / 2;
    for (const x of [half + (zone - 2) * module, VIEW.width - half - (zone - 4) * module]) {
      expect(readCodes(pictureOf(bars, { ...VIEW, module, x, noise: 0 }, new Chance(1)))).toEqual([]);
    }
  });

  it('FM-P-4: ITF counts with exactly 14 digits and the right check digit', () => {
    expect(readCodes(barsPicture(itf(ITF_14), 160, 2))).toEqual([ITF_14]);
    expect(readCodes(barsPicture(itf('10012345678901'), 160, 2))).toEqual([]);
    expect(readCodes(barsPicture(itf('0010012345678902'), 160, 2))).toEqual([]);
    expect(readCodes(barsPicture(itf('012345678905'), 160, 2))).toEqual([]);
  });

  it.each(Object.keys(CODES) as CodeKind[])(
    'FM-P-4: %s as a hand holds it, tilted, blurred, small or cut off: read as itself or not at all', (kind) => {
      const texts: string[] = [];
      for (let index = 0; index < 4; index += 1) {
        const chance = new Chance(index + 1);
        const { text, bars } = CODES[kind](chance);
        const view = { ...VIEW, module: chance.between(1.8, 3.5), blur: chance.between(0, 1.2), noise: chance.between(4, 12),
          angle: index < 2 ? chance.between(-0.2, 0.2) : chance.between(0, 2 * Math.PI),
          x: VIEW.x + (index === 3 ? chance.between(200, 350) : 0) };
        const held = readHeld(bars, view, chance, readCodes, 3);
        if (held.text !== undefined) {
          expect(isReadable(kind) ? held.text : `not ${held.text}`).toBe(text);
          texts.push(held.text);
        }
      }
      expect(texts.length > 0).toBe(isReadable(kind));
    });

  /** Over the whole height, from there to there along the code. */
  const strip = (from: number, to: number, change: (shade: number) => number): Damage =>
    (shade, across) => (across >= from && across <= to ? change(shade) : shade);
  const [WHITE, BLACK] = [215, 40];
  const DAMAGES: Record<string, (chance: Chance) => Damage> = {
    'a light scratch': (chance) => strip(chance.between(0.05, 0.5), chance.between(0.51, 0.53), () => WHITE),
    'a dead line': (chance) => strip(0.3, chance.between(0.305, 0.33), () => WHITE),
    'a dark line': (chance) => strip(0.6, chance.between(0.605, 0.63), () => BLACK),
    'a pale band': (chance) => strip(0.7, chance.between(0.8, 1.2), (shade) => 150 + (shade - 128) * 0.1),
    'the left part covered': (chance) => strip(-1, chance.between(0.2, 0.6), () => WHITE),
    'the right part covered': (chance) => strip(chance.between(0.4, 0.8), 2, () => WHITE),
  };
  it.each(Object.keys(DAMAGES))('FM-P-4: a damaged code is read as itself or not at all: %s', (name) => {
    for (const [row, kind] of (['EAN-13', 'EAN-8', 'UPC-A', 'Code 128', 'ITF-14', 'UPC-E'] as const).entries()) {
      const chance = new Chance(100 + row);
      const { text, bars } = CODES[kind](chance);
      const held = readHeld(bars, { ...VIEW, module: 2.5, damage: DAMAGES[name]?.(chance) }, chance, readCodes, 2);
      expect([text, undefined], kind).toContain(held.text);
    }
  });
});
