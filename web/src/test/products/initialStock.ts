import type {
  BarcodeCreateRequest, InitialStockBookingRequest, InitialStockLineRequest, JournalRowResponse, LocationResponse, ProductPreviewResponse,
  ProductResponse, StockEntryResponse, StockTransactionResponse, UnitRef,
} from '@/api';
import { dateIn, plainDecimal } from '@/shared/format';
import { comparisonKey } from '@/shared/list';
import { chillDay, dueProposal, passageOf, plusDays, refOf, round, withoutUndefined } from '@/test/booking/stockInServer';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { initialStockKey } from '@/test/keys/keysServer';
import { invalid, page, problem, tooLong, type Violation } from '@/test/masterData/masterDataServer';
import { follow, pathBetween, storedAmount } from '@/test/units/resolution';
import type { ConversionOwners } from '@/test/units/unitsServer';
import { barcodeKey } from './barcodesServer';
import type { ProductsState, StoredProduct } from './productsServer';

/**
 * Test support only: a product created with its barcodes and its first stock (FM-P-4, FM-P-6, D68; backend `InitialStocks`,
 * `InitialStockBooking`, `PurchasePlanner`), all of it or nothing. What is wrong is said in two stages: first what can be
 * judged without the saved product, together with what is wrong with the product itself, then missing values, the freezer
 * confirmation and amounts that do not convert. Simplified: amounts have no second unit (FM-U-5), and what a purchase writes into
 * the price history is not modelled.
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
  /** Of this test server only: what is missing is no refusal (`InitialStocks.check` with `booking = false`). */
  isPreview?: boolean;
}

/** What the journal shows of an entry of the first stock: as entered, whatever became of it since. */
export interface InitialRow {
  stockEntryId: number;
  enteredAmount: number;
  unitId: number;
  /** In the stock unit of the product as it was created. */
  stockAmount: number;
  locationId: number;
  dueDate?: string | undefined;
  chillFrom?: string | undefined;
  opened: boolean;
  price?: number | undefined;
}

