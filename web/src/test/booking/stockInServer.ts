import type {
  ContainerTypeResponse, DivisionPreviewPartResponse, DivisionResponse, LocationResponse, OpeningRequest, ProductResponse,
  PurchaseLineRequest, PurchasePreviewLineResponse, PurchaseRequest, PurchaseResponse, StockBookingResponse, StockEntryResponse, StoreResponse,
  StockTransactionResponse, UnitRef,
} from '@/api';
import { dateIn } from '@/shared/format';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { CONTAINER_TYPES_PATH, LOCATIONS_PATH } from '@/test/locations/locationsServer';
import { invalid, serverText, type Violation } from '@/test/masterData/masterDataServer';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import type { StockedProduct } from '@/test/stock/stockServer';
import { STORES_PATH } from '@/test/stores/storesServer';
import { entriesOf, factorIn, headViolations, isBooking, once, refusal, replaceContent, UNITS,
  type BookingState } from './bookingServer';

/**
 * Test support only: purchases and openings as the backend answers them (PurchasePlanner, PurchaseService, PriceProposals,
 * OpeningService, DueDates, ChillDates) as a stand-in for `FakeServer`, beside `installBookingServer`, on whose state they
 * book: their proposals, what a preview refuses already, the freezer confirmation, and what a repeated key answers.
 */
export const PURCHASES = '/api/v1/stock/purchases';
export const OPENINGS = '/api/v1/stock/openings';

