import { randomInt, randomUUID } from 'node:crypto';

const MARK_LENGTH = 10;
const BARCODE_LENGTH = 13;
const CHECK_DIGIT_BASE = 10;
/** EAN-13: every second digit counts three times. */
const WEIGHTS = [1, 3] as const;
/** First digit of the numbers a shop assigns itself: never the barcode of a real product. */
const IN_STORE_PREFIX = '2';

/** A mark no other test and no other run has: for names, user names and searches. */
export function uniqueMark(): string {
  return randomUUID().replaceAll('-', '').slice(0, MARK_LENGTH);
}

export function uniqueName(name: string): string {
  return `${name} ${uniqueMark()}`;
}

export function uniqueBarcode(): string {
  return withRandomDigits(IN_STORE_PREFIX, BARCODE_LENGTH);
}

/** An EAN-13 with the right check digit: only such a barcode is searched for at a service (FM-BC-4). */
export function uniqueArticleNumber(prefix: string): string {
  const digits = withRandomDigits(prefix, BARCODE_LENGTH - 1);
  const sum = Array.from(digits, Number).reduce((total, digit, index) => total + digit * (WEIGHTS[index % 2] ?? 0), 0);
  return digits + String((CHECK_DIGIT_BASE - (sum % CHECK_DIGIT_BASE)) % CHECK_DIGIT_BASE);
}

function withRandomDigits(prefix: string, length: number): string {
  return prefix + Array.from({ length: length - prefix.length }, () => randomInt(10)).join('');
}
