import type {
  BarcodeCreateRequest, InitialStockBookingRequest, InitialStockLineRequest, JournalRowResponse, ProductResponse, StockEntryResponse,
} from '@/api';
import { dateIn, plainDecimal } from '@/shared/format';
import type { FakeServer } from '@/test/fakeServer';
import { invalid, page, problem, tooLong, type Violation } from '@/test/masterData/masterDataServer';
import { follow, pathBetween, storedAmount } from '@/test/units/resolution';
import type { ConversionOwners } from '@/test/units/unitsServer';
import { barcodeKey } from './barcodesServer';
import type { ProductsState, StoredProduct } from './productsServer';
import type { StoredStock } from './stockUnits';

/**
 * Test support only: a product created with its barcodes and its first stock (FM-P-4, FM-P-6, D68; backend `InitialStocks`,
 * `InitialStockBooking`, `PurchasePlanner`), all of it or nothing. What is wrong is said in two stages: first what can be
 * judged without the saved product, together with what is wrong with the product itself, then missing values, the freezer
 * confirmation and amounts that do not convert. The dates and the tare the server proposes are not calculated here.
 */
export const STOCK_ENTRIES_PATH = '/api/v1/stock-entries';
export const STOCK_TRANSACTIONS_PATH = '/api/v1/stock-transactions';
const ZONE = 'Europe/Berlin';
const CLOCK_TOLERANCE = 300_000;
const AMOUNT = /^-?\d{1,11}(\.\d{1,4})?$/;
const PRICE = /^-?\d{1,8}(\.\d{1,4})?$/;

/** What `POST /products` takes beside the product. */
export interface CreationExtras {
  barcodes?: BarcodeCreateRequest[];
  initialStock?: InitialStockLineRequest[];
  initialStockBooking?: InitialStockBookingRequest;
}

/** What the journal shows of an entry of the first stock: as entered, whatever became of it since. */
export interface InitialRow {
  enteredAmount: number;
  unitId: number;
  locationId: number;
  dueDate?: string | undefined;
  chillFrom?: string | undefined;
  opened: boolean;
  price?: number | undefined;
}

/** What was booked with a new product. */
export interface InitialBooking {
  productId: number;
  /** A consumption is a later booking, which a test adds. */
  type: 'INVENTORY' | 'PURCHASE' | 'CONSUME';
  /** The name of the key, `undefined`: none. */
  key: string | undefined;
  note: string | undefined;
  occurredAt: string | undefined;
  keyId: number | undefined;
  /** When it was recorded, by the clock of the server. */
  createdAt: string;
  /** The entries it made; each is a row of the journal. */
  rows: InitialRow[];
  userId: number | undefined;
}

/** `ProductUsageResponse.bookings`: the rows of the journal about a product. */
export const bookedRows = ({ initialBookings }: Pick<ProductsState, 'initialBookings'>, id: number): number => initialBookings
  .filter(({ productId }) => productId === id).reduce((sum, { rows }) => sum + rows.length, 0);

type Product = Pick<StoredProduct, 'active' | 'stockTracked' | 'freezable' | 'neverExpires' | 'stockUnitId' | 'purchaseUnitId'
  | 'defaultLocationId' | 'defaultContainerTypeId'>;
const at = (index: number, field: string): string => `initialStock[${index}].${field}`;
const dayOf = (instant: string | undefined): string => dateIn(ZONE, instant === undefined ? new Date() : new Date(instant));

/** Bean validation of the request records. */
export function stockFormViolations({ initialStock: lines = [], initialStockBooking: booking }: CreationExtras): Violation[] {
  const number = (field: string, value: number | undefined, isTooSmall: (given: number) => boolean, code: string, format: RegExp,
    formatCode: string): Violation[] => (value === undefined ? []
    : [...(isTooSmall(value) ? [{ field, code }] : []), ...(format.test(plainDecimal(value)) ? [] : [{ field, code: formatCode }])]);
  return [
    ...lines.flatMap(({ amount, price, tareWeight, note }, index) => [
      ...((amount as number | undefined) === undefined ? [{ field: at(index, 'amount'), code: 'NOT_NULL' }]
        : number(at(index, 'amount'), amount, (value) => value <= 0, 'POSITIVE', AMOUNT, 'AMOUNT')),
      ...number(at(index, 'price'), price, (value) => value < 0, 'POSITIVE_OR_ZERO', PRICE, 'PRICE'),
      ...number(at(index, 'tareWeight'), tareWeight, (value) => value < 0, 'POSITIVE_OR_ZERO', AMOUNT, 'AMOUNT'),
      ...tooLong(at(index, 'note'), note),
    ]),
    ...tooLong('initialStockBooking.note', booking?.note),
  ];
}

