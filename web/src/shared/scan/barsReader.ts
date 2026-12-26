import BarcodeFormat from '@zxing/library/es2015/core/BarcodeFormat';
import BitArray from '@zxing/library/es2015/core/common/BitArray';
import DecodeHintType from '@zxing/library/es2015/core/DecodeHintType';
import Code128Reader from '@zxing/library/es2015/core/oned/Code128Reader';
import EAN13Reader from '@zxing/library/es2015/core/oned/EAN13Reader';
import EAN8Reader from '@zxing/library/es2015/core/oned/EAN8Reader';
import ITFReader from '@zxing/library/es2015/core/oned/ITFReader';
import type OneDReader from '@zxing/library/es2015/core/oned/OneDReader';
import { code128Widths, eanWidths, misfitOf } from './barFit';
import type { GreyPicture } from './greyPicture';
import { ITF_LENGTH, isItf14 } from './itf14';

/** A code read in one row of a picture. */
interface RowReading {
  readonly text: string;
  readonly format: BarcodeFormat;
  readonly row: number;
  /** From the first to the last bar, in pixels. */
  readonly width: number;
  /** Every edge of its bars is near its place. */
  readonly isFitting: boolean;
}

interface BarFormat {
  readonly reader: OneDReader;
  /** From the points the reader names to the outer edges of the code, in modules. */
  readonly ends: readonly [number, number];
  /** How many modules a bar or a gap has on average: the width of a module follows from their number. */
  readonly modulesPerBar: number;
  /** The light modules the standard demands before and after the code. */
  readonly quiet: readonly [number, number];
  readonly isValid?: (text: string) => boolean;
  /** The widths of bars and gaps the code must have, to compare the row with them; it begins behind `from`. */
  readonly widthsOf?: (text: string, row: BitArray, from: number) => readonly number[];
}

/** The rows read lie so many pixels apart: enough of them in a small code, not too many for a slow device. */
const ROW_STEP = 6;
/** So many rows must give the same text; two could be the same mistake at one speck. */
const MIN_ROWS = 4;
/**
 * The rows that agree must spread over this part of the width of the code. A row that enters a tilted code from above
 * reads a part of it that looks like a short code, but the next rows enter elsewhere: such a part is the same only as long
 * as the row moves within one gap, at most a sixteenth of the width of the shortest code.
 */
const MIN_SPREAD = 1 / 8;
/** Bars and gaps of the shortest code, a Code 128 of two characters: a row with fewer has none. */
const MIN_BARS = 31;
/**
 * An edge may lie so many modules from its place. Measured: honest ones 0.06, 99 of 100 below 0.33; those of a digit that a
 * scratch made mostly from 0.62, but down to 0.37 in the smaller picture. A scratch that has exactly the width which another
 * digit needs cannot be seen this way.
 */
const MAX_MISFIT = 0.4;
/** A row is judged in areas of so many pixels, */
const AREA = 8;
/** together with so many areas to each side: they hold a bar and a gap even of a large code. */
const NEAR_AREAS = 3;
/** Shades between dark and light; less is a surface with grain. */
const MIN_CONTRAST = 45;
/** Bars out of focus grow a little into the light around them. */
const QUIET_TOLERANCE = 1;
const LONG_FORMATS: readonly BarcodeFormat[] = [BarcodeFormat.EAN_13];
const SHORT_FORMATS: readonly BarcodeFormat[] = [BarcodeFormat.EAN_8];

/** The row is light everywhere from `from` to `to`; what lies outside the picture is not known to be. */
function isLight(row: BitArray, from: number, to: number): boolean {
  const [start, end] = [Math.floor(from), Math.ceil(to)];
  return start >= 0 && end <= row.getSize() && (end <= start || row.isRange(start, end, false));
}

function barsBetween(row: BitArray, from: number, to: number): number {
  let count = 1;
  for (let x = Math.floor(from) + 1; x <= to; x += 1) {
    count += row.get(x) === row.get(x - 1) ? 0 : 1;
  }
  return count;
}

const HINTS = new Map<DecodeHintType, unknown>([[DecodeHintType.ALLOWED_LENGTHS, [ITF_LENGTH]]]);
/** A UPC-A is an EAN-13 that begins with 0. The library asks for three light modules around an EAN-13 itself. */
const FORMATS: readonly BarFormat[] = [
  { reader: new EAN13Reader(), ends: [1.5, 1.5], modulesPerBar: 92 / 57, quiet: [3, 3], widthsOf: eanWidths },
  { reader: new EAN8Reader(), ends: [1.5, 1.5], modulesPerBar: 64 / 41, quiet: [7, 7], widthsOf: eanWidths },
  { reader: new Code128Reader(), ends: [5.5, 7.5], modulesPerBar: 11 / 6, quiet: [10, 10],
    widthsOf: (_text, row, from) => code128Widths(row, from) },
  { reader: new ITFReader(), ends: [4, 5], modulesPerBar: 18 / 10, quiet: [9, 9], // a frame around it may stand close
    isValid: isItf14 },
];

