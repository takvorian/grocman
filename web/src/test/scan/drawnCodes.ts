import { encode } from 'uqr';
import type { GreyPicture } from '@/shared/scan/greyPicture';

/** Test support only (FM-P-4, FM-QR-2): draws codes as they are printed; `1` is a dark module. */
const LEFT_ODD = ['0001101', '0011001', '0010011', '0111101', '0100011', '0110001', '0101111', '0111011', '0110111', '0001011'];
const mirrored = (bits: string): string => [...bits].reverse().join('');
const inverted = (bits: string): string => [...bits].map((bit) => (bit === '1' ? '0' : '1')).join('');
const RIGHT = LEFT_ODD.map(inverted);
const LEFT_EVEN = RIGHT.map(mirrored);
/** Which digits of the left half are even: this is where the first digit of an EAN-13 is. */
const FIRST_DIGIT = ['OOOOOO', 'OOEOEE', 'OOEEOE', 'OOEEEO', 'OEOOEE', 'OEEOOE', 'OEEEOO', 'OEOEOE', 'OEOEEO', 'OEEOEO'];
/** The same for the check digit of a UPC-E whose number system is 0. */
const UPC_E_PARITY = ['EEEOOO', 'EEOEOO', 'EEOOEO', 'EEOOOE', 'EOEEOO', 'EOOEEO', 'EOOOEE', 'EOEOEO', 'EOEOOE', 'EOOEOE'];

const half = (digits: string, parity: string): string => [...digits]
  .map((digit, index) => (parity[index] === 'E' ? LEFT_EVEN : LEFT_ODD)[Number(digit)]).join('');
const right = (digits: string): string => [...digits].map((digit) => RIGHT[Number(digit)]).join('');

export const ean13 = (code: string): string =>
  `101${half(code.slice(1, 7), FIRST_DIGIT[Number(code[0])] ?? '')}01010${right(code.slice(7))}101`;
export const ean8 = (code: string): string => `101${half(code.slice(0, 4), 'OOOO')}01010${right(code.slice(4))}101`;
const otherSet = (parity: string): string => [...parity].map((set) => (set === 'E' ? 'O' : 'E')).join('');
/** Eight digits: the number system 0 or 1, six digits and the check digit. */
export function upcE(code: string): string {
  const parity = UPC_E_PARITY[Number(code[7])] ?? '';
  return `101${half(code.slice(1, 7), code[0] === '0' ? parity : otherSet(parity))}010101`;
}

const ITF_DIGITS = ['nnwwn', 'wnnnw', 'nwnnw', 'wwnnn', 'nnwnw', 'wnwnn', 'nwwnn', 'nnnww', 'wnnwn', 'nwnwn'];
const WIDE = 3;
export function itf(code: string): string {
  const width = (kind: string | undefined): number => (kind === 'w' ? WIDE : 1);
  let bars = '1010';
  for (let index = 0; index < code.length; index += 2) {
    const [dark, light] = [ITF_DIGITS[Number(code[index])] ?? '', ITF_DIGITS[Number(code[index + 1])] ?? ''];
    for (let element = 0; element < dark.length; element += 1) {
      bars += '1'.repeat(width(dark[element])) + '0'.repeat(width(light[element]));
    }
  }
  return `${bars}${'1'.repeat(WIDE)}01`;
}

/** Widths of bars and gaps of every character by its value; the last one is the end. */
const CODE_128 = ('212222 222122 222221 121223 121322 131222 122213 122312 132212 221213 221312 231212 112232 122132 122231 '
  + '113222 123122 123221 223211 221132 221231 213212 223112 312131 311222 321122 321221 312212 322112 322211 '
  + '212123 212321 232121 111323 131123 131321 112313 132113 132311 211313 231113 231311 112133 112331 132131 '
  + '113123 113321 133121 313121 211331 231131 213113 213311 213131 311123 311321 331121 312113 312311 332111 '
  + '314111 221411 431111 111224 111422 121124 121421 141122 141221 112214 112412 122114 122411 142112 142211 '
  + '241211 221114 413111 241112 134111 111242 121142 121241 114212 124112 124211 411212 421112 421211 212141 '
  + '214121 412121 111143 111341 131141 114113 114311 411113 411311 113141 114131 311141 411131 211412 211214 '
  + '211232 2331112').split(' ');
