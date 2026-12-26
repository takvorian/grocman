import { readFileSync } from 'node:fs';
import { gunzipSync } from 'node:zlib';
import { describe, expect, it } from 'vitest';
import { Chance, CODES, isReadable, pictureOf, readHeld, type CodeKind, type View } from '@/test/scan/cameraPictures';
import { barsPicture, code128, ean13, ean8, itf, stacked, upcE } from '@/test/scan/drawnCodes';
import type { GreyPicture } from './greyPicture';
import { readCodes } from './libraryDecoder';

const EAN_13 = '4001234567891';
const OTHER_EAN_13 = '4012345678901';
const EAN_8 = '40123455';
const UPC_E = '01234565';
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
  it.each([
    ['ean8_47789883_47129283', '47789883'], ['upce_16245969_16040504', '16245969'], ['upce_00166012_18169018', '00166012'],
  ])('FM-P-4: thin bars are read as they are, not as in the smaller picture: %s', (name, code) => {
    expect(readCodes(savedPicture(name))).toEqual([code]);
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
    expect(readCodes(barsPicture(upcE(UPC_E), 40, 2))).toEqual([UPC_E]);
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
    expect(readCodes(stacked(barsPicture(ean13(EAN_13), 7), barsPicture(upcE(UPC_E))))).toEqual([]);
  });

  it.each([
    ['EAN-8', EAN_8, ean8(EAN_8), 7, 7], ['UPC-E', UPC_E, upcE(UPC_E), 9, 7], ['Code 128', 'ABC123', code128('ABC123'), 10, 10],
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
    ['EAN-8', ean8(EAN_8), 7], ['UPC-E', upcE(UPC_E), 9], ['Code 128', code128('ABC123'), 10], ['ITF-14', itf(ITF_14), 9],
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
});
