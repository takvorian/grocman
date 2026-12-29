import type { InitialStockBookingRequest, InitialStockLineRequest, InitialStockPreviewLineResponse, ProductCreateRequest } from '@/api';
import {
  AMOUNT, AMOUNT_RULES, dateOf, EMPTY_HEAD, FREEZER_RULE, headRequest, idOf, NOTE_MAX_LENGTH, numberOf, present, PRICE, textOf,
  type AmountInput, type BookingHeadValues, type FieldProposal,
} from '@/shared/booking/form';
import { calendarDate, decimal, localDateTime, maxLength, type FormRules, type Validator } from '@/shared/form';
import { fromApiNumber, isLocalDateTime } from '@/shared/format';
import { textKey, type TextKey } from '@/shared/i18n';

/** W05.4: one entry of the first stock of a new product, as entered. */
export interface InitialStockLine extends AmountInput {
  locationId: string;
  dueDate: string;
  chillFrom: string;
  purchasedOn: string;
  opened: boolean;
  storeId: string;
  containerTypeId: string;
  tareWeight: string;
  price: string;
  note: string;
  /** Of the package with the barcode entered above, if there is one. */
  isOfPackage: boolean;
  confirmNotFreezable: boolean;
}

/** FM-P-6: how the first stock is booked. */
export interface InitialStockBooking extends BookingHeadValues {
  type: NonNullable<InitialStockBookingRequest['type']>;
}

/** The part of the creation the first stock is, by the names of the server. */
export interface InitialStockForm {
  initialStock: InitialStockLine[];
  initialStockBooking: InitialStockBooking;
}

export const NO_STOCK_LINE: Readonly<InitialStockLine> = {
  amount: '', unit: '', locationId: '', dueDate: '', chillFrom: '', purchasedOn: '', opened: false, storeId: '', containerTypeId: '',
  tareWeight: '', price: '', note: '', isOfPackage: true, confirmNotFreezable: false,
};
export const NO_INITIAL_STOCK: InitialStockForm = {
  initialStock: [], initialStockBooking: { ...EMPTY_HEAD, type: 'INVENTORY' },
};

export const STOCK_LINES = 'initialStock';
export const STOCK_BOOKING = 'initialStockBooking';
export const STOCK_KEY = `${STOCK_BOOKING}.keyId`;
/** The most lines the server takes. */
export const MAX_STOCK_LINES = 200;
export const stockLineAt = (index: number, field: keyof InitialStockLine): string => `${STOCK_LINES}[${index}].${field}`;

/** The records a line names. */
export const STOCK_REFERENCES = {
  unit: 'units', locationId: 'locations', storeId: 'stores', containerTypeId: 'containerTypes',
} as const;
export type StockReference = keyof typeof STOCK_REFERENCES;
const REFERENCE = /^initialStock\[\d+\]\.(unit|locationId|storeId|containerTypeId)$/;

/** The list behind a field of a line the server refuses. */
export function stockListOf(field: string): (typeof STOCK_REFERENCES)[StockReference] | undefined {
  const [, name] = REFERENCE.exec(field) ?? [];
  return name === undefined ? undefined : STOCK_REFERENCES[name as StockReference];
}

const NOT_NEGATIVE = { min: 0 } as const;
const TARE = { ...AMOUNT, ...NOT_NEGATIVE };
const STOCK_PRICE = { ...PRICE, ...NOT_NEGATIVE };

/**
 * `demanded`: a value the server proposes is demanded once it has said what it proposes, or could not be asked; `keyMissing`: the booking needs a key, and there
 * is none it would get by itself (FM-BK-4).
 */
export function initialStockRules(available: (field: StockReference) => Validator, demanded: Validator, keyMissing: Validator): FormRules {
  return {
    'initialStock[].amount': AMOUNT_RULES,
    'initialStock[].unit': [demanded, available('unit')],
    'initialStock[].locationId': [demanded, available('locationId')],
    'initialStock[].storeId': [available('storeId')],
    'initialStock[].containerTypeId': [available('containerTypeId')],
    'initialStock[].dueDate': [calendarDate()],
    'initialStock[].chillFrom': [calendarDate()],
    'initialStock[].purchasedOn': [calendarDate()],
    'initialStock[].tareWeight': [decimal(TARE)],
    'initialStock[].price': [decimal(STOCK_PRICE)],
    'initialStock[].note': [maxLength(NOTE_MAX_LENGTH)],
    'initialStock[].confirmNotFreezable': [FREEZER_RULE],
    'initialStockBooking.keyId': [keyMissing],
    'initialStockBooking.note': [maxLength(NOTE_MAX_LENGTH)],
    'initialStockBooking.occurredAt': [localDateTime()],
  };
}