export function initialStockOf(state: ProductsState, owners: ConversionOwners) {
  const typeOf = (booking: InitialStockBookingRequest | undefined): InitialBooking['type'] => booking?.type ?? 'INVENTORY';
  const units = () => state.locations.units.units;
  const unitNamed = (name: string) => units().find(({ id, abbreviation }) => String(id) === name || abbreviation === name);

  /** `BookingHeads.findOffered`: the shipped key "initial stock", if it can be used for the booking type. */
  function keyOf(booking: InitialStockBookingRequest | undefined): number | undefined {
    const type = keyTypeOf(booking);
    return booking?.keyId ?? state.keys.keys.find(({ id, active, keyType }) => active && keyType.id === type?.id
      && state.initialStockKeys.includes(id))?.id;
  }
  const keyTypeOf = (booking: InitialStockBookingRequest | undefined) =>
    state.keys.types.find(({ bookingTypes }) => bookingTypes.includes(typeOf(booking)));

  /** Stage 1, together with the errors of the product. */
  function check(product: Product, { barcodes = [], initialStock: lines = [], initialStockBooking: booking }: CreationExtras): Violation[] {
    if (lines.length === 0) {
      return booking === undefined ? [] : [{ field: 'initialStockBooking', code: 'NOT_APPLICABLE' }];
    }
    const codes = barcodes.map(({ barcode }) => barcodeKey(barcode));
    const [type, keyId] = [keyTypeOf(booking), keyOf(booking)];
    const key = state.keys.keys.find(({ id, keyType }) => id === keyId && keyType.id === type?.id);
    const head: Violation[] = [
      ...(type?.required === true && keyId === undefined ? [{ field: 'initialStockBooking.keyId', code: 'REQUIRED' }] : []),
      ...(keyId !== undefined && key === undefined ? [{ field: 'initialStockBooking.keyId', code: 'UNKNOWN_ID' }] : []),
      ...(key?.active === false ? [{ field: 'initialStockBooking.keyId', code: 'REFERENCE_INACTIVE' }] : []),
      ...(Date.parse(booking?.occurredAt ?? '') > Date.now() + CLOCK_TOLERANCE
        ? [{ field: 'initialStockBooking.occurredAt', code: 'DATE_IN_FUTURE' }] : []),
    ];
    const listed = lines.flatMap(({ barcode = '' }, index) => (barcodeKey(barcode) !== '' && !codes.includes(barcodeKey(barcode))
      ? [{ field: at(index, 'barcode'), code: 'BARCODE_NOT_LISTED' }] : []));
    if (!product.active || !product.stockTracked) {
      return [...listed, ...head, { field: 'initialStock', code: product.active ? 'PRODUCT_NOT_STOCK_TRACKED' : 'REFERENCE_INACTIVE' }];
    }
    const reference = (field: string, id: number | undefined, records: readonly { id: number; active: boolean }[]): Violation[] => {
      const found = records.find((record) => record.id === id);
      return id === undefined || found?.active === true ? [] : [{ field, code: found === undefined ? 'UNKNOWN_ID' : 'REFERENCE_INACTIVE' }];
    };
    return [...listed, ...head, ...lines.flatMap((line, index) => [
      ...(line.unit !== undefined && unitNamed(line.unit) === undefined ? [{ field: at(index, 'unit'), code: 'UNIT_UNKNOWN' }] : []),
      ...reference(at(index, 'locationId'), line.locationId, state.locations.locations),
      ...(line.purchasedOn !== undefined && line.purchasedOn > dayOf(undefined) ? [{ field: at(index, 'purchasedOn'), code: 'DATE_IN_FUTURE' }] : []),
      ...(line.dueDate !== undefined && product.neverExpires ? [{ field: at(index, 'dueDate'), code: 'NEVER_EXPIRES' }] : []),
      ...reference(at(index, 'containerTypeId'), line.containerTypeId, state.locations.containerTypes),
      ...reference(at(index, 'storeId'), line.storeId, state.stores.stores),
    ])];
  }

  /** Stage 2: what needs the saved product. Books, or answers what is wrong. */
  function book(product: StoredProduct, { initialStock: lines = [], initialStockBooking: booking }: CreationExtras, userId?: number): Violation[] {
    const orDefault = <T>(given: T | undefined, proposal: T | undefined): T | undefined =>
      given ?? (booking?.useDefaults === false ? undefined : proposal);
    const activeOf = <R extends { id: number; active: boolean }>(records: readonly R[], id: number | undefined): R | undefined =>
      records.find((record) => record.id === id && record.active);
    const violations: Violation[] = [];
    const late: Violation[] = [];
    const rows: InitialRow[] = [];
    const entries = lines.map((line, index): StoredStock => {
      const unit = line.unit === undefined ? orDefault(undefined, units().find(({ id }) => id === (product.purchaseUnitId ?? product.stockUnitId)))
        : unitNamed(line.unit);
      const location = activeOf(state.locations.locations, line.locationId ?? orDefault(undefined, product.defaultLocationId));
      violations.push(
        ...(unit === undefined ? [{ field: at(index, 'unit'), code: 'REQUIRED' }] : []),
        ...(location === undefined ? [{ field: at(index, 'locationId'), code: 'REQUIRED' }] : []),
        ...(location?.type === 'FREEZER' && !product.freezable && line.confirmNotFreezable !== true
          ? [{ field: at(index, 'confirmNotFreezable'), code: 'NOT_FREEZABLE', args: [product.name] }] : []));
      const barcodeId = line.barcode === undefined || line.barcode === '' ? undefined : owners.barcodeWithCode(line.barcode)?.id;
      const stockUnit = units().find(({ id }) => id === product.stockUnitId);
      const steps = unit === undefined ? [] : pathBetween(state.locations.units, owners, unit.id, product.stockUnitId, { productId: product.id, barcodeId });
      const amount = steps === undefined ? 0 : storedAmount(follow(steps, line.amount));
      if (steps === undefined) {
        late.push({ field: at(index, 'unit'), code: 'CONVERSION_NOT_FOUND', args: [unit?.name ?? '', stockUnit?.name ?? '', product.name] });
      } else if (amount === undefined || amount === 0) {
        late.push({ field: at(index, 'amount'), code: 'CONVERSION_OUT_OF_RANGE', args: [unit?.name ?? '', stockUnit?.name ?? ''] });
      }
      rows.push({ enteredAmount: line.amount, unitId: unit?.id ?? 0, locationId: location?.id ?? 0, dueDate: line.dueDate,
        chillFrom: line.chillFrom, opened: line.opened ?? false, price: line.price });
      state.nextId += 1;
      return { id: state.nextId, productId: product.id, amount: amount ?? 0, locationId: location?.id ?? 0, barcodeId,
        dueDate: line.dueDate, chillFrom: line.chillFrom, opened: line.opened ?? false, storeId: line.storeId, price: line.price,
        tareWeight: line.tareWeight, note: line.note, purchasedOn: orDefault(line.purchasedOn, dayOf(booking?.occurredAt)),
        containerTypeId: line.containerTypeId ?? orDefault(undefined, activeOf(state.locations.containerTypes, product.defaultContainerTypeId)?.id) };
    });
    if (violations.length + late.length === 0 && entries.length > 0) {
      state.stock.push(...entries);
      product.stockEntries = entries.length;
      state.initialBookings.push({ productId: product.id, type: typeOf(booking), note: booking?.note, occurredAt: booking?.occurredAt,
        rows, userId, keyId: keyOf(booking), createdAt: new Date().toISOString(),
        key: state.keys.keys.find(({ id }) => id === keyOf(booking))?.name });
    }
    return [...violations, ...late];
  }
  return { check, book };
}