/** What one reader finds in a row read from left to right, with the light around it that its format demands. */
function readingOf({ reader, ends, modulesPerBar, quiet, isValid, widthsOf }: BarFormat, row: BitArray, depths: Float32Array,
  rowNumber: number): RowReading | undefined {
  try {
    const result = reader.decodeRow(rowNumber, row, HINTS);
    const text = result.getText();
    const [left = 0, right = 0] = result.getResultPoints().map((point) => point.getX());
    const module = (right - left) / (barsBetween(row, left, right) * modulesPerBar);
    const [start, end] = [left - ends[0] * module, right + ends[1] * module];
    const isAlone = isLight(row, start - quiet[0] * module, start - QUIET_TOLERANCE * module)
      && isLight(row, end + QUIET_TOLERANCE * module, end + quiet[1] * module);
    if (!isAlone || isValid?.(text) === false) {
      return undefined;
    }
    const isFitting = widthsOf === undefined
      || misfitOf(widthsOf(text, row, start - module), depths, start - module, end + module, module) <= MAX_MISFIT;
    return { text, format: result.getBarcodeFormat(), row: rowNumber, width: end - start, isFitting };
  } catch { // how the library says that there is nothing
    return undefined;
  }
}

/** The shades of a row, each the mean of the pixel and those above and below it: less grain. */
function shadesOf({ data, width, height }: GreyPicture, y: number): Float32Array {
  const shades = new Float32Array(width);
  const [above, below] = [Math.max(0, y - 1) * width, Math.min(height - 1, y + 1) * width];
  for (let x = 0; x < width; x += 1) {
    shades[x] = ((data[above + x] ?? 0) + (data[y * width + x] ?? 0) + (data[below + x] ?? 0)) / 3;
  }
  return shades;
}

/**
 * Dark and light by the surroundings: half way between the lightest and the darkest pixel near by. The library judges a
 * row as a whole and finds hardly anything on a table of another shade, or judges squares, which lose thin bars. Fills
 * `depths` with how far each pixel is above (light) or below (dark) that middle.
 */
function darkIn(shades: Float32Array, dark: BitArray, depths: Float32Array): void {
  const count = Math.ceil(shades.length / AREA);
  const [darkest, lightest] = [new Float32Array(count).fill(Infinity), new Float32Array(count)];
  shades.forEach((shade, x) => {
    const area = Math.floor(x / AREA);
    darkest[area] = Math.min(darkest[area] ?? 0, shade);
    lightest[area] = Math.max(lightest[area] ?? 0, shade);
  });
  dark.clear();
  depths.fill(1);
  for (let area = 0; area < count; area += 1) {
    let [low, high] = [Infinity, 0];
    for (let near = Math.max(0, area - NEAR_AREAS); near <= Math.min(count - 1, area + NEAR_AREAS); near += 1) {
      low = Math.min(low, darkest[near] ?? low);
      high = Math.max(high, lightest[near] ?? high);
    }
    const end = high - low < MIN_CONTRAST ? 0 : Math.min(shades.length, (area + 1) * AREA);
    for (let x = area * AREA; x < end; x += 1) {
      const shade = shades[x] ?? 0;
      const sharpened = 2 * shade - ((shades[x - 1] ?? shade) + (shades[x + 1] ?? shade)) / 2;
      depths[x] = sharpened - (low + high) / 2;
      if (sharpened < (low + high) / 2) {
        dark.set(x);
      }
    }
  }
}

/** Everything the rows of a picture give, each read in both directions. */
function readingsIn(picture: GreyPicture): RowReading[] {
  const readings: RowReading[] = [];
  const row = new BitArray(picture.width);
  const depths = new Float32Array(picture.width);
  for (let y = Math.floor(ROW_STEP / 2); y < picture.height; y += ROW_STEP) {
    darkIn(shadesOf(picture, y), row, depths);
    const directions = barsBetween(row, 0, picture.width - 1) < MIN_BARS ? 0 : 2;
    for (let direction = 0; direction < directions; direction += 1) {
      readings.push(...FORMATS.map((format) => readingOf(format, row, depths, y)).filter((reading) => reading !== undefined));
      row.reverse();
      depths.reverse();
    }
  }
  return readings;
}

/** Enough rows, far enough apart. */
function isConfirmed(readings: readonly RowReading[]): boolean {
  const rows = readings.map(({ row }) => row);
  const spread = Math.max(...rows) - Math.min(...rows);
  return new Set(rows).size >= MIN_ROWS && spread >= MIN_SPREAD * Math.max(...readings.map(({ width }) => width));
}

/**
 * W04.4, FM-P-4: the barcode of a picture, given as it is and turned by a quarter, and the same made smaller: the smaller
 * ones are read only when the others give nothing. Rather none than a wrong one: the rows of all pictures read so far must
 * agree, except that a row through a tilted EAN-13 may see a shorter code in its middle. Rows whose bars do not fit confirm
 * nothing, and where they are the most the code is damaged: a scratch is less clear in the smaller picture.
 */
export function barsOf(pictures: Iterable<readonly GreyPicture[]>): string | undefined {
  const all: RowReading[] = [];
  for (const picture of pictures) {
    const perSide = picture.map(readingsIn);
    all.push(...perSide.flat());
    const hasLong = all.some(({ format }) => LONG_FORMATS.includes(format));
    const counted = all.filter(({ format }) => !hasLong || !SHORT_FORMATS.includes(format));
    const fitting = counted.filter(({ isFitting }) => isFitting);
    const texts = new Set(fitting.map(({ text }) => text));
    if (texts.size > 1 || (fitting.length > 0 && fitting.length <= counted.length / 2)) {
      return undefined;
    }
    const [text] = texts;
    if (text !== undefined && perSide.some((side) => isConfirmed(side.filter((reading) => fitting.includes(reading))))) {
      const isUpcA = fitting[0]?.format === BarcodeFormat.EAN_13 && text.startsWith('0');
      return isUpcA ? text.slice(1) : text;
    }
  }
  return undefined;
}
