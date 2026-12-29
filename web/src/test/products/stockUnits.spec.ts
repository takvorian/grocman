import { beforeEach, describe, expect, it } from 'vitest';
import type { Permission } from '@/api';
import { FakeServer, withPermissions } from '@/test/fakeServer';
import { enableUploads, fileOf } from '@/test/uploads';
import { STOCK_ENTRIES_PATH } from './initialStock';
import { installPricesServer, type StoredPrice } from './pricesServer';
import { household, installProductsServer, PRODUCTS_PATH, sentOf, type ProductsState, type StoredProduct } from './productsServer';

const PIECE = 8;
const [GRAM, KILOGRAM, MILLILITRE, PACKAGE] = [1, 2, 3, 4];
/** Barcode 11 of Milk: 1 package = 1,000 ml. */
const MILK = 1;

let server: FakeServer;
let state: ProductsState;
const product = (id: number) => state.products.find((entry) => entry.id === id) as StoredProduct;

async function send(method: string, path: string, body?: unknown): Promise<Response> {
  return server.handlerFor(method, path.split('?')[0] as string)(new Request(`http://localhost:3000${path}`, { method,
    ...(body === undefined ? {} : { body: body instanceof FormData ? body : JSON.stringify(body) }) }));
}
async function said(answer: Response): Promise<[number, ...string[]]> {
  const { code, errors = [] } = await answer.json() as { code?: string; errors?: { field: string; code: string }[] };
  return [answer.status, ...(code === undefined ? [] : [code]), ...errors.map((error) => `${error.field} ${error.code}`)];
}
const put = async (id: number, changes: object) => said(await send('PUT', `${PRODUCTS_PATH}/${id}`, { ...sentOf(product(id)), ...changes }));
const patch = async (...changes: object[]) => said(await send('PATCH', PRODUCTS_PATH, { products: changes }));
async function importRows(dryRun: boolean, ...lines: string[]) {
  const form = new FormData();
  form.append('file', fileOf(lines.join('\r\n'), 'products.csv', 'text/csv'));
  return send('POST', `${PRODUCTS_PATH}/import?dryRun=${dryRun}`, form);
}
const amountsOf = (id: number) => state.stock.filter(({ productId }) => productId === id).map(({ amount }) => amount);

beforeEach(() => {
  server = new FakeServer();
  state = installProductsServer(server, household());
});

