import { beforeEach, describe, expect, it } from 'vitest';
import type { BookingResponse, ConsumptionRequest, Problem, ScanResponse, UnitRef } from '@/api';
import { newIdempotencyKey } from '@/shared/booking/idempotency';
import { FakeServer, withPermissions } from '@/test/fakeServer';
import { household, installLabelsServer, SCAN_PATH } from '@/test/labels/labelsServer';
import { completeProducts } from '@/test/products/productsServer';
import { COOKED, GRAM, MILLILITRE, stockedEntry, stockHousehold } from '@/test/stock/stockServer';
import { bookingHousehold, CONSUMPTIONS, installBookingServer, PACK, reversalOf,
  type BookingState } from './bookingServer';

/** The stand-in answers like the backend (WithdrawalService, ReversalService, StockShortageException), or tests prove nothing. */
let server: FakeServer;
let state: BookingState;
beforeEach(() => {
  server = new FakeServer();
  const labels = household();
  labels.products.products.push(completeProducts()[0]);
  installLabelsServer(server, labels);
  state = installBookingServer(server, bookingHousehold(stockHousehold()));
});

async function post<T>(path: string, body: object): Promise<{ status: number; body: T }> {
  const answer = await server.fetch(new Request(`http://localhost${path}`, { method: 'POST', body: JSON.stringify(body),
    headers: { 'Idempotency-Key': newIdempotencyKey(), 'Content-Type': 'application/json' } }));
  return { status: answer.status, body: await answer.json() as T };
}
const consume = (...lines: ConsumptionRequest['lines']) => post<BookingResponse>(CONSUMPTIONS, { lines });
const refused = async (...lines: ConsumptionRequest['lines']) => (await post<Problem>(CONSUMPTIONS, { lines })).body;
const milk = () => state.stock.products[0]?.entries.map(({ entry }) => [entry.id, entry.stockAmount.amount]);

async function get<T>(path: string): Promise<{ status: number; body: T }> {
  const answer = await server.fetch(new Request(`http://localhost${path}`));
  return { status: answer.status, body: await answer.json() as T };
}

