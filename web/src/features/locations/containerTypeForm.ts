import type { ContainerTypeCreateRequest } from '@/api';
import { decimal, maxLength, positive, required, type FormRules, type Validator } from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import { AMOUNT_FRACTION_DIGITS, AMOUNT_INTEGER_DIGITS, NAME_MAX_LENGTH, TEXT_MAX_LENGTH } from './limits';
import type { ContainerType } from './locationsApi';

/** W08.4: the values of a container type as its form edits them (dialog and panel). */
export interface ContainerTypeForm {
  name: string;
  /** In grams, a canonical decimal. */
  tareWeight: string;
  /** Amount and unit of the capacity: both or neither. */
  capacityAmount: string;
  capacityUnitId: string;
  note: string;
  active: boolean;
}

export const NEW_CONTAINER_TYPE: ContainerTypeForm = {
  name: '', tareWeight: '', capacityAmount: '', capacityUnitId: '', note: '', active: true,
};

/** FM-CT-1: a capacity is an amount with its unit; the half that is missing says so, as the server does. */
function completes(other: 'capacityAmount' | 'capacityUnitId'): Validator {
  return (value, { values }) => (value === '' && (values as ContainerTypeForm)[other] !== ''
    ? { code: 'CAPACITY_INCOMPLETE', key: textKey('web.locations.containerType.capacityIncomplete') } : undefined);
}

const AMOUNT = { fractionDigits: AMOUNT_FRACTION_DIGITS, integerDigits: AMOUNT_INTEGER_DIGITS };

export const CONTAINER_TYPE_RULES: FormRules = {
  name: [required(), maxLength(NAME_MAX_LENGTH)],
  tareWeight: [required(), decimal({ ...AMOUNT, min: 0 })],
  capacityAmount: [completes('capacityUnitId'), decimal(AMOUNT),
    positive(textKey('web.locations.containerType.capacityPositive'))],
  capacityUnitId: [completes('capacityAmount')],
  note: [maxLength(TEXT_MAX_LENGTH)],
};

export function containerTypeValues(type: ContainerType): ContainerTypeForm {
  return {
    name: type.name, tareWeight: fromApiNumber(type.tareWeight), capacityAmount: fromApiNumber(type.capacityAmount),
    capacityUnitId: type.capacityUnit === undefined ? '' : String(type.capacityUnit.id), note: type.note ?? '',
    active: type.active,
  };
}

/** The request of the values, checked by the rules; an empty capacity or note is left out. */
export function containerTypeBody(values: ContainerTypeForm): ContainerTypeCreateRequest {
  return {
    name: values.name.trim(), tareWeight: toApiNumber(values.tareWeight) as number, // required
    capacityAmount: toApiNumber(values.capacityAmount) ?? undefined,
    capacityUnitId: values.capacityUnitId === '' ? undefined : Number(values.capacityUnitId),
    note: values.note.trim() || undefined, active: values.active,
  };
}
