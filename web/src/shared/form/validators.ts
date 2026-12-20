import { formatNumber, fractionDigitsOf, integerDigitsOf, parseDecimalInput } from '@/shared/format';
import { textKey, type TextArgument, type TextKey } from '@/shared/i18n';

/**
 * W00.7: client-side rules of a form field. A validator returns `undefined` when the value is fine, else a message: a
 * stable code (like the server's field error codes) and a text key with its arguments. Validators other than
 * `required` accept an empty value, so "optional, but if given then valid" is just leaving `required` out.
 */
export interface ValidationMessage {
  code: string;
  key: TextKey;
  args?: readonly TextArgument[];
}

export interface ValidationContext {
  /** The language of the user interface: numbers are typed in it. */
  locale: string;
  /** All values of the form, for rules that compare fields. */
  values: unknown;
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
  return (value, { locale }) => (typeof value === 'string' && value.length > max
    ? { code: 'MAX_LENGTH', key: textKey('web.form.maxLength'), args: [formatNumber(locale, max)] } : undefined);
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

function rangeMessage(canonical: `${number}`, rule: { min?: number; max?: number }, locale: string):
  ValidationMessage | undefined {
  const number = Number(canonical);
  if (rule.min !== undefined && number < rule.min) {
    return { code: 'MIN', key: textKey('web.form.min'), args: [formatNumber(locale, rule.min)] };
  }
  if (rule.max !== undefined && number > rule.max) {
    return { code: 'MAX', key: textKey('web.form.max'), args: [formatNumber(locale, rule.max)] };
  }
  return undefined;
}

/**
 * A decimal number typed in the user's language (de `1.234,5`, en `1,234.5`; read with `parseDecimalInput`): a text
 * that is no number, too many decimals or digits, or a value out of range is an error at the field.
 */
export function decimal(rule: DecimalRule): Validator {
  return (value, { locale }) => {
    if (typeof value !== 'string') {
      return undefined;
    }
    const canonical = parseDecimalInput(locale, value);
    if (canonical === null) {
      return undefined;
    }
    if (canonical === undefined) {
      return { code: 'NOT_A_NUMBER', key: textKey('web.form.notANumber'), args: [formatNumber(locale, EXAMPLE)] };
    }
    if (fractionDigitsOf(canonical) > rule.fractionDigits) {
      return { code: 'FRACTION_DIGITS', key: textKey('web.form.tooManyDecimals'),
        args: [formatNumber(locale, rule.fractionDigits)] };
    }
    if (rule.integerDigits !== undefined && integerDigitsOf(canonical) > rule.integerDigits) {
      return { code: 'INTEGER_DIGITS', key: textKey('web.form.tooManyDigits'),
        args: [formatNumber(locale, rule.integerDigits)] };
    }
    return rangeMessage(canonical, rule, locale);
  };
}

/** A whole number in a range, typed in the user's language. */
export function wholeNumber(rule: { min?: number; max?: number } = {}): Validator {
  const asDecimal = decimal({ fractionDigits: 0, ...rule });
  return (value, context) => {
    const message = asDecimal(value, context);
    return message?.code === 'FRACTION_DIGITS' ? { code: 'NOT_WHOLE', key: textKey('web.form.notWhole') } : message;
  };
}