/** The test server refuses what the backend refuses (`StockUnitChangeIT`), in the same order. */
describe('the test server when a product gets another stock unit (FM-U-6, D68)', () => {
  it('FM-U-6: a single save takes both amounts as sent and converts the open entries, by their barcode too', async () => {
    state.stock.push({ id: 53, productId: MILK, amount: 7, locationId: 1, barcodeId: 11, closed: true });
    expect(await put(MILK, { stockUnitId: PACKAGE })).toEqual([200]);
    expect(product(MILK)).toMatchObject({ stockUnitId: PACKAGE, minStockAmount: 1000 });
    expect(amountsOf(MILK)).toEqual([2, 0.5, 7]);
  });

  it('FM-U-6: one open entry without a way refuses the change; a history alone needs one way', async () => {
    expect(await put(MILK, { stockUnitId: PIECE })).toEqual([422, 'STOCK_UNIT_NOT_CONVERTIBLE', 'stockUnitId STOCK_UNIT_NOT_CONVERTIBLE']);
    state.stock.push({ id: 53, productId: MILK, amount: 7, locationId: 1 });
    product(MILK).stockEntries = 3;
    expect((await put(MILK, { stockUnitId: PACKAGE }))[1]).toBe('STOCK_UNIT_NOT_CONVERTIBLE');
    state.stock.forEach((entry) => Object.assign(entry, { closed: true }));
    expect(await put(MILK, { stockUnitId: PACKAGE })).toEqual([200]);
  });

  it('FM-U-6: an amount that cannot be stored is out of range; without stock nothing is judged', async () => {
    Object.assign(product(2), { stockEntries: 1 });
    state.stock.push({ id: 60, productId: 2, amount: 0.01, locationId: 1 });
    expect(await put(2, { stockUnitId: KILOGRAM })).toEqual([422, 'STOCK_UNIT_OUT_OF_RANGE', 'stockUnitId STOCK_UNIT_OUT_OF_RANGE']);
    expect(await put(3, { stockUnitId: PIECE })).toEqual([200]);
  });

  it('FM-P-4, D68: the unit of the packages has to stay; with another mistake the answer is a 400 that names both', async () => {
    Object.assign(product(MILK), { stockUnitId: PACKAGE, purchaseUnitId: undefined });
    state.stock.forEach((entry) => Object.assign(entry, { amount: 2 }));
    expect(await put(MILK, { stockUnitId: MILLILITRE })).toEqual([422, 'PACKAGE_UNIT_REQUIRED', 'purchaseUnitId PACKAGE_UNIT_REQUIRED']);
    expect(await put(MILK, { stockUnitId: MILLILITRE, chillDays: undefined }))
      .toEqual([400, 'VALIDATION_FAILED', 'purchaseUnitId PACKAGE_UNIT_REQUIRED', 'chillDays NOT_NULL']);
    expect(await put(MILK, { stockUnitId: MILLILITRE, purchaseUnitId: PACKAGE })).toEqual([200]);
    expect(amountsOf(MILK)).toEqual([2000, 2000]);
  });

  it('FM-P-7: a bulk change converts the amounts it does not name, or refuses them, first of all', async () => {
    Object.assign(product(2), { minStockAmount: 1500, quickConsumeAmount: 250 });
    expect(await patch({ id: 2, version: 0, stockUnitId: PIECE })).toEqual([422, 'STOCK_UNIT_NOT_CONVERTIBLE',
      'products[0].quickConsumeAmount CONVERSION_NOT_FOUND', 'products[0].minStockAmount CONVERSION_NOT_FOUND']);
    expect(await patch({ id: 2, version: 0, stockUnitId: KILOGRAM, minStockAmount: 3 })).toEqual([200]);
    expect(product(2)).toMatchObject({ stockUnitId: KILOGRAM, minStockAmount: 3, quickConsumeAmount: 0.25 });
  });

  it('FM-P-7: a product that lost its version is a conflict, with the refusal of the unit a 400', async () => {
    Object.assign(product(2), { minStockAmount: 1500 });
    expect(await patch({ id: 2, version: 4, stockUnitId: PIECE })).toEqual([400, 'VALIDATION_FAILED',
      'products[0].version CONCURRENT_MODIFICATION', 'products[0].minStockAmount CONVERSION_NOT_FOUND']);
    Object.assign(product(2), { minStockAmount: 0.01 });
    expect(await patch({ id: 2, version: 0, stockUnitId: KILOGRAM }))
      .toEqual([422, 'STOCK_UNIT_OUT_OF_RANGE', 'products[0].minStockAmount STOCK_UNIT_OUT_OF_RANGE']);
  });

  it('W06.5: the import follows the same rules; a column in the file names the amount', async () => {
    await enableUploads();
    Object.assign(product(2), { minStockAmount: 1500 });
    const checked = await (await importRows(true, 'name,stockUnit', 'Flour,Piece', 'Milk,Piece')).json() as
      { rows: { errors: { field: string; code: string }[] }[] };
    expect(checked.rows.map(({ errors }) => errors.map(({ field, code }) => `${field} ${code}`))).toEqual([
      ['minStockAmount CONVERSION_NOT_FOUND'], ['stockUnit STOCK_UNIT_NOT_CONVERTIBLE', 'minStockAmount CONVERSION_NOT_FOUND']]);
    expect(await said(await importRows(false, 'name,stockUnit', 'Flour,Piece')))
      .toEqual([422, 'STOCK_UNIT_NOT_CONVERTIBLE', 'rows[0].minStockAmount CONVERSION_NOT_FOUND']);
    expect((await importRows(false, 'name,stockUnit', 'Flour,Kilogram')).status).toBe(200);
    expect(product(2)).toMatchObject({ stockUnitId: KILOGRAM, minStockAmount: 1.5 });
    expect((await importRows(false, 'name,stockUnit,minStockAmount', 'Flour,Piece,4')).status).toBe(200);
    expect(product(2).minStockAmount).toBe(4);
  });
});

