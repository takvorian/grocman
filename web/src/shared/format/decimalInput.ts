import { decimalSeparator, groupSeparator, type Decimal } from './formatters';

/**
 * W00.7: decimal numbers typed by the user in the language of the user interface (de `1.234,5`, en `1,234.5`). The form
 * keeps what the user typed; these functions turn it into the canonical form the API takes (`1234.5`, a dot, no
 * groups) and back. Nothing is rounded: whether a value has too many decimals is the validator's decision.
 */

/** The result of reading a decimal input: `null` for an empty input, `undefined` when it is not a number. */
export type ParsedDecimal = `${number}` | null | undefined;

const SPACE_LIKE = /[ \u00a0\u202f]/g;
const SPACE_LIKE_ONE = /^[ \u00a0\u202f]$/;

/**
 * W00.7: the value of a decimal field whose text is no number (`UiDecimalField`): the rules report it as "not a
 * number"; it is never sent.
 */
export const NOT_A_DECIMAL = 'NaN';
const LEADING_ZEROS = /^0+(?=\d)/;
const TRAILING_ZEROS = /0+$/;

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
  const group = groupSeparator(locale);
  // Spaces count only where the language groups with a space (and then only in proper groups); ASCII digits only.
  const trimmed = text.trim();
  const compact = SPACE_LIKE_ONE.test(group) ? trimmed.replace(SPACE_LIKE, group) : trimmed;
  if (compact === '') {
    return null;
  }
  const match = decimalPattern(locale).exec(compact);
  const integer = (match?.[2] ?? '').replaceAll(groupSeparator(locale), '');
  const fraction = (match?.[3] ?? '').replace(TRAILING_ZEROS, '');
  if (match === null || (integer === '' && fraction === '')) {
    return undefined;
  }
  const whole = integer === '' ? '0' : integer.replace(LEADING_ZEROS, '');
  const sign = match[1] === '-' && (whole !== '0' || fraction !== '') ? '-' : '';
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

/** A number in exponent notation (`1.5e-7`, `1e+21`, as `String(number)` writes it) moved into plain notation. */
function withoutExponent(text: string): string {
  const match = /^(-?)(\d)(?:\.(\d+))?e([+-]\d+)$/i.exec(text);
  if (match === null) {
    return text;
  }
  const [, sign, first, rest = '', exponent] = match;
  const digits = `${first}${rest}`;
  const point = 1 + Number(exponent);
  if (point <= 0) {
    return `${sign}0.${'0'.repeat(-point)}${digits}`;
  }
  if (point >= digits.length) {
    return `${sign}${digits}${'0'.repeat(point - digits.length)}`;
  }
  return `${sign}${digits.slice(0, point)}.${digits.slice(point)}`;
}

/**
 * A decimal in plain notation with a dot, every digit kept (`1e-7` → `0.0000001`, `1e21` → `1000000000000000000000`):
 * what a spreadsheet or an input reads back unchanged.
 */
export function plainDecimal(value: Decimal): string {
  return typeof value === 'string' ? value : withoutExponent(String(value));
}

const CANONICAL = /^-?(0|[1-9]\d*)(\.\d*[1-9])?$/;

/** Whether a text is a canonical decimal (`1234.5`, `-0.25`, `7`): what a decimal field holds. */
export function isCanonicalDecimal(value: unknown): value is `${number}` {
  return typeof value === 'string' && CANONICAL.test(value) && value !== '-0';
}

/** Whether the API's JSON number carries the canonical decimal unchanged (a double holds about 15 digits). */
export function fitsApiNumber(canonical: `${number}`): boolean {
  return plainDecimal(Number(canonical)) === canonical;
}

/**
 * W00.7: a decimal field's value as the API's JSON number: `''` → `null`; a value a double would change (too many
 * digits) is refused, never rounded (the field's rule reports it before saving).
 */
export function toApiNumber(canonical: string): number | null {
  if (canonical === '') {
    return null;
  }
  if (!isCanonicalDecimal(canonical) || !fitsApiNumber(canonical)) {
    throw new RangeError(`Not sendable as a JSON number: ${canonical}`);
  }
  return Number(canonical);
}

/** A JSON number of the API as a decimal field's value (`1e-7` → `'0.0000001'`); absent → `''`. */
export function fromApiNumber(value: number | null | undefined): string {
  return value === null || value === undefined ? '' : plainDecimal(value);
}
