import type { InitialStockBookingRequest, InitialStockLineRequest, ProductCreateRequest } from '@/api';
import {
  AMOUNT, AMOUNT_RULES, dateOf, EMPTY_HEAD, FREEZER_RULE, headRequest, idOf, NOTE_MAX_LENGTH, numberOf, present, PRICE, textOf,
  type AmountInput, type BookingHeadValues,
} from '@/shared/booking/form';
import { calendarDate, decimal, localDateTime, maxLength, required, type FormRules, type Validator } from '@/shared/form';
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
  /** What a line leaves empty is worked out by the server from the product. */
  useDefaults: boolean;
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
  initialStock: [], initialStockBooking: { ...EMPTY_HEAD, type: 'INVENTORY', useDefaults: true },
};

export const STOCK_LINES = 'initialStock';
export const STOCK_BOOKING = 'initialStockBooking';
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

export function initialStockRules(available: (field: StockReference) => Validator): FormRules {
  return {
    'initialStock[].amount': AMOUNT_RULES,
    'initialStock[].unit': [required(), available('unit')],
    'initialStock[].locationId': [required(), available('locationId')],
    'initialStock[].storeId': [available('storeId')],
    'initialStock[].containerTypeId': [available('containerTypeId')],
    'initialStock[].dueDate': [calendarDate()],
    'initialStock[].chillFrom': [calendarDate()],
    'initialStock[].purchasedOn': [calendarDate()],
    'initialStock[].tareWeight': [decimal(TARE)],
    'initialStock[].price': [decimal(STOCK_PRICE)],
    'initialStock[].note': [maxLength(NOTE_MAX_LENGTH)],
    'initialStock[].confirmNotFreezable': [FREEZER_RULE],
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

/** What the product says about its stock, and the barcode it is created with (`''`: none). */
export interface StockedCreation {
  barcode: string;
  /** D35: then there is no due date, and its field is not on the page. */
  neverExpires: boolean;
}

/** FM-P-6: nothing of it is sent without a line, and of a line only what is on the page. */
export function initialStockBody({ initialStock, initialStockBooking: { type, useDefaults, ...head } }: InitialStockForm,
  { barcode, neverExpires }: StockedCreation): Pick<ProductCreateRequest, 'initialStock' | 'initialStockBooking'> {
  return initialStock.length === 0 ? {} : {
    initialStock: initialStock.map((line) => present<InitialStockLineRequest>({
      amount: numberOf(line.amount, AMOUNT) ?? 0, unit: textOf(line.unit), barcode: line.isOfPackage ? textOf(barcode) : undefined,
      locationId: idOf(line.locationId), storeId: idOf(line.storeId), containerTypeId: idOf(line.containerTypeId),
      dueDate: neverExpires ? undefined : dateOf(line.dueDate), chillFrom: dateOf(line.chillFrom), purchasedOn: dateOf(line.purchasedOn),
      opened: line.opened ? true : undefined, tareWeight: numberOf(line.tareWeight, TARE), price: numberOf(line.price, STOCK_PRICE),
      note: textOf(line.note), confirmNotFreezable: line.confirmNotFreezable ? true : undefined,
    })),
    initialStockBooking: { type, ...headRequest(head), useDefaults },
  };
}