const ZONE = 'Europe/Berlin';
const today = (): string => dateIn(ZONE, new Date());
export const dayOf = (occurredAt: string | undefined): string => (occurredAt === undefined ? today() : dateIn(ZONE, new Date(occurredAt)));
export const plusDays = (day: string, days: number): string => new Date(Date.parse(`${day}T00:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);
export const earlier = (left: string | undefined, right: string): string => (left !== undefined && left < right ? left : right);
export const round = (value: number): number => Number(value.toFixed(4));
/** What is worth so much costs so much per stock unit, both rounded for display. */
export const priced = (value: number | undefined, amount: number): { value?: number; pricePerUnit?: number } =>
  (value === undefined ? {} : { value: round(value), pricePerUnit: round(value / amount) });
export const refOf = ({ id, name }: { id: number; name: string }) => ({ id, name });

type Product = ProductResponse;
/** The bookings that go through the helpers of this file, also those of `entryServer.ts`. */
type BookingEntryType = StockTransactionResponse['type'];
type Passage = 'NONE' | 'FREEZING' | 'FROZEN' | 'THAWING';

/** What the lines and their products refer to, read from the servers of the master data. */
export interface Records {
  products: Map<number, Product>;
  locations: LocationResponse[];
  stores: StoreResponse[];
  containerTypes: ContainerTypeResponse[];
}

export function passageOf(from: LocationResponse | undefined, to: LocationResponse | undefined): Passage {
  const [before, after] = [from?.type === 'FREEZER', to?.type === 'FREEZER'];
  return before ? (after ? 'FROZEN' : 'THAWING') : (after ? 'FREEZING' : 'NONE');
}

/** DueDates.proposal */
export function dueProposal(product: Product, usual: string | undefined, passage: Passage, open: boolean, openedNow: string | undefined, day: string):
  string | undefined {
  const { neverExpires, dueDaysAfterFreezing, dueDaysAfterOpen, dueDaysAfterThawing } = product;
  if (neverExpires) {
    return usual;
  }
  const after = (days: number | undefined): string | undefined => (days === undefined ? usual : plusDays(day, days));
  const opened = (due: string | undefined, since: string | undefined): string | undefined => (since === undefined || dueDaysAfterOpen === undefined
    ? due : earlier(due, plusDays(since, dueDaysAfterOpen)));
  switch (passage) {
    case 'NONE': return opened(usual, openedNow);
    case 'FREEZING': return after(dueDaysAfterFreezing);
    case 'FROZEN': return usual;
    case 'THAWING': return opened(after(dueDaysAfterThawing), open ? day : undefined);
  }
}

/** EntryContent.isStorable, EntryPrice.isStorable: the digits before the decimal point. */
export const isStorableAmount = (amount: number): boolean => amount < 1e11;
export const isStorablePrice = (pricePerUnit: number): boolean => pricePerUnit < 1e14;

/** ChillDates.chillFrom */
export function chillDay({ chillMode, chillDays = 0 }: Product, dueDate: string | undefined, purchasedOn: string | undefined): string | undefined {
  const from = chillMode === 'DAYS_BEFORE_DUE' ? dueDate : chillMode === 'DAYS_AFTER_PURCHASE' ? purchasedOn : undefined;
  return from === undefined ? undefined : plusDays(from, chillMode === 'DAYS_BEFORE_DUE' ? -chillDays : chillDays);
}

/** A record named by its id, which must exist and be active. */
export function find<T extends { id: number; active: boolean }>(records: readonly T[], id: number | undefined, field: string, violations: Violation[]): T | undefined {
  const found = records.find((record) => record.id === id);
  if (id !== undefined && found?.active !== true) {
    violations.push({ field, code: found === undefined ? 'UNKNOWN_ID' : 'REFERENCE_INACTIVE' });
  }
  return found;
}

export function unitNamed(name: string | undefined, product: Product, field: string, violations: Violation[]): UnitRef | undefined {
  const unit = name === undefined ? undefined : [...UNITS, product.stockUnit].find(({ id, abbreviation }) => [String(id), abbreviation].includes(name));
  if (name !== undefined && unit === undefined) {
    violations.push({ field, code: 'UNIT_UNKNOWN' });
  }
  return unit;
}

type Barcode = BookingState['barcodes'][number];

export type EmptyField = NonNullable<PurchaseLineRequest['leaveEmpty']>[number];
const PROPERTY_OF = { DUE_DATE: 'dueDate', CHILL_FROM: 'chillFrom', PURCHASED_ON: 'purchasedOn', CONTAINER_TYPE: 'containerTypeId',
  TARE_WEIGHT: 'tareWeight' } as const satisfies Record<EmptyField, keyof PurchaseLineRequest>;

/** EmptyFields.check: what is left empty on purpose must be possible at this place, and not be filled in as well. */
export function leftEmpty(given: { leaveEmpty?: EmptyField[] } & Partial<Record<(typeof PROPERTY_OF)[EmptyField], unknown>>,
  possible: readonly EmptyField[], path: string, violations: Violation[]): (field: EmptyField) => boolean {
  const { leaveEmpty = [] } = given;
  leaveEmpty.forEach((field, index) => {
    if (!possible.includes(field) || given[PROPERTY_OF[field]] !== undefined) {
      violations.push({ field: `${path}leaveEmpty[${index}]`, code: 'NOT_APPLICABLE' });
    }
  });
  return (field) => leaveEmpty.includes(field);
}

/** `field` is that of the unit; an amount that does not fit is named beside it. An amount in the stock unit is not converted. */
export function converted(amount: number, unit: UnitRef, product: Product, field: string, violations: Violation[], barcode?: Barcode): number | undefined {
  const factor = factorIn(product, unit, barcode);
  if (factor === undefined) {
    violations.push({ field, code: 'CONVERSION_NOT_FOUND', args: [unit.name, product.stockUnit.name, product.name] });
    return undefined;
  }
  const inStock = round(amount * factor);
  if (factor !== 1 && (inStock === 0 || !isStorableAmount(inStock))) {
    violations.push({ field: field.replace(/unit$/, 'amount'), code: 'CONVERSION_OUT_OF_RANGE', args: [unit.name, product.stockUnit.name] });
    return undefined;
  }
  return inStock;
}

/** BarcodePrices.Content: what one package is in the stock unit; without a content one of the unit of the package: BarcodeConversions.packageUnit. */
function packageSize(product: Product, { content, inPurchaseUnit }: Barcode): number | undefined {
  const { purchaseUnit, stockUnit } = product;
  const isPackage = purchaseUnit === undefined ? stockUnit.kind === 'PACKAGE' : ['COUNT', 'PACKAGE'].includes(purchaseUnit.kind);
  const own = inPurchaseUnit ?? (isPackage ? { amount: 1, unit: purchaseUnit ?? stockUnit } : undefined);
  const factor = own === undefined ? undefined : factorIn(product, own.unit);
  return content ?? (own === undefined || factor === undefined ? undefined : own.amount * factor);
}

/** PriceProposals.propose: never for a dish; the last price of a barcode without a store only for whole packages. */
function priceProposal(state: BookingState, product: Product, line: PurchaseLineRequest, stockAmount: number, barcode: Barcode | undefined):
  PurchasePreviewLineResponse['priceProposal'] {
  const prices = state.prices.filter(({ productId }) => productId === product.id).sort((left, right) => right.date.localeCompare(left.date));
  const at = (store: { id: number } | undefined): boolean => line.storeId !== undefined && store?.id === line.storeId;
  const ofBarcode = prices.filter(({ barcodeId }) => barcodeId !== undefined && barcodeId === line.productBarcodeId);
  const dated = (found: (typeof prices)[number] | undefined) => (found === undefined ? undefined
    : { price: round(found.perUnit * stockAmount), date: found.date, ...(found.store === undefined ? {} : { store: found.store }) });
  if (product.kind === 'DISH') {
    return undefined;
  }
  const size = barcode === undefined ? undefined : packageSize(product, barcode);
  const [whole] = size !== undefined && Number.isInteger(stockAmount / size) ? ofBarcode : [];
  return dated(ofBarcode.find(({ store }) => at(store))) ?? dated(prices.find(({ store }) => at(store)))
    ?? (whole === undefined ? undefined : { price: round(whole.perUnit * stockAmount) }) ?? dated(prices[0]);
}

interface PlannedLine {
  preview: PurchasePreviewLineResponse;
  stockAmount: number | undefined;
}

/**
 * PurchasePlanner.plan for one line; what a preview lets pass is said only for a booking. The amount is converted by the function it
 * returns: the server does that after it has checked everything else of all lines.
 */
function planLine(state: BookingState, records: Records, body: PurchaseRequest, index: number, isPreview: boolean, violations: Violation[]):
  ((late: Violation[]) => PlannedLine) | undefined {
  const line = body.lines[index] as PurchaseLineRequest;
  const at = (field: string): string => `lines[${index}].${field}`;
  const product = records.products.get(line.productId ?? 0);
  if (product?.active !== true || !product.stockTracked) {
    violations.push({ field: at('productId'), code: product === undefined ? 'UNKNOWN_ID' : product.active ? 'PRODUCT_NOT_STOCK_TRACKED' : 'REFERENCE_INACTIVE' });
    return undefined;
  }
  const useDefaults = body.useDefaults !== false;
  const isEmpty = leftEmpty(line, ['DUE_DATE', 'CHILL_FROM', 'PURCHASED_ON', 'CONTAINER_TYPE', 'TARE_WEIGHT'], at(''), violations);
  const orDefault = <T>(given: T | undefined, proposal: T | undefined, field?: EmptyField): T | undefined =>
    given ?? (useDefaults && (field === undefined || !isEmpty(field)) ? proposal : undefined);
  const activeOf = <T extends { id: number; active: boolean }>(list: readonly T[], id: number | undefined): T | undefined =>
    list.find((record) => record.id === id && record.active);
  const barcode = state.barcodes.find(({ id }) => id === line.productBarcodeId);
  const before = violations.length;
  if (line.productBarcodeId !== undefined && barcode?.productId !== product.id) {
    violations.push({ field: at('productBarcodeId'), code: barcode === undefined ? 'UNKNOWN_ID' : 'BARCODE_NOT_OF_PRODUCT' });
  }
  const usualUnit = product.purchaseUnit ?? product.stockUnit;
  // a booking does not replace a unit that does not convert: it names the unit it lacks
  const proposedUnit = isPreview && factorIn(product, usualUnit, barcode) === undefined ? product.stockUnit : usualUnit;
  const unit = unitNamed(line.unit, product, at('unit'), violations) ?? orDefault(undefined, line.unit === undefined ? proposedUnit : undefined);
  const location = find(records.locations, line.locationId, at('locationId'), violations)
    ?? orDefault(undefined, line.locationId === undefined ? activeOf(records.locations, product.defaultLocation?.id) : undefined);
  if (!isPreview) {
    ([['amount', line.amount], ['unit', line.unit ?? unit], ['locationId', line.locationId ?? location]] as const).forEach(([field, value]) => {
      if (value === undefined) {
        violations.push({ field: at(field), code: 'REQUIRED' });
      }
    });
  }
  const passage = passageOf(undefined, location);
  const notFreezable = passage === 'FREEZING' && !product.freezable;
  if (notFreezable && !isPreview && line.confirmNotFreezable !== true) {
    violations.push({ field: at('confirmNotFreezable'), code: 'NOT_FREEZABLE', args: [product.name] });
  }
  const day = dayOf(body.occurredAt);
  const purchasedOn = orDefault(line.purchasedOn, day, 'PURCHASED_ON');
  if (line.purchasedOn !== undefined && line.purchasedOn > today()) {
    violations.push({ field: at('purchasedOn'), code: 'DATE_IN_FUTURE' });
  }
  if (line.dueDate !== undefined && product.neverExpires) {
    violations.push({ field: at('dueDate'), code: 'NEVER_EXPIRES' });
  }
  const openedOn = line.opened === true ? purchasedOn ?? day : undefined;
  const usual = product.defaultDueDays === undefined || product.neverExpires || purchasedOn === undefined ? undefined : plusDays(purchasedOn, product.defaultDueDays);
  const dueDate = orDefault(line.dueDate, dueProposal(product, usual, passage, openedOn !== undefined, openedOn, day), 'DUE_DATE');
  const chillFrom = orDefault(line.chillFrom, chillDay(product, dueDate, purchasedOn), 'CHILL_FROM');
  const containerType = orDefault(find(records.containerTypes, line.containerTypeId, at('containerTypeId'), violations),
    activeOf(records.containerTypes, product.defaultContainerType?.id), 'CONTAINER_TYPE');
  const ownTare = isEmpty('CONTAINER_TYPE') ? undefined : product.tareWeight;
  const tareWeight = orDefault(line.tareWeight, containerType === undefined ? ownTare : containerType.tareWeight, 'TARE_WEIGHT');
  const store = find(records.stores, line.storeId, at('storeId'), violations);
  const isConvertible = violations.slice(before).every(({ field }) => ![at('amount'), at('unit'), at('productBarcodeId')].includes(field));
  return (late) => {
    const stockAmount = !isConvertible || line.amount === undefined || unit === undefined ? undefined
      : converted(line.amount, unit, product, at('unit'), late, barcode);
    const proposal = useDefaults && line.price === undefined && stockAmount !== undefined ? priceProposal(state, product, line, stockAmount, barcode) : undefined;
    const optional = { amount: line.amount, unit, location: location === undefined ? undefined : refOf(location), dueDate, chillFrom, purchasedOn, openedOn,
      frozenOn: passage === 'FREEZING' ? day : undefined, containerType: containerType === undefined ? undefined : refOf(containerType), tareWeight,
      price: line.price, pricePerUnit: line.price === undefined || stockAmount === undefined ? undefined : round(line.price / stockAmount),
      priceProposal: proposal, proposedPricePerUnit: proposal === undefined || stockAmount === undefined ? undefined : round(proposal.price / stockAmount), store: store === undefined ? undefined : refOf(store), note: line.note, productBarcodeId: line.productBarcodeId,
      stockAmount: stockAmount === undefined ? undefined : { amount: stockAmount, unit: product.stockUnit } };
    return { stockAmount, preview: { product: refOf(product), notFreezable, opened: line.opened === true, ...withoutUndefined(optional) } };
  };
}

export function withoutUndefined<T extends object>(values: T): { [Field in keyof T]?: Exclude<T[Field], undefined> } {
  return Object.fromEntries(Object.entries(values).filter(([, value]) => value !== undefined)) as { [Field in keyof T]?: Exclude<T[Field], undefined> };
}

export const without = <T extends object, Field extends keyof T & string>(values: T, ...fields: Field[]): Omit<T, Field> =>
  Object.fromEntries(Object.entries(values).filter(([field]) => !(fields as string[]).includes(field))) as Omit<T, Field>;

export const isKeyRequired = (state: BookingState, type: BookingEntryType): boolean =>
  state.types.find(({ bookingType }) => bookingType === type)?.required ?? false;

export const nextEntryId = (state: BookingState): number => Math.max(200, ...entriesOf(state).map(({ id }) => id), ...state.closed.keys()) + 1;
const stockOf = (state: BookingState, productId: number): StockedProduct =>
  state.stock.products.find(({ product }) => product.id === productId) as StockedProduct;

/** Puts a new entry into the stock, as `GET /stock` shows it. */
export function putEntry(state: BookingState, entry: StockEntryResponse, records: Records): void {
  const of = stockOf(state, entry.product.id);
  of.entries.push({ kind: of.kind, dueType: 'BEST_BEFORE', discard: false, statuses: [], stateActions: [], stockValue: entry.value ?? 0,
    locationType: records.locations.find(({ id }) => id === entry.location.id)?.type ?? 'NORMAL', entry });
}

export function transactionOf(state: BookingState, type: BookingEntryType, body: { keyId?: number; note?: string; occurredAt?: string }):
  Omit<StockTransactionResponse, 'rows'> {
  const chosen = state.types.flatMap(({ keys }) => keys).find((one) => one.id === body.keyId);
  const occurredAt = body.occurredAt ?? new Date().toISOString();
  return { id: 501 + state.transactions.length, type, source: 'WEB', occurredAt, createdAt: occurredAt,
    ...(chosen === undefined ? {} : { key: { id: chosen.id, name: chosen.name, color: chosen.color } }),
    ...(body.note === undefined ? {} : { note: body.note }) };
}

function purchase(state: BookingState, records: Records, body: PurchaseRequest, isPreview: boolean): Response {
  const violations = headViolations(state, 'PURCHASE', body, isPreview);
  const checked = body.lines.map((_line, index) => planLine(state, records, body, index, isPreview, violations));
  const lines = checked.flatMap((convert) => convert?.(violations) ?? []);
  if (violations.length > 0) {
    return invalid(...violations);
  }
  if (isPreview) {
    return jsonResponse({ entries: [], preview: { keyRequired: isKeyRequired(state, 'PURCHASE'),
      occurredAt: body.occurredAt ?? new Date().toISOString(), lines: lines.map(({ preview }) => preview) } } satisfies PurchaseResponse);
  }
  const transaction = transactionOf(state, 'PURCHASE', body);
  const entries: StockEntryResponse[] = [];
  const rows = lines.map(({ preview, stockAmount = 0 }, index): StockBookingResponse => {
    const { product, amount = 0, unit, location, price, pricePerUnit, ...content } = without(preview, 'notFreezable', 'priceProposal', 'proposedPricePerUnit');
    const { unit: stockUnit } = stockOf(state, product.id);
    const entry: StockEntryResponse = { ...content, id: nextEntryId(state), version: 0, product, location: location ?? { id: 0, name: '' },
      stockAmount: { amount: stockAmount, unit: stockUnit }, createdAt: transaction.createdAt, ...(price === undefined ? {} : { value: price }),
      ...(pricePerUnit === undefined ? {} : { pricePerUnit }) };
    entries.push(entry);
    putEntry(state, entry, records);
    if (price !== undefined && records.products.get(product.id)?.kind !== 'DISH') { // PurchaseLinePrices.paid; the latest comes first
      state.prices.unshift({ productId: product.id, date: content.purchasedOn ?? dayOf(body.occurredAt), perUnit: price / stockAmount,
        ...withoutUndefined({ barcodeId: content.productBarcodeId, store: content.store }) });
    }
    return { id: transaction.id * 10 + index, stockEntryId: entry.id, product, unit: stockUnit, entryCreated: true, amount: stockAmount,
      amountNew: stockAmount, locationTo: entry.location, openedNew: entry.opened, enteredAmount: amount, ...(unit === undefined ? {} : { enteredUnit: unit }) };
  });
  state.transactions.push({ ...transaction, rows });
  return jsonResponse({ entries, transaction: { ...transaction, rows } } satisfies PurchaseResponse);
}

/** The entry; one that is used up (or was taken out again) or opened is refused before anything else, one that never existed with the rest. */
const usableEntry = (state: BookingState, id: number, violations: Violation[]): Response | StockEntryResponse => {
  const entry = entriesOf(state).find((one) => one.id === id);
  const refused = (code: string): Response => refusal(422, code, [], { errors: [{ field: 'stockEntryId', code, message: serverText(`server.error.${code}`) }] });
  if (entry === undefined) {
    return state.closed.has(id) ? refused('STOCK_ENTRY_CLOSED') : invalid(...violations, { field: 'stockEntryId', code: 'UNKNOWN_ID' });
  }
  return entry.opened ? refused('STOCK_ENTRY_OPENED') : entry;
};

/** OpeningService.target; the location the entry is at may be inactive (PartLocations). */
function targetOf(records: Records, product: Product, from: LocationResponse | undefined, body: OpeningRequest, violations: Violation[]):
  LocationResponse | undefined {
  const { locationId, move, useDefaults } = body;
  if (locationId !== undefined) {
    if (move === false) {
      violations.push({ field: 'locationId', code: 'INVALID' });
      return undefined;
    }
    return locationId === from?.id ? from : find(records.locations, locationId, 'locationId', violations);
  }
  const consume = records.locations.find(({ id, active }) => id === product.consumeLocation?.id && active);
  const proposed = (move ?? (useDefaults !== false && product.moveOnOpen)) ? consume : undefined;
  if (proposed === undefined && move === true) {
    violations.push({ field: 'locationId', code: 'REQUIRED' });
  }
  return proposed;
}

function open(state: BookingState, records: Records, body: OpeningRequest, isPreview: boolean): Response {
  const violations = headViolations(state, 'OPEN', body, isPreview);
  const entry = usableEntry(state, body.stockEntryId, violations);
  if (entry instanceof Response) {
    return entry;
  }
  const product = records.products.get(entry.product.id) as Product;
  const from = records.locations.find(({ id }) => id === entry.location.id);
  const target = targetOf(records, product, from, body, violations) ?? from;
  const passage = passageOf(from, target);
  const notFreezable = passage === 'FREEZING' && !product.freezable;
  const day = dayOf(body.occurredAt);
  if (body.dueDate !== undefined && product.neverExpires && body.dueDate !== entry.dueDate) {
    violations.push({ field: 'dueDate', code: 'NEVER_EXPIRES' });
  }
  if (notFreezable && !isPreview && body.confirmNotFreezable !== true) {
    violations.push({ field: 'confirmNotFreezable', code: 'NOT_FREEZABLE', args: [product.name] });
  }
  if ((body.amount === undefined) !== (body.unit === undefined)) {
    violations.push({ field: body.amount === undefined ? 'amount' : 'unit', code: 'REQUIRED' });
  }
  const unit = unitNamed(body.unit, product, 'unit', violations);
  const held = entry.stockAmount.amount;
  const barcode = state.barcodes.find(({ id }) => id === entry.productBarcodeId);
  const amount = body.amount === undefined || unit === undefined ? held : converted(body.amount, unit, product, 'unit', violations, barcode) ?? held;
  if (violations.length > 0) {
    return invalid(...violations);
  }
  const inStock = (of: number) => ({ amount: of, unit: product.stockUnit });
  if (amount > held) {
    return refusal(422, 'STOCK_AMOUNT_EXCEEDED', [],
      { shortages: [{ field: 'amount', available: inStock(held), requested: inStock(amount),
      missing: inStock(round(amount - held)) }],
      errors: [{ field: 'amount', code: 'STOCK_AMOUNT_EXCEEDED', message: serverText('server.validation.STOCK_AMOUNT_EXCEEDED', String(held), product.stockUnit.abbreviation) }] });
  }
  const dueDate = body.dueDate ?? (body.useDefaults === false ? entry.dueDate : dueProposal(product, entry.dueDate, passage, true, day, day));
  const chillFrom = product.chillMode !== 'DAYS_BEFORE_DUE' || dueDate === entry.dueDate ? entry.chillFrom : chillDay(product, dueDate, entry.purchasedOn);
  const frozenOn = passage === 'FREEZING' ? day : passage === 'THAWING' ? undefined : entry.frozenOn;
  const isPart = amount < held;
  const pricedPart = (of: number) => priced(entry.value === undefined ? undefined : entry.value * of / held, of);
  const valueOf = (of: number): { value?: number } => (entry.value === undefined ? {} : { value: round(entry.value * of / held) });
  const part: DivisionPreviewPartResponse = { newEntry: isPart, stockAmount: inStock(amount), ...pricedPart(amount), locationFrom: entry.location,
    location: target === undefined ? entry.location : refOf(target), opened: true, openedOn: day, notFreezable, freezing: passage === 'FREEZING', thawing: passage === 'THAWING',
    ...withoutUndefined({ dueDateOld: entry.dueDate, dueDate, chillFromOld: entry.chillFrom, chillFrom, frozenOn }) };
  if (isPreview) {
    const rest: DivisionPreviewPartResponse = { newEntry: false, stockAmount: inStock(held - amount), ...pricedPart(held - amount), locationFrom: entry.location,
      location: entry.location, opened: false, notFreezable: false, freezing: false, thawing: false,
      ...withoutUndefined({ dueDateOld: entry.dueDate, dueDate: entry.dueDate, chillFromOld: entry.chillFrom, chillFrom: entry.chillFrom, frozenOn: entry.frozenOn }) };
    return jsonResponse({ entries: [], preview: { keyRequired: isKeyRequired(state, 'OPEN'), occurredAt: body.occurredAt ?? new Date().toISOString(),
      lines: [{ product: entry.product, stockEntryId: entry.id, parts: [part], ...(isPart ? { rest } : {}) }] } } satisfies DivisionResponse);
  }
  const transaction = transactionOf(state, 'OPEN', body);
  state.contents.set(`${transaction.id}/${entry.id}`, structuredClone(entry));
  const kept = without(entry, 'externalRef', 'dueDate', 'chillFrom', 'frozenOn');
  const opened: StockEntryResponse = { ...structuredClone(kept), location: part.location, stockAmount: inStock(amount), ...valueOf(amount), opened: true, openedOn: day,
    version: entry.version + 1, ...withoutUndefined({ dueDate, chillFrom, frozenOn }) };
  const row = { product: entry.product, unit: product.stockUnit, locationFrom: entry.location, openedOld: false };
  const entered = { ...(body.amount === undefined || unit === undefined ? {} : { enteredAmount: body.amount, enteredUnit: unit }) };
  const rows: StockBookingResponse[] = [];
  const entries = [entry];
  if (isPart) {
    Object.assign(entry, { stockAmount: inStock(held - amount), ...valueOf(held - amount), version: entry.version + 1 });
    const made = { ...opened, id: nextEntryId(state), version: 0 };
    putEntry(state, made, records);
    entries.push(made);
    rows.push({ ...row, id: transaction.id * 10, stockEntryId: entry.id, entryCreated: false, amount: -amount, amountOld: held, amountNew: held - amount,
      locationTo: entry.location, openedNew: false },
    { ...row, ...entered, id: transaction.id * 10 + 1, stockEntryId: made.id, entryCreated: true, amount, amountNew: amount, locationTo: made.location, openedNew: true });
  } else {
    replaceContent(entry, opened);
    rows.push({ ...row, ...entered, id: transaction.id * 10, stockEntryId: entry.id, entryCreated: false, amount: 0, amountOld: held, amountNew: held,
      locationTo: entry.location, openedNew: true });
  }
  state.transactions.push({ ...transaction, rows });
  return jsonResponse({ entries, transaction: { ...transaction, rows } } satisfies DivisionResponse);
}

/** Reads what bookings of these products refer to. */
export function recordsReader(server: FakeServer): (productIds: readonly number[]) => Promise<Records> {
  const read = async <T>(path: string): Promise<T> => (await server.handlerFor('GET', path.split('?')[0] ?? path)(new Request(`http://localhost${path}`))).json() as T;
  const all = async <T>(path: string): Promise<T[]> => (await read<{ content: T[] }>(`${path}?size=200`)).content;

  return async (productIds) => {
    const [locations, stores, containerTypes, products] = await Promise.all([all<LocationResponse>(LOCATIONS_PATH), all<StoreResponse>(STORES_PATH),
      all<ContainerTypeResponse>(CONTAINER_TYPES_PATH), Promise.all([...new Set(productIds)].map((id) => read<Product>(`${PRODUCTS_PATH}/${id}`)))]);
    return { locations, stores, containerTypes, products: new Map(products.map((product) => [product.id, product])) };
  };
}

/** Installs a booking: what it refers to is read first, then it is previewed, or carried out once for its key. */
export function bookingInstaller(server: FakeServer, state: BookingState) {
  const recordsOf = recordsReader(server);

  return <Body>(path: string, productsOf: (body: Body) => number[], book: (records: Records, body: Body, isPreview: boolean) => Response): void => {
    server.on('POST', path, async (request) => {
      const body = await request.clone().json() as Body;
      const records = await recordsOf(productsOf(body));
      return isBooking(request) ? once(state, request, () => book(records, body, false)) : book(records, body, true);
    });
  };
}

export function installStockInServer(server: FakeServer, state: BookingState): void {
  const install = bookingInstaller(server, state);
  install<PurchaseRequest>(PURCHASES, ({ lines }) => lines.map(({ productId = 0 }) => productId), (...of) => purchase(state, ...of));
  install<OpeningRequest>(OPENINGS, ({ stockEntryId }) => entriesOf(state).filter(({ id }) => id === stockEntryId).map(({ product }) => product.id),
    (...of) => open(state, ...of));
}
