import BarcodeFormat from '@zxing/library/es2015/core/BarcodeFormat';
import type BitArray from '@zxing/library/es2015/core/common/BitArray';
import NotFoundException from '@zxing/library/es2015/core/NotFoundException';
import AbstractUPCEANReader from '@zxing/library/es2015/core/oned/AbstractUPCEANReader';
import Result from '@zxing/library/es2015/core/Result';
import OneDReader from '@zxing/library/es2015/core/oned/OneDReader';
import ResultPoint from '@zxing/library/es2015/core/ResultPoint';

const DIGITS = 6;
const L_PATTERNS = AbstractUPCEANReader.L_PATTERNS;
/** The digits in both sets of bars; the second one is the first mirrored. */
const PATTERNS = [...L_PATTERNS, ...L_PATTERNS.map((pattern) => Int32Array.from(pattern).reverse())];
const SECOND_SET = L_PATTERNS.length;
/**
 * Which of the six digits are from the second set (bits, the first digit highest) says the check digit: the index here,
 * for number system 0; number system 1 has every bit the other way round.
 */
const CHECK_DIGITS = [0x38, 0x34, 0x32, 0x31, 0x2c, 0x26, 0x23, 0x2a, 0x29, 0x25];
const ALL_DIGITS = 0x3f;
/** The bars at the end: light and dark in turn, one module each. */
const END_PATTERN = Int32Array.from([1, 1, 1, 1, 1, 1]);

/** The UPC-A that a UPC-E of eight digits is short for (GS1: zeros left out by the last of the six digits). */
export function upcAOf(code: string): string {
  const [system = '', check = ''] = [code[0], code[7]];
  const digits = code.slice(1, 7);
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

/**
 * FM-P-4: reads UPC-E, the short code of small packages. The reader the library has for it never finds one (0.23.0: what it
 * reads of the six digits is lost); this one uses the same parts of the library.
 */
export default class UpcEReader extends OneDReader {
  override decodeRow(rowNumber: number, row: BitArray): Result {
    const start = AbstractUPCEANReader.findStartGuardPattern(row);
    let offset = start[1] ?? 0;
    let digits = '';
    let secondSet = 0;
    for (let index = 0; index < DIGITS; index += 1) {
      const widths = Int32Array.from([0, 0, 0, 0]);
      const match = AbstractUPCEANReader.decodeDigit(row, widths, offset, PATTERNS);
      digits += String(match % SECOND_SET);
      secondSet = secondSet * 2 + (match >= SECOND_SET ? 1 : 0);
      offset = widths.reduce((sum, width) => sum + width, offset);
    }
    const [endStart = 0, end = 0] = AbstractUPCEANReader.findGuardPatternWithoutCounters(row, offset, true, END_PATTERN);
    const quietEnd = end + (end - endStart);
    const system = CHECK_DIGITS.includes(secondSet) ? 0 : 1;
    const check = CHECK_DIGITS.indexOf(system === 0 ? secondSet : ALL_DIGITS - secondSet);
    const code = `${system}${digits}${check}`;
    // the left half of an EAN-13 looks alike, but more bars follow it at once
    if (endStart !== offset || quietEnd >= row.getSize() || !row.isRange(end, quietEnd, false) || check < 0
      || !AbstractUPCEANReader.checkStandardUPCEANChecksum(upcAOf(code))) {
      throw new NotFoundException();
    }
    return new Result(code, new Uint8Array(), 0, [new ResultPoint(start[0] ?? 0, rowNumber), new ResultPoint(end, rowNumber)],
      BarcodeFormat.UPC_E, 0);
  }
}
