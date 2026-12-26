import type { GreyPicture } from '@/shared/scan/greyPicture';
import { code128, ean13, ean8, itf, upcE } from './drawnCodes';

/**
 * Test support only (W04.4, FM-P-4): codes as a camera sees them, at any angle, near or far, out of focus, with grain and
 * cut off at the edge; the same in every run for the same seed.
 */
export class Chance {
  constructor(private state: number) {}

  /** From 0 to 1, without 1 (mulberry32). */
  next(): number {
    this.state = (this.state + 0x6d2b79f5) | 0;
    let mixed = Math.imul(this.state ^ (this.state >>> 15), 1 | this.state);
    mixed = (mixed + Math.imul(mixed ^ (mixed >>> 7), 61 | mixed)) ^ mixed;
    return ((mixed ^ (mixed >>> 14)) >>> 0) / 2 ** 32;
  }

  between(from: number, to: number): number {
    return from + this.next() * (to - from);
  }

  below(limit: number): number {
    return Math.floor(this.next() * limit);
  }

  digits(count: number): string {
    return Array.from({ length: count }, () => this.below(10)).join('');
  }
}

/** GS1: the digits with the check digit behind them. */
export function withCheckDigit(digits: string): string {
  const sum = [...digits].reverse().reduce((total, digit, index) => total + Number(digit) * (index % 2 === 0 ? 3 : 1), 0);
  return digits + String((10 - (sum % 10)) % 10);
}

/** The UPC-A that a UPC-E of eight digits is short for (GS1: zeros left out by the last of the six digits). */
function upcAOf(code: string): string {
  const [system = '', digits, check = ''] = [code[0], code.slice(1, 7), code[7]];
  const last = Number(digits[5]);
  if (last <= 2) {
    return `${system}${digits.slice(0, 2)}${last}0000${digits.slice(2, 5)}${check}`;
  }
  if (last === 3) {
    return `${system}${digits.slice(0, 3)}00000${digits.slice(3, 5)}${check}`;
  }
  return last === 4 ? `${system}${digits.slice(0, 4)}00000${digits[4]}${check}`
    : `${system}${digits.slice(0, 5)}0000${last}${check}`;
}

const CHARACTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-';
/** A UPC-E whose zeros could not be left out in another way. */
function anyUpcE(chance: Chance): string {
  const digits = `${chance.below(2)}${chance.digits(6)}`;
  const full = upcAOf(`${digits}0`).slice(0, -1);
  return digits + withCheckDigit(full).slice(-1);
}

export interface DrawnCode {
  /** What a scanner says. */
  readonly text: string;
  readonly bars: string;
}
const drawnBy = (draw: (text: string) => string, text: string): DrawnCode => ({ text, bars: draw(text) });

/** The formats that are read, and those that are not: as such (`UPC-E`), or because only a part could be. */
export const CODES = {
  'EAN-13': (chance: Chance) => drawnBy(ean13, withCheckDigit(`${chance.below(9) + 1}${chance.digits(11)}`)),
  'EAN-8': (chance: Chance) => drawnBy(ean8, withCheckDigit(chance.digits(7))),
  'UPC-A': (chance: Chance) => drawnBy((text) => ean13(`0${text}`), withCheckDigit(chance.digits(11))),
  'UPC-E': (chance: Chance) => drawnBy(upcE, anyUpcE(chance)),
  'Code 128': (chance: Chance) => drawnBy(code128, Array.from({ length: 4 + chance.below(12) },
    () => CHARACTERS[chance.below(CHARACTERS.length)]).join('')),
  'ITF-14': (chance: Chance) => drawnBy(itf, withCheckDigit(chance.digits(13))),
  'ITF-12': (chance: Chance) => drawnBy(itf, chance.digits(12)),
  'ITF-16': (chance: Chance) => drawnBy(itf, chance.digits(16)),
  'ITF-18': (chance: Chance) => drawnBy(itf, chance.digits(18)),
  'ITF-20': (chance: Chance) => drawnBy(itf, chance.digits(20)),
} as const;
export type CodeKind = keyof typeof CODES;
export const isReadable = (kind: CodeKind): boolean => !['UPC-E', 'ITF-12', 'ITF-16', 'ITF-18', 'ITF-20'].includes(kind);

/** What a mark on the package does to a shade; `across` from 0 to 1 along the code, `down` in modules from its middle. */
export type Damage = (shade: number, across: number, down: number) => number;

