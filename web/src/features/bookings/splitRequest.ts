import type { DivisionPreviewPartResponse, SplitContainerRequest, SplitPartRequest, StockEntryResponse } from '@/api';
import {
  AMOUNT, amountRequest, dateOf, fieldOfLine, idOf, isEmptied, isEntered, leftEmpty, numberOf, present, type AmountInput, type FieldProposal, type ProductBookingValues,
} from '@/shared/booking/form';
import type { Form } from '@/shared/form';
import { fromApiNumber } from '@/shared/format';

/** One part taken out of an entry, as entered. */
export interface SplitPart extends AmountInput {
  locationId: string;
  opened: boolean;
  containerTypeId: string;
  tareWeight: string;
  dueDate: string;
  /**
   * It is known what the due date is, also that there is none (`ProposalOptions.answered`): the entry has one, or an answer of the preview
   * has said it. An entry without one says nothing: the part may get one where it goes. No input.
   */
  answered: boolean;
  confirmNotFreezable: boolean;
}

export interface SplitValues extends ProductBookingValues {
  stockEntryId: string;
  /** D72: that of the entry as shown; no input. */
  version: string;
  parts: SplitPart[];
}

export const NO_PART: Readonly<SplitPart> = { amount: '', unit: '', locationId: '', opened: false, containerTypeId: '', tareWeight: '', dueDate: '',
  answered: false, confirmNotFreezable: false };

export const TARE_RULE = { ...AMOUNT, min: 0 } as const;

/** The path of a part in the form and in the request. */
export const partAt = (index: number): string => `parts[${index}]`;

/** The server names what belongs to the container inside it. */
export const fieldOf = (serverField: string): string => serverField.replace('.container.', '.');

/** The fields of a part that show what an entry or a preview has; the user may change them. */
type Content = Pick<SplitPart, 'locationId' | 'opened' | 'containerTypeId' | 'tareWeight' | 'dueDate'>;
export const CONTENT_FIELDS = ['locationId', 'opened', 'containerTypeId', 'tareWeight', 'dueDate'] as const satisfies readonly (keyof Content)[];

/** FM-BK-13: a part has everything the entry has, until something else is entered. */
export function contentOf({ location, opened, containerType, tareWeight, dueDate = '' }:
  Pick<StockEntryResponse | DivisionPreviewPartResponse, 'location' | 'opened' | 'containerType' | 'tareWeight' | 'dueDate'>): Content {
  return { locationId: String(location.id), opened, containerTypeId: String(containerType?.id ?? ''),
    tareWeight: tareWeight === undefined ? '' : fromApiNumber(tareWeight), dueDate };
}

/** The same of the entry itself, before a preview has said anything. */
export const contentOfEntry = (entry: StockEntryResponse): Content & Pick<SplitPart, 'answered'> =>
  ({ ...contentOf(entry), answered: entry.dueDate !== undefined });

export const proposalsOf = (index: number, content: Content): FieldProposal[] =>
  CONTENT_FIELDS.map((field) => ({ path: fieldOfLine(partAt(index), field), value: content[field] }));

/** What is booked: every field as it stands on the page, the due date also when the user or an answer left it empty (D62). No type and no tare is a container of its own: none. */
export function bookedPart(part: SplitPart): SplitPartRequest {
  const { amount = 0, unit = '' } = amountRequest(part) ?? {}; // the rules of the form let nothing else through
  return present<SplitPartRequest>({ amount, unit, locationId: idOf(part.locationId), opened: part.opened,
    container: containerOf(part.containerTypeId, part.tareWeight), dueDate: dateOf(part.dueDate),
    ...leftEmpty(['dueDate'], () => part.answered && part.dueDate === ''), confirmNotFreezable: part.confirmNotFreezable ? true : undefined });
}

const containerOf = (typeId: string, tareWeight: string): SplitContainerRequest =>
  present<SplitContainerRequest>({ containerTypeId: idOf(typeId), tareWeight: numberOf(tareWeight, TARE_RULE) });

type FormOfParts = Pick<Form<SplitValues, unknown>, 'values' | 'holdsInput'>;

/**
 * What the preview is asked of a part: only what the user entered or emptied, so that the server says the rest. `undefined` while there is no
 * usable amount.
 */
export function previewedPart(form: FormOfParts, index: number): SplitPartRequest | undefined {
  const part = form.values.parts[index] ?? NO_PART;
  const entered = amountRequest(part);
  if (entered === undefined) {
    return undefined;
  }
  const at = (field: keyof SplitPart): string => fieldOfLine(partAt(index), field);
  const isTareEntered = isEntered(form, at('tareWeight'));
  const isContainerChanged = isTareEntered || [at('containerTypeId'), at('tareWeight')].some((path) => form.holdsInput(path));
  return present<SplitPartRequest>({ ...entered,
    locationId: isEntered(form, at('locationId')) ? idOf(part.locationId) : undefined,
    opened: form.holdsInput(at('opened')) ? part.opened : undefined,
    container: isContainerChanged ? containerOf(part.containerTypeId, isTareEntered ? part.tareWeight : '') : undefined,
    dueDate: isEntered(form, at('dueDate')) ? dateOf(part.dueDate) : undefined, ...leftEmpty(['dueDate'], (field) => isEmptied(form, at(field))) });
}