/** `InitialStockIT`. */
describe('the test server when a product is created with stock (FM-P-6, D68)', () => {
  const signedIn = (...permissions: Permission[]) => {
    server.user = withPermissions('MASTERDATA_WRITE', ...permissions);
  };
  const rice = { name: 'Rice', kind: 'FOOD', keyIds: [], active: true, stockTracked: true, checkStockInRecipes: true, freezable: true,
    openedCountsAsMissing: false, moveOnOpen: false, dueType: 'BEST_BEFORE', neverExpires: false, chillMode: 'NONE', stockUnitId: GRAM,
    defaultLocationId: 1 };
  const create = async (changes: object) => said(await send('POST', PRODUCTS_PATH, { ...rice, ...changes }));
  const count = () => [state.products.length, state.barcodes.length, state.stock.length, state.locations.units.conversions.length];

  beforeEach(() => signedIn('STOCK_BOOK', 'STOCK_READ'));

  it('FM-P-6: stock needs the permission to book, whatever else is wrong; its booking has no meaning without lines', async () => {
    signedIn();
    expect(await create({ name: '', initialStock: [{ amount: 1 }] })).toEqual([403, 'FORBIDDEN']);
    expect(await create({ initialStockBooking: {}, chillMode: 'DAYS_AFTER_PURCHASE' }))
      .toEqual([400, 'VALIDATION_FAILED', 'chillDays NOT_NULL', 'initialStockBooking NOT_APPLICABLE']);
    expect(await create({ initialStock: [] })).toEqual([201]);
  });

  it('FM-P-6: the first stage names what is wrong with the product and its stock together, the second only what is left', async () => {
    const before = count();
    expect(await create({ chillMode: 'DAYS_AFTER_PURCHASE', initialStock: [{ amount: 1, barcode: 'x', unit: 'cup', locationId: 99,
      purchasedOn: '2999-01-01', storeId: 99, containerTypeId: 99 }, { amount: 1, locationId: 99 }],
    initialStockBooking: { keyId: 11, occurredAt: '2999-01-01T00:00:00Z' } })).toEqual([400, 'VALIDATION_FAILED', 'chillDays NOT_NULL',
      'initialStock[0].barcode BARCODE_NOT_LISTED', 'initialStockBooking.keyId UNKNOWN_ID', 'initialStockBooking.occurredAt DATE_IN_FUTURE',
      'initialStock[0].unit UNIT_UNKNOWN', 'initialStock[0].locationId UNKNOWN_ID', 'initialStock[0].purchasedOn DATE_IN_FUTURE',
      'initialStock[0].containerTypeId UNKNOWN_ID', 'initialStock[0].storeId UNKNOWN_ID', 'initialStock[1].locationId UNKNOWN_ID']);
    const freezer = state.locations.locations.find(({ type }) => type === 'FREEZER')?.id;
    expect(await create({ freezable: false, defaultLocationId: undefined, barcodes: [{ barcode: 'rice', amount: 500, unitId: GRAM }],
      initialStock: [{ amount: 1 }, { amount: 1, locationId: freezer }, { amount: 1, unit: String(PACKAGE), locationId: 1 },
        { amount: 1, unit: 'kg', locationId: 1 }] })).toEqual([400, 'VALIDATION_FAILED', 'initialStock[0].locationId REQUIRED',
      'initialStock[1].confirmNotFreezable NOT_FREEZABLE', 'initialStock[2].unit CONVERSION_NOT_FOUND']);
    expect(count()).toEqual(before);
  });

  it('FM-P-6: the form of a line; a product without stock takes none, said once', async () => {
    expect(await create({ initialStock: [{}, { amount: 0, price: -1, tareWeight: 1.23456, note: 'x'.repeat(501) }] })).toEqual([400,
      'VALIDATION_FAILED', 'initialStock[0].amount NOT_NULL', 'initialStock[1].amount POSITIVE', 'initialStock[1].price POSITIVE_OR_ZERO',
      'initialStock[1].tareWeight AMOUNT', 'initialStock[1].note SIZE']);
    expect(await create({ stockTracked: false, initialStock: [{ amount: 1 }, { amount: 2 }] }))
      .toEqual([400, 'VALIDATION_FAILED', 'initialStock PRODUCT_NOT_STOCK_TRACKED']);
    expect(await create({ active: false, initialStock: [{ amount: 1 }] })).toEqual([400, 'VALIDATION_FAILED', 'initialStock REFERENCE_INACTIVE']);
    expect(await create({ neverExpires: true, initialStock: [{ amount: 1, dueDate: '2027-01-01' }] }))
      .toEqual([400, 'VALIDATION_FAILED', 'initialStock[0].dueDate NEVER_EXPIRES']);
  });

  it('FM-P-6, FM-P-4: books the amounts in the stock unit, the packages of the barcode sent along, with the key "initial stock"', async () => {
    expect(await create({ purchaseUnitId: PACKAGE, barcodes: [{ barcode: 'rice', amount: 500, unitId: GRAM }],
      initialStock: [{ amount: 2, barcode: 'RICE' }, { amount: 1, unit: 'kg', locationId: 2, price: 2.5 }] })).toEqual([201]);
    const [first, second] = state.stock.slice(-2);
    expect([first?.amount, first?.locationId, second?.amount, second?.locationId, second?.price]).toEqual([1000, 1, 1000, 2, 2.5]);
    expect(state.initialBookings).toEqual([{ productId: first?.productId, type: 'INVENTORY', key: 'Initial stock', keyId: 44, note: undefined,
      occurredAt: undefined, createdAt: expect.any(String) as string, userId: server.user?.id, rows: [
        { stockEntryId: first?.id, enteredAmount: 2, unitId: Number(PACKAGE), stockAmount: 1000, locationId: 1, opened: false },
        { stockEntryId: second?.id, enteredAmount: 1, unitId: 2, stockAmount: 1000, locationId: 2, opened: false, price: 2.5 }] }]);
    const { totalElements } = await (await send('GET', `${STOCK_ENTRIES_PATH}?productId=${first?.productId}`)).json() as { totalElements: number };
    expect(totalElements).toBe(2);
  });

  it('FM-P-6, FM-S-1: the list holds open entries unless asked otherwise; usage and journal keep the first stock', async () => {
    expect(await create({ initialStock: [{ amount: 1 }, { amount: 2, unit: 'kg', locationId: 2, dueDate: '2027-03-01', opened: true, price: 2.5 }],
      initialStockBooking: { note: 'Counted' } })).toEqual([201]);
    const id = state.products.at(-1)?.id;
    Object.assign(state.stock.at(-1) ?? {}, { closed: true });
    const read = async (path: string) => await (await send('GET', path)).json() as {
      content: { stockAmount: { amount: number } }[]; usage: { bookings: number } };
    const listed = async (query: string) => (await read(`${STOCK_ENTRIES_PATH}?productId=${id}${query}`)).content
      .map(({ stockAmount }) => stockAmount.amount);
    expect([await listed(''), await listed('&open=true'), await listed('&open=false')]).toEqual([[1], [1], [2000]]);
    expect((await read(`${PRODUCTS_PATH}/${id}`)).usage).toMatchObject({ stockEntries: 2, bookings: 2 });
    const journal = await read(`/api/v1/stock-transactions?productId=${id}&sort=createdAt,asc&size=2`);
    expect(journal.content).toMatchObject([
      { type: 'INVENTORY', transactionRows: 2, userId: server.user?.id, note: 'Counted', booking: { enteredAmount: 1 } },
      { booking: { enteredAmount: 2, enteredUnit: { abbreviation: 'kg' }, locationTo: { id: 2 }, dueDateNew: '2027-03-01', openedNew: true, value: 2.5 } }]);
    signedIn('STOCK_BOOK');
    expect(await said(await send('GET', `/api/v1/stock-transactions?productId=${id}`))).toEqual([403, 'FORBIDDEN']);
  });

  it('FM-P-6, FM-BK-4: a key sent stays; without its shipped key a stocktaking needs one, a purchase none', async () => {
    const booked = async (name: string, booking: object) => {
      expect(await create({ name, initialStock: [{ amount: 1 }], initialStockBooking: booking })).toEqual([201]);
      return state.initialBookings.at(-1)?.key;
    };
    expect(await booked('A', { keyId: 41 })).toBe('Count correction');
    expect(await booked('B', { type: 'PURCHASE' })).toBe('Initial purchase');
    state.keys.keys.filter(({ id }) => [13, 44].includes(id)).forEach((key) => Object.assign(key, { active: false }));
    expect(await create({ name: 'C', initialStock: [{ amount: 1 }] })).toEqual([400, 'VALIDATION_FAILED', 'initialStockBooking.keyId REQUIRED']);
    expect(await booked('C', { type: 'PURCHASE' })).toBeUndefined();
  });

  it('FM-P-6: without the defaults of the lines nothing is proposed; the same request again books nothing', async () => {
    expect(await create({ initialStock: [{ amount: 1 }], initialStockBooking: { useDefaults: false } })).toEqual([400, 'VALIDATION_FAILED',
      'initialStock[0].unit REQUIRED', 'initialStock[0].locationId REQUIRED']);
    expect(await create({ initialStock: [{ amount: 1 }] })).toEqual([201]);
    expect(await create({ initialStock: [{ amount: 1 }] })).toEqual([409, 'NAME_NOT_UNIQUE', 'name NAME_NOT_UNIQUE']);
    expect(state.initialBookings).toHaveLength(1);
  });

  const answered = async (path: string, changes: object) =>
    await (await send('POST', path, { ...rice, ...changes })).json() as Record<string, unknown> & { id: number };

  it('W05.4, W00.8: the answer of the creation names its booking, and no other answer does; the booking can be undone once', async () => {
    const { id, initialStockBooking } = await answered(PRODUCTS_PATH, { initialStock: [{ amount: 2, unit: 'kg' }],
      initialStockBooking: { type: 'PURCHASE' } });
    expect(initialStockBooking).toEqual({ transactionId: 1, type: 'PURCHASE' });
    expect(await (await send('GET', `${PRODUCTS_PATH}/${id}`)).json()).not.toHaveProperty('initialStockBooking');
    expect(await answered(PRODUCTS_PATH, { name: 'Millet' })).not.toHaveProperty('initialStockBooking');
    const transaction = async () => await (await send('GET', '/api/v1/stock-transactions/1')).json() as object;
    expect(await transaction()).toMatchObject({ type: 'PURCHASE', key: { id: 13 }, rows: [{ product: { name: 'Rice' }, amount: 2000,
      enteredAmount: 2, enteredUnit: { abbreviation: 'kg' }, entryCreated: true }] });
    expect(await said(await send('POST', '/api/v1/stock-transactions/1/reversal', {}))).toEqual([403, 'FORBIDDEN']);
    signedIn('STOCK_READ', 'STOCK_REVERSE');
    expect(await (await send('POST', '/api/v1/stock-transactions/1/reversal', {})).json())
      .toMatchObject({ type: 'REVERSAL', reversesTransactionId: 1, rows: [{ amount: -2000 }] });
    expect(await transaction()).toMatchObject({ reversedByTransactionId: 2 });
    expect(state.stock.at(-1)).toMatchObject({ closed: true });
  });

  it('W04.1: a product says when it was created, and lists sort by it', async () => {
    const before = Date.now();
    const { createdAt } = await answered(PRODUCTS_PATH, {});
    expect(Date.parse(String(createdAt))).toBeGreaterThanOrEqual(before);
    const { content } = await (await send('GET', `${PRODUCTS_PATH}?sort=createdAt,desc`)).json() as { content: { name: string }[] };
    expect(content[0]?.name).toBe('Rice');
  });

  /** `ProductPreviewIT`. */
  describe('the preview of a product', () => {
    const PREVIEW = `${PRODUCTS_PATH}/preview`;
    const preview = async (changes: object) => said(await send('POST', PREVIEW, { ...rice, ...changes }));
    const names = (units: unknown) => (units as { name: string }[]).map((unit) => unit.name);

    it('W05.4, FM-P-4: names the units of an amount, of no package and of the package of every barcode, and writes nothing', async () => {
      const [before, { nextId }] = [count(), state];
      const shown = await answered(PREVIEW, { purchaseUnitId: PACKAGE, barcodes: [{ barcode: 'rice', amount: 500, unitId: GRAM }, { barcode: 'loose' }] });
      expect(names(shown.units)).toEqual(['Gram', 'Kilogram']);
      expect((shown.barcodes as { barcode: string; units: unknown }[]).map(({ barcode, units }) => [barcode, names(units)]))
        .toEqual([['rice', ['Gram', 'Package', 'Kilogram']], ['loose', ['Gram', 'Kilogram']]]);
      expect(shown).not.toHaveProperty('initialStock');
      expect([count(), state.nextId, state.initialBookings]).toEqual([before, nextId, []]);
    });

    it('W05.4, FM-BK-7: shows the lines as they would be booked, with every proposal', async () => {
      const freezer = state.locations.locations.find(({ type }) => type === 'FREEZER')?.id;
      const shown = await answered(PREVIEW, { defaultDueDays: 10, dueDaysAfterFreezing: 90, chillMode: 'DAYS_BEFORE_DUE', chillDays: 2,
        purchaseUnitId: KILOGRAM, initialStock: [{ amount: 2, price: 4, purchasedOn: '2026-12-01' }, { amount: 1, locationId: freezer, opened: true }],
        initialStockBooking: { type: 'PURCHASE', occurredAt: '2026-12-20T09:00:00Z' } });
      expect(shown.initialStock).toMatchObject({ key: { id: 13 }, keyRequired: false, occurredAt: '2026-12-20T09:00:00Z', lines: [
        { amount: 2, unit: { name: 'Kilogram' }, stockAmount: { amount: 2000 }, location: { id: 1 }, purchasedOn: '2026-12-01', dueDate: '2026-12-11',
          chillFrom: '2026-12-09', pricePerUnit: 0.002, opened: false, notFreezable: false },
        { location: { id: freezer }, purchasedOn: '2026-12-20', openedOn: '2026-12-20', frozenOn: '2026-12-20', dueDate: '2027-03-20', opened: true }] });
    });

    it('W05.4: names what is still missing instead of refusing it: amount, location, key and the confirmation of the freezer', async () => {
      state.keys.keys.splice(state.keys.keys.findIndex(({ id }) => id === 44), 1);
      const freezer = state.locations.locations.find(({ type }) => type === 'FREEZER')?.id;
      const shown = await answered(PREVIEW, { defaultLocationId: undefined, freezable: false,
        initialStock: [{}, { amount: 1, locationId: freezer }, { amount: 1, locationId: freezer, confirmNotFreezable: true }] });
      const { lines, ...head } = shown.initialStock as { lines: object[] };
      expect(head).toEqual({ keyRequired: true, occurredAt: expect.any(String) as string });
      expect(lines).toEqual([{ notFreezable: false, opened: false, unit: expect.objectContaining({ id: GRAM }) as object, purchasedOn: expect.any(String) as string },
        expect.objectContaining({ notFreezable: true }), expect.objectContaining({ notFreezable: true })]);
    });

    it('W05.4: a purchase unit that does not convert gives way to the stock unit, which the creation does not do', async () => {
      const body = { purchaseUnitId: PACKAGE, initialStock: [{ amount: 1 }] };
      expect((await answered(PREVIEW, body)).initialStock).toMatchObject({ lines: [{ unit: { id: GRAM } }] });
      expect(await create(body)).toEqual([400, 'VALIDATION_FAILED', 'initialStock[0].unit CONVERSION_NOT_FOUND']);
    });

    it('FM-BK-7: without the defaults a line keeps what is missing', async () => {
      const shown = await answered(PREVIEW, { defaultDueDays: 5, initialStock: [{ amount: 1 }], initialStockBooking: { useDefaults: false } });
      expect((shown.initialStock as { lines: object[] }).lines).toEqual([{ amount: 1, notFreezable: false, opened: false }]);
    });

    it('W05.4: refuses whatever else the creation refuses, with the same answer', async () => {
      for (const body of [{ name: '' }, { name: 'Milk' }, { stockUnitId: 99 }, { active: false, initialStock: [{ amount: 1 }] },
        { initialStock: [{ amount: 1, unit: 'cup' }] }, { initialStock: [{ amount: 1, unit: String(PACKAGE) }] },
        { initialStock: [{ amount: 1, purchasedOn: '2999-01-01' }] }, { barcodes: [{ barcode: 'MILK-2' }] }]) {
        const refusal = await create(body);
        expect(refusal[0]).toBeGreaterThanOrEqual(400);
        expect(await preview(body)).toEqual(refusal);
      }
    });

    it('W05.4: needs the permissions of the creation', async () => {
      signedIn();
      expect(await preview({})).toEqual([200]);
      expect(await preview({ initialStock: [{ amount: 1 }] })).toEqual([403, 'FORBIDDEN']);
      server.user = withPermissions('MASTERDATA_READ');
      expect(await preview({})).toEqual([403, 'FORBIDDEN']);
    });
  });
});

