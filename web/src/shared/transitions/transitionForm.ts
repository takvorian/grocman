import type { ApiError, Ref as RecordRef, TransitionUpdateRequest } from '@/api';
import { decimal, positive, required, wholeNumber, type Form, type FormRules, type Validator } from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey, type TextKey } from '@/shared/i18n';
import { useRecordChoice, type RecordChoice } from '@/shared/record';
import { FACTOR_FRACTION_DIGITS, FACTOR_INTEGER_DIGITS, MAX_DUE_DAYS } from './limits';
import type { Transition, TransitionLists } from './transitions';

/** W09.2: the values of a state change as its form edits them; ids and numbers as texts, empty for none. */
export interface TransitionForm {
  productId: string;
  actionId: string;
  /** Empty: fresh. */
  fromStateId: string;
  toStateId: string;
  dueMode: Transition['dueMode'];
  dueDays: string;
  /** Empty: the stock stays where it is. */
  targetLocationId: string;
  yieldFactor: string;
}

export const NEW_TRANSITION: TransitionForm = {
  productId: '', actionId: '', fromStateId: '', toStateId: '', dueMode: 'KEEP', dueDays: '', targetLocationId: '',
  yieldFactor: '1',
};

/** The labels of every field: the product is on the page only for a new one, the days only with a new due date. */
export const TRANSITION_LABELS = {
  productId: textKey('web.states.transition.product'), actionId: textKey('web.states.transition.action'),
  fromStateId: textKey('web.states.transition.fromState'), toStateId: textKey('web.states.transition.toState'),
  dueMode: textKey('web.states.transition.dueMode'), dueDays: textKey('web.states.transition.dueDays'),
  targetLocationId: textKey('web.states.transition.targetLocation'),
  yieldFactor: textKey('web.states.transition.yieldFactor'),
} as const satisfies Record<keyof TransitionForm, TextKey>;

/** The record was deleted or deactivated meanwhile. */
const OUTDATED_CODES: readonly string[] = ['UNKNOWN_ID', 'REFERENCE_INACTIVE'];

type RecordField = 'productId' | 'actionId' | 'fromStateId' | 'toStateId' | 'targetLocationId';
/** The choices of the fields that name a record. */
export type TransitionChoices = Readonly<Record<RecordField, RecordChoice>>;

const stateChanges: Validator = (value, { values }) => (value !== ''
  && value === (values as TransitionForm).fromStateId
  ? { code: 'STATE_UNCHANGED', key: textKey('web.states.transition.stateUnchanged') } : undefined);

/** `choices`: a record chosen before it was deactivated or deleted is refused. */
export function transitionRules(choices: () => TransitionChoices): FormRules {
  const available = (field: RecordField): Validator => (...value) => choices()[field].available(...value);
  return {
    productId: [required(), available('productId')],
    actionId: [required(), available('actionId')],
    fromStateId: [available('fromStateId')],
    toStateId: [required(), stateChanges, available('toStateId')],
    dueDays: [required(), wholeNumber({ min: 0, max: MAX_DUE_DAYS })],
    targetLocationId: [available('targetLocationId')],
    yieldFactor: [required(), decimal({ fractionDigits: FACTOR_FRACTION_DIGITS, integerDigits: FACTOR_INTEGER_DIGITS }),
      positive(textKey('web.states.transition.factorPositive'))],
  };
}

const idOf = (record: RecordRef | undefined): string => (record === undefined ? '' : String(record.id));

export function transitionValues(transition: Transition): TransitionForm {
  const { product, action, fromState, toState, dueMode, dueDays, targetLocation, yieldFactor } = transition;
  return { productId: idOf(product), actionId: idOf(action), fromStateId: idOf(fromState), toStateId: idOf(toState),
    dueMode, dueDays: fromApiNumber(dueDays), targetLocationId: idOf(targetLocation),
    yieldFactor: fromApiNumber(yieldFactor) };
}

const idIn = (value: string): number | undefined => (value === '' ? undefined : Number(value));

/** The request of the values; a due date that is kept has no days. */
export function transitionBody(values: TransitionForm): Omit<TransitionUpdateRequest, 'version'> {
  return {
    actionId: Number(values.actionId), fromStateId: idIn(values.fromStateId), toStateId: Number(values.toStateId),
    dueMode: values.dueMode, dueDays: values.dueMode === 'KEEP' ? undefined : toApiNumber(values.dueDays) ?? undefined,
    targetLocationId: idIn(values.targetLocationId), yieldFactor: toApiNumber(values.yieldFactor) as number,
  };
}

/** What the form offers: the active records, and those the edited state change has already (`useRecordChoice`). */
export function useTransitionChoices(form: Pick<Form<TransitionForm, unknown>, 'values' | 'set' | 'touch'>,
  lists: TransitionLists, saved: () => Transition | undefined): TransitionChoices {
  return {
    productId: useRecordChoice(form, 'productId', lists.products, () => saved()?.product),
    actionId: useRecordChoice(form, 'actionId', lists.actions, () => saved()?.action),
    fromStateId: useRecordChoice(form, 'fromStateId', lists.states, () => saved()?.fromState),
    toStateId: useRecordChoice(form, 'toStateId', lists.states, () => saved()?.toState),
    targetLocationId: useRecordChoice(form, 'targetLocationId', lists.locations, () => saved()?.targetLocation),
  };
}

/**
 * The server refused a record the form names: the list it belongs to is older than the server's and is read again.
 * Whether that was so.
 */
export function noticeRefusedRecords(choices: TransitionChoices, error: ApiError): boolean {
  Object.values(choices).forEach((choice) => choice.refused(error));
  return error.fieldErrors.some(({ code }) => OUTDATED_CODES.includes(code));
}
