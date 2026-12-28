import type { PurchaseLineRequest, PurchasePreviewLineResponse, PurchaseRequest } from '@/api';
import {
  AMOUNT, dateOf, fieldOfLine, headRequest, idOf, lineAt, numberOf, present, PRICE, textOf,
  type AmountInput, type BookingHeadValues, type FieldProposal, type ProductBookingValues,
} from '@/shared/booking/form';
import { valueAt } from '@/shared/form/paths';
import { fromApiNumber, isLocalDateTime } from '@/shared/format';

/** One entry a purchase makes, as entered. */
export interface PurchaseLine extends AmountInput {
  locationId: string;
  dueDate: string;
  chillFrom: string;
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
}

export const NO_LINE: Readonly<PurchaseLine> = { amount: '', unit: '', locationId: '', dueDate: '', chillFrom: '', opened: false,
  containerTypeId: '', tareWeight: '', price: '', note: '', productBarcodeId: '', confirmNotFreezable: false, scannedAmount: '',
  scannedUnit: '' };

/** FM-U-5, FM-PR-1: 0 is a price and a tare, but no amount. */
export const TARE_RULE = { ...AMOUNT, min: 0 } as const;
export const PRICE_RULE = { ...PRICE, min: 0 } as const;

/** Fields the form offers once while the server takes them per line. */
const SHARED_FIELD = /^lines\[\d+\]\.(storeId|purchasedOn)$/;
export const fieldOf = (serverField: string): string => serverField.replace(SHARED_FIELD, '$1');

type ValueOf = (path: string) => string | boolean;

/** A line but for its note and its confirmation, which are booked but change nothing about a preview. */
function lineRequest({ productId, lines }: PurchaseValues, index: number, valueOf: ValueOf): PurchaseLineRequest {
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
  });
}

const linesOf = (values: PurchaseValues, valueOf: ValueOf): PurchaseLineRequest[] =>
  values.lines.map((_line, index) => lineRequest(values, index, valueOf));

/**
 * What the preview is asked: only what the user entered, so that everything else is proposed. Key and notes change nothing about
 * the answer, nor does the confirmation: they are left out and ask no new question.
 */
export function previewRequest(values: PurchaseValues, isEntered: (path: string) => boolean): PurchaseRequest {
  const occurredAt = isLocalDateTime(values.occurredAt) ? values.occurredAt : '';
  const head: BookingHeadValues = { keyId: '', note: '', occurredAt };
  return { ...headRequest(head), lines: linesOf(values, (path) => (isEntered(path) ? valueAt(values, path) as string | boolean : '')) };
}

/** What is booked: every field as it stands in `values`; `useDefaults: false`, so that an emptied one stays empty. */
export function bookingRequest(values: PurchaseValues): PurchaseRequest {
  return { ...headRequest(values), useDefaults: false, lines: linesOf(values, (path) => valueAt(values, path) as string | boolean).map((line, index) => {
    const { note = '', confirmNotFreezable } = values.lines[index] ?? {};
    return present<PurchaseLineRequest>({ ...line, note: textOf(note), confirmNotFreezable: confirmNotFreezable === true ? true : undefined });
  }) };
}

/** The fields of a line the server proposes something for. */
export const PROPOSED_FIELDS = ['unit', 'locationId', 'dueDate', 'chillFrom', 'containerTypeId', 'tareWeight', 'price'] as const;

const idText = (record: { id: number } | undefined): string => (record === undefined ? '' : String(record.id));
const numberText = (value: number | undefined): string => (value === undefined ? '' : fromApiNumber(value));

/**
 * W19.5: what the server proposes for a line, by the fields of the form (FM-BK-7, FM-BK-12, FM-CH-1, FM-CT-2, D62). The preview
 * cannot be told that a due date is to stay empty, so its "chill from" may be counted from the date the user has rejected: without
 * a due date (`isDueEmptied`) none is proposed.
 */
export function lineProposals(index: number, line: PurchasePreviewLineResponse, isDueEmptied: boolean): FieldProposal[] {
  const proposals: Record<typeof PROPOSED_FIELDS[number], string> = {
    unit: idText(line.unit), locationId: idText(line.location), dueDate: line.dueDate ?? '', chillFrom: isDueEmptied ? '' : line.chillFrom ?? '',
    containerTypeId: idText(line.containerType), tareWeight: numberText(line.tareWeight), price: numberText(line.priceProposal?.price),
  };
  return PROPOSED_FIELDS.map((field) => ({ path: fieldOfLine(lineAt(index), field), value: proposals[field] }));
}
