import { randomInt, randomUUID } from 'node:crypto';

const MARK_LENGTH = 10;
const BARCODE_LENGTH = 13;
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
  const digits = Array.from({ length: BARCODE_LENGTH - IN_STORE_PREFIX.length }, () => randomInt(10));
  return IN_STORE_PREFIX + digits.join('');
}