const CODE_128_START_B = 104;
const CODE_128_STOP = 106;
const CODE_128_MODULUS = 103;
const FIRST_CHARACTER = 32;
/** In code set B: letters, digits and signs, one character each. */
export function code128(text: string): string {
  const values = [...text].map((character) => character.charCodeAt(0) - FIRST_CHARACTER);
  const check = values.reduce((sum, value, index) => sum + value * (index + 1), CODE_128_START_B) % CODE_128_MODULUS;
  return [CODE_128_START_B, ...values, check, CODE_128_STOP].map((value) => [...(CODE_128[value] ?? '')]
    .map((width, index) => (index % 2 === 0 ? '1' : '0').repeat(Number(width))).join('')).join('');
}

const DARK = 40;
const LIGHT = 215;

/** A grey surface with dark modules, `scale` pixels wide, in the middle; not pure black on white, as in a real picture. */
function drawn(rows: readonly string[], scale: number, rowHeight: number, width: number, height: number): GreyPicture {
  const data = new Uint8ClampedArray(width * height).fill(LIGHT);
  const left = Math.floor((width - (rows[0]?.length ?? 0) * scale) / 2);
  const top = Math.floor((height - rows.length * rowHeight) / 2);
  rows.forEach((row, index) => {
    for (let y = top + index * rowHeight; y < top + (index + 1) * rowHeight; y += 1) {
      for (let x = 0; x < row.length * scale; x += 1) {
        if (row[Math.floor(x / scale)] === '1') {
          data[y * width + left + x] = DARK;
        }
      }
    }
  });
  return { data, width, height };
}

/** `height` in pixels; `module`: the pixels of the thinnest bar. */
export const barsPicture = (bars: string, height = 160, module = 3): GreyPicture => drawn([bars], module, height, 640, 480);
/** One below the other. */
export const stacked = (upper: GreyPicture, lower: GreyPicture): GreyPicture =>
  ({ data: new Uint8ClampedArray([...upper.data, ...lower.data]), width: upper.width, height: upper.height + lower.height });
/** `1` and `0` for the modules of a QR code. */
export const qrPicture = (text: string): GreyPicture => drawn(encode(text, { ecc: 'M' }).data
  .map((row) => row.map((dark) => (dark ? '1' : '0')).join('')), 6, 6, 640, 480);

/** A quarter turn, as when the package is held sideways. */
export function sideways({ data, width, height }: GreyPicture): GreyPicture {
  const result = new Uint8ClampedArray(data.length);
  data.forEach((value, index) => {
    result[(index % width) * height + height - 1 - Math.floor(index / width)] = value;
  });
  return { data: result, width: height, height: width };
}
/** Half a turn: upside down. */
export const upsideDown = ({ data, width, height }: GreyPicture): GreyPicture =>
  ({ data: new Uint8ClampedArray(data).reverse(), width, height });

/** As a camera sees it out of focus, on a table of another shade: `blur` pixels to each side, grain of `noise` shades. */
export function outOfFocus({ data, width, height }: GreyPicture, blur: number, noise: number): GreyPicture {
  const margin = 40;
  const result = new Uint8ClampedArray(data.length);
  data.forEach((_value, index) => {
    const [x, y] = [index % width, Math.floor(index / width)];
    const isTable = x < margin || x >= width - margin || y < margin || y >= height - margin;
    let sum = 0;
    for (let from = -blur; from <= blur; from += 1) {
      sum += data[index + from] ?? LIGHT;
    }
    const grain = ((index * 7919) % 101) / 100 - 0.5; // the same in every run
    result[index] = (isTable ? (DARK + LIGHT) / 2 : sum / (2 * blur + 1)) + grain * noise;
  });
  return { data: result, width, height };
}