/** `ProductService.create`: the product, then its barcodes, then its stock; all of it or nothing. */
export function installCreation(server: FakeServer, path: string, state: ProductsState,
  book: (product: StoredProduct, extras: CreationExtras, userId?: number) => Violation[]): void {
  const create = server.handlerFor('POST', path);
  server.on('POST', path, async (request) => {
    const extras = await request.clone().json() as CreationExtras;
    if ((extras.initialStock ?? []).length > 0 && server.user?.permissions.includes('STOCK_BOOK') !== true) {
      return problem(403, 'FORBIDDEN');
    }
    const answer = await create(request);
    if (!answer.ok) {
      return answer;
    }
    const { id } = await answer.clone().json() as ProductResponse;
    const undo = (): void => {
      state.products.splice(state.products.findIndex((entry) => entry.id === id), 1);
      const ownIds = state.barcodes.filter(({ productId }) => productId === id).map((barcode) => barcode.id);
      state.barcodes.splice(0, state.barcodes.length, ...state.barcodes.filter(({ productId }) => productId !== id));
      const { units } = state.locations;
      units.conversions = units.conversions.filter(({ barcodeId }) => barcodeId === undefined || !ownIds.includes(barcodeId));
    };
    for (const [index, barcode] of (extras.barcodes ?? []).entries()) {
      const barcodesPath = `${path}/${id}/barcodes`;
      const added = await server.handlerFor('POST', barcodesPath)(
        new Request(new URL(barcodesPath, request.url), { method: 'POST', body: JSON.stringify(barcode) }));
      if (!added.ok) {
        undo();
        const refusal = await added.json() as { errors?: { field: string }[] };
        const errors = refusal.errors?.map((error) => ({ ...error, field: `barcodes[${index}].${error.field}` }));
        return new Response(JSON.stringify({ ...refusal, errors }), { status: added.status, headers: added.headers });
      }
    }
    const refused = book(state.products.find((entry) => entry.id === id) as StoredProduct, extras, server.user?.id);
    if (refused.length > 0) {
      undo();
      return invalid(...refused);
    }
    const created = await server.handlerFor('GET', `${path}/${id}`)(new Request(new URL(`${path}/${id}`, request.url)));
    return new Response(created.body, { status: 201, headers: created.headers });
  });
}

