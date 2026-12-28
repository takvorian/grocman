import { beforeEach, describe, expect, it } from 'vitest';
import type { BookingResponse, ConsumptionRequest, Problem } from '@/api';
import { newIdempotencyKey } from '@/shared/booking/idempotency';
import { FakeServer, jsonResponse } from '@/test/fakeServer';
import { SCAN_PATH } from '@/test/labels/labelsServer';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { COOKED, GRAM, stockedEntry, stockHousehold } from '@/test/stock/stockServer';
import { bookingHousehold, CONSUMPTIONS, installBookingServer, reversalOf, type BookingState } from './bookingServer';

/** The stand-in answers like the backend (WithdrawalService, ReversalService, StockShortageException), or tests prove nothing. */
let server: FakeServer;
let state: BookingState;
beforeEach(() => {
  server = new FakeServer().on('GET', PRODUCTS_PATH, () => jsonResponse({ content: [] })).on('GET', SCAN_PATH, () => jsonResponse({}));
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

describe('the test server of bookings', () => {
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
