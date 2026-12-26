import AbstractUPCEANReader from '@zxing/library/es2015/core/oned/AbstractUPCEANReader';

const L_PATTERNS = AbstractUPCEANReader.L_PATTERNS;
const EAN_13_LENGTH = 13;
/** Which of the six left digits of an EAN-13 are mirrored (bits, the first digit highest) says its first digit: the index. */
const MIRRORED = [0x00, 0x0b, 0x0d, 0x0e, 0x13, 0x19, 0x1c, 0x15, 0x16, 0x1a];
const [SIDE, MIDDLE] = [[1, 1, 1], [1, 1, 1, 1, 1]];
/** Shift, scale, and what a slanted view (square) and a round package (cube) do to the distances. */
const SMOOTH_DEGREE = 3;

/** The widths of all bars and gaps an EAN-13 or EAN-8 must have, in modules. */
function widthsOf(text: string): number[] {
  const isLong = text.length === EAN_13_LENGTH;
  const digits = [...(isLong ? text.slice(1) : text)].map(Number);
  const mirrored = isLong ? MIRRORED[Number(text[0])] ?? 0 : 0;
  const half = digits.length / 2;
  const bars = digits.map((digit, index) => {
    const pattern = [...(L_PATTERNS[digit] ?? [])];
    return index < half && (mirrored >> (half - 1 - index)) % 2 === 1 ? pattern.reverse() : pattern;
  });
  return [SIDE, ...bars.slice(0, half), MIDDLE, ...bars.slice(half), SIDE].flat();
}

/**
 * Where dark (below 0) and light change from `from` to `to`, between two pixels as their shades say: in a small code a pixel is
 * half a module.
 */
function edgesIn(depths: Float32Array, from: number, to: number): number[] {
  const edges: number[] = [];
  for (let x = Math.max(1, Math.floor(from)); x <= Math.min(depths.length - 1, to); x += 1) {
    const [before, after] = [depths[x - 1] ?? 0, depths[x] ?? 0];
    if (before < 0 !== after < 0) {
      edges.push(x - after / (after - before));
    }
  }
  return edges;
}

const product = (one: readonly number[], other: readonly number[]): number =>
  one.reduce((sum, value, index) => sum + value * (other[index] ?? 0), 0);
const without = (values: readonly number[], part: readonly number[]): number[] => {
  const share = product(values, part) / product(part, part);
  return values.map((value, index) => value - share * (part[index] ?? 0));
};

/**
 * FM-P-4: how far, in modules, an edge between `from` and `to` lies from where the code read there must have it; infinite if
 * their number is another. The library accepts bars that are far from fitting: a scratch over the whole height of a code
 * makes one digit into another, the same in every row. What a slanted view or a bottle does to the distances is smooth
 * along the code and taken off first (least squares).
 */
export function misfitOf(text: string, depths: Float32Array, from: number, to: number, module: number): number {
  const edges = edgesIn(depths, from, to);
  const places = [0];
  widthsOf(text).forEach((width, index) => places.push((places[index] ?? 0) + width));
  if (edges.length !== places.length) {
    return Infinity;
  }
  const middle = (places.at(-1) ?? 0) / 2;
  const smooth: number[][] = [];
  let rest: readonly number[] = edges;
  for (let degree = 0; degree <= SMOOTH_DEGREE; degree += 1) {
    const power = smooth.reduce(without, places.map((place) => ((place - middle) / middle) ** degree));
    smooth.push(power);
    rest = without(rest, power);
  }
  return Math.max(...rest.map(Math.abs)) / module;
}