const CREATED_AT = '2026-12-28T09:00:00Z';

/** What the page reads of a row. */
type JournalRow = Pick<JournalRowResponse, 'id' | 'transactionId' | 'transactionRows' | 'type' | 'userId' | 'createdAt' | 'occurredAt' | 'note' | 'key'
  | 'source' | 'reversible'> & { booking: Pick<JournalRowResponse['booking'], 'product' | 'enteredAmount' | 'enteredUnit'
    | 'locationTo' | 'dueDateNew' | 'chillFromNew' | 'openedNew' | 'value'> };

/** `GET /stock-transactions?productId=`: the rows of the first stock, and of what a test books after it. */
export function installFirstBookings(server: FakeServer, state: ProductsState): void {
  server.on('GET', STOCK_TRANSACTIONS_PATH, (request) => {
    if (!(['STOCK_READ', 'JOURNAL_READ'] as const).some((permission) => server.user?.permissions.includes(permission))) {
      return problem(403, 'FORBIDDEN');
    }
    const params = new URL(request.url).searchParams;
    const named = <T extends { id: number }>(records: readonly T[], id: number): T => records.find((record) => record.id === id) as T;
    const rows = state.initialBookings.map((booking, index) => ({ ...booking, transactionId: index + 1 }))
      .filter(({ productId }) => String(productId) === params.get('productId'))
      .flatMap((booking) => booking.rows.map((row, index) => ({ ...booking, row, id: booking.transactionId * 100 + index })));
    return page(rows, params, { createdAt: ({ createdAt }) => createdAt }, ({ id, productId, transactionId, type, userId, createdAt, occurredAt = createdAt,
      note, keyId, key, rows: { length }, row }): JournalRow => ({ id, transactionId, transactionRows: length, type, userId, createdAt, occurredAt, note,
      ...(keyId === undefined ? {} : { key: { id: keyId, name: key ?? '', color: '#607D8B' } }), source: 'WEB', reversible: true,
      booking: { product: { id: productId, name: named(state.products, productId).name },
        enteredAmount: row.enteredAmount, enteredUnit: named(state.locations.units.units, row.unitId),
        locationTo: { id: row.locationId, name: named(state.locations.locations, row.locationId).name },
        dueDateNew: row.dueDate, chillFromNew: row.chillFrom, openedNew: row.opened, value: row.price } }));
  });
}

/** `GET /stock-entries?productId=`: open entries, the closed ones only for `open=false`. */
export function installEntries(server: FakeServer, state: ProductsState): void {
  server.on('GET', STOCK_ENTRIES_PATH, (request) => {
    if (server.user?.permissions.includes('STOCK_READ') !== true) {
      return problem(403, 'FORBIDDEN');
    }
    const params = new URL(request.url).searchParams;
    const isOpen = params.get('open') !== 'false';
    const entries = state.stock.filter(({ productId, closed = false }) => closed !== isOpen
      && (params.get('productId') === null || String(productId) === params.get('productId')));
    return page(entries, params, {}, ({ id, productId, amount, locationId, opened = false, closed }): StockEntryResponse => {
      const product = state.products.find((entry) => entry.id === productId) as StoredProduct;
      const { name, namePlural, abbreviation, decimals, kind } = state.locations.units.units
        .find((unit) => unit.id === product.stockUnitId) as StockEntryResponse['stockAmount']['unit'];
      return { id, version: 0, createdAt: CREATED_AT, product: { id: productId, name: product.name }, opened,
        location: { id: locationId, name: state.locations.locations.find((entry) => entry.id === locationId)?.name ?? '' },
        stockAmount: { amount, unit: { id: product.stockUnitId, name, namePlural, abbreviation, decimals, kind } },
        ...(closed === true ? { closedAt: '2026-12-28T10:00:00Z' } : {}) };
    });
  });
}