export interface View {
  readonly width: number;
  readonly height: number;
  /** Where the middle of the code is. */
  readonly x: number;
  readonly y: number;
  /** Radians. */
  readonly angle: number;
  /** Pixels per module, the thinnest bar. */
  readonly module: number;
  /** Pixels a point spreads to each side. */
  readonly blur: number;
  /** Shades to each side. */
  readonly noise: number;
  readonly damage?: Damage;
  /** How far the camera looks from the side: the nearer end of the code is so much larger than its middle (0.05: a twentieth). */
  readonly slant?: number;
  /** The part of the way around a round package that half of the code takes, in radians. */
  readonly bend?: number;
}

const DARK = 40;
const LIGHT = 215;
const TABLE = 150;
/** The label around the bars, in modules. */
const LABEL = { side: 12, edge: 6 };
/** The height of the bars, in modules: that of an EAN-13 in its standard size. */
const BAR_HEIGHT = 69;
/** Each pixel is the mean of so many points along each side. */
const POINTS = 2;

function shadeAt(bars: string, across: number, down: number, barHeight: number): number {
  if (across < -LABEL.side || across >= bars.length + LABEL.side || Math.abs(down) > barHeight / 2 + LABEL.edge) {
    return TABLE;
  }
  return bars[Math.floor(across)] === '1' && Math.abs(down) <= barHeight / 2 ? DARK : LIGHT;
}

/** Along the rows (`step` 1) or the columns (`step` the width), falling off to both sides. */
function blurred(data: Float32Array, blur: number, step: number): Float32Array {
  const reach = Math.ceil(blur);
  const weights = Array.from({ length: 2 * reach + 1 }, (_, index) => Math.max(0, 1 - Math.abs(index - reach) / (blur + 1)));
  const total = weights.reduce((sum, weight) => sum + weight, 0);
  return data.map((_shade, at) => weights.reduce((sum, weight, index) =>
    sum + weight * (data[at + (index - reach) * step] ?? TABLE), 0) / total);
}

/** Where on the package a point of the picture is, both from -1 to 1 along the code. */
function unrolled(seen: number, slant: number, bend: number): number {
  const straight = seen / (1 - slant * seen);
  return bend === 0 ? straight : Math.asin(Math.max(-1, Math.min(1, straight * Math.sin(bend)))) / bend;
}

/** `barHeight` in modules. */
export function pictureOf(bars: string, view: View, chance: Chance, barHeight = BAR_HEIGHT): GreyPicture {
  const { width, height, x, y, angle, module, blur, noise, damage = (shade) => shade, slant = 0, bend = 0 } = view;
  const [cos, sin] = [Math.cos(angle) / module, Math.sin(angle) / module];
  let shades = new Float32Array(width * height);
  for (let index = 0; index < shades.length; index += 1) {
    let sum = 0;
    for (let point = 0; point < POINTS ** 2; point += 1) {
      const dx = (index % width) + ((point % POINTS) + 0.5) / POINTS - x;
      const dy = Math.floor(index / width) + (Math.floor(point / POINTS) + 0.5) / POINTS - y;
      const across = unrolled((dx * cos + dy * sin) / (bars.length / 2), slant, bend);
      const down = dy * cos - dx * sin;
      sum += damage(shadeAt(bars, (across + 1) * (bars.length / 2), down, barHeight), (across + 1) / 2, down);
    }
    shades[index] = sum / POINTS ** 2;
  }
  if (blur > 0) {
    shades = new Float32Array(blurred(blurred(shades, blur, 1), blur, width));
  }
  return { data: Uint8ClampedArray.from(shades, (shade) => shade + chance.between(-noise, noise)), width, height };
}

/** A hand does not hold still: the next picture is a little beside the last. */
export function shaken(view: View, chance: Chance): View {
  return { ...view, x: view.x + chance.between(-4, 4), y: view.y + chance.between(-4, 4),
    angle: view.angle + chance.between(-0.01, 0.01), module: view.module * chance.between(0.99, 1.01) };
}

/** W04.4: what counts after two readings in a row (`useCameraScan`), and after how many pictures. */
export function readHeld(bars: string, view: View, chance: Chance, read: (picture: GreyPicture) => string[],
  frames: number): { text: string | undefined; frames: number } {
  let before: string[] = [];
  for (let frame = 1; frame <= frames; frame += 1) {
    const codes = read(pictureOf(bars, shaken(view, chance), chance));
    const text = codes.find((code) => before.includes(code));
    if (text !== undefined) {
      return { text, frames: frame };
    }
    before = codes;
  }
  return { text: undefined, frames };
}
