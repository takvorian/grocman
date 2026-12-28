import { decimal, type DecimalRule } from '@/shared/form';
import { isCalendarDate, isCanonicalDecimal, toApiNumber } from '@/shared/format';

/**
 * What a field of a booking form is in a request: `undefined` when it is empty, and also when it is not usable (yet): the rules of
 * the form refuse such a value before anything is booked, and a preview is asked without it.
 */
export function numberOf(text: string, rule: DecimalRule): number | undefined {
  const isUsable = decimal(rule)(text, { values: undefined }) === undefined;
  return isUsable && isCanonicalDecimal(text) ? toApiNumber(text) ?? undefined : undefined;
}

export const dateOf = (text: string): string | undefined => (isCalendarDate(text) ? text : undefined);
export const idOf = (text: string): number | undefined => (text === '' ? undefined : Number(text));
export const textOf = (text: string): string | undefined => (text.trim() === '' ? undefined : text.trim());

/** The part of a request without what is `undefined`: such a property is absent. */
export function present<T extends object>(values: { [Field in keyof T]: T[Field] | undefined }): T {
  return Object.fromEntries(Object.entries(values).filter(([, value]) => value !== undefined)) as T;
}