/** `PackageContentsIT`. */
describe('the test server when a product gets another purchase unit (FM-U-3, D68)', () => {
  const refused = ['purchaseUnitId PACKAGE_CONTENT_IN_USE'];

  it('FM-U-3: refuses it while something was recorded in packages of a barcode, alone with 422, else with the others', async () => {
    expect(await put(MILK, { purchaseUnitId: PIECE })).toEqual([200]);
    expect(await put(MILK, { purchaseUnitId: PACKAGE })).toEqual([200]);
    state.recordedPackages.push({ barcodeId: 11, unitId: PACKAGE });
    expect(await put(MILK, { purchaseUnitId: PIECE })).toEqual([422, 'PACKAGE_CONTENT_IN_USE', ...refused]);
    expect(await put(MILK, { purchaseUnitId: undefined })).toEqual([422, 'PACKAGE_CONTENT_IN_USE', ...refused]);
    expect(await put(MILK, { purchaseUnitId: 99 })).toEqual([400, 'VALIDATION_FAILED', 'purchaseUnitId UNIT_UNKNOWN']);
    expect((await put(MILK, { purchaseUnitId: PIECE, minStockAmount: -1 }))[0]).toBe(400);
    expect(await put(MILK, { name: 'Whole milk' })).toEqual([200]);
  });

  it('FM-U-3: a conversion of the product with exactly the same content lets it go, another content does not', async () => {
    state.recordedPackages.push({ barcodeId: 11, unitId: PACKAGE });
    const own = { id: 70, version: 0, scope: 'PRODUCT' as const, productId: MILK, fromUnitId: PACKAGE, factor: 900, toUnitId: MILLILITRE };
    state.locations.units.conversions.push(own);
    expect((await put(MILK, { purchaseUnitId: PIECE }))[1]).toBe('PACKAGE_CONTENT_IN_USE');
    own.factor = 1000;
    expect(await put(MILK, { purchaseUnitId: PIECE })).toEqual([200]);
  });

  it('FM-U-3, W06.5: the bulk change and the import say it at their cell', async () => {
    await enableUploads();
    state.recordedPackages.push({ barcodeId: 11, unitId: PACKAGE });
    expect(await patch({ id: MILK, version: product(MILK).version, purchaseUnitId: PIECE }))
      .toEqual([422, 'PACKAGE_CONTENT_IN_USE', 'products[0].purchaseUnitId PACKAGE_CONTENT_IN_USE']);
    expect(await said(await importRows(false, 'name,purchaseUnit', 'Milk,Piece')))
      .toEqual([422, 'PACKAGE_CONTENT_IN_USE', 'rows[0].purchaseUnit PACKAGE_CONTENT_IN_USE']);
  });
});

