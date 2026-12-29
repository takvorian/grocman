import {
  fitsApiNumber, fractionDigitsOf, integerDigitsOf, isCalendarDate, isCanonicalDecimal, isLocalDateTime, MAX_DATE, MIN_DATE, NOT_A_DECIMAL,
} from '@/shared/format';
import { textKey, type TextKey } from '@/shared/i18n';
import type { StoredArgument } from './storedArguments';

/**
 * W00.7: client-side rules of a form field. A validator returns `undefined` when the value is fine, else a message: a
 * stable code (like the server's field error codes) and a text key with its arguments. Numbers and dates among them are
 * passed as such (`{ number }`, `{ date }`), so that the message follows a language switch (Q-I18N-3). Validators other than
 * `required` accept an empty value, so "optional, but if given then valid" is just leaving `required` out.
 */
export interface ValidationMessage {
  code: string;
  key: TextKey;
  args?: readonly StoredArgument[];
}

export interface ValidationContext {
  /** All values of the form, for rules that compare fields. */
  values: unknown;
  /** The field that is checked (`lines[2].unit`), for a rule of `lines[].unit` that depends on its row. */
  path?: string;
}

/** The example in the "not a number" message: shows the decimal mark of the language. */
const EXAMPLE = 1234.5;

export type Validator = (value: unknown, context: ValidationContext) => ValidationMessage | undefined;

/** Rules per field path; `[]` stands for every index (`lines[].amount`). */
export type FormRules = Record<string, readonly Validator[]>;

function isEmpty(value: unknown): boolean {
  return value === null || value === undefined || (typeof value === 'string' && value.trim() === '')
    || (Array.isArray(value) && value.length === 0);
}

/** Something must be entered or chosen (white space alone counts as nothing). */
export function required(): Validator {
  return (value) => (isEmpty(value) ? { code: 'REQUIRED', key: textKey('web.form.required') } : undefined);
}

/** At most `max` characters (UTF-16 code units, as the server counts them). */
export function maxLength(max: number): Validator {
  return (value) => (typeof value === 'string' && value.length > max
    ? { code: 'MAX_LENGTH', key: textKey('web.form.maxLength'), args: [{ number: max }] } : undefined);
}

/** The text must match the pattern; the message says what is expected. */
export function pattern(expected: RegExp, key: TextKey): Validator {
  return (value) => (typeof value === 'string' && !isEmpty(value) && !expected.test(value)
    ? { code: 'PATTERN', key } : undefined);
}

export interface DecimalRule {
  /** The most decimals (an amount 4, a price 4, a factor 6); more is an error, never rounded away. */
  fractionDigits: number;
  /** The most digits before the decimal mark (DECIMAL(15,4) → 11). */
  integerDigits?: number;
  min?: number;
  max?: number;
}

function rangeMessage(canonical: `${number}`, rule: { min?: number; max?: number }):
  ValidationMessage | undefined {
  const number = Number(canonical);
  if (rule.min !== undefined && number < rule.min) {
    return { code: 'MIN', key: textKey('web.form.min'), args: [{ number: rule.min }] };
  }
  if (rule.max !== undefined && number > rule.max) {
    return { code: 'MAX', key: textKey('web.form.max'), args: [{ number: rule.max }] };
  }
  return undefined;
}

/**
 * The value of a `UiDecimalField` (a canonical decimal, `''` when empty, `NOT_A_DECIMAL` when the text is no number):
 * no number, too many decimals or digits, more digits than the API's JSON number carries, or a value out of range is
 * an error at the field. Nothing is rounded.
 */
export function decimal(rule: DecimalRule): Validator {
  return (value) => {
    if (value === '' || value === null || value === undefined) {
      return undefined;
    }
    if (value === NOT_A_DECIMAL || !isCanonicalDecimal(value)) {
      return { code: 'NOT_A_NUMBER', key: textKey('web.form.notANumber'), args: [{ number: EXAMPLE }] };
    }
    if (fractionDigitsOf(value) > rule.fractionDigits) {
      return { code: 'FRACTION_DIGITS', key: textKey('web.form.tooManyDecimals'),
        args: [{ number: rule.fractionDigits }] };
    }
    if (rule.integerDigits !== undefined && integerDigitsOf(value) > rule.integerDigits) {
      return { code: 'INTEGER_DIGITS', key: textKey('web.form.tooManyDigits'),
        args: [{ number: rule.integerDigits }] };
    }
    if (!fitsApiNumber(value)) {
      return { code: 'NOT_EXACT', key: textKey('web.form.notExact') };
    }
    return rangeMessage(value, rule);
  };
}

/** More than 0 (a factor, a capacity), beside `decimal`; the text names what must be positive. */
export function positive(key: TextKey): Validator {
  return (value) => (isCanonicalDecimal(value) && (value === '0' || value.startsWith('-'))
    ? { code: 'POSITIVE', key } : undefined);
}

/** A date of a `UiDateField` (`YYYY-MM-DD`): a real calendar date between 1900-01-01 and 9999-12-31. */
export function calendarDate(): Validator {
  return (value) => (value === '' || value === null || value === undefined || isCalendarDate(value)
    ? undefined : { code: 'INVALID_DATE', key: textKey('web.form.invalidDate'),
      args: [{ date: MIN_DATE }, { date: MAX_DATE }] });
}

/** The value of a `UiDateTimeField` (`YYYY-MM-DDTHH:MM`): complete, or empty; one that is typed only in part is an error. */
export function localDateTime(): Validator {
  return (value) => (value === '' || value === null || value === undefined || isLocalDateTime(value)
    ? undefined : { code: 'INVALID_DATE_TIME', key: textKey('web.form.invalidDateTime') });
}

/** A whole number in a range, in a `UiDecimalField` with `fractionDigits: 0`. */
export function wholeNumber(rule: { min?: number; max?: number } = {}): Validator {
  const asDecimal = decimal({ fractionDigits: 0, ...rule });
  return (value, context) => {
    const message = asDecimal(value, context);
    return message?.code === 'FRACTION_DIGITS' ? { code: 'NOT_WHOLE', key: textKey('web.form.notWhole') } : message;
  };
}