describe('the test server of bookings', () => {
  it('FM-U-5, D73: the enterable units: stock unit, unit of consumption, purchase unit, then by name',
    async () => {
    const abbreviations = async (path: string) => (await get<UnitRef[]>(path))
      .body.map(({ abbreviation }) => abbreviation);
    expect(await abbreviations('/api/v1/products/1/units')).toEqual(['ml', 'pack']);
    Object.assign(state.details[2] ?? {}, { purchaseUnit: PACK });
    state.barcodes.push({ id: 12, productId: 2, code: 'FLOUR-500', content: 500 });
    expect(await abbreviations('/api/v1/products/2/units')).toEqual(['g']);
    expect(await abbreviations('/api/v1/products/2/units?productBarcodeId=12')).toEqual(['g', 'pack']);
    expect((await get<Problem>('/api/v1/products/2/units?productBarcodeId=11')).body.errors)
      .toMatchObject([{ field: 'productBarcodeId', code: 'BARCODE_NOT_OF_PRODUCT' }]);
    const unknown = await get<Problem>('/api/v1/products/2/units?productBarcodeId=99');
    expect([unknown.status, unknown.body.errors?.[0]?.code]).toEqual([400, 'UNKNOWN_ID']);
    expect((await get('/api/v1/products/99/units')).status).toBe(404);
  });

  it('FM-QR-2: a scanned code names what is in stock, 0 when there is nothing, and nothing without STOCK_READ',
    async () => {
    const stock = async (code: string) => (await get<ScanResponse>(`${SCAN_PATH}?code=${code}`)).body.product?.stock;
    server.user = withPermissions('STOCK_READ');
    expect(await stock('4001234567893'))
      .toMatchObject({ stockAmount: { amount: 1500, unit: { abbreviation: 'ml' } },
      amountsByState: [{ stockAmount: { amount: 1500 } }] });
    state.barcodes.push({ id: 13, productId: 5, code: 'SALT-1', content: 500 });
    expect(await stock('SALT-1')).toMatchObject({ stockAmount: { amount: 0 }, amountsByState: [] });
    server.user = withPermissions('STOCK_BOOK');
    expect(await stock('4001234567893')).toBeUndefined();
  });

  // BarcodeConversions: a content in the unit of the package has no conversion; the answer names it as it is
  it('FM-P-4, D40: a scan answers the content of the package as the barcode has it, also in the purchase unit, or none', async () => {
    state.barcodes.push({ id: 13, productId: 1, code: 'TRAY', inPurchaseUnit: { amount: 12, unit: PACK } }, { id: 14, productId: 1, code: 'BARE' });
    const content = async (code: string) => (await get<ScanResponse>(`${SCAN_PATH}?code=${code}`)).body.packageContent;
    expect(await content('4001234567893')).toEqual({ barcodeId: 11, amount: 1000, unit: MILLILITRE });
    expect(await content('TRAY')).toEqual({ barcodeId: 13, amount: 12, unit: PACK });
    expect(await content('BARE')).toEqual({ barcodeId: 14 });
    const units = async (barcode: number) => (await get<UnitRef[]>(`/api/v1/products/1/units?productBarcodeId=${barcode}`)).body.map(({ id }) => id);
    expect(await units(13)).toEqual([MILLILITRE.id, PACK.id]); // by the conversion of the product
    Object.assign(state.details[2] ?? {}, { purchaseUnit: PACK });
    state.barcodes.push({ id: 15, productId: 2, code: 'TRAY-2', inPurchaseUnit: { amount: 12, unit: PACK } });
    expect((await get<UnitRef[]>('/api/v1/products/2/units?productBarcodeId=15')).body.map(({ id }) => id)).toEqual([GRAM.id]);
  });

  it('FM-BK-3: reversals and reversed bookings block nothing; a reversal answers transaction and entries and puts back what was used up', async () => {
    const before = milk()?.sort();
    const first = (await consume({ productId: 1, amount: 700, unit: '3' })).body.transaction.id;
    const second = (await consume({ productId: 1, amount: 100, unit: '3' })).body.transaction.id;
    const blocked = await post<Problem>(reversalOf(first), {});
    expect([blocked.status, blocked.body.blockedBy?.map(({ id }) => id)]).toEqual([422, [second]]);
    expect((await post(reversalOf(second), {})).status).toBe(200);
    const undone = await post<BookingResponse>(reversalOf(first), {});
    expect(undone.status).toBe(200);
    expect(undone.body.transaction).toMatchObject({ type: 'REVERSAL', reversesTransactionId: first });
    expect(undone.body.entries).toHaveLength(2);
    expect(milk()?.sort()).toEqual(before);
    expect((await post(reversalOf(undone.body.transaction.id), {})).status).toBe(422);
    expect((await post(reversalOf(first), {})).status).toBe(409);
  });

  it('FM-BK-4: a reversal without the key its type requires is refused', async () => {
    const { id } = (await consume({ productId: 1, amount: 100, unit: '3' })).body.transaction;
    const setup = state.types.find(({ bookingType }) => bookingType === 'REVERSAL');
    Object.assign(setup ?? {}, { required: true, keys: [{ id: 97, name: 'Typing error', color: '#112233', isDefault: false }] });
    expect((await post<Problem>(reversalOf(id), {})).body.errors).toMatchObject([{ field: 'keyId', code: 'REQUIRED' }]);
    expect((await post(reversalOf(id), { keyId: 97 })).status).toBe(200);
  });

  it('FM-U-5: each row has its share of the amount entered; one entry has one row', async () => {
    const { rows } = (await consume({ productId: 1, amount: 0.7, unit: '4' })).body.transaction;
    expect(rows.map(({ amount, enteredAmount, enteredUnit }) => [amount, enteredAmount, enteredUnit?.abbreviation]))
      .toEqual([[-500, 0.5, 'pack'], [-200, 0.2, 'pack']]);
    const again = (await consume({ stockEntryId: 101, amount: 100, unit: '3' }, { productId: 1, amount: 50, unit: '3' })).body.transaction;
    expect(again.rows).toMatchObject([{ amount: -150, enteredAmount: 150 }]);
  });

  it('D58: a shortage has the code of its line, the second amount, what lies in other states and texts with their arguments', async () => {
    const { code, errors, shortages } = await refused({ stockEntryId: 104, amount: 900, unit: '1' }, { productId: 1, amount: 9, unit: '4' });
    expect(code).toBe('STOCK_AMOUNT_EXCEEDED');
    expect(errors).toEqual([{ field: 'lines[0].amount', code: 'STOCK_AMOUNT_EXCEEDED', message: 'There is not that much left in this stock entry.' },
      { field: 'lines[1].amount', code: 'INSUFFICIENT_STOCK', message: 'Only 1500 ml of "Milk" without a state available.' }]);
    expect(shortages?.[1]?.availableAsEntered).toMatchObject({ amount: 1.5, unit: { abbreviation: 'pack' } });
    expect((await refused({ productId: 2, amount: 9000, unit: '1' })).shortages?.[0]?.inOtherStates?.amount).toBe(250);
    state.stock.products[1]?.entries.push(stockedEntry(108, { id: 2, name: 'Flour' }, 'Pantry', { amount: 90, unit: GRAM }, { state: COOKED }));
    expect((await refused({ productId: 2, stateId: 1, amount: 9000, unit: '1' })).errors)
      .toMatchObject([{ code: 'INSUFFICIENT_STOCK_IN_STATE', message: 'Only 340 g of "Flour" in the state "cooked" available.' }]);
    expect((await refused({ productId: 2, amount: 1, unit: '4' })).errors?.[0]?.message)
      .toBe('There is no conversion from Package to g (product: Flour). Create a conversion or enter the amount in another unit.');
  });
});