describe('the test server of the prices of purchases (FM-PR-2, FM-PR-5)', () => {
  it('FM-PR-2: a price of a purchase names its booking; it can be left out of the statistics, never changed or deleted', async () => {
    const bought: StoredPrice = { id: 1, version: 0, productId: MILK, date: '2026-12-01', packPrice: 1.19, packAmount: 1, packUnitId: PACKAGE,
      stockAmount: 1000, unitId: MILLILITRE, productBarcodeId: 11, source: 'PURCHASE', discounted: false, excluded: false, stockTransactionId: 77 };
    installPricesServer(server, state, [bought], { today: '2026-12-28' });
    const path = `${PRODUCTS_PATH}/${MILK}/prices/1`;
    expect(await (await send('GET', path)).json()).toMatchObject({ source: 'PURCHASE', stockTransactionId: 77 });
    expect(await said(await send('PATCH', path, { version: 0, packPrice: 2 }))).toEqual([422, 'PRICE_NOT_MANUAL']);
    expect(await said(await send('PATCH', path, { version: 0, excluded: true }))).toEqual([200]);
    const deletion = new Request(`http://localhost:3000${path}`, { method: 'DELETE', headers: { 'If-Match': '"1"' } });
    expect(await said(await server.handlerFor('DELETE', path)(deletion))).toEqual([422, 'PRICE_NOT_MANUAL']);
  });
});