export const INITIAL_STOCK_LABELS: Readonly<Record<string, TextKey>> = {
  initialStock: textKey('web.lookup.stock.title'),
  'initialStock[].amount': textKey('web.booking.amount.amount'),
  'initialStock[].unit': textKey('web.booking.amount.unit'),
  'initialStock[].locationId': textKey('web.booking.record.location'),
  'initialStock[].storeId': textKey('web.booking.record.store'),
  'initialStock[].containerTypeId': textKey('web.booking.record.containerType'),
  'initialStock[].dueDate': textKey('web.booking.date.due'),
  'initialStock[].chillFrom': textKey('web.booking.date.chillFrom'),
  'initialStock[].purchasedOn': textKey('web.bookings.purchase.purchasedOn'),
  'initialStock[].tareWeight': textKey('web.booking.record.tareWeight'),
  'initialStock[].price': textKey('web.bookings.purchase.priceName'),
  'initialStock[].note': textKey('web.bookings.purchase.entryNote'),
  'initialStock[].barcode': textKey('web.products.barcodes.code'),
  'initialStock[].confirmNotFreezable': textKey('web.booking.freezer.confirm'),
  'initialStockBooking.type': textKey('web.lookup.stock.type'),
  'initialStockBooking.keyId': textKey('web.booking.form.key'),
  'initialStockBooking.note': textKey('web.booking.form.note'),
  'initialStockBooking.occurredAt': textKey('web.booking.form.occurredAt'),
};

/** What `initialStockRules` is given. */
export type InitialStockRules = Parameters<typeof initialStockRules>;

/** What the product says about its stock, and the barcode it is created with (`''`: none). */
export interface StockedCreation {
  barcode: string;
  /** D35: then there is no due date, and its field is not on the page. */
  neverExpires: boolean;
}

/** FM-P-6, D66: nothing of it is sent without a line; of a line everything on the page, so the server works nothing out by itself. */
export function initialStockBody({ initialStock, initialStockBooking: { type, ...head } }: InitialStockForm,
  { barcode, neverExpires }: StockedCreation): Pick<ProductCreateRequest, 'initialStock' | 'initialStockBooking'> {
  return initialStock.length === 0 ? {} : {
    initialStock: initialStock.map((line) => present<InitialStockLineRequest>({
      amount: numberOf(line.amount, AMOUNT), unit: textOf(line.unit), barcode: line.isOfPackage ? textOf(barcode) : undefined,
      locationId: idOf(line.locationId), storeId: idOf(line.storeId), containerTypeId: idOf(line.containerTypeId),
      dueDate: neverExpires ? undefined : dateOf(line.dueDate), chillFrom: dateOf(line.chillFrom), purchasedOn: dateOf(line.purchasedOn),
      opened: line.opened ? true : undefined, tareWeight: numberOf(line.tareWeight, TARE), price: numberOf(line.price, STOCK_PRICE),
      note: textOf(line.note), confirmNotFreezable: line.confirmNotFreezable ? true : undefined,
    })),
    initialStockBooking: { type, ...headRequest(head), useDefaults: false },
  };
}

/** The fields of a line the server proposes something for. */
export const PROPOSED_STOCK_FIELDS = ['unit', 'locationId', 'dueDate', 'chillFrom', 'purchasedOn', 'containerTypeId', 'tareWeight'] as const;

/**
 * The first stock as the preview is asked: only what the user entered (`isSent`), so that everything else is proposed, the key
 * included. Notes and confirmations change nothing about the answer and are left out, as a key chosen, which its own field judges.
 */
export function enteredStock({ initialStock, initialStockBooking: { type, occurredAt } }: InitialStockForm,
  isSent: (path: string) => boolean): InitialStockForm {
  return {
    initialStock: initialStock.map((line, index) => ({ ...line, note: '', confirmNotFreezable: false,
      amount: Number(line.amount) > 0 ? line.amount : '',
      ...Object.fromEntries(PROPOSED_STOCK_FIELDS.filter((field) => !isSent(stockLineAt(index, field))).map((field) => [field, ''])) })),
    initialStockBooking: { ...EMPTY_HEAD, type, occurredAt: isLocalDateTime(occurredAt) ? occurredAt : '' },
  };
}

const idText = (record: { id: number } | undefined): string => (record === undefined ? '' : String(record.id));

/**
 * W05.4, FM-BK-7: what the server proposes for a line, by the fields of the form. It cannot be told that a due date is to stay empty, so its
 * "chill from" may be counted from the date the user has rejected: without a due date (`isDueEmptied`) none is proposed.
 */
export function stockProposals(index: number, line: InitialStockPreviewLineResponse, isDueEmptied: boolean): FieldProposal[] {
  const proposals: Record<typeof PROPOSED_STOCK_FIELDS[number], string> = {
    unit: idText(line.unit), locationId: idText(line.location), dueDate: line.dueDate ?? '',
    chillFrom: isDueEmptied ? '' : line.chillFrom ?? '', purchasedOn: line.purchasedOn ?? '', containerTypeId: idText(line.containerType),
    tareWeight: line.tareWeight === undefined ? '' : fromApiNumber(line.tareWeight),
  };
  return PROPOSED_STOCK_FIELDS.map((field) => ({ path: stockLineAt(index, field), value: proposals[field] }));
}