/** What was booked with a new product. */
export interface InitialBooking {
  productId: number;
  /** A consumption is a later booking, which a test adds; a reversal is made by the user ("undo"). */
  type: 'INVENTORY' | 'PURCHASE' | 'CONSUME' | 'REVERSAL';
  /** The number of the transaction it reverses. */
  reverses?: number;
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

type Creating = Pick<StoredProduct, 'active' | 'stockTracked' | 'freezable' | 'neverExpires' | 'stockUnitId' | 'purchaseUnitId'
  | 'defaultLocationId' | 'defaultContainerTypeId'>;
const at = (index: number, field: string): string => `initialStock[${index}].${field}`;
const dayOf = (instant: string | undefined): string => dateIn(ZONE, instant === undefined ? new Date() : new Date(instant));

/** Bean validation of the request records. */
export function stockFormViolations({ initialStock: lines = [], initialStockBooking: booking, isPreview = false }: CreationExtras): Violation[] {
  const number = (field: string, value: number | undefined, isTooSmall: (given: number) => boolean, code: string, format: RegExp,
    formatCode: string): Violation[] => (value === undefined ? []
    : [...(isTooSmall(value) ? [{ field, code }] : []), ...(format.test(plainDecimal(value)) ? [] : [{ field, code: formatCode }])]);
  return [
    ...lines.flatMap(({ amount, price, tareWeight, note }, index) => [
      ...((amount as number | undefined) === undefined ? (isPreview ? [] : [{ field: at(index, 'amount'), code: 'NOT_NULL' }])
        : number(at(index, 'amount'), amount, (value) => value <= 0, 'POSITIVE', AMOUNT, 'AMOUNT')),
      ...number(at(index, 'price'), price, (value) => value < 0, 'POSITIVE_OR_ZERO', PRICE, 'PRICE'),
      ...number(at(index, 'tareWeight'), tareWeight, (value) => value < 0, 'POSITIVE_OR_ZERO', AMOUNT, 'AMOUNT'),
      ...tooLong(at(index, 'note'), note),
    ]),
    ...tooLong('initialStockBooking.note', booking?.note),
  ];
}

export function initialStockOf(state: ProductsState, owners: ConversionOwners) {
  const typeOf = (booking: InitialStockBookingRequest | undefined): 'INVENTORY' | 'PURCHASE' => booking?.type ?? 'INVENTORY';
  const units = () => state.locations.units.units;
  const unitNamed = (name: string) => units().find(({ id, abbreviation }) => String(id) === name || abbreviation === name);

  /** `BookingHeads.findOffered`: the shipped key "initial stock", if it can be used for the booking type. */
  function keyOf(booking: InitialStockBookingRequest | undefined): number | undefined {
    const automatic = initialStockKey(state.keys, typeOf(booking));
    return booking?.keyId ?? (automatic?.state === 'OFFERED' ? automatic.key?.id : undefined);
  }
  const keyTypeOf = (booking: InitialStockBookingRequest | undefined) =>
    state.keys.types.find(({ bookingTypes }) => bookingTypes.includes(typeOf(booking)));

  /** Stage 1, together with the errors of the product. */
  function check(product: Creating, { barcodes = [], initialStock: lines = [], initialStockBooking: booking, isPreview = false }: CreationExtras): Violation[] {
    if (lines.length === 0) {
      return booking === undefined ? [] : [{ field: 'initialStockBooking', code: 'NOT_APPLICABLE' }];
    }
    const codes = barcodes.map(({ barcode }) => barcodeKey(barcode));
    const [type, keyId] = [keyTypeOf(booking), keyOf(booking)];
    const key = state.keys.keys.find(({ id, keyType }) => id === keyId && keyType.id === type?.id);
    const head: Violation[] = [
      ...(type?.required === true && keyId === undefined && !isPreview ? [{ field: 'initialStockBooking.keyId', code: 'REQUIRED' }] : []),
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

  /** The units an amount of the product can be entered in, of a package or not (`EnterableUnits`). */
  function enterable({ id, stockUnitId, consumeUnitId, purchaseUnitId }: StoredProduct, barcodeId?: number): UnitRef[] {
    const own = [...new Set([stockUnitId, consumeUnitId, purchaseUnitId])].filter((unitId) => unitId !== undefined);
    const rank = (unitId: number): number => (own.includes(unitId) ? own.indexOf(unitId) : own.length);
    return units().filter((unit) => (unit.active || own.includes(unit.id))
      && pathBetween(state.locations.units, owners, unit.id, stockUnitId, { productId: id, barcodeId }) !== undefined)
      .sort((left, right) => rank(left.id) - rank(right.id) || (comparisonKey(left.name) < comparisonKey(right.name) ? -1 : 1))
      .map(unitRefOf);
  }

  /** Stage 2 (`PurchasePlanner.plan`): what needs the saved product. A preview names what is missing, a booking refuses it. */
  function plan(product: StoredProduct, { initialStock: lines = [], initialStockBooking: booking, isPreview = false }: CreationExtras) {
    const orDefault = <T>(given: T | undefined, proposal: T | undefined): T | undefined =>
      given ?? (booking?.useDefaults === false ? undefined : proposal);
    const activeOf = <R extends { id: number; active: boolean }>(records: readonly R[], id: number | undefined): R | undefined =>
      records.find((record) => record.id === id && record.active);
    const day = dayOf(booking?.occurredAt);
    const violations: Violation[] = [];
    const late: Violation[] = [];
    const planned = lines.map((line, index) => {
      const amount = line.amount as number | undefined; // a preview is asked before there is one
      const barcodeId = line.barcode === undefined || line.barcode === '' ? undefined : owners.barcodeWithCode(line.barcode)?.id;
      const pathOf = (unitId: number) => pathBetween(state.locations.units, owners, unitId, product.stockUnitId, { productId: product.id, barcodeId });
      const stockUnit = units().find(({ id }) => id === product.stockUnitId);
      const usualUnit = units().find(({ id }) => id === (product.purchaseUnitId ?? product.stockUnitId));
      const unit = line.unit === undefined
        ? orDefault(undefined, isPreview && usualUnit !== undefined && pathOf(usualUnit.id) === undefined ? stockUnit : usualUnit)
        : unitNamed(line.unit);
      const location = activeOf(state.locations.locations, line.locationId ?? orDefault(undefined, product.defaultLocationId));
      const passage = passageOf(undefined, location as LocationResponse | undefined);
      const notFreezable = passage === 'FREEZING' && !product.freezable;
      if (!isPreview) {
        violations.push(
          ...(unit === undefined ? [{ field: at(index, 'unit'), code: 'REQUIRED' }] : []),
          ...(location === undefined ? [{ field: at(index, 'locationId'), code: 'REQUIRED' }] : []),
          ...(notFreezable && line.confirmNotFreezable !== true
            ? [{ field: at(index, 'confirmNotFreezable'), code: 'NOT_FREEZABLE', args: [product.name] }] : []));
      }
      const steps = unit === undefined ? [] : pathOf(unit.id);
      const stockAmount = steps === undefined || amount === undefined ? 0 : storedAmount(follow(steps, amount));
      if (amount !== undefined && steps === undefined) {
        late.push({ field: at(index, 'unit'), code: 'CONVERSION_NOT_FOUND', args: [unit?.name ?? '', stockUnit?.name ?? '', product.name] });
      } else if (amount !== undefined && (stockAmount === undefined || stockAmount === 0)) {
        late.push({ field: at(index, 'amount'), code: 'CONVERSION_OUT_OF_RANGE', args: [unit?.name ?? '', stockUnit?.name ?? ''] });
      }
      const dated = product as unknown as ProductResponse; // the shelf life has the same names
      const opened = line.opened ?? false;
      const purchasedOn = orDefault(line.purchasedOn, day);
      const openedOn = opened ? purchasedOn ?? day : undefined;
      const usual = product.defaultDueDays === undefined || product.neverExpires || purchasedOn === undefined ? undefined
        : plusDays(purchasedOn, product.defaultDueDays);
      const dueDate = orDefault(line.dueDate, dueProposal(dated, usual, passage, opened, openedOn, day));
      const container = line.containerTypeId === undefined
        ? orDefault(undefined, activeOf(state.locations.containerTypes, product.defaultContainerTypeId))
        : state.locations.containerTypes.find(({ id }) => id === line.containerTypeId);
      return { line, amount, unit, stockAmount: amount === undefined || unit === undefined ? undefined : stockAmount, location, barcodeId,
        notFreezable, opened, openedOn, purchasedOn, dueDate, chillFrom: orDefault(line.chillFrom, chillDay(dated, dueDate, purchasedOn)),
        frozenOn: passage === 'FREEZING' ? day : undefined, container,
        tareWeight: orDefault(line.tareWeight, container === undefined ? product.tareWeight : container.tareWeight) };
    });
    return { planned, violations: [...violations, ...late] };
  }

  /** Books, or answers what is wrong. */
  function book(product: StoredProduct, extras: CreationExtras, userId?: number): Violation[] | InitialBooking | undefined {
    const { initialStockBooking: booking } = extras;
    const { planned, violations } = plan(product, extras);
    if (violations.length > 0 || planned.length === 0) {
      return violations.length > 0 ? violations : undefined;
    }
    const rows = planned.map(({ line, amount = 0, unit, stockAmount = 0, location, barcodeId, dueDate, chillFrom, opened, purchasedOn,
      container, tareWeight }): InitialRow => {
      state.nextId += 1;
      state.stock.push({ id: state.nextId, productId: product.id, amount: stockAmount, locationId: location?.id ?? 0, barcodeId, dueDate,
        chillFrom, opened, storeId: line.storeId, price: line.price, tareWeight, note: line.note, purchasedOn, containerTypeId: container?.id });
      return { stockEntryId: state.nextId, enteredAmount: amount, unitId: unit?.id ?? 0, stockAmount, locationId: location?.id ?? 0, dueDate,
        chillFrom, opened, price: line.price };
    });
    product.stockEntries = rows.length;
    const keyId = keyOf(booking);
    const booked: InitialBooking = { productId: product.id, type: typeOf(booking), note: booking?.note, occurredAt: booking?.occurredAt,
      rows, userId, keyId, createdAt: new Date().toISOString(), key: state.keys.keys.find(({ id }) => id === keyId)?.name };
    state.initialBookings.push(booked);
    return booked;
  }

  /** What the creation would do (`InitialStockBooking.preview`, `ProductPreviewResponse`), or what refuses it. */
  function preview(product: StoredProduct, extras: CreationExtras): Violation[] | ProductPreviewResponse {
    const { initialStock: lines = [], initialStockBooking: booking, barcodes = [] } = extras;
    const { planned, violations } = plan(product, { ...extras, isPreview: true });
    if (violations.length > 0) {
      return violations;
    }
    const keyId = keyOf(booking);
    const key = state.keys.keys.find(({ id }) => id === keyId);
    const [stockUnit] = enterable(product) as [UnitRef];
    return { units: enterable(product),
      barcodes: barcodes.map(({ barcode }) => ({ barcode, units: enterable(product, owners.barcodeWithCode(barcode)?.id) })),
      ...(lines.length === 0 ? {} : { initialStock: { keyRequired: keyTypeOf(booking)?.required ?? false,
        occurredAt: booking?.occurredAt ?? new Date().toISOString(), ...(key === undefined ? {} : { key: refOf(key) }),
        lines: planned.map(({ line, unit, location, stockAmount, container, notFreezable, opened, amount, openedOn, purchasedOn, dueDate,
          chillFrom, frozenOn, tareWeight }) => {
          const store = state.stores.stores.find(({ id }) => id === line.storeId);
          return { notFreezable, opened, ...withoutUndefined({ amount, unit: unit === undefined ? undefined : unitRefOf(unit),
            stockAmount: stockAmount === undefined ? undefined : { amount: stockAmount, unit: stockUnit },
            location: location === undefined ? undefined : refOf(location), dueDate, chillFrom, purchasedOn, openedOn, frozenOn, tareWeight,
            containerType: container === undefined ? undefined : refOf(container), store: store === undefined ? undefined : refOf(store),
            price: line.price, note: line.note,
            pricePerUnit: line.price === undefined || !stockAmount ? undefined : round(line.price / stockAmount) }) };
        }) } }) };
  }
  return { check, book, preview };
}

const unitRefOf = ({ id, name, namePlural, abbreviation, decimals, kind }: UnitRef): UnitRef =>
  ({ id, name, namePlural, abbreviation, decimals, kind });

/** `ProductService.create`: the product, then its barcodes, then its stock; all of it or nothing. */
export function installCreation(server: FakeServer, path: string, state: ProductsState,
  { book, preview }: Pick<ReturnType<typeof initialStockOf>, 'book' | 'preview'>): void {
  const create = server.handlerFor('POST', path);
  const mayNot = ({ initialStock = [] }: CreationExtras): boolean =>
    initialStock.length > 0 && server.user?.permissions.includes('STOCK_BOOK') !== true;
  server.on('POST', path, async (request) => {
    const extras = await request.clone().json() as CreationExtras;
    if (mayNot(extras)) {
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
    const product = state.products.find((entry) => entry.id === id) as StoredProduct;
    if (extras.isPreview === true) {
      const shown = preview(product, extras);
      return Array.isArray(shown) ? invalid(...shown) : jsonResponse(shown);
    }
    const booked = book(product, extras, server.user?.id);
    if (Array.isArray(booked)) {
      undo();
      return invalid(...booked);
    }
    const created = await server.handlerFor('GET', `${path}/${id}`)(new Request(new URL(`${path}/${id}`, request.url)));
    return jsonResponse({ ...await created.json() as ProductResponse, ...(booked === undefined ? {}
      : { initialStockBooking: { transactionId: state.initialBookings.length, type: booked.type } }) }, { status: 201 });
  });
}

/**
 * `POST /products/preview` (`ProductService.preview`): the creation itself, on a copy of everything there is, so that the refusals
 * are the same and nothing is written. `copy` is a server of its own on the copy.
 */
export function installPreview(server: FakeServer, path: string, copy: () => FakeServer): void {
  server.on('POST', `${path}/preview`, async (request) => {
    const body = await request.json() as CreationExtras;
    const { permissions = [] } = server.user ?? {};
    if (!permissions.includes('MASTERDATA_WRITE') || ((body.initialStock ?? []).length > 0 && !permissions.includes('STOCK_BOOK'))) {
      return problem(403, 'FORBIDDEN');
    }
    const trial = copy();
    trial.user = server.user;
    return trial.handlerFor('POST', path)(new Request(new URL(path, request.url), { method: 'POST',
      body: JSON.stringify({ ...body, isPreview: true } satisfies CreationExtras) }));
  });
}

const CREATED_AT = '2026-12-28T09:00:00Z';

/** What the page reads of a row. */
type JournalRow = Pick<JournalRowResponse, 'id' | 'transactionId' | 'transactionRows' | 'type' | 'userId' | 'createdAt' | 'occurredAt' | 'note' | 'key'
  | 'source' | 'reversible'> & { booking: Pick<JournalRowResponse['booking'], 'product' | 'enteredAmount' | 'enteredUnit'
    | 'locationTo' | 'dueDateNew' | 'chillFromNew' | 'openedNew' | 'value'> };

/** `GET /stock-transactions?productId=`: the rows of the first stock, and of what a test books after it. */
export function installFirstBookings(server: FakeServer, state: ProductsState): void {
  installTransactions(server, state);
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

/** `GET /stock-transactions/{id}` and its reversal, as far as the confirmation of a creation needs them (W00.8). */
function installTransactions(server: FakeServer, state: ProductsState): void {
  const transactionOf = (id: number): StockTransactionResponse | undefined => {
    const booking = state.initialBookings[id - 1];
    if (booking === undefined) {
      return undefined;
    }
    const { productId, type, createdAt, occurredAt = createdAt, note, userId, keyId, key, reverses, rows } = booking;
    const product = state.products.find((entry) => entry.id === productId) as StoredProduct;
    const unitWith = (unitId: number): UnitRef => unitRefOf(state.locations.units.units.find((unit) => unit.id === unitId) as UnitRef);
    const reversedBy = state.initialBookings.findIndex((entry) => entry.reverses === id) + 1;
    return { id, type, createdAt, occurredAt, source: 'WEB',
      ...withoutUndefined({ note, userId, reversesTransactionId: reverses, reversedByTransactionId: reversedBy === 0 ? undefined : reversedBy }),
      ...(keyId === undefined ? {} : { key: { id: keyId, name: key ?? '', color: '#607D8B' } }),
      rows: rows.map((row, index) => ({ id: id * 100 + index, stockEntryId: row.stockEntryId, entryCreated: reverses === undefined,
        product: refOf(product), unit: unitWith(product.stockUnitId), openedNew: row.opened,
        ...(reverses === undefined ? { amount: row.stockAmount, amountNew: row.stockAmount }
          : { amount: -row.stockAmount, amountOld: row.stockAmount, amountNew: 0 }),
        locationTo: refOf(state.locations.locations.find((entry) => entry.id === row.locationId) as LocationResponse),
        ...withoutUndefined({ enteredAmount: row.enteredAmount, enteredUnit: unitWith(row.unitId), dueDateNew: row.dueDate,
          chillFromNew: row.chillFrom, value: row.price }) })) };
  };
  const holds = (...permissions: string[]): boolean => permissions.some((one) => server.user?.permissions.some((held) => held === one));
  server.on('GET', /^\/api\/v1\/stock-transactions\/(\d+)$/, (_request, match) => {
    const transaction = transactionOf(Number(match[1]));
    return !holds('STOCK_READ', 'JOURNAL_READ') ? problem(403, 'FORBIDDEN')
      : transaction === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(transaction);
  });
  server.on('POST', /^\/api\/v1\/stock-transactions\/(\d+)\/reversal$/, async (request, match) => {
    const id = Number(match[1]);
    const booking = state.initialBookings[id - 1];
    if (!holds('STOCK_REVERSE') || booking === undefined) {
      return problem(booking === undefined ? 404 : 403, booking === undefined ? 'NOT_FOUND' : 'FORBIDDEN');
    }
    const { keyId } = await request.json() as { keyId?: number };
    state.initialBookings.push({ ...booking, type: 'REVERSAL', reverses: id, keyId, createdAt: new Date().toISOString(),
      key: state.keys.keys.find((entry) => entry.id === keyId)?.name });
    for (const { stockEntryId } of booking.rows) {
      Object.assign(state.stock.find((entry) => entry.id === stockEntryId) ?? {}, { amount: 0, closed: true });
    }
    return jsonResponse(transactionOf(state.initialBookings.length));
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
