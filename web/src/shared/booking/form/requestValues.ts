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

/** What the requests call a field that is left empty on purpose. */
const LEFT_EMPTY = { dueDate: 'DUE_DATE', chillFrom: 'CHILL_FROM', purchasedOn: 'PURCHASED_ON', containerTypeId: 'CONTAINER_TYPE',
  tareWeight: 'TARE_WEIGHT' } as const;
type EmptyableField = keyof typeof LEFT_EMPTY;

/**
 * D62: the fields of a request that stay empty although the server would propose something for them. A preview names those the user has
 * emptied (`isEmptied`), a booking those that stand empty on the page because the user or an answer said so (`ProposalOptions.answered`): a
 * proposal nobody has seen is never booked, and nothing is emptied that nobody has emptied.
 *
 * @param fields those the place in the request allows
 */
export function leftEmpty<Field extends EmptyableField>(fields: readonly Field[], isEmpty: (field: Field) => boolean):
  { leaveEmpty?: (typeof LEFT_EMPTY)[Field][] } {
  const empty = fields.filter(isEmpty).map((field) => LEFT_EMPTY[field]);
  return empty.length === 0 ? {} : { leaveEmpty: empty };
}

/** The part of a request without what is `undefined`: such a property is absent. */
export function present<T extends object>(values: { [Field in keyof T]: T[Field] | undefined }): T {
  return Object.fromEntries(Object.entries(values).filter(([, value]) => value !== undefined)) as T;
}
