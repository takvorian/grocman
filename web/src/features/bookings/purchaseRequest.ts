import type { PurchaseLineRequest, PurchasePreviewLineResponse, PurchaseRequest } from '@/api';
import {
  AMOUNT, dateOf, fieldOfLine, headRequest, idOf, isEmptied, isEntered, leftEmpty, lineAt, numberOf, present, PRICE, textOf,
  type AmountInput, type BookingHeadValues, type FieldProposal, type ProductBookingValues,
} from '@/shared/booking/form';
import type { Form } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import { fromApiNumber, isLocalDateTime } from '@/shared/format';

/** One entry a purchase makes, as entered. */
export interface PurchaseLine extends AmountInput {
  locationId: string;
  dueDate: string;
  chillFrom: string;
  /** An answer of the preview has shown the fields of this entry, also those that are empty (`ProposalOptions.answered`); no input. */
  answered: boolean;
  opened: boolean;
  containerTypeId: string;
  tareWeight: string;
  price: string;
  note: string;
  /** Of the scanned package, `''`: none was scanned. */
  productBarcodeId: string;
  confirmNotFreezable: boolean;
  /** The amount as scans have made it: only while it is still that one does a further package raise it. */
  scannedAmount: string;
  /** The unit a scan has put in: while it is still that one, it goes with the package; any other was chosen by the user. */
  scannedUnit: string;
}

export interface PurchaseValues extends ProductBookingValues {
  lines: PurchaseLine[];
  /** Store and day are those of the whole purchase: one product, bought once. */
  storeId: string;
  purchasedOn: string;
  /** The same of the day. */
  answered: boolean;
}

export const NO_LINE: Readonly<PurchaseLine> = { amount: '', unit: '', locationId: '', dueDate: '', chillFrom: '', answered: false, opened: false,
  containerTypeId: '', tareWeight: '', price: '', note: '', productBarcodeId: '', confirmNotFreezable: false, scannedAmount: '',
  scannedUnit: '' };

/** FM-U-5, FM-PR-1: 0 is a price and a tare, but no amount. */
export const TARE_RULE = { ...AMOUNT, min: 0 } as const;
export const PRICE_RULE = { ...PRICE, min: 0 } as const;

/** Fields the form offers once while the server takes them per line. */
const SHARED_FIELD = /^lines\[\d+\]\.(storeId|purchasedOn)$/;
export const fieldOf = (serverField: string): string => serverField.replace(SHARED_FIELD, '$1');

/** The fields as they go into a request: what stands in them, and whether they stay empty although something would be proposed (D62). */
interface FieldsOf {
  valueOf: (path: string) => string | boolean;
  isLeftEmpty: (path: string) => boolean;
}
const EMPTYABLE = ['dueDate', 'chillFrom', 'purchasedOn', 'containerTypeId', 'tareWeight'] as const;

/** A line but for its note and its confirmation, which are booked but change nothing about a preview. */
function lineRequest({ productId, lines }: PurchaseValues, index: number, { valueOf, isLeftEmpty }: FieldsOf): PurchaseLineRequest {
  const line = lines[index] ?? NO_LINE;
  const shown = (field: keyof PurchaseLine): string => String(valueOf(fieldOfLine(lineAt(index), field)));
  const amount = numberOf(line.amount, AMOUNT);
  return present<PurchaseLineRequest>({
    productId: Number(productId), productBarcodeId: idOf(line.productBarcodeId),
    amount: amount !== undefined && amount > 0 ? amount : undefined, unit: textOf(shown('unit')),
    locationId: idOf(shown('locationId')), storeId: idOf(String(valueOf('storeId'))), purchasedOn: dateOf(String(valueOf('purchasedOn'))),
    dueDate: dateOf(shown('dueDate')), chillFrom: dateOf(shown('chillFrom')), opened: line.opened ? true : undefined,
    containerTypeId: idOf(shown('containerTypeId')), tareWeight: numberOf(shown('tareWeight'), TARE_RULE),
    price: numberOf(shown('price'), PRICE_RULE),
    leaveEmpty: leftEmpty(EMPTYABLE, (field) => isLeftEmpty(field === 'purchasedOn' ? field : fieldOfLine(lineAt(index), field))).leaveEmpty,
  });
}

const linesOf = (values: PurchaseValues, fields: FieldsOf): PurchaseLineRequest[] =>
  values.lines.map((_line, index) => lineRequest(values, index, fields));

/**
 * What the preview is asked: only what the user entered, so that everything else is proposed, and what the user has emptied. Key and
 * notes change nothing about the answer, nor does the confirmation: they are left out and ask no new question.
 */
export function previewRequest(form: Pick<Form<PurchaseValues, unknown>, 'values' | 'holdsInput'>): PurchaseRequest {
  const { values } = form;
  const occurredAt = isLocalDateTime(values.occurredAt) ? values.occurredAt : '';
  const head: BookingHeadValues = { keyId: '', note: '', occurredAt };
  return { ...headRequest(head), lines: linesOf(values, {
    valueOf: (path) => (isEntered(form, path) ? valueAt(values, path) as string | boolean : ''),
    isLeftEmpty: (path) => isEmptied(form, path) }) };
}

/**
 * What is booked: every field as it stands in `values`; what the user or an answer left empty is said to be (`leaveEmpty`), and what
 * nobody knows anything about is the server's to fill in. A unit and a location cannot be left
 * empty: while one is missing nothing is to be proposed, so that the server demands it instead of booking what nobody has seen.
 */
export function bookingRequest(values: PurchaseValues): PurchaseRequest {
  const isComplete = values.lines.every(({ unit, locationId }) => unit !== '' && locationId !== '');
  const shown: FieldsOf = { valueOf: (path) => valueAt(values, path) as string | boolean,
    isLeftEmpty: (path) => valueAt(values, path) === '' && valueAt(values, path.replace(/\w+$/, 'answered')) === true };
  return { ...headRequest(values), ...(isComplete ? {} : { useDefaults: false }), lines: linesOf(values, shown).map((line, index) => {
    const { note = '', confirmNotFreezable } = values.lines[index] ?? {};
    return present<PurchaseLineRequest>({ ...line, note: textOf(note), confirmNotFreezable: confirmNotFreezable === true ? true : undefined });
  }) };
}

/** The fields of a line the server proposes something for. */
export const PROPOSED_FIELDS = ['unit', 'locationId', 'dueDate', 'chillFrom', 'containerTypeId', 'tareWeight', 'price'] as const;

const idText = (record: { id: number } | undefined): string => (record === undefined ? '' : String(record.id));
const numberText = (value: number | undefined): string => (value === undefined ? '' : fromApiNumber(value));

/** W19.5: what the server proposes for a line, by the fields of the form (FM-BK-7, FM-BK-12, FM-CH-1, FM-CT-2, D62). */
export function lineProposals(index: number, line: PurchasePreviewLineResponse): FieldProposal[] {
  const proposals: Record<typeof PROPOSED_FIELDS[number], string> = {
    unit: idText(line.unit), locationId: idText(line.location), dueDate: line.dueDate ?? '', chillFrom: line.chillFrom ?? '',
    containerTypeId: idText(line.containerType), tareWeight: numberText(line.tareWeight), price: numberText(line.priceProposal?.price),
  };
  return PROPOSED_FIELDS.map((field) => ({ path: fieldOfLine(lineAt(index), field), value: proposals[field] }));
}
