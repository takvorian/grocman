import type { UnitAmount, UnitRef } from '@/api';
import { decimal, positive, required, type Validator } from '@/shared/form';
import { fromApiNumber, isCanonicalDecimal, toApiNumber } from '@/shared/format';
import { textKey } from '@/shared/i18n';

/** `DECIMAL(15,4)`, as every amount. */
export const AMOUNT = { fractionDigits: 4, integerDigits: 11 } as const;

/** `DECIMAL(12,4)`, as every price. */
export const PRICE = { fractionDigits: 4, integerDigits: 8 } as const;

/** The rules of an amount a booking needs; `lines[].amount`. */
export const AMOUNT_RULES: readonly Validator[] = [required(), decimal(AMOUNT), positive(textKey('web.booking.amount.positive'))];

/** An amount as a form holds it: a canonical decimal and the id of the unit. */
export interface AmountInput {
  amount: string;
  unit: string;
}

/** An amount one press fills in. */
export interface QuickAmount {
  readonly id: string;
  readonly label: string;
  readonly amount: string;
  readonly unitId: string;
}

/** An amount the server named, for the fields; never a rounded one (`availableAsEntered`). */
export function amountInput({ amount, unit }: { amount: number; unit: UnitRef }): AmountInput {
  return { amount: fromApiNumber(amount), unit: String(unit.id) };
}

/** Amount and unit of a request; `undefined` while there is no usable amount. The unit is named by its id (API-C-9). */
export function amountRequest({ amount, unit }: AmountInput): { amount: number; unit: string } | undefined {
  const isUsable = unit !== '' && AMOUNT_RULES.every((rule) => rule(amount, { values: undefined }) === undefined);
  const value = isUsable && isCanonicalDecimal(amount) ? toApiNumber(amount) : null;
  return value === null ? undefined : { amount: value, unit };
}

/** The path of a line in the form and in the request. */
export const lineAt = (index: number): string => `lines[${index}]`;

/** The path of the line a field belongs to: `lines[1].amount` → `lines[1]`; `''` for a request without lines (`amount`). */
export const lineOf = (field: string): string => field.replace(/\.?[^.]*$/, '');

/** The path of a field of a line: `lines[1]`, `amount` → `lines[1].amount`; of the line `''` the field itself. */
export const fieldOfLine = (line: string, field: string): string => (line === '' ? field : `${line}.${field}`);

/** An amount of the server as the part of a request, unchanged. */
export const exactly = ({ amount, unit }: UnitAmount): { amount: number; unit: string } => ({ amount, unit: String(unit.id) });
