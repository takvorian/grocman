import { decimalSeparator, groupSeparator, type Decimal } from './formatters';

/**
 * W00.7: decimal numbers typed by the user in the language of the user interface (de `1.234,5`, en `1,234.5`). The form
 * keeps what the user typed; these functions turn it into the canonical form the API takes (`1234.5`, a dot, no
 * groups) and back. Nothing is rounded: whether a value has too many decimals is the validator's decision.
 */

/** The result of reading a decimal input: `null` for an empty input, `undefined` when it is not a number. */
export type ParsedDecimal = `${number}` | null | undefined;

const SPACES = /[\s\u00a0\u202f]/g;
const LEADING_ZEROS = /^0+(?=\d)/;
const TRAILING_ZEROS = /0+$/;
/** Enough decimals for every value the API stores (factors have six). */
const MAX_PLAIN_FRACTION_DIGITS = 20;

function escape(text: string): string {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/** The pattern of a decimal in a language: sign, digits (groups of three, or none), the language's decimal mark. */
function decimalPattern(locale: string): RegExp {
  const decimal = escape(decimalSeparator(locale));
  const group = escape(groupSeparator(locale));
  return new RegExp(`^([+-]?)(\\d{1,3}(?:${group}\\d{3})+|\\d*)(?:${decimal}(\\d*))?$`);
}

/**
 * Reads a decimal typed in a language: `'1.234,50'` (de) → `'1234.5'`; `''` → `null`; `'1.5'` (de) → `undefined`
 * (the dot is a group separator there, and `1.5` is no valid grouping: never read as 15 or 1.5).
 */
export function parseDecimalInput(locale: string, text: string): ParsedDecimal {
  const compact = text.replace(SPACES, '');
  if (compact === '') {
    return null;
  }
  const match = decimalPattern(locale).exec(compact);
  const integer = (match?.[2] ?? '').replaceAll(groupSeparator(locale), '');
  const fraction = (match?.[3] ?? '').replace(TRAILING_ZEROS, '');
  if (match === null || (integer === '' && fraction === '')) {
    return undefined;
  }
  const sign = match[1] === '-' ? '-' : '';
  const whole = integer === '' ? '0' : integer.replace(LEADING_ZEROS, '');
  return `${sign}${whole}${fraction === '' ? '' : `.${fraction}`}` as `${number}`;
}

/** The number of decimals of a canonical decimal (`'1.25'` → 2). */
export function fractionDigitsOf(canonical: `${number}`): number {
  return canonical.split('.')[1]?.length ?? 0;
}

/** The number of digits before the decimal mark of a canonical decimal (`'-1234.5'` → 4). */
export function integerDigitsOf(canonical: `${number}`): number {
  return (canonical.split('.')[0] ?? '').replace('-', '').length;
}

/**
 * A value of the API as the user edits it in a language: `1234.5` → `'1234,5'` (de), no group separators, every
 * digit kept; `null`/`undefined` → `''`.
 */
export function decimalToInput(locale: string, value: Decimal | null | undefined): string {
  if (value === null || value === undefined) {
    return '';
  }
  return plainDecimal(value).replace('.', decimalSeparator(locale));
}

/**
 * A decimal in plain notation with a dot, every digit kept (`1e-7` → `0.0000001`): what a spreadsheet or an input
 * reads back unchanged.
 */
export function plainDecimal(value: Decimal): string {
  if (typeof value === 'string') {
    return value;
  }
  const text = String(value);
  return /e/i.test(text) ? value.toFixed(MAX_PLAIN_FRACTION_DIGITS).replace(/\.?0+$/, '') : text;
}
